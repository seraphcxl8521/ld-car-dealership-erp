# Phase 1B 生产安全基线与基础设施增强（JWT/Refresh Token、Redis 锁/限流、PII 加密与 MDC 追踪）

- 状态：Completed
- 负责人：Codex（实现） / 主 Agent（独立校验）
- 开始日期：2026-12-19
- 关联规格/设计/Issue：
  - [ARCHITECTURE.md](../../../ARCHITECTURE.md)
  - [docs/SECURITY.md](../../SECURITY.md)
  - [docs/FRONTEND.md](../../FRONTEND.md)
  - [002-external-integrations-and-outbox.md](../../design-docs/002-external-integrations-and-outbox.md)
  - [006-ecs-oss-docker-production-topology.md](../../design-docs/006-ecs-oss-docker-production-topology.md)

## 目标

在不破坏本地 H2 Demo 与 Playwright E2E 零外置中间件可运行性的前提下，落地 `docs/SECURITY.md` 与 `ARCHITECTURE.md` 要求的内生生产安全基线：JWT + Refresh Token 与 `token_version` 秒级踢下线、Redis 分布式锁/限流/黑名单双模式适配（生产 Redis / Demo 内存等价实现）、登录防爆破与滑动窗口限流、PII AES-256-GCM 加密存储与 `traceId` MDC 追踪。

## 背景与约束

- 新增依赖：`spring-boot-starter-data-redis`（用于 `prod`/`local-docker` 连接 Redis 7.x；符合 `ARCHITECTURE.md` 既有选型）。
- 双模式契约：通过 `erp.redis.enabled` 切换（`prod`/`local-docker` 为 `true`，`demo`/H2 测试默认 `false` 走线程安全内存等价实现，且生产配置强制校验 `APP_JWT_SECRET`、`APP_CRYPTO_MASTER_KEY` 非空）。
- 所有新增 Flyway 迁移脚本（`V17__phase1b_security_infra.sql`）必须遵守 6 条建表约束：无 `AUTO_INCREMENT`、无物理外键、所有表/字段带中文 `COMMENT`、索引以 `tenant_id` 为最左前缀，并重新生成 `docs/generated/db-schema.md`。

## 范围与非目标

### 本次范围（Phase 1B）

1. **JWT + Refresh Token + `token_version` 秒级踢下线 + 登出黑名单**
   - `V17__phase1b_security_infra.sql` 为 `sys_user` 增加 `token_version`（默认 1，带中文注释）并为 `sys_user_session` 扩展 refresh token / jti 追踪字段（或兼容复用）。
   - `erp-infra` 新增无额外重依赖的标准 HS256 `JwtTokenProvider`（支持 Access Token 2h、Refresh Token 7d，包含 `jti`/`sub`/`tid`/`sid`/`tv`/`act`）。
   - `AuthService` 升级为签发 `token`（JWT Access Token）+ `refreshToken`（保留响应字段 `token` 兼容既有客户端，新增 `refreshToken`/`expiresInSeconds`）；新增 `POST /api/auth/refresh`；登出将 `jti` 写入 `SecurityStateStore` 黑名单并作废 refresh token；`AuthInterceptor` 校验 JWT 签名、过期时间、黑名单以及 `sys_user.token_version`（不匹配即 401）；提供踢下线/递增 `token_version` 能力。
   - 平台支持代登（`IMPERSONATED`）保持原有只读隔离与有效期控制，不受破坏。
   - 前端 `frontend-admin/src/stores/session.ts` 与 `src/api/client.ts` 持久化 `refreshToken`，遇到 401 时通过单飞刷新队列自动调用 `/api/auth/refresh` 并重放原请求，刷新失败再清理会话跳登录，补 vitest 并发刷新单测。

2. **Redis 分布式锁、黑名单与滑动窗口限流（双模式适配）**
   - `erp-infra` 引入 `spring-boot-starter-data-redis`，定义 `DistributedLock`、`RateLimiter`、`SecurityStateStore` 三个 SPI，提供 Redis 实现（`StringRedisTemplate` + Lua 原子脚本，按 `erp.redis.enabled=true` 激活）与内存等价实现（`erp.redis.enabled=false` 激活）。
   - 在 `application-prod.yml` 与 `application-local-docker.yml` 绑定 `${REDIS_HOST}`、`${REDIS_PORT}`、`${REDIS_PASSWORD}`、`${APP_JWT_SECRET}`、`${APP_CRYPTO_MASTER_KEY}`；在 `ProductionConfigTest` 中补生产配置校验。
   - 在整车锁车/交车（`VehicleService`/`SalesOrderService`）与配件 FIFO 出库/退料/盘点（`AftersalesInventoryService`/`AftersalesStocktakeService`）接入 `DistributedLock`（与数据库锁形成双重防超卖）。
   - 新增登录失败计数锁定（同租户同账号连续 5 次失败锁定 15 分钟）与滑动窗口限流拦截器（超限返回 `429` + `Retry-After`；默认阈值合理，不误伤 E2E 并发，测试中可验证 429）。

3. **PII 库内 AES-256-GCM 加密**
   - `erp-infra` 实现 `PiiCryptoService`（AES-256-GCM 随机 IV + `enc:v1:` 前缀标记，支持密文/历史明文兼容读取，以及 HMAC-SHA256 盲索引哈希用于精确查重）。
   - `erp-master` 客户写入（`CustomerFacade` / `MasterController`）对 `mobile`、`id_card_no` 使用 `PiiCryptoService` 加密落库（并提供兼容历史未加密 seed 数据的平滑解密），列表返回脱敏值、`GET /api/master/customers/{id}/pii` 解密返回明文并记 `SENSITIVE_READ` 审计；CRM 撞单查询兼容密文/哈希匹配。

4. **结构化 MDC 与请求追踪**
   - 新增请求追踪 Filter/Interceptor：读取或生成 `X-Trace-Id`，注入 SLF4J MDC（`traceId`、`tenantId`、`storeId`、`userId`），响应头回传 `X-Trace-Id`，请求结束 `MDC.clear()`；配置 `application.yml` / `application-prod.yml` 日志格式输出 `traceId`/`tenantId`。

5. **测试与文档同步**
   - 新增 `Phase1BSecurityInfraIntegrationTest` 覆盖：JWT 签发与刷新、登出黑名单、递增 `token_version` 秒级踢下线、登录 5 次失败锁定、限流触发 429、分布式锁互斥、PII 加密落库（DB 中无新增明文）+ 解密明文查看、`X-Trace-Id` 透传。
   - 同步更新 `docs/SECURITY.md`、`docs/QUALITY_SCORE.md`、`docs/exec-plans/tech-debt-tracker.md`、`docs/generated/db-schema.md`。

### 非目标
- 不接入真实第三方厂商（AJ-Captcha 外部服务/企微/钉钉/OSS/支付/税控，留待外部联调阶段）。
- 不做 Phase 2 的业务功能扩展（期货/退订退款单/整车采购审批与调拨/IAM 与主数据管理页面）。

## 步骤

- [x] 步骤一：新增 `V17__phase1b_security_infra.sql`、引入 `spring-boot-starter-data-redis` 与 `DistributedLock`/`RateLimiter`/`SecurityStateStore` 双模式实现，并绑定生产配置
- [x] 步骤二：实现 `JwtTokenProvider`、Refresh Token、登出黑名单、`token_version` 踢下线、登录防爆破与限流拦截器，以及前端 401 单飞刷新队列
- [x] 步骤三：在整车与配件库存关键路径接入 `DistributedLock`，实现 `PiiCryptoService` AES-256-GCM 加密与 CRM 撞单兼容，落地 `X-Trace-Id` MDC
- [x] 步骤四：补齐后端/前端测试、重生成 `db-schema.md`、更新权威文档并执行全量验证

## 验证

- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`
- `cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build`
- `make verify-e2e`
- `bash scripts/generate-db-schema.sh`

## 结果（完成时填写）

- 实际结果：已完成 Phase 1B 代码实现与测试补充，保留在 `active/` 等待主 Agent 独立校验后归档。后端新增 `V17__phase1b_security_infra.sql`、`JwtTokenProvider`、`PiiCryptoService`、Redis/内存双模式 `DistributedLock`/`RateLimiter`/`SecurityStateStore`、`TraceIdFilter`、`ApiRateLimitInterceptor`；`AuthService`/`AuthInterceptor`/`AuthController` 升级 JWT + Refresh Token 轮换 + 登出黑名单 + `token_version` 秒级踢下线 + 登录防爆破；前端 `session.ts`/`client.ts` 支持 `refreshToken` 存储与 401 单飞刷新重放；整车与配件关键路径接入分布式锁；客户 PII 加密落库并保留历史明文兼容读取；CRM 撞单支持盲索引/密文兼容。
- 验证证据：见下方全量验证记录（后端 `mvn -q test`、前端 `typecheck/test/build`、`make verify-e2e`、`bash scripts/generate-db-schema.sh`）。
- 与计划的偏差：限流默认阈值调整为登录 300 次/60s/IP、普通 API 读 600 次/10s、写 200 次/10s（可在 `erp.security.*` 覆盖），以保证 14 条 E2E 并发与多测试类复用登录不误伤；`X-Trace-Id` 在 `prod` 与 `local-docker` 已配置日志格式，`demo` 复用 `application.yml` 的清洗格式；`mst_customer` 历史行不做自动迁移，仅读取兼容。
- 遗留技术债：已登记 `TD-013`（AJ-Captcha/高敏配额/告警）与 `TD-014`（历史明文回填与 `crm_lead.mobile`）；生产 Redis 7.x 真实实例锁/限流压测尚未执行。
