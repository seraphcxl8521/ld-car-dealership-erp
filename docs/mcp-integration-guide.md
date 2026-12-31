# MCP 应用接入教程

- 面向读者：需要把外部 Agent 客户端（Claude Desktop、Cursor、Dify、MCP Inspector 或自研工作流）接入本 ERP 的研发、运维与租户管理员
- 当前版本：2026-12-27
- 关联文档：[MCP 接入产品规格](product-specs/agent-mcp-integration.md) · [ADR-015 外部 Agent 调用网关](design-docs/015-agent-mcp-gateway-and-oauth.md) · [授权管理操作手册](help/agent-mcp-integration.md) · [QUALITY_SCORE.md](QUALITY_SCORE.md)

## 1. 接入后能做什么

外部 Agent 通过 MCP Streamable HTTP 远端接入，由员工在浏览器里用 OAuth 2.1 / PKCE 明确授权后，以员工身份调用 8 个 **L1 只读洞察**工具：

| 工具组 | 工具 | 能做什么 |
| --- | --- | --- |
| 经营与财务分析 | `query_analytics_metrics` | 按经营、财务、售后、CRM 白名单口径查询指标与分组明细 |
| VIN 追溯与库存 | `trace_vehicle_by_vin`、`search_vehicle_inventory` | 按 VIN 查全生命周期、最近审计轨迹；按门店/品牌/库龄检索在库整车 |
| 业务单据只读检索 | `search_sales_orders`、`diagnose_delivery_blockers`、`search_aftersales_work_orders`、`search_crm_leads_and_care` | 检索销售订单、诊断交车阻塞、检索售后工单、检索 CRM 线索/关怀任务 |
| ERP 帮助与规则 | `search_erp_help_docs` | 检索帮助知识包中的操作步骤、规则口径与有权限的站内路由 |

**当前不做什么**：不提供任何业务写操作（不建单、不锁车、不改价、不审批、不盘点核销、不调权限）；不提供自由 SQL / Text-to-SQL；不返回明文客户手机号或身份证号；不服务平台运营端（`/platform/*`）。这些限制在服务端执行，不随客户端变化。

## 2. 接入前准备

### 2.1 先确定 MCP 入口地址

MCP 入口地址必须对应实际部署的入口，且 OAuth issuer（`ERP_AGENT_OAUTH_ISSUER`）必须与浏览器访问的入口完全一致：

| 部署方式 | MCP 地址 | 授权确认页地址 | 说明 |
| --- | --- | --- | --- |
| 单机 Docker / 生产 Nginx | `http://<host>:<port>/mcp` 或 `https://<domain>/mcp` | 同源 `/oauth/consent` | 推荐。Nginx 将 `/mcp`、`/.well-known/oauth-*`、`/oauth/authorize`、`/oauth/token`、`/oauth/register`、`/oauth/revoke`、`/oauth/authorize/decision` 反代到后端，`/oauth/consent` 由前端 SPA 提供，同源无跨域问题 |
| 公网 Demo（200 服务器） | `http://8.130.148.16:10010/mcp` | `http://8.130.148.16:10010/oauth/consent` | 当前线上入口，`ERP_AGENT_OAUTH_ISSUER=http://8.130.148.16:10010` |
| 本机 `make demo-up` | `http://localhost:8080/mcp` | `http://localhost:5173/oauth/consent?...` | 仅后端直连调试用；本机前后端分端口且 Vite 未代理 `/oauth/*`，浏览器同意授权需走同源反代（Docker 或 Nginx），否则授权页无法回跳 |

注意：

- `make demo-up` 启动的是本机 Demo（Docker MySQL 8.0 `erp_demo` + Redis 7 DB 0，后端 8080、前端 5173）；`deploy/local/docker-compose.yml` 启动的是 Docker 仿真（Web 入口默认 `http://localhost:8080`，后端容器映射 18080，MySQL/Redis 默认映射 3307/6380 以避免与 Demo 冲突）。两者入口地址不同，客户端配置和 `ERP_AGENT_OAUTH_ISSUER` 必须按实际入口填写。
- 生产环境必须通过 Nginx 暴露 `/mcp` 与 OAuth 端点；`/mcp` 需关闭代理缓冲并放宽超时（`proxy_buffering off`、`proxy_cache off`、`proxy_read_timeout 300s`），否则 Streamable HTTP / SSE 长连接会被缓冲或截断。Nginx 片段见 `deploy/docker/nginx/default.conf.template` 与 `deploy/prod/ecs-app/nginx/erp-https.conf.template`。

### 2.2 环境变量

后端读取以下配置（默认值见 `backend/erp-bootstrap/src/main/resources/application.yml`，模板见 `deploy/local/.env.example` 与 `deploy/prod/ecs-app/.env.example`）：

```bash
ERP_AGENT_ENABLED=true                          # 设为 false 可一键关闭 /mcp 与 OAuth 发现/令牌端点
ERP_AGENT_OAUTH_ISSUER=https://erp.example.com  # 必须等于实际访问入口；生产 profile 必填
ERP_AGENT_DCR_ENABLED=true                      # 是否允许动态客户端注册（DCR）
ERP_AGENT_ALLOWED_REDIRECT_HOSTS=               # DCR 允许的额外 HTTPS 回调域名，逗号分隔
ERP_AGENT_DCR_RATE_LIMIT_PER_MINUTE=30          # POST /oauth/register 的按 IP 限流
ERP_AGENT_DCR_RATE_LIMIT_WINDOW_SECONDS=60
ERP_AGENT_RATE_LIMIT_PER_MINUTE=30              # 工具调用按“租户+用户+客户端”限流
ERP_AGENT_RATE_LIMIT_PER_DAY=1000
```

> 部署提醒：Docker Compose 编排的 `erp-backend.environment` 需要显式注入上述 `ERP_AGENT_*` 变量（`.env` 里的值不会自动进入容器）。本地 Docker 未注入时走 `application.yml` 默认值（issuer `http://localhost:8080`）；生产必须注入 `ERP_AGENT_OAUTH_ISSUER`，否则启动配置不完整。200 服务器的生产 compose 已按此补齐。

### 2.3 账号与客户端

- 员工账号需为 `ACTIVE`、拥有对应门店数据范围与角色权限。
- Demo 预注册客户端：`client_id=demo-mcp-client`，回调白名单为 `http://127.0.0.1:*/callback` 与 `http://localhost:*/callback`，scope `erp:l1:read`。
- 支持 DCR 时，客户端可自助注册，但回调地址只能是 `http://localhost:*`、`http://127.0.0.1:*` 或 `ERP_AGENT_ALLOWED_REDIRECT_HOSTS` 里的 HTTPS 域名。
- 当前没有客户端管理 UI/API；关闭 DCR 时需由运维向 `agt_oauth_client` 预置客户端记录（字段与示例见 [docs/generated/db-schema.md](generated/db-schema.md)）。

## 3. 客户端接入（推荐路径）

### 3.1 支持远程 MCP + OAuth 的客户端

在支持 Streamable HTTP 远端 MCP 的客户端里新增服务器，URL 填 MCP 入口地址（例如 `https://erp.example.com/mcp` 或 `http://8.130.148.16:10010/mcp`），不要手工填写 access token：

1. 客户端请求 `/mcp`，收到 `401` 与 `WWW-Authenticate: Bearer resource_metadata="<issuer>/.well-known/oauth-protected-resource"`，再拉取 `/.well-known/oauth-protected-resource` 与 `/.well-known/oauth-authorization-server`。
2. 客户端打开浏览器到 `/oauth/authorize`（未使用预注册客户端时先调用 `/oauth/register` 获取 `client_id`），携带 PKCE `code_challenge` 与 `S256`。
3. 浏览器展示 ERP 授权确认页 `/oauth/consent`。若未登录，先登录 ERP 账号；登录后回到确认页。
4. 在确认页核对客户端名称、租户与 `erp:l1:read` 权限，勾选允许该 Agent 查询的门店（至少 1 家，可全选/反选），点击“同意授权”。
5. 客户端回调收到一次性 `code`，用 `code_verifier` 调用 `/oauth/token` 换取 `access_token` 与 `refresh_token`。
6. 客户端携带 `Authorization: Bearer <access_token>` 调 `/mcp`：`initialize` → `notifications/initialized` → `tools/list` → `tools/call`。

常见客户端配置方式（仅示意字段，具体语法以客户端版本为准；本轮未对 Claude Desktop / Cursor 实机验证）：

```json
{
  "mcpServers": {
    "ld-car-dealer-erp": {
      "url": "https://erp.example.com/mcp"
    }
  }
}
```

若客户端只支持 stdio 本地命令，可用通用桥接工具 `mcp-remote` 连接远端 Streamable HTTP：

```bash
npx -y mcp-remote https://erp.example.com/mcp
```

桥接方式需要本机可访问浏览器并完成同源授权页。建议先用第 4 节的 curl/Python 流程验证后端与 issuer，再接入客户端。

## 4. 手工走通 OAuth 2.1 + PKCE 与 MCP

下面的命令适用于任何已部署的入口，只需设置 `BASE`。示例假设回调为 `http://127.0.0.1:8787/callback`（需使用支持该回调的客户端，或通过 DCR 注册）。

```bash
export BASE=https://erp.example.com      # 200 服务器则改为 http://8.130.148.16:10010
export CLIENT_ID=demo-mcp-client
export REDIRECT_URI=http://127.0.0.1:8787/callback
export SCOPE=erp:l1:read
```

### 4.1 发现文档与未授权挑战

```bash
curl -s "$BASE/.well-known/oauth-protected-resource" | jq .
curl -s "$BASE/.well-known/oauth-authorization-server" | jq .
curl -i -X POST "$BASE/mcp" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"guide","version":"1.0"}}}'
```

预期：两个 well-known 返回 200；未带 token 的 `/mcp` 返回 401，并带 `WWW-Authenticate: Bearer resource_metadata="<BASE>/.well-known/oauth-protected-resource"`。

### 4.2 动态客户端注册（DCR，可选）

已有预注册 `client_id` 时跳过；开启 DCR 时可自助注册：

```bash
curl -s -X POST "$BASE/oauth/register" \
  -H 'Content-Type: application/json' \
  -d '{
    "client_name": "My Agent Client",
    "redirect_uris": ["http://127.0.0.1:8787/callback"],
    "grant_types": ["authorization_code", "refresh_token"],
    "response_types": ["code"],
    "token_endpoint_auth_method": "none",
    "scope": "erp:l1:read"
  }' | tee /tmp/erp-dcr.json | jq .
export CLIENT_ID=$(jq -r '.client_id' /tmp/erp-dcr.json)
```

预期：返回 201 与 `client_id`（以 `dcr_` 开头）；使用非白名单 HTTPS 域名回调会返回 400 `invalid_redirect_uri`。

### 4.3 登录 ERP 并生成 PKCE

`/oauth/authorize/decision` 需要员工登录态。先取 ERP access token（Demo 统一密码见 [Demo 操作手册](demo-operation-manual.md)，这里不写任何明文密码）：

```bash
export ERP_PASSWORD='<输入 Demo 统一密码>'   # 不要写入脚本或提交到 Git
export ERP_TOKEN=$(curl -s -X POST "$BASE/api/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"tenantId\":\"1001\",\"username\":\"admin-a\",\"password\":\"$ERP_PASSWORD\"}" | jq -r '.data.token')
```

生成 PKCE `code_verifier` 与 `S256` `code_challenge`：

```bash
openssl rand -base64 48 | tr '+/' '-_' | tr -d '=' | tr -d '\n' > /tmp/erp-verifier
export CODE_VERIFIER=$(cat /tmp/erp-verifier)
export CODE_CHALLENGE=$(printf '%s' "$CODE_VERIFIER" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')
```

### 4.4 生成授权页链接并提交授权决定

客户端通常会打开 `/oauth/authorize?...`；这里直接调用授权确认上下文与决定接口（与授权页调用相同）：

```bash
curl -s -G "$BASE/api/agent/oauth/consent-context" \
  -H "Authorization: Bearer $ERP_TOKEN" \
  --data-urlencode "clientId=$CLIENT_ID" \
  --data-urlencode "redirectUri=$REDIRECT_URI" \
  --data-urlencode "scope=$SCOPE" \
  --data-urlencode "state=demo-state" | jq .
```

确认返回的 `availableStores`（例如 `1101`、`1102`、`1103`）；下面只勾选 `1101`，用来验证门店子集：

```bash
export CODE=$(curl -s -X POST "$BASE/oauth/authorize/decision" \
  -H "Authorization: Bearer $ERP_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{
    \"clientId\": \"$CLIENT_ID\",
    \"redirectUri\": \"$REDIRECT_URI\",
    \"scope\": \"$SCOPE\",
    \"state\": \"demo-state\",
    \"codeChallenge\": \"$CODE_CHALLENGE\",
    \"codeChallengeMethod\": \"S256\",
    \"approved\": true,
    \"allowedStoreIds\": [1101]
  }" | jq -r '.data.code')
```

浏览器方式下，建议先用 `GET /oauth/authorize` 在浏览器打开授权页并由人工点击“同意授权”，这样也能验证 `/oauth/consent` 前端页面、登录回跳与门店勾选。

### 4.5 换取 Token 与刷新

```bash
curl -s -X POST "$BASE/oauth/token" \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode "grant_type=authorization_code" \
  --data-urlencode "code=$CODE" \
  --data-urlencode "redirect_uri=$REDIRECT_URI" \
  --data-urlencode "client_id=$CLIENT_ID" \
  --data-urlencode "code_verifier=$CODE_VERIFIER" > /tmp/erp-token.json
export AGENT_TOKEN=$(jq -r '.access_token' /tmp/erp-token.json)
export REFRESH_TOKEN=$(jq -r '.refresh_token' /tmp/erp-token.json)
jq '{token_type, expires_in, scope}' /tmp/erp-token.json
```

预期：`token_type=Bearer`、`expires_in=3600`（默认）、`scope=erp:l1:read`。授权码 60 秒内一次性使用；重复用同一 `code` 会返回 400 `invalid_grant`。

刷新令牌是单次轮换：

```bash
curl -s -X POST "$BASE/oauth/token" \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode "grant_type=refresh_token" \
  --data-urlencode "refresh_token=$REFRESH_TOKEN" > /tmp/erp-refresh.json
```

不要把 `code`、`access_token`、`refresh_token` 写入日志或提交到 Git。

### 4.6 调用 MCP：initialize、tools/list、tools/call

```bash
# initialize
curl -s -X POST "$BASE/mcp" \
  -H "Authorization: Bearer $AGENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"guide","version":"1.0"}}}' | jq .

# initialized 通知（202/204，无 JSON 响应体也可）
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/mcp" \
  -H "Authorization: Bearer $AGENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","method":"notifications/initialized"}'

# tools/list
curl -s -X POST "$BASE/mcp" \
  -H "Authorization: Bearer $AGENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' \
  | jq '.result.tools[].name'

# tools/call
curl -s -X POST "$BASE/mcp" \
  -H "Authorization: Bearer $AGENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"search_erp_help_docs","arguments":{"query":"交车","limit":2}}}' | jq .
```

预期：`initialize` 返回 `serverInfo.name=ld-car-dealership-erp`、`protocolVersion=2025-03-26`；`tools/list` 返回 8 个工具；`tools/call` 的 `result.isError=false`，`result.content[0].text` 是字符串化的 JSON（包含 `success`、`message`、`data`）。

如果客户端只传 `Accept: text/event-stream`，服务端会按 SSE 返回 `event: message\ndata: {...}\n\n`。调用失败时有两种形态：

- JSON-RPC 错误（`error.code` + `error.message`）：鉴权、参数 JSON 格式或工具不存在等。
- `result.isError=true` + 中文错误文本：工具业务校验失败（例如 `size must not exceed 50`、门店不在授权子集、VIN 不存在）。

## 5. 8 个工具的参数与调用示例

所有工具都以 `POST /mcp` 的 `tools/call` 调用；返回 `result.content[0].text` 为 JSON 字符串，其中 `data` 是业务数据。金额字段均以“分”为单位（如 `vehicleSalePriceCents`、`purchasePriceCents`）。

### 5.1 `query_analytics_metrics` — 经营/财务分析

必填：`domain` 与 `metricCodes`；`filters.period` 使用 `YYYY-MM`；`groupBy` 支持 `NONE/STORE/BRAND/SPU/SKU/MONTH`；`marginCaliber` 支持 `SNAPSHOT/DYNAMIC`（仅财务域）。

```json
{
  "domain": "OPERATING",
  "metricCodes": ["DELIVERY_COUNT", "INVENTORY_TOTAL"],
  "groupBy": "STORE",
  "filters": {"period": "2026-12", "storeId": 1101}
}
```

权限：财务域需要财务分析查看权限；售后/CRM 域遵循各自角色权限；无权限时返回 `isError=true` 的中文错误。白名单指标编码可从 `AnalyticsQueryService` 或前端分析页查看。

### 5.2 `trace_vehicle_by_vin` — VIN 全生命周期

```json
{"vin": "VIN-LYNKCO-03-001"}
```

返回 `vehicle`、`salesOrders`、`deliveries`、`auditTrail`；有底价/成本权限的角色额外得到 `costAndMargin` 与 `vehicle.purchasePriceCents`，普通销售顾问看不到这些字段。

### 5.3 `search_vehicle_inventory` — 在库整车检索

```json
{"storeId": 1101, "brandId": 3501, "status": "IN_STOCK", "minAgeDays": 30, "page": 1, "size": 20}
```

`storeId` 必须在授权的门店子集内；`size` 最大 50；默认返回未交付车辆，列表含库龄与 `ageWarning`（`NORMAL/WARNING/DANGER`）。

### 5.4 `search_sales_orders` — 销售订单检索

```json
{"storeId": 1101, "orderNo": "SO-DEMO-SIGNED-001", "size": 20}
```

可按 `orderNo`、`status`、`keyword` 过滤；返回客户姓名与脱敏手机号/身份证号、成交价、已收金额、状态与交车时间。

### 5.5 `diagnose_delivery_blockers` — 交车阻塞诊断

`orderId` 与 `orderNo` 二选一：

```json
{"orderId": 7101}
```

返回 `canDeliver`、`blockerCount` 与逐项 `blockers`（`checkItem`、`currentStatus`、`reason`、`suggestedRole`），覆盖 PDI、合同、收款、按揭批复、合格证与 `SPECIAL_DELIVERY` 特批。纯只读，不会触发任何写动作。

### 5.6 `search_aftersales_work_orders` — 售后工单检索

```json
{"storeId": 1101, "status": "SETTLED,CLOSED", "page": 1, "size": 20}
```

可按 `workOrderNo`、`vin`、`status`（逗号分隔）过滤；返回工单号、状态、车牌、VIN、客户脱敏手机号与工时/配件/应收金额（分）。

### 5.7 `search_crm_leads_and_care` — CRM 线索与关怀任务

`type` 必填，取 `LEADS` 或 `CARE_TASKS`：

```json
{"type": "LEADS", "storeId": 1101, "keyword": "周", "page": 1, "size": 20}
```

线索返回中的 `mobile` 与关怀任务中的客户手机号均为脱敏值（如 `138****1001`），不存在明文 PII 解密工具。

### 5.8 `search_erp_help_docs` — 检索 ERP 帮助

```json
{"query": "交车", "module": "sales", "limit": 3}
```

`module` 可选；`limit` 默认 5、最大 10。返回命中的帮助章节摘要与当前账号有权限打开的站内路由。

## 6. 权限、门店子集与数据安全

- **授权门店交集**：实际可查询范围 = 员工当前授权门店 ∩ 授权时勾选的门店子集。管理员 `admin-a` 拥有三店权限，但授权页只勾选 `1101` 时，查询 `storeId=1102` 会返回 `isError=true`，文本为 `无权调用该工具：Store is outside the authorized Agent store subset`。
- **角色裁剪**：底价/成本字段复用现有角色权限；PII 强制脱敏对所有角色生效，包括集团财务。
- **多租户隔离**：Token 绑定 `tenant_id`；租户 A 的 Token 查租户 B 的 VIN 只会得到“工具不存在：Vehicle not found”。
- **分页上限**：所有列表工具 `size` 默认 20、最大 50；`size=200` 会被拒绝（`请求参数错误：size must not exceed 50`）。
- **审计**：每次 `tools/call`（成功或失败）都写入 `sys_audit_log`，`actor_type=AGENT`、`delegated_by_user_id=员工ID`、动作 `AGENT_TOOL_<工具名大写>`，摘要含 `clientId`、结果、耗时与脱敏入参。
- **限流**：按 `(tenant_id, user_id, client_id)` 独立限流，默认 30 次/分钟、1000 次/天，超限返回 HTTP 429 与 `Retry-After`（JSON 体 `{"code":429,"message":"..."}`）。
- **客户端注册**：DCR 开启时按 IP 限流 `/oauth/register`（30 次/分钟，返回 429）；仅允许 localhost/127.0.0.1 或白名单 HTTPS 回调。

## 7. 授权管理、撤销与审计查询

### 7.1 在 ERP 页面操作

- 员工登录后进入 `/settings/agent-grants`（侧栏“已授权 Agent 应用”）：查看客户端、授权门店、状态、授权时间、最近调用时间；点击“撤销授权”立即吊销该应用（access/refresh 均失效）。
- 授权确认页 `/oauth/consent`：员工可调整授权门店，未选任何门店不能同意。

### 7.2 通过 API 撤销/查询（供自动化与排障）

```bash
# 查看本人授权
curl -s "$BASE/api/agent/grants" -H "Authorization: Bearer $ERP_TOKEN" | jq .

# 撤销某条授权（grantId 来自上面的返回）
curl -s -X POST "$BASE/api/agent/grants/<grantId>/revoke" \
  -H "Authorization: Bearer $ERP_TOKEN" | jq .

# 查 AGENT 审计（需审计查看权限，如 admin-a）
curl -s -G "$BASE/api/audit-logs" \
  -H "Authorization: Bearer $ERP_TOKEN" \
  --data-urlencode "actorType=AGENT" \
  --data-urlencode "action=AGENT_TOOL_QUERY_ANALYTICS_METRICS" \
  --data-urlencode "page=1" --data-urlencode "size=20" | jq .
```

### 7.3 RFC 7009 撤销与失效语义

```bash
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/oauth/revoke" \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode "token=$REFRESH_TOKEN"
```

撤销后原 access token 访问 `/mcp` 返回 401 `{"error":"invalid_token","error_description":"Agent grant is revoked or expired"}`。员工被停用、改密或 `token_version` 变化时，其所有 Agent 令牌在下一次请求时立即失效（401）。

## 8. 一键关闭与部署检查

- **全局关闭**：在部署的 `.env` 设置 `ERP_AGENT_ENABLED=false` 并重启 `erp-backend`，`/mcp` 返回 503，发现端点返回 404；已授权记录保留但全部不可调用。
- **Nginx 必须包含**：
  - `/.well-known/oauth-*` 与 `/oauth/authorize|authorize/decision|token|register|revoke` 反代到后端；
  - `/mcp` 反代到后端，关闭缓冲、`proxy_http_version 1.1`、`proxy_set_header Connection ""`、`proxy_read_timeout 300s`；
  - `/oauth/consent` 留在前端 `try_files` 回退，不能被 `/oauth/` 前缀误代理到后端。
- **生产环境**：`ERP_AGENT_OAUTH_ISSUER` 必须等于用户实际访问的 HTTPS 域名，且该域名与证书一致；否则发现文档中的端点、客户端回调与同意页会不一致。
- **数据库**：新环境使用单一 `V1`（含 `agt_oauth_client`、`agt_oauth_grant`）；已有库升级不要修改已发布的 `V1`，按发布规范追加 `V2+` 迁移或重建 Demo 库。

## 9. 排障

| 现象 | 可能原因 | 处理 |
| --- | --- | --- |
| 访问 `/mcp` 返回 401 `Missing bearer token` | 未带 Bearer 或客户端没有走 OAuth | 先按 `WWW-Authenticate` 的 `resource_metadata` 拉取发现文档，再走 OAuth 2.1 |
| 发现文档里的 issuer 不是当前域名 | `ERP_AGENT_OAUTH_ISSUER` 配错或未注入容器 | 改成实际访问的 scheme+host+port，重启后端；不要混用 `http://localhost:8080` 与 `http://8.130.148.16:10010` |
| 授权确认页 404 或“无法完成授权” | 本机 Demo 前后端分端口；或回调地址不在白名单 | 使用同源 Nginx/Docker 入口；DCR 回调用 `http://127.0.0.1:<port>/callback` 或白名单 HTTPS 域名 |
| `POST /oauth/register` 返回 400 `invalid_redirect_uri` | 回调域名不是 localhost/127.0.0.1 且不在 `ERP_AGENT_ALLOWED_REDIRECT_HOSTS` | 改用本地回调或把域名加入白名单 |
| 授权码/刷新令牌返回 400 `invalid_grant` | 授权码过期（60s）或已使用；refresh 已轮换或授权已撤销 | 重新走授权流程；刷新只使用最新 refresh token |
| 调用工具返回 `isError=true`，文本含 `Store is outside the authorized Agent store subset` | `storeId` 不在授权页勾选的门店子集 | 重新授权并勾选该门店，或不传 `storeId` 使用授权范围 |
| 调用工具返回 `isError=true`，文本含 `size must not exceed 50` | 列表 `size > 50` | 改为 20–50 或分页 |
| 返回 HTTP 429 + `Retry-After` | 工具调用触发每分钟/每日限流，或 DCR 注册过频 | 按 `Retry-After` 等待；检查 `ERP_AGENT_RATE_LIMIT_*` |
| 工具返回 `isError=true`，文本含“工具不存在” | 业务对象不存在、无权查看、或工具名拼写错误 | 先用 `tools/list` 确认工具名；确认真实 VIN/订单号与角色权限 |
| 撤销后仍能调用 | 用了旧 token 缓存，或撤销的是另一条 grant | 确认 `/api/agent/grants` 状态为 `REVOKED`；重新读取授权列表；确认员工 `token_version` |
| 真实客户端连不上、HTTP 200 但响应被截断 | Nginx 对 `/mcp` 做了缓冲/超时过短，或客户端不支持 Streamable HTTP | 对照生产 Nginx 模板关闭缓冲并把超时放宽到 300s；确认客户端支持 Streamable HTTP（不是仅旧版 SSE 客户端） |

## 10. 验证记录与当前边界

- 2026-12-27 已在 `http://8.130.148.16:1080` 真实公网入口验证：发现文档、`/oauth/consent` 200、未授权 `/mcp` 401、DCR 201、`admin-a` PKCE 授权换取 token、`initialize`、`tools/list`（8 个工具）、8 个工具成功调用、门店越权拒绝、`size=200` 拒绝、`sales-a1` 与 `gfinance-a` 底价裁剪差异、手机号硬脱敏、跨租户 VIN 拒绝、Refresh 单次轮换、撤销后 401、每分钟 30 次限流 429 与 `AGENT` 审计查询。详见 [docs/QUALITY_SCORE.md](QUALITY_SCORE.md)。
- 2026-12-29 公网入口已迁移至 `http://8.130.148.16:10010`，已验证首页、`/login`、`/oauth/consent` 返回 200，OAuth discovery 的 resource/issuer 指向 10010，Demo `sales-a1` 登录与帮助助手在线模式正常，`GET /mcp` 返回预期 405；完整 MCP 工具调用流程尚未在新端口重跑，沿用 2026-12-27 的 1080 端口验证记录。
- 尚未在真实 Claude Desktop / Cursor / Dify 中逐客户端验证；当前验证基于 HTTP 协议级客户端与自动化脚本。
- `make demo-up`（5173/8080 分端口）只适合后端协议调试；要完整走浏览器授权确认页，请使用同源 Nginx/Docker 部署（例如 `deploy/local` 或 200 服务器）。
- 当前没有客户端管理 UI/API；关闭 DCR 时需要通过运维预置 `agt_oauth_client` 记录。
- 未开放 L2/L3/L4 写操作、自由 SQL、明文 PII、平台运营端；后续若开放会先更新产品规格与安全基线。

## 11. 相关文档

- [MCP 接入产品规格（L1 只读洞察）](product-specs/agent-mcp-integration.md)
- [ADR-015：外部 Agent 调用网关、MCP Java SDK 与 OAuth 2.1](design-docs/015-agent-mcp-gateway-and-oauth.md)
- [外部智能体接入与授权管理操作手册（面向员工）](help/agent-mcp-integration.md)
- [安全基线：外部 Agent 调用](SECURITY.md)
- [部署与 Nginx 配置说明](../deploy/README.md)
- [数据库结构快照](generated/db-schema.md)
