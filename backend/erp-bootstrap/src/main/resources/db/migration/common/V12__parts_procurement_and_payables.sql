CREATE TABLE mst_supplier (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    supplier_code VARCHAR(64) NOT NULL COMMENT '供应商编码（租户内唯一）',
    supplier_name VARCHAR(128) NOT NULL COMMENT '供应商名称',
    status VARCHAR(16) NOT NULL COMMENT '供应商状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP COMMENT '更新时间'
) COMMENT='供应商主表';

CREATE UNIQUE INDEX uk_mst_supplier_code ON mst_supplier (tenant_id, supplier_code);

CREATE INDEX idx_mst_supplier_status ON mst_supplier (tenant_id, status);

ALTER TABLE aft_part_purchase_order ADD COLUMN settlement_owner VARCHAR(32) NOT NULL DEFAULT 'TARGET_STORE' COMMENT '应付归属（GROUP-集团/TARGET_STORE-目标门店）';
ALTER TABLE aft_part_purchase_order ADD COLUMN approval_instance_id BIGINT COMMENT '采购审批实例ID';
ALTER TABLE aft_part_purchase_order ADD COLUMN created_by BIGINT COMMENT '创建人用户ID';
ALTER TABLE aft_part_purchase_order ADD COLUMN freight_allocated_cents BIGINT NOT NULL DEFAULT 0 COMMENT '已分摊运费（分）';
ALTER TABLE aft_part_purchase_order ADD COLUMN updated_at TIMESTAMP COMMENT '更新时间';

CREATE TABLE aft_part_purchase_receipt (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '收货门店ID',
    po_id BIGINT NOT NULL COMMENT '采购单ID',
    receipt_no VARCHAR(64) NOT NULL COMMENT '收货单号',
    goods_tax_included_cents BIGINT NOT NULL COMMENT '实收含税货款（分）',
    freight_allocated_cents BIGINT NOT NULL DEFAULT 0 COMMENT '本次分摊运费（分）',
    payable_cents BIGINT NOT NULL COMMENT '本次应付金额（分）',
    received_by BIGINT NOT NULL COMMENT '收货人用户ID',
    received_at TIMESTAMP NOT NULL COMMENT '收货时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件采购收货单表';

CREATE UNIQUE INDEX uk_aft_part_receipt_no ON aft_part_purchase_receipt (tenant_id, receipt_no);

CREATE INDEX idx_aft_part_receipt_po ON aft_part_purchase_receipt (tenant_id, po_id, received_at);

CREATE TABLE aft_part_purchase_receipt_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '收货门店ID',
    receipt_id BIGINT NOT NULL COMMENT '收货单ID',
    po_item_id BIGINT NOT NULL COMMENT '采购单明细ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    qty INT NOT NULL COMMENT '实收数量',
    freight_allocated_cents BIGINT NOT NULL DEFAULT 0 COMMENT '本行分摊运费（分）',
    unit_cost_cents BIGINT NOT NULL COMMENT '不含税入库单价含运费分摊（分）',
    batch_id BIGINT NOT NULL COMMENT '生成FIFO批次ID',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件采购收货单明细表';

CREATE INDEX idx_aft_part_receipt_item_receipt ON aft_part_purchase_receipt_item (tenant_id, receipt_id);

CREATE INDEX idx_aft_part_receipt_item_po_item ON aft_part_purchase_receipt_item (tenant_id, po_item_id);

CREATE TABLE aft_part_purchase_return (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起退货门店ID',
    po_id BIGINT NOT NULL COMMENT '采购单ID',
    receipt_id BIGINT NOT NULL COMMENT '来源收货单ID',
    supplier_id BIGINT NOT NULL COMMENT '供应商ID',
    return_no VARCHAR(64) NOT NULL COMMENT '采购退货单号',
    reason VARCHAR(512) NOT NULL COMMENT '退货原因',
    total_payable_reduction_cents BIGINT NOT NULL DEFAULT 0 COMMENT '冲减应付金额（分）',
    created_by BIGINT NOT NULL COMMENT '操作人用户ID',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件采购退货单表';

CREATE UNIQUE INDEX uk_aft_part_return_no ON aft_part_purchase_return (tenant_id, return_no);

CREATE INDEX idx_aft_part_return_po ON aft_part_purchase_return (tenant_id, po_id, created_at);

CREATE TABLE aft_part_purchase_return_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起退货门店ID',
    return_id BIGINT NOT NULL COMMENT '退货单ID',
    receipt_item_id BIGINT NOT NULL COMMENT '原收货明细ID',
    po_item_id BIGINT NOT NULL COMMENT '采购单明细ID',
    batch_id BIGINT NOT NULL COMMENT '原入库批次ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    qty INT NOT NULL COMMENT '退货数量',
    freight_per_unit_cents BIGINT NOT NULL DEFAULT 0 COMMENT '每单位运费分摊（分）',
    payable_reduction_cents BIGINT NOT NULL COMMENT '本行冲减应付金额（分）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件采购退货单明细表';

CREATE INDEX idx_aft_part_return_item_return ON aft_part_purchase_return_item (tenant_id, return_id);

CREATE TABLE fin_payable (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '应付归属门店ID',
    payable_no VARCHAR(64) NOT NULL COMMENT '应付单号',
    supplier_id BIGINT NOT NULL COMMENT '供应商ID',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型（PART_PURCHASE_RECEIPT-配件采购收货）',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    original_amount_cents BIGINT NOT NULL COMMENT '原始应付金额（分）',
    adjusted_amount_cents BIGINT NOT NULL COMMENT '退货冲减后应付金额（分）',
    paid_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '已付款金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '应付状态（UNPAID-未付/PARTIAL_PAID-部分付款/PAID-已付清/CLOSED-已关闭）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP COMMENT '更新时间'
) COMMENT='应付单表';

CREATE UNIQUE INDEX uk_fin_payable_no ON fin_payable (tenant_id, payable_no);

CREATE UNIQUE INDEX uk_fin_payable_biz ON fin_payable (tenant_id, biz_type, biz_id);

CREATE INDEX idx_fin_payable_store_status ON fin_payable (tenant_id, store_id, status, created_at);

ALTER TABLE fin_payment_order ADD COLUMN payable_id BIGINT COMMENT '关联应付单ID';
ALTER TABLE fin_payment_order ADD COLUMN voucher_file_id BIGINT COMMENT '线下回单文件ID';
ALTER TABLE fin_payment_order MODIFY COLUMN ar_id BIGINT NULL COMMENT '关联应收单ID（收款时必填）';

CREATE INDEX idx_fin_payment_order_payable ON fin_payment_order (tenant_id, payable_id);

ALTER TABLE fin_payment_txn ADD COLUMN payable_id BIGINT COMMENT '关联应付单ID';
ALTER TABLE fin_payment_txn MODIFY COLUMN ar_id BIGINT NULL COMMENT '关联应收单ID（收款时必填）';

CREATE INDEX idx_fin_payment_txn_payable ON fin_payment_txn (tenant_id, payable_id);
