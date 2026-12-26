# erp-agent 对接契约（Wave 1 底座）

本模块为外部 Agent 调用网关提供 Maven 模块、持久层、统一 Tool SPI 与 OAuth 公共 DTO。实现细节见
[ADR-015](../../docs/design-docs/015-agent-mcp-gateway-and-oauth.md) 与
[产品规格](../../docs/product-specs/agent-mcp-integration.md)。

## 配置

`AgentProperties` 绑定 `erp.agent`：

- `erp.agent.enabled`
- `erp.agent.oauth.issuer`
- `erp.agent.oauth.dcr-enabled`
- `erp.agent.oauth.allowed-redirect-hosts`
- `erp.agent.oauth.access-token-ttl-seconds`
- `erp.agent.oauth.refresh-token-ttl-seconds`
- `erp.agent.rate-limit.per-minute`（默认 30）
- `erp.agent.rate-limit.per-day`（默认 1000）

## 持久层

- 实体：`com.ld.cardealer.agent.domain.AgtOauthClient` / `AgtOauthGrant`
- Mapper：`com.ld.cardealer.agent.infrastructure.AgtOauthClientMapper` / `AgtOauthGrantMapper`
- `agt_oauth_client` 支持全局（`tenant_id IS NULL`）或租户级预注册客户端；`client_id` 全局唯一。
- `agt_oauth_grant` 记录员工授权、门店子集、Refresh Token 哈希与撤销状态；`refresh_token_hash` 唯一。

## 统一 Tool SPI

所有 L1 工具实现 `com.ld.cardealer.agent.tool.AgentTool` 并注册为 Spring Bean：

- `name()` / `title()` / `description()` / `riskLevel()`（一期仅 `L1_READ`）
- `inputSchemaJson()`：MCP `Tool.inputSchema` 使用的 JSON Schema 字符串
- `requiredPermissions()`：留空表示已认证员工可见；`role:STORE_GM` 或角色码集合按当前用户角色过滤
- `isVisibleTo(TenantContext.CurrentUser)`：默认基于 `requiredPermissions()` 过滤，可按工具覆盖
- `execute(AgentToolContext, Map<String, Object>)`：返回 `AgentToolResult`

公共组件：

- `AgentToolRegistry`：自动收集所有 `AgentTool` Bean，按当前用户可见性过滤（`visibleTools` / `findVisible`），按名称查找（`find`）。
- `AgentToolContext`：承载 `currentUser`、`clientId`、`grantId`、`allowedStoreIds`。
- `AgentPiiSanitizer`：统一脱敏手机号 / 身份证号，递归清洗 `Map`、`List`、`JsonNode`、DTO / Record。
- `AgentPaginationGuard`：默认 `size = 20`、最大 `size = 50`；`resolve(...)` 超限抛 400，`clamp(...)` 截断到 50。
- `com.ld.cardealer.agent.oauth.AgentAuthContext`：ThreadLocal 保存当前客户端的 `clientId` / `grantId` / `allowedStoreIds` / `scopes`，并提供 `requireStore` 越权检查与 `applyTo(currentUser)` 生成 `actorType = AGENT` 的 `TenantContext.CurrentUser`。

## OAuth / Agent 上下文契约

`com.ld.cardealer.agent.oauth.OAuthModels` 定义跨端 DTO：

- `GET /oauth/authorize` 查询参数：`response_type`, `client_id`, `redirect_uri`, `scope`, `state`, `code_challenge`, `code_challenge_method`（`AuthorizeRequest`）。
- `POST /oauth/authorize/decision` 请求体：`client_id`, `redirect_uri`, `scope`, `state`, `code_challenge`, `code_challenge_method`, `approved`, `allowedStoreIds`（`AuthorizeDecisionRequest`）；响应 `AuthorizeDecisionResponse`（`approved`, `redirectUrl`, `code`, `state`, `error`, `errorDescription`）。
- `GET /api/agent/grants` 响应元素：`GrantView`（`id`, `clientId`, `clientName`, `scopes`, `allowedStoreIds`, `status`, `createdAt`, `lastUsedAt`, `revokedAt`, `expiresAt`）。
- `ConsentContext`：前端 `/oauth/consent` 展示所需的客户端名称、租户名称、权限范围与可选门店（`StoreOption`）。
- `DcrRequest` / `DcrResponse`：RFC 7591 动态客户端注册请求/响应。

## 架构守卫

`ModuleBoundaryArchitectureTest` 强制：

1. `erp-assistant` 仍仅依赖 `erp-common` 与 `erp-infra`，业务模块不得反向依赖 `erp-assistant`（`erp-agent` 只允许单向只读依赖）。
2. 除 `erp-bootstrap` / `erp-common` / `erp-infra` 外，任何模块不得依赖或导入 `erp-agent`。
3. `erp-agent` 仅可对 `agt_oauth_client`、`agt_oauth_grant` 执行 `INSERT` / `UPDATE` / `DELETE`，且禁止直接写 `JdbcTemplate`。
