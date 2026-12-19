CREATE TABLE aft_part_transfer_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起门店ID',
    transfer_order_id BIGINT NOT NULL COMMENT '调拨单ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    qty INT NOT NULL COMMENT '申请调拨数量',
    shipped_qty INT NOT NULL DEFAULT 0 COMMENT '已发货数量',
    received_qty INT NOT NULL DEFAULT 0 COMMENT '已收货数量',
    unit_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '调出批次单位成本（分）',
    total_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '调拨总成本（分）',
    from_batch_id BIGINT COMMENT '调出源批次ID',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件调拨单明细表';

CREATE INDEX idx_aft_part_transfer_item_order ON aft_part_transfer_order_item (tenant_id, transfer_order_id);

CREATE TABLE aft_work_order_reversal (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    wo_id BIGINT NOT NULL COMMENT '工单ID',
    approval_instance_id BIGINT COMMENT '反结算审批实例ID',
    reason VARCHAR(512) COMMENT '反结算原因',
    status VARCHAR(32) NOT NULL COMMENT '反结算状态（PENDING-待审批/APPROVED-已批准/REJECTED-已驳回/CANCELLED-已取消/COMPLETED-已完成）',
    original_receivable_cents BIGINT NOT NULL DEFAULT 0 COMMENT '原应收总额（分）',
    new_receivable_cents BIGINT NOT NULL DEFAULT 0 COMMENT '重结后应收总额（分）',
    refund_cents BIGINT NOT NULL DEFAULT 0 COMMENT '应退客户金额（分）',
    supplement_cents BIGINT NOT NULL DEFAULT 0 COMMENT '应补收金额（分）',
    invoice_red_flush_note VARCHAR(512) COMMENT '发票红冲/作废凭证说明',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    completed_at TIMESTAMP COMMENT '完成时间'
) COMMENT='售后工单反结算记录表';

CREATE INDEX idx_aft_wo_reversal_wo ON aft_work_order_reversal (tenant_id, wo_id, created_at);
