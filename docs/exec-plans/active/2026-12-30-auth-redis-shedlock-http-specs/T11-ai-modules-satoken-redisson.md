# T11：`erp-assistant` / `erp-agent` 接入 `ai-runtime-satoken`

- **所属波次**：Wave 3（与 T08/T09/T13/T14 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：5 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T11`
- **前置依赖**：`T05`、`T07`

## 目标

参照 `ld-distro-dms` 的 `dms-assistant`，在 `erp-assistant` 与 `erp-agent` 中复用 `cxl-ai-copilot-kit` 提供的 `ai-runtime-satoken`（`RedissonRateLimiter` / `RedissonEphemeralStateStore`），并确保 `ErpAgentJwtTokenCodec` 兼容新的 OAuth 签名密钥配置且 `erp-infra` 保持零基础库依赖。

## 独占改动文件

- `backend/erp-assistant/src/main/java/com/ld/cardealer/assistant/spi/ErpAiRateLimiter.java`
- `backend/erp-assistant/src/main/java/com/ld/cardealer/assistant/spi/ErpPrincipalResolver.java`（检查/必要微调，确认与 `TenantContext` + Sa-Token 异步上下文兼容）
- `backend/erp-agent/src/main/java/com/ld/cardealer/agent/spi/ErpEphemeralStateStore.java`
- `backend/erp-agent/src/main/java/com/ld/cardealer/agent/oauth/ErpAgentJwtTokenCodec.java`

## 实施要求

1. **`ErpAiRateLimiter`**：
   - 改为注入 `ObjectProvider<RedissonClient>`，当 `RedissonClient` 可用时委派给 `com.cxl.ai.copilot.satoken.RedissonRateLimiter`（前缀 `erp:ai:rate:`），无 `RedissonClient`（纯单测）时回退 `com.cxl.ai.copilot.core.security.InMemoryRateLimiter`。
2. **`ErpEphemeralStateStore`**：
   - 改为注入 `ObjectProvider<RedissonClient>`，当 `RedissonClient` 可用时委派给 `com.cxl.ai.copilot.satoken.RedissonEphemeralStateStore`（前缀 `erp:agent:state:`），无 `RedissonClient`（纯单测）时回退 `com.cxl.ai.copilot.core.security.InMemoryEphemeralStateStore`。
3. **`ErpAgentJwtTokenCodec`**：
   - 密钥读取优先 `AgentOAuthProperties.getJwtSecret()`（来自 `cxl.ai.oauth.jwt-secret: ${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}`），移除对已废弃 `${erp.jwt.secret}` 的硬依赖（可保留空 fallback 或直接使用 `properties.getJwtSecret()`）；保留附带 `sys_user.token_version (tv)` 的秒级熔断逻辑不变。
4. **`ErpPrincipalResolver`**：确认与 `AuthInterceptor` 写入的 `TenantContext` 协作正常（尤其异步 SSE 线程），不破坏 L0 仅租户后台可见边界。
5. **红线**：`erp-infra` 不得出现任何 `com.cxl.ai` import。

## 基础验收标准

- `cd backend && mvn -q -pl erp-assistant,erp-agent -am test-compile` 编译通过；
- `rg "erp\.jwt\.secret" backend/erp-agent/src/main/java/` 输出为空。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
