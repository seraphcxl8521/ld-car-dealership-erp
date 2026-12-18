# 02. 采购与验收入库流程图（整车 VIN + 配件 FIFO）

> 对应权威文档：[procurement-and-inbound.md](../../product-specs/procurement-and-inbound.md)、[catalog-and-inventory.md](../../product-specs/catalog-and-inventory.md)

## 1. 整车采购、在途验车、质损隔离与合格证质押流程

```mermaid
flowchart TD
    Start(["门店自采 / 集团集采建单\nveh_purchase_order"]) --> CheckApr{"是否触发\n金额审批?"}
    CheckApr -- "是" --> Apr["轻量多级审批\napr_instance"]
    Apr -- "驳回" --> Start
    Apr -- "通过" --> Approved["采购单已批准\nAPPROVED"]
    CheckApr -- "否" --> Approved

    Approved --> Transit["导入主机厂发运 VIN 清单\nveh_vehicle_unit = IN_TRANSIT\n(期货订单可预配车)"]
    Transit --> Arrive["板车到店: 库管移动端扫 VIN / OCR\n拍外观内饰照直传私有 OSS"]
    Arrive --> DamageCheck{"验车是否\n存在质损?"}

    DamageCheck -- "严重质损拒收" --> Reject["拒收退回主机厂\n留存照片与拒收流水"]
    DamageCheck -- "运输质损" --> DamageLock["质损入库 IN_STOCK\ndamage_status = DAMAGED_LOCKED\n(强制隔离禁销售锁车)"]
    DamageLock --> Repair["索赔登记 + 售后整备修复"]
    Repair --> Unlock["质检确认解除隔离\ndamage_status = REPAIRED"]

    DamageCheck -- "无损验收" --> NormalIn["正常入库 IN_STOCK\n记录库位与入库时间(算库龄)"]
    Unlock --> Available["可销售 / 可跨店调拨现车"]
    NormalIn --> Available

    NormalIn --> CostAP["同步落账:\n1. fin_vehicle_cost_item(PURCHASE/FREIGHT, biz_occurred_at, accounting_period)\n2. fin_payable 供应商应付\n3. veh_vehicle_txn(INBOUND)"]
    NormalIn --> CertCheck{"合格证是否\n银行库融质押?"}
    CertCheck -- "是" --> Pledge["cert_status = PLEDGED\n记录质押银行与到期日(7天预警)\n允许锁车签单, 交车前须赎证"]
    Pledge --> Redeem["财务还款登记赎证\ncert_status = REDEEMED"]
    CertCheck -- "否" --> InStoreCert["cert_status = IN_STORE"]
    Pledge -. "未赎证需先交车" .-> CertDefer["仅允许 SPECIAL_DELIVERY(CERT_DEFERRED)\n店长 + 财务双审批\n保留真实 cert_status, certificate_handed_over=false"]
```

## 2. 配件分批验收、不含税 FIFO 批次入账与采购退货流程

```mermaid
flowchart TD
    PStart(["常规补货 / 安全库存预警 / 售后缺件急采\naft_part_purchase_order"]) --> PApr["审批通过 APPROVED"]
    PApr --> BatchRecv["分批到货验收\n校验 received_qty + this_qty <= qty"]
    BatchRecv --> CalcCost["计算不含税批次单价(分)\nunit_cost_cents = 不含税进价 + 运费分摊"]
    CalcCost --> CreateBatch["创建独立 FIFO 批次\naft_part_stock_batch (received_at)\n+ 乐观锁更新 aft_part_stock\n+ 写入不可变 PURCHASE_IN 流水"]
    CreateBatch --> GenAP["按实收含税总额 + 运费\n生成供应商应付 fin_payable"]
    GenAP --> DoneCheck{"是否全部\n到齐?"}
    DoneCheck -- "否" --> Partial["PARTIAL_RECEIVED\n等待下批到货"]
    Partial --> BatchRecv
    DoneCheck -- "是" --> Done["COMPLETED"]

    CreateBatch -. "验货发现错件/次品" .-> ReturnReq["发起采购退货\n必须指定原入库 batch_id"]
    ReturnReq --> RetCheck{"退货量 <=\n批次 remaining_qty?"}
    RetCheck -- "否(已被工单领走)" --> BlockRet["拦截退货\n须先完成工单退料回库"]
    RetCheck -- "是" --> DoRet["扣减原批次 remaining_qty 与总库存\n写不可变 PURCHASE_RETURN 流水\n+ 冲减/生成红字应付 fin_payable"]
```
