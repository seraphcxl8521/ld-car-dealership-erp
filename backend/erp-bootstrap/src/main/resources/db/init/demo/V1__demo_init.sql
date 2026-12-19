-- Generated demo baseline: common schema plus demo seed. Do not edit manually.

-- Flyway baseline schema for fresh databases (ADR-007 final model).
CREATE TABLE mst_brand (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    brand_code VARCHAR(64) NOT NULL COMMENT '品牌编码（租户内唯一，创建后不可修改）',
    brand_name VARCHAR(128) NOT NULL COMMENT '品牌名称',
    brand_scope VARCHAR(32) NOT NULL COMMENT '品牌适用范围（VEHICLE-整车/PART-配件/BOTH-整车与配件）',
    logo_url VARCHAR(512) COMMENT '品牌Logo地址',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '展示排序号（越小越靠前）',
    status VARCHAR(32) NOT NULL COMMENT '品牌状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='品牌主表';

CREATE UNIQUE INDEX uk_mst_brand_code ON mst_brand (tenant_id, brand_code);

CREATE INDEX idx_mst_brand_status ON mst_brand (tenant_id, status, sort_order);

CREATE TABLE mst_vehicle_spu (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    brand_id BIGINT NOT NULL COMMENT '所属品牌ID（逻辑关联 mst_brand.id）',
    spu_code VARCHAR(64) NOT NULL COMMENT '整车SPU编码（租户内唯一，创建后不可修改）',
    spu_name VARCHAR(128) NOT NULL COMMENT '车系名称（SPU名称）',
    body_type VARCHAR(32) COMMENT '车身形式（SEDAN-轿车/SUV/MPV/PICKUP-皮卡/COUPE-跑车/OTHER-其他）',
    segment VARCHAR(32) COMMENT '车辆级别（如A/B/C/D级或紧凑型/中型/中大型）',
    status VARCHAR(32) NOT NULL COMMENT 'SPU状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='整车SPU（车系）主表';

CREATE UNIQUE INDEX uk_mst_vehicle_spu_code ON mst_vehicle_spu (tenant_id, spu_code);

CREATE INDEX idx_mst_vehicle_spu_brand ON mst_vehicle_spu (tenant_id, brand_id, status);

CREATE TABLE mst_vehicle_sku (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    spu_id BIGINT NOT NULL COMMENT '所属整车SPU ID（逻辑关联 mst_vehicle_spu.id）',
    sku_code VARCHAR(64) NOT NULL COMMENT '整车SKU编码（租户内唯一，创建后不可修改）',
    sku_name VARCHAR(160) NOT NULL COMMENT '整车SKU名称（年款与配置版型全称）',
    model_year INT NOT NULL COMMENT '车型年款（如2026）',
    fuel_type VARCHAR(32) NOT NULL COMMENT '动力类型（ICE-燃油/HEV-油电混动/PHEV-插电混动/EV-纯电/OTHER-其他）',
    trim_name VARCHAR(128) NOT NULL COMMENT '配置版本名称（如2.0G豪华版）',
    spec_json JSON COMMENT '扩展配置参数JSON（驱动形式/座椅数/智驾包等）',
    msrp_cents BIGINT NOT NULL COMMENT '集团指导价（分）',
    min_retail_price_cents BIGINT NOT NULL COMMENT '门店零售价下限（分）',
    max_retail_price_cents BIGINT NOT NULL COMMENT '门店零售价上限（分）',
    approval_status VARCHAR(32) NOT NULL COMMENT '目录审批状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准）',
    status VARCHAR(32) NOT NULL COMMENT 'SKU状态（ACTIVE-在售/STOP_PURCHASE-停止新采购/INACTIVE-停用下架）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='整车SKU（可售车型配置）主表';

CREATE UNIQUE INDEX uk_mst_vehicle_sku_code ON mst_vehicle_sku (tenant_id, sku_code);

CREATE INDEX idx_mst_vehicle_sku_spu ON mst_vehicle_sku (tenant_id, spu_id, model_year, status);

CREATE INDEX idx_mst_vehicle_sku_status ON mst_vehicle_sku (tenant_id, status);

CREATE TABLE mst_part_spu (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    brand_id BIGINT NOT NULL COMMENT '所属品牌ID（逻辑关联 mst_brand.id）',
    spu_code VARCHAR(64) NOT NULL COMMENT '配件SPU编码（租户内唯一，创建后不可修改）',
    spu_name VARCHAR(128) NOT NULL COMMENT '配件通用品名（如机油滤清器/雨刮片）',
    category_code VARCHAR(64) NOT NULL COMMENT '配件品类编码（用于跨品牌品类汇总分析）',
    is_accessory BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否精品附件（false-维修配件/true-精品附件）',
    unit VARCHAR(32) NOT NULL COMMENT '默认计量单位（如件/个/升/套）',
    common_spec_json JSON COMMENT 'SPU共性规格参数JSON（材质/适配说明等）',
    status VARCHAR(32) NOT NULL COMMENT 'SPU状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件SPU（商品族）主表';

CREATE UNIQUE INDEX uk_mst_part_spu_code ON mst_part_spu (tenant_id, spu_code);

CREATE INDEX idx_mst_part_spu_brand ON mst_part_spu (tenant_id, brand_id, status);

CREATE INDEX idx_mst_part_spu_category ON mst_part_spu (tenant_id, category_code, status);

CREATE TABLE mst_part_sku (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    spu_id BIGINT NOT NULL COMMENT '所属配件SPU ID（逻辑关联 mst_part_spu.id）',
    sku_code VARCHAR(64) NOT NULL COMMENT '内部配件SKU编码（租户内唯一，创建后不可修改）',
    sku_name VARCHAR(160) NOT NULL COMMENT '配件SKU名称（品牌件名与规格）',
    oem_part_no VARCHAR(64) COMMENT '原厂/厂商件号（允许跨品牌重复，不设全局唯一）',
    pack_spec VARCHAR(128) COMMENT '包装规格（如4L×1桶/6只装）',
    retail_price_cents BIGINT NOT NULL COMMENT '集团建议零售价（分）',
    min_retail_price_cents BIGINT NOT NULL COMMENT '门店零售价下限（分）',
    max_retail_price_cents BIGINT NOT NULL COMMENT '门店零售价上限（分）',
    ref_cost_cents BIGINT NOT NULL COMMENT '参考进价（分，盘盈等无历史批次时兜底）',
    approval_status VARCHAR(32) NOT NULL COMMENT '目录审批状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准）',
    status VARCHAR(32) NOT NULL COMMENT 'SKU状态（ACTIVE-在售/STOP_PURCHASE-停止新采购/INACTIVE-停用下架）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='配件SKU主表';

CREATE UNIQUE INDEX uk_mst_part_sku_code ON mst_part_sku (tenant_id, sku_code);

CREATE INDEX idx_mst_part_sku_spu ON mst_part_sku (tenant_id, spu_id, status);

CREATE INDEX idx_mst_part_sku_oem ON mst_part_sku (tenant_id, oem_part_no);

CREATE INDEX idx_mst_part_sku_name ON mst_part_sku (tenant_id, sku_name);

CREATE TABLE sys_store_brand (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID（逻辑关联 sys_store.id）',
    brand_id BIGINT NOT NULL COMMENT '品牌ID（逻辑关联 mst_brand.id）',
    status VARCHAR(32) NOT NULL COMMENT '授权状态（ACTIVE-有效/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='门店授权品牌关系表';

CREATE UNIQUE INDEX uk_sys_store_brand ON sys_store_brand (tenant_id, store_id, brand_id);

CREATE INDEX idx_sys_store_brand_status ON sys_store_brand (tenant_id, brand_id, status);

CREATE TABLE ext_esign_contract (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    contract_no VARCHAR(64) NOT NULL COMMENT '合同编号',
    contract_type VARCHAR(32) NOT NULL COMMENT '合同类型（MAIN-主合同/SUPPLEMENT-补充协议）',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型（VEHICLE_SALES-新车销售/AFTERSALES_AUTH-售后维保委托书）',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    provider VARCHAR(64) NOT NULL COMMENT '电子签章服务商',
    ext_flow_id VARCHAR(128) COMMENT '外部签章流程ID',
    sign_status VARCHAR(32) NOT NULL COMMENT '签署状态（DRAFT-草稿/SENT-已发送/SIGNED-已签署/REJECTED-已拒签/EXPIRED-已过期/VOIDED-已作废）',
    signed_file_id BIGINT COMMENT '签署完成文件ID（逻辑引用 mst_file_object.id，不建物理外键）',
    signed_at TIMESTAMP COMMENT '签署完成时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='电子签章合同表';

CREATE UNIQUE INDEX uk_ext_esign_contract_no ON ext_esign_contract (tenant_id, contract_no);

CREATE INDEX idx_ext_esign_contract_biz ON ext_esign_contract (tenant_id, biz_type, biz_id);

CREATE INDEX idx_ext_esign_contract_flow ON ext_esign_contract (tenant_id, ext_flow_id);

CREATE TABLE mst_file_object (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '所属门店ID',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型（RECEPTION_PHOTO-接车照片/DRIVING_LICENSE-行驶证/CONTRACT_PDF-合同PDF/ID_CARD-身份证）',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    object_key VARCHAR(512) NOT NULL COMMENT 'OSS对象路径',
    file_name VARCHAR(256) NOT NULL COMMENT '文件名',
    mime_type VARCHAR(128) NOT NULL COMMENT 'MIME类型',
    size_bytes BIGINT NOT NULL COMMENT '文件大小（字节）',
    is_bound BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否已绑定业务（防孤儿清理）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='文件对象表';

CREATE UNIQUE INDEX uk_mst_file_object_key ON mst_file_object (tenant_id, object_key);

CREATE INDEX idx_mst_file_object_biz ON mst_file_object (tenant_id, biz_type, biz_id);

CREATE TABLE apr_rule (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID（0表示全集团默认规则）',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型（SALES_DISCOUNT/REFUND/VEHICLE_TRANSFER/PURCHASE/SPECIAL_DELIVERY/AFTER_DISCOUNT/STOCK_ADJUST/SKU_CATALOG_CHANGE）',
    rule_name VARCHAR(128) NOT NULL COMMENT '规则名称',
    condition_json JSON COMMENT '条件JSON（如金额阈值/让利比例）',
    steps_json JSON COMMENT '审批步骤JSON（按序审批角色列表）',
    priority INT NOT NULL DEFAULT 0 COMMENT '优先级',
    status VARCHAR(32) NOT NULL COMMENT '状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='审批规则表';

CREATE INDEX idx_apr_rule_lookup ON apr_rule (tenant_id, biz_type, store_id, status);

CREATE TABLE apr_instance (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    biz_no VARCHAR(64) COMMENT '业务单号',
    rule_id BIGINT COMMENT '审批规则ID',
    applicant_id BIGINT NOT NULL COMMENT '申请人ID',
    title VARCHAR(256) NOT NULL COMMENT '审批标题',
    summary_json JSON COMMENT '审批摘要JSON（SPECIAL_DELIVERY时exception_types记录FINANCE_BALANCE/CERT_DEFERRED）',
    current_step INT NOT NULL DEFAULT 0 COMMENT '当前步骤',
    total_steps INT NOT NULL DEFAULT 0 COMMENT '总步骤数',
    status VARCHAR(32) NOT NULL COMMENT '审批状态（PENDING-待审批/APPROVED-已通过/REJECTED-已驳回/CANCELLED-已取消）',
    finished_at TIMESTAMP COMMENT '完成时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='审批实例表';

CREATE INDEX idx_apr_instance_store_status ON apr_instance (tenant_id, store_id, status, created_at);

CREATE INDEX idx_apr_instance_biz ON apr_instance (tenant_id, biz_type, biz_id);

CREATE TABLE apr_task (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    instance_id BIGINT NOT NULL COMMENT '审批实例ID',
    step_no INT NOT NULL COMMENT '审批步骤序号',
    assignee_role_id BIGINT COMMENT '审批角色ID',
    assignee_user_id BIGINT COMMENT '审批人用户ID',
    action VARCHAR(32) NOT NULL COMMENT '审批动作（PENDING-待处理/APPROVE-同意/REJECT-驳回/TRANSFER-转交）',
    comment VARCHAR(512) COMMENT '审批意见',
    acted_at TIMESTAMP COMMENT '审批操作时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='审批任务表';

CREATE INDEX idx_apr_task_instance ON apr_task (tenant_id, instance_id, step_no);

CREATE INDEX idx_apr_task_assignee ON apr_task (tenant_id, assignee_user_id, action);

CREATE TABLE fin_refund_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    refund_no VARCHAR(64) NOT NULL COMMENT '退款单号',
    ar_id BIGINT NOT NULL COMMENT '关联应收单ID',
    orig_pay_order_id BIGINT NOT NULL COMMENT '原支付单ID',
    approval_instance_id BIGINT COMMENT '退款审批实例ID',
    refund_cents BIGINT NOT NULL COMMENT '实退金额（分）',
    penalty_cents BIGINT NOT NULL DEFAULT 0 COMMENT '客户违约扣款金额（分，默认0）',
    reason VARCHAR(512) COMMENT '退款原因',
    status VARCHAR(32) NOT NULL COMMENT '退款状态（PENDING_APPROVAL-待审批/APPROVED-已批准/PROCESSING-退款中/SUCCESS-已退款/FAILED-失败/REJECTED-已驳回）',
    ext_refund_no VARCHAR(128) COMMENT '第三方退款单号',
    refunded_at TIMESTAMP COMMENT '退款完成时间',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM，业务时间沿用申请/退款时间）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='退款单表';

CREATE UNIQUE INDEX uk_fin_refund_order_no ON fin_refund_order (tenant_id, refund_no);

CREATE INDEX idx_fin_refund_order_pay ON fin_refund_order (tenant_id, orig_pay_order_id);

CREATE INDEX idx_fin_refund_order_period ON fin_refund_order (tenant_id, store_id, accounting_period);

CREATE TABLE fin_invoice_record (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    invoice_type VARCHAR(32) NOT NULL COMMENT '发票类型（MOTOR_VEHICLE_UNIFIED-机动车统一销售发票/VAT_SPECIAL-增值税专用发票/VAT_NORMAL-增值税普通发票）',
    invoice_code VARCHAR(32) COMMENT '发票代码',
    invoice_no VARCHAR(64) NOT NULL COMMENT '发票号码',
    buyer_name VARCHAR(128) NOT NULL COMMENT '购方名称',
    buyer_tax_no VARCHAR(64) COMMENT '购方税号',
    amount_cents BIGINT NOT NULL COMMENT '发票金额（分）',
    tax_cents BIGINT NOT NULL DEFAULT 0 COMMENT '税额（分）',
    file_id BIGINT COMMENT '发票文件ID（逻辑关联 mst_file_object.id）',
    status VARCHAR(32) NOT NULL COMMENT '发票状态（ISSUED-已开具/VOIDED-已作废/RED_DASHED-已红冲）',
    issued_at TIMESTAMP NOT NULL COMMENT '开票时间（业务发生时间）',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='发票记录表';

CREATE INDEX idx_fin_invoice_biz ON fin_invoice_record (tenant_id, store_id, biz_type, biz_id);

CREATE INDEX idx_fin_invoice_no ON fin_invoice_record (tenant_id, invoice_no);

CREATE INDEX idx_fin_invoice_period ON fin_invoice_record (tenant_id, store_id, accounting_period);

CREATE TABLE fin_vehicle_cost_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    vehicle_unit_id BIGINT NOT NULL COMMENT '整车在库单元ID（逻辑关联 veh_vehicle_unit.id）',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    cost_type VARCHAR(32) NOT NULL COMMENT '成本类型（PURCHASE-采购/FREIGHT-运费/PDI_PREP-PDI整备/ACCESSORY_COST-精品成本/OEM_REBATE-主机厂返利/OTHER-其他）',
    direction VARCHAR(16) NOT NULL COMMENT '成本方向（ADD-增加成本/DEDUCT-冲减成本）',
    amount_cents BIGINT NOT NULL COMMENT '成本金额（分）',
    biz_occurred_at TIMESTAMP NOT NULL COMMENT '业务发生或确认时间',
    accounting_period VARCHAR(7) NOT NULL COMMENT '财务入账账期（YYYY-MM）',
    biz_type VARCHAR(32) COMMENT '业务类型',
    biz_id BIGINT COMMENT '业务ID',
    remark VARCHAR(512) COMMENT '备注',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间（仅落库时间）'
) COMMENT='单车成本明细表';

CREATE INDEX idx_fin_vehicle_cost_type ON fin_vehicle_cost_item (tenant_id, vehicle_unit_id, cost_type);

CREATE INDEX idx_fin_vehicle_cost_period ON fin_vehicle_cost_item (tenant_id, vehicle_unit_id, accounting_period);

CREATE INDEX idx_fin_vehicle_cost_store_period ON fin_vehicle_cost_item (tenant_id, store_id, accounting_period);

CREATE TABLE fin_accounting_period (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    period_month VARCHAR(7) NOT NULL COMMENT '会计月份（YYYY-MM）',
    status VARCHAR(32) NOT NULL COMMENT '期间状态（OPEN-开放/CLOSED-已关账/REOPENED-已反关账）',
    closed_by BIGINT COMMENT '关账人用户ID',
    closed_at TIMESTAMP COMMENT '关账时间',
    reopen_approval_id BIGINT COMMENT '反关账审批实例ID',
    reopen_reason VARCHAR(512) COMMENT '反关账原因',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='会计期间表';

CREATE UNIQUE INDEX uk_fin_accounting_period ON fin_accounting_period (tenant_id, store_id, period_month);

CREATE TABLE plt_tenant (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_code VARCHAR(64) NOT NULL COMMENT '租户编码',
    tenant_name VARCHAR(128) NOT NULL COMMENT '租户名称/车行集团名称',
    status VARCHAR(16) NOT NULL COMMENT '租户状态（ACTIVE-正常/SUSPENDED-暂停/EXPIRED-到期）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='租户主表';

CREATE UNIQUE INDEX uk_plt_tenant_code ON plt_tenant (tenant_code);

CREATE TABLE sys_store (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_code VARCHAR(64) NOT NULL COMMENT '门店编码',
    store_name VARCHAR(128) NOT NULL COMMENT '门店名称',
    status VARCHAR(16) NOT NULL COMMENT '门店状态（OPEN-营业/CLOSED-关闭）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='门店主表';

CREATE UNIQUE INDEX uk_sys_store_code ON sys_store (tenant_id, store_code);

CREATE TABLE sys_role (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    role_code VARCHAR(64) NOT NULL COMMENT '角色编码',
    role_name VARCHAR(128) NOT NULL COMMENT '角色名称',
    data_scope VARCHAR(16) NOT NULL COMMENT '数据范围（ALL_TENANT-全集团/REGION-大区/STORE-门店/SELF-仅本人）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='角色表';

CREATE UNIQUE INDEX uk_sys_role_code ON sys_role (tenant_id, role_code);

CREATE TABLE sys_permission (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    perm_code VARCHAR(128) NOT NULL COMMENT '权限编码',
    perm_name VARCHAR(128) NOT NULL COMMENT '权限名称'
) COMMENT='权限项表';

CREATE UNIQUE INDEX uk_sys_permission_code ON sys_permission (tenant_id, perm_code);

CREATE TABLE sys_user (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    username VARCHAR(64) NOT NULL COMMENT '登录用户名',
    password_hash VARCHAR(128) NOT NULL COMMENT '密码哈希',
    real_name VARCHAR(128) NOT NULL COMMENT '真实姓名',
    primary_store_id BIGINT COMMENT '主门店ID',
    status VARCHAR(16) NOT NULL COMMENT '账号状态（ACTIVE-正常/DISABLED-禁用/RESIGNED-离职）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='用户账号表';

CREATE UNIQUE INDEX uk_sys_user_username ON sys_user (tenant_id, username);

CREATE TABLE sys_user_role (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',
    scope_store_id BIGINT NOT NULL COMMENT '角色生效门店ID（0表示全集团）'
) COMMENT='用户角色关联表';

CREATE UNIQUE INDEX uk_sys_user_role ON sys_user_role (tenant_id, user_id, role_id, scope_store_id);

CREATE TABLE sys_user_session (
    token VARCHAR(96) PRIMARY KEY COMMENT '会话令牌',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    current_store_id BIGINT NOT NULL COMMENT '当前门店ID',
    expires_at TIMESTAMP NOT NULL COMMENT '会话过期时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='用户会话表';

CREATE INDEX idx_sys_user_session_user ON sys_user_session (tenant_id, user_id);

CREATE TABLE sys_audit_log (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    category VARCHAR(32) NOT NULL COMMENT '审计分类（WRITE-写操作/SENSITIVE_READ-敏感读/AUTH-认证/APPROVAL-审批）',
    risk_level VARCHAR(32) NOT NULL COMMENT '风险级别（HIGH-高/NORMAL-普通/SENSITIVE_READ-敏感读）',
    operator_id BIGINT NOT NULL COMMENT '操作人用户ID',
    operator_name VARCHAR(128) NOT NULL COMMENT '操作人姓名',
    action VARCHAR(128) NOT NULL COMMENT '操作动作编码',
    target_type VARCHAR(64) COMMENT '审计对象类型',
    target_id BIGINT COMMENT '审计对象ID',
    biz_no VARCHAR(64) COMMENT '关联业务单号',
    vin VARCHAR(32) COMMENT '车架号',
    summary VARCHAR(512) COMMENT '可读操作摘要',
    result VARCHAR(16) NOT NULL COMMENT '执行结果（SUCCESS-成功/FAIL-失败）',
    actor_type VARCHAR(16) NOT NULL DEFAULT 'HUMAN' COMMENT '操作主体类型（HUMAN-人工/AGENT-代理）',
    delegated_by_user_id BIGINT COMMENT '委托人工号（Agent 代理操作时记录）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='全链路审计日志表';

CREATE INDEX idx_audit_target ON sys_audit_log (tenant_id, target_type, target_id, created_at);

CREATE TABLE mst_customer (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    customer_no VARCHAR(64) NOT NULL COMMENT '客户编号',
    customer_name VARCHAR(128) NOT NULL COMMENT '客户姓名/名称',
    mobile VARCHAR(32) NOT NULL COMMENT '手机号',
    id_card_no VARCHAR(32) COMMENT '身份证号',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='客户档案表';

CREATE UNIQUE INDEX uk_mst_customer_no ON mst_customer (tenant_id, customer_no);

CREATE INDEX idx_mst_customer_mobile ON mst_customer (tenant_id, mobile);

CREATE TABLE mst_customer_vehicle (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    customer_id BIGINT NOT NULL COMMENT '当前车主ID',
    vehicle_sku_id BIGINT COMMENT '整车SKU ID（自售车交车时必填，外部收车可为空）',
    brand_name VARCHAR(128) COMMENT '品牌名称快照',
    model_name VARCHAR(160) COMMENT '车型名称快照',
    source_type VARCHAR(32) NOT NULL COMMENT '来源（SELF_SOLD-自售/EXTERNAL-外部收车）',
    sold_store_id BIGINT NOT NULL COMMENT '售出门店ID',
    sold_order_id BIGINT COMMENT '销售订单ID',
    delivered_at TIMESTAMP COMMENT '交车时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='客户车辆档案表';

CREATE UNIQUE INDEX uk_mst_customer_vehicle_vin ON mst_customer_vehicle (tenant_id, vin);

CREATE INDEX idx_mst_customer_vehicle_customer ON mst_customer_vehicle (tenant_id, customer_id);

CREATE INDEX idx_mst_customer_vehicle_sku ON mst_customer_vehicle (tenant_id, vehicle_sku_id);

CREATE TABLE veh_purchase_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起门店ID',
    po_no VARCHAR(64) NOT NULL COMMENT '采购单号',
    supplier_name VARCHAR(128) NOT NULL COMMENT '供应商名称',
    total_amount_cents BIGINT NOT NULL COMMENT '采购总金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '采购单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/PARTIAL_RECEIVED-部分收货/COMPLETED-已完成/CANCELLED-已取消）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='整车采购订单表';

CREATE UNIQUE INDEX uk_veh_purchase_order_no ON veh_purchase_order (tenant_id, po_no);

CREATE INDEX idx_veh_purchase_order_store ON veh_purchase_order (tenant_id, store_id, status);

CREATE TABLE veh_purchase_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    po_id BIGINT NOT NULL COMMENT '采购单ID',
    vehicle_sku_id BIGINT NOT NULL COMMENT '整车SKU ID（逻辑关联 mst_vehicle_sku.id）',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    unit_price_cents BIGINT NOT NULL COMMENT '采购单价（分）',
    status VARCHAR(32) NOT NULL COMMENT '明细状态'
) COMMENT='整车采购订单明细表';

CREATE UNIQUE INDEX uk_veh_purchase_item_vin ON veh_purchase_order_item (tenant_id, vin);

CREATE INDEX idx_veh_purchase_item_po ON veh_purchase_order_item (tenant_id, po_id);

CREATE TABLE veh_vehicle_unit (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '当前归属门店ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    vehicle_sku_id BIGINT NOT NULL COMMENT '整车SKU ID（逻辑关联 mst_vehicle_sku.id）',
    purchase_price_cents BIGINT NOT NULL COMMENT '裸车采购价（分）',
    cert_status VARCHAR(32) NOT NULL DEFAULT 'IN_STORE' COMMENT '合格证状态（NOT_ARRIVED-未到/IN_STORE-在店/PLEDGED-银行质押/REDEEMED-已赎回/HANDED_OVER-已交车主）',
    status VARCHAR(32) NOT NULL COMMENT '车辆状态（IN_TRANSIT-在途/IN_STOCK-在库/TRANSFER_LOCKED-调拨锁定/SALES_LOCKED-销售锁定/PDI_PASSED-PDI合格/DELIVERED-已交车）',
    damage_status VARCHAR(32) NOT NULL COMMENT '质损状态（NONE-无质损/DAMAGED_LOCKED-质损锁定/REPAIRED-已修复）',
    pdi_status VARCHAR(32) NOT NULL COMMENT 'PDI状态（PENDING-待检/PASSED-合格/FAILED-不合格）',
    locked_biz_type VARCHAR(32) COMMENT '锁车业务类型（SALES_ORDER-销售订单/TRANSFER-调拨单）',
    locked_biz_id BIGINT COMMENT '锁车业务ID',
    lock_expire_at TIMESTAMP COMMENT '暂锁超时时间',
    inbound_at TIMESTAMP COMMENT '入库时间（库龄起算点）',
    delivered_at TIMESTAMP COMMENT '交车时间',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号'
) COMMENT='整车在库单元表/VIN';

CREATE UNIQUE INDEX uk_veh_vehicle_vin ON veh_vehicle_unit (tenant_id, vin);

CREATE INDEX idx_veh_vehicle_store_status ON veh_vehicle_unit (tenant_id, store_id, status);

CREATE INDEX idx_veh_vehicle_sku_status ON veh_vehicle_unit (tenant_id, vehicle_sku_id, status);

CREATE INDEX idx_veh_vehicle_lock_expire ON veh_vehicle_unit (status, lock_expire_at);

CREATE INDEX idx_veh_vehicle_cert_status ON veh_vehicle_unit (tenant_id, cert_status);

CREATE TABLE veh_vehicle_txn (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    vehicle_unit_id BIGINT NOT NULL COMMENT '整车在库单元ID（逻辑关联 veh_vehicle_unit.id）',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    txn_type VARCHAR(32) NOT NULL COMMENT '流水类型（INBOUND-入库/PDI-整备/LOCK-锁车/UNLOCK-解锁/TRANSFER_OUT-调出/TRANSFER_IN-调入/DELIVER-交车/STOCK_ADJUST-库存调整）',
    from_status VARCHAR(32) COMMENT '变更前车辆状态',
    to_status VARCHAR(32) NOT NULL COMMENT '变更后车辆状态',
    biz_type VARCHAR(32) COMMENT '业务类型',
    biz_id BIGINT COMMENT '业务ID',
    remark VARCHAR(512) COMMENT '备注',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='整车库存流水表';

CREATE INDEX idx_veh_txn_vehicle ON veh_vehicle_txn (tenant_id, vehicle_unit_id, created_at);

CREATE TABLE sal_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    order_no VARCHAR(64) NOT NULL COMMENT '订单号',
    customer_id BIGINT NOT NULL COMMENT '客户ID',
    sales_consultant_id BIGINT NOT NULL COMMENT '销售顾问ID',
    vehicle_unit_id BIGINT NOT NULL COMMENT '锁定/配车后的VIN车辆单元ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    vehicle_sale_price_cents BIGINT NOT NULL COMMENT '整车成交价（分）',
    paid_amount_cents BIGINT NOT NULL COMMENT '已收金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '订单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/SIGNED-已签约/DEPOSIT_PAID-已付定金/FULL_PAID-已结清/DELIVERY_APPROVED-放车审批通过/DELIVERED-已交车/REFUNDING-退款中/CANCELLED-已取消）',
    order_mode VARCHAR(16) NOT NULL DEFAULT 'SPOT' COMMENT '订单模式（SPOT-现车/PRE_ORDER-期货）',
    payment_method VARCHAR(16) NOT NULL DEFAULT 'FULL' COMMENT '付款方式（FULL-全款/FINANCE-按揭）',
    finance_approval_file_id BIGINT COMMENT '按揭批复函文件ID（逻辑关联 mst_file_object.id）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    delivered_at TIMESTAMP COMMENT '交车时间'
) COMMENT='新车销售订单表';

CREATE UNIQUE INDEX uk_sal_order_no ON sal_order (tenant_id, order_no);

CREATE INDEX idx_sal_order_store_status ON sal_order (tenant_id, store_id, status);

CREATE TABLE sal_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    order_id BIGINT NOT NULL COMMENT '销售订单ID',
    item_type VARCHAR(32) NOT NULL COMMENT '明细类型（VEHICLE-整车/ACCESSORY-精品/FINANCE_FEE-金融服务费/INSURANCE-保险/LICENSE-上牌/OTHER-其他）',
    item_name VARCHAR(128) NOT NULL COMMENT '明细名称',
    amount_cents BIGINT NOT NULL COMMENT '金额（分）',
    is_gift BOOLEAN NOT NULL COMMENT '是否赠送'
) COMMENT='销售订单明细表';

CREATE INDEX idx_sal_order_item_order ON sal_order_item (tenant_id, order_id);

CREATE TABLE sal_delivery_record (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    order_id BIGINT NOT NULL COMMENT '销售订单ID',
    vehicle_unit_id BIGINT NOT NULL COMMENT '整车在库单元ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    customer_vehicle_id BIGINT NOT NULL COMMENT '交车自动建档生成的客户车辆档案ID',
    delivered_by BIGINT NOT NULL COMMENT '交车经办人用户ID',
    delivered_at TIMESTAMP NOT NULL COMMENT '交车时间',
    delivery_approval_id BIGINT COMMENT '放车审批实例ID（逻辑关联 apr_instance.id，用于SPECIAL_DELIVERY例外）',
    certificate_handed_over BOOLEAN NOT NULL DEFAULT FALSE COMMENT '合格证是否已移交',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM，交车时从当前开放账期写入）'
) COMMENT='整车交车记录表';

CREATE UNIQUE INDEX uk_sal_delivery_order ON sal_delivery_record (tenant_id, order_id);

CREATE INDEX idx_sal_delivery_period ON sal_delivery_record (tenant_id, store_id, accounting_period);

CREATE TABLE fin_receivable (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    ar_no VARCHAR(64) NOT NULL COMMENT '应收单号',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型（VEHICLE_SALES-新车销售/WORK_ORDER-维保工单/TRANSFER-跨店调拨）',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    payer_name VARCHAR(128) NOT NULL COMMENT '付款方名称',
    fee_category VARCHAR(32) NOT NULL COMMENT '费用类别（INTENT-意向金/DEPOSIT-定金/DOWN_PAYMENT-首付/LOAN_BALANCE-按揭尾款/BALANCE-尾款/AFTERSALES_SETTLE-售后结算）',
    receivable_cents BIGINT NOT NULL COMMENT '应收金额（分）',
    received_cents BIGINT NOT NULL COMMENT '已收金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '应收状态（UNPAID-未收/PARTIAL_PAID-部分收款/PAID-已结清/REFUNDED-已退款/CLOSED-已关闭）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='应收单表';

CREATE UNIQUE INDEX uk_fin_receivable_no ON fin_receivable (tenant_id, ar_no);

CREATE INDEX idx_fin_receivable_biz ON fin_receivable (tenant_id, biz_type, biz_id);

CREATE TABLE fin_payment_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    pay_order_no VARCHAR(64) NOT NULL COMMENT '支付商户单号',
    ar_id BIGINT NOT NULL COMMENT '关联应收单ID',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    pay_channel VARCHAR(32) NOT NULL COMMENT '支付渠道（AGG_WECHAT-微信聚合支付/AGG_ALIPAY-支付宝聚合支付/POS-刷卡/BANK_TRANSFER-银行转账/CASH-现金）',
    amount_cents BIGINT NOT NULL COMMENT '支付金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '支付状态（INIT-初始化/PAYING-支付中/PENDING_CASHIER_CONFIRM-待出纳复核/SUCCESS-成功/REJECTED-已驳回/FAILED-失败/CLOSED-已关闭）',
    voucher_note VARCHAR(512) COMMENT '线下转账回单备注',
    confirmed_by BIGINT COMMENT '出纳复核人用户ID',
    confirmed_at TIMESTAMP COMMENT '出纳复核时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='支付单表';

CREATE UNIQUE INDEX uk_fin_payment_order_no ON fin_payment_order (tenant_id, pay_order_no);

CREATE INDEX idx_fin_payment_store_status ON fin_payment_order (tenant_id, store_id, status);

CREATE TABLE fin_payment_txn (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    txn_no VARCHAR(64) NOT NULL COMMENT '资金流水号',
    direction VARCHAR(8) NOT NULL COMMENT '资金方向（IN-收款/OUT-付款或退款）',
    pay_channel VARCHAR(32) NOT NULL COMMENT '支付渠道',
    pay_order_id BIGINT NOT NULL COMMENT '关联支付单ID',
    ar_id BIGINT NOT NULL COMMENT '关联应收单ID',
    amount_cents BIGINT NOT NULL COMMENT '交易金额（分）',
    operator_id BIGINT NOT NULL COMMENT '操作人用户ID',
    occurred_at TIMESTAMP NOT NULL COMMENT '资金实际发生时间（业务发生时间）',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM）'
) COMMENT='实收实付流水表';

CREATE UNIQUE INDEX uk_fin_payment_txn_no ON fin_payment_txn (tenant_id, txn_no);

CREATE INDEX idx_fin_payment_txn_occurred ON fin_payment_txn (tenant_id, store_id, occurred_at);

CREATE INDEX idx_fin_payment_txn_period ON fin_payment_txn (tenant_id, store_id, accounting_period);

-- Demo-only seed fragment. Included into db/init/demo/V1__demo_init.sql.
-- Never load this fragment in production.
INSERT INTO plt_tenant (id, tenant_code, tenant_name, status, created_at) VALUES
    (1001, 'TENANT_A', '华东汽车集团', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (1002, 'TENANT_B', '北方汽车集团', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_store (id, tenant_id, store_code, store_name, status, created_at) VALUES
    (1101, 1001, 'A1', 'A1 旗舰店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00'),
    (1102, 1001, 'A2', 'A2 城东店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00'),
    (1103, 1001, 'A3', 'A3 城西店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00'),
    (1201, 1002, 'B1', 'B1 北方店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at) VALUES
    (2001, 1001, 'GROUP_ADMIN', '集团管理员', 'ALL_TENANT', TIMESTAMP '2026-12-18 09:00:00'),
    (2002, 1001, 'SALES_CONSULTANT', '销售顾问', 'SELF', TIMESTAMP '2026-12-18 09:00:00'),
    (2003, 1001, 'STORE_FINANCE', '门店财务', 'STORE', TIMESTAMP '2026-12-18 09:00:00'),
    (2004, 1002, 'SALES_CONSULTANT', '销售顾问', 'SELF', TIMESTAMP '2026-12-18 09:00:00'),
    (2005, 1001, 'STORE_GM', '门店总经理', 'STORE', TIMESTAMP '2026-12-18 09:00:00'),
    (2006, 1001, 'GROUP_FINANCE', '集团财务主管', 'ALL_TENANT', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at) VALUES
    (3001, 1001, 'admin-a', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '王集团', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3002, 1001, 'sales-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '李销售', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3003, 1001, 'cashier-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '陈出纳', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3004, 1002, 'sales-b1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '赵销售', 1201, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3005, 1001, 'gm-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '张店总', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3006, 1001, 'gfinance-a', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '刘财务', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3101, 1001, 3001, 2001, 0),
    (3102, 1001, 3002, 2002, 1101),
    (3103, 1001, 3003, 2003, 1101),
    (3104, 1002, 3004, 2004, 1201),
    (3105, 1001, 3005, 2005, 1101),
    (3107, 1001, 3005, 2005, 1102),
    (3106, 1001, 3006, 2006, 0);

INSERT INTO mst_brand (id, tenant_id, brand_code, brand_name, brand_scope, logo_url, sort_order, status, created_at) VALUES
    (3501, 1001, 'LYNKCO', '领克', 'VEHICLE', NULL, 1, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3502, 1001, 'ZEEKR', '极氪', 'VEHICLE', NULL, 2, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3503, 1001, 'GEELY', '吉利', 'VEHICLE', NULL, 3, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3504, 1001, 'BMW', '宝马', 'VEHICLE', NULL, 4, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3505, 1001, 'BENZ', '奔驰', 'VEHICLE', NULL, 5, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3511, 1002, 'LYNKCO', '领克', 'VEHICLE', NULL, 1, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO mst_vehicle_spu (id, tenant_id, brand_id, spu_code, spu_name, body_type, segment, status, created_at) VALUES
    (3601, 1001, 3501, 'SPU-LYNKCO-03', '领克 03', 'SEDAN', 'B', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3602, 1001, 3502, 'SPU-ZEEKR-001', '极氪 001', 'HATCHBACK', 'C', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3603, 1001, 3503, 'SPU-GEELY-星越L', '吉利 星越L', 'SUV', 'C', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3604, 1001, 3504, 'SPU-BMW-3', '宝马 3 系', 'SEDAN', 'B', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3605, 1001, 3505, 'SPU-BENZ-C', '奔驰 C 级', 'SEDAN', 'B', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3611, 1002, 3511, 'SPU-LYNKCO-08', '领克 08', 'SUV', 'C', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO mst_vehicle_sku
    (id, tenant_id, spu_id, sku_code, sku_name, model_year, fuel_type, trim_name, spec_json,
     msrp_cents, min_retail_price_cents, max_retail_price_cents, approval_status, status, created_at)
VALUES
    (4001, 1001, 3601, 'LYNKCO-03-2026', '领克 03 2026 2.0TD 劲Pro', 2026, 'ICE', '劲Pro', NULL,
     16000000, 14500000, 16000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (4002, 1001, 3602, 'ZEEKR-001-2026', '极氪 001 2026 WE 版', 2026, 'EV', 'WE 版', NULL,
     26900000, 25000000, 26900000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (4003, 1001, 3603, 'GEELY-XINGYUE-2026', '吉利 星越L 2026 2.0T 豪华型', 2026, 'ICE', '豪华型', NULL,
     16000000, 14500000, 16000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (4004, 1001, 3604, 'BMW-325LI-2026', '宝马 325Li 2026 M 运动套装', 2026, 'ICE', 'M 运动套装', NULL,
     34000000, 29000000, 34000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (4005, 1001, 3605, 'BENZ-C260L-2026', '奔驰 C 260 L 2026 运动版', 2026, 'ICE', '运动版', NULL,
     36500000, 31000000, 36500000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (4011, 1002, 3611, 'LYNKCO-08-2026', '领克 08 2026 EM-P 长续航', 2026, 'PHEV', '长续航', NULL,
     22000000, 20000000, 22000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_store_brand (id, tenant_id, store_id, brand_id, status, created_at) VALUES
    (3701, 1001, 1101, 3501, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3702, 1001, 1101, 3502, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3703, 1001, 1101, 3503, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3704, 1001, 1101, 3504, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3705, 1001, 1101, 3505, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3706, 1001, 1102, 3501, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3707, 1001, 1102, 3504, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3708, 1001, 1103, 3505, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3709, 1002, 1201, 3511, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO veh_vehicle_unit
    (id, tenant_id, store_id, vin, vehicle_sku_id, purchase_price_cents, cert_status, status, damage_status, pdi_status,
     inbound_at, version)
VALUES
    (5001, 1001, 1101, 'VIN-LYNKCO-03-001', 4001, 14500000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5002, 1001, 1101, 'VIN-ZEEKR-001-001', 4002, 25000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5003, 1001, 1101, 'VIN-BMW-325-001', 4004, 29000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5004, 1001, 1101, 'VIN-BENZ-C260-001', 4005, 31000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5005, 1001, 1101, 'VIN-GEELY-XY-001', 4003, 14500000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5006, 1001, 1102, 'VIN-LYNKCO-03-002', 4001, 14500000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5007, 1001, 1102, 'VIN-BMW-325-002', 4004, 29000000, 'PLEDGED', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5008, 1001, 1103, 'VIN-BENZ-C260-002', 4005, 31000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5101, 1002, 1201, 'VIN-LYNKCO-08-001', 4011, 20000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5102, 1002, 1201, 'VIN-LYNKCO-08-002', 4011, 20000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0);

INSERT INTO mst_customer (id, tenant_id, customer_no, customer_name, mobile, id_card_no, created_at) VALUES
    (6001, 1001, 'CUS-A-001', '周先生', '13800001001', '330102199001011234', TIMESTAMP '2026-12-18 09:00:00'),
    (6002, 1001, 'CUS-A-002', '吴女士', '13800001002', '330102199202022345', TIMESTAMP '2026-12-18 09:00:00'),
    (6003, 1001, 'CUS-A-003', '孙先生', '13800001003', '330102198803033456', TIMESTAMP '2026-12-18 09:00:00'),
    (6101, 1002, 'CUS-B-001', '郑先生', '13900002001', '110102198804044567', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO apr_rule
    (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at)
VALUES
    (8001, 1001, 0, 'SPECIAL_DELIVERY', '交车特批（店长 + 财务）', NULL,
     '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"STORE_FINANCE"}]',
     1, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sal_order
    (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin,
     vehicle_sale_price_cents, paid_amount_cents, status, created_at, delivered_at)
VALUES
    (7101, 1001, 1101, 'SO-DEMO-SIGNED-001', 6003, 3002, 5005, 'VIN-GEELY-XY-001',
     16000000, 0, 'SIGNED', TIMESTAMP '2026-12-18 09:05:00', NULL);

UPDATE veh_vehicle_unit SET status = 'SALES_LOCKED', locked_biz_type = 'SALES_ORDER', locked_biz_id = 7101 WHERE id = 5005;

INSERT INTO fin_receivable
    (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category,
     receivable_cents, received_cents, status, created_at)
VALUES
    (9401, 1001, 1101, 'AR-7101-BALANCE', 'VEHICLE_SALES', 7101, '孙先生', 'BALANCE',
     16000000, 0, 'UNPAID', TIMESTAMP '2026-12-18 09:05:00');

INSERT INTO sal_order_item
    (id, tenant_id, store_id, order_id, item_type, item_name, amount_cents, is_gift)
VALUES
    (9451, 1001, 1101, 7101, 'VEHICLE', 'VIN-GEELY-XY-001', 16000000, FALSE);

INSERT INTO ext_esign_contract
    (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id, provider,
     ext_flow_id, sign_status, signed_file_id, signed_at, created_at)
VALUES
    (9001, 1001, 1101, 'CONTRACT-A-2026-0001', 'MAIN', 'VEHICLE_SALES', 7101, 'DEMO_ESIGN',
     NULL, 'SIGNED', NULL, TIMESTAMP '2026-12-18 09:10:00', TIMESTAMP '2026-12-18 09:05:00');

INSERT INTO fin_accounting_period
    (id, tenant_id, store_id, period_month, status, closed_by, closed_at, reopen_approval_id, reopen_reason, created_at)
VALUES
    (9101, 1001, 1101, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00'),
    (9102, 1001, 1102, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00'),
    (9103, 1001, 1103, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00'),
    (9104, 1001, 1101, '2026-11', 'CLOSED', 3001, TIMESTAMP '2026-12-01 09:00:00', NULL, NULL, TIMESTAMP '2026-11-01 09:00:00'),
    (9105, 1001, 1101, '2026-10', 'CLOSED', 3001, TIMESTAMP '2026-11-01 09:00:00', NULL, NULL, TIMESTAMP '2026-10-01 09:00:00'),
    (9111, 1002, 1201, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO fin_vehicle_cost_item
    (id, tenant_id, store_id, vehicle_unit_id, vin, cost_type, direction, amount_cents,
     biz_occurred_at, accounting_period, biz_type, biz_id, remark, created_at)
VALUES
    (9201, 1001, 1101, 5001, 'VIN-LYNKCO-03-001', 'PURCHASE', 'ADD', 14500000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5001, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9202, 1001, 1101, 5001, 'VIN-LYNKCO-03-001', 'OEM_REBATE', 'DEDUCT', 500000,
     TIMESTAMP '2026-12-18 10:00:00', '2026-12', 'REBATE', 9202, '演示主机厂返利', TIMESTAMP '2026-12-18 10:00:00'),
    (9203, 1001, 1101, 5002, 'VIN-ZEEKR-001-001', 'PURCHASE', 'ADD', 25000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5002, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9204, 1001, 1101, 5003, 'VIN-BMW-325-001', 'PURCHASE', 'ADD', 29000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5003, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9205, 1001, 1101, 5004, 'VIN-BENZ-C260-001', 'PURCHASE', 'ADD', 31000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5004, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9206, 1001, 1101, 5005, 'VIN-GEELY-XY-001', 'PURCHASE', 'ADD', 14500000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5005, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9207, 1001, 1102, 5006, 'VIN-LYNKCO-03-002', 'PURCHASE', 'ADD', 14500000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5006, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9208, 1001, 1102, 5007, 'VIN-BMW-325-002', 'PURCHASE', 'ADD', 29000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5007, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9209, 1001, 1103, 5008, 'VIN-BENZ-C260-002', 'PURCHASE', 'ADD', 31000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5008, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9211, 1002, 1201, 5101, 'VIN-LYNKCO-08-001', 'PURCHASE', 'ADD', 20000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5101, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00'),
    (9212, 1002, 1201, 5102, 'VIN-LYNKCO-08-002', 'PURCHASE', 'ADD', 20000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5102, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00');

INSERT INTO veh_vehicle_txn
    (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status, to_status,
     biz_type, biz_id, remark, created_at)
SELECT 9300 + id, tenant_id, store_id, id, vin, 'INBOUND', NULL, 'IN_STOCK',
       'VEHICLE_INBOUND', id, '演示期初入库', inbound_at
FROM veh_vehicle_unit
WHERE id IN (5001, 5002, 5003, 5004, 5006, 5007, 5008, 5101, 5102);

INSERT INTO veh_vehicle_txn
    (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status, to_status,
     biz_type, biz_id, remark, created_at)
VALUES
    (9805, 1001, 1101, 5005, 'VIN-GEELY-XY-001', 'LOCK', 'IN_STOCK', 'SALES_LOCKED',
     'SALES_ORDER', 7101, '演示签约锁车', TIMESTAMP '2026-12-18 09:05:00');
