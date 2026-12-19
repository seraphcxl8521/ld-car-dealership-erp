# ADR-007: 领域本体模型（Domain Ontology）与 AI Agent 语义层演进基线

- 状态：Accepted
- 决策日期：2026-12-18
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-001](001-modular-monolith-and-multi-tenancy.md)、[ADR-003](003-core-database-model.md)、[ADR-004](004-audit-trail-and-traceability.md)、[ADR-005](005-crm-acquisition-and-lifecycle-care.md)、[SECURITY.md](../SECURITY.md)、[PRODUCT_SENSE.md](../PRODUCT_SENSE.md)

---

## 1. 背景与问题

`ld-car-dealership-erp` 规划覆盖 9 大业务域、70+ 张核心表。若仅从关系数据库表结构视角推进研发，容易在跨域协作时出现概念分裂（例如商品车与车主车辆档案、跨店调拨的数据权限归属、电子合同归属错位、单车毛利跨期漂移等），也会让后续接入经营分析或 AI Agent 时面临口径混乱、权限越界和不可控写操作风险。

本文引入 **Palantir 式业务本体论（Object / Link / Action / Invariant）** 作为全团队的领域概念基线，同时解决两个目标：
1. **模型体检与概念对齐**：以“对象-关系-动作-不变量”统一 9 大业务域的语义边界，显式登记并约束 6 处易错模型问题。
2. **AI Agent 语义层就绪（Agent-Ready）**：明确未来向 Operational Agent 开放只读洞察与受控动作的权限分层、前置守卫和最小架构拼图。

---

## 2. 约束

- 业务本体是对现有模块化单体与 MySQL 共享表架构（[ADR-001](001-modular-monolith-and-multi-tenancy.md)、[ADR-003](003-core-database-model.md)）的语义抽象与边界约束，**不引入独立图数据库或重型语义中间件**。
- 所有写操作必须经由显式 Action（Application Service 事务入口）执行，并受多租户、门店数据权限、状态机、审批门禁与不可变审计约束。
- 任何 AI Agent 不得绕过服务端权限与审批门禁，严禁直接拼接 SQL 查询业务库或持有超管凭据。

---

## 3. 决策

### 3.1 六类本原对象（Object Types）

将 70+ 张业务表归约为 6 类语义清晰、职责不重叠的本原对象：

> 当前 `demo-v1` 落地的是 35 张业务表的垂直切片基线；下表对象映射覆盖目标模型，标 `✓` 的为已在 Demo 基线/代码中有落地的对象，其余按后续阶段推进。

| 本体层级 | 核心对象（Object Types） | 映射物理表（`✓` 为 `demo-v1` 已落地切片） | 本质职责 |
| --- | --- | --- | --- |
| **1. 主体与治理边界**<br/>*(Actors & Scope)* | `Tenant`(集团)、`Store`(门店/核算主体)、`Actor`(员工/角色)、`Customer`(客户)、`Supplier`(主机厂/供应商/保司) | `plt_tenant`✓、`sys_store`✓、`sys_user/role`✓、`mst_customer`✓、`mst_supplier` | 界定数据归属、操作身份与独立法人核算主体 |
| **2. 商品目录与品牌**<br/>*(Catalog & Brand)* | `Brand`(品牌)、`VehicleSPU`(整车车系/SPU)、`VehicleSKU`(整车可售配置/SKU)、`PartSPU`(配件商品族/SPU)、`PartSKU`(配件件号/SKU) | `mst_brand`、`mst_vehicle_spu`、`mst_vehicle_sku`、`mst_part_spu`、`mst_part_sku` | 目录定义与品牌归属；全集团统一编码、审批与定价单位；门店通过 `sys_store_brand` 获得品牌授权 |
| **3. 核心物理资产**<br/>*(Physical Assets)* | **`VehicleUnit`(物理车，VIN 唯一锚点)**、`PartBatch`(FIFO 物理批次) | `veh_vehicle_unit`✓、`mst_customer_vehicle`✓、`aft_part_stock_batch` | 资产真相源：一台车（VIN）只有一个物理存在，每个配件批次对应一笔真实成本 |
| **4. 业务意图与履约单据**<br/>*(Intents & Workflows)* | `Lead`(线索)、`PurchaseOrder`✓、`TransferOrder`、`SalesOrder`✓、`Contract`、`WorkOrder`、`CareTask/Appointment` | `crm_lead`、`veh_purchase_order`✓、`sal_order`✓、`ext_esign_contract`、`aft_work_order`、`crm_care_task` | 带显式状态机的业务协作流；电子签章合同为跨业务域通用合同对象 |
| **5. 不可变事实账本**<br/>*(Immutable Ledgers)* | `VehicleTxn`✓、`PartStockTxn`、`Receivable/Payable`✓、`PaymentTxn`✓、`VehicleCostItem`、`AuditLog`✓ | `veh_vehicle_txn`✓、`aft_part_stock_txn`、`fin_payment_txn`✓、`fin_vehicle_cost_item`✓、`sys_audit_log`✓ | 只追加不修改（Append-only）；经营结果必须可由账本重算与审计 |
| **6. 规则与控制门禁**<br/>*(Policies & Gates)* | `ApprovalRule/Instance`(审批门禁)、`CareRule`(关怀规则)、`AccountingPeriod`(会计期间) | `apr_rule/instance`✓、`crm_care_rule`、`fin_accounting_period`✓ | 拦截高风险动作、控制审批流转与关账期锁定 |

### 3.2 核心语义图谱（以 `VIN` 与 `Customer` 为双主轴）

```mermaid
flowchart LR
    Tenant["Tenant (集团)"] -->|owns| Store["Store (门店/核算主体)"]
    Brand["Brand (品牌)"] -->|defines| VSpu["VehicleSPU (车系)"]
    VSpu -->|defines| VSku["VehicleSKU (可售车型配置)"]
    VSku -->|instantiates| VehUnit["VehicleUnit (在库商品车 / VIN)"]
    Brand -->|defines| PSpu["PartSPU (配件商品族)"]
    PSpu -->|defines| PSku["PartSKU (配件件号/SKU)"]
    PSku -->|instantiated_as| PartBatch["PartBatch (配件 FIFO 批次)"]
    Store -->|authorized_for| Brand
    Store -->|holds_stock| VehUnit
    Store -->|holds_fifo| PartBatch

    Channel["Channel / Campaign"] -->|attributes| Lead["Lead (门店线索)"]
    Lead -->|converts_to| SalesOrder["SalesOrder (新车订单)"]
    Customer["Customer (集团共享客户)"] -->|places| SalesOrder
    SalesOrder -->|references| VSku
    SalesOrder -->|locks 1:1| VehUnit
    SalesOrder -->|signs| Contract["Contract (ext_esign_contract / 电子签章合同)"]
    WorkOrder -->|signs| Contract
    Contract -.->|archives_pdf| FileObj["mst_file_object (签章 PDF)"]
    SalesOrder -->|generates| Receivable["Receivable (应收)"]

    VehUnit -->|delivers & transfers_identity| CustVeh["CustomerVehicle (集团共享车籍 / VIN)"]
    VSku -.->|catalog_reference| CustVeh
    Customer -->|owns| CustVeh
    VehUnit -->|accumulates| CostLedger["VehicleCostItem (单车成本账本)"]

    CustVeh -->|triggers_by_rule| CareTask["CareTask (周期关怀/防骚扰)"]
    CareTask -->|books| Appt["Appointment (维保预约)"]
    Appt -->|converts_to| WorkOrder["WorkOrder (维保工单)"]
    CustVeh -->|enters_service| WorkOrder
    WorkOrder -->|consumes_fifo| PartBatch
    WorkOrder -->|splits_by_payer| Receivable

    Receivable -->|settled_by| PayTxn["PaymentTxn (不可变资金流水)"]
    Approval["ApprovalGate (审批门禁)"] -.->|guards_high_risk| SalesOrder
    Approval -.->|guards_high_risk| WorkOrder
    Approval -.->|guards_high_risk| VehUnit
    Audit["AuditLog (VIN/单据双维不可变审计)"] -.->|records_all_actions| Tenant
```

### 3.3 九条不可破坏的系统不变量（Invariants）

1. **多租户与门店边界守恒**：所有业务读写限定在单一 `tenant_id` 内；严禁跨租户写事务；跨店协作只能通过显式跨域 Action。
2. **单车唯一锁定守恒（VIN 排他性）**：同一 `VIN` 在同一时刻至多被 1 张活跃单据锁定（`SALES_LOCKED` 或 `TRANSFER_LOCKED`），由 Redis 分布式锁 + `version` 乐观锁 + 状态机联合保障。
3. **配件 FIFO 数量与全集团总成本守恒**：领料按 `received_at` 先进先出扣减批次库存；跨店调拨时调入门店按调出批次成本建新批次，保证资产在集团内流动不凭空增减账面价值。
4. **资金实收与应收核销守恒**：`fin_payment_txn` 只追加不改写；同一外部支付/签章回调无论重放多少次，只入账一次、状态只跃迁一次。
5. **集团单一触达归属守恒**：同一 `VIN` 在同一周期内仅生成 1 条关怀任务（`UK(tenant_id, customer_vehicle_id, care_type, cycle_key)`），归属门店唯一收敛为 `last_service_store_id ?? sold_store_id`，严禁集团多店重复骚扰同一车主。
6. **目录层级与编码守恒**：`VehicleSKU` / `PartSKU` 必须挂接唯一 SPU，SPU 必须归属唯一 Brand；`spu_code` 与 `sku_code` 在租户内唯一且创建后不可修改；已上架或存在库存/单据引用的 SKU 禁止更换 SPU 或品牌，确需调整只能新建替代 SKU 并停用旧 SKU。查询与报表按 Brand → SPU → SKU 三级筛选汇总，库存与成本记账仍以 SKU / VIN / FIFO 批次为最小单元。
7. **门店品牌授权守恒**：门店新建采购/入库、销售（含期货单）、跨店调拨调入、售后新增领料时，SKU 所属品牌必须在 `sys_store_brand` 中存在 `ACTIVE` 授权；特殊跨品牌调拨走显式审批豁免；存量库存与历史单据不追溯。
8. **数据权限分类与跨店写边界守恒**：`store_id` 统一表示发起/核算门店；所有门店级业务表必须显式分类（单店、协作单据、明细继承、集团共享白名单），未分类表默认拒绝（fail-closed）。数据权限只决定“可见”，跨店写动作由业务状态机前置条件 + 角色权限限定到具体一侧（调出库管只能发货、调入库管只能收货、采购由发起方审批/取消、目标门店确认收货）。
9. **关账不可静默改写守恒**：受保护写 Action 必须按 `(storeId, accountingPeriod)` 通过 `@PeriodGuard`；账期非 `OPEN` 或已审批 `REOPENED`、历史/未来账期缺失、查不到策略时 fail-closed。交车后不直接修改原订单收入明细，跨期成本与返利按入账账期记录，报表同时提供交车账期快照与动态累计双口径。

### 3.4 六项模型约束的已确认决策（O-1 ~ O-6）

> 以下六项已于 2026-12-18 逐项确认，作为当前初始化基线与后续设计、编码的唯一基线，不再保留备选分支。

#### O-1 VIN 身份与二次入库
- 一期保持 `veh_vehicle_unit` 一 VIN 一条记录，表示单次新车在库周期；交车后维护 `mst_customer_vehicle` 客户车籍，不新增第三张车辆主表。
- `mst_customer_vehicle.vehicle_sku_id` 自售车必填、外部收车可空，保留品牌/车型名称快照。
- 二手车、置换、试驾车转售列为未来触发项，届时另开 ADR 决定在库周期扩展方式；本期不预加字段或表。

#### O-2 `store_id` 语义、数据权限与跨店写边界
- `store_id` 统一表示“发起/核算门店”，不重命名，也不新增通用关系表。
- `DataPermissionInterceptor` 采用声明式元数据：
  - 整车/配件调拨单按 `from_store_id`、`to_store_id` 放行；
  - 整车/配件采购单按 `store_id`、`target_store_id` 放行；
  - 明细表通过父单据 `EXISTS` 继承可见性：`veh_purchase_order_item.po_id` → `veh_purchase_order`、`aft_part_purchase_order_item.po_id` → `aft_part_purchase_order`、`veh_transfer_order_item.transfer_order_id` → `veh_transfer_order`；配件调拨单当前无独立明细表，后续若拆明细按同一规则继承；不改明细表结构；
  - 其余单店单据按 `store_id` 过滤；跨店查库走显式只读 Query Facade。
- 显式集团共享表白名单；所有业务表必须在启动与自动化测试中校验已分类，未分类表在 fail-closed 下默认拒绝。
- 数据权限只负责“可见”；写动作由业务状态机前置条件 + 角色权限约束到具体一侧：调出库管只能发货，调入库管只能收货；采购由发起方审批/取消，目标门店确认收货。

#### O-3 电子合同归属
- 通用电子签章合同归 `erp-integration`，当前基线使用新表 `ext_esign_contract` 取代设计中的 `sal_contract`；当前无 MySQL 存量库，不保留旧表迁移。
- `erp-integration` 负责签章流程、回调和文件归档；销售与售后各自保留业务状态机，通过 Facade / 领域事件联动。签章状态是电签子状态，不替代销售订单或维保工单状态。
- `erp-integration` 单向依赖 `erp-master`，通过 `FileObjectFacade` 登记/读取签章 PDF 到 `mst_file_object`；`ext_esign_contract.signed_file_id` 逻辑引用 `mst_file_object.id`，不建物理外键。

#### O-4 交车放行守卫与特批
- `DeliverVehicle` 是唯一服务端前置守卫，执行交车前必须同时满足：
  1. 已绑定 VIN 且 `veh_vehicle_unit.pdi_status = PASSED`；
  2. 主合同及最新补充协议均为 `SIGNED`（`ext_esign_contract`）；
  3. 全款：订单下全部应收 `PAID`；按揭：客户首付及杂费 `PAID` + 已上传银行/厂家金融批复函 + 特批放车，贷款尾款保持 `UNPAID` 应收挂账；
  4. 合格证 `cert_status IN (IN_STORE, REDEEMED)`，否则仅允许“店长 + 财务”特批“先交车后补证”。
- 两类例外统一走 `apr_rule.biz_type = SPECIAL_DELIVERY`，`apr_instance.summary_json.exception_types` 记录 `FINANCE_BALANCE` / `CERT_DEFERRED`；任一例外均需店长 + 财务双审批，一个审批实例可同时覆盖两类例外；`sal_delivery_record.delivery_approval_id` 引用该实例；无裸跳过开关。
- 先交车后补证：交车时保持真实 `veh_vehicle_unit.cert_status`（`PLEDGED` / `NOT_ARRIVED`）且 `sal_delivery_record.certificate_handed_over = false`；后续完成补证/赎证后，先将 `cert_status` 更新为 `REDEEMED`，实际向客户移交合格证后更新为 `HANDED_OVER`，并回填 `certificate_handed_over = true`；全程写 `sys_audit_log`，不新增字段。

#### O-5 会计关账期全局守卫
- `erp-infra` 提供 `@PeriodGuard` 注解和 AOP 拦截器，定义 `PeriodPolicy` SPI；由 `erp-finance` 实现基于 `fin_accounting_period` 的账期查询与 `REOPENED` 审批校验。业务模块通过 `erp-infra` 使用守卫，`erp-vehicle` 不新增对 `erp-finance` 的依赖。
- 受保护写 Action 显式传入 `storeId + accountingPeriod`（`YYYY-MM`）；支持一次传入多组 `(storeId, accountingPeriod)`，跨店动作逐店校验，任一门店账期不是 `OPEN` 或已审批 `REOPENED`，整笔回滚。拆分动作（如调出确认、调入确认）各自守卫本店账期。
- 当前自然月首次写入可幂等懒创建 `OPEN` 账期；历史/未来账期缺失、`CLOSED` 账期及查不到策略时 fail-closed。
- 反关账审批按“门店 + 账期”授权，不细化到具体单据；`REOPENED` 期间每笔写入仍写 `sys_audit_log`；调整完成后由财务重新关账，不自动关账。

#### O-6 单车毛利跨期
- `fin_vehicle_cost_item` 增加 `biz_occurred_at`（业务发生/确认时间）与 `accounting_period`（财务入账账期，`YYYY-MM`）；`created_at` 仅保留为落库时间。
- `fin_payment_txn` 沿用 `occurred_at` 作为业务发生时间并增加 `accounting_period`；`fin_refund_order` 增加 `accounting_period`（业务时间沿用申请/退款时间）；`fin_invoice_record` 沿用 `issued_at` 并增加 `accounting_period`；`sal_delivery_record` 增加 `accounting_period`（交车时从当前开放账期写入，`delivered_at` 保留实际交车时间）。应收/应付表仍以单据生命周期为准，不绑定单一账期。
- 主机厂返利与晚到成本的 `biz_occurred_at` 取实际确认/发生时间，`accounting_period` 取入账月，不追溯原销售月。
- 不新增快照表；报表提供双口径：
  - 交车账期快照毛利 = 交车收入 − `accounting_period <= 交车账期` 的已入账成本；
  - 动态累计毛利 = 当前收入 − 全部已入账成本（含跨季返利）。
- 交车后不直接修改原订单收入明细；后续调整通过新账期的红字/退款/补充单据体现。

### 3.5 AI Agent（Operational Agent）4 级权限矩阵与演进拼图

#### 动作开放分级

| 开放等级 | 典型能力 | 强制护栏 |
| --- | --- | --- |
| **L1 只读洞察**<br/>*(直接开放)* | VIN 全生命周期追溯、单车毛利归因、高库龄/赎证到期/呆滞件预警、渠道 CPL/CAC 与 ROI 复盘、日终对账差异定位 | 走当前用户 `TenantContext` + `DataPermissionInterceptor`；仅开放固化口径的语义查询 Tool，禁止 LLM 自由拼 SQL；PII 默认脱敏 |
| **L2 智能起草**<br/>*(Agent 建草稿，人确认)* | 撞单预警与线索分配建议、跨店调拨草案（`DRAFT`）、流失车主关怀文案与维保预约草案 | 仅允许写入 `DRAFT` / `PENDING` 草稿态，不触发锁车、扣库存或资金变动 |
| **L3 受控执行**<br/>*(带门禁与频控)* | 发起特价/退款/调拨审批流程（进入 `PENDING_APPROVAL`）、对合规客户触发标准维保提醒、生成对账差异排查单 | 强制过 Action Precondition + 审批门禁 + 幂等键 + `do_not_disturb`/7 天频控；`sys_audit_log` 强制记录 Agent 委托身份 |
| **L4 严禁自主执行**<br/>*(Hard Guard)* | 确认线下转账到账、审批通过特价/未全额放车、盘盈盘亏核销、角色权限变更、已关账期间反结账 | 物理级不向 Agent 注册此类 Tool，只能由人类在 UI 经二次确认完成 |

#### 演进到 Agent 语义层的 3 块最小拼图
1. **Action Registry（动作契约层）**：将核心 Application Service 写入口统一封装为带元数据（`inputSchema / preconditions / riskLevel / approvalRequired`）的 Command/Action，未来可直接 1:1 映射为 MCP Tool / Function Calling Schema。
2. **委托主体模型（`User × Agent`）**：在 `TenantContext` 与 `sys_audit_log` 中预留 `actor_type (HUMAN / AGENT)` 与 `delegated_by_user_id`，确保 Agent 永远只继承发起人的最小权限子集且全程可问责。
3. **语义指标层（Metric Layer）**：将单车毛利（快照 vs 动态）、库龄、回厂率、配件周转率、渠道 CAC/ROI 固化为服务端唯一权威计算入口，杜绝多口径与 `_cents` 换算误差。

---

## 4. 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 引入 Neo4j / 独立知识图谱存储构建本体 | 图遍历与多跳推理直观 | 引入额外数据库同步链路与运维负担，违背一期控本与强事务优先原则；当前双 ECS + MySQL 已足够支撑单租户内 VIN/单据追溯 |
| 直接给 AI Agent 开放只读数据库连接（Text-to-SQL） | 开发最快 | 极易绕过租户/门店数据权限、算错 `_cents` 金额与跨期返利口径，且存在 PII 泄露风险 |

---

## 5. 影响与验证方式

- **影响**：不改变现有技术栈与双 ECS 部署拓扑；`erp-master` 按 `Brand -> SPU -> SKU` 建立目录主数据并补齐中文表/字段注释；`erp-integration` 新增 `ext_esign_contract` 并单向依赖 `erp-master` 的 `FileObjectFacade`；`erp-infra` 新增 `@PeriodGuard` / `PeriodPolicy` SPI；`erp-finance` 实现会计期间策略与双口径毛利；`erp-sales` 落地 `DeliverVehicle` 守卫与 `SPECIAL_DELIVERY` 例外。本批决策同步更新 ADR-003、`ARCHITECTURE.md`、产品规格与流程图；最终表/字段已压平进单一初始化基线并重新生成 `docs/generated/db-schema.md`。
- **验证方式**：
  - 目录主数据测试：验证 `Brand -> SPU -> SKU` 单树、`spu_code`/`sku_code` 租户内唯一、已引用 SKU/SPU 禁止改挂，以及门店未授权品牌在采购、销售、调拨、售后领料时被拦截。
  - 跨店数据权限与写边界测试：验证整车/配件调拨单、集采采购单对协作双方门店可见，明细表通过父单据 `EXISTS` 继承可见性，第三家无关门店不可见；未分类表 fail-closed；调出库管只能发货、调入库管只能收货，采购发起方审批/取消、目标门店确认收货。
  - 模块依赖 ArchUnit 测试：验证 `erp-aftersales` 不反向依赖 `erp-sales`；`erp-integration` 仅通过 `FileObjectFacade` 单向依赖 `erp-master`；`erp-vehicle` 不新增对 `erp-finance` 的依赖（O-3 / O-5）。
  - 交车守卫测试：验证未绑定 VIN、PDI 不合格、合同/补充协议未签、全款未结清、按揭首付未结清或未上传批复函、合格证 `PLEDGED`/`NOT_ARRIVED` 均拦截交车；验证 `SPECIAL_DELIVERY` 的 `FINANCE_BALANCE` / `CERT_DEFERRED` 双审批、一个实例覆盖两类例外、无裸跳过开关，以及先交车后补证的真实状态保留与 `REDEEMED → HANDED_OVER` 回填审计（O-4）。
  - 关账期与毛利测试：验证 `@PeriodGuard` 对 `CLOSED`、历史/未来缺失账期、策略缺失 fail-closed，当前自然月首次写入幂等懒创建 `OPEN`，跨店多组 `(storeId, accountingPeriod)` 任一不满足即整笔回滚，`REOPENED` 按“门店 + 账期”授权且每笔写入留审计、调整完成后手动复关；验证跨季主机厂返利不追溯原销售月，交车账期快照毛利不变、动态累计毛利反映返利，原订单收入明细不被直接修改（O-5 / O-6）。
  - 未来接入 Agent Tool 时：验证 L4 动作不可调用、L1–L3 均受当前用户权限裁剪且 `sys_audit_log` 完整落库 `actor_type = AGENT`。
