# LD Car Dealer ERP Demo

一个可在本机启动的 4S 店 ERP 垂直切片，跑通：

`采购入库 → VIN 在库 → 锁车建单 → 线下转账出纳复核 → PDI 合格 → 交车转档`

最新版加入 ADR-007 守卫：交车必须校验已签合同、PDI、应收与合格证；支持店长 + 财务双审批的 `SPECIAL_DELIVERY`（按揭尾款 `FINANCE_BALANCE` / 合格证延期 `CERT_DEFERRED`）、会计期间守卫、单车成本账本与双口径毛利、门店品牌授权校验、声明式数据权限，以及 Agent 委托审计字段。

同时提供 ERP 帮助助手（L0 只读使用问答）：登录后点击页面顶栏“AI助手”按钮打开抽屉，可查询操作步骤、规则口径与拦截排查，并获得当前角色有权限打开的站内跳转卡片。未配置外部模型时自动使用离线知识检索。

2026-12-27 新增 `erp-agent` 外部 Agent 网关：支持远端 MCP（Streamable HTTP `/mcp`）、OAuth 2.1 / PKCE 与受控 DCR、8 个 L1 只读工具、门店子集授权、强制 PII 脱敏、独立限流与全量 `AGENT` 审计。接入步骤与客户端配置见 [MCP 应用接入教程](docs/mcp-integration-guide.md)。

## 本机环境

已使用以下版本验证：

- JDK 21.0.13.1
- Maven 3.10.3
- Node.js 24.16.0
- pnpm 11.22.0
- Docker（本地 Demo 通过 `docker-compose.demo.yml` 复用 `deploy/compose/base.yml` 启动 MySQL 8.0 与 Redis 7）

首次使用：

```bash
brew install openjdk@21 maven
```

## 启动

```bash
make demo-up
```

打开 `http://localhost:5173`。

操作步骤与账号见 [Demo 操作手册](docs/demo-operation-manual.md)，5 个演示故事、话术与离线 HTML 演示页见 [Demo 演示流程](docs/demo-playbook.md)。

默认演示账号：

| 账号 | 租户 | 用途 |
|---|---|---|
| `sales-a1` | 1001 | 销售顾问，建单、发起收款、交车（不可见采购底价，无入库/PDI/出纳复核/财务分析权限） |
| `parts-a1` | 1001 | 库管，整车采购入库、配件采购/调拨/盘点、售后 FIFO 发料（不能标记 PDI） |
| `sa-a1` | 1001 | 服务顾问，PDI 合格、售后接车/结算/放行、CRM 关怀任务与预约 |
| `cashier-a1` | 1001 | 门店出纳，复核线下转账 |
| `gm-a1` | 1001 | 门店总经理，交车特批第一级审批 |
| `gfinance-a` | 1001 | 集团财务主管，交车特批第二级审批 / 关账 / 反关账 |
| `admin-a` | 1001 | 集团管理员，可切换 3 个门店，可建单/PDI/转账/确认到账/交车/特批申请/赎证移交 |
| `sales-b1` | 1002 | 租户 B 销售，用于验证跨租户隔离 |
| `salesmgr-a1` | 1001 | 展厅经理，CRM 线索/渠道 ROI、建单（不能标记 PDI） |
| `parts-a2` / `aftmgr-a2` | 1001 | A2 城东店库管 / 售后经理，用于配件采购与审批 |

统一 demo 密码：`demo1234`

停止与重置：

```bash
make demo-down
make demo-reset   # 重置 erp_demo 数据库与 Redis DB 0，下次启动重新初始化
```

帮助助手在线模型为部署级可选配置（OpenAI 兼容 `/v1/chat/completions`），不配置时走离线检索：

```bash
ERP_AI_ENABLED=true
ERP_AI_BASE_URL=https://your-openai-compatible-endpoint
ERP_AI_API_KEY=...
ERP_AI_MODEL=deepseek-chat
```

修改 `docs/help/`、产品规格或路由后，可用 `make build-knowledge` 重新生成知识包。

外部 Agent 接入：在支持 OAuth 2.1 的 MCP 客户端里填写同源 MCP 入口 `http://localhost:8080/mcp`（Docker 入口，默认 Web 端口 8080）。本机 `make demo-up` 为前端 5173 + 后端 8080 分端口，浏览器授权确认页 `/oauth/consent` 需从同源入口访问；完整步骤、curl 验证与排障见 [MCP 应用接入教程](docs/mcp-integration-guide.md)。已授权应用在 `/settings/agent-grants` 查看与撤销。

## 数据库初始化

demo 使用单一初始化基线：

```text
db/init/demo/V1__demo_init.sql      # 公共 schema + demo seed，一次 Flyway 初始化完成
db/init/common/V1__init_schema.sql  # 生产 schema-only 基线
```

`V1__demo_init.sql` 由 `db/init/common/V1__init_schema.sql` 与 `db/seed/demo/demo_seed.sql` 生成。项目尚未上线，全部历史增量（原 `V2`~`V20`：售后、租户品牌、平台运营、审批引擎、配件采购/应付/发票、CRM、Phase 1B 安全基线、Phase 2 核心闭环与统一审计时间戳、Phase 3B 数据分析、ERP 帮助助手、外部 Agent 网关）已压平并入单一 `V1` 基线，当前共 97 张表（96 张业务表 + 第三方框架表 `shedlock`）；`V1__init_schema.sql` 为按业务域分节的干净 `CREATE TABLE` + `CREATE [UNIQUE] INDEX`（0 条 `ALTER TABLE`、0 条物理外键、0 条 `AUTO_INCREMENT`，96 张业务表均含 `created_at`/`updated_at` 与 `extra_json`，`shedlock` 在 Schema 门禁中显式豁免），`db/migration/common/` 与 `db/migration/demo/` 当前仅保留 `.gitkeep`：

```bash
make generate-db-init
make generate-db-schema   # 更新 docs/generated/db-schema.md
```

**迁移基线分界**：首次生产发布前可将迁移压平回单一 `V1` 基线；一旦发布生产环境，严禁修改既有 `V1` 及任何已发布迁移脚本，所有变更必须通过追加 `V2+` 增量迁移完成（放入 `db/migration/common/` 或 `db/migration/mysql/`）。生产 Profile 不加载 demo 数据。当前 Demo 种子覆盖全部 96 张业务表（约 5,000 行，2026-01 ~ 2026-12 全年），由 `db/seed/demo/parts/` 分域片段经 `scripts/generate-demo-seed.py` 生成并拼接为 `demo_seed.sql`；两个租户均有全年业务数据（租户 1001 品牌 8 个：领克、极氪、吉利、宝马、奔驰、奥迪、沃尔沃、凯迪拉克；租户 1002 品牌 3 个：领克、吉利、宝马）。

租户品牌：`plt_tenant` 含 `logo_url`、`theme_color`，两个 demo 租户已配置各自的集团标志与主题色（1001 华东汽车集团 蓝色 `#1f6feb`，1002 北方汽车集团 青绿 `#0f766e`）；登录后侧栏、页头、`document.title` 与 Element Plus 主色按当前租户生效。

平台运营：`plt_tenant` 含联系人/套餐/配额/到期字段，并预置 `plt_tenant_plan`、`plt_platform_user`、`plt_support_grant`、`plt_support_session`、`plt_audit_log`；平台登录态使用 Sa-Token `StpLogic("platform")` + Redis（原 `plt_platform_session` 已按 ADR-018 移除）；demo 种子预置 3 个套餐与平台账号 `platform-admin`（统一 demo 密码）。平台入口 `/platform/login`。

CRM 用户运营：`crm_channel`、`crm_campaign`、`crm_lead`、`crm_lead_follow_up`、`crm_care_rule`、`crm_care_task`、`crm_touch_log`、`crm_service_appointment`、`crm_processed_event` 与 `sys_outbox_event` 已并入 `V1`，demo 种子预置渠道、活动、线索、5 类关怀规则、任务与预约。演示账号新增 `salesmgr-a1`（`SALES_MANAGER`，门店 1101），`sa-a1` 复用为服务顾问。

## 验证

```bash
make verify
make verify-backend
make verify-integration
make verify-frontend
make verify-e2e
make demo-verify
```

`make verify-backend` 只跑非 integration 单测与静态门禁；`make verify-integration` 使用真实 Docker MySQL 8.0（`erp_test`）+ Redis 7（DB 1），可通过 `TEST_CLASS=...` 定向测试类；`make verify-frontend` 执行 `vue-tsc --noEmit` 与 `vite build`。`make verify-e2e` 启动前通过 `make demo-infra-reset` 拉起并重置 Docker MySQL 8.0 `erp_demo` + Redis DB 0，再由 Playwright 托管前后端并使用本机 Chrome，覆盖：

- 库管登录并扫码入库
- 销售建单锁车
- 销售发起线下转账
- 出纳复核确认到账
- 服务顾问 PDI 合格，销售确认交车
- 交车后客户车辆档案写入
- 交车合同、PDI、应收与合格证守卫（含特批路径）
- 帮助助手抽屉：离线问答、权限感知站内跳转与反馈

`make demo-verify` 重置 `erp_demo` 数据库与 Redis DB 0 后串行执行 5 个演示故事（核心成交、风控与例外、售后与配件 FIFO、CRM 获客与留存、经营与财务分析），并把截图与中文离线 HTML 演示页写入 `e2e/demo-screenshots/<story>/`：

- `core/index.html`：故事 1 核心成交链路
- `risk/index.html`：故事 2 风控与例外
- `aftersales/index.html`：故事 3 售后与配件 FIFO
- `crm/index.html`：故事 4 CRM 获客与留存
- `analytics/index.html`：故事 5 经营与财务分析

### 演示操作视频

`demo-video/` 提供故事 1「核心成交链路」的可复现录屏流水线：Playwright 驱动真实页面逐动作抓帧（1920×1080、30fps），带虚拟光标与点击涟漪，ffmpeg 合成带角色角标、步骤进度与中文字幕的成片。成片输出到 `demo-video/out/story1-core.mp4`，字幕为 `demo-video/story1-core.srt`；运行方式见 [demo-video/README.md](demo-video/README.md)。

## 目录

```text
backend/             16 个 Maven 模块，只包含本切片实际使用的模块
frontend-admin/      Vue 3 + TypeScript + Element Plus
frontend-mobile/     仅保留移动端边界说明
e2e/                 Playwright 回归测试、演示脚本、截图与 HTML 演示页
deploy/              本地运行说明
docs/                既有产品、架构和流程图文档
```

## 已知边界

- 本地 Demo 使用 Docker MySQL 8.0（`erp_demo`）+ Redis 7（DB 0），集成测试使用独立 `erp_test` + Redis DB 1（ADR-018）；全库 97 张表（96 张业务表 + 第三方框架表 `shedlock`）单一 `V1` 基线已由真实 Docker MySQL 8.0 集成测试校验，记录见 `docs/QUALITY_SCORE.md`。
- 帮助助手在线回答依赖部署级 OpenAI 兼容 API 配置，未配置或外部模型故障时自动降级为离线知识检索。
- MCP 网关当前按 L1 只读开放；真实 Claude Desktop / Cursor 等第三方客户端尚未逐客户端验证，已完成公网 HTTP 协议级与自动化脚本验证，记录见 `docs/QUALITY_SCORE.md` 与 [MCP 应用接入教程](docs/mcp-integration-guide.md)。
- 未接真实电子签章、支付、OCR、企微/钉钉、OSS。
- 售后已提供工单、电子委托书、增项确认、FIFO 发料/退料、折让审批、跨店调拨、配件盘点、反结算、质量返修、结算与配件库存演示；独立 `erp-approval` 审批引擎与审批中心已落地。CRM 已提供线索/跟进/撞单/归因/ROI、5 类关怀任务、demo 触达与 DND/频控、维保预约与到店转接车；最小 Outbox 已落地但仅用于内部事件分发，尚未接入 Redis 或真实外部消息通道。移动端页面仍未实现。
- 字段级 PII 加密、生产级审计归档、完整 RBAC 管理界面不在本轮范围。
