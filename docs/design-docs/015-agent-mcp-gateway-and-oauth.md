# ADR-015: 外部 Agent 调用网关（`erp-agent`）、官方 MCP Java SDK 与 OAuth 2.1 委托授权架构

- 状态：Accepted
- 决策日期：2026-12-26
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[Agent 调用产品规格](../product-specs/agent-mcp-integration.md)、[ADR-001 模块化单体与多租户](001-modular-monolith-and-multi-tenancy.md)、[ADR-003 数据库核心模型](003-core-database-model.md)、[ADR-004 全链路操作审计](004-audit-trail-and-traceability.md)、[ADR-006 双 ECS 容器化生产拓扑](006-ecs-oss-docker-production-topology.md)、[ADR-007 领域本体与 Agent 语义层](007-domain-ontology-and-agent-readiness.md)、[ADR-008 数据分析模块](008-data-analytics-and-read-model.md)、[ADR-010 持久层与 SQL 边界](010-persistence-and-sql-boundaries.md)、[ADR-011 ERP 帮助助手](011-ai-help-assistant-and-knowledge-bundle.md)、[ADR-016 接入通用 AI 基础库 `cxl-ai-copilot-kit`](016-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../SECURITY.md)

---

## 1. 背景与问题

随着企业内部与外部 AI Agent（如 Claude Desktop、Cursor、Dify、企微/钉钉 AI 机器人及自研编排平台）普及，4S 店集团管理层、财务、销售与售后人员希望直接在常用 Agent 客户端中安全调用本 ERP 查询经营指标、追溯 VIN 全生命周期、排查交车守卫阻塞原因与检索操作规则；同时，现有内置 `erp-assistant`（L0 帮助问答）未来也需平滑演进到 L1+ 业务问答。

围绕“为本 ERP 增加被 Agent 调用能力”，需要解决四个核心架构问题：
1. **统一契约与协议形态**：如何在不破坏双 ECS 极简部署拓扑（[ADR-006](006-ecs-oss-docker-production-topology.md)）的前提下，既支持标准 MCP 生态（Streamable HTTP），又为传统 Function Calling / 工作流平台与内置 `erp-assistant` 保留统一工具契约。
2. **模块边界保护**：[ADR-011](011-ai-help-assistant-and-knowledge-bundle.md) 与 `ModuleBoundaryArchitectureTest` 强制守护 `erp-assistant` 仅依赖 `erp-common` 与 `erp-infra`；新增业务查询编排不能破坏现有模块依赖守卫或引入跨模块写风险。
3. **身份认证与多门店委托模型**：如何严格落实 [ADR-007](007-domain-ontology-and-agent-readiness.md) 的 `User × Agent` 委托模型，使外部 Agent 通过标准远程授权获取凭证，并在多门店场景下将权限裁剪到员工主动勾选的门店子集，同时支持离职秒级熔断与单应用吊销。
4. **L1 安全护栏与防滥用**：如何杜绝 Text-to-SQL 越权、防止 PII 明文外泄、避免外部 Agent 循环调用导致数据库拖慢或上下文膨胀，并保证每次工具调用可追溯。

---

## 2. 约束

- **一期严格限定 L1 只读洞察**：遵循 [ADR-007](007-domain-ontology-and-agent-readiness.md) 四级权限矩阵，一期仅开放 L1 只读工具；不提供任何业务写操作（L2/L3 留后续阶段），L4 高危动作（财务核销、审批通过、盘点核销、权限变更、反结账）物理级永不注册。
- **PII 硬红线**：Agent 通道强制脱敏客户手机号与身份证号，物理级不注册 `customers/{id}/pii` 解密工具；成本/底价等商业敏感字段严格沿用当前员工的角色权限裁剪。
- **多租户与门店边界不可绕过**：所有工具调用必须在 `TenantContext`（`actorType = "AGENT"`、`delegatedByUserId = userId`）下执行，严禁信任 Agent 传入的 `tenant_id`；门店范围受 `员工当前授权门店 ∩ Token 授权门店子集` 双重约束。
- **数据库规范（ADR-003 / ADR-010）**：新增 `agt_*` 表必须满足 7 条强约束（Snowflake/TSID `BIGINT` 主键、无物理外键、`tenant_id`、非空 `created_at`/`updated_at`、可空 `extra_json`、完整中文表/列注释），并登记至 `DataTableRegistry`；首次生产发布前并入单一 `V1` 基线（发布后走 `V2+` 增量迁移）。
- **零额外运行时进程**：MCP Server 与 OAuth 2.1 端点直接内置于 Spring Boot 模块化单体，不新增独立的 Node/Python 网关服务。

---

## 3. 决策

### 3.1 新增第 16 个后端模块 `erp-agent` 与统一 Tool Registry

在 `backend/` 下新增独立 Maven 模块 `erp-agent`，由 `erp-bootstrap` 统一装配：

```mermaid
flowchart LR
    ExternalAgent["外部 Agent 客户端<br/>(Claude / Cursor / Dify / 企微机器人)"] -->|"HTTPS OAuth 2.1 + MCP Streamable HTTP (/mcp)"| Boot["erp-bootstrap"]
    AdminWeb["frontend-admin<br/>(/oauth/consent + 已授权应用管理)"] -->|"HTTPS /oauth/*"| Boot
    Boot --> Agent["erp-agent (第16模块 · 统一 Tool Registry + MCP + OAuth 2.1)"]
    Agent --> Infra["erp-infra (TenantContext / DataPermission / RateLimiter / Audit / SecurityStateStore)"]
    Agent --> Analytics["erp-analytics (白名单指标查询)"]
    Agent --> ReadFacades["各业务模块只读 Query Service / Facade<br/>(vehicle / sales / aftersales / crm / finance / master)"]
    Agent --> AssistantKnowledge["erp-assistant 帮助知识包只读检索接口"]
    Agent --> AgtTables[("agt_oauth_client<br/>agt_oauth_grant")]
```

- **统一 `AgentToolRegistry`**：每个工具声明唯一名称、中文/英文描述、JSON Schema 入参定义、所需权限/风险等级（`L1_READ`）与执行器；对外优先映射为 MCP Tool，同时可选暴露统一 REST Tool 端点（如 `GET /api/agent/tools`、`POST /api/agent/tools/{name}`），未来内置 `erp-assistant` 升级 L1 时直接复用同一套工具定义。
- **架构守卫（固化到 `ModuleBoundaryArchitectureTest`）**：
  1. `erp-assistant` 仍严格保持仅依赖 `erp-common` 与 `erp-infra`（不破坏 ADR-011 边界）；
  2. 禁止任何业务域模块（`erp-sales`、`erp-vehicle`、`erp-finance` 等）反向依赖 `erp-agent`；
  3. 禁止 `erp-agent` 对非 `agt_*` 业务表执行任何 `INSERT`/`UPDATE`/`DELETE` 操作，业务查询仅允许调用只读服务或白名单查询接口。

### 3.2 引入官方 MCP Java SDK（Spring MVC Streamable HTTP）

- 引入官方 MCP Java SDK（`io.modelcontextprotocol.sdk:mcp` 及其 Spring MVC Streamable HTTP 传输适配），不引入重型 AI 编排框架（Spring AI / LangChain4j）。
- 暴露标准 Streamable HTTP 端点（默认 `/mcp`），支持 `initialize`、`tools/list`、`tools/call`、`ping` 等标准生命周期与能力协商。
- `tools/list` 按当前已认证员工的角色权限动态裁剪可见工具（或无权工具调用时返回标准鉴权错误），避免暴露超出岗位职责的能力。

### 3.3 OAuth 2.1 / PKCE 远程授权、受控 DCR 与门店子集委托

严格遵循 MCP 远程授权规范（RFC 9728 / RFC 8414 / OAuth 2.1 + PKCE S256）：

1. **标准发现与令牌端点**：
   - `GET /.well-known/oauth-protected-resource`：声明受保护资源（`/mcp`）与授权服务器地址；
   - `GET /.well-known/oauth-authorization-server`：声明 `authorization_endpoint`、`token_endpoint`、`registration_endpoint`、`revocation_endpoint`、`code_challenge_methods_supported: ["S256"]` 与支持 Scope（一期 `erp:l1:read`）；
   - `GET /oauth/authorize` & `POST /oauth/authorize/decision`：授权码发放（强制 `PKCE S256`）；
   - `POST /oauth/token`：支持 `authorization_code` 换取 Access Token + Refresh Token 及 `refresh_token` 单次轮换；
   - `POST /oauth/register`：受控动态客户端注册（DCR，RFC 7591）；
   - `POST /oauth/revoke`：按 RFC 7009 撤销令牌/授权。
2. **客户端注册策略（预注册 + 受控 DCR 开关）**：
   - 支持管理员在后台预注册受信任客户端（含 `client_id`、`client_name`、允许的 `redirect_uris`、允许的 `scopes`）；
   - 通过配置项 `erp.agent.oauth.dcr-enabled`（默认受控开启）支持 DCR，但严格校验 `redirect_uri` 必须为 `http://localhost:*`、`http://127.0.0.1:*` 或管理员配置的 HTTPS 白名单域名，并叠加 IP 限流防滥用。
3. **前端授权确认与单应用撤销（`frontend-admin`）**：
   - 新增 `/oauth/consent` 页面：复用员工现有登录态（未登录先跳登录页再回跳），明确展示请求授权的客户端名称、所属租户、只读能力范围（`erp:l1:read`），并允许员工**勾选授权给该 Agent 的门店子集**（默认全选其当前已授权门店）；
   - 在个人安全中心新增「已授权 Agent 应用」管理列表，展示客户端名称、授权门店范围、授权时间、最近调用时间，支持员工本人（及租户管理员）一键撤销单个应用授权。
4. **双保险身份绑定与吊销**：
   - 颁发的 Agent Access Token（JWT）携带 `tid`、`sub`、`act="AGENT"`、`cid`（`client_id`）、`gid`（`grant_id`）、`tv`（`token_version`）、`scopes` 与 `allowed_store_ids`（门店子集）；
   - 请求进入 `/mcp` 或 `/api/agent/**` 时，拦截器依次校验：JWT 签名与过期 → `agt_oauth_grant` 未撤销 → `sys_user.token_version` 一致（离职/改密秒级熔断）→ 计算有效门店交集 `员工当前授权门店 ∩ grant.allowed_store_ids` → 注入 `TenantContext(actorType="AGENT", delegatedByUserId=userId)`。
5. **存储设计**：
   - 新增 2 张持久化表：
     - `agt_oauth_client`：存储预注册与 DCR 客户端元数据（租户可选隔离或全局白名单、回调 URI 白名单、状态等）；
     - `agt_oauth_grant`：存储员工对某客户端的授权记录（`tenant_id`、`user_id`、`client_id`、`scopes`、`allowed_store_ids_json`、`refresh_token_hash`、`status`、`last_used_at`、`revoked_at`、`expires_at` 等）；
   - 短时一次性 `auth_code`（60 秒 TTL，绑定 `code_challenge`、`redirect_uri`、`user_id`、`allowed_store_ids`）复用 `erp-infra` 既有 `SecurityStateStore`（Redis / 内存双模式），消费即删。

### 3.4 首期四组 L1 只读工具与防滥用护栏

- **四组 L1 工具**：
  1. **经营与财务指标分析**：封装 `AnalyticsQueryService`（`OPERATING`/`FINANCE`/`AFTERSALES`/`CRM` 白名单指标查询与下钻）；
  2. **VIN 追溯与整车库存**：按 VIN/SKU/库龄查询在库状态、PDI、合格证状态、单车成本与双口径毛利、VIN 审计时间轴（无底价权限自动裁剪）；
  3. **业务单据只读检索**：销售订单检索、交车守卫阻塞原因诊断、维保工单检索、CRM 线索与关怀任务只读查询；
  4. **ERP 帮助与规则检索**：只读检索 `KnowledgeBundle` 中的业务规则、口径与授权路由。
- **列表防爆与脱敏**：
  - 所有列表类工具强制服务端分页（默认 `size = 20`，上限 `size = 50`，超限自动截断或报错），返回结构化摘要而非整表宽字段；
  - 统一经由 PII 脱敏输出守卫处理，确保返回体不含未脱敏手机号、身份证号或内部密钥。
- **独立限流与全量审计**：
  - 复用 `erp-infra` 双模式滑动窗口限流器，按 `(tenant_id, user_id, client_id)` 维度独立计费与限流（默认 30 次/分钟、1000 次/天，支持 `erp.agent.rate-limit.*` 配置覆盖，超限返回 `429` + `Retry-After`）；
  - 每次 `tools/call` 无论成功或失败均写入 `sys_audit_log`：`actor_type = AGENT`、`delegated_by_user_id = userId`、`action = AGENT_TOOL_<TOOL_NAME>`，记录 `client_id`、脱敏入参摘要、结果状态与耗时。

---

## 4. 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 独立外部 Node/Python MCP 网关转发 REST API | 协议生态库更新快、与后端语言解耦 | 引入额外运维进程，破坏双 ECS 极简拓扑；仍需后端补 OAuth 委托、门店子集裁剪、PII 强制脱敏与全量审计，产生双份维护成本 |
| 仅用个人静态 API Key（PAT）替代 OAuth 2.1 | 实现最简单，无需授权确认页 | 主流远程 MCP 客户端（Claude Desktop 等）原生推荐 OAuth 2.1 / PKCE 一键授权体验，手工复制长期明文 Key 泄露面更大、吊销粒度粗 |
| 开放 Text-to-SQL 或只读 DB 账号给 Agent | 查询灵活度最高 | 极易绕过多租户/门店数据权限与角色字段裁剪，且无法保证双口径毛利、`_cents` 换算与 PII 脱敏一致性（违反 ADR-007） |
| 合并进 `erp-assistant` 并放开其对业务模块依赖 | 少建一个 Maven 模块 | 破坏 ADR-011 确立的 L0 帮助助手零业务依赖隔离红线，后续安全审计边界模糊 |

---

## 5. 影响与验证方式

- **对现有架构的影响**：
  - `backend/pom.xml` 新增第 16 个模块 `erp-agent`，`erp-bootstrap` 引入依赖；`erp-assistant` 依赖边界不变。
  - 新增 2 张 `agt_*` 表（上线前并入单一 `V1` 基线），同步登记 `DataTableRegistry` 并重生成 `docs/generated/db-schema.md`。
  - `frontend-admin` 新增 `/oauth/consent` 授权页与个人安全中心「已授权 Agent 应用」管理视图。
  - Nginx 反向代理配置新增 `/.well-known/oauth-*`、`/oauth/*` 与 `/mcp` 透传（支持 SSE/Streamable HTTP 长连接关闭缓冲）。
- **验证方式**：
  - **架构守卫测试**：`ModuleBoundaryArchitectureTest` 验证无业务模块依赖 `erp-agent`、`erp-agent` 无非 `agt_*` 写 SQL、`erp-assistant` 保持零业务依赖；`DataTableRegistry` 启动校验通过。
  - **OAuth 2.1 / PKCE 与吊销测试**：验证完整 PKCE 授权码流、非法 `redirect_uri` 拦截、Refresh Token 轮换与重放拒绝、单应用撤销立即失效、`sys_user.token_version` 递增秒级熔断。
  - **多租户、门店子集与字段裁剪测试**：验证授权门店子集 `[S1]` 时查询 `[S2]` 被拒；租户 A 令牌不可访问租户 B；无底价角色调 VIN 成本工具时底价字段被裁剪；任意角色均无法通过 Agent 获取明文手机号/身份证号。
  - **MCP 协议、限流与审计测试**：验证 MCP `initialize` / `tools/list` / `tools/call` 端到端通过；列表分页超 50 条被限制；超频返回 `429`；每次工具调用均在 `sys_audit_log` 落库 `actor_type = AGENT` 与 `delegated_by_user_id`。

---

## 6. 演进关联（ADR-016）

本 ADR 确立的 L1 只读边界、OAuth 2.1 / PKCE 与 MCP 协议契约、`erp:l1:read` Scope、`ERP_AGENT_*` 配置与 `agt_oauth_*` 表结构保持不变。自 [ADR-016](016-cxl-ai-copilot-kit-integration.md) 起，`erp-agent` 作为 `cxl-ai-copilot-kit` 的薄适配层运行：MCP 与 OAuth 能力分别接入 `agent-mcp-spring-boot-starter` 与 `agent-oauth-spring-boot-starter`，Agent 专属 SPI 与 `OAuthClientStore` / `OAuthGrantStore` 适配保留在 `erp-agent`，继续基于既有 MyBatis-Plus 表实现。仅供 `frontend-admin` 使用的 3 个 OAuth 内部接口（`/api/agent/oauth/consent-context`、`/api/agent/grants`、`/api/agent/grants/{id}/revoke`）前端 DTO 已对齐基础库通用 `resourceScopes` 模型，对外 OAuth/MCP 协议端点与响应语义不变；`/api/agent/tools` 薄 REST 入口保留。具体取舍见 ADR-016。
