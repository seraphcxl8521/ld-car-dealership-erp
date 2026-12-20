# Phase 3B-2 数据分析扩展（售后维保与配件 FIFO 分析 + CRM 获客与全周期留存分析）

- 状态：Completed
- 负责人：Codex（实现） / 主 Agent（独立校验）
- 开始日期：2026-12-20
- 关联规格/设计/Issue：
  - [data-analytics.md](../../product-specs/data-analytics.md)（Approved）
  - [008-data-analytics-and-read-model.md](../../design-docs/008-data-analytics-and-read-model.md)（Accepted）
  - [GLOSSARY.md](../../../GLOSSARY.md)
  - [ARCHITECTURE.md](../../../ARCHITECTURE.md)

## 目标

在 Phase 3B-1 已落地的 `erp-analytics` 只读模块与 PC 经营分析页面上，补齐售后维保与配件 FIFO 分析、CRM 获客漏斗/带毛利 ROI/关怀履约/跨店与沉默流失分析，新增 2 张轻汇总表（全库单一 `V1` 扩展至 **84 张表**），并在 `/analytics/operating` 扩展为 5 个 Tab，复用全局筛选器、按需 ECharts、点击下钻、UTF-8 BOM CSV 审计导出与白名单 `POST /api/analytics/query`。

## 范围与非目标

### 本次范围（Phase 3B-2）

1. **数据库单一 `V1` 基线扩展（84 张表）**
   - 在 `V1__init_schema.sql`「数据分析域」新增 2 张表（严格遵守 7 条强约束：0 `ALTER TABLE` / 0 外键 / 0 自增 / 全中文注释 / 非空 `created_at` 与 `updated_at` 及 `ON UPDATE CURRENT_TIMESTAMP`）：
     - `ana_daily_aftersales_summary`
     - `ana_daily_crm_funnel_summary`
   - 在 `DataTableRegistry` 注册 2 表为 `STORE_SINGLE`；在 `demo_seed.sql` 补齐跨月演示汇总种子，执行 `make generate-db-init` 与 `bash scripts/generate-db-schema.sh`；更新 `SchemaInitIntegrationTest` 表数断言为 **84**。

2. **后端扩展（`erp-analytics` 保持仅依赖 `erp-common` + `erp-infra`）**
   - 新增 `GET /api/analytics/operating/aftersales`（结算/离厂确认口径：进厂台次、净产值、单车产值、工时/配件占比、售后直接毛利与配件毛利率、返修率、反结算次数与退补、配件库存 DIO、180 天呆滞件数/成本占比、低安全库存预警数；销售顾问 403；无配件成本权角色裁剪成本与毛利）。
   - 新增 `GET /api/analytics/operating/crm`（二级渠道/活动漏斗转化率、带交车毛利渠道 ROI、关怀任务履约/逾期/预约到店转化率、自售车籍留存三分法：本店维保留存 / 集团内跨店维保 / 沉默流失车籍；销售顾问仅可见本人 `SELF` 线索漏斗，隐藏花费/ROI/毛利与跨店留存大盘）。
   - 扩展 `GET /api/analytics/operating/drilldown`（支持售后工单/返修单/180 天呆滞件/低安全库存、CRM 渠道线索/逾期关怀任务/跨店维保车籍/沉默车籍明细下钻）。
   - 扩展 `GET /api/analytics/export`（支持售后与 CRM 分析 CSV 流式导出 + `SENSITIVE_READ` 审计 + 销售顾问 403）。
   - 扩展 `POST /api/analytics/query` 白名单（注册售后与 CRM 核心指标编码，禁止原始 SQL）。
   - 扩展 `AnalyticsSummaryService` 定时与手工重算逻辑，覆盖 `ana_daily_aftersales_summary` 与 `ana_daily_crm_funnel_summary` 的幂等重算，并复用双模式防串权短缓存（Key 含 `costFlag` / `scopeType` / `scopeHash`）。

3. **PC 前端扩展（`frontend-admin`）**
   - 扩展 `OperatingAnalyticsView.vue` 为 5 个 Tab：**订单 / 库存 / 客户 / 售后维保 / CRM 获客与留存**（复用全局筛选器、按需 ECharts 图表、点击下钻抽屉与 CSV 导出；0 硬编码色值；销售顾问隐藏库存与售后 Tab，CRM Tab 仅见本人线索漏斗且无导出按钮）。

4. **测试与文档同步**
   - 后端新增 `Phase3B2AftersalesCrmAnalyticsIntegrationTest`（覆盖售后口径/返修率/180 天呆滞件/低库存预警/配件成本裁剪/销售顾问 403、CRM 漏斗/带毛利 ROI/关怀履约/跨店与沉默车籍三分法/销售顾问 `SELF` 隔离、下钻/CSV 审计/白名单 `query`/汇总重算与架构只读守卫）；
   - 扩展 `e2e/tests/analytics.spec.ts` 覆盖售后维保 Tab、CRM 获客与留存 Tab、下钻抽屉与销售顾问权限隔离；
   - 同步更新 `AGENTS.md`（84 表）、`docs/design-docs/003-core-database-model.md`（补 2 张 `ana_*` 表）、`docs/QUALITY_SCORE.md`。

## 验证

- `make generate-db-init && bash scripts/generate-db-schema.sh`
- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`
- `cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build`
- `make verify-e2e`

## 结果（完成时填写）

- 实际结果：已完成数据库单一 `V1` 扩展（84 张表，新增 `ana_daily_aftersales_summary`、`ana_daily_crm_funnel_summary` 并注册为 `STORE_SINGLE`）、`erp-analytics` 售后维保/配件 FIFO 与 CRM 获客/留存分析、8 类下钻、CSV 审计导出、白名单查询、日汇总幂等重算、PC 5 Tab 看板与自动化测试；演示种子包含返修工单、180 天呆滞件、低安全库存、跨店维保与沉默车籍样本。
- 验证证据：`make generate-db-init && bash scripts/generate-db-schema.sh` 生成 84 表；`cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test` 通过（24 个测试类 / 94 项）；`cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build` 通过（4 个测试文件 / 18 项，构建无 >500 kB chunk 告警，最大 ECharts 分包 354.62 kB）；`make verify-e2e` 通过 22 项（21.7s）。
- 与计划的偏差：为实现销售顾问 403 与普通服务顾问可见但成本裁剪，售后接口允许角色集合扩展至 `AFTERSALES_MANAGER`、`WAREHOUSE_KEEPER`、`SERVICE_ADVISOR`，并按 `GROUP_ADMIN/GROUP_FINANCE/STORE_GM/STORE_FINANCE/AFTERSALES_MANAGER/WAREHOUSE_KEEPER` 裁剪成本；`GET /api/analytics/export` 对无成本权限角色导出时省略成本/毛利列。CRM 渠道 ROI 同时返回 `roi`（交车快照毛利/花费）与 `revenueRoi`（成交收入/花费），白名单 `POST /api/analytics/query` 额外接受 `AFTERSALES`、`CRM` 域及 `OPERATING` 域内售后/CRM 指标。
- 遗留技术债：MySQL 8 全量 84 表单一 `V1` 迁移与真实 Redis 7 缓存路径尚未在本次重跑；计划继续保留在 `active/` 待独立校验后归档。
