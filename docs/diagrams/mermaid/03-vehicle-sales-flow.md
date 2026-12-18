# 03. 新车销售全流程跨角色泳道图

> 对应权威文档：[vehicle-sales-flow.md](../../product-specs/vehicle-sales-flow.md)、[ADR-005](../../design-docs/005-crm-acquisition-and-lifecycle-care.md)

## 1. 端到端新车销售、PDI 联动、交车守卫与售后转档泳道图

```mermaid
sequenceDiagram
    autonumber
    participant SA as 销售顾问 (PC/移动)
    participant CRM as 用户运营 (erp-crm)
    participant SAL as 新车销售 & 审批
    participant VEH as 整车库存 (erp-vehicle)
    participant AFT as 售后车间 (PDI/精品)
    participant FIN as 财务与支付 (erp-finance)
    participant INT as 外部集成 (erp-integration)

    SA->>CRM: 录入渠道线索 crm_lead (二级渠道+活动, 集团撞单高亮)
    SA->>SAL: 创建销售订单 sal_order (现车 SPOT / 期货 PRE_ORDER + 套餐BOM展开)
    opt 现车下单防恶意占库
        SAL->>VEH: Redis锁 + 乐观锁暂锁 VIN (lock_expire_at = +24h)
        Note right of VEH: 超时24h未付定金自动解锁回 IN_STOCK
    end
    opt 展厅逼单先收意向金
        SA->>FIN: 发起可退意向金收款 (fee_category = INTENT)
        FIN-->>SAL: 线上回调 / 出纳复核确认到账
    end
    opt 低于门店底价政策
        SAL->>SAL: 触发特价审批 apr_instance
    end
    SAL->>INT: 发起电子购车合同签章 (ext_esign_contract)
    INT-->>SAL: 回调验签 + 领域事件通知签署状态, PDF 经 FileObjectFacade 归档 mst_file_object
    FIN->>SAL: 实收定金 (意向金自动转抵), 转为长期 SALES_LOCKED (清除超时)
    opt 期货订单车辆到店
        VEH-->>SAL: 整车入库/调拨到店后人工/自动配车锁定 VIN
    end
    SA->>AFT: 一键派发内部整备工单 (repair_type = PDI_INSTALL, 带精品明细)
    AFT->>VEH: PDI 质检通过回写 pdi_status = PASSED
    AFT->>FIN: 精品实际 FIFO 成本写入 fin_vehicle_cost_item
    SA->>FIN: 收取尾款 / 首付 (公户转账须出纳复核)
    alt 全款购车
        FIN-->>SAL: 校验订单下全部应收 100% PAID + PDI合格
    else 金融按揭购车
        SA->>SAL: 上传银行批复放款函 (OSS) + 发起 SPECIAL_DELIVERY(FINANCE_BALANCE) 特批
        Note right of FIN: 店长 + 财务双审批，贷款尾款保留 fin_receivable(UNPAID) 挂账追踪
    end
    opt 合格证未在店或未赎回
        SAL->>SAL: 仅允许 SPECIAL_DELIVERY(CERT_DEFERRED) 店长 + 财务双审批
    end
    SA->>SAL: 确认交车 (DeliverVehicle 守卫通过) 生成 sal_delivery_record(accounting_period)
    SAL->>VEH: 整车状态改为 DELIVERED + 写不可变流水
    opt 先交车后补证特批
        Note over SAL,VEH: 保留真实 cert_status (PLEDGED/NOT_ARRIVED), certificate_handed_over=false<br/>补证登记 REDEEMED, 实际移交后 HANDED_OVER 并回填 true + 审计
    end
    SAL->>CRM: 自动建集团车籍 mst_customer_vehicle + 双口径单车毛利 + 发布 VehicleDeliveredEvent
    CRM-->>CRM: 自动生成交车3/7天回访与首保/年检/周年提醒任务
```

## 2. 签约后变更与退订异常分支

```mermaid
flowchart LR
    Signed["已签约/已付定订单"] --> Branch{"异常场景"}
    Branch -- "改价 / 换VIN / 增减精品" --> ChgApr["发起变更审批\napr_instance"]
    ChgApr --> ReSign["发起电子补充协议\next_esign_contract (SUPPLEMENT)"]
    ReSign --> SwapVIN["同事务原子释放旧 VIN\n+ 加锁新 VIN + 重算应收"]
    SwapVIN --> Audit1["同步强审计 sys_audit_log\n(含字段级 Diff + VIN)"]

    Branch -- "申请退订" --> RefApr["发起退款审批\nfin_refund_order"]
    RefApr --> Penalty{"是否客户单方违约?"}
    Penalty -- "意向金/门店原因" --> FullRef["全额原路退回\npenalty_cents = 0"]
    Penalty -- "客户单方违约" --> DeductRef["扣除违约金 penalty_cents\n余款原路退回"]
    FullRef --> Unlock["订单 CANCELLED\n自动解锁 VIN + 作废未完工PDI"]
    DeductRef --> Unlock
```
