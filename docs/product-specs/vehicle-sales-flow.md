# 新车销售全流程产品规格（Vehicle Sales Flow）

- 状态：Approved
- 最近更新：2026-12-18
- 关联文档：[产品规格索引](index.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-003 数据库模型](../design-docs/003-core-database-model.md)、[ADR-004 审计追溯](../design-docs/004-audit-trail-and-traceability.md)、[ADR-005 用户运营](../design-docs/005-crm-acquisition-and-lifecycle-care.md)

---

## 1. 背景、问题与目标用户

4S 店新车销售链条长、涉及资金大且跨部门协作密集（销售、库管、展厅经理、售后/精品、财务）。传统线下或弱管控流程常见痛点：
- 销售口头占车导致“虚假无车”或一车多卖；
- 展厅谈价先收意向金与法务签合同顺序冲突；
- 金融按揭尾款未到账时放车缺少规范特批与挂账追踪；
- 签约后换车、增减精品、退订违约金缺乏审计留痕；
- 精品加装成本与单车毛利脱节，交车后客户档案未无缝衔接售后维保。

**目标用户**：销售顾问、展厅经理/门店总经理、整车库管、服务顾问/PDI 质检、门店财务/出纳。

---

## 2. 目标与非目标

### Goals
1. 打通“线索转化 → 报价建单 → 特价审批 → 锁车/配车 → 电子签章 → 意向金/定金/尾款收款 → PDI与精品加装 → 财务/特批放车 → 交车转档与售后关怀”端到端闭环。
2. 支持现车下单与期货（无现车）下单双模式，杜绝一车多卖与恶意占库。
3. 严密管控签约后变更、换 VIN、退订扣违约金与按揭特批放车，全程留痕可追溯。
4. 交车写入交车账期、按双口径归集单车综合毛利、建档集团共享车籍并触发售后首保/回访任务。

### Non-goals（一期不做）
- 二手车置换评估与旧车收车入库（二期扩展）。
- 主机厂 DMS 实时配额自动下发与返利自动对账接口（一期返利手工录入冲减）。
- 银行/厂家金融线上直连进件审批（一期以线下批复 + 上传批复放款函为准）。

> **一期已实现范围**：现车/期货建单、锁车与超时释放、合同签署（Demo 签章）、全款/按揭应收、收款复核、PDI 状态校验、交车守卫与 `SPECIAL_DELIVERY` 特批、改价同步重算应收、交车转档、锁车超时事件清理订单关联 VIN。
> **二期规划（尚未实现）**：可退意向金自动转抵定金、附加项（精品/金融/保险等）独立开单与审批、PDI 自动派发内部整备工单与精品 FIFO 成本自动归集、二手车置换、DMS 返利自动对账。

---

## 3. 前置条件

- 租户与门店已初始化，具备有效的品牌、整车 SPU/SKU 主数据（`mst_brand` / `mst_vehicle_spu` / `mst_vehicle_sku`）、门店授权品牌（`sys_store_brand`）、门店仓库与角色权限配置。
- 电子签章、聚合支付/POS 与 OSS 私有桶已完成租户配置（`ext_tenant_config`）。
- 门店审批规则（特价审批、变更审批、放车特批、退款审批）已在 `apr_rule` 配置生效。

---

## 4. 主流程与状态机

```mermaid
stateDiagram-v2
    [*] --> DRAFT : 建单(现车/期货)
    DRAFT --> PENDING_APPROVAL : 触发特价/政策审批
    DRAFT --> SIGNED : 免审批且签完电子合同
    PENDING_APPROVAL --> DRAFT : 审批驳回
    PENDING_APPROVAL --> SIGNED : 审批通过且签完电子合同
    SIGNED --> DEPOSIT_PAID : 实收定金达标(含意向金转抵)
    DEPOSIT_PAID --> FULL_PAID : 应收100%结清
    DEPOSIT_PAID --> DELIVERY_APPROVED : 按揭首付结清+批复函+SPECIAL_DELIVERY(FINANCE_BALANCE)+PDI合格
    FULL_PAID --> DELIVERY_APPROVED : PDI合格+放车确认
    DELIVERY_APPROVED --> DELIVERED : DeliverVehicle 守卫通过(合格证/合同/资金) -> 自动转档/双口径毛利/关怀
    DRAFT --> CANCELLED : 未收款作废
    SIGNED --> REFUNDING : 申请退订(走退款审批)
    DEPOSIT_PAID --> REFUNDING : 申请退订(走退款审批)
    FULL_PAID --> REFUNDING : 申请退订(走退款审批)
    REFUNDING --> CANCELLED : 原路退款成功+解锁VIN
```

---

## 5. 核心业务规则

### 5.1 现车下单与期货（配额）下单双模式
1. **现车模式（`order_mode = SPOT`）**：
   - 顾问可从本店 `IN_STOCK` 车辆中选择具体 VIN 建单。
   - **防恶意占库**：未实收定金前，车辆仅进入短期暂锁（`SALES_LOCKED` + `lock_expire_at = now + 24h`，时长可按租户配置）；超时未付定金由定时任务自动解锁回 `IN_STOCK` 并写库存流水 `veh_vehicle_txn` 与通知顾问。
   - 实收正式定金后，清除 `lock_expire_at` 转为长期锁定。
2. **期货模式（`order_mode = PRE_ORDER`）**：
   - 门店暂无合适现车时，允许挂接 `vehicle_sku_id` + 目标内外饰颜色建单、审批、签电子合同并收定金（此时 `vehicle_unit_id` 为空）；外观/内饰颜色保留为订单与 VIN 属性，不进入 SKU 维度。
   - 待车辆采购入库或跨店调拨到达本店后，顾问/库管执行**配车锁 VIN**，进入后续 PDI 与交车流程。
3. **门店品牌授权校验**：无论现车还是期货下单，建单时必须校验所选 `vehicle_sku_id` 所属品牌在门店 `sys_store_brand` 中为 `ACTIVE`；未授权品牌禁止销售，历史单据与存量库存不追溯。

### 5.2 签约与收款顺序（意向金为二期规划）
- **正式定金**：原则上要求订单通过特价审批（如触发），且通用电子签章合同 `ext_esign_contract.sign_status = SIGNED`（由 `erp-integration` 承载与归档，销售域经 Facade / 领域事件读取签章状态，不直连其表）后收取。
- **可退意向金**：允许在 `DRAFT` / `PENDING_APPROVAL` 阶段先向客户收取一笔**可退意向金**（`fin_receivable.fee_category = INTENT`），避免展厅逼单卡壳；正式合同签署生效后，系统自动将意向金转为正式定金抵扣，减少客户二次操作。

### 5.3 精品加装与 PDI 交车前检测联动（二期规划）
- 订单已锁 VIN 且已收定金后，销售顾问可一键向售后派发**内部整备工单**（`aft_work_order.repair_type = PDI_INSTALL`，费用归属 `STORE_INTERNAL`），自动带出 `sal_order_item` 中全部 `ACCESSORY` 精品明细。
- 售后技师完成 PDI 检测并按 **FIFO 批次**领用精品施工、质检通过后：
  1. 自动回写 `veh_vehicle_unit.pdi_status = PASSED`；
  2. 自动将实际领用的精品 FIFO 成本与内部工时成本写入 `fin_vehicle_cost_item`（`cost_type = ACCESSORY_COST / PDI_PREP`），确保单车毛利真实准确。

### 5.4 交车放行守卫（`DeliverVehicle`）与特批
`DeliverVehicle` 是唯一服务端交车放行守卫。执行交车前，服务端必须同时校验以下条件：
1. 已绑定具体 VIN 且 `veh_vehicle_unit.pdi_status = PASSED`；
2. 主合同及最新补充协议均为 `SIGNED`（`ext_esign_contract`；签章状态是电签子状态，不替代销售订单状态）；
3. **资金条件二选一**：
   - **全款购车（`payment_method = FULL`）**：订单下全部 `fin_receivable` 为 `PAID`；
   - **金融按揭（`payment_method = FINANCE`）**：客户首付及杂费应收为 `PAID` + 已上传银行/厂家金融批复函（存私有 OSS）+ 已通过特批放车；贷款尾款应收单保持 `UNPAID` 挂账跟踪，直至银行放款到账核销；
4. 合格证 `veh_vehicle_unit.cert_status IN (IN_STORE, REDEEMED)`；否则仅允许“店长 + 财务”特批“先交车后补证”。

**统一例外审批（`SPECIAL_DELIVERY`）**：
- 按揭尾款未到账（`FINANCE_BALANCE`）与合格证先交车后补证（`CERT_DEFERRED`）统一走 `apr_rule.biz_type = SPECIAL_DELIVERY`，`apr_instance.summary_json.exception_types` 记录例外类型；
- 任一例外均须店长 + 财务双审批；一个审批实例可同时覆盖两类例外；
- `sal_delivery_record.delivery_approval_id` 引用该审批实例；不提供绕过守卫的裸跳过开关。

**先交车后补证**：
- 交车时保持 `veh_vehicle_unit.cert_status` 的真实值（`PLEDGED` / `NOT_ARRIVED`），并置 `sal_delivery_record.certificate_handed_over = false`；
- 后续完成赎证/补证后，先将 `cert_status` 更新为 `REDEEMED`，实际向客户移交合格证后更新为 `HANDED_OVER`，并回填 `certificate_handed_over = true`；
- 上述状态变更与交付回填全部写入 `sys_audit_log`，不新增字段。

### 5.5 签约后变更（换车/改价/增减精品）与退订规则
1. **签约后变更**：
   - 交车前如需改价、换车型、换 VIN 或增减大额精品，必须发起变更审批（`apr_instance`）。
   - 涉及合同总价或 VIN 变更时，审批通过后须经 `erp-integration` 发起**电子补充协议**（`ext_esign_contract.contract_type = SUPPLEMENT`）或作废重签；换 VIN 操作在同一本地事务内原子释放原 VIN（回 `IN_STOCK`）并加锁新 VIN（`SALES_LOCKED`），同步重算 `fin_receivable`。
2. **退订与违约金**：
   - 已收款订单退订必须走退款审批（`fin_refund_order`）。
   - 支持两类结算：
     - **全额原路退回**：适用于意向金未签正式合同，或门店原因无法交车；
     - **扣违约金后退余款**：适用于已签正式合同且客户单方违约，记录 `penalty_cents`（计入营业外收入台账），余款原路退回。
   - 退款成功后订单状态流转至 `CANCELLED`，自动解锁已绑定的 VIN（若已派发未完工的 PDI 内部工单同步作废/提示退料）。

### 5.6 交车完成后的自动联动
确认交车（生成 `sal_delivery_record`）在事务与事件链路中自动完成：
1. 写入 `sal_delivery_record.accounting_period`（交车时当前开放账期，格式 `YYYY-MM`；`delivered_at` 保留实际交车时间）；
2. `veh_vehicle_unit.status` → `DELIVERED`，写 `veh_vehicle_txn`；
3. 自动按 VIN 创建或更新集团共享客户车辆档案 `mst_customer_vehicle`（`source_type = SELF_SOLD`，绑定 `customer_id`、`vehicle_sku_id`、`sold_store_id`、`sold_order_id`、`delivered_at`）；
4. 按双口径产出单车综合毛利：交车账期快照毛利与动态累计毛利；交车后不直接修改原订单收入明细，后续调整通过新账期的红字/退款/补充单据体现；
5. 发布 `VehicleDeliveredEvent` → `erp-crm` 自动生成“交车 3/7 天回访”与首保/年检/交车周年关怀计划。

---

## 6. 异常场景与边界处理

- **高并发抢锁同一台 VIN**：Redis 锁 + 数据库乐观锁仅允许 1 名顾问锁车成功，其余请求返回明确提示“该车辆已被其他订单锁定”。
- **暂锁到期自动释放时恰好正在支付定金**：解锁定时任务更新时校验无进行中的支付单（`fin_payment_order.status = PAYING`）；若已发生支付回调成功，先核查车辆是否仍可锁，若已被他人锁走则触发财务异常工单与原路退款/换车提示。
- **电子签章回调延迟或重复**：由 `erp-integration` 以 `ext_callback_log` 幂等防重并维护 `ext_esign_contract` 签署状态、发布领域事件；支持顾问在界面手动“刷新签署状态”主动查单补齐。
- **支付回调延迟**：财务端支持主动向聚合支付通道查单补单，并由次日对账批任务兜底。
- **全流程审计**：改价、审批、换 VIN、特批放车、退订扣违约金均强制同步同事务写入 `sys_audit_log`（含 `vin` 与字段级 Diff）。

---

## 7. 验收标准（Given / When / Then）

### AC-1：现车下单 24 小时未付定自动解锁
- **Given** 门店 A 有一台状态为 `IN_STOCK` 的现车 VIN-001，销售顾问创建现车订单草稿并暂锁该车。
- **When** 24 小时内客户未支付定金，超时解锁任务执行。
- **Then** VIN-001 自动恢复为 `IN_STOCK`，`veh_vehicle_txn` 记录 `UNLOCK` 流水，订单 `vehicle_unit_id` 清空，其他销售顾问可正常锁定该车。

### AC-2：期货下单到车后配车锁 VIN
- **Given** 门店 A 无某配置现车，销售顾问创建 `PRE_ORDER` 期货订单、完成签约并实收定金 10,000 元。
- **When** 该配置车辆采购入库后，顾问为该订单配车锁定 VIN-002。
- **Then** VIN-002 状态变为长期 `SALES_LOCKED`（无过期时间），订单关联 VIN-002 并开放派发 PDI 工单入口。

### AC-3：意向金自动转抵正式定金
- **Given** 销售顾问在草稿阶段收取客户可退意向金 2,000 元，合同约定定金 10,000 元。
- **When** 订单通过特价审批并完成电子合同签署。
- **Then** 已收的 2,000 元意向金自动冲抵定金应收，客户仅需补缴剩余 8,000 元即可达到 `DEPOSIT_PAID`。

### AC-4：按揭购车首付结清 + 批复函特批放车
- **Given** 按揭订单车价 200,000 元（首付 60,000 元已结清，银行贷款 140,000 元待放款），PDI 内部工单已质检合格。
- **When** 顾问上传银行放款批复函并发起 `SPECIAL_DELIVERY` 特批（`exception_types = [FINANCE_BALANCE]`），店长与财务双审批通过后由 `DeliverVehicle` 确认交车。
- **Then** 订单进入 `DELIVERED`，VIN 自动转入 `mst_customer_vehicle`，银行贷款 140,000 元仍保留为 `fin_receivable(UNPAID)` 待后续到账核销；`sal_delivery_record.delivery_approval_id` 指向该审批实例，且 `sys_audit_log` 完整记录特批人与审批链路。

### AC-5：签约后换 VIN 与退订扣违约金
- **Given** 已签约付定 10,000 元且锁定 VIN-001 的订单。
- **When** 场景 A：发起换车审批改为 VIN-003 并签完电子补充协议；场景 B：客户单方违约退订，审批扣除违约金 2,000 元。
- **Then** 场景 A 中 VIN-001 恢复 `IN_STOCK`、VIN-003 变为 `SALES_LOCKED`，审计记录换车 Diff；场景 B 中原路退款 8,000 元、记录违约金 2,000 元，VIN-001 解锁恢复 `IN_STOCK`，订单变为 `CANCELLED`。

### AC-6：PDI 与精品加装成本自动归集单车毛利
- **Given** 已锁车付定订单包含 3,000 元贴膜精品，派发 `PDI_INSTALL` 内部工单。
- **When** 售后按 FIFO 领用贴膜（实际批次成本 850 元）并完工质检合格。
- **Then** 车辆 `pdi_status` 自动变为 `PASSED`，`fin_vehicle_cost_item` 新增 850 元精品成本记录，单车综合毛利实时扣除该 850 元。

### AC-7：先交车后补证特批与真实合格证状态回填
- **Given** 全款订单已结清、PDI 合格、主合同及最新补充协议均为 `SIGNED`，但 `veh_vehicle_unit.cert_status = PLEDGED`。
- **When** 门店总经理与财务以 `SPECIAL_DELIVERY`（`exception_types = [CERT_DEFERRED]`）双审批通过后执行 `DeliverVehicle`；随后完成赎证并实际向客户移交合格证。
- **Then** 交车成功且 `sal_delivery_record.certificate_handed_over = false`，`veh_vehicle_unit.cert_status` 保持 `PLEDGED`；补证后 `cert_status` 先更新为 `REDEEMED`、移交后更新为 `HANDED_OVER` 并回填 `certificate_handed_over = true`，全程写入 `sys_audit_log`。

---

## 8. 成功指标与开放问题

- **业务指标**：一车多卖事故数 = 0；暂锁占库平均时长下降；单车毛利自动核算覆盖率 100%；交车后 7 天内回访完成率 >= 95%。
- **待确认细节（不阻塞架构与一期开发）**：
  - [ ] 暂锁超时时间（默认 24 小时）是否需要区分热门车型（如 4 小时）与普通车型。
  - [ ] 电子补充协议的法务标准 PDF 模板字段清单（待法务提供）。
