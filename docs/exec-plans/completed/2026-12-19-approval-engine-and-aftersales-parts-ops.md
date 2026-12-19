# 完整审批引擎与售后配件运营闭环

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-19
- 关联规格/设计：[售后维保工单与配件 FIFO 产品规格](../../product-specs/aftersales-workorder-and-parts-fifo.md)、[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[ADR-002](../../design-docs/002-external-integrations-and-outbox.md)、[ADR-003](../../design-docs/003-core-database-model.md)、[ADR-007](../../design-docs/007-domain-ontology-and-agent-readiness.md)、TD-003、TD-007

## 目标

1. 把现有散落在 `erp-infra` 的审批能力抽成独立 `erp-approval` 模块：声明式规则匹配、顺序多级审批、通用待办/我发起/审批中心、审批完成事件、审计与规则 CRUD。
2. 用审批引擎承接现有 `SPECIAL_DELIVERY`、`AFTER_DISCOUNT`、`PERIOD_REOPEN`，再接入售后 `AFTER_TRANSFER`、`AFTER_STOCKTAKE`、`AFTER_REVERSAL`。
3. 交付售后四条 Demo 垂直切片：跨店配件调拨、配件盘点、反结算（售后经理 + 门店财务二级审批）、质量返修（关联同门店已关闭原工单，默认 `STORE_INTERNAL`）。
4. 保持现有 Demo 的 H2 + Mock 外部能力边界；不接真实签章/支付/发票税控/Redis 锁，不引入 Outbox。

## 已确认决策

- 审批引擎验收边界为“生产可用的核心引擎”：独立模块、统一规则/实例/任务/事件/审计、通用审批中心（待办、我发起、详情、通过、驳回、撤回、取消），规则通过种子/SQL 或 `GROUP_ADMIN` API 维护；不做可视化规则编辑器、会签/或签/加签/转交。
- 审批引擎与售后四条链路同轮需求、分两阶段实施：阶段 A 先抽 `erp-approval` 并迁移现有审批，阶段 B 再接入售后新业务；提交按阶段拆分。
- 规则条件为声明式 JSON：`condition_json` 只支持白名单字段与 `eq/gte/lte/gt/lt/in`，业务方传 `facts`；不引入 SpEL/脚本。
- 规则匹配：同门店优先，其次 `store_id = 0`；同范围按 `priority ASC`；条件不满足继续匹配下一条；全部不满足 fail-closed 返回 409。`condition_json` 为空表示无条件匹配。
- 审批步骤：每步一个 `role` 或一个 `user_id`，二选一；角色步骤按 `sys_user_role` 的门店范围校验；`STORE_FINANCE` 允许 `GROUP_FINANCE` 代审，`STORE_GM` 允许 `GROUP_ADMIN` 代审（代审需记录审计摘要）；`user_id` 步骤仅本人。
- 审批动作：通过、驳回、申请人撤回（仅尚无审批人通过任何步骤前）、业务方/管理员取消；`apr_instance.status` 用 `PENDING/APPROVED/REJECTED/CANCELLED`，`cancel_reason` 区分 `WITHDRAWN`/`CANCELLED`/`REJECTED`；`apr_task.action` 用 `PENDING/APPROVE/REJECT/CANCELLED`。
- 事件：审批动作同事务写实例/任务/审计；审批完成事件改为事务提交后发布（`@TransactionalEventListener(phase = AFTER_COMMIT)`），事件携带 `tenantId/storeId/bizType/bizId/instanceId/bizNo/approved`；监听器用事件租户恢复上下文并在 `finally` 清理。本轮不接 `sys_outbox_event`。
- 反关账改为真正审批：新增 `PERIOD_REOPEN` 规则，`reopen` 只发起申请，审批通过后才置 `REOPENED`；现有“直接反关账”测试与手册同步调整。
- 反结算允许修改折扣后重新结算（非全额重开）；盘盈按当前最新批次成本新建 `ADJUST_IN` 批次，盘亏按 FIFO 扣减；返修原工单必须同租户、同门店且 `CLOSED`。
- 本轮不实现配件采购下单/收货；`aft_part_purchase_order` 保留表与后续入口。

## 范围与非目标

### 阶段 A：审批引擎（独立可验收）

**A1 模块与目录**

- 新增 `backend/erp-approval` Maven 模块，加入 `backend/pom.xml` 与 `erp-bootstrap/pom.xml`；`erp-approval` 依赖 `erp-common` + `erp-infra`，`erp-infra` 不依赖它。
- 目录：
  - `api/`：`ApprovalController`、`ApprovalRuleController`、`ApprovalFacade`、`ApprovalCompletedEvent`
  - `application/`：`ApprovalService`、`ApprovalRuleService`、`ApprovalConditionEvaluator`
  - `domain/`：`AprRule`、`AprInstance`、`AprTask`、`ApprovalStatus`/`ApprovalAction`
  - `infrastructure/`：`AprRuleMapper`、`AprInstanceMapper`、`AprTaskMapper`
- `erp-sales`、`erp-aftersales`、`erp-finance` 直接依赖 `erp-approval`；`erp-infra` 删除旧 `approval/ApprovalFacade`、`ApprovalCompletedEvent`（阶段 A 完成后）。

**A2 数据层**

- 新增迁移 `backend/erp-bootstrap/src/main/resources/db/migration/common/V8__approval_engine.sql`：
  - `apr_instance` 增加 `updated_at TIMESTAMP`、`cancel_reason VARCHAR(512)`、`cancelled_by BIGINT`，均带中文注释。
  - `apr_task` 增加 `updated_at TIMESTAMP`。
  - 不新增流程定义表，不修改 `steps_json`/`condition_json` 的 JSON 类型。
- `apr_rule` 继续复用现有表；`condition_json` 的 schema 为 `{"amount_cents":{"gte":50000},"discount_ratio_bps":{"gte":500},"store_ids":[1101]}`，白名单字段包括 `amount_cents`、`discount_ratio_bps`、`store_id`、`store_ids`、`exception_types`；操作符 `eq/gte/lte/gt/lt/in`。
- `DataTableRegistry` 保持 `apr_rule` 为 `TENANT_SHARED`、`apr_instance/apr_task` 为 `STORE_SINGLE`；`SchemaInitIntegrationTest` 更新迁移列表与列断言，重新生成 `docs/generated/db-schema.md`。

**A3 审批核心服务**

- `ApprovalFacade` 通用方法：
  - `request(ApprovalRequest)`：`bizType, bizId, bizNo, title, summary, facts, duplicatePolicy`；按规则匹配并创建 `apr_instance` + `apr_task`。
  - `act(instanceId, approve, comment)`：仅当前步骤任务可操作；校验角色/用户资格、门店范围；写任务与实例状态、审计、事务提交后发布事件。
  - `withdraw(instanceId, reason)`：仅申请人本人且尚无任何步骤通过时允许；实例 `CANCELLED`，未处理任务 `CANCELLED`。
  - `cancel(instanceId, reason)`：业务方或 `GROUP_ADMIN` 发起；实例 `CANCELLED`。
  - `detail(instanceId)`、`todo(page,size)`、`mine(page,size)`：返回统一视图；服务端按租户/门店/角色过滤，不信任前端 `storeId`。
- 规则匹配：`store_id = 当前门店` 优先于 `store_id = 0`，同范围按 `priority ASC`，条件不满足继续下一条，全部不满足抛 409；`condition_json` 非法或角色/用户不存在时拒绝。
- 审批人资格：角色步骤校验 `sys_user_role` 的 `scope_store_id = 0 OR 当前门店`；`STORE_FINANCE` 允许 `GROUP_FINANCE`，`STORE_GM` 允许 `GROUP_ADMIN`；代审记录审计摘要；`user_id` 步骤仅本人。
- 状态约束：`PENDING` 才能操作；`APPROVED/REJECTED/CANCELLED` 后不可再审批/撤回/取消；重复审批返回 409，无权限返回 403。
- 审计动作统一：`APPROVAL_REQUESTED`、`APPROVAL_STEP_APPROVED`、`APPROVAL_STEP_REJECTED`、`APPROVAL_COMPLETED`、`APPROVAL_REJECTED`、`APPROVAL_WITHDRAWN`、`APPROVAL_CANCELLED`、`APPROVAL_RULE_CREATED`、`APPROVAL_RULE_UPDATED`；分类为 `APPROVAL`，记录 `biz_type/biz_id/instance_id/step_no/actor_type`。

**A4 通用 API 与规则 API**

- `GET /api/approvals/todo?page=&size=`：当前用户可处理的待办（角色/门店/用户匹配）。
- `GET /api/approvals/mine?page=&size=`：当前用户发起的实例。
- `GET /api/approvals/{instanceId}`：实例详情 + tasks + summary。
- `POST /api/approvals/{instanceId}/approve|reject|withdraw|cancel`：请求体含 `comment/reason`。
- `GET /api/approvals/rules`：`GROUP_ADMIN` 可读；`POST /api/approvals/rules`、`PUT /api/approvals/rules/{id}`：仅 `GROUP_ADMIN`，校验 `biz_type`、`steps_json`、`condition_json`、角色/用户存在、`priority >= 0`；删除用 `status = INACTIVE` 软停用；规则变更写审计。
- 列表返回 `items/total/page/size`；实例视图返回 `instanceId/status/bizType/bizId/bizNo/title/summary/currentStep/totalSteps/applicantId/createdAt/finishedAt/tasks`。

**A5 现有审批迁移**

1. `SPECIAL_DELIVERY`：`SalesOrderService`、`DeliveryGuardFacade`、`SalesOrderController` 旧端点保留，内部委托 `erp-approval`；`SpecialDeliveryApprovedListener` 改 `@TransactionalEventListener(phase = AFTER_COMMIT)`，监听器按事件 `tenantId/storeId` 恢复上下文并在 `finally` 清理；保留“已 APPROVED 后拒绝重复申请”语义。
2. `AFTER_DISCOUNT`：`AftersalesService.requestDiscount/settle/onApprovalCompleted` 委托新引擎；旧 `/api/aftersales/approvals/{id}/approve|reject` 保留；折扣审批事件监听恢复上下文。
3. `PERIOD_REOPEN`：`AccountingPeriodService.reopen` 只创建审批申请，不再直接写 `APPROVED`；审批通过后由监听器把账期置 `REOPENED`、写 `reopen_approval_id/reopen_reason`；新增 `PERIOD_REOPEN` 种子规则；`Adr007GuardIntegrationTest` 更新为“发起反关账 → 审批通过 → 写操作放行”。
4. 兼容旧 `ApprovalFacade` 调用签名（或薄委托层）直到现有业务与测试全部切换；阶段 A 完成后删除 `erp-infra` 旧实现，保留迁移说明。

**A6 演示种子与前端**

- 种子补 `PERIOD_REOPEN` 规则；现有 `SPECIAL_DELIVERY`、`AFTER_DISCOUNT` 规则不改语义。
- 前端新增 `/approvals` 审批中心：我的待办、我发起的、详情、通过/驳回/撤回；规则只读列表（`GROUP_ADMIN` 可见规则管理入口，但本轮不做可视化编辑器）。
- `AdminLayout` 菜单增加“审批中心”；`StatusTag` 增加 `CANCELLED` 等审批状态；旧订单/工单页面继续可用，不再新增专用审批按钮（保留现有按钮）。

**A7 阶段 A 测试**

- 新增 `ApprovalConditionEvaluatorTest`：白名单字段/操作符、非法 JSON、空条件、`in`/`contains` 语义、不满足 fail-closed。
- 新增 `ApprovalEngineIntegrationTest`：规则匹配顺序（门店优先/默认兜底/优先级/条件不满足继续）、单级/多级审批、越级/重复审批 409、无权限 403、驳回、申请人撤回、业务取消、已结束实例不可操作、代审规则（`GROUP_FINANCE`/`GROUP_ADMIN`）、跨租户/跨门店不可见、`todo/mine` 列表、审计动作、规则 CRUD 校验与软停用。
- 新增事件测试：事务提交后监听触发、回滚不触发、监听器恢复/清理 `TenantContext`。
- 回归现有 `DemoDesignAlignmentIntegrationTest`、`Adr007GuardIntegrationTest`、`AftersalesIntegrationTest`、`DemoFlowIntegrationTest`、`PlatformIntegrationTest`；其中 `SPECIAL_DELIVERY` 断言“集团管理员不能代审店长”必须保持 403，不改变既有代审边界。

### 阶段 B：售后四条链路

**B1 数据层**

- 新增迁移 `V9__aftersales_parts_ops.sql`：
  - `aft_part_transfer_order_item`：`id, tenant_id, store_id, transfer_order_id, part_sku_id, qty, shipped_qty, received_qty, unit_cost_cents, total_cost_cents, from_batch_id, created_at`，中文表/列注释、无物理外键。
  - `aft_work_order_reversal`：`id, tenant_id, store_id, wo_id, approval_instance_id, reason, status, original_receivable_cents, new_receivable_cents, refund_cents, supplement_cents, invoice_red_flush_note, created_at, completed_at`。
- 新增演示种子 `V10__aftersales_parts_ops_demo_seed.sql`：A2 门店（1102）配件仓 `mst_warehouse`、`aft_part_stock`、`aft_part_stock_batch`、`parts-a2` 库管账号；`AFTER_TRANSFER`（`AFTERSALES_MANAGER`）、`AFTER_STOCKTAKE`（`AFTERSALES_MANAGER`）、`AFTER_REVERSAL`（`AFTERSALES_MANAGER → STORE_FINANCE`）规则；一条可调拨 SKU 的 A2 库存（如大灯/刹车片，批次成本明确）。
- `DataTableRegistry`：`aft_part_transfer_order_item` → `STORE_ITEM_INHERITED`（`ErpDataPermissionHandler` 补 `EXISTS` 父单 `from_store_id/to_store_id`）；`aft_work_order_reversal` → `STORE_SINGLE`；`SchemaInitIntegrationTest` 表数 54 → 56，`DataPermissionClassificationTest` 同步；重新生成 `docs/generated/db-schema.md`。

**B2 跨店调拨**

- 新增 `AftersalesTransferService`（或独立类），状态机 `DRAFT → APPROVED → SHIPPED → RECEIVED`，`DRAFT/APPROVED → CANCELLED`。
- 创建：校验同租户、同 SKU、调出门店库存可用、未盘点冻结；写单头 + items。
- 审批：`AFTER_TRANSFER`，`AFTERSALES_MANAGER` 审批（`GROUP_ADMIN` 兜底）；驳回 `CANCELLED` 或退回 `DRAFT`（统一 `CANCELLED` 并记录原因）。
- 发货：调出门店 `WAREHOUSE_KEEPER/AFTERSALES_MANAGER`；按 `received_at ASC, id ASC` 扣减源批次，写 `TRANSFER_OUT` 流水，记录 `from_batch_id/unit_cost_cents/total_cost_cents`，更新 `shipped_qty`。
- 收货：调入门店 `WAREHOUSE_KEEPER/AFTERSALES_MANAGER`；按 item 成本创建 `source_type = TRANSFER_IN`、`source_biz_id = transfer_order_id` 的批次与 `TRANSFER_IN` 流水，更新 `received_qty` 与汇总库存；`RECEIVED`。
- 守恒：调出成本 = 调入成本 = item `total_cost_cents`；未收货批次不可领料；发货/收货均写审计。
- 接口：`GET/POST /api/aftersales/transfers`、`GET /api/aftersales/transfers/{id}`、`POST /api/aftersales/transfers/{id}/approve|reject|ship|receive|cancel`。

**B3 盘点**

- 新增 `AftersalesStocktakeService`，状态机 `IN_PROGRESS → PENDING_APPROVAL → COMPLETED`，`IN_PROGRESS/PENDING_APPROVAL → CANCELLED`。
- 创建：按 `scope_type`（FULL/CATEGORY/SPOT）与 `is_blind` 生成 `aft_part_stocktake_order` + items，记录 `book_qty`；冻结涉及 `aft_part_stock.is_frozen = true`。
- 录入：提交 `counted_qty`，计算 `diff_qty = counted_qty - book_qty` 与 FIFO 估算 `diff_cost_cents`；提交审批时写 `approval_instance_id` 并进入 `PENDING_APPROVAL`。
- 审批：`AFTER_STOCKTAKE`（`AFTERSALES_MANAGER`）；通过后调整，驳回解冻退回 `IN_PROGRESS`。
- 调整：盘亏按 FIFO 扣减批次并写 `STOCK_ADJUST` 出库流水；盘盈按当前最新批次成本（`received_at DESC, id DESC`）新建 `ADJUST_IN` 批次并写流水；同步 `aft_part_stock` 汇总与 `total_diff_cost_cents`，置 `COMPLETED`；无历史批次的盘盈拒绝并提示先有入库成本。
- 冻结守卫：发料、退料、调拨出库、盘点录入在 `is_frozen = true` 时拒绝。
- 接口：`GET/POST /api/aftersales/stocktakes`、`GET /api/aftersales/stocktakes/{id}`、`POST /api/aftersales/stocktakes/{id}/count|submit|cancel`；审批复用 `/api/aftersales/approvals/{instanceId}/approve|reject`。

**B4 反结算**

- 新增 `AftersalesReversalService`；前置：工单 `SETTLED` 或 `CLOSED`，客户自费应收已结清；存在 `PENDING` 反结算时拒绝重复申请。
- 申请：服务顾问/售后经理提交 `reason`、`newDiscountCents`；创建 `aft_work_order_reversal` 与 `AFTER_REVERSAL` 审批实例（`AFTERSALES_MANAGER → STORE_FINANCE`，第二级允许 `GROUP_FINANCE` 兜底）。
- 审批通过：
  1. 若存在 `fin_invoice_record(ISSUED)`，要求先登记红冲/作废凭证号（本轮只记录状态与凭证号，不对接税控）；无发票跳过。
  2. 原 `WORK_ORDER` 应收置为 `CLOSED`（保留 `received_cents` 用于差额计算）。
  3. 工单退回 `QC_PASSED`，应用新折扣并重新结算，生成带 `-R{reversalId}` 后缀的新 `fin_receivable`，避免唯一键冲突。
  4. 计算 `refund_cents = max(0, 已收 - 新应收)`、`supplement_cents = max(0, 新应收 - 已收)`，写 `aft_work_order_reversal` 与审计。
  5. `@PeriodGuard` 保护反结算/补收/退款写操作；跨月差额记入当前开放账期，历史账期关闭时拦截。
- 差额：补收复用 `PaymentService.createTransfer`；退款创建 `fin_refund_order` 并允许 demo 标记 `SUCCESS`，不接真实通道；原 `fin_payment_order/fin_payment_txn` 保留不动，仅新增差额记录。
- 接口：`POST /api/aftersales/work-orders/{woId}/reversal`、`GET /api/aftersales/work-orders/{woId}/reversals`、`POST /api/aftersales/reversals/{id}/invoice-red-flush`；审批复用统一审批接口。

**B5 质量返修**

- 开单：`repairType = REWORK` 时 `origWoId` 必填；校验原工单同租户、同门店、`CLOSED`；返回原工单号、原主修技师、VIN 供页面展示。
- 默认值：返修工单新增工时/配件默认 `payerType = STORE_INTERNAL`；允许改为 `CUSTOMER` 时按正常收款链路处理。
- 追溯：工单详情返回 `origWo` 与返修列表；审计 `AFT_WORK_ORDER_REWORK_CREATED`；按 `orig_wo_id` 查询返修列表。
- 本轮不做完整技师质量考核报表，只保留 `repair_type/orig_wo_id/STORE_INTERNAL` 成本数据与查询。

**B6 前端**

- `PartsStockView`：增加“发起调拨”“发起盘点”入口、冻结标识、调拨/盘点记录入口。
- 新增 `/aftersales/transfers`、`/aftersales/stocktakes` 列表页与操作（或列表 + 详情抽屉），复用现有 token 与布局。
- `WorkOrderDetailView`：增加返修原工单关联展示、反结算申请/审批/差额信息；保留现有按钮守卫。
- `StatusTag` 增加 `DRAFT/APPROVED/SHIPPED/RECEIVED/IN_PROGRESS/PENDING_APPROVAL/COMPLETED/REVERSAL` 等状态；`AdminLayout` 菜单与路由同步。

**B7 阶段 B 测试与验收**

- 后端新增 `AftersalesPartsOpsIntegrationTest`：
  - AC-4：A2 库存批次成本 1,200 → A2 调出 → A1 收货 → A1 工单领料；集团总成本不变；调出/调入流水各 1 条且余额正确；未授权/跨租户/冻结库存被拒。
  - 盘点：盘亏按 FIFO、盘盈按最新成本；审批后 `aft_part_stock` 与批次余额一致；冻结期间发料被拒；驳回解冻；无历史批次盘盈被拒。
- 后端新增 `AftersalesReversalReworkIntegrationTest`：
  - 反结算：已结算工单直接修改 409；未审批不生效；审批通过退回 `QC_PASSED` 并重结；原应收 `CLOSED`、新应收生成；差额 `refund/supplement` 正确；重复申请 409；已关账期被 `@PeriodGuard` 拦截；补收/退款记录正确。
  - 返修：缺 `origWoId` 400；跨店/未关闭原工单拒绝；默认 `STORE_INTERNAL`；原工单可查返修列表。
- E2E 新增 `e2e/tests/approval-center.spec.ts`、`e2e/tests/aftersales-parts-ops.spec.ts`；扩展 `aftersales-flow.spec.ts` 覆盖返修与反结算；现有 6 条 E2E 不回归。
- 验证命令：
  - `cd backend && mvn -q test`
  - `pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build`
  - `pnpm --dir e2e exec playwright test`
  - `make generate-db-schema`
- 预期：后端测试全绿；前端 11+ 单测与构建通过（单 chunk 告警保留）；E2E 全部通过；`docs/generated/db-schema.md` 56 张表无漂移。

## 步骤

- [x] A1 新建 `erp-approval` 模块与依赖装配
- [x] A2 新增 `V8__approval_engine.sql`、更新 schema 测试与生成物
- [x] A3 实现规则匹配/条件解释器/审批流转/撤回/取消/审计
- [x] A4 实现通用审批 API 与规则 CRUD API
- [x] A5 迁移 `SPECIAL_DELIVERY`、`AFTER_DISCOUNT`、`PERIOD_REOPEN` 及事件监听器
- [x] A6 实现审批中心页面与菜单入口
- [x] A7 补齐阶段 A 单测/集成测试并回归现有审批测试
- [x] B1 新增 `V9`/`V10` 迁移、种子、数据权限分类与 schema 生成物
- [x] B2 实现跨店调拨服务、接口与成本守恒测试
- [x] B3 实现盘点服务、接口、冻结守卫与审批调整测试
- [x] B4 实现反结算服务、应收关闭/重结、差额、`@PeriodGuard` 与测试
- [x] B5 实现返修开单校验、默认 `STORE_INTERNAL` 与追溯
- [x] B6 实现调拨/盘点页面、工单详情返修/反结算入口
- [x] B7 补齐 E2E、真实浏览器验证与文档/质量记录更新

## 验证

- 命令：
  - `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`
  - `pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build`
  - `pnpm --dir e2e exec playwright test --reporter=line`
  - `make generate-db-schema`
- 预期结果：
  - 后端所有测试类通过，包括新增 `ApprovalConditionEvaluatorTest`、`ApprovalEngineIntegrationTest`、`AftersalesPartsOpsIntegrationTest`、`AftersalesReversalReworkIntegrationTest`，且现有销售/售后/账期/平台测试不回归。
  - 前端类型检查、11+ 单测、生产构建通过；Vite 单 chunk >500 kB 告警仍为非阻塞。
  - E2E 现有 6 条 + 新增审批中心/配件运营/返修/反结算全部通过。
  - `docs/generated/db-schema.md` 更新为 56 张表，中文注释、无物理外键。

## 风险与回退

- **审批迁移回归**：旧端点保留并委托新引擎，先跑现有 `SPECIAL_DELIVERY/AFTER_DISCOUNT/PERIOD_REOPEN` 测试再切新业务；若新引擎失败，回退 `erp-approval` 与 `V8` 迁移，旧 `ApprovalFacade` 保留到阶段 A 验收后再删。
- **反关账语义变化**：`Adr007GuardIntegrationTest` 与 `docs/demo-operation-manual.md` 需同步改为“申请 → 审批 → `REOPENED`”，避免旧测试继续断言直接反关账。
- **库存成本漂移**：调拨/盘点/领料共用批次行锁；每次调整后校验 `sum(remaining_qty * unit_cost_cents) = stock.total_cost_cents`；测试断言集团总成本守恒。
- **反结算重结重复应收**：新应收单号带 `-R{reversalId}` 后缀，原应收只置 `CLOSED`，不删除；重复申请返回 409。
- **账期拦截**：反结算/退款/补收加 `@PeriodGuard`；跨月只记当前开放账期。
- **迁移风险**：当前无 MySQL 存量库，按新 `V8/V9/V10` 迁移；上线前需在 MySQL 8 空库重跑验证。

## 结果

- 实际结果：独立 `erp-approval` 模块、通用审批中心与规则 CRUD、`SPECIAL_DELIVERY/AFTER_DISCOUNT/PERIOD_REOPEN` 迁移、售后跨店调拨/盘点/反结算/返修四条链路均已落地；前端新增审批中心、调拨、盘点页面与工单详情入口。
- 验证证据：后端 `mvn -q test` 38 个测试通过；前端 typecheck/11 单测/构建通过；Playwright 8 条通过（含新增 `approval-parts-ops` 2 条）；`docs/generated/db-schema.md` 更新为 56 张表。
- 与计划的偏差：反关账改为 `PERIOD_REOPEN` 审批后生效，旧测试已同步；盘点测试使用独立测试仓隔离库存状态；审批规则 `STORE_FINANCE` 允许 `GROUP_FINANCE` 代审，`STORE_GM` 的既有“集团管理员不能代审”断言保持不变。
- 遗留技术债：真实电签/支付/OCR/OSS/Redis/Outbox、配件采购下单/收货、真实发票税控红冲、完整技师质量考核报表、完整 axe/WCAG AA 审计与屏幕阅读器走查。
