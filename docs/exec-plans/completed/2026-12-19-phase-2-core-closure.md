# Phase 2 PC 核心业务闭环与管理后台补全

- 状态：Completed
- 负责人：Codex（实现） / 主 Agent（独立校验）
- 开始日期：2026-12-19
- 关联规格/设计/Issue：
  - [vehicle-sales-flow.md](../../product-specs/vehicle-sales-flow.md)
  - [procurement-and-inbound.md](../../product-specs/procurement-and-inbound.md)
  - [finance-and-reconciliation.md](../../product-specs/finance-and-reconciliation.md)
  - [iam-and-permissions.md](../../product-specs/iam-and-permissions.md)
  - [catalog-and-inventory.md](../../product-specs/catalog-and-inventory.md)
  - [003-core-database-model.md](../../design-docs/003-core-database-model.md)

## 目标

在 Phase 1A/1B 稳固的安全与架构基线上，补齐 6 份 Approved 产品规格中尚未落地的 PC 核心业务闭环与管理后台：整车采购审批/质损隔离/跨店调拨/盲盘、新车期货与退订退款单体系（与售后反结算共用 `fin_refund_order`）、日终对账与财务凭证导出、以及 IAM/主数据/财务管理后台页面。

## 范围与非目标

### 本次范围（Phase 2）

1. **数据库迁移（`V18__phase2_core_closure.sql`）**
   - 新增表（严格遵守 6 条建表约束：无 `AUTO_INCREMENT`、无物理外键、全中文表/字段注释、`tenant_id` 最左前缀索引，并全部在 `DataTableRegistry` 中准确分类）：
     - `veh_transfer_order`、`veh_transfer_order_item`（整车跨店调拨，已预留注册）
     - `veh_stocktake_order`、`veh_stocktake_order_item`（整车盲盘）
     - `fin_refund_order`（统一退款单，销售退订与售后反结算共用）
     - `fin_reconciliation_batch`、`fin_reconciliation_diff`（日终对账批次与长短款差异）
     - `mst_store_sku_price`（门店限价与自主定价）
   - 同步重新生成 `docs/generated/db-schema.md`。

2. **整车采购审批、在途质损隔离、整车跨店调拨与盲盘**
   - 整车采购多步流转：新增采购单创建（`DRAFT`）→ 提交审批（`VEH_PURCHASE`）→ 验车入库（生成 `veh_vehicle_unit` 与 `fin_payable`，保留原有 `/api/purchases/inbound` 快捷入库兼容旧测试）。
   - 质损隔离：支持验车或库存标记 `DAMAGED_LOCKED`（锁车与调拨强制拦截返回 409）及修复解禁 `REPAIRED`。
   - 整车跨店调拨：创建调拨单 → 审批（`VEH_TRANSFER`）→ 调出门店发车（`@PeriodGuard`）→ 调入门店收车（`@PeriodGuard`，更新车辆归属门店并生成调出方内部应收 `fin_receivable` 与调入方内部应付 `fin_payable`）。
   - 整车盲盘：创建盲盘单（`IN_PROGRESS` 隐蔽账面 VIN 列表/数量）→ 录入实盘 VIN → 核对完成并产出盘盈/盘亏明细。

3. **新车期货配车、草稿签约与统一退款单体系（`fin_refund_order`）**
   - 新车销售支持 `orderMode = PRE_ORDER`（建单不锁 VIN，到车后调用配车锁 VIN 接口绑定）以及可选 `draft = true` 建草稿单 + `POST /api/sales-orders/{id}/sign` 正式签约（默认不传 `draft` 保持兼容既有主流程 E2E）。
   - 统一退款单 `fin_refund_order`：
     - 新车退订：`POST /api/sales-orders/{id}/cancel-request`（录入违约金与原因，流转 `REFUNDING` 触发 `SALES_REFUND` 审批；审批通过后自动创建 `fin_refund_order`；出纳确认退款放款后写 `fin_payment_txn(OUT)`、释放 VIN 锁、订单转 `CANCELLED`）。
     - 售后反结算联动：`AftersalesReversalService` 审批通过且 `refund_cents > 0` 时自动创建 `fin_refund_order`，共用出纳退款放款闭环。

4. **日终对账、关账差异卡控与金蝶/用友凭证底稿导出**
   - 新增日终对账批次生成与长短款差异核销/关闭接口；`AccountingPeriodService.close()` 增加卡控：当月存在 `OPEN` 对账差异时拒绝关账（409）。
   - 新增财务凭证底稿 CSV 导出接口（支持 `KINGDEE` / `YONYOU` 模板参数），写入 `SENSITIVE_READ` 审计日志。

5. **IAM 与主数据管理后台（API + PC 前端页面）**
   - IAM 管理 API：员工列表、状态启停（禁止停用租户内最后一个 `GROUP_ADMIN`）、角色分配（变更自动递增 `token_version` 秒级踢下线）、主动踢下线、门店授权品牌维护。
   - 主数据管理 API：品牌/车型 SKU 上下架控制（存在在库车或未完结订单禁止下架）、门店限价配置（`mst_store_sku_price` CRUD）。
   - PC 前端新增视图（复用现有 Apple Design Tokens、暗黑模式与角色菜单权限控制）：
     - `/vehicle/transfers`（整车跨店调拨）
     - `/finance/periods`（会计账期关账/反关账管理）
     - `/finance/refunds`（统一退款单复核与放款）
     - `/finance/reconciliation`（日终对账与金蝶/用友导出）
     - `/iam/users`（员工、角色分配与踢下线管理）
     - `/master/catalog`（车型/配件目录上下架与门店限价）
     - `/master/customers`（客户主档与 PII 明文查看）

### 非目标
- 不启动 `erp-analytics`（Phase 3B）、`frontend-mobile`（Phase 3C）或真实第三方外部厂商对接（`erp-integration`）。

## 步骤

- [x] 步骤一：编写 `V18__phase2_core_closure.sql`、更新 `DataTableRegistry` 与 `db-schema.md`
- [x] 步骤二：实现整车采购审批/质损隔离/跨店调拨/盲盘、新车期货配车与草稿签约、统一退款单 `fin_refund_order`（联动退订与售后反结算）
- [x] 步骤三：实现日终对账/关账差异拦截/金蝶用友导出，以及 IAM/主数据管理后端 API
- [x] 步骤四：补齐 7 个 PC 管理/业务前端视图与菜单权限、新增后端集成测试与 Playwright E2E、更新权威文档并执行全量验证

## 验证

- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`
- `cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build`
- `make verify-e2e`
- `bash scripts/generate-db-schema.sh`

## 结果（完成时填写）

- 实际结果：Phase 2 全部五大项已实现。新增 `V18__phase2_core_closure.sql`（79 张业务表，0 物理外键，中文注释完整）与 demo 种子 `V19`；整车采购审批/质损/跨店调拨/盲盘、期货配车/草稿签约/统一退款单、日终对账/关账差异拦截/金蝶用友导出、IAM 与主数据管理 API 及 7 个 PC 视图均已落地。
- 验证证据：`Phase2CoreClosureIntegrationTest` 6 项通过；后端全量测试 83 项（23 个测试类）通过；前端 `typecheck`、18 项单测与生产构建通过；Playwright 17 条 E2E 通过；`db-schema.md` 已重生成（79 张表、V1~V18）。
- 与计划的偏差：为实现整车调拨收车后的内部应收/应付，`erp-vehicle` 新增对 `erp-finance` 的 Maven 依赖，仅调用 `ReceivableFacade`/`PayableFacade`，不直写 `fin_*` 表；`erp-finance` 退款放款通过 `RefundApprovedEvent` 通知 `erp-sales` 解锁 VIN 并更新订单，保持财务不直写销售表。对账差异「长款一键补单」当前记录为 `RESOLVED` 并写审计，未自动伪造支付流水；真实聚合支付通道回调与税控仍属后续集成阶段。
- 遗留技术债：真实支付/签章/税控/Redis 集成与 MySQL 8 全量 V1~V18 空库迁移尚未重跑；已登记到 `docs/exec-plans/tech-debt-tracker.md`。
