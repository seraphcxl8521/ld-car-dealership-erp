# 外部 Agent 调用网关（`erp-agent` · L1 MCP + OAuth 2.1）执行计划

- 状态：Active
- 负责人：待指定
- 开始日期：2026-12-26
- 关联规格/设计/Issue：[产品规格](../../product-specs/agent-mcp-integration.md) · [ADR-015](../../design-docs/015-agent-mcp-gateway-and-oauth.md) · [ADR-007](../../design-docs/007-domain-ontology-and-agent-readiness.md) · [SECURITY.md](../../SECURITY.md)

## 目标

新增第 16 个后端模块 `erp-agent`，基于官方 MCP Java SDK（Spring MVC Streamable HTTP）与 OAuth 2.1 / PKCE 远程授权，为外部 Agent（及未来内置 `erp-assistant` 复用）提供统一 Tool Registry 与首批 4 组 L1 只读洞察工具，同时落地门店子集授权页、已授权应用管理、强制 PII 脱敏、独立限流、全量 `AGENT` 审计与架构边界守卫。

## 背景与约束

- 一期严格限定 **L1 只读洞察**，禁止任何业务表写操作；L4 高危动作物理级不注册。
- 必须保护现有 `erp-assistant`（ADR-011）零业务依赖边界；`erp-agent` 单向只读调用各业务模块查询服务与 `erp-analytics`，禁止业务模块反向依赖 `erp-agent`。
- 新增 2 张持久化表 `agt_oauth_client`、`agt_oauth_grant` 必须严格遵守 ADR-003 7 条强约束并登记 `DataTableRegistry`；上线前并入单一 `V1` 基线并重生成 `docs/generated/db-schema.md`。
- 客户手机号/身份证在 Agent 通道强制脱敏，底价/成本字段沿用 RBAC 裁剪；短时 `auth_code` 复用 `erp-infra` 的 `SecurityStateStore`（Redis/内存双模式）。

## 范围与非目标

- **范围**：
  1. `backend/erp-agent` 模块搭建、官方 MCP Java SDK 依赖验证与 `erp-bootstrap` 装配；
  2. `agt_oauth_client`、`agt_oauth_grant` 表结构（并入 `V1` 基线）、`DataTableRegistry` 登记与 `db-schema.md` 重生成；
  3. OAuth 2.1 / PKCE 完整后端端点（`/.well-known/oauth-protected-resource`、`/.well-known/oauth-authorization-server`、`/oauth/authorize`、`/oauth/token`、受控 `/oauth/register`、`/oauth/revoke`）与已授权应用管理 API；
  4. `frontend-admin` 新增 `/oauth/consent` 授权确认页（含门店子集勾选）及安全中心「已授权 Agent 应用」列表与一键撤销；
  5. 统一 `AgentToolRegistry` + 4 组 L1 只读工具（经营财务分析、VIN 追溯与库存、销售/售后/CRM 单据检索与交车阻塞诊断、帮助知识包检索）+ PII 强制脱敏与分页上限（默认 20 / 最大 50）；
  6. MCP Streamable HTTP 端点（`/mcp`）、可选 REST Tool 端点、独立限流（30/分、1000/天）与全量 `sys_audit_log(actor_type=AGENT)`；
  7. Nginx 反代配置更新、`ModuleBoundaryArchitectureTest` 守卫与全套集成/越权/E2E 测试。
- **非目标**：
  - 不实现 L2 草稿创建与 L3 受控写动作；
  - 不开放 `/platform/*` 平台运营端；
  - 不开放客户明文 PII 解密工具或 Text-to-SQL。

## 步骤

- [ ] **步骤 1：模块脚手架与依赖验证** — 创建 `backend/erp-agent` Maven 模块，验证官方 MCP Java SDK（`io.modelcontextprotocol.sdk:mcp`）与当前 Spring Boot 3.x / Jackson 兼容性，并在 `erp-bootstrap` 装配；同步补充 `ModuleBoundaryArchitectureTest` 对 `erp-agent` 的只读与单向依赖守卫。
- [ ] **步骤 2：数据库基线与数据权限登记** — 在 `V1__init_schema.sql` 增加 `agt_oauth_client` 与 `agt_oauth_grant`（满足 7 条强约束），更新 `DataTableRegistry` 与 Demo 预注册示例客户端，重生成 `docs/generated/db-schema.md`。
- [ ] **步骤 3：OAuth 2.1 / PKCE 与受控 DCR 后端实现** — 实现 RFC 9728 / RFC 8414 发现端点、PKCE 授权码流（`auth_code` 存 `SecurityStateStore` 60s TTL）、Refresh Token 单次轮换、受控 DCR（`localhost` 与白名单域名校验）、`token_version` 秒级熔断、门店子集交集计算与 `TenantContext(actorType=AGENT)` 注入、以及单应用撤销 API。
- [ ] **步骤 4：统一 Tool Registry 与 4 组 L1 只读工具** — 定义 `AgentToolRegistry`（供 MCP 与 REST Tool 共用），封装经营/财务白名单分析、VIN 追溯与库存、订单/交车阻塞诊断/工单/线索检索、帮助知识包检索；统一落实分页上限（默认 20 / 最大 50）、底价字段裁剪与 PII 强制脱敏。
- [ ] **步骤 5：MCP Streamable HTTP 接入、独立限流与全量审计** — 对接官方 MCP Java SDK 暴露 `/mcp` 端点，接入按 `(tenant_id, user_id, client_id)` 维度的独立滑动窗口限流（30/分、1000/天）与全量 `sys_audit_log(actor_type=AGENT)` 记录；更新 Nginx 生产反代配置（关闭 `/mcp` 缓冲）。
- [ ] **步骤 6：前端授权页与已授权应用管理** — 在 `frontend-admin` 新增 `/oauth/consent`（登录态复用 + 门店子集勾选）与安全中心「已授权 Agent 应用」管理与一键撤销页面。
- [ ] **步骤 7：自动化测试与文档收口** — 补齐 OAuth 2.1/PKCE、门店子集越权、跨租户隔离、PII 硬脱敏、底价裁剪、单应用撤销、`token_version` 熔断、MCP 端到端调用、限流与审计测试；更新 `docs/QUALITY_SCORE.md`、`AGENTS.md` 与 `docs/help/` 帮助手册，验证通过后将本计划移入 `completed/`。

## 验证

- 命令或检查：
  - `make verify-backend`（含 `ModuleBoundaryArchitectureTest`、`DataTableRegistry` 校验与新增 `erp-agent` 集成测试）
  - `make verify-frontend`（类型检查、构建与新增授权页/管理页校验）
  - `make build-knowledge`（帮助手册与路由门禁通过）
  - 本地使用 MCP Inspector / 自动化测试客户端端到端验证 `/.well-known/*` → `/oauth/authorize` → `/oauth/token` → `/mcp`（`initialize` / `tools/list` / `tools/call`）
- 预期结果：
  - 所有单元测试、架构守卫、越权与集成测试全部通过；
  - 外部 MCP 客户端可完整走通 OAuth 2.1 授权并仅在勾选门店子集内调用 4 组 L1 只读工具，PII 全部脱敏且审计中心可查到 `actor_type = AGENT` 记录。

## 风险与回退

- **风险**：MCP Java SDK 版本依赖冲突或 Spring MVC Streamable HTTP 传输适配细节差异。
  - **缓解**：在步骤 1 优先用最小 Demo 跑通 `initialize` + `tools/list` + `tools/call`；如遇官方 SDK 与当前 Spring Boot 3.x 存在不可解冲突，及时记录并评估最小 JSON-RPC 2.0 适配兜底。
- **回退**：`erp-agent` 为独立模块且不修改既有业务写链路，生产可通过配置开关 `erp.agent.enabled=false` 一键关闭 `/mcp` 与 `/oauth/*` 端点而不影响任何既有 ERP 功能。

## 结果（完成时填写）

- 实际结果：待执行
- 验证证据：待执行
- 与计划的偏差：待执行
- 遗留技术债：待执行
