# Phase 1A 基线收敛（安全越权、P0 库存/账务/角色纠偏、红线架构清理与文档同步）

- 状态：Completed
- 负责人：Codex（实现） / 主 Agent（独立校验）
- 开始日期：2026-12-19
- 关联规格/设计/Issue：
  - [ARCHITECTURE.md](../../../ARCHITECTURE.md)
  - [GLOSSARY.md](../../../GLOSSARY.md)
  - [iam-and-permissions.md](../../product-specs/iam-and-permissions.md)
  - [vehicle-sales-flow.md](../../product-specs/vehicle-sales-flow.md)
  - [aftersales-workorder-and-parts-fifo.md](../../product-specs/aftersales-workorder-and-parts-fifo.md)
  - [procurement-and-inbound.md](../../product-specs/procurement-and-inbound.md)
  - [finance-and-reconciliation.md](../../product-specs/finance-and-reconciliation.md)
  - [catalog-and-inventory.md](../../product-specs/catalog-and-inventory.md)
  - [003-core-database-model.md](../../design-docs/003-core-database-model.md)
  - [006-ecs-oss-docker-production-topology.md](../../design-docs/006-ecs-oss-docker-production-topology.md)

## 目标

在不引入新中间件（Redis/第三方厂商）的前提下，集中修复全仓巡检发现的 P0 安全越权、库存/账务/角色口径缺陷、最严重的跨模块 SQL 违规、生产镜像标签违规以及过期权威文档，使现有 12 个后端模块与 25 个 PC 视图达到可靠、一致的基线并通过全量自动化验证。

## 背景与约束

- 全仓巡检已核实当前代码为 12 个后端模块、72 张表（Flyway `V1`~`V16`）、25 个前端视图。
- 本阶段保持零新增外部中间件（不引入 Redis/JWT 改造），确保 H2 后端集成测试、前端单测/构建与 Playwright E2E 可在本地直接全量跑通。
- 严格遵循 `AGENTS.md` 与 `docs/SECURITY.md` 安全红线：不泄露底价/PII，不破坏已有 53 后端测试 / 13 前端单测 / 14 条 E2E（因权限/角色/接口纠偏需要同步更新的测试除外，且必须新增针对每个 P0 修复的回归测试）。

## 范围与非目标

### 本次范围（Phase 1A）

1. **安全与权限防线（后端 + 前端）**
   - **商业底价与配件成本裁剪**：整车列表/详情对 `SALES_CONSULTANT` 等无底价查看权限的角色隐藏/置空 `purchasePriceCents`（前端 `VehicleListView.vue` 按权限/字段是否存在决定是否展示采购底价列）；配件库存/批次/工单详情对无成本权限角色裁剪 `unitCostCents`/`totalCostCents`。
   - **跨店兼岗角色按门店过滤**：`AuthService.roles()` 必须按 `scope_store_id = 0 OR scope_store_id = currentStoreId` 过滤，切店后不携带其他门店的专属角色。
   - **数据范围补齐**：`ErpDataPermissionHandler` 落地 `SELF`（销售顾问仅见自己负责的销售单/线索等）与 `REGION`（按 `StoreAccessService` 可访问门店集合生成 `store_id IN (...)`）；`AuthInterceptor` 支持 `X-Store-Id: ALL`（仅限具备全租户权限的角色，且不随意覆写 `sys_user_session` 的持久化门店）。
   - **PII 脱敏与鉴权对齐**：客户列表/详情除手机号外同步脱敏身份证号（`idCardNo`）；`MasterController.customerPii()` 放行规格允许的 `GROUP_ADMIN`、`STORE_GM`、`STORE_FINANCE`、`GROUP_FINANCE`、`SALES_MANAGER` 以及本人负责顾问，并保留敏感读审计。
   - **前端菜单权限与 `X-Store-Id`**：`frontend-admin/src/api/client.ts` 自动携带当前门店 `X-Store-Id` 请求头；`AdminLayout.vue` 按当前登录角色过滤侧边栏菜单（避免销售顾问看到平台/财务/库管等无权菜单），`DashboardView.vue` 对 `SALES_CONSULTANT` 隐藏整车在库总盘统计。

2. **角色口径与整车/销售硬口径纠偏**
   - **库房角色统一收口为 `WAREHOUSE_KEEPER`**：将售后库房相关服务（`AftersalesInventoryService`/`AftersalesTransferService`/`AftersalesStocktakeService`/`AftersalesPurchaseService`）与 seed/测试/前端中的 `PARTS_CLERK` 统一收口为 `WAREHOUSE_KEEPER`（与 `iam-and-permissions.md` 及 `GLOSSARY.md` 一致）。
   - **收回 `SALES_CONSULTANT` 越权写操作**：`PurchaseService.inbound()` 放行 `GROUP_ADMIN`/`WAREHOUSE_KEEPER`（不再放行 `SALES_CONSULTANT`）；`VehicleService.markPdi()` 限制为售后/质检/店长/集团管理员角色；`VehicleService.redeemCertificate()` 限制为财务/库管/店长/集团管理员角色；`SalesOrderService.create()` 增加放行 `SALES_MANAGER`。
   - **新车销售硬口径纠偏**：按揭建单不再强制要求 `financeApprovalFileId`（改在交车守卫/特批前置检查中校验）；取消首付写死 `salePriceCents / 3`（允许请求传入 `downPaymentCents`，缺省时再回退合理默认值）；正常在店合格证（`IN_STORE`）在交车时直接流转为 `HANDED_OVER` 并写入 `sal_delivery_record.certificate_handed_over = true`（或允许 `handoverCertificate` 接受 `IN_STORE` 与 `REDEEMED`）。

3. **库存、售后与财务 P0 缺陷修复**
   - **盘点盲盘与解冻修复**：`AftersalesStocktakeService.detail()` 在 `is_blind = true` 且状态为 `IN_PROGRESS` 时隐藏/置空 `bookQty`（前端 `StocktakesView.vue` 不再预填 `book_qty`）；`applyAdjustment()` 及盘点提交/完成流程确保 `diffQty == 0` 的无差异 SKU 也正确解冻 `is_frozen = false`；`fifoGain()` 在无历史批次时回退使用 `mst_part_sku.ref_cost_cents`。
   - **领料校验盘点冻结**：`AftersalesInventoryService.fifoIssue()` 校验 `stock.getIsFrozen()`，冻结期间拒绝领料并返回 409。
   - **配件采购运费分摊**：修复 `AftersalesPurchaseService.allocateFreight()` 无法整除时直接报错的问题（按比例分摊并将余数尾差安全落到最后一条/主分摊行，保证总金额守恒）。
   - **账期守卫与财务卡控**：
     - `AftersalesReversalService` 补齐 `@PeriodGuard` 注解校验；
     - `AccountingPeriodService.close()` 校验当月是否存在 `PENDING_CASHIER_CONFIRM` 线下收款单，存在则拒绝关账（409）；
     - `AftersalesTransferService.ship()` / `receive()` 补齐 `@PeriodGuard`，且 `receive()` 生成调出方内部应收（`fin_receivable`）与调入方内部应付（`fin_payable`）；
     - 出纳复核新增**驳回**接口（更新收款状态为 `REJECTED` 并记录驳回原因与审计）及前端 `CashierReviewView.vue` 驳回按钮；
     - `InvoiceService.registerInput()` 放开整车采购入库关联（不再硬编码仅限 `PART_PURCHASE_RECEIPT`）。

4. **架构红线与部署违规清理**
   - **消除 `erp-vehicle` 反向写销售表**：移除 `VehicleService.java` 中直接 `UPDATE sal_delivery_record`，改为发布合格证移交领域事件，由 `erp-sales` 监听回填 `sal_delivery_record.certificate_handed_over`。
   - **消除 `erp-crm` 绕过端口直查他域表**：清理 `CrmAcquisitionService`、`CrmCareService`、`CrmCareTaskScheduler` 中直查 `sys_user`/`sys_user_role`/`sys_store`/`mst_vehicle_sku`/`mst_vehicle_spu`/`plt_tenant` 的 SQL，统一走 `erp-infra` 端口或 `erp-master` Facade。
   - **部署镜像标签合规**：将 `deploy/prod/ecs-app/docker-compose.yml` 中的 `neilpang/acme.sh:latest` 固定为明确版本标签（符合 ADR-006）。

5. **权威文档同步**
   - 更新 `AGENTS.md`（12 模块、72 表、已实现范围与真实缺口）；
   - 更新 `ARCHITECTURE.md`（修正当前模块依赖与 `erp-integration` 现状标注）；
   - 更新 `README-DEMO.md`（消除 L63 与 L76/L100 的自相矛盾）；
   - 更新 `docs/design-docs/003-core-database-model.md`（补齐 11 张已建表）；
   - 更新 `docs/DESIGN.md`（修正“其余 7 个业务页”过期描述）；
   - 更新 `docs/exec-plans/tech-debt-tracker.md`（更新 TD-003 覆盖 74/72 表，登记其余历史只读跨模块 SQL 清单及已解决项）；
   - 更新 `docs/QUALITY_SCORE.md`（记录本轮最新验证结果）。

### 非目标（留待后续阶段）
- **Phase 1B**：Redis 分布式锁/限流、JWT + Refresh Token、AJ-Captcha、库内 PII AES-GCM 加密。
- **Phase 2（A）**：新车 `DRAFT→PENDING_APPROVAL→SIGNED` 完整签约流、期货/退订、统一 `fin_refund_order` 退款单体系、整车采购审批/质损/调拨/盲盘、日终对账、金蝶/用友导出、IAM 与主数据管理页面。
- **Phase 3（B/C）**：`erp-analytics`（ADR-008）、`frontend-mobile`、真实第三方 `erp-integration` 对接。

## 步骤

- [x] 步骤一：修复后端安全与权限防线（底价/成本裁剪、兼岗过滤、`SELF`/`REGION`、`X-Store-Id: ALL`、PII 脱敏与鉴权）及前端菜单权限/`X-Store-Id`/工作台可见性
- [x] 步骤二：统一库房角色为 `WAREHOUSE_KEEPER`、收回销售顾问越权写权限、纠偏新车按揭首付/批复时机与在店合格证移交流转
- [x] 步骤三：修复售后盘点（盲盘/无差异解冻/盘盈成本回退）、领料检冻结、运费尾差、反结算 `@PeriodGuard`、关账卡控、跨店调拨 `@PeriodGuard` + 内部应收应付、出纳驳回前后端、进项票放开整车采购
- [x] 步骤四：清理 `VehicleService` 反向写销售表（改为事件）与 `erp-crm` 绕过端口直查 SQL，并固定 `acme-sh` 镜像版本
- [x] 步骤五：补齐上述所有 P0 修复的后端集成测试与前端测试，同步更新过期权威文档并执行全量验证

## 验证

- 命令或检查：
  - `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`
  - `cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build`
  - `make verify-e2e`（或 `pnpm --dir e2e exec playwright test --reporter=line`）
  - `bash scripts/generate-db-schema.sh`（如有表结构变化确认 `db-schema.md` 无漂移）
- 预期结果：
  - 后端全部原有 + 新增回归测试通过；
  - 前端 `typecheck`、单测、生产构建通过；
  - Playwright E2E 全部通过（如因角色纠偏调整了 demo 账号/流程，确保 E2E 真实走角色隔离后的合法路径）。

## 风险与回退

- 角色收口（`PARTS_CLERK` -> `WAREHOUSE_KEEPER`）与销售顾问收回入库/PDI/赎证权限会影响现有 Demo seed 与部分集成/E2E 测试中的登录角色，需要同步核对 seed 数据与测试账号，切勿为了过测试而放宽权限。
- 跨店调拨新增内部应收/应付和关账卡控可能影响既有测试数据状态，需确保测试构造前置干净。

## 结果（完成时填写）

- 实际结果：Phase 1A 代码修复、回归测试与权威文档同步已落地；`mst_customer` 增加 `id_card_no` 并重生成 demo 基线与 schema 快照。
- 验证证据：后端 `mvn -q test` 61 个测试通过（含新增 `Phase1ABaselineConvergenceIntegrationTest` 8 个）、前端 `typecheck`/16 个单测/`build` 通过、`make verify-e2e` 14 条 Playwright 通过（22.5s）、`generate-db-schema.sh` 生成 72 表快照无漂移。
- 与计划的偏差：`erp-integration` 仍为规划模块（未新建 Maven 模块），相关能力继续由 `erp-infra` 模拟；历史只读跨模块 SQL（`MasterController.canRevealPii` 查 `crm_lead` 等）登记为技术债待端口化。
- 遗留技术债：见 `docs/exec-plans/tech-debt-tracker.md` TD-003；MySQL 8 空库迁移未在本地重跑，Vite 单块 >500 kB 警告非阻塞。
