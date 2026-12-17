# 04. 售后维保工单与配件 FIFO 流程图

> 对应权威文档：[aftersales-workorder-and-parts-fifo.md](../../product-specs/aftersales-workorder-and-parts-fifo.md)、[catalog-and-inventory.md](../../product-specs/catalog-and-inventory.md)

## 1. 售后接车、全量电子签章、增项确认与多付费方结算流程

```mermaid
flowchart TD
    In(["车主到店: 预约带入 / 散客移动端 OCR 扫行驶证"]) --> Rec["环检拍照直传私有 OSS\n自动建档集团车籍 mst_customer_vehicle"]
    Rec --> WO["开立维保工单 aft_work_order\n(支持保养套餐 BOM 展开)"]
    WO --> ESign{"外部客户工单\n全量强制电子签章?"}
    ESign -- "未签" --> BlockStart["拦截派工与库房领料"]
    ESign -- "已签《维保委托书》\n转存私有 OSS" --> Dispatch["派工 DISPATCHED -> 施工 IN_REPAIR"]

    Dispatch --> AddCheck{"拆检发现新故障\n需要增项?"}
    AddCheck -- "是" --> AddQuote["提交增项明细\nis_addendum = true"]
    AddQuote --> CustConfirm{"客户线上确认 /\n补签电子补充委托书?"}
    CustConfirm -- "未确认" --> BlockAdd["禁止对该增项配件发料"]
    CustConfirm -- "已确认" --> PartIssue["配件 FIFO 领料施工"]
    AddCheck -- "否" --> PartIssue

    PartIssue --> QC["全部项目完工 -> 质检 QC_PASSED\n(质检员与主修技师分离)"]
    QC --> SplitAR["按明细 (payer_type, payer_id) 自动拆单生成应收:\n1. CUSTOMER 客户自费\n2. INSURANCE 保险理赔\n3. OEM_WARRANTY 厂家索赔\n4. STORE_INTERNAL 店内赠送/返修"]
    SplitAR --> DiscCheck{"存在手工折让/免单?"}
    DiscCheck -- "是" --> DiscApr["售后经理审批 apr_instance"]
    DiscApr --> GateCheck
    DiscCheck -- "否" --> GateCheck{"离厂放行校验:\n自费100%结清 +\n定损/索赔单已传OSS?"}
    GateCheck -- "未满足" --> WaitPay["拦截放车离厂"]
    GateCheck -- "通过" --> Close["工单 CLOSED 放车离厂\n保险/厂家应收保留 UNPAID 月结挂账"]
    Close --> Event["发布 WorkOrderClosedEvent\n更新最近服务门店/日均里程 + 3天回访与下次定保"]

    Close -. "结算算错账" .-> ReSettle["禁止直接修改!\n先红冲发票 + 售后经理/财务二级审批反结算"]
    Close -. "质保期复发返修" .-> Rework["新建返修单关联 orig_wo_id\n付费方 STORE_INTERNAL 计质量考核"]
```

## 2. 配件严格 FIFO 领料、缺件跨店调拨与退料回冲机制

```mermaid
flowchart LR
    Req["工单请求领料 qty"] --> Lock["Redis 分布式锁\nlock:part:tenant:store:wh:part"]
    Lock --> CheckQty{"aft_part_stock\navailable_qty >= qty?"}
    CheckQty -- "否 (严禁负库存)" --> Short["标记工单 is_waiting_parts = true\n查全集团库存(优先推荐呆滞件门店)"]
    Short --> Choice{"补货方式"}
    Choice -- "他店有货" --> Transfer["一键发起跨店调拨单\n调出按FIFO扣减 -> 调入按原成本建新批"]
    Choice -- "全集团无货" --> UrgentPO["一键转紧急采购单"]

    CheckQty -- "是" --> SelectBatch["按 received_at ASC, id ASC\nFOR UPDATE 逐批扣减\naft_part_stock_batch"]
    SelectBatch --> WriteTxn["每批写不可变 aft_part_stock_txn\n汇总精确成本回填\naft_work_order_part.fifo_cost_total_cents"]
    WriteTxn --> UpdateStock["乐观锁更新 aft_part_stock\n并刷新 last_outbound_at"]

    WriteTxn -. "完工前技师退料" .-> ReturnPart["关联原领料流水 batch_id\n按原批次单价倒序回补 remaining_qty\n写 WO_RETURN 流水 + 冲减工单成本"]
```
