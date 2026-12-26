# 外部 Agent 调用与 MCP 接入产品规格（L1 只读洞察）

- 状态：Approved
- 最近更新：2026-12-26
- 关联文档：[产品规格索引](index.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-007 领域本体与 Agent 语义层](../design-docs/007-domain-ontology-and-agent-readiness.md)、[ADR-011 ERP 帮助助手](../design-docs/011-ai-help-assistant-and-knowledge-bundle.md)、[ADR-015 外部 Agent 调用网关与 OAuth 2.1 架构](../design-docs/015-agent-mcp-gateway-and-oauth.md)、[SECURITY.md](../SECURITY.md)、[FRONTEND.md](../FRONTEND.md)

---

## 1. 背景、问题与目标用户

4S 店集团管理层、店长、财务与一线业务人员日常已开始使用外部 AI Agent 工具（如 Claude Desktop、Cursor、Dify、企微/钉钉 AI 机器人等）进行经营复盘与日常办公，但现有 ERP 数据与规则仍只能在 Web 后台手工逐页点查，存在以下痛点：
- **跨模块查数繁琐**：复盘一台车的全生命周期（采购、库龄、PDI、交车、双口径毛利、维保履历）或排查交车为何被拦截，需要在多个页面来回切换；
- **缺少标准化、可审计的 Agent 接入通道**：直接导出 Excel 喂给外部模型存在数据滞后、权限失控、客户 PII 泄露与无法审计追溯等严重风险；
- **多门店权限裁剪缺失**：跨店兼岗或集团视角员工希望仅将特定门店的只读权限授权给某个外部 Agent，且离职或不再使用时可随时回收。

### 目标用户

已登录租户后台的各岗位员工（集团管理层、门店总经理、财务、销售顾问、服务顾问、库管、CRM 运营等），在各自既有 RBAC 权限与门店数据范围内，通过外部 Agent 客户端授权调用本 ERP。

---

## 2. 目标与非目标

### Goals（一期目标）
1. 建立统一的工具契约层，优先通过标准 **MCP（Streamable HTTP）** 对外提供受控调用能力（并可选提供等价 REST Tool 端点），同时为后续内置 `erp-assistant` 复用预留统一抽象。
2. 提供符合 MCP 远程规范的 **OAuth 2.1 / PKCE** 授权流，支持预注册客户端与受控 DCR（仅放行 `localhost` 及管理员白名单域名回调）。
3. 在 `frontend-admin` 提供 `/oauth/consent` 授权确认页（支持勾选授权门店子集）及个人安全中心「已授权 Agent 应用」管理与一键撤销。
4. 首批开放 **L1 只读洞察** 四组核心工具（经营财务分析、VIN 追溯与库存、业务单据只读检索、ERP 帮助与规则），强制脱敏客户 PII、严格复用 RBAC/底价字段裁剪、独立限流并全量记录 `actor_type = AGENT` 审计日志。

### Non-goals（一期不做）
- **不开放任何业务写操作**：一期不包含建草稿单（L2）或发起审批/触发关怀提醒（L3），待 L1 稳定运行后按 ADR-007 演进。
- **永不开放 L4 高危动作**：线下到账确认、审批通过、盘点核销、角色权限变更、已关账期间反结账物理级不向 Agent 注册。
- **不开放客户明文 PII 查询**：Agent 通道永不返回未脱敏手机号与身份证号。
- **不开放平台运营端（`/platform/*`）**：一期仅服务租户业务域。
- **不提供自由 SQL / Text-to-SQL 接口**：所有指标与检索必须经由服务端固化口径的只读工具执行。

---

## 3. 前置条件、主流程与业务规则

### 3.1 前置条件
- 员工在目标租户下拥有有效账号（`ACTIVE` 状态）及对应的角色权限与门店授权。
- 外部 Agent 客户端已预注册，或开启受控 DCR 且其 `redirect_uri` 属于 `localhost` / 管理员白名单域名。

### 3.2 主流程

#### 流程 A：外部 Agent OAuth 2.1 发现与门店子集授权
1. **自动发现**：用户在 Claude Desktop / Cursor 等支持远程 MCP 的客户端中配置本 ERP 的 MCP 入口地址（`https://<domain>/mcp`）；客户端拉取 `/.well-known/oauth-protected-resource` 与 `/.well-known/oauth-authorization-server` 获取授权与令牌端点（必要时经 `/oauth/register` 完成受控 DCR）。
2. **登录与授权确认**：客户端携 PKCE `code_challenge (S256)` 跳转浏览器至 `frontend-admin` 的 `/oauth/consent`；若员工未登录则先完成 ERP 登录再自动回跳。
3. **勾选门店子集**：授权页明确展示请求授权的客户端名称、当前租户、申请权限（`erp:l1:read` 只读洞察），并列出员工已授权门店供勾选（默认全选，至少选 1 家或全选）；员工点击“同意授权”后，后端签发 60 秒一次性 `auth_code` 并回调客户端。
4. **换取令牌**：客户端携 `code` + `code_verifier` 调用 `POST /oauth/token` 换取 Access Token 与 Refresh Token；授权记录落库至 `agt_oauth_grant`。

#### 流程 B：MCP 工具发现与受控调用
1. **工具发现**：客户端携带 `Authorization: Bearer <agent_access_token>` 调用 MCP `initialize` 与 `tools/list`，服务端按当前员工权限返回可见的 L1 只读工具清单及 JSON Schema。
2. **工具执行**：客户端发起 `tools/call`，服务端依次执行：
   - 校验 Token 签名、有效期、`agt_oauth_grant` 未撤销、以及 `sys_user.token_version` 未变更；
   - 计算本次有效门店范围：`员工当前授权门店 ∩ grant.allowed_store_ids`；若工具入参指定 `storeId`，校验其必须落在该交集内，否则拒绝；
   - 写入 `TenantContext(actorType = "AGENT", delegatedByUserId = userId)`；
   - 执行 Agent 通道独立限流校验；
   - 调用对应只读服务并执行字段级权限裁剪与 PII 强制脱敏；
   - 写入 `sys_audit_log`（含 `actor_type = AGENT`、`delegated_by_user_id`、客户端 ID、工具名、脱敏入参摘要、结果与耗时）并更新 `agt_oauth_grant.last_used_at`。

#### 流程 C：已授权应用查看与吊销
1. 员工进入 `frontend-admin` 个人安全中心的「已授权 Agent 应用」页面，查看所有已授权客户端的名称、授权门店范围、授权时间与最近调用时间。
2. 员工点击“撤销授权”后，对应 `agt_oauth_grant` 立即置为 `REVOKED`，该客户端持有的 Access Token 与 Refresh Token 立即失效。
3. 当员工离职、被停用或重置密码导致 `sys_user.token_version` 递增时，其名下所有 Agent 授权令牌在下次请求时自动秒级失效。

### 3.3 首期四组 L1 只读工具清单

| 工具组 | 典型工具能力 | 权限与数据口径约束 |
| --- | --- | --- |
| **1. 经营与财务分析** | 查询经营/财务/售后/CRM 白名单指标（复用 `AnalyticsQueryService`）、按门店/品牌/SPU/SKU/月份分组与明细下钻 | 严格复用 `erp-analytics` 角色鉴权与双口径毛利唯一计算入口 |
| **2. VIN 追溯与库存** | 按 VIN 查整车全生命周期（在库状态、库龄、PDI、合格证、成本与双口径毛利、VIN 审计时间轴）；按门店/品牌/库龄检索在库整车 | 无底价权限角色自动裁剪采购底价与毛利敏感字段 |
| **3. 业务单据只读检索** | 检索销售订单与交车守卫阻塞原因诊断；检索售后维保工单状态与费用摘要；检索 CRM 线索与关怀任务状态 | 遵守 `DataPermissionInterceptor`（含 `SELF`/`STORE`/`REGION`/`ALL_TENANT`） |
| **4. ERP 帮助与规则** | 检索 `KnowledgeBundle` 中的操作步骤、业务规则、统计口径与当前用户有权限的站内页面入口 | 与 L0 帮助助手一致，不返回无权限路由 |

### 3.4 核心安全与治理规则
1. **客户 PII 硬脱敏**：所有工具返回的客户手机号（如 `138****1234`）与身份证号（如 `3101**********1234`）强制脱敏，不提供任何明文解密工具。
2. **列表分页上限**：所有列表类工具默认返回 `20` 条，最大允许 `50` 条；超过 `50` 条时服务端拒绝或截断并提示缩小筛选条件。
3. **独立限流**：按 `(tenant_id, user_id, client_id)` 维度限流，默认 `30 次/分钟`、`1000 次/天`（可经配置覆盖），超限返回 HTTP `429` 与 `Retry-After`。
4. **全量审计**：每次工具调用无论成功或失败均记入 `sys_audit_log`，审计中心支持按 `actor_type = AGENT` 筛选与追溯。

### 3.5 异常场景
- **非法回调地址**：未预注册客户端或 DCR 请求携带非 `localhost`/非白名单域名 `redirect_uri`，直接返回 `400 invalid_redirect_uri`。
- **越权查询门店**：工具入参传入不在 `员工当前授权门店 ∩ Token 授权门店子集` 内的 `storeId`，返回标准权限错误并记失败审计。
- **授权已撤销或员工已离职**：请求返回 `401 invalid_token`，客户端按 MCP/OAuth 规范引导重新授权。
- **触发限流**：返回 `429 Too Many Requests` 与 `Retry-After`，不穿透查询数据库。

---

## 4. 验收标准（Given / When / Then）

### AC-1 OAuth 2.1 / PKCE 授权与受控 DCR
- **Given** 外部 MCP 客户端发起标准元数据发现，并使用 `http://127.0.0.1:*/callback` 注册（或使用管理员预注册客户端）；
- **When** 员工在 `/oauth/consent` 勾选门店子集 `[门店A]` 并同意授权，客户端使用 PKCE `code_verifier` 换取 Token；
- **Then** 成功签发 Access Token 与 Refresh Token，`agt_oauth_grant` 正确落库，短时 `auth_code` 消费后二次重放失败；非白名单外部域名回调被拒绝。

### AC-2 门店子集与多租户严格隔离
- **Given** 某集团经理拥有 `[门店A, 门店B]` 权限，但授权给某外部 Agent 时仅勾选了 `[门店A]`；
- **When** 该 Agent 调用库存或经营分析工具查询 `storeId = 门店B` 或尝试伪造其他 `tenant_id`；
- **Then** 服务端拒绝越权查询（返回权限错误），仅允许查询 `[门店A]` 数据；且租户 A 的 Token 无法访问租户 B 的任何数据。

### AC-3 字段级底价裁剪与 PII 硬脱敏
- **Given** 普通销售顾问（无底价权限）与门店财务（有底价与客户 PII 查看权限）分别授权外部 Agent；
- **When** 两者分别通过 Agent 查询 VIN 追溯与销售订单详情；
- **Then** 销售顾问返回结果中不包含采购底价与单车成本字段；且**两个角色**通过 Agent 获取到的客户手机号与身份证号均为脱敏值，不存在可解密明文 PII 的工具。

### AC-4 单应用撤销与离职秒级熔断
- **Given** 员工已授权外部 Agent 客户端 C1 与 C2；
- **When** 员工在安全中心撤销 C1 授权，或管理员停用该员工/递增其 `token_version`；
- **Then** C1 撤销后 C1 立即返回 `401` 而 C2 仍可用；员工 `token_version` 变更后 C1 与 C2 均立即返回 `401`。

### AC-5 四组 L1 工具端到端可用与分页上限
- **Given** 拥有对应业务权限的员工已完成 MCP 授权；
- **When** 外部 Agent 依次通过 `/mcp` 调用经营分析、VIN 追溯、交车阻塞诊断、工单/线索列表与帮助规则检索工具，并尝试请求 `size = 200`；
- **Then** 四组工具均返回符合口径的结构化结果，分页请求被限制在上限 `50` 条内。

### AC-6 独立限流与全量 AGENT 审计
- **Given** 外部 Agent 正常调用工具并随后触发高频调用超过每分钟阈值；
- **When** 管理员在审计中心按 `actor_type = AGENT` 查询；
- **Then** 每次工具调用均有对应审计记录（包含 `delegated_by_user_id`、工具名、脱敏入参摘要与结果），超频请求返回 `429` 与 `Retry-After`。

---

## 5. 成功指标与可观测性

- **接入可用率**：MCP `initialize` 与 `tools/call` 成功率（区分业务鉴权拒绝与 5xx 服务端异常）。
- **调用延迟与体量**：按工具维度的 P50/P95 耗时、单次响应字节数与限流触发次数。
- **安全与审计可观测性**：按租户/应用统计活跃 Agent 授权数、越权拒绝次数与撤销事件，全量纳入审计中心检索。

---

## 6. 依赖、风险与开放问题

- **依赖**：引入官方 MCP Java SDK（`io.modelcontextprotocol.sdk:mcp`）；新增 `erp-agent` 模块与 2 张 `agt_*` 表；`frontend-admin` 新增 `/oauth/consent` 与安全中心管理页；生产 Nginx 放行 `/.well-known/oauth-*`、`/oauth/*`、`/mcp`。
- **风险**：官方 MCP Java SDK 与当前 Spring Boot 3.x / Jackson 版本的依赖兼容性需在搭建模块脚手架时优先验证；Nginx 反向代理 `/mcp` 时若开启响应缓冲可能影响 Streamable HTTP 流式响应（需配置 `proxy_buffering off`）。
- **开放问题**：二期演进至 L2（智能起草草稿单）与 L3（受控审批发起）时的人工二次确认交互（MCP Elicitation vs ERP 站内待确认草稿箱），待一期 L1 稳定后另立规格评审。
