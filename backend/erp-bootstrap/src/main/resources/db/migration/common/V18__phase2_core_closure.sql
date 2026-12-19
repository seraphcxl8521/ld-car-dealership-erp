CREATE TABLE veh_transfer_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起的调出门店ID',
    transfer_no VARCHAR(64) NOT NULL COMMENT '调拨单号',
    from_store_id BIGINT NOT NULL COMMENT '调出门店ID',
    to_store_id BIGINT NOT NULL COMMENT '调入门店ID',
    approval_instance_id BIGINT COMMENT '调拨审批实例ID',
    total_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '调拨成本总额（分）',
    status VARCHAR(32) NOT NULL COMMENT '调拨单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/SHIPPED-已发车/RECEIVED-已收车/CANCELLED-已取消）',
    shipped_at TIMESTAMP COMMENT '调出方发车时间',
    received_at TIMESTAMP COMMENT '调入方收车时间',
    created_by BIGINT NOT NULL COMMENT '创建人用户ID',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL COMMENT '更新时间'
) COMMENT='整车跨店调拨单表';

CREATE UNIQUE INDEX uk_veh_transfer_order_no ON veh_transfer_order (tenant_id, transfer_no);

CREATE INDEX idx_veh_transfer_order_from ON veh_transfer_order (tenant_id, from_store_id, status);

CREATE INDEX idx_veh_transfer_order_to ON veh_transfer_order (tenant_id, to_store_id, status);

CREATE TABLE veh_transfer_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '调出门店ID',
    transfer_order_id BIGINT NOT NULL COMMENT '调拨单ID',
    vehicle_unit_id BIGINT NOT NULL COMMENT '整车在库单元ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    vehicle_sku_id BIGINT NOT NULL COMMENT '整车SKU ID',
    cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '调拨成本（分）',
    status VARCHAR(32) NOT NULL COMMENT '明细状态（DRAFT-草稿/SHIPPED-已发车/RECEIVED-已收车/CANCELLED-已取消）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='整车跨店调拨单明细表';

CREATE UNIQUE INDEX uk_veh_transfer_item_vehicle ON veh_transfer_order_item (tenant_id, transfer_order_id, vin);

CREATE INDEX idx_veh_transfer_item_order ON veh_transfer_order_item (tenant_id, transfer_order_id);

CREATE TABLE veh_stocktake_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '盘点门店ID',
    stocktake_no VARCHAR(64) NOT NULL COMMENT '盲盘单号',
    is_blind BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否盲盘（隐蔽账面VIN与数量）',
    book_count INT NOT NULL DEFAULT 0 COMMENT '账面车辆数量（盘完前不向盘点人返回）',
    counted_count INT NOT NULL DEFAULT 0 COMMENT '实盘车辆数量',
    gain_count INT NOT NULL DEFAULT 0 COMMENT '盘盈数量',
    loss_count INT NOT NULL DEFAULT 0 COMMENT '盘亏数量',
    status VARCHAR(32) NOT NULL COMMENT '盘点状态（IN_PROGRESS-盘点中/COMPLETED-已完成/CANCELLED-已取消）',
    created_by BIGINT NOT NULL COMMENT '创建人用户ID',
    completed_by BIGINT COMMENT '完成人用户ID',
    completed_at TIMESTAMP COMMENT '完成时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL COMMENT '更新时间'
) COMMENT='整车库存盲盘单表';

CREATE UNIQUE INDEX uk_veh_stocktake_order_no ON veh_stocktake_order (tenant_id, stocktake_no);

CREATE INDEX idx_veh_stocktake_order_store ON veh_stocktake_order (tenant_id, store_id, status);

CREATE TABLE veh_stocktake_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '盘点门店ID',
    stocktake_id BIGINT NOT NULL COMMENT '盲盘单ID',
    vehicle_unit_id BIGINT COMMENT '账面或实盘对应的车辆单元ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    book_present BOOLEAN NOT NULL COMMENT '是否账面车辆',
    counted_present BOOLEAN NOT NULL COMMENT '是否实盘车辆',
    diff_type VARCHAR(32) NOT NULL COMMENT '差异类型（MATCH-一致/LOSS-盘亏/GAIN-盘盈）',
    remark VARCHAR(512) COMMENT '备注',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='整车库存盲盘明细表';

CREATE INDEX idx_veh_stocktake_item_order ON veh_stocktake_order_item (tenant_id, stocktake_id);

CREATE INDEX idx_veh_stocktake_item_vin ON veh_stocktake_order_item (tenant_id, vin);

ALTER TABLE fin_refund_order ADD COLUMN biz_type VARCHAR(32) NOT NULL DEFAULT 'VEHICLE_SALES' COMMENT '退款业务类型（VEHICLE_SALES-新车退订/WORK_ORDER-售后反结算）';

ALTER TABLE fin_refund_order ADD COLUMN biz_id BIGINT NOT NULL DEFAULT 0 COMMENT '退款业务单据ID';

ALTER TABLE fin_refund_order ADD COLUMN pay_channel VARCHAR(32) NOT NULL DEFAULT 'BANK_TRANSFER' COMMENT '退款支付渠道';

ALTER TABLE fin_refund_order ADD COLUMN created_by BIGINT NOT NULL DEFAULT 0 COMMENT '发起退款申请的用户ID';

ALTER TABLE fin_refund_order ADD COLUMN updated_at TIMESTAMP COMMENT '更新时间';

CREATE INDEX idx_fin_refund_order_biz ON fin_refund_order (tenant_id, biz_type, biz_id);

ALTER TABLE sal_order ADD COLUMN vehicle_sku_id BIGINT COMMENT '整车SKU ID（期货下单时必填，配车后仍保留）';

CREATE INDEX idx_sal_order_sku ON sal_order (tenant_id, vehicle_sku_id, status);

ALTER TABLE sal_order MODIFY COLUMN vehicle_unit_id BIGINT NULL COMMENT '锁定/配车后的VIN车辆单元ID（期货未配车时为空）';

ALTER TABLE sal_order MODIFY COLUMN vin VARCHAR(32) NULL COMMENT '车架号（期货未配车时为空）';

CREATE TABLE fin_reconciliation_batch (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '对账门店ID',
    batch_no VARCHAR(64) NOT NULL COMMENT '对账批次号',
    pay_channel VARCHAR(32) NOT NULL COMMENT '支付渠道',
    bill_date DATE NOT NULL COMMENT '对账账单日期',
    channel_count INT NOT NULL DEFAULT 0 COMMENT '支付通道账单笔数',
    channel_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '支付通道账单金额（分）',
    local_count INT NOT NULL DEFAULT 0 COMMENT '本地系统账务笔数',
    local_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '本地系统账务金额（分）',
    diff_count INT NOT NULL DEFAULT 0 COMMENT '差异笔数',
    status VARCHAR(32) NOT NULL COMMENT '对账状态（MATCHED-一致/HAS_DIFF-有差异/RESOLVED-差异已处理）',
    created_by BIGINT NOT NULL COMMENT '生成人用户ID',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL COMMENT '更新时间'
) COMMENT='日终对账批次表';

CREATE UNIQUE INDEX uk_fin_recon_batch_no ON fin_reconciliation_batch (tenant_id, batch_no);

CREATE UNIQUE INDEX uk_fin_recon_batch_key ON fin_reconciliation_batch (tenant_id, store_id, pay_channel, bill_date);

CREATE INDEX idx_fin_recon_batch_store ON fin_reconciliation_batch (tenant_id, store_id, bill_date, status);

CREATE TABLE fin_reconciliation_diff (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '对账门店ID',
    batch_id BIGINT NOT NULL COMMENT '对账批次ID',
    diff_type VARCHAR(32) NOT NULL COMMENT '差异类型（CHANNEL_ONLY-仅通道有/LOCAL_ONLY-仅本地有/AMOUNT_MISMATCH-金额不一致）',
    pay_order_no VARCHAR(64) NOT NULL COMMENT '支付商户单号',
    ext_trade_no VARCHAR(128) COMMENT '第三方支付交易号',
    channel_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '通道金额（分）',
    local_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '本地金额（分）',
    handle_status VARCHAR(32) NOT NULL COMMENT '处理状态（OPEN-待处理/RESOLVED-已处理/CLOSED-已关闭）',
    handle_action VARCHAR(32) COMMENT '处理动作（SUPPLEMENT-长款补单/ADJUST-调账/RESOLVE-核销/CLOSE-关闭）',
    handle_remark VARCHAR(512) COMMENT '处理备注',
    handled_by BIGINT COMMENT '处理人用户ID',
    handled_at TIMESTAMP COMMENT '处理时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='日终对账差异明细表';

CREATE INDEX idx_fin_recon_diff_batch ON fin_reconciliation_diff (tenant_id, batch_id, handle_status);

CREATE INDEX idx_fin_recon_diff_store ON fin_reconciliation_diff (tenant_id, store_id, handle_status);

CREATE TABLE mst_store_sku_price (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    sku_type VARCHAR(32) NOT NULL COMMENT 'SKU类型（VEHICLE_SKU-整车SKU/PART_SKU-配件SKU/BUNDLE-组合套餐）',
    sku_id BIGINT NOT NULL COMMENT 'SKU主键ID',
    store_retail_price_cents BIGINT NOT NULL COMMENT '门店零售价（分）',
    status VARCHAR(32) NOT NULL COMMENT '状态（ACTIVE-生效/INACTIVE-停用）',
    updated_by BIGINT NOT NULL COMMENT '最后修改人用户ID',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL COMMENT '更新时间'
) COMMENT='门店SKU限价与自主定价表';

CREATE UNIQUE INDEX uk_mst_store_sku_price_key ON mst_store_sku_price (tenant_id, store_id, sku_type, sku_id);

CREATE INDEX idx_mst_store_sku_price_sku ON mst_store_sku_price (tenant_id, sku_type, sku_id, status);
