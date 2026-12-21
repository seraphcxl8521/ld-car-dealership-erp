# 采购与验收入库流程产品规格（Procurement & Inbound）

- 状态：Approved
- 最近更新：2026-12-18
- 关联文档：[产品规格索引](index.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-003 数据库模型](../design-docs/003-core-database-model.md)、[ADR-004 审计追溯](../design-docs/004-audit-trail-and-traceability.md)、[新车销售规格](vehicle-sales-flow.md)、[售后与配件 FIFO 规格](aftersales-workorder-and-parts-fifo.md)

---

## 1. 背景、问题与目标用户

4S 店的采购入库分为**整车（一车一档 VIN 重资产）**与**配件（多 SKU、FIFO 批次成本）**两条核心供应链，常见问题包括：
- 门店自采与集团集采边界不清，应付账款归属混乱；
- 主机厂板车到店验车缺少移动拍照留证，运输质损车被销售误锁卖给客户；
- 新车合格证押在库融银行，交车当天才发现没赎证导致客户无法上牌；
- 配件分批到货、含税/未税成本与运费混算，导致 FIFO 成本和单店毛利失真；采购退货无批次追溯。

**目标用户**：门店采购员/集团集采专员、整车库管、配件库管、门店总经理/集团审批人、门店财务。

---

## 2. 目标与非目标

### Goals
1. 同时支持**门店独立采购**与**集团集采代采**（直发门店仓或先入集团总仓再调拨）。
2. 打通整车“采购审批 → 发运在途 VIN 导入 → 移动端扫码验车拍照 → 正常/质损隔离入库 → 合格证质押/赎回追踪 → 成本归集与应付挂账”闭环。
3. 打通配件“采购/急采审批 → 分批到货验收 → 不含税单价（含运费分摊）建 FIFO 批次 → 应付挂账 → 按原批次采购退货冲减”闭环。

> **一期已实现范围**：配件门店自采/集团集采下单、`PART_PURCHASE` 审批、分批收货、运费分摊与 FIFO 批次、供应商应付、对公付款登记、原批次采购退货冲减应付；整车采购审批、质损隔离、跨店调拨与基础入库（不含在途 VIN 清单/移动端验车拍照）。
> **二期规划（尚未实现）**：整车集团集采在途 VIN 导入与移动端扫码验车拍照、合格证质押到期提醒与赎证登记、自动生成补货建议/EDI 对接。

### Non-goals（一期不做）
- 主机厂 DMS 采购配额自动拉单与 EDI 自动发运对接（一期支持 Excel/扫码批量导入发运 VIN）。
- 完整银行库融授信额度与承兑汇票计息系统（一期管理合格证质押状态、质押银行、到期提醒与赎证登记）。

---

## 3. 前置条件

- 已维护供应商档案（`mst_supplier`，含主机厂、配件供应商）、品牌（`mst_brand`）、整车目录（`mst_vehicle_spu` / `mst_vehicle_sku`）、配件目录（`mst_part_spu` / `mst_part_sku`）、门店授权品牌（`sys_store_brand`）及门店/集团仓库（`mst_warehouse`）。
- 大额采购审批规则已在 `apr_rule` 配置生效。
- 移动端 VIN/行驶证 OCR 与阿里云 OSS 私有桶直传已配置就绪。

---

## 4. 主流程与状态机

### 4.1 整车采购与验收入库状态流转

```mermaid
stateDiagram-v2
    [*] --> DRAFT : 门店/集团建整车采购单
    DRAFT --> PENDING_APPROVAL : 触发采购金额审批
    DRAFT --> APPROVED : 免审批直通
    PENDING_APPROVAL --> DRAFT : 驳回修改
    PENDING_APPROVAL --> APPROVED : 审批通过
    APPROVED --> PARTIAL_RECEIVED : 导入在途VIN(IN_TRANSIT) / 首批验车入库
    PARTIAL_RECEIVED --> COMPLETED : 全部数量验收完成
    DRAFT --> CANCELLED : 未发运作废
```

单台商品车入库验车分支：
- `IN_TRANSIT（在途）` → 板车到店移动端扫 VIN 验车拍照：
  - **无损验收** → `IN_STOCK`（`damage_status = NONE`），开始算库龄，归集采购成本；
  - **运输质损** → `IN_STOCK` + **`damage_status = DAMAGED_LOCKED`**（强制隔离禁止销售锁车，转索赔与售后整备修复后置为 `REPAIRED` 解除锁定）；
  - **严重质损拒收** → 退回主机厂，不计入在库可用车，记录拒收日志与照片。

### 4.2 配件采购与 FIFO 分批入库流转
- 采购单（`aft_part_purchase_order`）支持常规补货与售后缺件急采两种来源，审批通过后允许**多次分批收货验收**；
- 每次收货按实收数量创建独立 FIFO 批次（`aft_part_stock_batch`），汇总更新 `aft_part_stock`，写入不可变 `PURCHASE_IN` 流水，并按本次实收含税总额生成对应供应商应付 `fin_payable`。

---

## 5. 核心业务规则

### 5.1 门店独立采购与集团集采模式
1. **门店自采（`purchase_scope = STORE`）**：由门店发起，按采购金额触发门店/集团审批，入库至本店仓库，供应商应付 `fin_payable` 归属本店独立核算。
2. **集团集采（`purchase_scope = GROUP_CENTRAL`）**：由集团总部统一下单，支持两种收货路径：
   - **直发门店**：采购单指定 `target_store_id`，货到后由目标门店库管直接验收入库，应付按集团财务口径挂在集采主体或目标门店；
   - **入总仓再调拨**：先入集团总仓，再通过跨门店调拨单（`veh_transfer_order` / `aft_part_transfer_order`）下发各门店。
3. **门店品牌授权校验**：新建采购单及验收入库前，校验所购整车 SKU 或配件 SKU 所属品牌在门店 `sys_store_brand` 中为 `ACTIVE`；未授权直接拒绝，集采直发或特殊跨品牌调拨走显式审批豁免，存量库存与历史单据不追溯。
4. **跨店数据权限与写边界**：整车/配件采购单按 `store_id` 与 `target_store_id` 放行，采购明细通过父单据 `EXISTS` 继承可见性，不改明细表结构；发起方负责审批/取消，目标门店负责确认收货。数据权限只负责“可见”，不替代业务状态机与角色权限对写动作的约束。

### 5.2 整车在途预配、验车拍照与质损隔离（二期规划）
- 采购审批通过后，支持批量导入或手动录入主机厂发运 VIN 清单，生成状态为 `IN_TRANSIT` 的整车记录；销售期货订单（`PRE_ORDER`）可对在途 VIN 执行**预配车**。
- 板车到店后，库管在移动端扫描车架号条码（或 OCR 识别铭牌），拍摄外观/内饰/里程表/随车资料照片（OSS 直传私有桶）并录入库位完成入库：
  - 入库瞬间写入 `veh_vehicle_txn(INBOUND)`、记录 `inbound_at`（库龄起算点），并将裸车采购价与单车运费写入 `fin_vehicle_cost_item(PURCHASE / FREIGHT)`，同时按单车采购价挂接供应商应付 `fin_payable`。
  - 若验车勾选**运输质损**，必须上传质损部位照片并填写质损说明，车辆进入 `damage_status = DAMAGED_LOCKED`，**系统拦截所有销售锁车与调拨操作**；待运输索赔登记并由售后整备完工后，经库管/售后经理确认解除锁定（`damage_status = REPAIRED`）方可释放销售。

### 5.3 整车合格证与库融质押追踪
- `veh_vehicle_unit` 维护合格证号 `certificate_no`、合格证状态 `cert_status`（`NOT_ARRIVED` 未到 / `IN_STORE` 在店 / `PLEDGED` 银行质押 / `REDEEMED` 已赎回 / `HANDED_OVER` 已交车主）、质押金融机构 `pledge_bank` 与到期日 `pledge_due_date`。
- **与销售交车联动**：
  - 车辆已入库但合格证处于 `PLEDGED`（银行质押中）时，**允许销售正常锁车、签约与收定金**；
  - 财务/库管完成银行还款赎证后，在系统登记状态变更为 `REDEEMED`（记强审计）；
  - 交车放行（`DeliverVehicle`）时系统校验 `cert_status IN (IN_STORE, REDEEMED)`；若仍为 `PLEDGED` / `NOT_ARRIVED`，仅允许“店长 + 财务”通过 `apr_rule.biz_type = SPECIAL_DELIVERY`（`apr_instance.summary_json.exception_types` 记录 `CERT_DEFERRED`）特批“先交车后补证”；
  - 先交车后补证时，交车记录保持真实 `cert_status`（`PLEDGED` / `NOT_ARRIVED`）且 `sal_delivery_record.certificate_handed_over = false`；后续完成赎证/补证后先将 `cert_status` 更新为 `REDEEMED`，实际移交合格证后更新为 `HANDED_OVER` 并回填 `certificate_handed_over = true`，全程写 `sys_audit_log`。

### 5.4 配件分批验收、不含税 FIFO 成本与采购退货
1. **分批到货验收**：采购单明细 `aft_part_purchase_order_item` 记录订购量 `qty`、累计已收 `received_qty`、含税单价 `tax_included_price_cents`、税率 `tax_rate` 与不含税单价 `tax_excluded_price_cents`；每次收货校验 `received_qty + this_qty <= qty`（不允许超额无单入库）。
2. **FIFO 批次入库成本口径**：
   - 每次验收生成独立 `aft_part_stock_batch`（带 `received_at` 时间戳），其 `unit_cost_cents` 按**不含税采购单价 + 可选运费按金额/数量分摊额**精确计算落库（单位：分），确保一般纳税人 4S 店售后毛利核算口径统一；
   - 供应商应付 `fin_payable` 按**实收含税总金额 + 应付运费**生成，满足财务真实付款与进项发票核对需求。
3. **按批次采购退货**：
   - 验收入库后发现错件/次品退回供应商时，必须指定原入库批次 `batch_id`，且退货数量不得超过该批次当前 `remaining_qty`（已被工单领走的配件不可直接退给供应商，须先工单退料回库）。
   - 退货在同一事务内扣减 `aft_part_stock_batch.remaining_qty` 与 `aft_part_stock.available_qty`，写入不可变 `aft_part_stock_txn(PURCHASE_RETURN)`，并同步冲减未付 `fin_payable`（或生成红字应付冲抵下期货款），全量写入 `sys_audit_log`。

---

## 6. 异常场景与边界处理

- **重复录入相同 VIN**：`veh_vehicle_unit` 存在租户级唯一索引 `UK(tenant_id, vin, delete_token)`，重复导入/扫码直接拦截并提示该 VIN 当前所在门店与状态。
- **配件入库并发更新总库存**：按 `lock:part:{tenant_id}:{store_id}:{warehouse_id}:{part_sku_id}` 加锁并校验 `aft_part_stock.version`，保证高并发入库与领料同时发生时汇总余额与批次余额总和严格相等。
- **质损车被预配的期货订单**：若某在途 VIN 已被期货订单预配，到店验车发现质损锁定时，系统自动通知对应销售顾问改配其他 VIN 或与客户沟通延迟交车。
- **库融质押临期预警**：每日定时任务扫描 `cert_status = PLEDGED` 且距 `pledge_due_date <= 7天` 的车辆，向门店财务推送赎证到期提醒。

---

## 7. 验收标准（Given / When / Then）

### AC-1：整车在途导入与移动端验车无损入库
- **Given** 审批通过的整车采购单 PO-001（2 台车，采购价 180,000 元/台），导入发运清单生成 2 条 `IN_TRANSIT` 记录。
- **When** 库管在移动端扫码验收 VIN-A，上传 4 张 OSS 直传验车照并指定库位 A-01。
- **Then** VIN-A 变为 `IN_STOCK`、`inbound_at` 记录当前时间，`fin_vehicle_cost_item` 新增 180,000 元采购成本，`fin_payable` 生成对应应付，PO-001 变为 `PARTIAL_RECEIVED`。

### AC-2：运输质损车强制隔离禁止销售锁车
- **Given** 板车到店验车时，库管发现 VIN-B 左侧车门运输刮伤，勾选“质损入库”并上传照片。
- **When** 销售顾问尝试创建现车销售订单锁定 VIN-B。
- **Then** 系统明确拦截并提示“该车存在运输质损隔离，暂不可锁定销售”；待整备完工解除质损锁定（`REPAIRED`）后，销售顾问可正常锁车。

### AC-3：合格证银行质押状态下的销售与交车卡控
- **Given** 在库现车 VIN-C 的 `cert_status = PLEDGED`（质押于某银行）。
- **When** 场景 A：销售顾问锁车签约收定金；场景 B：全款结清且 PDI 合格后直接点击确认交车（未赎证、未特批）。
- **Then** 场景 A 正常通过；场景 B 被系统拦截并提示“合格证尚在银行质押，请先登记赎证或发起特批放车”；经店长 + 财务以 `SPECIAL_DELIVERY`（`exception_types = [CERT_DEFERRED]`）特批后可先交车，但真实 `cert_status` 仍保持 `PLEDGED`、`certificate_handed_over = false`；后续财务补证登记 `REDEEMED` 并实际移交后更新为 `HANDED_OVER`、回填 `certificate_handed_over = true`，全程留审计。

### AC-4：配件分批到货验收与不含税 FIFO 批次入账
- **Given** 配件采购单订购机油 100 桶，含税单价 113 元（税率 13%，不含税单价 100 元），运费 200 元。
- **When** 首批到货 60 桶并验收（按数量分摊运费 120 元，即 2 元/桶）。
- **Then** 生成 1 条 `aft_part_stock_batch`（`remaining_qty = 60`、`unit_cost_cents = 10200` 分即 102 元），`aft_part_stock` 增加 60 桶，`fin_payable` 按含税实收生成 `60 * 113 + 120 = 6,900` 元应付，采购单状态为 `PARTIAL_RECEIVED`。

### AC-5：配件按原批次采购退货与超量拦截
- **Given** AC-4 入库的批次 B1（剩余 60 桶）已被售后工单领走 45 桶，当前 `remaining_qty = 15`。
- **When** 库管尝试对批次 B1 发起退货 20 桶 vs 退货 10 桶。
- **Then** 退货 20 桶被系统拦截（超过批次剩余量 15）；退货 10 桶成功，B1 剩余量减为 5 桶，写入不可变 `PURCHASE_RETURN` 流水并同步冲减供应商应付。

### AC-6：集采直发采购单的双店可见与收货边界
- **Given** 集团总部门店 A 发起集采采购单 PO-1 直发目标门店 B（含 1 条明细）；门店 C 与 PO-1 无关。
- **When** 门店 B 库管查询 PO-1 及明细并尝试取消 PO-1；门店 A 采购员尝试替门店 B 确认收货；门店 C 用户查询 PO-1。
- **Then** 门店 B 可见 PO-1 及明细并仅能确认收货，取消被拒绝；门店 A 可审批/取消采购单，但不能代为确认收货；门店 C 查询 PO-1 及明细均不可见。

---

## 8. 成功指标与开放问题

- **业务指标**：整车账实相符率 100%；质损车误锁事故数 = 0；配件入库批次与总库存余额差异 = 0；合格证未赎证误放车数 = 0。
- **待确认细节（不阻塞一期开发）**：
  - [ ] 集团集采直发门店时，默认应付账款挂在集团总部还是直接挂在目标门店（建议做成采购单可选项 `settlement_owner = GROUP / TARGET_STORE`）。
  - [ ] 运费分摊规则默认按金额比例还是按数量比例分摊（支持入库验收时手动选择或调整分摊额）。
