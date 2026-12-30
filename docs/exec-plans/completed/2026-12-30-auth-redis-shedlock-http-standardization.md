# Issue #50 实现计划：鉴权、Redis、定时任务、前端 HTTP、MCP 依赖与去 H2 测试底座标准化

- 状态：Completed（2026-12-30）
- 负责人：主任务协调器
- 开始日期：2026-12-30
- 关联 Issue：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50)
- 关联设计：[ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)、[ADR-015](../../design-docs/015-agent-mcp-gateway-and-oauth.md)、[ADR-016](../../design-docs/016-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../../SECURITY.md)、[FRONTEND.md](../../FRONTEND.md)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`
- 主分支：`seraphcxl8521/auth-redis-scheduler-http`（基线提交 `98d42f5`）
- 子任务 Spec 目录：`docs/exec-plans/completed/2026-12-30-auth-redis-shedlock-http-specs/`

## 目标

按 [Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) 与 [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md) 完成 6 项底层基础设施标准化改造，并与 `ld-distro-dms` 的运行与测试体系对齐：

1. **鉴权**：迁入 **Sa-Token + Redis**（租户 + 平台双 `StpLogic`，有状态随机 Token + 滑动续期），下线手写 `JwtTokenProvider`、`/api/auth/refresh`、`sys_user_session` 与 `plt_platform_session`；
2. **Redis**：全仓收敛至 **Redisson + Sa-Token Redis**（单连接池），移除全部 `StringRedisTemplate`、`KEYS *` 与生产态 `InMemory*` 降级分支；
3. **定时任务**：接入 **ShedLock**（JDBC `shedlock` 表 + `usingDbTime()`），覆盖本仓全部 5 个 `@Scheduled` 任务；
4. **前端 HTTP**：业务 REST 与 CSV 导出全面收口至 **axios**，清理 4 处裸 `fetch`，仅 SSE 流保留原生 `fetch` 薄桥接；
5. **MCP SDK**：清理本仓 POM 中冗余的 `io.modelcontextprotocol.sdk:*` 直接声明，完全由 `agent-mcp-spring-boot-starter` 传递管理，并在 `erp-assistant`/`erp-agent` 复用 `ai-runtime-satoken`；
6. **去 H2 测试/演示底座**：移除 H2，通过轻量 `docker-compose.demo.yml`（MySQL 8.0 + Redis 7）建立 `verify-backend`（免 DB/Redis 秒级单测/静态门禁）+ `verify-integration`（真实 MySQL/Redis 集成测试）两层验证体系。

## 背景与约束

- **架构红线**：保持 16 个后端 Maven 模块不变；坚守 [ADR-016](../../design-docs/016-cxl-ai-copilot-kit-integration.md) 约束，`erp-infra` 对 `cxl-ai-copilot-kit` 保持**零依赖**。
- **鉴权隔离边界**：平台只读技术支持代登（`plt_support_session`）与外部 Agent OAuth 2.1（`/mcp`）保留各自独立机制；员工改密/离职/停用同步执行 Sa-Token `kickout` + 递增 `sys_user.token_version`。
- **单一 `V1` 基线**：首次生产发布前直接压平更新 `V1__init_schema.sql` / `V1__demo_init.sql`（98 → 97 表），`shedlock` 作为第三方框架表显式登记豁免 `created_at`/`updated_at`/`extra_json`。
- **测试边界**：测试任务覆盖基础范围，不要求全覆盖（聚焦基础单测、静态架构/Schema 门禁、核心安全/Redis/ShedLock/Agent 集成冒烟与 E2E 配置切换）。
- **环境兼容**：`cxl.ai.oauth.jwt-secret` 映射为 `${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}`，向后兼容既有 `.env`。

## 并行性分析与工作树策略

- **并行可行性**：可拆分为 **5 个波次（Wave 1 ~ Wave 5）、16 个子任务**，运行并发上限 **5 个**（Wave 1: 4，Wave 2: 5，Wave 3: 5，Wave 4: 1，Wave 5: 1）。同波次子任务的文件所有权严格互斥。
- **工作树策略**：
  - **Wave 1 ~ Wave 3（14 个并行子任务）**：每个子任务开**独立子工作树**（分支 `feat/issue50-T01` ~ `feat/issue50-T14`），避免 Git 工作区、Maven 编译与 pnpm 产物冲突；每波结束后由主任务合并回 `seraphcxl8521/auth-redis-scheduler-http` 并移除子工作树。
  - **Wave 4 ~ Wave 5（`T15`、`T16` 串行收口）**：不开新工作树，直接在主工作树执行，共享完整合并代码与本地 Docker MySQL/Redis 环境。
- **超 10 分钟 / 初评 4 分二次拆分记录**：
  - 原「Sa-Token 双通道鉴权重构（4 分 / 18m）」→ 拆为 `T07`（2 分/5m）+ `T08`（3 分/7m）+ `T09`（3 分/6m）；
  - 原「全仓 Redis 收敛（3 分 / 12m）」→ 拆为 `T05`（3 分/6m）+ `T06`（2 分/4m）；
  - 原「前端 axios 化与单测（3 分 / 12m）」→ 拆为 `T04`（3 分/6m）+ `T12`（2 分/5m）；
  - 原「去 H2 集成测试与门禁适配（4 分 / 25m）」→ 拆为 `T13`（3 分/6m）+ `T14`（2 分/6m）+ `T15`（4 分/8m，不可再拆的真实环境跨层首次合流排障）+ `T16`（2 分/6m）。

## 智能体委派映射与子任务总表

> 委派规则：**4 分 → `antigravity`**｜**3 分 → `claude`**｜**2 / 1 分 → `pi`**

| 编号 | 波次 | 子任务名称 | 预估时长 | 难度分 | 委派智能体 | 独立工作树 / 分支 | 前置依赖 | Spec 链接 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `T01` | Wave 1 | Maven 依赖治理与 MCP SDK 冗余清理 | 4 分钟 | 2 | `pi` | 是 / `feat/issue50-T01` | 无 | [T01](2026-12-30-auth-redis-shedlock-http-specs/T01-maven-deps-and-mcp-cleanup.md) |
| `T02` | Wave 1 | `V1` Schema 压平（98→97 表）与表分类注册 | 5 分钟 | 2 | `pi` | 是 / `feat/issue50-T02` | 无 | [T02](2026-12-30-auth-redis-shedlock-http-specs/T02-v1-schema-and-table-registry.md) |
| `T03` | Wave 1 | Docker MySQL/Redis 底座、`Makefile` 分层与静态 Schema 脚本 | 6 分钟 | 2 | `pi` | 是 / `feat/issue50-T03` | 无 | [T03](2026-12-30-auth-redis-shedlock-http-specs/T03-docker-makefile-and-schema-script.md) |
| `T04` | Wave 1 | 前端 axios 双实例核心封装与 Refresh 逻辑移除 | 6 分钟 | 3 | `claude` | 是 / `feat/issue50-T04` | 无 | [T04](2026-12-30-auth-redis-shedlock-http-specs/T04-frontend-axios-core.md) |
| `T05` | Wave 2 | `erp-infra` Redisson 收敛与移除生产态 `InMemory*` | 6 分钟 | 3 | `claude` | 是 / `feat/issue50-T05` | `T01` | [T05](2026-12-30-auth-redis-shedlock-http-specs/T05-infra-redisson-migration.md) |
| `T06` | Wave 2 | `erp-analytics` 缓存切 Redisson（消灭 `KEYS *`） | 4 分钟 | 2 | `pi` | 是 / `feat/issue50-T06` | `T01` | [T06](2026-12-30-auth-redis-shedlock-http-specs/T06-analytics-redisson-cache.md) |
| `T07` | Wave 2 | Sa-Token 双 `StpLogic` 骨架与 `application*.yml` 切换 | 5 分钟 | 2 | `pi` | 是 / `feat/issue50-T07` | `T01` | [T07](2026-12-30-auth-redis-shedlock-http-specs/T07-satoken-skeleton-and-config.md) |
| `T10` | Wave 2 | ShedLock JDBC 配置与 5 个 `@Scheduled` 接入 | 5 分钟 | 2 | `pi` | 是 / `feat/issue50-T10` | `T01`、`T02` | [T10](2026-12-30-auth-redis-shedlock-http-specs/T10-shedlock-schedulers.md) |
| `T12` | Wave 2 | 前端 4 处裸 `fetch` 收口、助手桥接与前端基础单测 | 5 分钟 | 2 | `pi` | 是 / `feat/issue50-T12` | `T04` | [T12](2026-12-30-auth-redis-shedlock-http-specs/T12-frontend-fetch-cleanup-and-tests.md) |
| `T08` | Wave 3 | 租户员工鉴权迁入 Sa-Token（`AuthService` / `AuthController`） | 7 分钟 | 3 | `claude` | 是 / `feat/issue50-T08` | `T05`、`T07` | [T08](2026-12-30-auth-redis-shedlock-http-specs/T08-tenant-auth-satoken.md) |
| `T09` | Wave 3 | 平台运营鉴权迁入 Sa-Token 与 `AuthInterceptor` 桥接 | 6 分钟 | 3 | `claude` | 是 / `feat/issue50-T09` | `T07` | [T09](2026-12-30-auth-redis-shedlock-http-specs/T09-platform-auth-and-interceptor.md) |
| `T11` | Wave 3 | `erp-assistant` / `erp-agent` 接入 `ai-runtime-satoken` | 5 分钟 | 2 | `pi` | 是 / `feat/issue50-T11` | `T05`、`T07` | [T11](2026-12-30-auth-redis-shedlock-http-specs/T11-ai-modules-satoken-redisson.md) |
| `T13` | Wave 3 | 架构守卫、生产配置校验与 MySQL Schema 门禁适配 | 6 分钟 | 3 | `claude` | 是 / `feat/issue50-T13` | `T01`、`T02`、`T03` | [T13](2026-12-30-auth-redis-shedlock-http-specs/T13-arch-config-schema-guards.md) |
| `T14` | Wave 3 | 测试配置去 H2、`@Tag("integration")` 标注与基础编译适配 | 6 分钟 | 2 | `pi` | 是 / `feat/issue50-T14` | `T01`、`T03` | [T14](2026-12-30-auth-redis-shedlock-http-specs/T14-test-mysql-tagging-and-compile.md) |
| `T15` | Wave 4 | 真实 MySQL 8.0 + Redis 7 基础集成冒烟与跨层联调修复 | 8 分钟 | 4 | `antigravity` | 否 / 主工作树 | `T08`~`T14` | [T15](2026-12-30-auth-redis-shedlock-http-specs/T15-integration-smoke-and-debug.md) |
| `T16` | Wave 5 | E2E 配置切 MySQL/Redis 与权威文档同步 | 6 分钟 | 2 | `pi` | 否 / 主工作树 | `T15` | [T16](2026-12-30-auth-redis-shedlock-http-specs/T16-e2e-config-and-docs-sync.md) |

## 调度、台账、巡检与熔断治理规则

1. **并发上限**：单波次运行中子任务数不超过 **5 个**。
2. **派发即登记台账**：派发子任务瞬间更新下方实时台账；每波次完成合并后再进入下一波次。
3. **每 5 分钟巡检播报**：启动 5 分钟周期巡检，读取在跑子任务的工作树状态、日志与汇报，并**直接在主任务对话中播报台账进度**（严禁派完就结束回合，严禁无超时死等）。
4. **第 25 分钟预警交接**：任意子任务运行满 25 分钟未结束，主任务立即发出预警指令，要求该智能体停止新增功能改动，把「已完成清单 + 已改动文件 + 剩余未完成点与卡点」落盘回报。
5. **第 30 分钟硬熔断（停止）**：运行满 30 分钟强制停止子任务并保留分支现场；主任务读取已完成记录（**后续绝不重复执行已完成部分**）：
   - 若剩余工作可拆细 → 拆为更小增量任务派发；
   - 若剩余工作无法再拆细 → **难度分 +1 升级智能体**（`pi` → `claude` → `antigravity`）基于该分支断点续跑。

### 主任务实时台账（启动执行时维护）

| 编号 | 波次 | 智能体 | 难度分 | 工作树 / 分支 | 派发时间 | 状态 | 最近巡检时间与摘要 | 已完成工作（熔断交接用） |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `T01` | W1 | `pi` | 2 | `feat/issue50-T01` | 21:08 | Done（已合并） | 21:10 复核 diff 与验收 grep 通过，提交 `4db9438`；21:16 合并 | Maven 版本管理/模块 POM/MCP 直接声明清理/H2 与 Surefire 分组 |
| `T02` | W1 | `pi` | 2 | `feat/issue50-T02` | 21:08 | Done（已合并） | 21:11 复核 97 表与表注册，修正顶部注释，提交 `c321674`；21:16 合并 | V1 删除旧会话表、新增 `shedlock`、表分类与租户白名单 |
| `T03` | W1 | `pi` | 2 | `feat/issue50-T03` | 21:08 | Done（已合并） | 21:12 复核 compose config 与 make -n 通过，提交 `778d50d`；21:16 合并 | docker-compose.demo.yml、Makefile 分层、Node 静态 Schema 生成器、.env.example |
| `T04` | W1 | `claude` | 3 | `feat/issue50-T04` | 21:08 | Done（已合并） | 21:15 复核 typecheck 通过与导出约定，提交 `ab4899c`；21:16 合并 | axios 双实例、Refresh 移除、getTenantAuthHeaders |
| `T05` | W2 | `claude` | 3 | `feat/issue50-T05` | 21:18 | Done（已合并） | 21:20 复核 Redisson 锁/限流/状态存储 diff，提交 `c39b653` | RLock、RScript 限流、RAtomicLong/RBucket、删除 3 个 InMemory* 与 JWT 黑名单接口 |
| `T06` | W2 | `pi` | 2 | `feat/issue50-T06` | 21:18 | Done（已合并） | 21:19 复核 diff 与验收 grep 通过，提交 `c26c6ed` | Redisson 缓存、deleteByPattern、删除 InMemoryAnalyticsCacheStore |
| `T07` | W2 | `pi` | 2 | `feat/issue50-T07` | 21:18 | Done（已合并） | 21:22 复核 ErpStpKit/SaToken 配置/yml 切换，提交 `7e80bf5` | 双 StpLogic、StpInterface、application*.yml 去 H2/Redis 排除与密钥兼容 |
| `T10` | W2 | `pi` | 2 | `feat/issue50-T10` | 21:18 | Done（已合并） | 21:19 复核 5 处 @SchedulerLock 与配置，提交 `34330d5` | ShedLock JDBC 配置 + 5 个定时任务加锁 |
| `T12` | W2 | `pi` | 2 | `feat/issue50-T12` | 21:18 | Done（已合并） | 21:22 复核 typecheck/test/build 全绿并清理 fetchWithAuth 死代码，提交 `edff977` | 裸 fetch 收口、助手 getHeaders 桥接、基础单测 |
| `T08` | W3 | `claude` | 3 | `feat/issue50-T08` | 21:24 | Done（已合并） | 21:29 复核 AuthService/AuthController diff，提交 `553e533` | 租户 Sa-Token 登录/鉴权/登出/改密/踢下线，移除 Refresh、JwtTokenProvider、IamSessionMapper |
| `T09` | W3 | `claude` | 3 | `feat/issue50-T09` | 21:24 | Done（已合并） | 21:27 复核 diff 与三条验收 grep，提交 `13398e3` | 平台 PLATFORM 登录/解析/踢下线、AuthInterceptor 去 JwtTokenProvider、WebConfig 去 refresh |
| `T11` | W3 | `pi` | 2 | `feat/issue50-T11` | 21:24 | Done（已合并） | 21:27 复核 diff 与 test-compile，提交 `b53b0a0` | kit Redisson 限流/短态存储、JWT codec 密钥收口、模块测试适配 |
| `T13` | W3 | `claude` | 3 | `feat/issue50-T13` | 21:24 | Done（已合并） | 21:38 复核守卫/配置/Schema 测试改动，提交 `561149b` | 4 条防回退守卫、ProductionConfigTest 适配、MySQL 8 Schema 门禁、删除 SchemaDocGenerator |
| `T14` | W3 | `pi` | 2 | `feat/issue50-T14` | 21:24 | Done（已合并） | 21:29 复核测试配置与 33 个集成测试打标，提交 `0604d08` | 测试切 MySQL erp_test+Redis DB1、@Tag(\"integration\")、旧 JWT/InMemory 引用清理 |
| `T15` | W4 | `antigravity` | 4 | 主工作树 | 21:39 | Done（已提交） | 21:47 复核报告与 surefire 报告：8 个核心集成类 49/49 通过；verify-backend/verify-frontend 通过；提交 `4bcb6df` | RedissonConfig 空密码归一化、限流 Lua 公式修复、配置/锁/代登测试适配 |
| `T16` | W5 | `pi` | 2 | 主工作树 | 21:48 | Done（已提交） | 21:54 复核 db-schema 连续生成一致与文档同步，提交 `2627a29` | E2E 配置切 demo-infra-reset、重生成 Schema 文档、同步 6 份权威文档 |

## 验证（基础范围）

- `make generate-db-schema`：静态生成 `docs/generated/db-schema.md` 无漂移；
- `make verify-backend`：纯单测与架构/SQL/POM 静态门禁全绿（免 DB/Redis）；
- `make verify-integration`（基础核心组）：在真实 Docker MySQL 8.0 + Redis 7 上跑通核心鉴权、Redisson、ShedLock、Agent OAuth/MCP 与 Schema 门禁集成测试；
- `make verify-frontend`：Vitest 基础单测 + `vue-tsc` + `vite build` 全绿。

## 风险与回退

- 跨任务接口漂移：`T08` 与 `T09` 在 Wave 3 并行，已在 Spec 中预先锁定 `AuthService` 供 `AuthInterceptor` 调用的方法签名，避免合并编译失败。
- 真实 MySQL/Redis 集成首跑差异：集中由 4 分任务 `T15`（`antigravity`）在主工作树做端到端合流排障。
- 回退方式：每个子任务独立分支提交，按波次合并；任意阶段失败均可按波次回退，不影响主干 `main`。

## 结果（完成时填写）

- 实际结果：T01~T16 全部完成并按 Wave 1~5 合并入 `seraphcxl8521/auth-redis-scheduler-http`（主实现与文档提交至 `2627a29`）。Sa-Token + Redis 双 `StpLogic` 鉴权、Redisson 单连接池、ShedLock JDBC 覆盖 5 个定时任务、前端 axios 双实例、MCP SDK 传递管理、去 H2 真实 MySQL/Redis 分层测试全部落地；全库 97 表（96 张业务表 + 第三方框架表 `shedlock`）。
- 验证证据：
  - `node scripts/generate-db-schema.mjs`（等价 `make generate-db-schema`）：连续执行两次 `docs/generated/db-schema.md` SHA-256 均为 `ddb96507b7d3610635ec710606275eb2c27582c9b70b939cc53f7d5a70c3d517`，输出 `Generated docs/generated/db-schema.md with 97 tables (sha256=9fb69c24b1d71b3ecd73200ee7b96d276111aa2d94e3d916dfe3a7fc2305c65f)`；`rg` 确认无 `sys_user_session` / `plt_platform_session` 且含 `shedlock`。
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend`（T15 实测）：退出码 0，知识包构建 + 全部非 integration 单测与架构/SQL/POM/H2/MCP/RedisTemplate 静态门禁通过。
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='SchemaInitIntegrationTest,Phase1BSecurityInfraIntegrationTest,PasswordChangeIntegrationTest,PlatformIntegrationTest,OutboxIntegrationTest,AgentOAuthIntegrationTest,AgentMcpGatewayIntegrationTest,AssistantIntegrationTest'`（T15 实测）：退出码 0，真实 Docker MySQL 8.0（`erp_test`）+ Redis 7（DB 1）上 8 个核心集成测试类 49/49 通过（surefire 报告逐类复核：7/9/2/5/2/7/6/11）。
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend`（T15 实测）：退出码 0（`vue-tsc --noEmit` + `vite build`）；`pnpm test`（T12/T16 实测）：13 个测试文件 / 57 个用例通过。
  - Wave 3 合并后 `cd backend && mvn -q test-compile`：退出码 0。
- 与计划的偏差：
  - T01 `pi` worker 正常结束回合但未发送 `worker_done`，协调器复核 diff 与验收后结单并提交。
  - T05 删除 `SecurityStateStore` JWT 黑名单接口后，Wave 2 合并态到 Wave 3 合流前存在预期中的跨分支编译窗口（由 T08/T09/T15 收敛）；T15 修复 5 处联调问题：Redisson 空密码归一化、限流 Lua 重试公式、`ProductionConfigTest` 资源读取、分布式锁并发用例、撤销代登 401 断言。
  - T13 将 `erp-bootstrap` 加入 JDBC 白名单，以覆盖 T10 在组合根使用 `JdbcTemplate` 装配 ShedLock Provider。
  - T15 仅跑基础核心集成测试组，T16 复用该证据，未在本轮实际执行 Playwright E2E 回归。
- 遗留技术债：
  - `README.md`、`README-DEMO.md`、`docs/demo-playbook.md`、`docs/demo-operation-manual.md` 仍保留 H2 / 98 表旧描述（不在 T16 独占文件清单内），需后续同步为 Docker MySQL/Redis 与 97 表。
  - 其余历史业务集成测试全量、`make verify-e2e` / `make demo-verify` Playwright 实际回归未运行，建议在 CI 或本地补跑。
  - 本地 Docker 容器 `ld-car-dealer-erp-mysql` / `ld-car-dealer-erp-redis` 在 T15 后保持运行。
