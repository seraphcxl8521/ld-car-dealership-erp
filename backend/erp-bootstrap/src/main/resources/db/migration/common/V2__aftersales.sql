-- 售后维保工单、配件 FIFO 与仓库主表（H2/MySQL 通用语法）

CREATE TABLE mst_warehouse (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '所属门店ID',
    warehouse_code VARCHAR(64) NOT NULL COMMENT '仓库编码',
    warehouse_name VARCHAR(128) NOT NULL COMMENT '仓库名称',
    warehouse_type VARCHAR(32) NOT NULL COMMENT '仓库类型（VEHICLE-整车/PART-配件）',
    address VARCHAR(256) COMMENT '仓库地址',
    status VARCHAR(32) NOT NULL COMMENT '状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='仓库主表';

CREATE UNIQUE INDEX uk_mst_warehouse_code ON mst_warehouse (tenant_id, store_id, warehouse_code);

CREATE INDEX idx_mst_warehouse_store ON mst_warehouse (tenant_id, store_id, warehouse_type, status);

ALTER TABLE mst_customer_vehicle ADD COLUMN last_service_store_id BIGINT COMMENT '最近一次维保门店ID';

ALTER TABLE mst_customer_vehicle ADD COLUMN last_service_at TIMESTAMP COMMENT '最近一次维保时间';

ALTER TABLE mst_customer_vehicle ADD COLUMN last_service_mileage_km BIGINT COMMENT '最近一次维保进厂里程（公里）';

CREATE TABLE aft_reception (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    reception_no VARCHAR(64) NOT NULL COMMENT '接车环检单号',
    customer_id BIGINT NOT NULL COMMENT '客户ID',
    customer_vehicle_id BIGINT NOT NULL COMMENT '客户车辆档案ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    plate_no VARCHAR(32) COMMENT '车牌号',
    service_advisor_id BIGINT NOT NULL COMMENT '服务顾问用户ID',
    mileage_km INT COMMENT '进厂里程（公里）',
    fuel_level_pct INT COMMENT '进厂油量百分比',
    ocr_raw_json JSON COMMENT '行驶证/VIN OCR 原始识别结果JSON',
    inspection_photo_ids_json JSON COMMENT '环检照片文件ID列表JSON',
    damage_marks_json JSON COMMENT '车身损伤标记JSON',
    customer_complaint VARCHAR(512) COMMENT '客户故障/需求描述',
    status VARCHAR(32) NOT NULL COMMENT '接车单状态（DRAFT-草稿/CONVERTED-已转工单/CANCELLED-已取消）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='售后接车环检表';

CREATE UNIQUE INDEX uk_aft_reception_no ON aft_reception (tenant_id, reception_no);

CREATE INDEX idx_aft_reception_store ON aft_reception (tenant_id, store_id, created_at);

CREATE INDEX idx_aft_reception_vin ON aft_reception (tenant_id, vin);

CREATE TABLE aft_work_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    wo_no VARCHAR(64) NOT NULL COMMENT '工单号',
    reception_id BIGINT COMMENT '来源接车环检单ID',
    orig_wo_id BIGINT COMMENT '返修工单关联的原工单ID',
    customer_id BIGINT NOT NULL COMMENT '客户ID',
    customer_vehicle_id BIGINT NOT NULL COMMENT '客户车辆档案ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    plate_no VARCHAR(32) COMMENT '车牌号',
    service_advisor_id BIGINT NOT NULL COMMENT '服务顾问用户ID',
    repair_type VARCHAR(32) NOT NULL COMMENT '维修类型（MAINTENANCE-保养/REPAIR-维修/ACCIDENT-事故/WARRANTY-索赔/PDI_INSTALL-PDI装潢/REWORK-返修）',
    is_waiting_parts BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否缺件等件',
    has_pending_addendum BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否有待客户确认的增项',
    claim_doc_file_id BIGINT COMMENT '保险定损单/厂家索赔单文件ID',
    labor_total_cents BIGINT NOT NULL DEFAULT 0 COMMENT '工时费合计（分）',
    part_total_cents BIGINT NOT NULL DEFAULT 0 COMMENT '配件费合计（分）',
    discount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '优惠金额（分）',
    discount_approval_id BIGINT COMMENT '折让审批实例ID（逻辑关联 apr_instance.id）',
    receivable_total_cents BIGINT NOT NULL DEFAULT 0 COMMENT '应收总额（分）',
    paid_total_cents BIGINT NOT NULL DEFAULT 0 COMMENT '已收总额（分）',
    status VARCHAR(32) NOT NULL COMMENT '工单状态（RECEPTION-接车/ESTIMATED-已估价/DISPATCHED-已派工/IN_REPAIR-维修中/QC_PASSED-质检通过/SETTLED-已结算/CLOSED-已关闭/CANCELLED-已取消）',
    qc_by BIGINT COMMENT '质检人用户ID',
    qc_at TIMESTAMP COMMENT '质检时间',
    settled_at TIMESTAMP COMMENT '结算完成时间',
    closed_at TIMESTAMP COMMENT '工单关闭时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='售后维保工单表';

CREATE UNIQUE INDEX uk_aft_work_order_no ON aft_work_order (tenant_id, wo_no);

CREATE INDEX idx_aft_work_order_store_status ON aft_work_order (tenant_id, store_id, status, created_at);

CREATE INDEX idx_aft_work_order_vehicle ON aft_work_order (tenant_id, customer_vehicle_id, created_at);

CREATE INDEX idx_aft_work_order_orig ON aft_work_order (tenant_id, orig_wo_id);

CREATE TABLE aft_work_order_labor (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    wo_id BIGINT NOT NULL COMMENT '工单ID',
    labor_code VARCHAR(64) NOT NULL COMMENT '工时项目编码',
    labor_name VARCHAR(128) NOT NULL COMMENT '工时项目名称',
    std_hours DECIMAL(6, 2) NOT NULL COMMENT '标准工时数',
    hour_price_cents BIGINT NOT NULL COMMENT '工时单价（分）',
    discount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '折扣金额（分）',
    amount_cents BIGINT NOT NULL COMMENT '金额（分）',
    payer_type VARCHAR(32) NOT NULL COMMENT '付费方类型（CUSTOMER-客户/INSURANCE-保险/OEM_WARRANTY-主机厂索赔/STORE_INTERNAL-店内承担）',
    payer_id BIGINT COMMENT '付费方ID（保险公司或客户ID）',
    is_addendum BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否增项',
    addendum_confirmed BOOLEAN NOT NULL DEFAULT TRUE COMMENT '增项是否已确认',
    technician_id BIGINT COMMENT '施工技师用户ID',
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING' COMMENT '工时明细状态（PENDING-待施工/COMPLETED-已完工）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='工单工时明细表';

CREATE INDEX idx_aft_wo_labor_wo ON aft_work_order_labor (tenant_id, wo_id, payer_type);

CREATE TABLE aft_work_order_part (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    wo_id BIGINT NOT NULL COMMENT '工单ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID（逻辑关联 mst_part_sku.id）',
    part_code VARCHAR(64) NOT NULL COMMENT '配件件号快照',
    part_name VARCHAR(160) NOT NULL COMMENT '配件名称快照',
    req_qty INT NOT NULL COMMENT '申请数',
    issued_qty INT NOT NULL DEFAULT 0 COMMENT '已领数',
    returned_qty INT NOT NULL DEFAULT 0 COMMENT '已退数',
    sale_price_cents BIGINT NOT NULL COMMENT '销售单价（分）',
    fifo_cost_total_cents BIGINT NOT NULL DEFAULT 0 COMMENT '领料时按 FIFO 批次累计成本（分）',
    discount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '折扣（分）',
    amount_cents BIGINT NOT NULL COMMENT '金额（分）',
    payer_type VARCHAR(32) NOT NULL COMMENT '付费方（CUSTOMER/INSURANCE/OEM_WARRANTY/STORE_INTERNAL）',
    payer_id BIGINT COMMENT '付费方ID',
    is_addendum BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否增项',
    addendum_confirmed BOOLEAN NOT NULL DEFAULT TRUE COMMENT '增项是否已确认',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='工单配件明细表';

CREATE INDEX idx_aft_wo_part_wo ON aft_work_order_part (tenant_id, wo_id, payer_type);

CREATE TABLE aft_part_purchase_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起门店ID/集团总部门店ID',
    purchase_scope VARCHAR(32) NOT NULL COMMENT '采购模式（STORE-门店自采/GROUP_CENTRAL-集团集采）',
    target_store_id BIGINT COMMENT '集团集采直发目标门店ID',
    source_wo_id BIGINT COMMENT '售后缺件急采关联工单ID',
    po_no VARCHAR(64) NOT NULL COMMENT '采购单号',
    supplier_id BIGINT COMMENT '供应商ID（逻辑关联 mst_supplier.id）',
    warehouse_id BIGINT NOT NULL COMMENT '入库仓库ID',
    tax_included_total_cents BIGINT NOT NULL DEFAULT 0 COMMENT '含税总金额（分）',
    freight_cents BIGINT NOT NULL DEFAULT 0 COMMENT '运费（分）',
    status VARCHAR(32) NOT NULL COMMENT '采购单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/PARTIAL_RECEIVED-部分收货/COMPLETED-已完成/CANCELLED-已取消）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件采购订单表';

CREATE UNIQUE INDEX uk_aft_part_po_no ON aft_part_purchase_order (tenant_id, po_no);

CREATE INDEX idx_aft_part_po_store ON aft_part_purchase_order (tenant_id, store_id, status, created_at);

CREATE TABLE aft_part_purchase_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    po_id BIGINT NOT NULL COMMENT '采购单ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    qty INT NOT NULL COMMENT '采购数量',
    received_qty INT NOT NULL DEFAULT 0 COMMENT '已收数量',
    tax_rate DECIMAL(6, 4) NOT NULL COMMENT '税率',
    tax_included_price_cents BIGINT NOT NULL COMMENT '含税单价（分）',
    tax_excluded_price_cents BIGINT NOT NULL COMMENT '不含税单价（分）'
) COMMENT='配件采购单明细表';

CREATE INDEX idx_aft_part_po_item_po ON aft_part_purchase_order_item (tenant_id, po_id);

CREATE TABLE aft_part_stock (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    warehouse_id BIGINT NOT NULL COMMENT '仓库ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    on_hand_qty INT NOT NULL DEFAULT 0 COMMENT '在库总量',
    reserved_qty INT NOT NULL DEFAULT 0 COMMENT '已预占数量',
    available_qty INT NOT NULL DEFAULT 0 COMMENT '可用数量',
    total_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当前 FIFO 批次总成本缓存（分）',
    min_safety_qty INT NOT NULL DEFAULT 0 COMMENT '安全库存下限',
    max_safety_qty INT NOT NULL DEFAULT 0 COMMENT '安全库存上限',
    last_outbound_at TIMESTAMP COMMENT '最近出库时间（呆滞件判定键）',
    is_frozen BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否盘点冻结',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件库存汇总表';

CREATE UNIQUE INDEX uk_aft_part_stock ON aft_part_stock (tenant_id, store_id, warehouse_id, part_sku_id);

CREATE INDEX idx_aft_part_stock_lookup ON aft_part_stock (tenant_id, part_sku_id, available_qty);

CREATE INDEX idx_aft_part_stock_outbound ON aft_part_stock (tenant_id, store_id, last_outbound_at);

CREATE TABLE aft_part_stock_batch (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    warehouse_id BIGINT NOT NULL COMMENT '仓库ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    batch_no VARCHAR(64) NOT NULL COMMENT '批次号',
    source_type VARCHAR(32) NOT NULL COMMENT '来源类型（PURCHASE_IN/TRANSFER_IN/RETURN_IN/ADJUST_IN）',
    source_biz_id BIGINT COMMENT '来源业务ID',
    initial_qty INT NOT NULL COMMENT '初始数量',
    remaining_qty INT NOT NULL COMMENT '剩余数量',
    unit_cost_cents BIGINT NOT NULL COMMENT '不含税入库单价含运费分摊（分）',
    received_at TIMESTAMP NOT NULL COMMENT '入库时间（FIFO 排序键）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件FIFO批次表';

CREATE UNIQUE INDEX uk_aft_part_batch_no ON aft_part_stock_batch (tenant_id, store_id, batch_no);

CREATE INDEX idx_aft_part_batch_fifo ON aft_part_stock_batch (tenant_id, store_id, warehouse_id, part_sku_id, remaining_qty, received_at);

CREATE TABLE aft_part_stock_txn (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    warehouse_id BIGINT NOT NULL COMMENT '仓库ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    batch_id BIGINT NOT NULL COMMENT 'FIFO批次ID',
    txn_type VARCHAR(32) NOT NULL COMMENT '流水类型（PURCHASE_IN/PURCHASE_RETURN/WO_ISSUE/WO_RETURN/TRANSFER_OUT/TRANSFER_IN/STOCK_ADJUST）',
    direction VARCHAR(8) NOT NULL COMMENT '出入方向（IN/OUT）',
    qty INT NOT NULL COMMENT '数量',
    unit_cost_cents BIGINT NOT NULL COMMENT '单位成本（分）',
    total_cost_cents BIGINT NOT NULL COMMENT '总成本（分）',
    balance_after_qty INT NOT NULL COMMENT '变动后批次余额数量',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    biz_line_id BIGINT COMMENT '业务明细行ID（领退料时关联工单配件明细）',
    ref_txn_id BIGINT COMMENT '关联原流水ID（退料回冲原领料流水）',
    biz_no VARCHAR(64) COMMENT '业务单号',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件库存流水表';

CREATE INDEX idx_aft_part_txn_sku ON aft_part_stock_txn (tenant_id, store_id, part_sku_id, created_at);

CREATE INDEX idx_aft_part_txn_biz ON aft_part_stock_txn (tenant_id, biz_type, biz_id);

CREATE TABLE aft_part_transfer_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起/调出门店ID',
    transfer_no VARCHAR(64) NOT NULL COMMENT '调拨单号',
    from_store_id BIGINT NOT NULL COMMENT '调出门店ID',
    from_warehouse_id BIGINT NOT NULL COMMENT '调出仓库ID',
    to_store_id BIGINT NOT NULL COMMENT '调入门店ID',
    to_warehouse_id BIGINT NOT NULL COMMENT '调入仓库ID',
    status VARCHAR(32) NOT NULL COMMENT '调拨单状态（DRAFT-草稿/APPROVED-已批准/SHIPPED-已发出/RECEIVED-已收货/CANCELLED-已取消）',
    total_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '调拨总成本（分）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件调拨单表';

CREATE UNIQUE INDEX uk_aft_part_transfer_no ON aft_part_transfer_order (tenant_id, transfer_no);

CREATE INDEX idx_aft_part_transfer_store ON aft_part_transfer_order (tenant_id, to_store_id, status);

CREATE TABLE aft_part_stocktake_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    stocktake_no VARCHAR(64) NOT NULL COMMENT '盘点单号',
    warehouse_id BIGINT NOT NULL COMMENT '仓库ID',
    scope_type VARCHAR(32) NOT NULL COMMENT '盘点范围（FULL-全盘/CATEGORY-按品类/SPOT-抽盘）',
    is_blind BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否盲盘',
    total_diff_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '盘盈盘亏差异总成本（分）',
    approval_instance_id BIGINT COMMENT '盘点差异审批实例ID',
    status VARCHAR(32) NOT NULL COMMENT '盘点单状态（IN_PROGRESS-盘点中/PENDING_APPROVAL-待审批/COMPLETED-已完成/CANCELLED-已取消）',
    finished_at TIMESTAMP COMMENT '盘点完成时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件盘点单表';

CREATE UNIQUE INDEX uk_aft_part_stocktake_no ON aft_part_stocktake_order (tenant_id, stocktake_no);

CREATE INDEX idx_aft_part_stocktake_store ON aft_part_stocktake_order (tenant_id, store_id, status, created_at);

CREATE TABLE aft_part_stocktake_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    stocktake_id BIGINT NOT NULL COMMENT '盘点单ID',
    part_sku_id BIGINT NOT NULL COMMENT '配件SKU ID',
    book_qty INT NOT NULL COMMENT '账面数量',
    counted_qty INT COMMENT '实盘数量',
    diff_qty INT COMMENT '差异数量',
    diff_cost_cents BIGINT COMMENT 'FIFO 核销差异成本（分）',
    remark VARCHAR(512) COMMENT '备注'
) COMMENT='配件盘点明细表';

CREATE INDEX idx_aft_part_stocktake_item ON aft_part_stocktake_item (tenant_id, stocktake_id, part_sku_id);
