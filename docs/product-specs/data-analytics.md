# 数据分析产品规格（Data Analytics：经营分析与财务分析）

- 状态：Approved
- 最近更新：2026-12-20
- 关联文档：[产品规格索引](index.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-007 领域本体与 Agent 语义层](../design-docs/007-domain-ontology-and-agent-readiness.md)、[ADR-008 数据分析与轻读模型架构](../design-docs/008-data-analytics-and-read-model.md)、[业务财务与对账规格](finance-and-reconciliation.md)、[商品目录与库存规格](catalog-and-inventory.md)、[新车销售规格](vehicle-sales-flow.md)、[组织权限规格](iam-and-permissions.md)、[SECURITY.md](../SECURITY.md)

---

## 1. 背景、问题与目标用户

4S 店车行集团在多品牌、多门店并行经营中，日常业务台账分散在采购、整车库存、新车销售、客户车籍与财务收付款模块。若缺乏统一的数据分析体系，管理层与一线角色会面临以下痛点：
- **口径打架**：销售按“下单日”报业绩、财务按“交车账期”算收入，同一月份的销量与成交额在例会上对不齐；
- **风险后知后觉**：超 60/90 天长库龄车辆、长期占压资金的质押合格证、`SPECIAL_DELIVERY` 特批放车后未回款的按揭尾款和未移交合格证缺乏集中预警；
- **毛利漂移与越权泄密**：主机厂跨季返利入账后若改写历史月利润会导致与已关账总账不符；采购底价与单车毛利若未按角色隔离，极易在日常看板中被无权限人员看到；
- **跨店决策盲区**：集团管理层难以按“集团 → 门店 → 品牌 → 车系（SPU）→ 车型（SKU）”逐层下钻对比动销、周转与毛利率。

### 目标用户与核心诉求

| 角色 | 数据范围 | 核心分析诉求 |
| --- | --- | --- |
| **集团管理员 / 集团管理层** | `ALL_TENANT` / `REGION` | 全集团经营汇总、跨门店业绩/周转/毛利 PK、集团合并口径（抵消内部调拨）、高风险库存与特批放车总览 |
| **门店总经理 / 展厅经理** | `STORE` | 本店订单转化漏斗、交车业绩、库存结构与超库龄预警、本店毛利与资金概览 |
| **集团财务 / 门店财务** | `ALL_TENANT` / `STORE` | 双口径单车毛利、现金流实收与待复核在途资金、应收账龄、特批放车敞口、关账状态与合规导出 |
| **销售顾问** | `SELF` | 仅查看本人名下订单转化、个人交车业绩与个人成交客户跟进；**严格不可见库存总盘、他人数据、财务分析、采购底价与毛利** |

---

## 2. 目标与非目标

### Goals（全蓝图规划、分期落地）
1. 将数据分析划分为**经营分析（订单、库存、客户）**与**财务分析**两大业务板块，统一集团与门店的指标口径。
2. **一期（Phase 3B-1，基于单一 `V1` 79 张业务表 + 3 张 `ana_*` 轻汇总表）**：完整覆盖新车销售订单分析、整车库存与库龄/DIO 分析、客户与车籍保有分析、业务财务分析（双口径毛利、收退款现金流、应收账龄与特批风控、关账/开票/日终对账差异与应付摘要、集团合并抵消）。
3. **二期扩展槽位（Phase 3B-2）**：在导航、指标域与数据结构中为**售后维保工单/配件 FIFO 分析**、**CRM 获客渠道归因与全周期留存分析**预留独立子域，保证后续接入无需推翻现有架构与口径。
4. 支持图表**点击下钻明细**、**受审计的 CSV/Excel 导出**，并按 [ADR-007](../design-docs/007-domain-ontology-and-agent-readiness.md) 预留标准只读分析契约供后续 AI Agent 问数复用。

### Non-goals（一期不做）
- 自助拖拽式 BI 建模器、用户自定义 SQL 查询或任意跨表自由拼装报表。
- 标准会计三大表（资产负债表、利润表、现金流量表）——仍由金蝶/用友总账系统承担（见 [finance-and-reconciliation.md](finance-and-reconciliation.md)）。
- 预测型算法模型（如 AI 销量预测、动态定价推荐）与实时大屏秒级流式推送。

---

## 3. 前置条件与角色权限矩阵

### 3.1 前置条件
- 多租户与声明式数据权限体系（`TenantContext` + `DataPermissionInterceptor`）已生效，未分类表默认 fail-closed（见 [iam-and-permissions.md](iam-and-permissions.md)）。
- 财务双口径单车成本账本（`fin_vehicle_cost_item`）、交车账期（`sal_delivery_record.accounting_period`）与会计期间表（`fin_accounting_period`）已按既定规则落库。
- 审计日志表（`sys_audit_log`）可用，支持记录敏感读取与导出审计。

### 3.2 板块与敏感字段权限矩阵

| 角色 | 经营分析·订单 | 经营分析·库存 | 经营分析·客户 | 财务分析 | 采购底价/单车毛利 (`vehicle:cost:view`) | 客户明文 PII | 数据导出 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 集团管理层 / 集团管理员 | `ALL_TENANT` | `ALL_TENANT` | `ALL_TENANT` | `ALL_TENANT`（支持集团合并抵消） | 允许 | 按角色脱敏配置 | 允许（强制审计） |
| 门店总经理 / 展厅经理 | `STORE` | `STORE` | `STORE` | `STORE`（本店财务摘要与毛利） | 允许（本店） | 允许（本店） | 允许（强制审计） |
| 集团财务 / 门店财务 | `ALL_TENANT` / `STORE`（只读关联） | `ALL_TENANT` / `STORE`（资金占用视角） | 仅关联开票/收款脱敏视图 | `ALL_TENANT` / `STORE`（完整） | 允许 | 脱敏（按需申请） | 允许（强制审计） |
| 销售顾问 | **`SELF`（仅本人订单）** | **隐藏（403）** | **`SELF`（仅本人跟进/成交客户）** | **隐藏（403）** | **禁止（服务端裁剪）** | 仅本人客户 | 默认禁止（或仅导出本人脱敏清单，需显式授权） |

> **硬约束**：权限控制必须在服务端接口层与序列化层同时执行；前端隐藏菜单仅为交互优化，不可替代服务端鉴权。无 `vehicle:cost:view` 权限时，任何聚合或下钻接口不得返回采购价、成本总额与毛利字段。

---

## 4. 核心业务规则与指标体系

### 4.1 经营分析（Operating Analytics）

#### A. 订单分析（来源：`sal_order`、`sal_order_item`、`sal_delivery_record`、`ext_esign_contract`）

1. **统一统计时间口径（关键规则）**
   - **默认口径：交车确认口径**——以 `sal_delivery_record.delivered_at`（按日/周）或 `sal_delivery_record.accounting_period`（按月）作为销量与成交额归属时间，确保经营业绩与财务确认完全对齐。
   - **辅助/切换口径：下单/签单口径**——以 `sal_order.created_at` 或主合同 `ext_esign_contract.signed_at` 归属时间，用于观察前端获客转化、在手订单池与签单趋势；页面显式标注当前生效口径，禁止混算。

2. **核心指标定义**

| 指标名称 | 计算口径 | 维度 / 拆解 |
| --- | --- | --- |
| 交车台数（销量） | 筛选周期内 `sal_delivery_record` 记录数 | 时间趋势、门店、品牌→SPU→SKU、销售顾问、现车(`SPOT`)/期货(`PRE_ORDER`)、全款(`FULL`)/按揭(`FINANCE`) |
| 交车成交总额 | 筛选周期内已交车订单的 `sal_order.vehicle_sale_price_cents` + 非赠送 `sal_order_item.amount_cents` | 同上；同步拆解整车收入 vs 精品/金融/保险/上牌衍生收入占比 |
| 新增订单台数 / 金额 | 筛选周期内 `sal_order.created_at` 落入区间且非 `DRAFT` 的订单数与金额 | 用于与交车口径对照 |
| 订单状态漏斗 | 按状态统计台数与阶段转化率：`建单 → 已签约(SIGNED) → 已付定金(DEPOSIT_PAID) → 已结清(FULL_PAID) → 放车审批(DELIVERY_APPROVED) → 已交车(DELIVERED)`，另单列 `REFUNDING / CANCELLED` 流失率 | 按门店 / 品牌 / 销售顾问 |
| 平均交车周期（天） | `AVG(DATEDIFF(sal_delivery_record.delivered_at, sal_order.created_at))` | 区分现车与期货 |
| 金融按揭渗透率 | `COUNT(payment_method = 'FINANCE') / COUNT(已交车订单)` | 按门店 / 品牌 / 销售顾问 |
| 衍生品单车产值 | `SUM(非赠送 ACCESSORY/FINANCE_FEE/INSURANCE/LICENSE 金额) / 交车台数` | 衡量除裸车外的增值变现能力 |

#### B. 库存分析（来源：`veh_vehicle_unit`、`veh_vehicle_txn`、`veh_purchase_order`、`mst_brand`、`mst_vehicle_spu/sku`、`sys_store_brand`）

> 仅对 `STORE` 及以上数据范围角色开放，对销售顾问隐藏。

| 指标名称 | 计算口径 | 维度 / 预警规则 |
| --- | --- | --- |
| 在库库存结构 | 按 `veh_vehicle_unit.status` 统计：`IN_TRANSIT`（在途）、`IN_STOCK`（可售现车）、`SALES_LOCKED`（销售锁定）、`TRANSFER_LOCKED`（调拨锁定）、`PDI_PASSED`（待交车） | 按门店、品牌→SPU→SKU；同步单列 `damage_status = 'DAMAGED_LOCKED'` 质损隔离台数 |
| 整车库龄分布与预警 | 复用 [catalog-and-inventory.md](catalog-and-inventory.md) 口径：`DATEDIFF(统计日, inbound_at)`，分桶 `0-30 / 31-60 / 61-90 / 90天+` | 默认 `>60天` 黄色预警、`>90天` 红色预警；支持租户配置阈值 |
| 库存周转天数（DIO） | `周期日均在库台数 / (周期交车台数 / 周期天数)`；历史日均在库取自每日库存快照表（见 ADR-008） | 按门店 / 品牌 / SPU，识别滞销车系 |
| 库存资金占用额 | `SUM(veh_vehicle_unit.purchase_price_cents)`（状态非 `DELIVERED`） | **仅对具备 `vehicle:cost:view` 权限的角色展示**，无权限角色隐藏金额仅看台数 |
| 合格证状态分布 | 按 `veh_vehicle_unit.cert_status` 统计在库车辆的 `IN_STORE`、`PLEDGED`（银行质押）、`NOT_ARRIVED`、`REDEEMED` 台数与占比 | 识别资金赎证压力与潜在交车卡点 |
| 锁车超时风险 | `status = 'SALES_LOCKED'` 且临近或超过 `lock_expire_at` 的台数 | 防止车源被无效长占 |
| 品牌授权覆盖与动销排行 | 结合 `sys_store_brand` 统计门店各授权品牌的在库台数 vs 近 30/90 天销量（库销比） | 支撑集团调拨与采购补货决策 |

#### C. 客户与车籍分析（来源：`mst_customer`、`mst_customer_vehicle`、`sal_order`）

| 指标名称 | 计算口径 | 说明与边界 |
| --- | --- | --- |
| 新增建档客户数 | 筛选周期内 `mst_customer.created_at` 落入区间的客户数 | 租户内去重；销售顾问仅看本人关联订单的客户 |
| 成交客户数与人均客单价 | 周期内有交车记录的去重 `customer_id` 数；`交车成交总额 / 成交客户数` | 按门店 / 品牌 / 销售顾问 |
| 复购 / 多车保有率 | 同一 `customer_id` 在 `mst_customer_vehicle` 中拥有 `>=2` 台车的客户数占比 | 衡量集团老客复购与增购价值 |
| 客户车籍保有量 | `mst_customer_vehicle` 总量，按 `source_type`（`SELF_SOLD` 自售 vs `EXTERNAL` 外部收车）、`sold_store_id`、品牌与车型分布 | 集团共享视角下反映潜在售后基盘 |

#### D. 经营分析·售后维保与配件 FIFO 分析（Phase 3B-2，来源：`aft_work_order`、`aft_work_order_part`、`aft_work_order_reversal`、`aft_part_stock`、`aft_part_stock_txn`）
- **归属时间口径**：默认按结算/离厂确认口径（以 `closed_at`，空则回退 `settled_at` 归属，状态为 `SETTLED`/`CLOSED`）。
- **核心指标**：进厂台次、工单净产值、单车产值、工时/配件收入占比、售后直接毛利（`receivable_total_cents - SUM(fifo_cost_total_cents)`）与配件毛利率、返修率（`orig_wo_id IS NOT NULL` 占比）、反结算次数与退补额、配件库存周转天数（DIO）、180 天呆滞件 SKU 数与成本占比、低安全库存预警数；支持下钻到工单、返修单、呆滞 SKU 与低库存 SKU。
- **权限边界**：销售顾问访问返回 `403`；无配件成本权限角色（如普通服务顾问）服务端裁剪 FIFO 成本、配件库存成本与毛利字段。

#### E. 经营分析·CRM 获客与全周期留存分析（Phase 3B-2，来源：`crm_channel`、`crm_campaign`、`crm_lead`、`crm_care_task`、`crm_service_appointment`、`mst_customer_vehicle`、`sal_delivery_record`、`fin_vehicle_cost_item`）
- **核心指标**：二级渠道/活动线索量、到店/成交转化漏斗、投放花费与并入交车单车毛利的真实渠道 ROI、关怀任务履约率/逾期率/预约到店转化率；自售车籍（`source_type = 'SELF_SOLD'`）留存三分法——本店维保留存（`last_service_store_id = sold_store_id`）、集团内跨店维保（`last_service_store_id <> sold_store_id`）、沉默/潜在流失车籍（交车满 180 天未进厂或超 365 天未进厂）；支持下钻到渠道线索、逾期关怀任务与跨店/沉默车籍明细。
- **权限边界**：销售顾问仅可见本人 `SELF` 线索漏斗，服务端隐藏投放花费、带毛利 ROI 与跨店留存大盘。

---

### 4.2 财务分析（Financial Analytics）

> 仅对集团管理层、门店总经理（本店摘要）、集团/门店财务开放，对销售顾问严格返回 `403`。

#### A. 双口径盈利与单车毛利分析（来源：`fin_vehicle_cost_item`、`sal_delivery_record`、`sal_order`、`sal_order_item`、`veh_vehicle_unit`）

1. **默认口径与切换规则**
   - 复用 [finance-and-reconciliation.md](finance-and-reconciliation.md) 定义：
     - **交车账期快照毛利（月度/账期报表默认）** = 交车收入 − `fin_vehicle_cost_item(accounting_period <= sal_delivery_record.accounting_period)` 净成本（`ADD - DEDUCT`）。保证已关账历史月毛利数字永不漂移。
     - **动态累计毛利（支持一键切换或并列对比）** = 当前收入 − 全部已入账 `fin_vehicle_cost_item` 净成本（含跨季 `OEM_REBATE` 主机厂返利与晚到成本）。
   - 看板同时展示**返利贡献额**（动态毛利 − 快照毛利），直观呈现主机厂返利对盈利的真实支撑度。

2. **核心指标**
   - **总毛利额与综合毛利率**（`总毛利 / 总交车收入`）、**单车平均毛利**；
   - **品牌 / 车系（SPU）/ 门店毛利排行**：识别高毛利与倒挂车型；
   - **负毛利 / 低毛利预警台数**：统计快照毛利 `< 0` 或毛利率低于租户配置红线（默认 `< 2%`）的交车清单，支持一键下钻到单车成本构成（裸车采购 `PURCHASE`、运费 `FREIGHT`、整备 `PDI_PREP`、精品成本 `ACCESSORY_COST`、返利 `OEM_REBATE`）；
   - **成本结构拆解**：各 `cost_type` 占总成本比例。

#### B. 现金流与收退款分析（来源：`fin_payment_txn`、`fin_payment_order`、`fin_refund_order`）

| 指标名称 | 计算口径 | 业务价值 |
| --- | --- | --- |
| 期间实收总额 / 实付总额 / 净现金流 | 基于不可变流水 `fin_payment_txn` 按 `accounting_period` 或 `occurred_at` 统计 `IN`、`OUT` 与 `IN - OUT` | 真实反映到账现金流，不受未复核单据污染 |
| 支付渠道分布 | 按 `pay_channel`（微信聚合、支付宝聚合、POS、银行转账、现金）汇总实收金额与占比 | 辅助核对通道费率与资金归集 |
| 线下转账待复核在途金额 | `fin_payment_order.status = 'PENDING_CASHIER_CONFIRM'` 的笔数与总金额，及超时未复核（>24h）预警 | 督促出纳及时核对网银，消除交车卡点 |
| 退款总额、退款率与违约金留存 | `fin_refund_order(status = 'SUCCESS')` 的 `refund_cents`、`penalty_cents` 及占同期实收比 | 监控退订异常与客诉风险 |

#### C. 应收账龄与 `SPECIAL_DELIVERY` 特批放车风控（来源：`fin_receivable`、`sal_delivery_record`、`apr_instance`、`veh_vehicle_unit`）

| 指标名称 | 计算口径 | 风控意义 |
| --- | --- | --- |
| 应收未收总额与回款率 | `SUM(receivable_cents - received_cents)`（状态 `UNPAID / PARTIAL_PAID`）；按 `fee_category`（意向金/定金/首付/按揭尾款/尾款）拆解 | 掌控在途欠款结构 |
| 应收账龄分布 | 按 `DATEDIFF(统计日, fin_receivable.created_at)` 分桶：`0-30 / 31-60 / 61-90 / 91-180 / 180天+` | 复用财务规格标准分桶，识别坏账风险 |
| **特批放车·尾款未结敞口** | `sal_delivery_record.delivery_approval_id IS NOT NULL` 且关联订单仍存在未结清 `fin_receivable` 的台数与未收总额（重点标识 `LOAN_BALANCE` 按揭尾款） | 严控“先放车后收款”资金风险 |
| **特批放车·合格证延期未交敞口** | `sal_delivery_record.certificate_handed_over = FALSE` 的已交车台数与最长延期天数 | 严控“先交车后补证”客诉与合规风险 |

#### D. 账期关账与开票合规监控（来源：`fin_accounting_period`、`fin_invoice_record`）

- **门店关账矩阵**：按月展示全集团各门店会计期间状态（`OPEN` / `CLOSED` / `REOPENED`），高亮超期未关账门店与历史反关账次数；
- **交车开票率**：已交车订单中存在 `fin_invoice_record(status = 'ISSUED', invoice_type = 'MOTOR_VEHICLE_UNIFIED')` 的占比，以及开票金额与税额汇总；
- **二期预留**：日终对账长短款差异率（待 `fin_reconciliation_diff` 落库）、售后工单 FIFO 毛利汇总、应付账龄（待 `fin_payable` 落库）。

#### E. 集团合并口径（内部往来抵消）
- 当集团管理层或集团财务切换到**「集团合并视角」**时，系统自动过滤/抵消内部调拨产生的往来与加价（当前按 `fin_receivable.biz_type = 'TRANSFER'` 识别，后续兼容 `payer_type = 'INTERNAL_STORE'`），并在卡片角标标明「已抵消内部往来」；切换到**「单店考核视角」**时按单店独立核算口径展示。

---

### 4.3 通用筛选、下钻、导出审计与 AI 只读契约

1. **全局筛选器**：时间范围（本月、上月、近 7/30/90 天、本季、本年、自定义区间或指定会计账期 `YYYY-MM`）、门店（受数据权限约束，多选/集团合并）、品牌 → 车系（SPU）→ 车型（SKU）三级联查。
2. **图表下钻明细**：所有核心汇总卡片与图表柱/折线节点支持点击下钻，打开对应明细抽屉/列表（例如：点击「>90天红警库存」下钻到 VIN 列表；点击「负毛利车辆」下钻到单车成本明细；点击「特批放车敞口」下钻到交车记录与未结应收）。下钻结果**强制复用同一权限与字段裁剪规则**。
3. **CSV / Excel 导出与敏感审计**：
   - 支持按当前筛选条件导出汇总表与明细表；金额统一以元为单位保留两位小数（底层按分精确换算，禁止浮点误差）。
   - 单次导出设行数上限（默认 50,000 行，超限提示缩小筛选范围）。
   - 每次导出强制写入 `sys_audit_log`（`category = SENSITIVE_READ`），记录操作人、租户、门店范围、报表编码、筛选条件摘要与导出行数。
4. **AI Agent 只读语义契约（ADR-007 对齐）**：
   - 所有分析指标统一通过结构化只读查询契约暴露（显式声明 `metricCode`、`timeCaliber`、`marginCaliber`、`scope`），不允许 AI 或外部调用方传入原始 SQL；
   - AI Agent 委托调用时沿用 `TenantContext`（`actor_type = AGENT` + `delegated_by_user_id`），受委托人同等角色与字段级权限约束，并全量记入审计日志。

---

## 5. 异常场景与边界处理

- **跨期返利补录**：如 `2026-03` 交车的车辆在 `2026-06` 录得返利，`2026-03` 的交车账期快照毛利保持不变；`2026-06` 及其后的动态累计毛利自动反映该返利，并触发相关门店/账期汇总表增量重算。
- **已关账期间反关账调整**：某门店历史月执行 `REOPENED` 并调整单车成本或流水后，汇总任务必须感知该「门店 + 账期」变更并重算对应汇总记录，确保看板与明细账本 100% 一致。
- **空数据与分母为零**：无交车或无营收周期时，转化率、毛利率、周转天数、客单价返回 `null`（前端显示 `-`），禁止出现 `NaN`、`Infinity` 或除以零异常。
- **销售顾问越权直调接口**：销售顾问直接请求库存总盘或财务分析 API（或篡改请求参数中的 `storeId` / `salesConsultantId`），服务端忽略前端传入的越权范围并直接返回 `403 Forbidden` 或强制收窄至 `SELF`。
- **大跨度查询与导出保护**：实时明细/趋势查询限制单次最大时间跨度（如实时明细 <= 12 个月，汇总趋势 <= 36 个月），并发导出按租户/用户限流，防止拖垮 OLTP 主库。

---

## 6. 验收标准（Given / When / Then）

### AC-1：销售顾问在经营分析中的 `SELF` 隔离与财务/库存隐藏
- **Given** 门店 A 存在销售顾问 `sales-a1`（2 笔订单）与 `sales-a2`（3 笔订单），门店在库整车 10 台。
- **When** `sales-a1` 打开经营分析，并尝试直接请求库存分析接口与财务分析接口。
- **Then** 经营分析订单与客户指标仅统计 `sales-a1` 本人的 2 笔订单及关联客户；库存分析与财务分析入口不展示，直调其 API 返回 `403`；任何返回体均不包含 `purchase_price_cents` 与毛利字段。

### AC-2：经营分析默认交车口径与下单口径切换一致
- **Given** 门店 A 在 `2026-11` 新建订单 5 笔（其中 3 笔在 `2026-11` 交车、2 笔在 `2026-12` 交车），`2026-12` 新建订单 4 笔（均未交车）。
- **When** 门店总经理查询 `2026-12` 经营分析，先看默认口径，再切换下单口径。
- **Then** 默认交车确认口径显示 `2026-12` 销量为 2 台；切换下单口径显示新增订单为 4 笔，两套口径互不污染且与明细下钻行数完全一致。

### AC-3：财务分析双口径毛利与跨期返利不漂移
- **Given** 车辆 VIN-1 于 `2026-03` 交车，收入 200,000 元、当期成本 180,000 元；`2026-06` 入账主机厂返利 5,000 元（`accounting_period = 2026-06`）。
- **When** 财务查看 `2026-03` 财务分析默认视图，随后切换至动态累计毛利视图。
- **Then** 默认交车账期快照毛利显示 20,000 元（与已关账 `2026-03` 历史报表一致）；切换动态累计毛利后显示 25,000 元，返利贡献额显示 5,000 元。

### AC-4：特批放车（`SPECIAL_DELIVERY`）风控敞口准确归集与下钻
- **Given** 门店 A 有 1 台经 `SPECIAL_DELIVERY` 放车的订单：按揭尾款 100,000 元尚未回款，且 `certificate_handed_over = FALSE`。
- **When** 集团财务打开财务分析风控卡片并点击下钻。
- **Then** 卡片准确展示「特批尾款未结：1 台 / 100,000.00 元」与「合格证延期未交：1 台」，下钻列表可直接定位该订单、VIN 与审批实例 ID；当尾款结清且合格证移交回填后，敞口自动归零。

### AC-5：集团合并口径自动抵消内部往来
- **Given** 门店 A 向门店 B 调拨整车产生 `180,000` 元内部往来应收（`biz_type = TRANSFER`），同期门店 A 对外销售交车 1 台收入 `220,000` 元。
- **When** 集团财务分别在「单店视角（门店 A）」与「集团合并视角」查看财务分析。
- **Then** 单店视角保留门店 A 内部往来考核记录；集团合并视角自动抵消该 `180,000` 元内部往来，集团合并收入仅计 `220,000` 元。

### AC-6：图表下钻与导出敏感审计留痕
- **Given** 集团财务在财务分析中筛选 `2026-12` 并点击「负毛利车辆」下钻后导出 CSV（共 12 行）。
- **When** 导出完成。
- **Then** 导出文件内容与页面金额（分转元两位小数）完全一致，且 `sys_audit_log` 自动新增一条 `SENSITIVE_READ` 审计记录，包含导出人、租户、门店范围、报表编码、筛选条件与行数 `12`。

---

## 7. 成功指标与开放问题

### 成功指标
- 经营分析默认交车口径成交额与财务分析当期交车收入核对误差 = `0`（精确到分）。
- 财务已关账历史月快照毛利与金蝶/用友导出底稿核对误差 = `0`。
- 核心看板首屏 P95 响应时间 `< 800 ms`（在 100 门店、单租户百万级流水规模下）。
- 越权访问与底价/毛利字段泄露漏洞数 = `0`。

### 已确认决策（2026-12-20 评审定稿）
- [x] **客户类型分类**：一期不改 `mst_customer` 增加 `customer_type`，聚焦自售/外部来源与复购/多车保有率；后续需要 B2B/B2C 分群时再扩展。
- [x] **库龄与低毛利默认阈值**：整车库龄默认 `60 天黄警 / 90 天红警`，低毛利预警默认 `< 2%`（`< 0` 标负毛利）。
- [x] **销售顾问导出权限**：默认禁止销售顾问导出（服务端返回 `403`），仅门店总经理、财务与集团管理员可导出并强制写入 `SENSITIVE_READ` 审计。
- [x] **导出格式**：一期提供 UTF-8 BOM CSV 流式导出（Excel 直接打开无乱码、上限 50,000 行），避免引入重型 POI 依赖。
