# ld-car-dealership-erp

面向多门店 4S 店车行集团的**多租户 SaaS ERP**。仓库同时包含已定稿的架构、产品与领域设计文档，以及可本机运行的 Demo 垂直切片。

> **当前状态（2026-12-30）**：架构与产品基线已定稿（ADR-001 ~ ADR-018，其中 ADR-017 为 Draft、12 份 `Approved` 产品规格 + 1 份暂缓/规划中、离线架构总览与 6 大业务域交互泳道图）；可运行 Demo 已落地，覆盖 `采购入库 → VIN 在库 → 建单锁车 → 线下转账出纳复核 → PDI → 交车转客户档案`，并补齐交车守卫、特批审批、账期守卫、双口径毛利、门店品牌授权、声明式数据权限与 Agent 委托审计；售后已落地配件调拨、盘点、反结算、返修、配件采购收货/退货、应付付款登记、销项发票登记/红冲/作废/重开与反结算发票卡控；CRM 已落地渠道/活动/线索/跟进/撞单提示/成交归因/ROI、5 类首期关怀规则与任务、demo 触达与 DND/频控、维保预约与到店转接车、最小 Outbox 与消费幂等；`erp-analytics` 已落地经营分析 5 个 Tab 与财务分析 4 个 Tab、下钻与 CSV 导出；`erp-assistant` 已落地 ERP 帮助助手（L0 只读使用问答、构建期帮助知识包、PC 抽屉与离线检索降级）；`erp-agent` 已落地外部 Agent L1 MCP + OAuth 2.1 网关（`/mcp` Streamable HTTP、预注册与受控 DCR、门店子集授权确认页与撤销、8 个 L1 只读工具、强制 PII 脱敏、独立限流与全量 `AGENT` 审计）。目录模型按 ADR-007 落地为 `Brand → SPU → SKU`，数据库使用单一初始化基线，全部业务表与字段带中文注释；Demo 种子品牌为领克、极氪、吉利、宝马、奔驰。基础设施已按 ADR-018 标准化：租户员工与平台运营使用 Sa-Token + Redis 双通道、Redis 收敛 Redisson 单连接池、5 个定时任务接入 ShedLock JDBC、前端 REST/CSV 收口 `tenantHttp`/`platformHttp` 双 axios 实例（助手 SSE 保留原生 `fetch`），并移除 H2、切到真实 Docker MySQL 8.0（`erp_demo` / `erp_test`）+ Redis 7（DB 0 / DB 1）的演示与测试底座；全库保持 97 张表（96 张业务表 + 第三方框架表 `shedlock`）。

## 快速开始（Demo）

环境要求：JDK 21、Maven、Node.js + pnpm、Docker（Demo 基础设施 MySQL 8.0 + Redis 7）、本机 Chrome（E2E）。

```bash
make demo-up            # 启动 Docker MySQL 8.0 + Redis 7、Demo 后端（8080）与前端（5173）
make demo-reset         # 重置 erp_demo 数据库与 Redis DB 0，下次启动重新初始化
make demo-verify        # 重置 erp_demo 与 Redis DB 0 并串行执行 5 个演示故事，生成截图与 HTML 演示页
make verify             # 重建知识包 + verify-backend + verify-frontend（不含集成测试与 E2E）
make verify-backend     # 非 integration 后端单测与静态门禁（无需 MySQL/Redis）
make verify-integration # 真实 Docker MySQL 8.0 erp_test + Redis 7 DB 1 运行集成测试
make verify-frontend    # 前端 vue-tsc 类型检查 + vite build
make verify-e2e         # Playwright 主流程（本机 Chrome；启动前自动重置 Docker erp_demo + Redis DB 0）
make build-knowledge    # 重新生成帮助助手 KnowledgeBundle（含覆盖与中文门禁）
make generate-db-init   # 重新生成 demo 单文件初始化 SQL
make generate-db-schema # 从 schema-only 基线重新生成 db-schema.md
```

打开 `http://localhost:5173`，操作步骤与账号见 [Demo 操作手册](docs/demo-operation-manual.md)，5 个演示故事、话术与 HTML 演示页见 [Demo 演示流程](docs/demo-playbook.md) 和 [README-DEMO.md](README-DEMO.md)。

帮助助手默认在未配置外部模型时使用离线知识检索；需要在线 AI 回答时，设置部署级 `ERP_AI_ENABLED`、`ERP_AI_BASE_URL`、`ERP_AI_API_KEY`、`ERP_AI_MODEL`（OpenAI 兼容 API，详见 [ADR-011](docs/design-docs/011-ai-help-assistant-and-knowledge-bundle.md)）。

外部 Agent 通过 OAuth 2.1 / PKCE 接入 MCP：MCP 入口 `http://localhost:8080/mcp`，发现端点 `/.well-known/oauth-protected-resource`、`/.well-known/oauth-authorization-server`，授权确认页 `/oauth/consent`，已授权应用管理页 `/settings/agent-grants`。本机 `make demo-up` 暴露的 MCP 入口是后端 `8080` 端口；Docker 或生产环境通过 Nginx 暴露 `/mcp`、`/oauth/*` 与 `/.well-known/oauth-*`（本地 Docker 默认 Web 端口 8080，生产按域名走 443）。完整的接入步骤、客户端配置和排障见 [MCP 应用接入教程](docs/mcp-integration-guide.md)。

`make build-knowledge` 的校验失败会直接中止构建：缺任一必选操作手册、业务模块、租户路由，或知识内容出现非必要英文时，`make verify`、`make demo-up`、`make docker-build` 都不会通过。每次发布前都会重新生成知识包，不复用旧产物；知识包合并为单个 gzip 压缩 JSON（`knowledge-bundle.json.gz`）加 `manifest.json`，生成到 `backend/erp-assistant/src/main/resources/knowledge-bundle/`，产物已加入 `.gitignore`，不提交 Git。

## 当前实现范围

- **后端 Demo**：16 个 Maven 模块（`erp-common`、`erp-infra`、`erp-approval`、`erp-iam`、`erp-master`、`erp-vehicle`、`erp-sales`、`erp-crm`、`erp-aftersales`、`erp-finance`、`erp-platform`、`erp-analytics`、`erp-hr`、`erp-assistant`、`erp-agent`、`erp-bootstrap`）；完整目标架构见 [ARCHITECTURE.md](ARCHITECTURE.md)。
- **ERP 帮助助手**：`erp-assistant` 提供 L0 只读使用问答（操作指引、字段与规则口径、拦截排查）；构建期由 `docs/help/` 手册、产品规格、`GLOSSARY.md`、前端路由与后端守卫生成确定性 `KnowledgeBundle`，运行时基于知识包检索并通过 OpenAI 兼容接口流式回答；PC 端顶栏提供“AI助手”按钮与右侧抽屉，支持多轮问答、权限感知站内跳转、会话历史与点踩反馈；未配置 `ERP_AI_API_KEY` 或外部模型故障时自动降级为离线检索。
- **外部 Agent L1 MCP 网关**：`erp-agent` 提供 `/mcp`（Streamable HTTP，官方 MCP Java SDK）与等价 `/api/agent/tools` REST 端点；OAuth 2.1 / PKCE 授权（`/.well-known/oauth-*`、`/oauth/authorize`、`/oauth/authorize/decision`、`/oauth/token`、`/oauth/revoke`、受控 `/oauth/register`），支持预注册客户端与 DCR；8 个 L1 只读工具覆盖经营分析、VIN 追溯、整车库存、销售订单、交车阻塞诊断、售后工单、CRM 线索/关怀与帮助检索；每次调用强制 PII 脱敏、底价字段按角色裁剪、分页上限 50、独立限流（30 次/分、1000 次/天）并写入 `sys_audit_log(actor_type=AGENT)`；前端提供 `/oauth/consent` 授权确认页（门店子集勾选）与 `/settings/agent-grants` 单应用撤销。最近一次 `8.130.148.16:10010` 真实环境验证记录见 [QUALITY_SCORE.md](docs/QUALITY_SCORE.md)。
- **帮助知识库**：`docs/help/` 当前 16 篇操作手册覆盖租户后台全部业务模块——销售交车、特批、整车采购/调拨/盘点、售后与配件、财务收付/对账/关账/发票/应付/退款、权限、客户主档与目录限价、CRM、经营与财务分析、HR、审批中心、审计与 VIN 追溯、平台运营、帮助助手自身与外部 Agent 接入；每个操作步骤写明实际操作涉及的页面、菜单、按钮或表单入口，且与当前界面一致；产品规格只收录 `Approved` 且剔除“二期规划/尚未实现”内容；公开知识内容默认简体中文，只保留业务必需缩写。知识包合并为单个 gzip 压缩 JSON，生成到 `backend/erp-assistant/src/main/resources/knowledge-bundle/`（切片数、路由数与拦截规则数等由构建期门禁自动打包校验，不在文档中硬编码），切片与回答保留换行和步骤编号，回答中的页面名称在权限内可点击跳转。
- **单据查询与导出底座**：按 ADR-012 全库 96 张业务表的单据时间列统一为 `DATETIME(3)`（第三方框架表 `shedlock` 的 2 个 `TIMESTAMP(3)` 列按框架表豁免）并采用 `Asia/Shanghai`；按 ADR-013 列表类单据统一服务端分页、筛选与受控流式 CSV 导出（默认 10,000 条上限、双留痕审计、限流与手机号脱敏）。
- **平台运营**：`/platform/login`（Demo 账号 `platform-admin`）支持租户开通（初始化首店、11 个内置角色、集团管理员）、套餐与配额、暂停/恢复、限时技术支持授权与只读代登（`IMPERSONATED` 审计）；租户端 `/support-grants` 由 `GROUP_ADMIN` 签发/撤销授权。
- **前端 Demo**：`frontend-admin`，Vue 3 + TypeScript + Element Plus，覆盖登录、工作台、采购入库、整车库存、销售订单、订单详情、出纳复核、交车确认、售后工单、配件库存、配件调拨、配件盘点、配件采购、应付管理、发票管理、账期管理、退款复核、日终对账、审批中心、CRM 线索、CRM 关怀任务、CRM 预约、CRM 渠道 ROI、经营分析、财务分析、部门与员工、考勤与同步、绩效考核、平台运营页面、ERP 帮助助手抽屉、OAuth 授权确认页与「已授权 Agent 应用」管理页。
- **数据库与中间件**：MySQL 8.0（本地 Demo 为 Docker `erp_demo`）+ Redis 7（DB 0）+ Flyway；全库 97 张表（96 张业务表 + 第三方框架表 `shedlock`）按业务域分节压平为单一 `V1` 基线（含 2 张 `agt_oauth_*` 表），业务表全部带中文表备注与字段注释，均具备 `created_at` / `updated_at` 与 `extra_json`（`shedlock` 在 Schema 门禁中显式豁免）；鉴权使用 Sa-Token 有状态随机 Token + Redis（ADR-018）；当前未上线，原 `V2`~`V20` 增量已全部并入 `V1`，`db/migration/common/` 与 `db/migration/demo/` 仅保留 `.gitkeep`。
- **初始化与迁移**：生产基线 [V1__init_schema.sql](backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql)；demo/local-docker 使用由公共基线与 [demo_seed.sql](backend/erp-bootstrap/src/main/resources/db/seed/demo/demo_seed.sql) 生成的单文件 [V1__demo_init.sql](backend/erp-bootstrap/src/main/resources/db/init/demo/V1__demo_init.sql)，一次 Flyway 初始化完成。生产 Profile 不加载 demo 数据；首次生产发布后结构变更只能通过 `V2+` 增量迁移追加。
- **测试与文档生成**：`make verify-backend` 只跑非 integration 单测与静态门禁（2026-12-30 实测 22 个测试类 / 106 项，覆盖架构/SQL/POM 守卫、租户隔离、收款复核、帮助助手与外部 Agent 等）；`make verify-integration` 在真实 Docker MySQL 8.0（`erp_test`）+ Redis 7（DB 1）运行 `@Tag("integration")` 测试（当前 34 个集成测试类）；`make verify-frontend` 执行 `vue-tsc --noEmit` 与 `vite build`。`make build-knowledge` 确定性生成 KnowledgeBundle，并执行覆盖门禁（必选手册/模块/租户路由）与中文优先语言门禁；`make verify`、`make demo-up`、`make docker-build` 和 `deploy/docker/backend.Dockerfile` 每次发布前都重新生成知识包，不复用旧产物；`make generate-db-schema` 通过 [scripts/generate-db-schema.mjs](scripts/generate-db-schema.mjs) 静态解析 `V1__init_schema.sql` 生成 [docs/generated/db-schema.md](docs/generated/db-schema.md)。
- **部署模板**：`deploy/compose/base.yml` 共享 MySQL 8.0 + Redis 7 定义，由 `docker-compose.demo.yml`、`deploy/local`（+ MinIO 本地 Docker 仿真）与 `deploy/prod`（双 ECS 生产拓扑）复用。

尚未在 Demo 中实现的能力（移动端页面、真实签章/支付/OCR/OSS、真实短信/企微、Outbox 外部通道等）见 [README-DEMO.md](README-DEMO.md) 与 [QUALITY_SCORE.md](docs/QUALITY_SCORE.md)。

## 技术栈与架构目标

| 层级 | 当前 Demo | 目标架构 |
| --- | --- | --- |
| 后端 | Java 21 + Spring Boot 3.5 + MyBatis-Plus 3.5 + Flyway 11 + Sa-Token 1.44（16 模块） | 模块化单体，见 [ARCHITECTURE.md](ARCHITECTURE.md) |
| 前端 | Vue 3.5 + TypeScript + Vite + Pinia + Element Plus（PC 管理端） | PC 管理后台 + 移动端 H5/小程序 |
| 数据与中间件 | MySQL 8.0 + Redis 7 + Flyway（Docker Compose） | MySQL 8.0 + Redis + S3 兼容对象存储 |
| 部署 | Docker Compose（本地 Demo 与本地仿真模板） | 阿里云 ECS / ALB / ACR / RDS / Tair / OSS |
| 外部集成 | Demo 未接真实第三方 | 企微/钉钉、电子签章、聚合支付/POS、OCR、短信 |

核心设计约束：

- **多租户与数据边界**：共享表通过 `tenant_id` 隔离，门店级数据按数据范围过滤；跨店动作与高危动作由服务层状态机、审批和审计约束。
- **目录与品牌**：全集团统一 `Brand → SPU → SKU` 单树，门店通过 `sys_store_brand` 获得品牌授权；库存与成本仍以 SKU / VIN / FIFO 批次为最小单元。
- **整车与资金链路**：VIN 唯一锚点、锁车防重卖、出纳复核后计入实收、PDI 合格后交车并转客户车辆档案；跨期成本与交车账期按 `accounting_period` 记账。
- **财务与审计**：实收流水不可变，电子签章合同由 `erp-integration` 的 `ext_esign_contract` 承载，会计期间与交车放行守卫遵循 ADR-007。

## 数据库初始化与 Schema

当前无已部署的 MySQL 存量库，最终结构直接固化为单一初始化基线：

- **生产基线**：`backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql`（schema-only）。
- **demo/local-docker 基线**：`backend/erp-bootstrap/src/main/resources/db/init/demo/V1__demo_init.sql`，由公共基线 + `db/seed/demo/demo_seed.sql` 生成，一次 Flyway 初始化完成建表与演示数据；该文件禁止放入生产 classpath 初始化路径。
- **后续迁移**：首次生产发布前可将迁移压平回单一 `V1`；一旦发布生产环境，严禁修改既有 `V1` 及任何已发布迁移脚本，所有变更必须通过追加 `V2+` 增量迁移完成，放入 `db/migration/common/` 或 `db/migration/mysql/`。
- **Schema 快照**：[docs/generated/db-schema.md](docs/generated/db-schema.md) 由 `make generate-db-schema` 生成，记录单一 `V1` 基线共 97 张表（96 张业务表 + 第三方框架表 `shedlock`）、中文注释、字段与索引（0 物理外键）。

## 仓库结构

```text
ld-car-dealership-erp/
├── backend/              # 16 个 Demo Maven 模块
├── frontend-admin/       # Vue 3 + Element Plus 管理端
├── frontend-mobile/      # 移动端边界说明（暂缓/规划中，尚未实现页面）
├── demo-promo/           # 宣传视频素材、截图与渲染脚本
├── demo-video/           # Demo 演示视频工程与字幕
├── e2e/                  # Playwright 回归测试、演示脚本与演示截图/HTML
├── deploy/               # Docker Compose、双 ECS 与已废弃 H2 说明
├── scripts/              # db-init / db-schema / 知识包构建与门禁脚本
├── docs/                 # ADR、产品规格、架构图、Demo 手册与生成物
├── Makefile              # demo-up / verify / generate-db-* 入口
├── ARCHITECTURE.md       # 系统架构权威文档
└── AGENTS.md             # 仓库知识地图与协作约定
```

## 离线交互式流程图

仓库内置纯前端离线图表，无需启动服务，直接用浏览器打开即可用于评审与汇报：

- **业务流程统一门户**：[docs/diagrams/flows-portal.html](docs/diagrams/flows-portal.html)
- **系统架构全景总览**：[docs/diagrams/architecture-overview.html](docs/diagrams/architecture-overview.html)
- **单域业务泳道图**：[01 新车销售](docs/diagrams/interactive/01-sales-flow.html) · [02 售后维保与配件 FIFO](docs/diagrams/interactive/02-aftersales-flow.html) · [03 采购与验收入库](docs/diagrams/interactive/03-procurement-flow.html) · [04 业务财务与对账月结](docs/diagrams/interactive/04-finance-flow.html) · [05 商品目录与盘点预警](docs/diagrams/interactive/05-catalog-inventory-flow.html) · [06 IAM 安全与 CRM 运营](docs/diagrams/interactive/06-iam-crm-flow.html)
- **Mermaid 源码**：[docs/diagrams/mermaid/](docs/diagrams/index.md#2-mermaid-源码文档mermaid)

## 文档导航

| 主题 | 文档入口 |
| --- | --- |
| Demo 使用、账号与验证 | [README-DEMO.md](README-DEMO.md) · [Demo 操作手册](docs/demo-operation-manual.md) · [Demo 演示流程](docs/demo-playbook.md) |
| 系统整体架构与模块边界 | [ARCHITECTURE.md](ARCHITECTURE.md) |
| 架构决策记录（ADR-001 ~ ADR-018，ADR-017 为 Draft） | [docs/design-docs/index.md](docs/design-docs/index.md) |
| 产品规格（12 份 Approved + 1 份暂缓/规划中） | [docs/product-specs/index.md](docs/product-specs/index.md) |
| ERP 帮助助手与知识库 | [产品规格](docs/product-specs/ai-help-assistant.md) · [ADR-011](docs/design-docs/011-ai-help-assistant-and-knowledge-bundle.md) · [全模块操作手册](docs/help/) · [知识包构建脚本](scripts/build-knowledge-bundle.mjs) |
| 外部 Agent MCP 接入 | [MCP 应用接入教程](docs/mcp-integration-guide.md) · [产品规格](docs/product-specs/agent-mcp-integration.md) · [ADR-015](docs/design-docs/015-agent-mcp-gateway-and-oauth.md) · [授权操作手册](docs/help/agent-mcp-integration.md) |
| 数据库模型与生成快照 | [ADR-003](docs/design-docs/003-core-database-model.md) · [docs/generated/db-schema.md](docs/generated/db-schema.md) |
| 领域本体与 Agent 就绪基线 | [ADR-007](docs/design-docs/007-domain-ontology-and-agent-readiness.md) |
| 部署、运维与备份 | [deploy/README.md](deploy/README.md) · [docs/RELIABILITY.md](docs/RELIABILITY.md) |
| 安全、权限与质量基线 | [docs/SECURITY.md](docs/SECURITY.md) · [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md) |
| 图表与流程总览 | [docs/diagrams/index.md](docs/diagrams/index.md) |

## License

本项目基于 [Apache-2.0](LICENSE) 协议开源。
