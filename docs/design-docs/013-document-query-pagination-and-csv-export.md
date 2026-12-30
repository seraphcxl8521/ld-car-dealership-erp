# ADR-013: 单据统一分页查询、界面布局与受控 CSV 导出规范（Document Query, Pagination & CSV Export）

- 状态：Accepted（阶段 1 + 阶段 2 + 阶段 3 已全部落地并完成前后端独立集成校验）
- 决策日期：2026-12-25
- 最近更新：2026-12-25
- 关联文档：[ADR-012](012-document-time-model-and-query-standards.md)、[ADR-004](004-audit-trail-and-traceability.md)、[SECURITY.md](../SECURITY.md)、[FRONTEND.md](../FRONTEND.md)、[GLOSSARY.md](../../GLOSSARY.md)

---

## 1. 背景与问题

在 [ADR-012](012-document-time-model-and-query-standards.md) 补齐全库 `DATETIME(3)` 与单据时间查询基础后，对全后端 Controller 与 `frontend-admin` 40 个视图的系统性盘点暴露出五大结构性缺口：

1. **核心财务与交付台账缺少查询界面**：后端已有 `fin_receivable`（应收单）、`fin_payment_txn`（实收实付流水）、`sal_delivery_record`（交车记录）、`veh_stocktake_order`（整车盲盘单）、`aft_reception`（接车环检单）等查询接口，但前端 0 处列表引用或仅塞在下拉框中，无法独立检索与对账。
2. **业务过滤条件普遍缺失**：除 `crm_lead` 与 `fin_invoice_record` 外，绝大多数单据列表接口仅有时间筛选，缺少最常用的 `status`（状态）与 `keyword`（单号/VIN/车牌/客户/手机号/供应商）过滤。
3. **全前端 0 分页、后端全量拉取**：除审批中心与审计日志外，全部业务单据列表接口均直接返回无上限 `List<T>`，`frontend-admin` 中 `el-pagination` 为 0，数据量增长后存在明显的渲染卡顿与内存风险。
4. **前端查询栏与首屏布局体验割裂**：除审计日志外全无“重置”按钮、无快捷日期预设、无 URL Query 同步（进详情再返回列表筛选丢失）；多个列表页将大块“新建单据表单”直接堆在列表正上方，首屏被表单占满。
5. **缺少统一的受控 CSV 导出能力**：业务人员需要在各单据查询页按当前筛选条件导出 CSV 对账与汇报，但必须受单次 10,000 条上限、PII 脱敏、底价裁剪、防公式注入、强审计与频次限流保护。

---

## 2. 约束

- **安全红线（[SECURITY.md](../SECURITY.md)）**：
  - 导出严格复用多租户/门店/大区/本人（`ALL_TENANT`/`REGION`/`STORE`/`SELF`）数据范围隔离，禁止越权导出他店或他人数据；
  - 客户手机号、身份证号在批量 CSV 中**强制脱敏**，绝不批量导出明文 PII；
  - 无商业底价/配件成本查看权限的角色，导出中对应成本/底价列必须裁剪或留空；
  - 每次导出必须写入 `sys_audit_log`（记录操作人、单据类型、筛选条件 JSON、导出行数、结果）并受单人频次配额限流。
- **性能与一致性**：单次 CSV 导出上限做成可配置项（`erp.export.max-rows`，支持环境变量 `ERP_EXPORT_MAX_ROWS`，默认 **10,000 条**），超限硬拦截并提示实际命中条数与当前上限，禁止静默截断造成财务/经营对账漏数；服务端采用流式分批查询写出，避免大批量对象同时常驻堆内存。
- **V1 窗口期红利**：项目尚未对外发布生产，可一次性将单据列表返回结构统一升级为 `PageResult<T>`，避免上线后维护新旧两套契约。

---

## 3. 核心决策

### 3.1 缺失单据查询界面的分级补齐

为避免侧栏菜单过度膨胀，同时彻底消除财务、交付与库存盘点的查询盲区，采用分级补齐：

| 层级 | 单据 | 落地入口规划 |
| --- | --- | --- |
| **独立页 / 一级 Tab** | `fin_receivable`（应收单）、`fin_payment_order`（支付单）、`fin_payment_txn`（资金流水） | 升级 `CashierReviewView` 或拆分为「收款与资金」多 Tab 页（待复核队列 / 应收单台账 / 支付单 / 实收实付流水） |
| **独立页 / 一级 Tab** | `sal_delivery_record`（交车记录） | 销售订单模块下增加「交车记录」Tab 或同组独立页面 `/sales-deliveries` |
| **独立页 / 一级 Tab** | `veh_stocktake_order`（整车盲盘单） | 在 `VehicleTransfersView` 升级为「调拨与盘点」双 Tab 独立查询列表（或独立 `/vehicle/stocktakes`），替代当前下拉框 |
| **主单据同页 Tab** | `aft_reception`（接车环检单） | 在 `WorkOrderListView` 内提供「维保工单 / 接车环检单」双 Tab 切换 |
| **上下文子台账** | `ext_esign_contract`（电子签章合同）、`aft_work_order_reversal`（反结算单）、`aft_part_purchase_receipt` / `return`（配件收退货单） | 保留在销售单/工单/配件采购单详情上下文内查阅；后续按实际使用频次决定是否升格为全局台账 |

### 3.2 统一服务端分页与标准过滤契约

1. **统一分页请求参数**：
   - `page`（默认 `1`，最小 `1`）
   - `size`（默认 `20`，允许范围 `1..100`；超出 `100` 自动钳位或报 `400`）
   - `status`（可选，单状态或逗号分隔多状态白名单）
   - `keyword`（可选，Trim 后模糊匹配该单据的核心检索键：单号、VIN、车牌号、客户姓名/脱敏或盲索引手机号、供应商名称等）
   - `timeField`、`startDate`、`endDate`（沿用 [ADR-012](012-document-time-model-and-query-standards.md) 的 `DocumentTimeQuery` 白名单与半开区间约定）
2. **统一分页响应结构 `PageResult<T>`**（定义于 `erp-common`）：
   ```json
   {
     "items": [],
     "total": 128,
     "page": 1,
     "size": 20,
     "summary": {
       "totalCount": 128,
       "totalAmountCents": "245000000"
     }
   }
   ```
   - `summary` 为可选对象：金额类核心台账（销售订单、维保工单、应收单、应付单、支付单、资金流水、退款单、发票）随分页结果返回当前筛选条件下的总单数与关键金额合计（单位分，序列化为字符串），其余非金额单据省略 `summary`。
   - 后端统一采用数据库级分页（MyBatis-Plus `Page<T>` 或显式 `COUNT(*)` + `LIMIT/OFFSET`），杜绝全表查出后在内存中切片。

### 3.3 前端通用查询栏与列表页布局规范

1. **抽离通用组件 `DocumentFilterBar.vue` 与 `DocumentPager.vue`（原 `DocumentPagination.vue`，2026-12-30 改为上一页/第 X 页/下一页 + 每页条数/跳页，并新增 `DocumentCountHint.vue` 与 `createSummaryMethod` 合计行）**：
   - **筛选区**：关键词输入框（支持回车触发查询）+ 状态下拉 + 单据专属维度下拉 + 时间维度选择（`timeField`）+ 日期范围选择器（内置快捷预设：**今日 / 近 7 天 / 本月 / 上月**）+ 「查询」「重置」「导出 CSV」按钮。
   - **URL Query 双向同步**：筛选条件、当前页码与每页条数同步到路由 `query`，保证刷新页面或从详情页返回列表时筛选状态自动恢复。
   - **汇总展示（2026-12-30 调整）**：表格上方不再展示单数/金额汇总条（`DocumentSummaryBar.vue` 已移除）；改为表格 `show-summary` + `createSummaryMethod` 当前页合计行（第一列「合计」，仅汇总配置的金额列与数量列）与底部 `DocumentCountHint.vue`「共 ? 条」（点击复用列表接口传 `withTotal=true` 查询总数）。后端 `summary` 字段保留。
2. **首屏聚焦查询列表（新建表单收进抽屉/弹窗）**：
   - 将当前直接堆在列表正上方的“新建单据大表单”（如 `SalesOrderListView`、`WorkOrderListView`、`PurchaseInboundView`、`VehicleTransfersView`、`PurchaseOrdersView`、`TransfersView`、`StocktakesView`）统一重构为右上角「新建」按钮触发的 `el-drawer` 或 `el-dialog`。
   - 列表页首屏保持「标题与主操作按钮 → 通用查询栏 → 数据表格（含当前页合计行）→ 底部计数与分页器」的统一结构。

### 3.4 全单据受控 CSV 导出规范（上限可配置，默认 10,000 条）

1. **统一接口约定**：
   - 每个单据列表接口对应同路径后缀 `/export`（例如 `GET /api/sales-orders/export`、`GET /api/finance/receivables/export`），接收与列表查询**完全一致的过滤参数**（忽略 `page`/`size`），按主单据一行导出（不展开子表明细避免金额重复汇总）。
2. **可配置上限与超限硬拦截**：
   - 在 `application.yml` 提供统一配置项：
     - `erp.export.max-rows: ${ERP_EXPORT_MAX_ROWS:10000}`（单次最大导出行数，默认 `10000`，正整数校验）
     - `erp.export.batch-size: ${ERP_EXPORT_BATCH_SIZE:1000}`（流式分批查库批次大小，默认 `1000`）
   - 导出执行前先用同一筛选条件执行 `COUNT(*)`：
     - `total == 0`：返回 `400`，提示「当前筛选条件下无可导出数据」；
     - `total > maxRows`：直接返回 `400` 业务错误，提示「当前筛选共 {total} 条，超过单次最大导出上限 {maxRows} 条，请缩小时间或条件范围后重试」；前端捕获后以清晰提示弹窗展示实际命中条数与当前上限。
3. **同步流式分批写出（防 OOM）**：
   - 返回 `StreamingResponseBody`，响应头设置 `Content-Type: text/csv; charset=UTF-8` 与 `Content-Disposition: attachment; filename="<biz>_yyyyMMdd_HHmmss.csv"`。
   - 先写入 UTF-8 BOM（`\uFEFF`）与中文表头行，随后按每批 **1,000 条** 循环分页查库并流式 `flush` 写入输出流，避免 10,000 条记录同时堆积在 JVM 堆内存。
   - 在 `erp-common` 提供统一 `CsvExportWriter` 工具：实现 RFC-4180 引号/换行转义、金额分转元格式化（保留 2 位小数）与 **防 Excel 公式注入**（对以 `=`、`+`、`-`、`@`、`\t`、`\r` 开头的文本单元格自动加前置单引号 `'`）。
4. **安全、权限、脱敏与强审计**：
   - **数据范围与字段裁剪**：严格复用当前用户的数据范围（`ALL_TENANT`/`REGION`/`STORE`/`SELF`）和字段级权限；无商业底价/配件成本权限的角色自动剔除或置空成本/底价列；客户手机号、身份证号强制输出脱敏值。
   - **强审计与应用运行日志双留痕**：每次导出（含成功、空结果、超限与频次拦截）须同时：① 写入 `sys_audit_log` 强审计表（`actionType = EXPORT`，记录单据类型、筛选条件 JSON、导出行数、结果）；② 通过 SLF4J 打印结构化应用运行日志（自动携带 MDC `traceId/tenantId/storeId/userId`，记录单据类型、结果、导出行数、耗时与脱敏后筛选摘要，严禁输出明文 PII）。
   - **防拖库配额限流**：复用 `RateLimiter` 对导出接口施加单人频次配额（默认 ≤30 次/小时、≤100 次/天，超限返回 `429` + `Retry-After`）。

---

## 4. 分业务域单据查询条件与导出矩阵

| 业务域 | 单据 | 标准过滤条件（均含 `page`/`size` + ADR-012 时间筛选） | 后端 `summary` 字段（前端不展示汇总条，改为表格合计行 + 底部计数） | CSV 导出（主单据一行） |
| --- | --- | --- | --- | --- |
| **整车** | `veh_purchase_order` | `status`、`keyword`（采购单号/供应商） | 单数 + 采购总额（无底价权限隐藏） | 支持（底价列按权限裁剪） |
| | `veh_transfer_order` | `status`、`direction`（调出/调入）、`keyword`（调拨单号/VIN） | 单数 + 调拨总成本（按权限） | 支持 |
| | `veh_stocktake_order` | `status`、`keyword`（盘点单号） | 无 | 支持 |
| **销售** | `sal_order` | `status`、`salesConsultantId`、`orderMode`、`paymentMethod`、`keyword`（订单号/VIN/客户/手机） | 单数 + 成交总额 + 已收总额 | 支持（手机号脱敏） |
| | `sal_delivery_record` | `accountingPeriod`、`keyword`（订单号/VIN/客户） | 单数 | 支持（手机号脱敏） |
| **售后** | `aft_work_order` | `status`、`serviceAdvisorId`、`orderType`、`keyword`（工单号/VIN/车牌/客户） | 单数 + 应收总额 + 实收总额 | 支持（手机号脱敏、配件成本按权限裁剪） |
| | `aft_reception` | `status`、`keyword`（环检单号/VIN/车牌） | 无 | 支持 |
| | `aft_part_purchase_order` | `status`、`supplierId`、`keyword`（采购单号/供应商） | 单数 + 采购总额（按权限） | 支持 |
| | `aft_part_transfer_order` | `status`、`direction`、`keyword`（调拨单号） | 单数 + 调拨成本（按权限） | 支持 |
| | `aft_part_stocktake_order` | `status`、`keyword`（盘点单号） | 无 | 支持 |
| **财务** | `fin_receivable` | `status`、`bizType`、`overdueOnly`（是否逾期）、`keyword`（单号/业务单号/客户） | 单数 + 应收总额 + 已收 + 未收 | 支持 |
| | `fin_payable` | `status`、`supplierId`、`overdueOnly`、`keyword`（应付单号/供应商/业务单号） | 单数 + 应付总额 + 已付 + 未付 | 支持 |
| | `fin_payment_order` | `status`、`payChannel`、`keyword`（支付单号/凭证备注） | 单数 + 支付总额 | 支持 |
| | `fin_payment_txn` | `direction`（收/付）、`payChannel`、`accountingPeriod`、`keyword`（流水号/单号） | 笔数 + 实收合计 + 实付合计 | 支持 |
| | `fin_refund_order` | `status`、`bizType`、`keyword`（退款单号/原单号） | 单数 + 退款总额 | 支持 |
| | `fin_invoice_record` | `direction`、`bizType`、`status`、`accountingPeriod`、`keyword`（发票号/抬头/业务单号） | 张数 + 含税总额 + 税额 | 支持 |
| | `fin_reconciliation_batch` | `status`、`billDate`/`month` | 无 | 支持（已有差异导出继续保留） |
| **CRM/审批/HR** | `crm_lead` | `status`、`ownerUserId`、`channelId`、`campaignId`、`keyword` | 无 | 支持（手机号脱敏） |
| | `crm_care_task` | `status`、`storeId`、`assigneeUserId`、`keyword`（车牌/VIN/客户） | 无 | 支持（手机号脱敏） |
| | `crm_service_appointment` | `status`、`keyword`（车牌/VIN/客户） | 无 | 支持（手机号脱敏） |
| | `apr_instance` | `bizType`、`status`、`keyword`（单号/摘要） | 无 | 支持 |
| | `hr_perf_review` | `periodKey`、`employeeId`、`status`、`keyword`（员工姓名） | 无 | 支持 |

---

## 5. 备选方案与取舍理由

| 决策维度 | 采用方案 | 备选方案及未采用原因 |
| --- | --- | --- |
| **分页改造** | 全单据统一升级为 `PageResult<T>` 服务端分页 | 备选：继续返回 `List<T>` 加 `LIMIT 200`。无法满足真实门店按月/按季翻页查账，且后期上线再改返回结构代价远高于现在。 |
| **超 10,000 条策略** | 先 `COUNT(*)` 硬拦截并提示实际命中条数 | 备选：静默截断前 10,000 条。财务或店总拿着被截断的 CSV 对账会产生账实不符，风险不可接受。 |
| **导出执行方式** | 同步流式分批写（`StreamingResponseBody`，每批 1,000 条） | 备选：异步导出任务表 + OSS + 轮询中心。10,000 条以内同步流式 1–3 秒完成、零额外表与运维复杂度，符合 YAGNI；若未来出现 10 万行级复杂导出需求再平滑演进异步。 |
| **列表页布局** | 通用 `DocumentFilterBar` + 新建表单收进抽屉/弹窗 | 备选：保留首屏大表单。随着查询栏和汇总条加入，首屏几乎看不到表格，严重影响高频查单效率。 |

---

## 6. 分阶段落地计划（后续实现参考）

> 当前仅完成设计定稿，未修改源码。后续实现建议分三阶段推进：

1. **阶段 1：查询与导出基础设施（P0）**
   - `erp-common` 新增 `PageResult<T>`、`PageRequest` 校验、`CsvExportWriter`（BOM + RFC-4180 + 公式注入防护）与统一流式导出辅助方法；`erp-infra` / `erp-bootstrap` 增加 `erp.export.max-rows`（默认 `10000`）与 `erp.export.batch-size`（默认 `1000`）配置属性绑定。
   - `erp-infra` 增加导出频次限流配置与统一 `EXPORT` 强审计封装。
   - `frontend-admin` 新增通用 `DocumentFilterBar.vue`（含快捷日期、重置、URL Query 同步、导出按钮）、`DocumentPager.vue`、`DocumentCountHint.vue` 与 `utils/tableSummary.ts`（2026-12-30 更新；表格上方汇总条已移除）。
2. **阶段 2：补齐缺失台账 + 全单据服务端分页与过滤（P1）**
   - 补齐应收单台账、资金流水台账、交车记录台账、整车盘点列表、接车环检 Tab。
   - 逐模块将列表接口升级为 `PageResult<T>` 并补齐第 4 节全部过滤条件与金额 `summary`。
   - 前端列表页接入通用查询栏、分页器，并将首屏新建大表单收进抽屉/弹窗。
3. **阶段 3：全单据受控 CSV 导出接入与安全验证（P2）**
   - 各业务 Controller 暴露 `/export` 流式 CSV 接口，复用各自列表查询条件、数据范围与字段裁剪。
   - 补齐集成测试：分页边界、`keyword`/`status` 过滤、超 10,000 条 `400` 拦截提示、PII 脱敏与底价裁剪、公式注入转义、导出强审计落库与跨租户/跨门店越权拦截。

---

## 7. 验证方式（实现阶段）

- 后端分页与过滤测试：验证 `page`/`size`、`status`、`keyword`、`overdueOnly` 与 `summary` 金额汇总准确，确认执行数据库级分页而非内存分页。
- CSV 导出专项集成测试：
  - 验证 `total == 0` 返回 `400` 友好提示；
  - 验证 `total > erp.export.max-rows`（可通过测试配置将上限设为小值如 `2` 直接验证）硬拦截返回 `400` 且提示包含实际条数与当前上限；
  - 验证导出内容带 UTF-8 BOM、公式前缀（`=CMD`、`+1`、`-1`、`@SUM`）被安全转义、手机号脱敏、普通销售导不出采购底价/配件成本；
  - 验证每次导出生成 `sys_audit_log` 记录，且连续超频触发 `429`。
- 前端验证：`vue-tsc --noEmit` + `vite build` + Playwright E2E 验证筛选、重置、翻页、详情返回保留筛选条件及 CSV 下载触发。
