# T07：Sa-Token 双 `StpLogic` 骨架与 `application*.yml` 切换

- **所属波次**：Wave 2（与 T05/T06/T10/T12 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：5 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T07`
- **前置依赖**：`T01`

## 目标

参照 `ld-distro-dms` 的 `IamStpKit` / `IamSaTokenConfiguration`，建立租户与平台双通道 Sa-Token 骨架、`StpInterface` 权限桥接与全环境 `application*.yml` 配置切换。

## 独占改动文件

- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/ErpStpKit.java`（新增，放 `erp-infra` 以便 `erp-iam`、`erp-platform`、`erp-assistant` 单向复用，零 `cxl-ai` 依赖）
- `backend/erp-iam/src/main/java/com/ld/cardealer/iam/config/SaTokenConfiguration.java`（新增）
- `backend/erp-iam/src/main/java/com/ld/cardealer/iam/config/ErpStpInterface.java`（新增）
- `backend/erp-bootstrap/src/main/resources/application.yml`
- `backend/erp-bootstrap/src/main/resources/application-demo.yml`
- `backend/erp-bootstrap/src/main/resources/application-local-docker.yml`
- `backend/erp-bootstrap/src/main/resources/application-prod.yml`

## 实施要求

1. **`ErpStpKit`**（定义清晰的跨任务契约，供 `T08`、`T09`、`T11` 使用）：
   - 暴露两套隔离 `StpLogic`：
     - `ErpStpKit.TENANT`（`loginType = "tenant"`，配置 `tokenName = "Authorization"`、`tokenPrefix = "Bearer"`、`isReadCookie = false`、`isReadBody = false`、`isConcurrent = true`、`isShare = false`、`timeout = 604800`、`activeTimeout = 7200`）；
     - `ErpStpKit.PLATFORM`（`loginType = "platform"`，配置 `tokenName = "Authorization"`、`tokenPrefix = "Bearer"`、`isReadCookie = false`、`isReadBody = false`、`isConcurrent = true`、`isShare = false`、`timeout = 43200`、`activeTimeout = -1`）；
   - 提供 Token-Session 字段常量与读写静态工具方法：`TENANT_ID_KEY = "tenantId"`、`CURRENT_STORE_ID_KEY = "currentStoreId"`，`setTenantSessionAttrs(token, tenantId, storeId)`、`getTenantId(token)`、`getCurrentStoreId(token)`、`updateCurrentStoreId(token, storeId)`、`registerToSaManager()`。
   - **注意**：静态初始化只构造配置对象，不在类加载期访问 `SaTokenDao` / `SaTokenContext`（在 `SaTokenConfiguration` 启动时注册回 `SaManager`）。
2. **`ErpStpInterface`**：实现 `cn.dev33.satoken.stp.StpInterface`，从 `TenantContext.peek()`（或按 loginType 区分）返回当前用户角色码列表与权限码列表，为后续注解鉴权铺路。
3. **`application*.yml` 切换**：
   - `application.yml`：移除 `erp.redis.enabled` 与 `erp.jwt.access-ttl-seconds` / `refresh-ttl-seconds`；增加基础 `sa-token:` 配置（`is-print: false`、`is-read-cookie: false`、`token-prefix: Bearer`）；将 `cxl.ai.oauth.jwt-secret` 改为 `${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET:}}`；
   - `application-demo.yml`：**移除 H2 配置与 Redis 自动配置排除**，改为连本地 Docker MySQL `erp_demo`（`jdbc:mysql://${DEMO_DB_HOST:127.0.0.1}:${DEMO_DB_PORT:3306}/${DEMO_DB_NAME:erp_demo}...`）+ Redis DB `0`（`${DEMO_REDIS_HOST:127.0.0.1}` / `${DEMO_REDIS_PORT:6379}` / `${DEMO_REDIS_PASSWORD:}`），配置非生产默认 `ERP_AGENT_OAUTH_JWT_SECRET`；
   - `application-local-docker.yml`：移除 `erp.redis.enabled` 与旧 `erp.jwt`，更新 `cxl.ai.oauth.jwt-secret`；
   - `application-prod.yml`：移除 `erp.redis.enabled` 与旧 `erp.jwt`，`cxl.ai.oauth.jwt-secret: ${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}`（无明文默认回退），保持 `REDIS_HOST`/`REDIS_PORT`/`REDIS_PASSWORD`/`APP_CRYPTO_MASTER_KEY` 必填占位符。

## 基础验收标准

- `rg "h2\.Driver|jdbc:h2|RedisAutoConfiguration|erp\.redis\.enabled" backend/erp-bootstrap/src/main/resources/` 输出为空；
- `ErpStpKit` 编译通过且 `erp-infra` 不依赖 `com.cxl.ai:*`。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
