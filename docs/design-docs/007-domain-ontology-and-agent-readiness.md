# ADR-007: 领域本体模型（Domain Ontology）与 AI Agent 语义层演进基线

- 状态：Accepted
- 决策日期：2026-12-18
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-001](001-modular-monolith-and-multi-tenancy.md)、[ADR-003](003-core-database-model.md)、[ADR-004](004-audit-trail-and-traceability.md)、[ADR-005](005-crm-acquisition-and-lifecycle-care.md)、[SECURITY.md](../SECURITY.md)、[PRODUCT_SENSE.md](../PRODUCT_SENSE.md)

---

## 1. 背景与问题

`ld-car-dealership-erp` 规划覆盖 9 大业务域、30+ 张核心表。若仅从关系数据库表结构视角推进研发，容易在跨域协作时出现概念分裂（例如商品车与车主车辆档案、跨店调拨的数据权限归属、电子合同归属错位、单车毛利跨期漂移等），也会让后续接入经营分析或 AI Agent 时面临口径混乱、权限越界和不可控写操作风险。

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

### 3.1 五类本原对象（Object Types）

将 30+ 张业务表归约为 5 类语义清晰、职责不重叠的本原对象：

| 本体层级 | 核心对象（Object Types） | 映射物理表（`✓` 为 `demo-v1` 已落地切片） | 本质职责 |
| --- | --- | --- | --- |
| **1. 主体与治理边界**<br/>*(Actors & Scope)* | `Tenant`(集团)、`Store`(门店/核算主体)、`Actor`(员工/角色)、`Customer`(客户)、`Supplier`(主机厂/供应商/保司) | `plt_tenant`✓、`sys_store`✓、`sys_user/role`✓、`mst_customer`✓、`mst_supplier` | 界定数据归属、操作身份与独立法人核算主体 |
| **2. 核心物理资产**<br/>*(Physical Assets)* | **`Vehicle`(物理车，VIN 唯一锚点)**、`PartSKU`(配件主档) + `PartBatch`(FIFO 物理批次) | `veh_vehicle_unit`✓、`mst_customer_vehicle`✓、`mst_part`、`aft_part_stock_batch` | 资产真相源：一台车（VIN）只有一个物理存在，每个配件批次对应一笔真实成本 |
| **3. 业务意图与履约单据**<br/>*(Intents & Workflows)* | `Lead`(线索)、`PurchaseOrder`✓、`TransferOrder`、`SalesOrder`✓、`Contract`、`WorkOrder`、`CareTask/Appointment` | `crm_lead`、`veh_purchase_order`✓、`sal_order`✓、`aft_work_order`、`crm_care_task` | 带显式状态机的业务协作流 |
| **4. 不可变事实账本**<br/>*(Immutable Ledgers)* | `VehicleTxn`✓、`PartStockTxn`、`Receivable/Payable`✓、`PaymentTxn`✓、`VehicleCostItem`、`AuditLog`✓ | `veh_vehicle_txn`✓、`aft_part_stock_txn`、`fin_payment_txn`✓、`fin_vehicle_cost_item`、`sys_audit_log`✓ | 只追加不修改（Append-only）；经营结果必须可由账本重算与审计 |
| **5. 规则与控制门禁**<br/>*(Policies & Gates)* | `ApprovalRule/Instance`(审批门禁)、`CareRule`(关怀规则)、`AccountingPeriod`(会计期间) | `apr_rule/instance`、`crm_care_rule`、`fin_accounting_period` | 拦截高风险动作、控制审批流转与关账期锁定 |

### 3.2 核心语义图谱（以 `VIN` 与 `Customer` 为双主轴）

```mermaid
flowchart LR
    Tenant["Tenant (集团)"] -->|owns| Store["Store (门店/核算主体)"]
    Store -->|holds_stock| VehUnit["VehicleUnit (在库商品车 / VIN)"]
    Store -->|holds_fifo| PartBatch["PartBatch (配件 FIFO 批次)"]

    Channel["Channel / Campaign"] -->|attributes| Lead["Lead (门店线索)"]
    Lead -->|converts_to| SalesOrder["SalesOrder (新车订单)"]
    Customer["Customer (集团共享客户)"] -->|places| SalesOrder
    SalesOrder -->|locks 1:1| VehUnit
    SalesOrder -->|signs| Contract["Contract (电子合同)"]
    SalesOrder -->|generates| Receivable["Receivable (应收)"]

    VehUnit -->|delivers & transfers_identity| CustVeh["CustomerVehicle (集团共享车籍 / VIN)"]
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

### 3.3 五条不可破坏的系统不变量（Invariants）

1. **多租户与门店边界守恒**：所有业务读写限定在单一 `tenant_id` 内；严禁跨租户写事务；跨店协作只能通过显式跨域 Action。
2. **单车唯一锁定守恒（VIN 排他性）**：同一 `VIN` 在同一时刻至多被 1 张活跃单据锁定（`SALES_LOCKED` 或 `TRANSFER_LOCKED`），由 Redis 分布式锁 + `version` 乐观锁 + 状态机联合保障。
3. **配件 FIFO 数量与全集团总成本守恒**：领料按 `received_at` 先进先出扣减批次库存；跨店调拨时调入门店按调出批次成本建新批次，保证资产在集团内流动不凭空增减账面价值。
4. **资金实收与应收核销守恒**：`fin_payment_txn` 只追加不改写；同一外部支付/签章回调无论重放多少次，只入账一次、状态只跃迁一次。
5. **集团单一触达归属守恒**：同一 `VIN` 在同一周期内仅生成 1 条关怀任务（`UK(tenant_id, customer_vehicle_id, care_type, cycle_key)`），归属门店唯一收敛为 `last_service_store_id ?? sold_store_id`，严禁集团多店重复骚扰同一车主。

### 3.4 模型体检登记的 6 项结构约束（编码前须对齐）

| 编号 | 本体问题 | 约束与修正方向 |
| --- | --- | --- |
| **O-1** | **“一车双体”分裂**（`veh_vehicle_unit` vs `mst_customer_vehicle`） | 概念上以 `Vehicle(VIN)` 为唯一持久化物理身份；`veh_vehicle_unit` 表示单次门店库存持有周期。若后续支持二手车置换/回购或试驾车转售，需将 `veh_vehicle_unit` 的 VIN 唯一性限定在“未交车在库周期”，避免二次入库撞唯一键。 |
| **O-2** | **`store_id` 三重语义耦合**（发起方 / 核算主体 / 物理库位） | 数据权限拦截器必须区分“单门店封闭单据”与“双门店协作单据”：对 `veh_transfer_order`、`aft_part_transfer_order`、`veh_purchase_order`（集采直发）按 `from_store_id IN (...) OR to_store_id IN (...)`（或 `store_id / target_store_id`）放行，防止收货门店看不到待收单据。 |
| **O-3** | **电子合同（`sal_contract`）归属错位** | `sal_contract` 同时承载新车合同与售后维保委托书（`AFTERSALES_AUTH`），放在 `erp-sales` 会迫使 `erp-aftersales` 反向依赖 `erp-sales`。正式落地时应下沉至 `erp-integration`（如 `ext_esign_contract`）或共享主数据域，销售与售后通过 Facade + 领域事件解耦。 |
| **O-4** | **交车放行缺少合格证/按揭强前置守卫** | `DeliverVehicle` Action 的前置条件（Precondition）必须显式校验 `veh_vehicle_unit.cert_status IN (IN_STORE, REDEEMED)`（或经特批免证放行）及按揭放款/全额到账状态，杜绝“车已交但合格证仍被银行质押”的合规事故。 |
| **O-5** | **会计关账期缺少全局横切守卫** | 将 `fin_accounting_period` 抽象为与 `@AuditLog` 同级的横切守卫（如 `@PeriodGuard`），拦截任何向已关账月份补录/修改资金、退款、成本或库存核销的写 Action（除非走 `REOPENED` 审批）。 |
| **O-6** | **单车毛利跨期漂移** | `fin_vehicle_cost_item` 须区分**业务归属时间（`biz_occurred_at`）**与**财务入账月份（`accounting_period`）**，经营报表同时提供“截至交车当月快照毛利”和“含跨季主机厂返利的动态累计毛利”，避免关账后历史报表被静默改写。 |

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

- **影响**：不改变现有技术栈与双 ECS 部署拓扑；要求在后续 `erp-vehicle`、`erp-sales`、`erp-aftersales`、`erp-finance` 详细设计与编码阶段逐项落实 O-1 至 O-6 约束。
- **验证方式**：
  - 跨店调拨/集采集成测试：验证调出门店与调入门店均按 O-2 规则准确可见协作单据，且第三家无关门店不可见。
  - 模块依赖 ArchUnit 测试：验证 `erp-aftersales` 不反向依赖 `erp-sales`（O-3）。
  - 交车放行与关账测试：验证质押中合格证拦截放车（O-4）、已关账月份拒绝回改成本/流水（O-5）。
  - 未来接入 Agent Tool 时：验证 L4 动作不可调用、L1–L3 均受当前用户权限裁剪且 `sys_audit_log` 完整落库 `actor_type = AGENT`。
