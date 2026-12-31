# AGENTS.md

本文件是 `ld-car-dealership-erp` 的仓库级工作约定和知识入口。查询项目知识时，先按下面的结构定位资料，再读取对应文档；不要只凭仓库名、文件名或经验猜测。

## 当前状态

- 截至 2026-12-30，已完成产品基线与系统架构定稿（多租户 SaaS 4S 店车行集团 ERP，Java 21 + Spring Boot 3.x 模块化单体 + MyBatis-Plus + Flyway + MySQL 8.0 + Redis + Vue 3 双端 + Docker / 阿里云生产拓扑），详见 [ARCHITECTURE.md](ARCHITECTURE.md) 与 `docs/design-docs/`。
- 可运行 Demo 垂直切片已落地：16 个后端 Maven 模块（`erp-common`、`erp-infra`、`erp-approval`、`erp-iam`、`erp-master`、`erp-vehicle`、`erp-sales`、`erp-crm`、`erp-aftersales`、`erp-finance`、`erp-platform`、`erp-analytics`、`erp-hr`、`erp-assistant`、`erp-agent`、`erp-bootstrap`）、`frontend-admin`（Vue 3 + Element Plus）、Flyway 单一 `V1` 基线（首次发布前已压平，生产 `db/init/common/V1__init_schema.sql` 与 demo `db/init/demo/V1__demo_init.sql` 各只执行 1 条迁移）共 97 张表（96 张业务表 + 第三方框架表 `shedlock`；按业务域分节、0 `ALTER TABLE`、0 物理外键、0 `AUTO_INCREMENT`，中文表/列注释完整，96 张业务表均统一具备 `created_at`/`updated_at` 并由 DB 默认值 + `ErpMetaObjectHandler` 双兜底、可空预留扩展列 `extra_json`，`shedlock` 在 Schema 门禁中显式豁免）、Playwright E2E，以及交车守卫、特批审批、账期守卫、双口径毛利、门店品牌授权、声明式数据权限分类、字段级底价/配件成本裁剪、客户 PII 脱敏与审计、SELF/REGION/ALL 数据范围、售后工单/配件 FIFO/盘点/调拨/采购/应付/发票、CRM 线索与关怀任务、HR 组织/考勤/绩效、ERP 帮助助手（L0 只读问答 + 构建期帮助知识包 + PC 抽屉 + 离线检索降级）、外部 Agent L1 MCP + OAuth 2.1 调用网关（`erp-agent`：Streamable HTTP `/mcp`、OAuth 2.1 / PKCE 与受控 DCR（含按 IP 限流）、门店子集委托与单应用撤销、8 个 L1 只读工具、强制 PII 脱敏、独立限流与全量 `AGENT` 审计）、平台运营端和最小 Outbox。Phase 2 已补齐整车采购审批/质损隔离/跨店调拨/盲盘、新车期货配车与草稿签约、统一退款单 `fin_refund_order`（销售退订与售后反结算共用）、日终对账/关账差异卡控/凭证底稿导出、IAM 与主数据管理 API 及 7 个 PC 视图。Phase 3B-1 已新增只读模块 `erp-analytics`、3 张 `ana_*` 轻汇总表（`ana_daily_sales_summary`、`ana_daily_inventory_snapshot`、`ana_monthly_finance_summary`）、经营/财务分析 API、事件/定时幂等重算、30–60 秒防串权短缓存、UTF-8 BOM CSV 审计导出与白名单只读契约 `POST /api/analytics/query`，PC 端新增 `/analytics/operating`、`/analytics/finance` 与按需引入 ECharts 的懒加载路由。Phase 3B-2 已扩展至 5 张 `ana_*` 表（新增 `ana_daily_aftersales_summary`、`ana_daily_crm_funnel_summary`），补齐售后维保与配件 FIFO 分析、CRM 获客漏斗/带毛利 ROI/关怀履约/跨店与沉默车籍留存分析、8 类售后与 CRM 下钻、CSV 审计导出与白名单查询，`/analytics/operating` 扩展为订单/库存/客户/售后维保/CRM 获客与留存 5 个 Tab。`erp-integration` 仍为规划模块（当前仅 `erp-infra` 内模拟签章与支付），移动端页面、真实第三方签章/支付/OCR/OSS/企微钉钉仍待后续阶段。
- Demo 数据品牌为领克、极氪、吉利、宝马、奔驰；当前无 MySQL 存量库，未上线阶段全部历史增量（原 `V2`~`V20`）已压平并入单一 `V1` 基线，`db/migration/common/` 与 `db/migration/demo/` 仅保留 `.gitkeep`，详见 [README-DEMO.md](README-DEMO.md) 与 [QUALITY_SCORE.md](docs/QUALITY_SCORE.md)。
- 单机 Docker 发布采用“先构建不可变 Commit Tag 镜像、再切换容器”的单槽流程（`scripts/release-local.sh`，默认复用 `deploy/prod/ecs-app/docker-compose.yml`，ADR-014）；后端优雅停机、健康检查 3 秒节奏，2026-12-26 在 192.168.0.200 实测切换窗口 9.20–9.24 秒（目标 30 秒内）。
- 单据查询与导出底座已落地：ADR-012 统一单据时间模型（96 张业务表 294 个 `DATETIME(3)` 列、`Asia/Shanghai`；`shedlock` 的 2 个 `TIMESTAMP(3)` 列按框架表豁免），ADR-013 统一服务端分页、筛选与受控流式 CSV 导出（默认 10,000 条上限、双留痕审计、限流与手机号脱敏），18 个列表视图接入 `useDocumentQuery` / `DocumentFilterBar` / `DocumentPager` / `DocumentCountHint`；列表请求默认 `withTotal=false` 跳过 count，点击「共 ? 条」时传 `withTotal=true` 查询总数；列表页统一 `.document-page` 自适应高度布局（筛选固定、表格内部滚动、分页固定底部）与 `show-summary` + `createSummaryMethod` 当前页合计行；列表页表头服务端排序（`sortField` / `sortOrder` 白名单 + `<choose>` 固定列，跨模块关联字段不支持排序）已落地。
- 已接入通用 AI 基础库 `cxl-ai-copilot-kit`（ADR-016）：`erp-assistant` / `erp-agent` 保留为薄适配层，保持 16 个后端模块与 97 张表（ADR-018 调整后）不变；`erp-infra` 对基础库零依赖，共用 SPI 归属 `erp-assistant`、Agent 专属 SPI 归属 `erp-agent`，4 个 Store SPI 基于既有 MyBatis-Plus 表且不启用默认 `JdbcClient` 存储；对外 OAuth/MCP、`/api/assistant/*`、`/api/agent/tools`、`erp:l1:read` 与 `ERP_AI_*` / `ERP_AGENT_*` 保持兼容，前端 3 个 OAuth 内部接口 DTO 对齐基础库 `resourceScopes`；阶段 1 本地读取 `~/.m2`/本地包，Docker 与 `release-local.sh` 通过 BuildKit `additional_contexts`（`cxl_kit: ${CXL_AI_COPILOT_KIT_DIR:-../cxl-ai-copilot-kit}`）容器内编译安装。
- 已按 ADR-018 完成基础设施标准化（2026-12-30）：租户员工与平台运营鉴权迁入 Sa-Token + Redis（双 `StpLogic`、滑动续期、`kickout` 与 `sys_user.token_version` 联动，外部 Agent OAuth 复用 `token_version` 熔断）；Redis 全仓收敛至 Redisson 单连接池；5 个 `@Scheduled` 任务接入 ShedLock JDBC（`shedlock` 表 + `usingDbTime()`）；前端 REST/CSV 收口到 `tenantHttp` / `platformHttp` 双 axios 实例，助手 SSE 保留原生 `fetch`；MCP SDK 由 `agent-mcp-spring-boot-starter` 传递管理；已移除 H2 与 `erp.redis.enabled` 内存降级，测试分层为 `make verify-backend`（非 integration 单测与静态门禁）与 `make verify-integration`（真实 Docker MySQL 8.0 `erp_test` + Redis DB 1），演示/E2E 使用 `erp_demo` + Redis DB 0。2026-12-30 已完成 A12 独立验收打回的全部 12 项缺陷（`DEF-01`~`DEF-12`）修复并通过基础范围定向回归（6 个受影响集成测试类 35/35、6 个 E2E spec 9 passed），详见 [验收缺陷修复计划](docs/exec-plans/completed/2026-12-30-issue50-acceptance-bugfix.md)。2026-12-30 缺陷修复已通过独立集成验收（V01~V05，Devin，结论 Pass：静态 9 项、`verify-backend` 22 类/106 项、前端 57 用例、6 个集成测试类 35/35、6 个 E2E spec 9 passed），详见 [缺陷修复独立验收计划](docs/exec-plans/completed/2026-12-30-issue50-bugfix-acceptance.md)。
- 文档中标注“待确认/待补充”的内容仍是未决问题，不代表已批准的需求或已实现的能力。

## 查询知识时的资料入口

```text
AGENTS.md
ARCHITECTURE.md
GLOSSARY.md
Makefile
docs/
├── design-docs/
│   ├── index.md
│   ├── core-beliefs.md
│   └── ...
├── diagrams/
│   ├── index.md
│   ├── architecture-overview.html
│   ├── flows-portal.html
│   ├── interactive/
│   └── mermaid/
├── exec-plans/
│   ├── active/
│   ├── completed/
│   └── tech-debt-tracker.md
├── generated/
│   └── db-schema.md
├── help/
│   ├── vehicle-sales-and-delivery.md
│   ├── crm-leads-care-and-roi.md
│   └── ...（共 16 篇操作手册）
├── product-specs/
│   ├── index.md
│   ├── new-user-onboarding.md
│   └── ...
├── references/
│   └── design-system-reference-llms.txt
├── DESIGN.md
├── demo-operation-manual.md
├── demo-playbook.md
├── FRONTEND.md
├── mcp-integration-guide.md
├── PLANS.md
├── PRODUCT_SENSE.md
├── QUALITY_SCORE.md
├── RELIABILITY.md
└── SECURITY.md
```

`docs/exec-plans/active/` 和 `docs/exec-plans/completed/` 通过 `.gitkeep` 保留在 Git 中；新增计划文件后目录仍需保留。

### 按问题定位文档

| 要查询的内容 | 首要入口 | 使用说明 |
| --- | --- | --- |
| 全局约定、资料地图 | `AGENTS.md` | 先读本文件，再进入具体文档 |
| 系统结构、模块边界、依赖与数据归属 | [ARCHITECTURE.md](ARCHITECTURE.md) | 已确认的架构事实与约束 |
| 整体架构图与关键业务流程图 | [docs/diagrams/index.md](docs/diagrams/index.md) | 双总入口 `architecture-overview.html` / `flows-portal.html` + `interactive/` 交互泳道图 + `mermaid/` 源码 |
| 设计决策索引 | [docs/design-docs/index.md](docs/design-docs/index.md) | 先查索引，再读对应设计文档 |
| 长期设计信念与取舍原则 | [docs/design-docs/core-beliefs.md](docs/design-docs/core-beliefs.md) | 不替代具体设计决策或产品规格 |
| 当前执行计划与进度 | `docs/exec-plans/active/` | 只把其中的内容视为进行中的工作 |
| 已完成计划、结果与验证记录 | `docs/exec-plans/completed/` | 用于查历史决策和交付证据 |
| 技术债 | [docs/exec-plans/tech-debt-tracker.md](docs/exec-plans/tech-debt-tracker.md) | 查已知问题、影响和下一步 |
| 数据库结构 | [docs/generated/db-schema.md](docs/generated/db-schema.md) | 只作为生成快照读取，不手工修改 |
| 产品需求总览 | [docs/product-specs/index.md](docs/product-specs/index.md) | 先看规格列表和状态 |
| 新用户引导需求 | [docs/product-specs/new-user-onboarding.md](docs/product-specs/new-user-onboarding.md) | 暂缓/规划中（Draft，未排期，不阻塞 Demo 主流程） |
| 全模块操作手册与帮助知识库 | [docs/help/](docs/help/) | 16 篇面向最终用户的操作手册，由 `make build-knowledge` 打包进帮助知识包 |
| 业务术语与统一口径 | [GLOSSARY.md](GLOSSARY.md) | 领域术语、状态与指标口径 |
| 外部设计系统参考 | [docs/references/design-system-reference-llms.txt](docs/references/design-system-reference-llms.txt) | 已填实采用的设计系统参考资料 |
| Demo 操作与演示 | [docs/demo-operation-manual.md](docs/demo-operation-manual.md) · [docs/demo-playbook.md](docs/demo-playbook.md) | 操作步骤、演示故事与话术 |
| 视觉、交互与内容设计规范 | [docs/DESIGN.md](docs/DESIGN.md) | 项目级设计约定 |
| ERP 帮助助手（L0 只读问答） | [产品规格](docs/product-specs/ai-help-assistant.md) · [ADR-011](docs/design-docs/011-ai-help-assistant-and-knowledge-bundle.md) | 构建期帮助知识包、OpenAI 兼容配置（`ERP_AI_*`）、PC 抽屉与离线检索降级 |
| 外部 Agent 调用（L1 MCP + OAuth 2.1） | [MCP 应用接入教程](docs/mcp-integration-guide.md) · [产品规格](docs/product-specs/agent-mcp-integration.md) · [ADR-015](docs/design-docs/015-agent-mcp-gateway-and-oauth.md) | `erp-agent` 模块、Streamable HTTP `/mcp`、OAuth 2.1 / PKCE 与受控 DCR、门店子集委托、L1 只读工具、强制 PII 脱敏、独立限流与 `AGENT` 审计；客户端接入与 curl 步骤见 [docs/mcp-integration-guide.md](docs/mcp-integration-guide.md)，员工操作手册见 [docs/help/agent-mcp-integration.md](docs/help/agent-mcp-integration.md) |
| 通用 AI 基础库接入（`cxl-ai-copilot-kit`） | [ADR-016](docs/design-docs/016-cxl-ai-copilot-kit-integration.md) · [ADR-011](docs/design-docs/011-ai-help-assistant-and-knowledge-bundle.md) · [ADR-015](docs/design-docs/015-agent-mcp-gateway-and-oauth.md) | 四块能力全量接入、`erp-assistant` / `erp-agent` 薄适配层与 SPI 归属（`erp-infra` 零依赖）、既有 MyBatis-Plus 存储与 `V1` 基线兼容、对外契约 100% 兼容、`@cxl-ai/knowledge-bundle-cli` / `ai-assistant-spring-boot-starter` / `agent-mcp-spring-boot-starter` + `agent-oauth-spring-boot-starter` / `@cxl-ai/ai-assistant-core` + `@cxl-ai/ai-assistant-vue` 与 BuildKit `additional_contexts` 构建发布 |
| 鉴权、Redis、ShedLock、前端 HTTP 与真实 MySQL/Redis 测试底座 | [ADR-018](docs/design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md) | Sa-Token 双通道 + Redis 滑动续期、Redisson 单连接池、ShedLock JDBC 5 个定时任务、axios 双实例与 SSE 原生 `fetch` 边界、MCP SDK 传递管理、去 H2 的 `verify-backend` / `verify-integration` 分层与 `docker-compose.demo.yml`（`erp_demo`/Redis DB 0、`erp_test`/Redis DB 1；MySQL/Redis 服务定义与 `deploy/local`、`deploy/prod/ecs-data` 共享 `deploy/compose/base.yml`） |
| 前端技术选型与实现约定 | [docs/FRONTEND.md](docs/FRONTEND.md) | 前端架构、状态、测试与边界 |
| 计划的写法、模板与归档规则 | [docs/PLANS.md](docs/PLANS.md) | 新建或迁移执行计划前必读 |
| 产品判断、优先级与领域背景 | [docs/PRODUCT_SENSE.md](docs/PRODUCT_SENSE.md) | 用户、场景、价值与取舍依据 |
| 质量基线、验收证据与缺口 | [docs/QUALITY_SCORE.md](docs/QUALITY_SCORE.md) | 查已执行的验证和未验证项 |
| 部署、运维、监控与恢复 | [docs/RELIABILITY.md](docs/RELIABILITY.md) | 环境、发布、备份、故障处理 |
| 安全、隐私、权限与敏感数据 | [docs/SECURITY.md](docs/SECURITY.md) | 安全约束、待确认项和审查清单 |

## 查询与判断规则

1. **先索引，后细节。** 对设计决策和产品需求，先查 `index.md`；对执行状态，先查 `docs/exec-plans/active/`；不要直接假设某个文件或能力存在。
2. **区分事实来源。**
   - 当前已实现的行为：源码、配置、迁移文件，以及由其生成的 `docs/generated/db-schema.md`。
   - 已确认的目标行为：状态为 `Approved` 的产品规格或设计文档。
   - 进行中的工作：`docs/exec-plans/active/` 中的计划。
   - 未决内容：标为“待确认/待补充”的条目，不得当成需求或实现事实。
3. **文档冲突不要静默选择。** 对比状态、更新日期和关联提交/Issue，明确记录冲突并修正权威文档；无法判断时向负责人确认。
4. **代码与约束冲突按风险报告。** `docs/SECURITY.md` 中的安全基线优先于实现便利；若实现违反它，应视为待修复问题，而不是反向改写安全要求。
5. **资料缺失就说明缺失。** 先给出最接近的文档入口和已知事实，再把缺失项记录到对应文档；不要编造未确认的架构、产品规则或数据库结构。
6. **生成物不手改。** `docs/generated/db-schema.md` 必须由实际 schema 或明确的生成命令产生；不得把它当作手工设计稿。
7. **避免复制粘贴。** 每个主题保留一个权威文档，其他位置只链接它并说明差异。

## 常见任务的最短查阅路径

- **新功能或需求变更：** `docs/product-specs/index.md` → 对应规格 → `docs/design-docs/index.md` → `ARCHITECTURE.md` → `docs/SECURITY.md` → `docs/QUALITY_SCORE.md` → `docs/PLANS.md`。
- **缺陷修复：** `docs/exec-plans/active/` / `completed/` → `ARCHITECTURE.md` → 源码与测试 → `docs/QUALITY_SCORE.md`；涉及数据时查 `docs/generated/db-schema.md`。
- **前端或交互改动：** `docs/DESIGN.md` → `docs/FRONTEND.md` → 对应产品规格 → `docs/QUALITY_SCORE.md`。
- **部署、备份或故障处理：** `docs/RELIABILITY.md` → `docs/SECURITY.md` → `docs/generated/db-schema.md`。

## 资料维护约定

- 架构、产品、设计、前端、质量、可靠性或安全约束发生变化时，在同一次改动中更新对应权威文档。
- 新增数据库表必须遵守 7 条强约束（含每张表强制具备非空 `created_at` 与 `updated_at`，零例外，带 `DEFAULT CURRENT_TIMESTAMP` / `ON UPDATE CURRENT_TIMESTAMP` 与中文 `COMMENT`），并统一具备可空预留扩展列 `extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）'`；第三方框架表仅在 `DataTableRegistry`、`ErpTenantLineHandler` 与 Schema 门禁显式白名单下豁免（当前仅 `shedlock`）；在 `DataTableRegistry` 登记分类、重生成 `docs/generated/db-schema.md`，详见 [core-beliefs.md](docs/design-docs/core-beliefs.md)、[ADR-003](docs/design-docs/003-core-database-model.md) 与 [ADR-018](docs/design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)。
- 迁移基线分界：首次生产发布前可将迁移压平回单一 `V1` 基线；一旦发布生产环境，严禁修改既有 `V1` 及任何已发布迁移脚本，所有变更必须通过追加 `V2+` 增量迁移完成。
- Git 内容规范：提交信息（commit message）、Pull Request 标题与描述、Release 说明统一使用简体中文（可保留 `feat`/`fix`/`docs` 类型前缀及代码/表名标识符），详见 [core-beliefs.md](docs/design-docs/core-beliefs.md)。
- 执行计划使用 `YYYY-MM-DD-<short-slug>.md` 命名；完成后先补充结果和验证证据，再从 `active/` 移到 `completed/`。
- 明确暂缓的已知问题记入 `docs/exec-plans/tech-debt-tracker.md`，写清影响、状态和下一步；解决时附上验证结果。
- `docs/references/` 中的参考文件补充来源 URL、版本/提交和获取日期；未被项目采用的参考必须明确标注。
- 文档、日志和示例中不得出现真实密钥、token、密码、`.env` 值或敏感个人数据。
- 当占位内容被真实事实替代时，同步更新本文件中的“当前状态”和相关索引。
