# ADR-012: 单据时间模型、存储类型与列表查询规范（Document Time Model & Query Standards）

- 状态：Accepted（阶段 1 + 阶段 2 + 阶段 3 已落地，含 V1 基线 DDL、后端状态流转、统一列表时间查询与前端筛选）
- 决策日期：2026-12-25
- 最近更新：2026-12-30
- 关联文档：[ADR-003](003-core-database-model.md)、[core-beliefs.md](core-beliefs.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[ADR-008](008-data-analytics-and-read-model.md)、[ADR-018](018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- 演进说明（2026-12-30，ADR-018）：本文保留 ADR-012 定稿时的历史背景；文中 H2 Demo 模式与 96 张表计数已由 [ADR-018](018-auth-redis-shedlock-http-and-mysql-test-standardization.md) 演进为 Docker MySQL 8.0（`erp_demo`）+ Redis 7（DB 0）与 97 张表（96 张业务表 + 第三方框架表 `shedlock`）。

---

## 1. 背景与问题

在盘点当前 `V1__init_schema.sql`（96 张表）与各业务单据实现后，暴露出三类系统性问题：

1. **数据库时间类型存在文档与实现冲突，且 `TIMESTAMP` 存在生产隐患**：
   - [ADR-003](003-core-database-model.md) 第 1.2 节规定“时间统一使用 `DATETIME(3)`”，但同文档第 1.3 节和当前 `V1__init_schema.sql` 中全库 245 个时间列均写成了无毫秒精度的 `TIMESTAMP`（`DATETIME` 为 0 个）。
   - MySQL `TIMESTAMP` 上限为 `2038-01-19 03:14:07` UTC（距今仅 11 年），租户服务到期、车辆延保/按揭合同、长期历史归档存在明确的 2038 溢出风险。
   - 后端统一使用无时区的 `LocalDateTime`，`JacksonConfig` 序列化格式为 `yyyy-MM-dd HH:mm:ss`，`application.yml` 未显式锁定应用/Jackson 时区；而 MySQL `TIMESTAMP` 依赖会话 `time_zone` 自动转换，H2 Demo 模式又不复现该行为（历史背景：ADR-018 已移除 H2），极易在生产或报表导出时产生 8 小时静默偏移。
   - 无毫秒精度导致同秒内多条流水与配件 FIFO 批次（`aft_part_stock_batch.received_at`）无法仅凭时间稳定排序。
2. **业务单据时间字段缺失且跨模块不对称**：
   - 生命周期最长的 `sal_order`（新车销售订单）仅有 `created_at`、`updated_at`、`delivered_at`，缺失签约、定金、结清、放车审批、约定交车日、取消等全部关键节点。
   - 采购单（整车/配件）、应收应付单、配件调拨单、接车环检单、配件采购退货单几乎仅有 `created_at`/`updated_at`，无法支撑履约时效、账龄逾期、在途跟踪与 SLA 考核。
   - 同类单据不对称：`veh_transfer_order` 有 `shipped_at`/`received_at`，`aft_part_transfer_order` 却为空；`aft_part_purchase_receipt` 有 `received_at`，`aft_part_purchase_return` 却无 `returned_at`。
   - 命名不统一：整车盘点完成时间叫 `completed_at`，配件盘点叫 `finished_at`；维保预约时间叫 `appt_time` 而非 `*_at`。
3. **单据列表时间查询缺少统一契约**：
   - 当前除 `erp-analytics`、审计日志、CRM 预约和 HR 考勤外，多数业务单据列表 API 尚未提供标准化日期范围筛选参数，也未明确“按创建时间 vs 按业务里程碑时间”的切换规范。

---

## 2. 约束

- 项目尚处于首次生产发布前的单一 `V1` 压平窗口期（见 [core-beliefs.md](core-beliefs.md) 第 8 条），可在 `V1__init_schema.sql` 一步到位重构并同步更新 `V1__demo_init.sql` 与 `docs/generated/db-schema.md`。
- 全库 96 张表均强制保留非空 `created_at` 与 `updated_at`（零例外），由 DB 默认值与 `ErpMetaObjectHandler` 双兜底，并由 `SchemaInitIntegrationTest` 门禁校验。
- 本系统面向中国大陆多门店 4S 车行集团运营，不涉及跨时区门店混合记账。
- 业务单据不可随意回溯篡改历史业务时间，防止绕过会计期间守卫（`fin_accounting_period`）与审计追溯链。

---

## 3. 核心决策

### 3.1 存储类型与全局时区：`DATETIME(3)` + `Asia/Shanghai`

1. **数据库列类型**：
   - 全库所有日期时间列（含 `created_at`、`updated_at` 及全部业务时间戳）统一从 `TIMESTAMP` 改为 `DATETIME(3)`。
   - 全库通用审计列统一定义为：
     - `created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间'`
     - `updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'`
   - 仅表达日历日期、无需时分秒的业务字段（如预计到车日、约定交车日、应收应付到期日、对账日期、考勤日期、统计日期、入离职日期）统一使用 `DATE`。
   - 会计期间/考勤月份继续使用 `VARCHAR(7)`（`YYYY-MM`）。
2. **全链路时区锁定**：
   - 应用启动入口（`erp-bootstrap` `TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))`）、`application.yml`（`spring.jackson.time-zone: Asia/Shanghai`）、MySQL JDBC 连接串（`serverTimezone=Asia/Shanghai`）及容器环境变量（`TZ=Asia/Shanghai`）四处统一锁定 `Asia/Shanghai`。
   - Java 侧继续统一使用 `LocalDateTime` / `LocalDate`，API 默认序列化格式保持 `yyyy-MM-dd HH:mm:ss`（日期为 `yyyy-MM-dd`）；数据库保留毫秒精度用于同秒排序与审计追溯。

### 3.2 单据时间补齐粒度：核心里程碑 + 业务计划日

采用“**核心业务里程碑 + 业务计划日**”粒度，不为每个状态枚举机械 1:1 建列，也不将高频查询字段过度下沉到流水表：

- **纳入主表列的标准**（满足任一即可）：
  1. 单据列表按时间筛选或排序的高频字段；
  2. 经营分析、财务核算、账龄/库龄、履约 SLA 统计的直接口径字段；
  3. 强业务展示字段（合同签署、收发货、交付、结算、取消/作废等关键履约节点，以及预计到车、约定交车、到期日、超时时间等计划/期限字段）。
- **不纳入主表列的过程时间**：非核心中间状态切换与多次往返流转记录，统一由 `sys_audit_log` 或领域流水表（`veh_vehicle_txn`、`apr_task` 等）承载。

### 3.3 业务发生时间 vs 系统落库时间（补录边界）

- **允许独立指定业务日期/业务发生时间的范围**（仅限财务核算与盘点基准）：
  - `fin_payment_txn.occurred_at`（资金实际发生时间）
  - `fin_vehicle_cost_item.biz_occurred_at`（单车成本业务发生/确认时间）
  - `fin_invoice_record.issued_at`（实际开票时间）
  - `fin_reconciliation_batch.bill_date`（对账账单日期）
  - `veh_stocktake_order.stocktake_date` / `aft_part_stocktake_order.stocktake_date`（盘点基准日期）
- **系统自动写入范围**：其余所有业务单据（采购、调拨、销售、交车、接车、维保工单、收退货、线索、预约、审批等）的里程碑时间戳均由系统在动作执行时自动写入当前时刻，**不支持前端手工回填或改写历史时间**，确保账期守卫、库存 FIFO 时序与审计链不可绕过。

### 3.4 命名规范与列表查询口径

1. **统一命名规范**：
   - 所有日期时间列（`DATETIME(3)`）一律以 `*_at` 结尾；
   - 所有纯日期列（`DATE`）一律以 `*_date` 结尾；
   - 历史不一致字段在 V1 窗口期统一修正：
     - `crm_service_appointment.appt_time` → `appointed_at`
     - `aft_part_stocktake_order.finished_at` → `completed_at`（与 `veh_stocktake_order.completed_at` 对齐）
2. **单据列表时间查询契约**：
   - 所有单据分页列表 API 统一支持可选查询参数：
     - `timeField`（可选，枚举白名单，默认 `createdAt`）
     - `startDate`（可选，`YYYY-MM-DD`，闭区间起点 `00:00:00.000`）
     - `endDate`（可选，`YYYY-MM-DD`，转换后为次日开区间 `< endDate + 1 day 00:00:00.000`，避免 `DATETIME(3)` 漏掉 `23:59:59.001–999`）
   - 默认按 `created_at`（开单/创建时间）过滤；高频单据通过 `timeField` 白名单支持切换主业务时间维度（详见第 4 节）。
3. **单据列表排序契约（2026-12-30 补充）**：
   - 所有单据分页列表 API 统一支持可选查询参数 `sortField`（排序字段）与 `sortOrder`（`asc` / `desc`）；未传时保持各接口原有默认排序。
   - `sortField` 必须命中各接口代码内白名单（`DocumentSort.resolve`），非法字段返回 400；MyBatis SQL 使用 `<choose>` 固定列名分支拼接 `ORDER BY`，不使用 `${}`，并在排序方向后追加同向 `id` 作为稳定 tie-breaker。
   - 导出接口同样支持 `sortField` / `sortOrder`，与列表排序保持一致。
   - 跨模块关联字段（客户姓名/手机号、供应商名称、采购单号、员工姓名等经 Facade/端口 enrich 的字段）**不支持排序**，表头不显示排序箭头，以遵守 ADR-010 的模块边界与 TD-003 只减不增约束。
   - 前端 `useDocumentQuery` 统一管理 `sortField` / `sortOrder` 状态、URL 同步与 `setSort`；列表页本模块数据列（「操作」列除外）使用 `sortable="custom"` + `@sort-change`，重置时调用 `clearSort()` 清除表头箭头。
4. **单据列表分页、计数与合计行契约（2026-12-30 补充）**：
   - 所有单据分页列表 API 统一支持可选查询参数 `withTotal`：缺省或 `true` 时执行 count 并返回 `total` 与 `summary.totalCount`；`false` 时跳过 count，返回 `total=0`、`summary.totalCount=null`，当前页数据照常返回。
   - 前端 `useDocumentQuery.buildQueryParams()` 在分页请求中默认传 `withTotal=false`；`buildCountParams()` 传 `withTotal=true&page=1&size=1`，仅在用户点击底部「共 ? 条」占位符时复用列表接口查询总数。
   - 分页控件统一为 `DocumentPager`（上一页、第 X 页、下一页、每页条数、跳页），`DocumentCountHint` 显示「共 ? 条」或已查询总数；下一页可用性由当前页返回条数是否达到每页条数判断（`items.length >= size`），不依赖 `total`。
   - 列表页表格统一加 `show-summary` 与 `createSummaryMethod`（`utils/tableSummary.ts`）：第一列显示「合计」，仅对配置的金额列（分）与数量列求和，仅汇总当前页，支持嵌套列 `prop`。
   - 列表页统一使用 `.document-page` 自适应高度布局：页面占满视口，筛选栏固定，表格区域 `flex:1` 内部滚动，分页栏固定在底部；筛选条件变化（查询/重置/切换 Tab）时清空已查询总数，重新显示「?」。

---

## 4. 分业务域单据时间字段补齐矩阵

> 说明：下表仅列出各业务单据**需新增或重命名**的字段，所有表均已具备 `created_at` 与 `updated_at`（统一改为 `DATETIME(3)`）。

### 4.1 整车库存域（`erp-vehicle`）

| 单据表 | 已有业务时间 | 新增 / 调整字段 | 类型 | 中文注释与业务用途 | 列表 `timeField` 白名单 |
| --- | --- | --- | --- | --- | --- |
| `veh_purchase_order` | 无 | `approved_at` | `DATETIME(3) NULL` | 审批通过时间 | `createdAt`（默认）、`approvedAt`、`expectedArrivalDate`、`completedAt` |
| | | `expected_arrival_date` | `DATE NULL` | 预计到车日期（在途逾期预警） | |
| | | `completed_at` | `DATETIME(3) NULL` | 全部入库完成时间 | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |
| `veh_transfer_order` | `shipped_at`, `received_at` | `approved_at` | `DATETIME(3) NULL` | 审批通过时间 | `createdAt`（默认）、`shippedAt`、`receivedAt` |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |
| `veh_stocktake_order` | `completed_at` | `stocktake_date` | `DATE NOT NULL` | 盘点基准日期 | `createdAt`（默认）、`stocktakeDate`、`completedAt` |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |

### 4.2 新车销售与签章域（`erp-sales` / `erp-integration`）

| 单据表 | 已有业务时间 | 新增 / 调整字段 | 类型 | 中文注释与业务用途 | 列表 `timeField` 白名单 |
| --- | --- | --- | --- | --- | --- |
| `sal_order` | `delivered_at` | `signed_at` | `DATETIME(3) NULL` | 订单签约时间（下单口径） | `createdAt`（默认）、`signedAt`、`deliveredAt`、`expectedDeliveryDate` |
| | | `deposit_paid_at` | `DATETIME(3) NULL` | 定金到账时间 | |
| | | `full_paid_at` | `DATETIME(3) NULL` | 车款结清时间 | |
| | | `delivery_approved_at` | `DATETIME(3) NULL` | 放车审批通过时间 | |
| | | `expected_delivery_date` | `DATE NULL` | 约定交车日期（期货配车/逾期跟进） | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消/退订完成时间 | |
| `sal_delivery_record` | `delivered_at`, `accounting_period` | 无新增 | — | 交车确认口径权威表 | `deliveredAt`（默认）、`createdAt` |
| `ext_esign_contract` | `signed_at` | `sent_at` | `DATETIME(3) NULL` | 发起签署时间 | `createdAt`（默认）、`signedAt`、`expiresAt` |
| | | `expires_at` | `DATETIME(3) NULL` | 签署截止时间（对应 `EXPIRED` 状态） | |
| | | `voided_at` | `DATETIME(3) NULL` | 作废时间 | |

### 4.3 售后维保与配件域（`erp-aftersales`）

| 单据表 | 已有业务时间 | 新增 / 调整字段 | 类型 | 中文注释与业务用途 | 列表 `timeField` 白名单 |
| --- | --- | --- | --- | --- | --- |
| `aft_reception` | 无 | `arrived_at` | `DATETIME(3) NOT NULL` | 客户实际到店时间（默认同创建时间） | `createdAt`（默认）、`arrivedAt` |
| | | `converted_at` | `DATETIME(3) NULL` | 转维保工单时间 | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |
| `aft_work_order` | `qc_at`, `settled_at`, `closed_at` | `dispatched_at` | `DATETIME(3) NULL` | 派工时间 | `createdAt`（默认）、`settledAt`、`closedAt`、`promisedFinishAt` |
| | | `repair_started_at` | `DATETIME(3) NULL` | 开工时间（车间施工工效） | |
| | | `promised_finish_at` | `DATETIME(3) NULL` | 承诺交车时间（客户 SLA） | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消/作废时间 | |
| `aft_work_order_reversal` | `completed_at` | `approved_at` | `DATETIME(3) NULL` | 审批通过时间 | `createdAt`（默认）、`completedAt` |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消/驳回时间 | |
| `aft_part_purchase_order` | 无 | `approved_at` | `DATETIME(3) NULL` | 审批通过时间 | `createdAt`（默认）、`approvedAt`、`expectedArrivalDate`、`completedAt` |
| | | `expected_arrival_date` | `DATE NULL` | 预计到货日期 | |
| | | `completed_at` | `DATETIME(3) NULL` | 全部收货完成时间 | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |
| `aft_part_purchase_receipt` | `received_at` | 无新增 | — | 已具备收货时间 | `receivedAt`（默认）、`createdAt` |
| `aft_part_purchase_return` | 无 | `returned_at` | `DATETIME(3) NOT NULL` | 退货出库时间（与收货单对称） | `returnedAt`（默认）、`createdAt` |
| `aft_part_transfer_order` | 无 | `approved_at` | `DATETIME(3) NULL` | 审批通过时间 | `createdAt`（默认）、`shippedAt`、`receivedAt` |
| | | `shipped_at` | `DATETIME(3) NULL` | 调出方发货时间（与整车调拨对称） | |
| | | `received_at` | `DATETIME(3) NULL` | 调入方收货时间（与整车调拨对称） | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |
| `aft_part_stocktake_order` | `finished_at` | 重命名 `finished_at` → `completed_at` | `DATETIME(3) NULL` | 盘点完成时间（与整车盘点命名一致） | `createdAt`（默认）、`stocktakeDate`、`completedAt` |
| | | `stocktake_date` | `DATE NOT NULL` | 盘点基准日期 | |
| | | `approved_at` | `DATETIME(3) NULL` | 盈亏审批通过时间 | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |

### 4.4 财务域（`erp-finance`）

| 单据表 | 已有业务时间 | 新增 / 调整字段 | 类型 | 中文注释与业务用途 | 列表 `timeField` 白名单 |
| --- | --- | --- | --- | --- | --- |
| `fin_receivable` | 无 | `due_date` | `DATE NULL` | 应收账期到期日（账龄/逾期统计） | `createdAt`（默认）、`dueDate`、`paidAt` |
| | | `paid_at` | `DATETIME(3) NULL` | 结清时间 | |
| | | `closed_at` | `DATETIME(3) NULL` | 关闭时间 | |
| `fin_payable` | 无 | `due_date` | `DATE NULL` | 应付账期到期日（供应商账期预警） | `createdAt`（默认）、`dueDate`、`paidAt` |
| | | `paid_at` | `DATETIME(3) NULL` | 付清时间 | |
| | | `closed_at` | `DATETIME(3) NULL` | 关闭时间 | |
| `fin_payment_order` | `confirmed_at` | `paid_at` | `DATETIME(3) NULL` | 支付成功时间（区分出纳复核） | `createdAt`（默认）、`paidAt`、`confirmedAt` |
| | | `expires_at` | `DATETIME(3) NULL` | 支付单超时关闭时间 | |
| `fin_payment_txn` | `occurred_at`, `accounting_period` | 无新增 | — | 资金实收实付权威流水 | `occurredAt`（默认）、`createdAt` |
| `fin_refund_order` | `refunded_at`, `accounting_period` | `approved_at` | `DATETIME(3) NULL` | 退款审批通过时间 | `createdAt`（默认）、`refundedAt` |
| `fin_invoice_record` | `issued_at`, `accounting_period`, `action_period` | `voided_at` | `DATETIME(3) NULL` | 作废时间 | `issuedAt`（默认）、`createdAt` |
| | | `red_dashed_at` | `DATETIME(3) NULL` | 红冲时间 | |
| `fin_accounting_period` | `period_month`, `closed_at` | `reopened_at` | `DATETIME(3) NULL` | 最近一次反关账时间 | 按 `periodMonth` 查询 |
| `fin_reconciliation_batch` | `bill_date` | `resolved_at` | `DATETIME(3) NULL` | 差异全部处理完成时间 | `billDate`（默认）、`createdAt` |

### 4.5 CRM、审批与 HR 域（`erp-crm` / `erp-approval` / `erp-hr`）

| 单据表 | 已有业务时间 | 新增 / 调整字段 | 类型 | 中文注释与业务用途 | 列表 `timeField` 白名单 |
| --- | --- | --- | --- | --- | --- |
| `crm_lead` | `next_follow_at` | `first_followed_at` | `DATETIME(3) NULL` | 首次跟进时间（线索响应 SLA） | `createdAt`（默认）、`nextFollowAt`、`lastFollowedAt`、`convertedAt` |
| | | `last_followed_at` | `DATETIME(3) NULL` | 最近跟进时间（超期未跟进提醒） | |
| | | `converted_at` | `DATETIME(3) NULL` | 成交转化时间 | |
| | | `lost_at` | `DATETIME(3) NULL` | 战败归档时间 | |
| `crm_service_appointment` | `appt_time` | 重命名 `appt_time` → `appointed_at` | `DATETIME(3) NOT NULL` | 预约到店时间（命名对齐 `*_at`） | `appointedAt`（默认）、`createdAt` |
| | | `arrived_at` | `DATETIME(3) NULL` | 实际到店核销时间 | |
| | | `cancelled_at` | `DATETIME(3) NULL` | 取消时间 | |
| `crm_care_task` | `due_date`, `completed_at` | `closed_at` | `DATETIME(3) NULL` | 关闭时间 | `dueDate`（默认）、`createdAt`、`completedAt` |
| `apr_instance` / `hr_perf_review` | `finished_at` / `confirmed_at` | 无新增（仅统一 `DATETIME(3)`） | — | 现有节点已完整 | `createdAt`（默认）、`finishedAt` / `confirmedAt` |

---

## 5. 备选方案与取舍理由

| 决策维度 | 采用方案 | 备选方案及未采用原因 |
| --- | --- | --- |
| **时间类型与时区** | `DATETIME(3)` + 全局 `Asia/Shanghai` | 备选：全链路 UTC + `Instant`/`OffsetDateTime`。当前全部实体、前端与报表均面向国内单时区运营，且 `LocalDateTime` 已渗透 15 个模块，切 UTC 改造成本与认知成本远高于收益；继续留用 `TIMESTAMP` 则存在 2038 上限和会话时区静默偏移风险。 |
| **单据时间粒度** | 核心里程碑 + 业务计划日 | 备选 1：全状态 1:1 建列（表过宽，大量低频中间态字段无人查询）；备选 2：极简主表 + 独立状态历史表（列表筛选与统计必须频繁 JOIN，破坏单表索引效率）。 |
| **业务时间补录** | 仅财务流水/成本/发票与盘点基准允许独立指定，其余系统自动落库 | 备选：所有单据开放手工修改单据日期。容易导致跨月倒填绕过关账卡控、破坏配件 FIFO 与审计真实性。 |
| **列表查询口径** | 默认 `created_at`，高频单据支持 `timeField` 切换 | 备选：不同单据各自用不同默认字段。容易造成一线门店人员“今天新建的单子按今天搜不到”的困惑；采用统一默认 `created_at` + 显式维度切换最直观。 |

---

## 6. 影响范围与分阶段落地计划（后续实现参考）

> 以下三阶段均已按本文规范落地，代码、V1 基线 DDL、Demo 种子、生成物与前端筛选已同步更新。

1. **阶段 1：基线类型与时区统一（P0，已落地）**
   - 将 `V1__init_schema.sql` 全库 245 个 `TIMESTAMP` 列统一替换为 `DATETIME(3)`（含 `DEFAULT CURRENT_TIMESTAMP(3)` / `ON UPDATE CURRENT_TIMESTAMP(3)`）。
   - 在 `erp-bootstrap` 启动类、`application.yml`、Docker Compose / JDBC 参数锁定 `Asia/Shanghai`。
   - 补齐 `SchemaInitIntegrationTest` 门禁：断言全库禁止出现 `TIMESTAMP` 列，所有 `*_at` 为 `DATETIME(3)`、所有 `*_date` 为 `DATE`。
   - 重生成 `V1__demo_init.sql` 与 `docs/generated/db-schema.md`。
2. **阶段 2：单据核心里程碑与计划日期补齐（P1，已落地）**
   - 按第 4 节矩阵在 `V1__init_schema.sql` 补齐字段及必要联合索引（以 `(tenant_id, store_id, <time_col>)` 为原则）。
   - 更新对应实体、状态流转 Service（在审批、签约、收款、派工、发收货、取消、作废等节点原子回填对应时间戳）与字段重命名（`appointed_at`、`completed_at`）。
   - 更新 Demo 种子数据，使示例单据具备完整的历史里程碑时间。
3. **阶段 3：统一单据列表时间查询与前端筛选（P2，已落地）**
   - 在 `erp-common` 提供统一日期范围解析工具（`startDate` → `LocalDateTime` 闭区间，`endDate` → 次日 `00:00:00` 开区间）与白名单 `timeField` 校验，杜绝前端传入任意列名导致 SQL 注入。
   - 为各单据分页接口接入 `timeField` / `startDate` / `endDate`，并在 `frontend-admin` 列表页提供统一日期范围选择器与时间维度下拉框。

---

## 7. 验证方式（已执行）

- `SchemaInitIntegrationTest`：验证全库 96 张表 0 个 `TIMESTAMP` 列、全表 `created_at`/`updated_at` 均为 `DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)`、中文表/列注释齐全。
- MySQL 8.0（Docker）与 H2 Demo 双环境验证（历史记录：ADR-018 已移除 H2，当前在真实 Docker MySQL 8.0 `erp_test` 上验证）：写入 `2045-01-01 00:00:00.123`（超过 2038 年）不报错，且读写毫秒与时区完全一致、无 8 小时偏移。
- 业务单据状态流转单测：验证各关键状态变更自动回填对应里程碑时间且不可被前端请求体恶意覆盖。
- 分页查询边界测试：验证 `endDate = 2026-12-25` 能命中 `2026-12-25 23:59:59.999` 且不命中 `2026-12-26 00:00:00.000`。

实现状态：

- `V1__init_schema.sql` 全库 245 个历史 `TIMESTAMP` 列已统一为 `DATETIME(3)`，`SchemaInitIntegrationTest` 与 `ProductionConfigTest` 已覆盖类型、毫秒精度、2038 后日期与 `Asia/Shanghai` 配置门禁。
- 第 4 节矩阵字段、重命名（`appointed_at`、`completed_at`）、索引与状态流转回填已落地，Demo 种子与 `V1__demo_init.sql`、`docs/generated/db-schema.md` 已重生成。
- `DocumentTimeQuery` 与 `DocumentTimeQueryIntegrationTest` 已覆盖白名单校验、闭区间/次日开区间边界、`DATE` 字段闭区间以及服务端里程碑不可被请求体覆写。
