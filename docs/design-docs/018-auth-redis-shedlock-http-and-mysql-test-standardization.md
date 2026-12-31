# ADR-018: 鉴权、Redis、定时任务、前端 HTTP、MCP 依赖与去 H2 测试底座标准化

- 状态：Accepted
- 决策日期：2026-12-30
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-001 模块化单体与多租户](001-modular-monolith-and-multi-tenancy.md)、[ADR-003 数据库核心模型](003-core-database-model.md)、[ADR-008 数据分析与轻读模型](008-data-analytics-and-read-model.md)、[ADR-010 持久层与 SQL 边界](010-persistence-and-sql-boundaries.md)、[ADR-015 外部 Agent 调用网关与 OAuth 2.1](015-agent-mcp-gateway-and-oauth.md)、[ADR-016 接入通用 AI 基础库 `cxl-ai-copilot-kit`](016-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../SECURITY.md)、[FRONTEND.md](../FRONTEND.md)、[QUALITY_SCORE.md](../QUALITY_SCORE.md)

---

## 1. 背景与问题

截至 2026-12-30，ERP 后端与前端在基础中间件与运行底座上存在五类与目标生产标准及同系项目（`ld-distro-dms`）不一致的遗留实现：

1. **鉴权自研偏重且与基础设施割裂**：租户员工使用手写 HS256 `JwtTokenProvider`（Access 2h + Refresh 7d 轮换）+ `sys_user_session` 表 + `SecurityStateStore` 黑名单；平台运营管理员使用随机 Token + `plt_platform_session` 表；两者与 Sa-Token + Redis 生态未对齐。
2. **Redis 访问方式分散且存在风险实现**：全仓 4 处依赖 `StringRedisTemplate` 与手写 Lua 脚本，其中 `RedisAnalyticsCacheStore.evictTenant()` 使用了阻塞的 `redisTemplate.keys("ana:" + tenantId + ":*")`；且为了迎合 H2 演示/测试环境，长期维护着 `erp.redis.enabled=false` 的整套 `InMemory*` 降级代码，导致生产与测试路径漂移。
3. **定时任务缺少分布式防重执行锁**：本仓 5 个 `@Scheduled` 任务（`OutboxDispatcher`、`VehicleLockScheduler`、`CrmCareTaskScheduler`、`AnalyticsSummaryService`、`HrSyncService`）仅依赖单机内存状态或行级抢占，多实例部署或发布切换窗口缺乏统一的分布式任务锁。
4. **前端 HTTP 仍基于手写 `fetch` 包装且存在 4 处零散裸 `fetch`**：[client.ts](../../frontend-admin/src/api/client.ts)、[platformClient.ts](../../frontend-admin/src/api/platformClient.ts) 维护手工刷新队列，业务视图与登出路径散落 4 处直接 `fetch` 调用。
5. **MCP SDK 依赖声明冗余与 H2 测试失真**：[erp-agent/pom.xml](../../backend/erp-agent/pom.xml) 已接入 `cxl-ai-copilot-kit` 的 `agent-mcp-spring-boot-starter` 且源码已零直接 import `io.modelcontextprotocol.*`，但 `backend/pom.xml` 与 `erp-agent/pom.xml` 仍残留旧的直接依赖声明；同时 34 个 `@SpringBootTest` 集成测试、`demo-up`、Playwright E2E 与 `SchemaDocGenerator` 均运行在 H2 模拟模式，无法真实回归 MySQL 8.0 + Redis 7（Sa-Token / Redisson / ShedLock）行为。

---

## 2. 约束

- **多租户与安全基线不降级**：严格遵守 [SECURITY.md](../SECURITY.md)，`tenant_id` 唯一来源为服务端已校验会话，严禁信任前端请求头/参数中的 `tenant_id`；保留多端并发隔离、改密/离职秒级踢下线、`IMPERSONATED` 只读技术支持隔离、外部 Agent OAuth 2.1 隔离与 401/403 失败审计。
- **模块边界不变**：坚守 [ADR-016](016-cxl-ai-copilot-kit-integration.md) 约束，`erp-infra` 对 `cxl-ai-copilot-kit` 保持**零依赖**；16 个后端 Maven 模块划分与依赖方向保持不变。
- **首次生产发布前单一 `V1` 基线**：当前无 MySQL 存量生产库，表结构增删直接压平进单一 `V1__init_schema.sql` 与 `V1__demo_init.sql`；全部业务表继续强制满足 [ADR-003](003-core-database-model.md) 7 条强约束，第三方框架表仅在显式白名单下豁免。
- **生产部署配置平滑兼容**：现有 `deploy/prod/` `.env` 模板中的 `APP_JWT_SECRET` 需保持向后兼容，用于外部 Agent OAuth 2.1 签名密钥回退，避免无谓破坏存量部署脚本。

---

## 3. 决策

### 3.1 鉴权：迁入 Sa-Token + Redis（双 `StpLogic` + 有状态滑动续期）

1. **纳入与排除边界**：
   - **纳入 Sa-Token**：租户员工登录（`StpLogic("tenant")` / 默认 `StpUtil`）与平台运营管理员（多账号体系 `StpLogic("platform")`）统一迁入 Sa-Token，物理隔离双通道，禁止串用。
   - **保持独立**：
     - 平台只读技术支持代登（`plt_support_session` + `plt_support_grant`）强绑定租户审批授权生命周期且必须与普通会话物理隔离，保留既有实现；
     - 外部 Agent OAuth 2.1（`/mcp`、`/api/agent/tools/**`）遵循 OAuth 2.1 外部协议，继续走 `agent-oauth-spring-boot-starter` + `ErpAgentJwtTokenCodec`，保留 `sys_user.token_version` 作为员工离职/改密/停用时的秒级熔断凭证。
2. **会话模型**：
   - 采用 Sa-Token 原生**有状态随机 Token + Redis 滑动续期**，**彻底下线**手写 `JwtTokenProvider`、Refresh Token 轮换与 `POST /api/auth/refresh`。
   - 租户通道：`timeout = 604800`（7 天总有效期）、`active-timeout = 7200`（2 小时无操作过期，活跃自动续期）、`is-concurrent = true`（支持 PC/移动端多端并存并按 `device` 独立踢下线）、`token-prefix = Bearer`、仅读取 `Authorization` 请求头（禁读 Cookie 防 CSRF）。
   - 平台通道：`timeout = 43200`（12 小时）、仅读取 `Authorization: Bearer <token>`。
   - 租户员工的 `tenantId`、`currentStoreId` 等会话态存入 Sa-Token **Token-Session**（支持 `X-Store-Id` 与 `PUT /api/auth/store` 实时更新）。
   - 员工登出调用 Sa-Token `logout()`；员工改密、停用、离职时同时执行 `StpLogic.kickout(userId)` + 递增 `sys_user.token_version`（秒级熔断人工会话与外部 Agent OAuth Token）。
3. **拦截器与权限桥接**：
   - 保留 `AuthInterceptor` 作为薄桥接层，串联双通道防串权、`IMPERSONATED` 只读拦截、`X-Store-Id` 门店切换与 `ALL` 权限校验、`TenantContext` / `PlatformContext` / MDC 装配与 401/403 失败审计；同时注册 `StpInterface` 加载当前用户角色/权限码，预留 `@SaCheckRole` / `@SaCheckPermission` 演进能力。
4. **表结构清理与环境变量兼容**：
   - 从 `V1` 基线中移除已废弃的 `sys_user_session`、`plt_platform_session` 两张表及 `IamSessionMapper`；保留 `plt_support_session`。
   - 外部 Agent OAuth JWT 签名密钥改为 `cxl.ai.oauth.jwt-secret: ${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}`，向后兼容存量 `.env` 的 `APP_JWT_SECRET`。

### 3.2 Redis：全仓收敛到 Redisson + Sa-Token Redis（单连接池）

1. **依赖对齐 `ld-distro-dms`**：
   - 统一引入 `sa-token-spring-boot3-starter 1.44.0`、`sa-token-redis-jackson 1.44.0`、`redisson-spring-boot-starter 3.52.0`。
   - 利用 `redisson-spring-boot-starter` 自动提供的 `RedissonConnectionFactory`，使 `sa-token-redis-jackson` 直接复用同一条 Redisson 连接，全仓不并存 Lettuce + Redisson 双连接池。
2. **业务侧 4 处 `StringRedisTemplate` 全部改写为 Redisson**：
   - `DistributedLock` → Redisson `RLock`（`tryLock(0, ttl, MILLISECONDS)`，释放前校验 `isHeldByCurrentThread()`，保留 `erp:lock:` 前缀与 409 冲突语义）；
   - `RateLimiter` → Redisson `RScript` 原子滑动窗口（保留精确 `remaining` 与 `Retry-After` 秒数，100% 兼容 `ApiRateLimitInterceptor` 契约）；
   - `SecurityStateStore` → 删除 `blacklistToken` / `isTokenBlacklisted`（Sa-Token 实时删 Redis Token，无需 JWT 黑名单），登录失败计数与锁定改用 `RAtomicLong` + `expire`，一次性态改用 `RBucket.getAndDelete()` 原子消费；
   - `AnalyticsCacheStore` → Redisson `RBucket<String>` + `RKeys.deleteByPattern("ana:" + tenantId + ":*")`（底层 `SCAN` 非阻塞，消灭 `KEYS *` 风险）。
3. **协同 `cxl-ai-copilot-kit`**：
   - `erp-assistant` / `erp-agent` 按需引入 `com.cxl.ai:ai-runtime-satoken`，复用 `RedissonRateLimiter`、`RedissonEphemeralStateStore` 等适配；`erp-infra` 仍严格保持对 `cxl-ai-copilot-kit` 零依赖。

### 3.3 定时任务：接入 ShedLock（JDBC `shedlock` 表 + `usingDbTime()`）

1. **锁提供器与表结构**：
   - 对齐 `ld-distro-dms`，采用 `shedlock-spring 6.11.0` + `shedlock-provider-jdbc-template 6.11.0`，通过 `JdbcTemplateLockProvider.Configuration.builder().withJdbcTemplate(...).usingDbTime().build()` 启用数据库权威时钟，抗 Redis 重启丢锁且消除应用节点时钟漂移。
   - 在 `V1` 基线新增第三方框架表 `shedlock`（带完整中文表/列 `COMMENT`），并在 `DataTableRegistry`、`ErpTenantLineHandler` 与 Schema 门禁中显式登记为第三方基础设施表，豁免 `created_at` / `updated_at` / `extra_json` 约束。结合 3.1 删去的 2 张会话表，全库表数由 **98 张调整为 97 张**。
2. **覆盖范围**：
   - 本仓全部 5 个 `@Scheduled` 任务接入 `@SchedulerLock`：`VehicleLockScheduler`、`CrmCareTaskScheduler`、`AnalyticsSummaryService`、`HrSyncService` 与 `OutboxDispatcher`（短锁防多实例空扫竞争）。
   - `cxl-ai-copilot-kit` 的知识包本地内存热重载（30s）必须每个实例独立执行，**不加**分布式锁。

### 3.4 前端 HTTP：业务请求与导出全面收口至 axios，SSE 保留 `fetch` 薄桥接

1. **axios 架构**：
   - 引入 `axios`，在 `frontend-admin/src/api/` 建立 `tenantHttp` 与 `platformHttp` 双 `AxiosInstance`（参考 `ld-distro-dms` 的 `http.ts` 模式）：
     - `validateStatus: () => true` 统一在响应层解包 `ApiEnvelope` 并抛出 `ApiError`；
     - 请求拦截器自动注入 `Authorization: Bearer <token>` 与 `X-Store-Id`，严禁透传 `X-Tenant-Id`；
     - 401 响应统一清空当前通道会话、防抖提示并跳转对应登录页，删除旧的 `refreshToken` 状态与 401 自动刷新重试队列；
     - 统一 `downloadCsv` 基于 axios `responseType: 'blob'` 实现，同时将 `stores/session.ts` 登出与 `FinanceAnalyticsView` / `OperatingAnalyticsView` / `ReconciliationView` 3 处裸 `fetch` 全部收口至 axios。
2. **调用面与 SSE 边界**：
   - 保留 `api<T>`、`platformApi<T>`、`downloadCsv` 对外函数签名兼容，避免对 40+ 业务页面做无意义的机械重写（后端所有雪花 `BIGINT` ID 已按 `string` 序列化，前端 `types.ts` 保持不变）。
   - [api/assistant.ts](../../frontend-admin/src/api/assistant.ts) 与 [api/agent.ts](../../frontend-admin/src/api/agent.ts) 对齐 `ld-distro-dms`，通过 `getHeaders`（提供 `Authorization` + `X-Store-Id`）桥接 `@cxl-ai/ai-assistant-core`，流式 SSE 继续使用原生 `fetch` `ReadableStream`。

### 3.5 MCP SDK：完全交由 `agent-mcp-spring-boot-starter` 传递管理

- 从 [backend/pom.xml](../../backend/pom.xml) 移除 `<mcp-sdk.version>` 及 `io.modelcontextprotocol.sdk:mcp` / `mcp-json-jackson2` 的 `dependencyManagement`；从 [backend/erp-agent/pom.xml](../../backend/erp-agent/pom.xml) 移除对两者的直接依赖声明，统一由 `com.cxl.ai:agent-mcp-spring-boot-starter` 传递提供。
- 在 `ModuleBoundaryArchitectureTest` 中新增守卫，禁止业务/网关模块直接 import `io.modelcontextprotocol.*` 或在 POM 中重新声明 MCP SDK 直接依赖。

### 3.6 彻底移除 H2：对齐 `ld-distro-dms` 的真实 MySQL 8.0 + Redis 7 测试与演示底座

1. **移除 H2 与生产态内存降级**：
   - 移除 `com.h2database:h2` 依赖，移除 `erp.redis.enabled=false` 对应的生产态 `InMemoryDistributedLock`、`InMemoryRateLimiter`、`InMemorySecurityStateStore`、`InMemoryAnalyticsCacheStore` 降级分支，消除生产与测试两套实现漂移（仅纯单元测试按需使用内存替身，如 `SaTokenDaoDefaultImpl` + `SaTokenContextForThreadLocal`）。
2. **轻量 Docker 基础设施与库/Redis 隔离**：
   - 新增轻量 `docker-compose.demo.yml`（仅 `mysql:8.0` + `redis:7-alpine`），供本地开发、演示与集成测试秒启；2026-12-31 起其服务定义与 `deploy/local`、`deploy/prod/ecs-data` 共享 `deploy/compose/base.yml`。
   - **演示与测试物理隔离**：`make demo-up` / `make verify-e2e` 使用 `erp_demo` 库 + Redis DB `0`；`make verify-integration` 使用独立 `erp_test` 库 + Redis DB `1`，跑前自动重建干净 `erp_test` 库并清空 Redis DB `1`，确保 34 个 `@Tag("integration")` 的 `@SpringBootTest` 跑在真实 MySQL 8.0 + Redis 7 上且无限次幂等重跑。
3. **测试分层与 Schema 文档生成**：
   - `make verify-backend`（`mvn test`，默认 `excludedGroups=integration`）：仅跑纯单测与架构/SQL 静态门禁，免 DB/Redis 秒级完成；
   - `make verify-integration`：连接本地 Docker MySQL 8.0 + Redis 7 运行全部 `@Tag("integration")` 集成测试；`SchemaInitIntegrationTest` 适配 MySQL 8.0 `information_schema`；
   - `scripts/generate-db-schema.sh` 改为 Node 脚本静态解析 `V1__init_schema.sql`（对齐 `ld-distro-dms`），不再启动 H2 反射生成 [docs/generated/db-schema.md](../generated/db-schema.md)。

---

## 4. 备选方案与取舍

| 决策项 | 放弃方案 | 放弃原因 |
| --- | --- | --- |
| Sa-Token 会话模式 | 保留手写 JWT + Refresh Token 轮换，或使用 `sa-token-jwt` | Sa-Token 原生有状态 Token + Redis 滑动续期可直接实现秒级踢下线与零黑名单管理，显著降低前后端刷新状态机复杂度 |
| 平台技术支持代登 | 一并迁入 Sa-Token `StpLogic("support")` | 技术支持代登强绑定 `plt_support_grant` 审批状态/时效，必须与常规登录态物理隔离，独立表解析更直白可审计 |
| Redis 客户端 | Redisson 仅做锁，Sa-Token/ShedLock 走 Lettuce | 会维护两套 Redis 连接池与配置；`redisson-spring-boot-starter` 已暴露 `RedissonConnectionFactory`，单连接池即可覆盖全栈 |
| ShedLock 存储 | `shedlock-provider-redis-spring` | Redis 主从切换或重启存在丢锁风险且依赖各应用节点本地时钟；JDBC + `shedlock` 表 + `usingDbTime()` 更权威且与 `ld-distro-dms` 同构 |
| 前端 SSE | 强行用 axios `adapter: 'fetch'` 改造 kit | `@cxl-ai/ai-assistant-core` 面向标准 `fetch` 流式读取，普通 REST/CSV 收口 axios + SSE 保留 `fetch` 薄桥接收益最高、风险最低 |
| 测试数据库 | 保留 H2 + `erp.redis.enabled=false` 双模式 | H2 MySQL 模式长期掩盖真实 DDL/索引/锁/Redis 差异，且迫使维护两套 Redis/内存实现；对齐 `ld-distro-dms` 分层测试更可信 |

---

## 5. 影响与验证方式

- **架构与 Schema 影响**：
  - 后端模块仍为 16 个，依赖边界不变（`erp-infra` 继续对 `cxl-ai-copilot-kit` 零依赖）；
  - 全库表数由 98 张变为 **97 张**（删 `sys_user_session`、`plt_platform_session`，增 `shedlock`），需同步压平 `V1__init_schema.sql` / `V1__demo_init.sql` 并重生成 `docs/generated/db-schema.md`；
  - 对外认证接口下线 `POST /api/auth/refresh`，`LoginResponse` 不再需要 `refreshToken`；生产 `.env` 通过 `${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}` 保持兼容；
  - 实现落地时需同步更新 [ARCHITECTURE.md](../../ARCHITECTURE.md)、[SECURITY.md](../SECURITY.md)、[FRONTEND.md](../FRONTEND.md)、[RELIABILITY.md](../RELIABILITY.md)、[QUALITY_SCORE.md](../QUALITY_SCORE.md) 与 [AGENTS.md](../../AGENTS.md)。
- **验证方式**：
  - `make verify-backend`：纯单测与架构/SQL/POM 静态门禁（含禁止直接引用 MCP SDK、禁止 `StringRedisTemplate`、禁止 H2 依赖）秒级全绿；
  - `make verify-integration`：在真实 Docker MySQL 8.0 + Redis 7 上跑通全部 `@Tag("integration")` 集成测试（涵盖 Sa-Token 双通道隔离、多端登录/活跃续期/改密离职秒级踢下线、Redisson 锁/限流/缓存、ShedLock 调度、Agent OAuth + MCP、MySQL 8.0 Schema 门禁）；
  - `make verify-frontend`：`frontend-admin` 的 Vitest 单测、TypeScript 类型检查与构建全绿，验证 axios 拦截器、401 跳登录、CSV 下载与助手 SSE 薄桥接；
  - `make verify-e2e`：基于 Docker MySQL 8.0 + Redis 7 的 Playwright 端到端回归通过；
  - `make generate-db-schema`：静态解析生成 `docs/generated/db-schema.md` 无漂移。
