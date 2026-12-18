# 05. 业务财务、支付对账与月结锁账流程图

> 对应权威文档：[finance-and-reconciliation.md](../../product-specs/finance-and-reconciliation.md)、[ADR-002](../../design-docs/002-external-integrations-and-outbox.md)

## 1. 多渠道收付款、线下转账双步确认与跨店内部抵消流程

```mermaid
flowchart TD
    AR["应收单 fin_receivable\n(支持单笔应收多笔组合收款)"] --> PayType{"支付方式"}
    PayType -- "聚合微信 / 支付宝 / POS" --> OnlinePay["生成商户支付单 fin_payment_order"]
    OnlinePay --> Callback["第三方异步回调\n验签 + ext_callback_log 全局幂等防重"]
    Callback --> BookIn["同事务入账:\n1. 写不可变资金流水 fin_payment_txn(IN, accounting_period)\n2. 累加 fin_receivable.received_cents\n3. 推进销售订单/工单状态"]

    PayType -- "公户银行转账 / 现金" --> OfflineCreate["顾问/收银员制单\nPENDING_CASHIER_CONFIRM\n上传回单至私有 OSS"]
    OfflineCreate --> CashierCheck{"门店出纳核对\n企业网银/现金?"}
    CashierCheck -- "不符驳回" --> RejectPay["REJECTED (不计入实收)"]
    CashierCheck -- "确认到账" --> BookIn

    Transfer["跨门店整车/配件调拨收货"] --> InternalARAP["自动生成内部往来:\n调出门店 fin_receivable(INTERNAL_STORE)\n调入门店 fin_payable"]
    InternalARAP --> SingleReport["单店经营报表: 计入内部往来与绩效"]
    InternalARAP --> GroupReport["集团合并报表: 自动抵消内部往来\n不虚增集团总收入与毛利"]
```

## 2. T-1 日终自动对账、长短款闭环与按门店按月锁账流程

```mermaid
flowchart TD
    Cron(["每日凌晨 T-1 定时任务"]) --> PullBill["按门店 + 支付通道拉取第三方账单\n(失败则 Outbox 退避重试/支持手工上传)"]
    PullBill --> Diff["逐笔比对本地 fin_payment_txn\n生成 fin_reconciliation_batch & diff"]
    Diff --> HasDiff{"是否存在\n对账差异?"}

    HasDiff -- "完全一致" --> Matched["MATCHED"]
    HasDiff -- "长款 CHANNEL_ONLY\n(通道有, 本地无)" --> FixLong["财务核对交易号\n一键补单入账 -> RESOLVED"]
    HasDiff -- "短款 / 金额不一致" --> FixShort["财务主管审批\n手工调账或挂争议申诉 -> RESOLVED\n(同步强审计)"]

    Matched --> MonthClose
    FixLong --> MonthClose
    FixShort --> MonthClose

    MonthClose{"次月初执行门店月结关账\nfin_accounting_period"} --> CheckOpen{"当月仍有 OPEN 差异\n或待复核转账单?"}
    CheckOpen -- "是" --> BlockClose["拦截关账并列出未清项"]
    CheckOpen -- "否" --> Closed["账期置为 CLOSED"]
    Closed --> Guard["@PeriodGuard 全局守卫\n受保护写 Action 传 (storeId, accountingPeriod)\n当前自然月首次写入幂等懒创建 OPEN\n历史/未来缺失、CLOSED、策略缺失 fail-closed"]
    Guard --> Export["一键导出金蝶/用友凭证底稿\n+ 交车账期快照/动态累计毛利/账龄表\n(写 SENSITIVE_READ 审计)"]
    Guard -. "确需调整历史账期 (按门店 + 账期授权)" .-> Reopen["集团财务主管审批反关账\nREOPENED 期间每笔写入仍写 sys_audit_log"]
    Reopen --> Reclose["调整完成后财务手动重新关账\n不自动关账"]
```
