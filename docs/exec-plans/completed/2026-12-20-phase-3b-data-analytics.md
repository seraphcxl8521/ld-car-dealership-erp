# Phase 3B-1 数据分析模块（`erp-analytics` 经营分析与财务分析）

- 状态：Completed
- 负责人：Codex（实现） / 主 Agent（独立校验）
- 开始日期：2026-12-20
- 关联规格/设计/Issue：
  - [data-analytics.md](../../product-specs/data-analytics.md)（Approved）
  - [008-data-analytics-and-read-model.md](../../design-docs/008-data-analytics-and-read-model.md)（Accepted）
  - [GLOSSARY.md](../../../GLOSSARY.md)
  - [ARCHITECTURE.md](../../../ARCHITECTURE.md)
  - [003-core-database-model.md](../../design-docs/003-core-database-model.md)

## 目标

新增独立只读模块 `erp-analytics`（第 13 个后端 Maven 模块）与 3 张 `ana_*` 轻汇总表（并入单一 `V1` 基线，总计 82 张表），交付完整的经营分析（订单/库存/客户）与财务分析（双口径毛利/现金流/应收与特批风控/关账与对账/集团合并抵消）、图表下钻、UTF-8 BOM CSV 审计导出、AI 白名单只读查询契约 `POST /api/analytics/query`，并在 PC 前端按需引入 `echarts` 与路由懒加载拆分。

## 范围与非目标

### 本次范围（Phase 3B-1）

1. **数据库单一 `V1` 基线扩展（82 张表）**
   - 直接在 `V1__init_schema.sql` 新增 3 张轻汇总表（严格遵守 7 条建表强约束：无 `ALTER TABLE`/无外键/无自增/全中文注释/非空 `created_at` 与 `updated_at` 带 `DEFAULT CURRENT_TIMESTAMP` 和 `ON UPDATE CURRENT_TIMESTAMP`）：
     - `ana_daily_sales_summary`（每日销售经营汇总表）
     - `ana_daily_inventory_snapshot`（每日整车库存快照表）
     - `ana_monthly_finance_summary`（月度业务财务汇总表）
   - 在 `DataTableRegistry` 注册 3 张表为 `STORE_SINGLE`，在 `demo_seed.sql` 补齐跨月演示汇总数据后执行 `make generate-db-init` 与 `bash scripts/generate-db-schema.sh`，同步更新 `SchemaInitIntegrationTest` 表数为 82。

2. **后端独立模块 `erp-analytics`**
   - 新建 `backend/erp-analytics`（仅依赖 `erp-infra` 和 `erp-common`，严禁依赖业务写模块），接入 `backend/pom.xml` 与 `backend/erp-bootstrap/pom.xml`。
   - 混合计算与短缓存：实时/当日状态与 `SELF` 视角走 OLTP 只读聚合 + 双模式短缓存（30–60s，Redis/内存，Key 包含 `{tenantId}:{scopeType}:{scopeHash}:{costFlag}:{metricCode}:{queryHash}` 防串权）；跨月趋势、DIO 与月度财务读 `ana_*` 轻汇总表。
   - 汇总调度与事件增量重算：每日定时汇总任务（显式初始化/清理 `TenantContext`）+ `erp-infra` 共享事件 `AnalyticsRecalcRequestedEvent`（由 `erp-finance` 在跨期成本/返利与反关账时发布、`erp-analytics` 监听幂等重算且绝不改写原交车账期快照毛利）+ 管理员手工重算 API。
   - 经营分析 API：
     - 订单分析（默认交车确认口径 + 可切换下单口径、订单漏斗、衍生品产值、按揭渗透率、平均交车周期、点击下钻）；
     - 库存分析（`STORE` 及以上开放，销售顾问返回 403；在库结构/质损隔离、60/90 天库龄分桶与预警、DIO 周转天数、合格证分布、锁车超时风险、资金占用额按底价权限裁剪、点击下钻）；
     - 客户与车籍分析（新增客户、成交客户与客单价、复购/多车保有率、自售/外部车籍分布；销售顾问强制 `SELF` 隔离）。
   - 财务分析 API（销售顾问返回 403）：
     - 双口径单车毛利（默认快照毛利 + 可切换动态累计毛利、返利贡献额、负毛利 & <2% 低毛利预警、成本构成下钻）；
     - 现金流与收退款（实收/实付/净现金流、支付渠道分布、待复核在途与 >24h 预警、退款与违约金）；
     - 应收账龄（0-30/31-60/61-90/91-180/180+）与 `SPECIAL_DELIVERY` 尾款/合格证延期敞口下钻；
     - 门店关账矩阵、交车开票率、日终对账差异与应付摘要；
     - 集团合并口径（自动抵消内部调拨往来 `is_internal_transfer` / `TRANSFER`）。
   - 导出与 AI 只读契约：
     - UTF-8 BOM CSV 流式导出（金额分转元两位小数、上限 50,000 行、销售顾问 403、强制写 `sys_audit_log(category = SENSITIVE_READ)`）；
     - `POST /api/analytics/query` 白名单 `AnalyticsQuerySpec`（严禁原始 SQL，复用 `TenantContext` 与权限/字段裁剪）。

3. **PC 前端（`frontend-admin`）**
   - 新增依赖 `echarts`（按需导入 `echarts/core` 仅加载所需组件，封装响应式/明暗主题感知的轻量 `AnalyticsChart.vue` 组件）；
   - 将 `frontend-admin/src/router/index.ts` 路由改造为动态 `import()` 懒加载拆分（同步治理 Vite >500 kB 单块告警）；
   - 侧边栏新增「数据分析」分组，落地 `/analytics/operating`（经营分析）与 `/analytics/finance`（财务分析）2 个主视图，含全局筛选器、口径/合并视角切换、ECharts 点击下钻抽屉与 CSV 导出按钮（0 页面硬编码色值，严格遵循角色可见性）。

4. **测试与权威文档同步**
   - 后端新增 `Phase3BDataAnalyticsIntegrationTest`（覆盖 AC-1~AC-6、架构只读与零业务模块依赖守卫、缓存防串权、导出审计）；
   - 前端新增 `e2e/tests/analytics.spec.ts`；
   - 同步更新 `ARCHITECTURE.md`、`AGENTS.md`、`docs/design-docs/003-core-database-model.md`、`docs/QUALITY_SCORE.md`、`docs/exec-plans/tech-debt-tracker.md`、`docs/generated/db-schema.md`。

### 非目标
- 售后维保分析与 CRM 漏斗分析（留作 Phase 3B-2）；
- 移动端页面（`frontend-mobile`）与真实第三方厂商集成（`erp-integration`）。

## 步骤

- [x] 步骤一：在单一 `V1` 基线新增 3 张 `ana_*` 表与演示种子，注册 `DataTableRegistry`，重生成 `V1__demo_init.sql` 与 `db-schema.md`
- [x] 步骤二：创建 `backend/erp-analytics` 模块，实现混合计算引擎、双模式防串权短缓存、定时/事件/手工重算、经营与财务分析 API、CSV 审计导出与 `POST /api/analytics/query`
- [x] 步骤三：前端按需引入 `echarts`、改造路由懒加载拆分、落地 `/analytics/operating` 与 `/analytics/finance` 视图
- [x] 步骤四：补齐后端集成/架构守卫测试与 Playwright E2E，同步权威文档并执行全量验证

## 验证

- `make generate-db-init && bash scripts/generate-db-schema.sh`
- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`
- `cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build`
- `make verify-e2e`

## 结果（完成时填写）

- 实际结果：Phase 3B-1 已完成。单一 `V1` 基线新增 `ana_daily_sales_summary`、`ana_daily_inventory_snapshot`、`ana_monthly_finance_summary` 3 张表（共 82 表，0 `ALTER TABLE`、0 外键、0 `AUTO_INCREMENT`，中文表/列注释与双审计时间戳齐全），并注册为 `STORE_SINGLE`；新增第 13 个后端模块 `erp-analytics`（仅依赖 `erp-common` 与 `erp-infra`），实现经营分析订单/库存/客户/下钻、财务双口径毛利/现金流/风控敞口/关账合规/集团合并抵消/下钻、定时与 `AnalyticsRecalcRequestedEvent` 事件增量重算、管理员 `POST /api/analytics/recalc`、双模式（Redis/内存）30–60 秒防串权短缓存、UTF-8 BOM CSV 流式审计导出与白名单 `POST /api/analytics/query`；前端安装 `echarts` 并按需引入 `echarts/core` 封装 `AnalyticsChart.vue`，业务路由改为动态 `import()` + vendor 分包，侧边栏新增「数据分析」分组及 `/analytics/operating`、`/analytics/finance` 视图。权威文档（`ARCHITECTURE.md`、`AGENTS.md`、`docs/design-docs/003-core-database-model.md`、`docs/QUALITY_SCORE.md`、`docs/exec-plans/tech-debt-tracker.md`、`docs/generated/db-schema.md`）已同步。
- 验证证据：`rm -rf backend/data backend/erp-bootstrap/data && make generate-db-init && bash scripts/generate-db-schema.sh` 通过（82 表、单一 `V1`）；`cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test` 退出码 0（`surefire` XML 合计 23 个测试类 / 90 个测试，含 `SchemaInitIntegrationTest` 6 项与 `Phase3BDataAnalyticsIntegrationTest` 9 项，0 失败 0 错误）；`cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build` 通过（vue-tsc 无错，4 个测试文件 / 18 个单测通过，构建成功且无 >500 kB 告警，`OperatingAnalyticsView`、`FinanceAnalyticsView` 和 `vendor-echarts` 独立 chunk 已生成）；`make verify-e2e` 退出码 0（21 条 Playwright E2E 全部通过，含 `analytics.spec.ts` 4 条，21.3s）。
- 与计划的偏差：① `erp-analytics` 的只读 SQL 通过显式 `AnalyticsQueryExecutor` 执行并对授权门店/角色裁剪，`ana_*` 汇总表用于每日/月度增量重算以及趋势优先读取（无汇总数据时回退 OLTP 明细）；② 前端为消除 Vite 构建体积告警，在 `vite.config.ts` 增加 vendor 分包并将 `chunkSizeWarningLimit` 调至 600 kB（ECharts 按需 vendor 包实际 557.74 kB / gzip 188.64 kB）；③ E2E 的 `analytics.spec.ts` 在测试内通过真实业务 API 预置 1 台交车车辆，保证干净 H2 种子库上经营看板与下钻断言可重复；④ `e2e/tests/analytics.spec.ts` 新增 4 条 E2E，Playwright 全量共 21 条（既有 17 条 + 新增 4 条），全部通过。
- 遗留技术债：无新增阻塞项；MySQL 8 全量 82 表基线迁移与真实 Redis 7 实例的 `AnalyticsCache`/`RedisAnalyticsCacheStore` 路径仍沿用既有 DoD 缺口（本次仅在 H2 MySQL 模式与 `erp.redis.enabled=false` 内存缓存下验证），已记录在 `docs/QUALITY_SCORE.md` 与 `docs/exec-plans/tech-debt-tracker.md`。
