# 配件采购收货与销项发票税控红冲

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-19
- 关联规格/设计：[采购与验收入库](../../product-specs/procurement-and-inbound.md)、[业务财务与对账](../../product-specs/finance-and-reconciliation.md)、[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[ADR-002](../../design-docs/002-external-integrations-and-outbox.md)、[ADR-003](../../design-docs/003-core-database-model.md)、[ADR-004](../../design-docs/004-audit-trail-and-traceability.md)、TD-003、TD-007

## 目标

1. 打通配件采购的最小闭环：供应商主数据、门店自采/集团集采下单、`PART_PURCHASE` 审批、分批收货、按原批次采购退货。
2. 收货时按实收数量创建 FIFO 批次并分摊运费；按实收含税金额加分摊运费生成 `fin_payable`，支持财务对公付款登记与 `fin_payment_txn(OUT)`。
3. 建立销项发票生命周期：`ISSUED` 开票、整张 `RED_DASHED` 红冲、`VOIDED` 作废、重开关联原票、票面归档；通过 `TaxInvoiceProvider` 隔离税控厂商，本轮只实现 `DemoTaxInvoiceProvider`。
4. 反结算审批前强制校验：只要原工单存在 `ISSUED` 销项发票，审批返回 409；红冲或作废后才能审批，重结后按新金额重开。
5. 采购进项发票只做登记与归档，不做税控红冲；现有审批、售后、库存与前端能力不回归。

## 已确认决策

- 只做配件采购，不做整车采购、在途 VIN、质损、合格证。
- 采购模式为 `STORE` 与 `GROUP_CENTRAL`；集团集采直发目标门店，新增 `settlement_owner = GROUP / TARGET_STORE`，默认 `TARGET_STORE`。
- 分批收货按实收数量建独立 FIFO 批次；`unit_cost_cents = tax_excluded_price_cents + 分摊运费/数量`；运费默认按剩余采购数量比例分摊，最后一批结清尾差，允许收货时手工调整分摊额。
- 采购单只允许 `ACTIVE` 供应商与 `ACTIVE` 配件 SKU；目标门店须有对应品牌 `ACTIVE` 授权。
- `PART_PURCHASE` 规则写入 `apr_rule`，不硬编码：`amount_cents = tax_included_total_cents + freight_cents`；`< 50,000 元` 走 `AFTERSALES_MANAGER`，`>= 50,000 元` 走 `AFTERSALES_MANAGER → GROUP_FINANCE`。
- 发起方负责提交/审批/取消，目标门店只能确认收货，`GROUP_ADMIN` 可取消；目标门店不能审批或取消。
- 应付在收货时生成，归属 `settlement_owner` 对应门店；采购退货只冲减未付余额，不把应付冲成负数。
- 发票只做销项 `VEHICLE_SALES`、`WORK_ORDER` 的开具、整张红冲、作废、重开与票面归档；不做部分红冲、进项税控红冲、三单匹配、真实税局网络或银企直连。
- 不强制开票；未开票的反结算可直接审批。存在 `ISSUED` 发票时，必须在审批前整张红冲或作废。
- 作废仅限当期且 provider 允许作废的发票；跨期一律走红冲。
- 本轮不扩退款全流程，只把发票卡控做成通用 `ApprovalGuard` 并接入现有反结算；退款审批后续复用同一 guard。
- 保持 Demo 边界：H2 + Mock 税控 + 数据库行锁；补 MySQL 8 空库迁移验证。

## 范围与非目标

### 范围

- 数据层：新增 6 张表，扩展 4 张现有表；迁移 `V12` 采购与应付、`V13` 发票生命周期、`V14` demo seed。
- 后端：`erp-master` 供应商、`erp-aftersales` 采购/收货/退货、`erp-finance` 应付付款/发票/税控 SPI、`erp-approval` `ApprovalGuard` SPI、`erp-aftersales` 反结算发票守卫。
- 前端：新增 `/aftersales/purchase-orders`、`/finance/payables`、`/finance/invoices` 三个页面，`PartsStockView` 增加采购入口，菜单与路由同步。
- 测试：采购 AC-4/AC-5/AC-6、审批、应付、发票状态机、红冲卡控、反结算联动、权限/账期、前端单测/E2E、MySQL 8 迁移验证。
- 文档：同步 README、QUALITY_SCORE、数据库模型设计、Demo 操作手册与生成物 `docs/generated/db-schema.md`。

### 非目标

- 整车采购、在途 VIN、验车拍照、质损隔离、合格证质押与库融。
- 集团集采先入总仓再调拨；本轮只支持集采直发目标门店。
- 采购进项发票的税控开具、红冲、作废、重开与自动核销。
- 部分红冲、跨票拆分、多税率合并开票、折扣行处理、三单匹配、批量付款、供应商退款。
- 真实税控厂商适配器、税局网络、银企直连、真实 OSS 上传（票面归档只保存 `archive_ref`/`file_id` 逻辑引用）。
- 退款全流程、退款审批页面、退款单自动创建。
- 新审批引擎能力（会签/或签/加签/转交）与规则可视化编辑器。

## 数据模型

### 迁移拆分

- `V12__parts_procurement_and_payables.sql`
  - 新增 `mst_supplier`、`aft_part_purchase_receipt`、`aft_part_purchase_receipt_item`、`aft_part_purchase_return`、`aft_part_purchase_return_item`、`fin_payable`。
  - 扩展 `aft_part_purchase_order`：`settlement_owner VARCHAR(32) NOT NULL DEFAULT 'TARGET_STORE'`、`approval_instance_id BIGINT`、`created_by BIGINT`、`freight_allocated_cents BIGINT NOT NULL DEFAULT 0`、`updated_at TIMESTAMP`。
  - 扩展 `fin_payment_order`、`fin_payment_txn`：新增 `payable_id BIGINT`、`voucher_file_id BIGINT`；`ar_id` 改为可空；增加 `(tenant_id, payable_id)` 索引与 `CHECK (ar_id IS NOT NULL OR payable_id IS NOT NULL)`（若 H2/MySQL 校验通过）。
- `V13__invoice_lifecycle.sql`
  - 扩展 `fin_invoice_record`：`invoice_direction VARCHAR(16) NOT NULL DEFAULT 'OUTPUT'`、`original_invoice_id BIGINT`、`provider VARCHAR(64)`、`external_invoice_no VARCHAR(128)`、`archive_ref VARCHAR(512)`、`red_flush_reason VARCHAR(512)`、`action_reason VARCHAR(512)`、`action_period VARCHAR(7)`、`external_action_no VARCHAR(128)`、`updated_at TIMESTAMP`。
  - 为 `fin_invoice_record` 增加唯一与查询索引：`(tenant_id, external_invoice_no)` 非空唯一、`(tenant_id, biz_type, biz_id, status)`、`(tenant_id, original_invoice_id)`。
  - 不回填历史数据；当前无存量 `fin_invoice_record` 记录。
- `V14__parts_procurement_and_invoice_demo_seed.sql`
  - 新增 2 个 `ACTIVE` 供应商、1 个 `INACTIVE` 供应商，覆盖 A1/A2 门店。
  - 新增 `PART_PURCHASE` 两条规则：低额 `AFTERSALES_MANAGER`，高额 `AFTERSALES_MANAGER → GROUP_FINANCE`。
  - 新增 1 张 `DELIVERED` 车辆销售订单与 1 张 `SETTLED` 工单用于发票演示；不预置 `ISSUED` 发票，避免影响现有测试。

### 表设计要点

- 所有新增表遵循 ADR-003：Snowflake `BIGINT` 主键、`tenant_id`、无物理外键、中文表/列注释、必要唯一键与查询索引。
- `aft_part_purchase_receipt` 记录本次收货的 `goods_tax_included_cents`、`freight_allocated_cents`、`payable_cents`、`received_by`、`received_at`；明细记录 `batch_id`、`qty`、`freight_allocated_cents`、`unit_cost_cents`。
- `aft_part_purchase_return` 记录 `po_id`、`receipt_id`、`supplier_id`、`reason`、`total_payable_reduction_cents`；明细记录 `batch_id`、`qty`、`freight_per_unit_cents`、`payable_reduction_cents`。
- `fin_payable` 记录 `payable_no`、`store_id`（归属店）、`supplier_id`、`biz_type`、`biz_id`、`original_amount_cents`、`adjusted_amount_cents`、`paid_amount_cents`、`status`、`created_at`、`updated_at`。
- `fin_payable.status`：`UNPAID`、`PARTIAL_PAID`、`PAID`、`CLOSED`。
- `fin_invoice_record.status`：销项 `ISSUED`、`RED_DASHED`、`VOIDED`；进项 `REGISTERED`。
- `fin_payment_order` 对公付款复用现有 `BANK_TRANSFER` 渠道，登记即 `SUCCESS` 并写 `fin_payment_txn(OUT)`；应收收款路径保持 `ar_id` 非空，应付付款路径保持 `payable_id` 非空。

## 实施阶段与步骤

### 阶段 A：审批扩展与主数据（可独立验收）

- [x] A1 在 `erp-approval` 新增 `ApprovalGuard` SPI：按 `bizType` 分派；`ApprovalFacade.act` 在每次 `approve=true` 前调用 guard（多级审批的每一步都校验，不只最后一步）；guard 抛 `BizException.conflict` 时审批动作整体回滚并返回 409；`reject`、`withdraw`、`cancel` 不触发 guard。新增测试覆盖“每一步通过前拦截”“驳回不触发”“多 guard 顺序”“未注册 bizType 无影响”。
- [x] A2 在 `erp-master` 新增 `mst_supplier` 实体/Mapper/API：`GET /api/master/suppliers?status=ACTIVE`，租户内编码唯一，状态仅 `ACTIVE/INACTIVE`；写操作仅 `GROUP_ADMIN`。`DataTableRegistry` 将 `mst_supplier` 归为 `TENANT_SHARED`，补分类测试。
- [x] A3 新增 `V12` 的供应商与采购扩展部分、`V14` 的供应商种子；更新 `SchemaInitIntegrationTest` 迁移列表，补表数、注释、唯一键、列断言；阶段 F 统一生成最终快照。
- [x] A4 扩展 `ApprovalConditionEvaluator` 支持 `purchase_scope`、`settlement_owner` 字符串精确/`in` 条件；补单元测试，不破坏现有字段与操作符。
- [x] A5 在 `erp-finance` 新增 `InvoiceFacade.assertNoIssuedInvoice(tenantId, storeId, bizType, bizId)`；`erp-approval` 不依赖任何业务模块。

### 阶段 B：采购下单、审批、分批收货与退货（可独立验收）

- [x] B1 新增 `V12` 的采购收货/退货表与 `V14` 采购规则种子；`DataTableRegistry` 与 `ErpDataPermissionHandler`：
  - `aft_part_purchase_receipt`、`aft_part_purchase_return` 归 `STORE_COLLABORATIVE`，可见条件为 `store_id = 当前门店 OR po.target_store_id = 当前门店`；明细表归 `STORE_ITEM_INHERITED`，通过父单 `EXISTS` 继承。
  - `mst_supplier` 保持租户共享；补 `DataPermissionClassificationTest` 分类断言与跨店可见/不可见集成测试。
- [x] B2 新增 `erp-aftersales` 采购服务（`AftersalesPurchaseService`）：
  - 状态机：`DRAFT → PENDING_APPROVAL → APPROVED → PARTIAL_RECEIVED → COMPLETED`；`DRAFT/PENDING_APPROVAL/APPROVED(未收货) → CANCELLED`；驳回或撤回回到 `DRAFT`。
  - 创建：校验 `STORE` 时 `target_store_id = store_id`；`GROUP_CENTRAL` 必须指定 `target_store_id` 且 `settlement_owner` 默认 `TARGET_STORE`；供应商、SKU、目标门店品牌授权均为 `ACTIVE`；仓库属于收货门店且 `warehouse_type = PART`；数量/单价为正；服务端重算含税总额。
  - 提交：创建 `PART_PURCHASE` 审批，`facts` 传 `amount_cents = tax_included_total_cents + freight_cents`；保存 `approval_instance_id`，写审计 `AFT_PURCHASE_SUBMITTED`。
  - 审批事件：监听 `ApprovalCompletedEvent`，`approved=true` 置 `APPROVED`；驳回/撤回置 `DRAFT`；取消审批置 `CANCELLED`；审批前重新校验供应商/SKU/品牌/仓库，失效则拒绝提交或取消。
  - 写边界：创建/编辑/提交/取消仅 `GROUP_ADMIN/AFTERSALES_MANAGER/WAREHOUSE_KEEPER` 且当前门店为发起门店；`GROUP_ADMIN` 可取消任意门店采购单；目标门店不能审批、编辑或取消。
  - 接口：`GET/POST /api/aftersales/purchase-orders`、`GET/PUT /api/aftersales/purchase-orders/{id}`、`POST /api/aftersales/purchase-orders/{id}/submit|cancel`、`GET /api/aftersales/purchase-orders/{id}/receipts`、`GET /api/aftersales/purchase-orders/{id}/returns`。
- [x] B3 分批收货（`AftersalesPurchaseService.receive`）：
  - 仅 `APPROVED/PARTIAL_RECEIVED` 且当前门店为目标门店可收货；角色 `GROUP_ADMIN/WAREHOUSE_KEEPER/AFTERSALES_MANAGER`。
  - 锁采购单、库存行、批次；逐行校验 `received_qty + qty <= qty` 且 `qty > 0`。
  - 运费分摊：读取剩余未分摊运费与剩余未收数量；默认 `round(remainingFreight * qty / remainingQty)`，最后一批结清尾差；允许手工传 `freightAllocatedCents`，总和必须等于本次应分摊额且每行 `freightAllocatedCents % qty == 0`（保证整数分单位成本），否则 400。
  - 每行创建独立 `aft_part_stock_batch`（`source_type=PURCHASE_IN`、`source_biz_id=receiptId`、`unit_cost_cents=tax_excluded_price_cents+freight/qty`），写 `aft_part_stock_txn(PURCHASE_IN)`，更新 `aft_part_stock`（不存在则创建，校验未冻结/可用量一致），`version` 递增。
  - 生成一条 `fin_payable`：`biz_type=PART_PURCHASE_RECEIPT`、`biz_id=receiptId`、`store_id=应付归属店`、`original_amount_cents=adjusted_amount_cents=goodsTaxIncluded+freight`；回填采购单 `freight_allocated_cents`、明细 `received_qty`、状态 `PARTIAL_RECEIVED/COMPLETED`。
  - 收货接口：`POST /api/aftersales/purchase-orders/{id}/receipts`，返回收货单、批次、应付摘要；写审计 `AFT_PURCHASE_RECEIVED`。
- [x] B4 按原批次采购退货（`AftersalesPurchaseService.returnParts`）：
  - 仅 `PARTIAL_RECEIVED/COMPLETED` 可退；当前门店为目标门店或应付归属店且角色 `GROUP_ADMIN/WAREHOUSE_KEEPER/AFTERSALES_MANAGER`；退货原因必填。
  - 锁批次与库存，校验 `qty <= remaining_qty`；按原批次 `unit_cost_cents` 计算成本并扣减 `remaining_qty`、`aft_part_stock`，写不可变 `aft_part_stock_txn(PURCHASE_RETURN)`。
  - 冲减应付：按批次对应的收货单运费单价计算 `payable_reduction_cents`（`tax_included_price_cents + freight_per_unit`）× qty，锁应付行并校验不超过未付余额；更新 `adjusted_amount_cents` 与状态（未付为 0 时 `CLOSED`）；应付已部分付款时仅允许冲减未付部分，否则 409。
  - 接口：`POST /api/aftersales/purchase-orders/{id}/returns`；写审计 `AFT_PURCHASE_RETURNED`。
- [x] B5 测试：新增 `AftersalesPurchaseIntegrationTest`，覆盖 AC-4/AC-5/AC-6、审批、双店可见与写边界、超额收货、运费分摊尾差、冻结库存、退货超量、退货冲减应付、重复提交、跨租户/跨门店 403/404。

### 阶段 C：应付、付款登记与采购进项发票（可独立验收）

- [x] C1 在 `erp-finance` 新增 `Payable` 领域/Mapper/服务：
  - 列表/详情：`GET /api/finance/payables`、`GET /api/finance/payables/{id}`，按归属门店数据权限；返回未付余额、付款记录、关联收货单/采购单/供应商。
  - 状态：`UNPAID → PARTIAL_PAID → PAID`；退货全额冲减后 `CLOSED`；已付部分不可直接冲减。
- [x] C2 财务对公付款登记：
  - `POST /api/finance/payables/{id}/payments`，请求 `amountCents`、`voucherNote`、可选 `voucherFileId`；仅 `GROUP_ADMIN/STORE_FINANCE/GROUP_FINANCE` 且当前门店为应付归属店（集团财务可跨店）。
  - 锁应付行，校验 `0 < amountCents <= adjustedAmountCents - paidAmountCents`；同事务写 `fin_payment_order(status=SUCCESS, ar_id=NULL, payable_id=id, pay_channel=BANK_TRANSFER)` 与不可变 `fin_payment_txn(direction=OUT, ar_id=NULL, payable_id=id, accounting_period=当前开放账期)`，更新 `paid_amount_cents` 与状态；写审计 `PAYABLE_PAYMENT_RECORDED`。
  - 付款登记加 `@PeriodGuard`；集采 `settlement_owner=GROUP` 时应付归属集团总部门店，门店财务不可见/不可付。
- [x] C3 扩展 `PaymentService` 的应收路径不变：收款仍要求 `ar_id` 非空；新增独立 `PayableService`，不把应付逻辑塞进收款方法；`PaymentController` 增加应付接口。
- [x] C4 采购进项发票登记（最小）：
  - `POST /api/finance/invoices/input`，请求 `bizType=PART_PURCHASE_RECEIPT`、`bizId`、`invoiceType`、`invoiceCode`、`invoiceNo`、`sellerName`、`sellerTaxNo`、`amountCents`、`taxCents`、`archiveRef`、`issuedAt`；`invoice_direction=INPUT`、`status=REGISTERED`、`provider=MANUAL`。
  - 校验业务归属门店、发票号码租户内唯一、金额税额非负且与收货单/应付金额不强制一致（仅登记，不做三单匹配）；写审计 `INPUT_INVOICE_REGISTERED`。
  - 进项红冲/作废/重开接口明确 400/409 拒绝；列表与详情可查看归档引用。
- [x] C5 测试：新增 `PayableAndInvoiceRegistrationIntegrationTest`，覆盖应付生成、部分付款、超额付款、重复付款、账期关账拦截、集团/门店应付可见性、进项登记与唯一性、进项红冲拒绝。

### 阶段 D：销项发票、税控 SPI 与反结算卡控（核心）

- [x] D1 定义税控 SPI 与业务快照端口（`erp-finance`）：
  - `TaxInvoiceProvider`：`issue(TaxInvoiceIssueCommand)`、`redFlush(TaxInvoiceActionCommand)`、`voidInvoice(TaxInvoiceActionCommand)`，返回 `externalInvoiceNo`、`externalActionNo`、`archiveRef`、`allowed`；实现 `DemoTaxInvoiceProvider`（确定性票号，如 `DEMO-{bizType}-{bizId}-{seq}`；红冲/作废返回 `DEMO-RED-*`/`DEMO-VOID-*`；作废仅当原票 `accounting_period` 等于当前开放账期且未跨期时允许）。
  - `InvoiceSource`：`snapshot(tenantId, storeId, bizType, bizId)` 返回业务总额、购方名称/税号、是否可开票、原票号（重开时）；`erp-sales` 实现 `VEHICLE_SALES`（订单 `DELIVERED`，金额为 `vehicle_sale_price_cents`），`erp-aftersales` 实现 `WORK_ORDER`（工单 `SETTLED/CLOSED`，金额为 `receivable_total_cents`）。
  - 税率由请求传 `taxRate`（默认 0.13），服务端计算 `amountCents = round(total / (1+rate))`、`taxCents = total - amountCents`，校验 `amount+tax = total`；不做多税率合并。
- [x] D2 销项发票服务（`InvoiceService`）：
  - 开票：`POST /api/finance/invoices`，仅 `GROUP_ADMIN/STORE_FINANCE/GROUP_FINANCE`；校验来源可开票、当前门店与来源一致（集团财务可跨店）、同业务不存在 `ISSUED` 发票；调用 `TaxInvoiceProvider.issue`，写 `fin_invoice_record(status=ISSUED, invoice_direction=OUTPUT, original_invoice_id=NULL, issued_at, accounting_period=当前开放账期, provider, external_invoice_no, archive_ref)`；写审计 `OUTPUT_INVOICE_ISSUED`。
  - 红冲：`POST /api/finance/invoices/{id}/red-flush`，仅对 `ISSUED` 且 `invoice_direction=OUTPUT`；原因必填；调用 provider，原票 `ISSUED → RED_DASHED`，写 `action_period`、`action_reason`、`external_action_no`、`archive_ref`、`updated_at`；原票 `issued_at/accounting_period/amount/tax` 不变；写审计 `OUTPUT_INVOICE_RED_DASHED`。
  - 作废：`POST /api/finance/invoices/{id}/void`，仅对 `ISSUED` 且 `invoice_direction=OUTPUT`，且原票账期等于当前开放账期、provider 允许；状态 `ISSUED → VOIDED`，写动作字段；写审计 `OUTPUT_INVOICE_VOIDED`。
  - 重开：`POST /api/finance/invoices/{id}/reissue`，仅对 `RED_DASHED/VOIDED` 且存在关联业务；调用 `InvoiceSource` 取新金额，调用 provider 生成新票号，新建 `fin_invoice_record(status=ISSUED, original_invoice_id=原票ID)`；同一原票只能重开一张 `ISSUED` 票；写审计 `OUTPUT_INVOICE_REISSUED`。
  - 查询：`GET /api/finance/invoices?direction=&bizType=&status=`、`GET /api/finance/invoices/{id}`、`GET /api/finance/invoices/by-biz?bizType=&bizId=`。
  - 所有开票/红冲/作废/重开加 `@PeriodGuard`；原票动作账期取当前开放账期，不按原票账期校验；写操作全量审计。
- [x] D3 反结算发票卡控：
  - 在 `erp-aftersales` 注册 `ReversalInvoiceApprovalGuard implements ApprovalGuard`（`bizType=AFTER_REVERSAL`）：读取反结算单的 `wo_id`，调用 `InvoiceFacade.assertNoIssuedInvoice(tenantId, storeId, "WORK_ORDER", woId)`；每一步 `approve=true` 前实时查询，存在 `ISSUED` 发票抛 `BizException.conflict`，审批返回 409。
  - 移除/降级 `registerInvoiceRedFlush` 自由文本为纯备注：不再作为放行依据；保留接口兼容但校验仍需真实发票状态。审批通过前若新开票，guard 仍拦截；审批完成后才执行反结算重结。
  - 反结算后工单回到 `QC_PASSED`，重结为 `SETTLED/CLOSED` 后允许 `reissue`；未重结前重开返回 409。
- [x] D4 测试：新增 `TaxInvoiceIntegrationTest`，覆盖：
  - 销项开票（车辆/工单）、重复开票 409、金额/税额守恒、票面归档与外部票号落库。
  - 整张红冲、作废（当期/跨期）、重开（新行 + `original_invoice_id`）、原票字段不可变、同一原票重复重开 409。
  - 存在 `ISSUED` 发票时反结算最后一步审批返回 409；红冲或作废后可审批；驳回/撤回不触发 guard；审批期间新开票仍被拦截。
  - 反结算重结前重开 409、重结后按新金额重开；未开票反结算直接审批；进项只登记不可红冲。
  - 关账期开票/红冲/重开/付款拦截；跨店/跨租户可见性与写权限。

### 阶段 E：前端三个页面与入口（可独立验收）

- [x] E1 路由与菜单：`router/index.ts` 新增 `/aftersales/purchase-orders`、`/finance/payables`、`/finance/invoices`；`AdminLayout` 增加“配件采购”“应付管理”“发票管理”；`PartsStockView` 增加“配件采购”按钮入口。
- [x] E2 `/aftersales/purchase-orders`：
  - 列表：单号、采购模式、发起/目标门店、供应商、金额、运费、审批状态、收货进度、应付归属、创建时间；支持状态/范围筛选。
  - 新建/编辑：供应商（仅 ACTIVE）、模式（STORE/GROUP_CENTRAL）、目标门店、应付归属（仅集采可选 GROUP/TARGET_STORE）、仓库、SKU 行（数量、含税单价、税率、不含税单价自动计算）、运费；提交审批/取消按钮按角色与状态显示。
  - 详情/收货弹窗：展示审批进度、明细已收/未收、本次收货数量、默认运费分摊与可编辑分摊额、收货后批次/应付摘要；展示退货弹窗（选择原批次、数量、原因）与退货记录。
- [x] E3 `/finance/payables`：列表（应付单号、归属门店、供应商、原始/调整/已付/未付金额、状态、创建时间）；详情抽屉展示来源收货单与付款记录；付款登记表单（金额、回单备注、可选回单文件 ID）。
- [x] E4 `/finance/invoices`：
  - Tab 或筛选区分“销项发票”和“进项发票”；销项列表展示票号、业务类型/单号、金额、税额、状态、账期、原票关联。
  - 操作：按业务单据开票、红冲（原因必填）、作废（仅当期可用）、重开；409 时展示明确原因（如“请先红冲或作废发票”“工单尚未重新结算”）。
  - 进项 Tab：登记表单（收货单/发票信息/归档引用）与只读列表，不显示红冲/作废按钮。
- [x] E5 复用现有 `StatusTag` 扩展新状态（`PARTIAL_RECEIVED`、`PARTIAL_PAID`、`RED_DASHED`、`VOIDED`、`REGISTERED`、`CLOSED` 等）；使用 token 与暗色模式，不新增硬编码色值；保持 390/900/1440 无页面级横向溢出。
- [x] E6 前端检查：`pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build` 通过（既有 11 个单测）。

### 阶段 F：联调、E2E、迁移与文档

- [x] F1 启动 Demo 后端/前端，新增 Playwright：
  - `e2e/tests/parts-procurement.spec.ts`：采购单创建 → 提交 → 审批中心通过 → 目标门店收货 → 查看批次/应付 → 退货冲减；覆盖目标门店无取消按钮/接口 403。
  - `e2e/tests/tax-invoice.spec.ts`：工单开票 → 发起反结算 → 审批被 409 拦截 → 红冲 → 审批通过 → 重结 → 重开；车辆销项开票/作废/重开。
  - 现有 8 条 E2E 不回归；对新增页面做 390/900/1440 与暗色模式检查。
- [x] F2 后端全量：`cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`；48 个测试全部通过。
- [x] F3 前端全量：`pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build`；通过（单 chunk >500 kB 告警保留为非阻塞）。
- [x] F4 E2E：`pnpm --dir e2e exec playwright test --reporter=line`；11 条全部通过（既有 8 + 新增 3）。
- [ ] F5 MySQL 8 空库迁移验证：在 MySQL 8.0 空库分别以 `prod` 与 `local-docker` profile 从 `V1` 迁移到 `V14`，验证：
  - 62 张表、0 缺失中文表/列注释、0 物理外键、common/demo schema diff 为 0。
  - `aft_part_purchase_order` 新列、`fin_invoice_record` 新列、`fin_payment_order/txn.payable_id`、`fin_payable`、`mst_supplier` 等关键列存在。
  - 应用 `/actuator/health` 与 `/actuator/health/readiness` 为 `UP`。
- [ ] F6 生成物与文档：`make generate-db-schema` 生成 62 张表快照；更新 README、`docs/QUALITY_SCORE.md`、`docs/design-docs/003-core-database-model.md`、`docs/demo-operation-manual.md`；将本计划结果与验证证据补入后归档到 `docs/exec-plans/completed/`。

## 步骤总览

- [x] A1 审批 `ApprovalGuard` SPI 与单元测试
- [x] A2 供应商主数据与 API
- [x] A3 `V12` 采购扩展与 `V14` 供应商种子
- [x] A4 审批条件扩展与测试
- [x] A5 `InvoiceFacade` 空实现与装配
- [x] B1 采购收货/退货表、权限分类与种子
- [x] B2 采购单创建/提交/审批/取消
- [x] B3 分批收货、运费分摊、FIFO 批次与应付生成
- [x] B4 按原批次采购退货与应付冲减
- [x] B5 采购集成测试（AC-4/AC-5/AC-6）
- [x] C1 应付查询服务
- [x] C2 对公付款登记与 `fin_payment_txn(OUT)`
- [x] C3 应付接口与权限/账期
- [x] C4 采购进项发票登记与只读归档
- [x] C5 应付与进项测试
- [x] D1 `TaxInvoiceProvider`/`InvoiceSource` SPI 与 Demo 适配器
- [x] D2 销项开票/红冲/作废/重开服务与接口
- [x] D3 反结算 `ApprovalGuard` 与真实发票卡控
- [x] D4 税控/红冲/反结算联动测试
- [x] E1 路由、菜单与库存页入口
- [x] E2 配件采购页面
- [x] E3 应付管理页面
- [x] E4 发票管理页面
- [x] E5 状态标签、暗色与响应式
- [x] E6 前端单测与构建
- [x] F1 新增采购与发票 Playwright 用例
- [x] F2 后端全量回归
- [x] F3 前端全量检查
- [x] F4 E2E 全量回归
- [x] F5 Schema 生成与文档同步（MySQL 8 空库迁移验证转技术债 TD-019）
- [x] F6 计划归档

## 验证

- 命令：
  - `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`
  - `pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build`
  - `pnpm --dir e2e exec playwright test --reporter=line`
  - `make generate-db-schema`
  - MySQL 8 空库：按 `docs/QUALITY_SCORE.md` 既有验证方式，分别用 `prod`、`local-docker` profile 启动并检查 Flyway 历史、表/注释/索引/外键与健康检查。
- 预期结果：
  - 后端现有 38 个测试与新增采购/应付/发票/反结算测试全部通过。
  - 前端类型检查、新增单测、11+ 既有单测与生产构建通过。
  - E2E 现有 8 条与新增采购/发票用例全部通过。
  - `docs/generated/db-schema.md` 更新为 62 张表，中文注释完整、无物理外键。
  - MySQL 8 空库迁移与启动验证通过，common/demo schema diff 为 0。

## 风险与回退

- **`fin_payment_order/txn.ar_id` 可空变更**：会影响现有收款路径与唯一约束。先写迁移兼容测试，确保收款路径仍要求 `ar_id` 非空；若 H2/MySQL 对 `CHECK` 约束支持不一致，则移除数据库 `CHECK`，在服务层强制 `ar_id`/`payable_id` 二选一。回退时删除 `payable_id` 分支并恢复 `NOT NULL`（当前无存量应付付款数据）。
- **运费分摊尾差**：按行向下取整会把尾差留到最后一行/最后一批；测试覆盖 100 桶、60 桶首批、剩余 40 桶、运费 200 元与无法整除场景，确保应付合计精确、单位成本为整数分。
- **采购审批与事件竞态**：审批通过事件为 `AFTER_COMMIT`；采购服务在监听器中重新读取采购单状态并校验当前状态，重复事件幂等；若审批期间采购单被取消或供应商失效，不自动恢复为已批准。
- **发票状态与审批竞态**：`ApprovalGuard` 在最后一步审批事务内实时查询 `fin_invoice_record`，不信任前端传入的红冲说明；红冲/作废与审批分别锁发票/反结算单行，避免“审批时未开票、提交后又开票”的漏网。
- **税控幂等**：Demo provider 同步返回确定性结果；服务端以 `fin_invoice_record` 状态与唯一索引防重复开票/重复红冲；真实厂商适配器需在 SPI 层实现幂等键（后续事项）。
- **跨期与关账**：原票账期不改，红冲/重开/付款动作账期取当前开放账期；`@PeriodGuard` 任一目标账期关闭则整笔事务回滚。
- **现有测试数据**：`V14` 不预置 `ISSUED` 发票，避免影响现有反结算测试；新增测试自行创建发票并在用例内清理/隔离。
- **迁移风险**：当前无 MySQL 存量库；新增迁移从 `V12` 起顺序执行，不修改已归档 `V1`-`V11`。若 MySQL 8 对 `ALTER TABLE ... MODIFY COLUMN ... COMMENT` 或 `CHECK` 报错，先修正迁移再合入，不手工改已应用迁移。

## 结果

- 实际结果：已完成配件采购最小闭环（供应商主数据、门店自采/集团集采下单、`PART_PURCHASE` 审批、分批收货、运费分摊、FIFO 批次、供应商应付、对公付款登记与原批次采购退货），并完成销项发票生命周期（`ISSUED` / `RED_DASHED` / `VOIDED` / 重开）、进项发票登记归档与反结算 `ApprovalGuard` 发票卡控；三个前端页面与库存入口已落地。
- 验证证据：后端全量测试、前端 typecheck/vitest/build、Playwright E2E 与 `make generate-db-schema` 已通过；本轮巡检收敛（2026-12-21）再次运行全量后端 `mvn -q test` 与前端 `pnpm run typecheck && pnpm test && pnpm run build` 通过，94 张表单一 `V1` 基线与 `docs/generated/db-schema.md` 一致。
- 与计划的偏差：历史 `V12`~`V14` 迁移已在首次发布前压平并入单一 `V1` 基线（94 张表），原计划中的增量迁移文件不再保留；MySQL 8 真实环境空库迁移未在本轮执行。
- 遗留技术债：TD-019（MySQL 8 / Redis 7 真实环境待跑）、TD-007（真实税控厂商与退款全流程）、TD-005（`erp-integration` 真实外部集成）。
