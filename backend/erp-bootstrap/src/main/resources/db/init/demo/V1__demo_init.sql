-- Generated demo baseline: common schema plus demo seed. Do not edit manually.

-- Flyway baseline schema for fresh databases (ADR-007 final model).
-- Flattened single V1 baseline: 82 business tables, logical references only, no auto-increment columns.
-- Every table and column carries a Chinese COMMENT; every table has NOT NULL created_at/updated_at.
-- Do not modify this file once the first production release has shipped; append V2+ migrations instead.

-- ---------------------------------------------------------------------------
-- 平台运营域（erp-platform，平台级）
-- ---------------------------------------------------------------------------

CREATE TABLE plt_tenant (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_code VARCHAR(64) NOT NULL COMMENT '租户编码',
    tenant_name VARCHAR(128) NOT NULL COMMENT '租户名称/车行集团名称',
    status VARCHAR(16) NOT NULL COMMENT '租户状态（ACTIVE-正常/SUSPENDED-暂停/EXPIRED-到期）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    logo_url VARCHAR(512) COMMENT '集团标志URL（站内路径或外链，可空）',
    theme_color VARCHAR(16) COMMENT '集团主题主色（#RRGGBB，可空）',
    contact_name VARCHAR(64) COMMENT '联系人姓名',
    contact_mobile VARCHAR(32) COMMENT '联系人手机号',
    plan_id BIGINT COMMENT '套餐ID（逻辑关联 plt_tenant_plan.id）',
    max_stores INT COMMENT '允许开通门店数上限',
    max_users INT COMMENT '允许开通用户数上限',
    expired_at DATETIME(3) COMMENT '租户服务到期时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='租户主表';

CREATE UNIQUE INDEX uk_plt_tenant_code ON plt_tenant (tenant_code);

CREATE TABLE plt_tenant_plan (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    plan_code VARCHAR(64) NOT NULL COMMENT '套餐编码',
    plan_name VARCHAR(128) NOT NULL COMMENT '套餐名称',
    default_max_stores INT NOT NULL COMMENT '默认门店数上限',
    default_max_users INT NOT NULL COMMENT '默认用户数上限',
    feature_flags_json JSON COMMENT '功能开关配置JSON',
    status VARCHAR(16) NOT NULL COMMENT '套餐状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='租户套餐表';

CREATE UNIQUE INDEX uk_plt_tenant_plan_code ON plt_tenant_plan (plan_code);

CREATE TABLE plt_platform_user (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    username VARCHAR(64) NOT NULL COMMENT '平台账号登录名',
    password_hash VARCHAR(128) NOT NULL COMMENT '平台账号密码哈希',
    real_name VARCHAR(128) NOT NULL COMMENT '平台账号姓名',
    status VARCHAR(16) NOT NULL COMMENT '平台账号状态（ACTIVE-正常/DISABLED-禁用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='平台运营账号表';

CREATE UNIQUE INDEX uk_plt_platform_user_username ON plt_platform_user (username);

CREATE TABLE plt_platform_session (
    token VARCHAR(96) PRIMARY KEY COMMENT '平台会话令牌',
    platform_user_id BIGINT NOT NULL COMMENT '平台账号ID',
    expires_at DATETIME(3) NOT NULL COMMENT '过期时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='平台运营会话表';

CREATE INDEX idx_plt_platform_session_user ON plt_platform_session (platform_user_id);

CREATE TABLE plt_support_grant (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    target_tenant_id BIGINT NOT NULL COMMENT '被授权排查的目标租户ID',
    granted_by_user_id BIGINT NOT NULL COMMENT '发起授权的租户管理员用户ID',
    platform_user_id BIGINT COMMENT '获授权的平台运维用户ID（授权使用时回填）',
    grant_scope VARCHAR(32) NOT NULL COMMENT '授权范围（READ_ONLY-只读/LIMITED_WRITE-受限写入）',
    reason VARCHAR(512) NOT NULL COMMENT '授权原因',
    status VARCHAR(16) NOT NULL COMMENT '授权状态（ACTIVE-生效/REVOKED-已撤销/EXPIRED-已过期）',
    expires_at DATETIME(3) NOT NULL COMMENT '授权到期时间',
    revoked_at DATETIME(3) COMMENT '撤销时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='平台限时技术支持授权表';

CREATE INDEX idx_plt_support_grant_tenant ON plt_support_grant (target_tenant_id, status, expires_at);

CREATE TABLE plt_support_session (
    token VARCHAR(96) PRIMARY KEY COMMENT '支持会话令牌',
    platform_user_id BIGINT NOT NULL COMMENT '平台运维用户ID',
    grant_id BIGINT NOT NULL COMMENT '授权单ID',
    target_tenant_id BIGINT NOT NULL COMMENT '目标租户ID',
    expires_at DATETIME(3) NOT NULL COMMENT '过期时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='平台技术支持临时会话表';

CREATE INDEX idx_plt_support_session_grant ON plt_support_session (grant_id);

CREATE TABLE plt_audit_log (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    platform_user_id BIGINT COMMENT '平台账号ID（租户端发起撤销时可为空）',
    platform_user_name VARCHAR(128) NOT NULL COMMENT '平台账号名称或租户端操作人标识',
    action VARCHAR(128) NOT NULL COMMENT '操作动作编码',
    target_tenant_id BIGINT COMMENT '目标租户ID',
    target_type VARCHAR(64) COMMENT '操作对象类型',
    target_id BIGINT COMMENT '操作对象ID',
    summary VARCHAR(512) COMMENT '可读操作摘要',
    result VARCHAR(16) NOT NULL COMMENT '执行结果（SUCCESS-成功/FAIL-失败）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='平台运营审计日志表';

CREATE INDEX idx_plt_audit_tenant ON plt_audit_log (target_tenant_id, created_at);
CREATE INDEX idx_plt_audit_user ON plt_audit_log (platform_user_id, created_at);

-- ---------------------------------------------------------------------------
-- 组织架构、角色权限与安全基础设施域（erp-iam / erp-infra）
-- ---------------------------------------------------------------------------

CREATE TABLE sys_store (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_code VARCHAR(64) NOT NULL COMMENT '门店编码',
    store_name VARCHAR(128) NOT NULL COMMENT '门店名称',
    status VARCHAR(16) NOT NULL COMMENT '门店状态（OPEN-营业/CLOSED-关闭）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='门店主表';

CREATE UNIQUE INDEX uk_sys_store_code ON sys_store (tenant_id, store_code);

CREATE TABLE sys_role (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    role_code VARCHAR(64) NOT NULL COMMENT '角色编码',
    role_name VARCHAR(128) NOT NULL COMMENT '角色名称',
    data_scope VARCHAR(16) NOT NULL COMMENT '数据范围（ALL_TENANT-全集团/REGION-大区/STORE-门店/SELF-仅本人）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='角色表';

CREATE UNIQUE INDEX uk_sys_role_code ON sys_role (tenant_id, role_code);

CREATE TABLE sys_permission (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    perm_code VARCHAR(128) NOT NULL COMMENT '权限编码',
    perm_name VARCHAR(128) NOT NULL COMMENT '权限名称',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    token_version INT NOT NULL DEFAULT 1 COMMENT '令牌版本号（递增后旧令牌立即失效）',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='用户账号表';

CREATE UNIQUE INDEX uk_sys_user_username ON sys_user (tenant_id, username);

CREATE TABLE sys_user_role (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',
    scope_store_id BIGINT NOT NULL COMMENT '角色生效门店ID（0表示全集团）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='用户角色关联表';

CREATE UNIQUE INDEX uk_sys_user_role ON sys_user_role (tenant_id, user_id, role_id, scope_store_id);

CREATE TABLE sys_user_session (
    token VARCHAR(96) PRIMARY KEY COMMENT '会话令牌',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    current_store_id BIGINT NOT NULL COMMENT '当前门店ID',
    expires_at DATETIME(3) NOT NULL COMMENT '会话过期时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    jti VARCHAR(64) COMMENT '最新 Access Token 的 JTI',
    refresh_jti VARCHAR(64) COMMENT 'Refresh Token 的 JTI',
    refresh_token_hash VARCHAR(128) COMMENT 'Refresh Token 的 SHA-256 哈希',
    refresh_expires_at DATETIME(3) COMMENT 'Refresh Token 过期时间',
    revoked_at DATETIME(3) COMMENT '会话撤销时间（登出或强制踢下线）',
    last_used_at DATETIME(3) COMMENT '会话最近使用时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='用户会话表';

CREATE INDEX idx_sys_user_session_active ON sys_user_session (tenant_id, user_id, revoked_at);
CREATE INDEX idx_sys_user_session_refresh ON sys_user_session (tenant_id, refresh_jti);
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
    client_ip VARCHAR(64) NULL COMMENT '来源客户端IP',
    trace_id VARCHAR(64) NULL COMMENT '链路追踪ID',
    changed_fields_json JSON NULL COMMENT '高危变更字段前后对比JSON',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='全链路审计日志表';

CREATE INDEX idx_audit_target ON sys_audit_log (tenant_id, target_type, target_id, created_at);
CREATE INDEX idx_audit_vin ON sys_audit_log (tenant_id, vin, created_at);
CREATE INDEX idx_audit_tenant_created ON sys_audit_log (tenant_id, created_at);
CREATE INDEX idx_audit_store_created ON sys_audit_log (tenant_id, store_id, created_at);

CREATE TABLE sys_outbox_event (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    event_type VARCHAR(64) NOT NULL COMMENT '领域事件类型',
    biz_key VARCHAR(128) NOT NULL COMMENT '业务幂等键',
    payload_json JSON NOT NULL COMMENT '事件载荷JSON',
    status VARCHAR(16) NOT NULL COMMENT '发送状态（PENDING-待发送/PROCESSING-发送中/SENT-已发送/DEAD_LETTER-死信）',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '已重试次数',
    max_retries INT NOT NULL DEFAULT 5 COMMENT '最大重试次数',
    next_retry_at DATETIME(3) COMMENT '下次重试时间',
    last_error VARCHAR(512) COMMENT '最近一次失败原因',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='事务消息发件箱表';

CREATE INDEX idx_sys_outbox_biz ON sys_outbox_event (tenant_id, biz_key);
CREATE INDEX idx_sys_outbox_status ON sys_outbox_event (status, next_retry_at);

-- ---------------------------------------------------------------------------
-- 主数据域（erp-master，租户级集团共享）
-- ---------------------------------------------------------------------------

CREATE TABLE mst_brand (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    brand_code VARCHAR(64) NOT NULL COMMENT '品牌编码（租户内唯一，创建后不可修改）',
    brand_name VARCHAR(128) NOT NULL COMMENT '品牌名称',
    brand_scope VARCHAR(32) NOT NULL COMMENT '品牌适用范围（VEHICLE-整车/PART-配件/BOTH-整车与配件）',
    logo_url VARCHAR(512) COMMENT '品牌Logo地址',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '展示排序号（越小越靠前）',
    status VARCHAR(32) NOT NULL COMMENT '品牌状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件SKU主表';

CREATE UNIQUE INDEX uk_mst_part_sku_code ON mst_part_sku (tenant_id, sku_code);
CREATE INDEX idx_mst_part_sku_name ON mst_part_sku (tenant_id, sku_name);
CREATE INDEX idx_mst_part_sku_oem ON mst_part_sku (tenant_id, oem_part_no);
CREATE INDEX idx_mst_part_sku_spu ON mst_part_sku (tenant_id, spu_id, status);

CREATE TABLE mst_warehouse (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '所属门店ID',
    warehouse_code VARCHAR(64) NOT NULL COMMENT '仓库编码',
    warehouse_name VARCHAR(128) NOT NULL COMMENT '仓库名称',
    warehouse_type VARCHAR(32) NOT NULL COMMENT '仓库类型（VEHICLE-整车/PART-配件）',
    address VARCHAR(256) COMMENT '仓库地址',
    status VARCHAR(32) NOT NULL COMMENT '状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='仓库主表';

CREATE UNIQUE INDEX uk_mst_warehouse_code ON mst_warehouse (tenant_id, store_id, warehouse_code);
CREATE INDEX idx_mst_warehouse_store ON mst_warehouse (tenant_id, store_id, warehouse_type, status);

CREATE TABLE mst_supplier (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    supplier_code VARCHAR(64) NOT NULL COMMENT '供应商编码（租户内唯一）',
    supplier_name VARCHAR(128) NOT NULL COMMENT '供应商名称',
    status VARCHAR(16) NOT NULL COMMENT '供应商状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='供应商主表';

CREATE UNIQUE INDEX uk_mst_supplier_code ON mst_supplier (tenant_id, supplier_code);
CREATE INDEX idx_mst_supplier_status ON mst_supplier (tenant_id, status);

CREATE TABLE mst_store_sku_price (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    sku_type VARCHAR(32) NOT NULL COMMENT 'SKU类型（VEHICLE_SKU-整车SKU/PART_SKU-配件SKU/BUNDLE-组合套餐）',
    sku_id BIGINT NOT NULL COMMENT 'SKU主键ID',
    store_retail_price_cents BIGINT NOT NULL COMMENT '门店零售价（分）',
    status VARCHAR(32) NOT NULL COMMENT '状态（ACTIVE-生效/INACTIVE-停用）',
    updated_by BIGINT NOT NULL COMMENT '最后修改人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='门店SKU限价与自主定价表';

CREATE UNIQUE INDEX uk_mst_store_sku_price_key ON mst_store_sku_price (tenant_id, store_id, sku_type, sku_id);
CREATE INDEX idx_mst_store_sku_price_sku ON mst_store_sku_price (tenant_id, sku_type, sku_id, status);

CREATE TABLE mst_customer (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    customer_no VARCHAR(64) NOT NULL COMMENT '客户编号',
    customer_name VARCHAR(128) NOT NULL COMMENT '客户姓名/名称',
    mobile VARCHAR(256) NOT NULL COMMENT '手机号（AES-256-GCM 密文，兼容历史明文）',
    id_card_no VARCHAR(256) COMMENT '身份证号（AES-256-GCM 密文，兼容历史明文）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    customer_type VARCHAR(32) NOT NULL DEFAULT 'INDIVIDUAL' COMMENT '客户类型（INDIVIDUAL-个人/ENTERPRISE-企业）',
    birthday DATE COMMENT '客户生日',
    source_store_id BIGINT COMMENT '首次获客门店ID',
    first_channel_id BIGINT COMMENT '首次获客渠道ID',
    first_campaign_id BIGINT COMMENT '首次获客活动ID',
    referrer_customer_id BIGINT COMMENT '转介绍客户ID',
    do_not_disturb BOOLEAN NOT NULL DEFAULT FALSE COMMENT '免打扰或退订标记',
    mobile_hash VARCHAR(128) COMMENT '手机号 HMAC-SHA256 盲索引（精确查重）',
    id_card_hash VARCHAR(128) COMMENT '身份证号 HMAC-SHA256 盲索引（精确查重）',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='客户档案表';

CREATE UNIQUE INDEX uk_mst_customer_no ON mst_customer (tenant_id, customer_no);
CREATE INDEX idx_mst_customer_first_channel ON mst_customer (tenant_id, first_channel_id);
CREATE INDEX idx_mst_customer_id_card_hash ON mst_customer (tenant_id, id_card_hash);
CREATE INDEX idx_mst_customer_mobile ON mst_customer (tenant_id, mobile);
CREATE INDEX idx_mst_customer_mobile_hash ON mst_customer (tenant_id, mobile_hash);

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
    delivered_at DATETIME(3) COMMENT '交车时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    last_service_store_id BIGINT COMMENT '最近一次维保门店ID',
    last_service_at DATETIME(3) COMMENT '最近一次维保时间',
    last_service_mileage_km BIGINT COMMENT '最近一次维保进厂里程（公里）',
    insurance_expire_at DATE COMMENT '保险到期日期',
    first_reg_date DATE COMMENT '首次登记日期',
    avg_daily_km DECIMAL(8, 2) COMMENT '推算日均里程（公里）',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='客户车辆档案表';

CREATE UNIQUE INDEX uk_mst_customer_vehicle_vin ON mst_customer_vehicle (tenant_id, vin);
CREATE INDEX idx_mst_customer_vehicle_customer ON mst_customer_vehicle (tenant_id, customer_id);
CREATE INDEX idx_mst_customer_vehicle_sku ON mst_customer_vehicle (tenant_id, vehicle_sku_id);

CREATE TABLE sys_store_brand (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID（逻辑关联 sys_store.id）',
    brand_id BIGINT NOT NULL COMMENT '品牌ID（逻辑关联 mst_brand.id）',
    status VARCHAR(32) NOT NULL COMMENT '授权状态（ACTIVE-有效/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='门店授权品牌关系表';

CREATE UNIQUE INDEX uk_sys_store_brand ON sys_store_brand (tenant_id, store_id, brand_id);
CREATE INDEX idx_sys_store_brand_status ON sys_store_brand (tenant_id, brand_id, status);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='文件对象表';

CREATE UNIQUE INDEX uk_mst_file_object_key ON mst_file_object (tenant_id, object_key);
CREATE INDEX idx_mst_file_object_biz ON mst_file_object (tenant_id, biz_type, biz_id);

-- ---------------------------------------------------------------------------
-- 外部集成域（erp-integration）
-- ---------------------------------------------------------------------------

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
    signed_at DATETIME(3) COMMENT '签署完成时间',
    sent_at DATETIME(3) COMMENT '发起签署时间',
    expires_at DATETIME(3) COMMENT '签署截止时间（对应 EXPIRED 状态）',
    voided_at DATETIME(3) COMMENT '作废时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='电子签章合同表';

CREATE UNIQUE INDEX uk_ext_esign_contract_no ON ext_esign_contract (tenant_id, contract_no);
CREATE INDEX idx_ext_esign_contract_biz ON ext_esign_contract (tenant_id, biz_type, biz_id);
CREATE INDEX idx_ext_esign_contract_flow ON ext_esign_contract (tenant_id, ext_flow_id);
CREATE INDEX idx_ext_esign_contract_signed ON ext_esign_contract (tenant_id, store_id, signed_at);

-- ---------------------------------------------------------------------------
-- 轻量审批引擎域（erp-approval）
-- ---------------------------------------------------------------------------

CREATE TABLE apr_rule (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID（0表示全集团默认规则）',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型（SALES_DISCOUNT/REFUND/VEHICLE_TRANSFER/PURCHASE/SPECIAL_DELIVERY/AFTER_DISCOUNT/STOCK_ADJUST/SKU_CATALOG_CHANGE/HR_PERFORMANCE）',
    rule_name VARCHAR(128) NOT NULL COMMENT '规则名称',
    condition_json JSON COMMENT '条件JSON（如金额阈值/让利比例）',
    steps_json JSON COMMENT '审批步骤JSON（按序审批角色列表）',
    priority INT NOT NULL DEFAULT 0 COMMENT '优先级',
    status VARCHAR(32) NOT NULL COMMENT '状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    finished_at DATETIME(3) COMMENT '完成时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    cancel_reason VARCHAR(512) COMMENT '撤回/取消/驳回原因',
    cancelled_by BIGINT COMMENT '撤回/取消/驳回操作人ID'
) COMMENT='审批实例表';

CREATE INDEX idx_apr_instance_biz ON apr_instance (tenant_id, biz_type, biz_id);
CREATE INDEX idx_apr_instance_store_status ON apr_instance (tenant_id, store_id, status, created_at);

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
    acted_at DATETIME(3) COMMENT '审批操作时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='审批任务表';

CREATE INDEX idx_apr_task_assignee ON apr_task (tenant_id, assignee_user_id, action);
CREATE INDEX idx_apr_task_instance ON apr_task (tenant_id, instance_id, step_no);

-- ---------------------------------------------------------------------------
-- 整车进销存与跨店调拨域（erp-vehicle）
-- ---------------------------------------------------------------------------

CREATE TABLE veh_purchase_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '发起门店ID',
    po_no VARCHAR(64) NOT NULL COMMENT '采购单号',
    supplier_name VARCHAR(128) NOT NULL COMMENT '供应商名称',
    total_amount_cents BIGINT NOT NULL COMMENT '采购总金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '采购单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/PARTIAL_RECEIVED-部分收货/COMPLETED-已完成/CANCELLED-已取消）',
    approved_at DATETIME(3) NULL COMMENT '审批通过时间',
    expected_arrival_date DATE NULL COMMENT '预计到车日期（在途逾期预警）',
    completed_at DATETIME(3) NULL COMMENT '全部入库完成时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='整车采购订单表';

CREATE UNIQUE INDEX uk_veh_purchase_order_no ON veh_purchase_order (tenant_id, po_no);
CREATE INDEX idx_veh_purchase_order_store ON veh_purchase_order (tenant_id, store_id, status);
CREATE INDEX idx_veh_purchase_order_approved ON veh_purchase_order (tenant_id, store_id, approved_at);
CREATE INDEX idx_veh_purchase_order_expected_arrival ON veh_purchase_order (tenant_id, store_id, expected_arrival_date);
CREATE INDEX idx_veh_purchase_order_completed ON veh_purchase_order (tenant_id, store_id, completed_at);

CREATE TABLE veh_purchase_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    po_id BIGINT NOT NULL COMMENT '采购单ID',
    vehicle_sku_id BIGINT NOT NULL COMMENT '整车SKU ID（逻辑关联 mst_vehicle_sku.id）',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    unit_price_cents BIGINT NOT NULL COMMENT '采购单价（分）',
    status VARCHAR(32) NOT NULL COMMENT '明细状态',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    lock_expire_at DATETIME(3) COMMENT '暂锁超时时间',
    inbound_at DATETIME(3) COMMENT '入库时间（库龄起算点）',
    delivered_at DATETIME(3) COMMENT '交车时间',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='整车在库单元表/VIN';

CREATE UNIQUE INDEX uk_veh_vehicle_vin ON veh_vehicle_unit (tenant_id, vin);
CREATE INDEX idx_veh_vehicle_cert_status ON veh_vehicle_unit (tenant_id, cert_status);
CREATE INDEX idx_veh_vehicle_lock_expire ON veh_vehicle_unit (status, lock_expire_at);
CREATE INDEX idx_veh_vehicle_sku_status ON veh_vehicle_unit (tenant_id, vehicle_sku_id, status);
CREATE INDEX idx_veh_vehicle_store_status ON veh_vehicle_unit (tenant_id, store_id, status);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='整车库存流水表';

CREATE INDEX idx_veh_txn_vehicle ON veh_vehicle_txn (tenant_id, vehicle_unit_id, created_at);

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
    approved_at DATETIME(3) NULL COMMENT '审批通过时间',
    shipped_at DATETIME(3) COMMENT '调出方发车时间',
    received_at DATETIME(3) COMMENT '调入方收车时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    created_by BIGINT NOT NULL COMMENT '创建人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='整车跨店调拨单表';

CREATE UNIQUE INDEX uk_veh_transfer_order_no ON veh_transfer_order (tenant_id, transfer_no);
CREATE INDEX idx_veh_transfer_order_from ON veh_transfer_order (tenant_id, from_store_id, status);
CREATE INDEX idx_veh_transfer_order_to ON veh_transfer_order (tenant_id, to_store_id, status);
CREATE INDEX idx_veh_transfer_order_approved ON veh_transfer_order (tenant_id, store_id, approved_at);
CREATE INDEX idx_veh_transfer_order_shipped ON veh_transfer_order (tenant_id, store_id, shipped_at);
CREATE INDEX idx_veh_transfer_order_received ON veh_transfer_order (tenant_id, store_id, received_at);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    stocktake_date DATE NOT NULL COMMENT '盘点基准日期',
    created_by BIGINT NOT NULL COMMENT '创建人用户ID',
    completed_by BIGINT COMMENT '完成人用户ID',
    completed_at DATETIME(3) COMMENT '完成时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='整车库存盲盘单表';

CREATE UNIQUE INDEX uk_veh_stocktake_order_no ON veh_stocktake_order (tenant_id, stocktake_no);
CREATE INDEX idx_veh_stocktake_order_store ON veh_stocktake_order (tenant_id, store_id, status);
CREATE INDEX idx_veh_stocktake_order_date ON veh_stocktake_order (tenant_id, store_id, stocktake_date);
CREATE INDEX idx_veh_stocktake_order_completed ON veh_stocktake_order (tenant_id, store_id, completed_at);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='整车库存盲盘明细表';

CREATE INDEX idx_veh_stocktake_item_order ON veh_stocktake_order_item (tenant_id, stocktake_id);
CREATE INDEX idx_veh_stocktake_item_vin ON veh_stocktake_order_item (tenant_id, vin);

-- ---------------------------------------------------------------------------
-- 新车销售域（erp-sales）
-- ---------------------------------------------------------------------------

CREATE TABLE sal_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    order_no VARCHAR(64) NOT NULL COMMENT '订单号',
    customer_id BIGINT NOT NULL COMMENT '客户ID',
    sales_consultant_id BIGINT NOT NULL COMMENT '销售顾问ID',
    vehicle_unit_id BIGINT COMMENT '锁定/配车后的VIN车辆单元ID（期货未配车时为空）',
    vin VARCHAR(32) COMMENT '车架号（期货未配车时为空）',
    vehicle_sale_price_cents BIGINT NOT NULL COMMENT '整车成交价（分）',
    paid_amount_cents BIGINT NOT NULL COMMENT '已收金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '订单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/SIGNED-已签约/DEPOSIT_PAID-已付定金/FULL_PAID-已结清/DELIVERY_APPROVED-放车审批通过/DELIVERED-已交车/REFUNDING-退款中/CANCELLED-已取消）',
    order_mode VARCHAR(16) NOT NULL DEFAULT 'SPOT' COMMENT '订单模式（SPOT-现车/PRE_ORDER-期货）',
    payment_method VARCHAR(16) NOT NULL DEFAULT 'FULL' COMMENT '付款方式（FULL-全款/FINANCE-按揭）',
    finance_approval_file_id BIGINT COMMENT '按揭批复函文件ID（逻辑关联 mst_file_object.id）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    signed_at DATETIME(3) NULL COMMENT '订单签约时间（下单口径）',
    deposit_paid_at DATETIME(3) NULL COMMENT '定金到账时间',
    full_paid_at DATETIME(3) NULL COMMENT '车款结清时间',
    delivery_approved_at DATETIME(3) NULL COMMENT '放车审批通过时间',
    expected_delivery_date DATE NULL COMMENT '约定交车日期（期货配车/逾期跟进）',
    cancelled_at DATETIME(3) NULL COMMENT '取消/退订完成时间',
    delivered_at DATETIME(3) COMMENT '交车时间',
    lead_id BIGINT COMMENT '关联线索ID',
    source_channel_id BIGINT COMMENT '成交归因渠道ID',
    source_campaign_id BIGINT COMMENT '成交归因活动ID',
    referrer_customer_id BIGINT COMMENT '转介绍客户ID',
    vehicle_sku_id BIGINT COMMENT '整车SKU ID（期货下单时必填，配车后仍保留）',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='新车销售订单表';

CREATE UNIQUE INDEX uk_sal_order_no ON sal_order (tenant_id, order_no);
CREATE INDEX idx_sal_order_lead ON sal_order (tenant_id, lead_id);
CREATE INDEX idx_sal_order_sku ON sal_order (tenant_id, vehicle_sku_id, status);
CREATE INDEX idx_sal_order_source_channel ON sal_order (tenant_id, source_channel_id, created_at);
CREATE INDEX idx_sal_order_store_status ON sal_order (tenant_id, store_id, status);
CREATE INDEX idx_sal_order_signed ON sal_order (tenant_id, store_id, signed_at);
CREATE INDEX idx_sal_order_expected_delivery ON sal_order (tenant_id, store_id, expected_delivery_date);
CREATE INDEX idx_sal_order_delivered ON sal_order (tenant_id, store_id, delivered_at);

CREATE TABLE sal_order_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    order_id BIGINT NOT NULL COMMENT '销售订单ID',
    item_type VARCHAR(32) NOT NULL COMMENT '明细类型（VEHICLE-整车/ACCESSORY-精品/FINANCE_FEE-金融服务费/INSURANCE-保险/LICENSE-上牌/OTHER-其他）',
    item_name VARCHAR(128) NOT NULL COMMENT '明细名称',
    amount_cents BIGINT NOT NULL COMMENT '金额（分）',
    is_gift BOOLEAN NOT NULL COMMENT '是否赠送',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    delivered_at DATETIME(3) NOT NULL COMMENT '交车时间',
    delivery_approval_id BIGINT COMMENT '放车审批实例ID（逻辑关联 apr_instance.id，用于SPECIAL_DELIVERY例外）',
    certificate_handed_over BOOLEAN NOT NULL DEFAULT FALSE COMMENT '合格证是否已移交',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM，交车时从当前开放账期写入）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='整车交车记录表';

CREATE UNIQUE INDEX uk_sal_delivery_order ON sal_delivery_record (tenant_id, order_id);
CREATE INDEX idx_sal_delivery_period ON sal_delivery_record (tenant_id, store_id, accounting_period);
CREATE INDEX idx_sal_delivery_at ON sal_delivery_record (tenant_id, store_id, delivered_at);

-- ---------------------------------------------------------------------------
-- 售后维保工单与配件 FIFO 域（erp-aftersales）
-- ---------------------------------------------------------------------------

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
    arrived_at DATETIME(3) NOT NULL COMMENT '客户实际到店时间（默认同创建时间）',
    converted_at DATETIME(3) NULL COMMENT '转维保工单时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='售后接车环检表';

CREATE UNIQUE INDEX uk_aft_reception_no ON aft_reception (tenant_id, reception_no);
CREATE INDEX idx_aft_reception_store ON aft_reception (tenant_id, store_id, created_at);
CREATE INDEX idx_aft_reception_vin ON aft_reception (tenant_id, vin);
CREATE INDEX idx_aft_reception_arrived ON aft_reception (tenant_id, store_id, arrived_at);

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
    dispatched_at DATETIME(3) NULL COMMENT '派工时间',
    repair_started_at DATETIME(3) NULL COMMENT '开工时间（车间施工工效）',
    promised_finish_at DATETIME(3) NULL COMMENT '承诺交车时间（客户 SLA）',
    qc_by BIGINT COMMENT '质检人用户ID',
    qc_at DATETIME(3) COMMENT '质检时间',
    settled_at DATETIME(3) COMMENT '结算完成时间',
    closed_at DATETIME(3) COMMENT '工单关闭时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消/作废时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='售后维保工单表';

CREATE UNIQUE INDEX uk_aft_work_order_no ON aft_work_order (tenant_id, wo_no);
CREATE INDEX idx_aft_work_order_orig ON aft_work_order (tenant_id, orig_wo_id);
CREATE INDEX idx_aft_work_order_store_status ON aft_work_order (tenant_id, store_id, status, created_at);
CREATE INDEX idx_aft_work_order_vehicle ON aft_work_order (tenant_id, customer_vehicle_id, created_at);
CREATE INDEX idx_aft_work_order_settled ON aft_work_order (tenant_id, store_id, settled_at);
CREATE INDEX idx_aft_work_order_closed ON aft_work_order (tenant_id, store_id, closed_at);
CREATE INDEX idx_aft_work_order_promised ON aft_work_order (tenant_id, store_id, promised_finish_at);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='工单配件明细表';

CREATE INDEX idx_aft_wo_part_wo ON aft_work_order_part (tenant_id, wo_id, payer_type);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    approved_at DATETIME(3) NULL COMMENT '审批通过时间',
    completed_at DATETIME(3) COMMENT '完成时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消/驳回时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='售后工单反结算记录表';

CREATE INDEX idx_aft_wo_reversal_wo ON aft_work_order_reversal (tenant_id, wo_id, created_at);
CREATE INDEX idx_aft_wo_reversal_completed ON aft_work_order_reversal (tenant_id, store_id, completed_at);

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
    last_outbound_at DATETIME(3) COMMENT '最近出库时间（呆滞件判定键）',
    is_frozen BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否盘点冻结',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    received_at DATETIME(3) NOT NULL COMMENT '入库时间（FIFO 排序键）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件库存流水表';

CREATE INDEX idx_aft_part_txn_biz ON aft_part_stock_txn (tenant_id, biz_type, biz_id);
CREATE INDEX idx_aft_part_txn_sku ON aft_part_stock_txn (tenant_id, store_id, part_sku_id, created_at);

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
    stocktake_date DATE NOT NULL COMMENT '盘点基准日期',
    completed_at DATETIME(3) NULL COMMENT '盘点完成时间（与整车盘点命名一致）',
    approved_at DATETIME(3) NULL COMMENT '盈亏审批通过时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件盘点单表';

CREATE UNIQUE INDEX uk_aft_part_stocktake_no ON aft_part_stocktake_order (tenant_id, stocktake_no);
CREATE INDEX idx_aft_part_stocktake_store ON aft_part_stocktake_order (tenant_id, store_id, status, created_at);
CREATE INDEX idx_aft_part_stocktake_date ON aft_part_stocktake_order (tenant_id, store_id, stocktake_date);
CREATE INDEX idx_aft_part_stocktake_completed ON aft_part_stocktake_order (tenant_id, store_id, completed_at);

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
    remark VARCHAR(512) COMMENT '备注',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件盘点明细表';

CREATE INDEX idx_aft_part_stocktake_item ON aft_part_stocktake_item (tenant_id, stocktake_id, part_sku_id);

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
    approved_at DATETIME(3) NULL COMMENT '审批通过时间',
    shipped_at DATETIME(3) NULL COMMENT '调出方发货时间（与整车调拨对称）',
    received_at DATETIME(3) NULL COMMENT '调入方收货时间（与整车调拨对称）',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件调拨单表';

CREATE UNIQUE INDEX uk_aft_part_transfer_no ON aft_part_transfer_order (tenant_id, transfer_no);
CREATE INDEX idx_aft_part_transfer_store ON aft_part_transfer_order (tenant_id, to_store_id, status);
CREATE INDEX idx_aft_part_transfer_shipped ON aft_part_transfer_order (tenant_id, store_id, shipped_at);
CREATE INDEX idx_aft_part_transfer_received ON aft_part_transfer_order (tenant_id, store_id, received_at);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件调拨单明细表';

CREATE INDEX idx_aft_part_transfer_item_order ON aft_part_transfer_order_item (tenant_id, transfer_order_id);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    approved_at DATETIME(3) NULL COMMENT '审批通过时间',
    expected_arrival_date DATE NULL COMMENT '预计到货日期',
    completed_at DATETIME(3) NULL COMMENT '全部收货完成时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    settlement_owner VARCHAR(32) NOT NULL DEFAULT 'TARGET_STORE' COMMENT '应付归属（GROUP-集团/TARGET_STORE-目标门店）',
    approval_instance_id BIGINT COMMENT '采购审批实例ID',
    created_by BIGINT COMMENT '创建人用户ID',
    freight_allocated_cents BIGINT NOT NULL DEFAULT 0 COMMENT '已分摊运费（分）',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件采购订单表';

CREATE UNIQUE INDEX uk_aft_part_po_no ON aft_part_purchase_order (tenant_id, po_no);
CREATE INDEX idx_aft_part_po_store ON aft_part_purchase_order (tenant_id, store_id, status, created_at);
CREATE INDEX idx_aft_part_po_approved ON aft_part_purchase_order (tenant_id, store_id, approved_at);
CREATE INDEX idx_aft_part_po_expected_arrival ON aft_part_purchase_order (tenant_id, store_id, expected_arrival_date);
CREATE INDEX idx_aft_part_po_completed ON aft_part_purchase_order (tenant_id, store_id, completed_at);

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
    tax_excluded_price_cents BIGINT NOT NULL COMMENT '不含税单价（分）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件采购单明细表';

CREATE INDEX idx_aft_part_po_item_po ON aft_part_purchase_order_item (tenant_id, po_id);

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
    received_at DATETIME(3) NOT NULL COMMENT '收货时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件采购收货单表';

CREATE UNIQUE INDEX uk_aft_part_receipt_no ON aft_part_purchase_receipt (tenant_id, receipt_no);
CREATE INDEX idx_aft_part_receipt_po ON aft_part_purchase_receipt (tenant_id, po_id, received_at);
CREATE INDEX idx_aft_part_receipt_store_received ON aft_part_purchase_receipt (tenant_id, store_id, received_at);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件采购收货单明细表';

CREATE INDEX idx_aft_part_receipt_item_po_item ON aft_part_purchase_receipt_item (tenant_id, po_item_id);
CREATE INDEX idx_aft_part_receipt_item_receipt ON aft_part_purchase_receipt_item (tenant_id, receipt_id);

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
    returned_at DATETIME(3) NOT NULL COMMENT '退货出库时间（与收货单对称）',
    created_by BIGINT NOT NULL COMMENT '操作人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件采购退货单表';

CREATE UNIQUE INDEX uk_aft_part_return_no ON aft_part_purchase_return (tenant_id, return_no);
CREATE INDEX idx_aft_part_return_po ON aft_part_purchase_return (tenant_id, po_id, created_at);
CREATE INDEX idx_aft_part_return_store_returned ON aft_part_purchase_return (tenant_id, store_id, returned_at);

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
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='配件采购退货单明细表';

CREATE INDEX idx_aft_part_return_item_return ON aft_part_purchase_return_item (tenant_id, return_id);

-- ---------------------------------------------------------------------------
-- 业务财务、单车毛利与支付对账域（erp-finance）
-- ---------------------------------------------------------------------------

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
    due_date DATE NULL COMMENT '应收账期到期日（账龄/逾期统计）',
    paid_at DATETIME(3) NULL COMMENT '结清时间',
    closed_at DATETIME(3) NULL COMMENT '关闭时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='应收单表';

CREATE UNIQUE INDEX uk_fin_receivable_no ON fin_receivable (tenant_id, ar_no);
CREATE INDEX idx_fin_receivable_biz ON fin_receivable (tenant_id, biz_type, biz_id);
CREATE INDEX idx_fin_receivable_due ON fin_receivable (tenant_id, store_id, due_date);
CREATE INDEX idx_fin_receivable_paid ON fin_receivable (tenant_id, store_id, paid_at);

CREATE TABLE fin_payment_order (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    pay_order_no VARCHAR(64) NOT NULL COMMENT '支付商户单号',
    ar_id BIGINT COMMENT '关联应收单ID（收款时必填）',
    biz_type VARCHAR(32) NOT NULL COMMENT '业务类型',
    biz_id BIGINT NOT NULL COMMENT '业务ID',
    pay_channel VARCHAR(32) NOT NULL COMMENT '支付渠道（AGG_WECHAT-微信聚合支付/AGG_ALIPAY-支付宝聚合支付/POS-刷卡/BANK_TRANSFER-银行转账/CASH-现金）',
    amount_cents BIGINT NOT NULL COMMENT '支付金额（分）',
    status VARCHAR(32) NOT NULL COMMENT '支付状态（INIT-初始化/PAYING-支付中/PENDING_CASHIER_CONFIRM-待出纳复核/SUCCESS-成功/REJECTED-已驳回/FAILED-失败/CLOSED-已关闭）',
    voucher_note VARCHAR(512) COMMENT '线下转账回单备注',
    confirmed_by BIGINT COMMENT '出纳复核人用户ID',
    confirmed_at DATETIME(3) COMMENT '出纳复核时间',
    paid_at DATETIME(3) NULL COMMENT '支付成功时间（区分出纳复核）',
    expires_at DATETIME(3) NULL COMMENT '支付单超时关闭时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    payable_id BIGINT COMMENT '关联应付单ID',
    voucher_file_id BIGINT COMMENT '线下回单文件ID',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='支付单表';

CREATE UNIQUE INDEX uk_fin_payment_order_no ON fin_payment_order (tenant_id, pay_order_no);
CREATE INDEX idx_fin_payment_order_payable ON fin_payment_order (tenant_id, payable_id);
CREATE INDEX idx_fin_payment_store_status ON fin_payment_order (tenant_id, store_id, status);
CREATE INDEX idx_fin_payment_order_paid ON fin_payment_order (tenant_id, store_id, paid_at);

CREATE TABLE fin_payment_txn (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    txn_no VARCHAR(64) NOT NULL COMMENT '资金流水号',
    direction VARCHAR(8) NOT NULL COMMENT '资金方向（IN-收款/OUT-付款或退款）',
    pay_channel VARCHAR(32) NOT NULL COMMENT '支付渠道',
    pay_order_id BIGINT NOT NULL COMMENT '关联支付单ID',
    ar_id BIGINT COMMENT '关联应收单ID（收款时必填）',
    amount_cents BIGINT NOT NULL COMMENT '交易金额（分）',
    operator_id BIGINT NOT NULL COMMENT '操作人用户ID',
    occurred_at DATETIME(3) NOT NULL COMMENT '资金实际发生时间（业务发生时间）',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM）',
    payable_id BIGINT COMMENT '关联应付单ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='实收实付流水表';

CREATE UNIQUE INDEX uk_fin_payment_txn_no ON fin_payment_txn (tenant_id, txn_no);
CREATE INDEX idx_fin_payment_txn_occurred ON fin_payment_txn (tenant_id, store_id, occurred_at);
CREATE INDEX idx_fin_payment_txn_payable ON fin_payment_txn (tenant_id, payable_id);
CREATE INDEX idx_fin_payment_txn_period ON fin_payment_txn (tenant_id, store_id, accounting_period);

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
    due_date DATE NULL COMMENT '应付账期到期日（供应商账期预警）',
    paid_at DATETIME(3) NULL COMMENT '付清时间',
    closed_at DATETIME(3) NULL COMMENT '关闭时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='应付单表';

CREATE UNIQUE INDEX uk_fin_payable_biz ON fin_payable (tenant_id, biz_type, biz_id);
CREATE UNIQUE INDEX uk_fin_payable_no ON fin_payable (tenant_id, payable_no);
CREATE INDEX idx_fin_payable_store_status ON fin_payable (tenant_id, store_id, status, created_at);
CREATE INDEX idx_fin_payable_due ON fin_payable (tenant_id, store_id, due_date);
CREATE INDEX idx_fin_payable_paid ON fin_payable (tenant_id, store_id, paid_at);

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
    approved_at DATETIME(3) NULL COMMENT '退款审批通过时间',
    refunded_at DATETIME(3) COMMENT '退款完成时间',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM，业务时间沿用申请/退款时间）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    biz_type VARCHAR(32) NOT NULL DEFAULT 'VEHICLE_SALES' COMMENT '退款业务类型（VEHICLE_SALES-新车退订/WORK_ORDER-售后反结算）',
    biz_id BIGINT NOT NULL DEFAULT 0 COMMENT '退款业务单据ID',
    pay_channel VARCHAR(32) NOT NULL DEFAULT 'BANK_TRANSFER' COMMENT '退款支付渠道',
    created_by BIGINT NOT NULL DEFAULT 0 COMMENT '发起退款申请的用户ID',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='退款单表';

CREATE UNIQUE INDEX uk_fin_refund_order_no ON fin_refund_order (tenant_id, refund_no);
CREATE INDEX idx_fin_refund_order_biz ON fin_refund_order (tenant_id, biz_type, biz_id);
CREATE INDEX idx_fin_refund_order_pay ON fin_refund_order (tenant_id, orig_pay_order_id);
CREATE INDEX idx_fin_refund_order_period ON fin_refund_order (tenant_id, store_id, accounting_period);
CREATE INDEX idx_fin_refund_order_refunded ON fin_refund_order (tenant_id, store_id, refunded_at);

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
    issued_at DATETIME(3) NOT NULL COMMENT '开票时间（业务发生时间）',
    accounting_period VARCHAR(7) COMMENT '财务入账账期（YYYY-MM）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    voided_at DATETIME(3) NULL COMMENT '作废时间',
    red_dashed_at DATETIME(3) NULL COMMENT '红冲时间',
    invoice_direction VARCHAR(16) NOT NULL DEFAULT 'OUTPUT' COMMENT '发票方向（OUTPUT-销项/INPUT-进项）',
    original_invoice_id BIGINT COMMENT '原发票记录ID（重开时关联）',
    provider VARCHAR(64) COMMENT '税控服务商编码',
    external_invoice_no VARCHAR(128) COMMENT '外部税控发票号',
    archive_ref VARCHAR(512) COMMENT '票面归档引用',
    red_flush_reason VARCHAR(512) COMMENT '红冲原因',
    action_reason VARCHAR(512) COMMENT '作废或重开原因',
    action_period VARCHAR(7) COMMENT '红冲或作废动作账期（YYYY-MM）',
    external_action_no VARCHAR(128) COMMENT '外部红字或作废凭证号',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='发票记录表';

CREATE UNIQUE INDEX uk_fin_invoice_external_no ON fin_invoice_record (tenant_id, external_invoice_no);
CREATE INDEX idx_fin_invoice_biz ON fin_invoice_record (tenant_id, store_id, biz_type, biz_id);
CREATE INDEX idx_fin_invoice_biz_status ON fin_invoice_record (tenant_id, biz_type, biz_id, status);
CREATE INDEX idx_fin_invoice_no ON fin_invoice_record (tenant_id, invoice_no);
CREATE INDEX idx_fin_invoice_original ON fin_invoice_record (tenant_id, original_invoice_id);
CREATE INDEX idx_fin_invoice_period ON fin_invoice_record (tenant_id, store_id, accounting_period);
CREATE INDEX idx_fin_invoice_issued ON fin_invoice_record (tenant_id, store_id, issued_at);

CREATE TABLE fin_vehicle_cost_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    vehicle_unit_id BIGINT NOT NULL COMMENT '整车在库单元ID（逻辑关联 veh_vehicle_unit.id）',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    cost_type VARCHAR(32) NOT NULL COMMENT '成本类型（PURCHASE-采购/FREIGHT-运费/PDI_PREP-PDI整备/ACCESSORY_COST-精品成本/OEM_REBATE-主机厂返利/OTHER-其他）',
    direction VARCHAR(16) NOT NULL COMMENT '成本方向（ADD-增加成本/DEDUCT-冲减成本）',
    amount_cents BIGINT NOT NULL COMMENT '成本金额（分）',
    biz_occurred_at DATETIME(3) NOT NULL COMMENT '业务发生或确认时间',
    accounting_period VARCHAR(7) NOT NULL COMMENT '财务入账账期（YYYY-MM）',
    biz_type VARCHAR(32) COMMENT '业务类型',
    biz_id BIGINT COMMENT '业务ID',
    remark VARCHAR(512) COMMENT '备注',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间（仅落库时间）',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='单车成本明细表';

CREATE INDEX idx_fin_vehicle_cost_period ON fin_vehicle_cost_item (tenant_id, vehicle_unit_id, accounting_period);
CREATE INDEX idx_fin_vehicle_cost_store_period ON fin_vehicle_cost_item (tenant_id, store_id, accounting_period);
CREATE INDEX idx_fin_vehicle_cost_type ON fin_vehicle_cost_item (tenant_id, vehicle_unit_id, cost_type);

CREATE TABLE fin_accounting_period (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    period_month VARCHAR(7) NOT NULL COMMENT '会计月份（YYYY-MM）',
    status VARCHAR(32) NOT NULL COMMENT '期间状态（OPEN-开放/CLOSED-已关账/REOPENED-已反关账）',
    closed_by BIGINT COMMENT '关账人用户ID',
    closed_at DATETIME(3) COMMENT '关账时间',
    reopened_at DATETIME(3) NULL COMMENT '最近一次反关账时间',
    reopen_approval_id BIGINT COMMENT '反关账审批实例ID',
    reopen_reason VARCHAR(512) COMMENT '反关账原因',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='会计期间表';

CREATE UNIQUE INDEX uk_fin_accounting_period ON fin_accounting_period (tenant_id, store_id, period_month);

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
    resolved_at DATETIME(3) NULL COMMENT '差异全部处理完成时间',
    created_by BIGINT NOT NULL COMMENT '生成人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='日终对账批次表';

CREATE UNIQUE INDEX uk_fin_recon_batch_key ON fin_reconciliation_batch (tenant_id, store_id, pay_channel, bill_date);
CREATE UNIQUE INDEX uk_fin_recon_batch_no ON fin_reconciliation_batch (tenant_id, batch_no);
CREATE INDEX idx_fin_recon_batch_store ON fin_reconciliation_batch (tenant_id, store_id, bill_date, status);
CREATE INDEX idx_fin_recon_batch_resolved ON fin_reconciliation_batch (tenant_id, store_id, resolved_at);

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
    handled_at DATETIME(3) COMMENT '处理时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='日终对账差异明细表';

CREATE INDEX idx_fin_recon_diff_batch ON fin_reconciliation_diff (tenant_id, batch_id, handle_status);
CREATE INDEX idx_fin_recon_diff_store ON fin_reconciliation_diff (tenant_id, store_id, handle_status);

-- ---------------------------------------------------------------------------
-- 用户运营与客户生命周期域（erp-crm）
-- ---------------------------------------------------------------------------

CREATE TABLE crm_processed_event (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    event_type VARCHAR(64) NOT NULL COMMENT '领域事件类型',
    biz_key VARCHAR(128) NOT NULL COMMENT '业务幂等键',
    processed_at DATETIME(3) NOT NULL COMMENT '处理完成时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='CRM已处理事件表';

CREATE UNIQUE INDEX uk_crm_processed_event_biz ON crm_processed_event (tenant_id, biz_key);

CREATE TABLE crm_channel (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    parent_id BIGINT NOT NULL DEFAULT 0 COMMENT '上级渠道ID（0为一级渠道）',
    channel_level INT NOT NULL COMMENT '渠道层级（1-一级渠道/2-二级渠道）',
    channel_code VARCHAR(64) NOT NULL COMMENT '渠道编码（租户内唯一）',
    channel_name VARCHAR(128) NOT NULL COMMENT '渠道名称',
    channel_type VARCHAR(32) NOT NULL COMMENT '渠道类型（ONLINE_MEDIA-线上垂媒/SHORT_VIDEO-短视频/WALK_IN-自然进店/REFERRAL-老客转介绍/OFFLINE_EVENT-线下活动/OEM_ASSIGN-厂家下发）',
    status VARCHAR(16) NOT NULL COMMENT '渠道状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='获客渠道表';

CREATE UNIQUE INDEX uk_crm_channel_code ON crm_channel (tenant_id, channel_code);
CREATE INDEX idx_crm_channel_parent ON crm_channel (tenant_id, parent_id, status);

CREATE TABLE crm_campaign (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID（0表示全集团活动）',
    campaign_code VARCHAR(64) NOT NULL COMMENT '活动编码（租户内唯一）',
    campaign_name VARCHAR(128) NOT NULL COMMENT '活动名称',
    channel_id BIGINT NOT NULL COMMENT '关联渠道ID',
    start_at DATETIME(3) COMMENT '活动开始时间',
    end_at DATETIME(3) COMMENT '活动结束时间',
    budget_cents BIGINT NOT NULL DEFAULT 0 COMMENT '活动预算（分）',
    actual_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '实际花费（分）',
    status VARCHAR(16) NOT NULL COMMENT '活动状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='市场活动表';

CREATE UNIQUE INDEX uk_crm_campaign_code ON crm_campaign (tenant_id, campaign_code);
CREATE INDEX idx_crm_campaign_channel ON crm_campaign (tenant_id, channel_id, start_at);

CREATE TABLE crm_lead (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '归属门店ID',
    lead_no VARCHAR(64) NOT NULL COMMENT '线索编号（租户内唯一）',
    customer_id BIGINT COMMENT '关联客户ID（可空）',
    customer_name VARCHAR(128) NOT NULL COMMENT '客户姓名',
    mobile VARCHAR(32) NOT NULL COMMENT '客户手机号',
    channel_id BIGINT NOT NULL COMMENT '获客渠道ID',
    campaign_id BIGINT COMMENT '获客活动ID',
    referrer_customer_id BIGINT COMMENT '转介绍客户ID',
    intention_vehicle_sku_id BIGINT COMMENT '意向整车SKU ID',
    intention_level VARCHAR(16) COMMENT '意向级别（H/A/B/C/O/F）',
    owner_user_id BIGINT NOT NULL COMMENT '跟进顾问用户ID',
    status VARCHAR(32) NOT NULL COMMENT '线索状态（NEW-新建/FOLLOWING-跟进中/TEST_DRIVEN-已试驾/ORDERED-已成交/LOST-已战败）',
    is_group_duplicate BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否集团撞单',
    next_follow_at DATETIME(3) COMMENT '下次跟进时间',
    first_followed_at DATETIME(3) NULL COMMENT '首次跟进时间（线索响应 SLA）',
    last_followed_at DATETIME(3) NULL COMMENT '最近跟进时间（超期未跟进提醒）',
    converted_at DATETIME(3) NULL COMMENT '成交转化时间',
    lost_at DATETIME(3) NULL COMMENT '战败归档时间',
    converted_order_id BIGINT COMMENT '转成交的销售订单ID',
    lost_reason VARCHAR(512) COMMENT '战败原因',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='销售线索表';

CREATE UNIQUE INDEX uk_crm_lead_no ON crm_lead (tenant_id, lead_no);
CREATE INDEX idx_crm_lead_channel ON crm_lead (tenant_id, channel_id, created_at);
CREATE INDEX idx_crm_lead_mobile ON crm_lead (tenant_id, mobile);
CREATE INDEX idx_crm_lead_store_status ON crm_lead (tenant_id, store_id, status, next_follow_at);
CREATE INDEX idx_crm_lead_next_follow ON crm_lead (tenant_id, store_id, next_follow_at);
CREATE INDEX idx_crm_lead_last_followed ON crm_lead (tenant_id, store_id, last_followed_at);
CREATE INDEX idx_crm_lead_converted ON crm_lead (tenant_id, store_id, converted_at);

CREATE TABLE crm_lead_follow_up (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    lead_id BIGINT NOT NULL COMMENT '线索ID',
    operator_id BIGINT NOT NULL COMMENT '跟进人用户ID',
    follow_type VARCHAR(32) NOT NULL COMMENT '跟进方式（PHONE-电话/WECOM-企业微信/VISIT-到店/TEST_DRIVE-试驾）',
    content VARCHAR(1024) NOT NULL COMMENT '跟进内容',
    next_follow_at DATETIME(3) COMMENT '下次跟进时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='线索跟进记录表';

CREATE INDEX idx_crm_lead_followup_lead ON crm_lead_follow_up (tenant_id, lead_id, created_at);

CREATE TABLE crm_care_rule (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL DEFAULT 0 COMMENT '适用门店ID（0表示租户级默认）',
    brand_id BIGINT COMMENT '适用品牌ID（NULL表示通用规则）',
    fuel_type VARCHAR(16) NOT NULL DEFAULT 'ALL' COMMENT '动力类型（ICE/EV/PHEV/ALL）',
    care_type VARCHAR(32) NOT NULL COMMENT '关怀类型',
    trigger_months INT COMMENT '触发月数',
    trigger_km INT COMMENT '触发里程（公里）',
    advance_days INT NOT NULL DEFAULT 0 COMMENT '提前天数',
    auto_touch_channels_json JSON COMMENT '自动触达渠道JSON（SMS/WECOM_EXTERNAL）',
    msg_template_code VARCHAR(64) COMMENT '消息模板编码',
    freq_limit_days INT NOT NULL DEFAULT 7 COMMENT '频控天数',
    status VARCHAR(16) NOT NULL COMMENT '规则状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='关怀规则表';

CREATE INDEX idx_crm_care_rule_lookup ON crm_care_rule (tenant_id, store_id, care_type, status);

CREATE TABLE crm_care_task (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '归属门店ID',
    task_no VARCHAR(64) NOT NULL COMMENT '关怀任务编号',
    rule_id BIGINT COMMENT '关怀规则ID',
    care_type VARCHAR(32) NOT NULL COMMENT '关怀类型',
    cycle_key VARCHAR(64) NOT NULL COMMENT '周期防重键',
    customer_id BIGINT NOT NULL COMMENT '客户ID',
    customer_vehicle_id BIGINT NOT NULL COMMENT '客户车辆档案ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    due_date DATE NOT NULL COMMENT '任务到期日期',
    assignee_user_id BIGINT COMMENT '跟进负责人用户ID（可空）',
    status VARCHAR(32) NOT NULL COMMENT '任务状态（PENDING-待联系/CONTACTED-已联系/APPOINTED-已预约/COMPLETED-已完成/CLOSED-已关闭/SKIPPED-已跳过）',
    follow_result VARCHAR(512) COMMENT '跟进结果',
    appointment_id BIGINT COMMENT '生成的维保预约单ID',
    completed_at DATETIME(3) COMMENT '任务完成时间',
    closed_at DATETIME(3) NULL COMMENT '关闭时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='关怀任务表';

CREATE UNIQUE INDEX uk_crm_care_task_cycle ON crm_care_task (tenant_id, customer_vehicle_id, care_type, cycle_key);
CREATE INDEX idx_crm_care_task_assignee ON crm_care_task (tenant_id, assignee_user_id, status);
CREATE INDEX idx_crm_care_task_store ON crm_care_task (tenant_id, store_id, status, due_date);
CREATE INDEX idx_crm_care_task_completed ON crm_care_task (tenant_id, store_id, completed_at);

CREATE TABLE crm_touch_log (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    care_task_id BIGINT COMMENT '关联关怀任务ID',
    customer_id BIGINT NOT NULL COMMENT '客户ID',
    customer_vehicle_id BIGINT COMMENT '客户车辆档案ID',
    channel VARCHAR(32) NOT NULL COMMENT '触达渠道（SMS/WECOM_EXTERNAL/WECHAT_TEMPLATE）',
    template_code VARCHAR(64) COMMENT '消息模板编码',
    content_summary VARCHAR(512) COMMENT '发送内容摘要',
    send_status VARCHAR(32) NOT NULL COMMENT '发送状态（QUEUED-排队中/SENT-已发送/DELIVERED-已送达/FAILED-发送失败/BLOCKED_DND-命中免打扰拦截/BLOCKED_FREQ-命中频控拦截）',
    ext_msg_id VARCHAR(128) COMMENT '第三方消息ID',
    fail_reason VARCHAR(512) COMMENT '失败或拦截原因',
    sent_at DATETIME(3) COMMENT '发送时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='客户触达记录表';

CREATE INDEX idx_crm_touch_customer ON crm_touch_log (tenant_id, customer_id, sent_at);
CREATE INDEX idx_crm_touch_task ON crm_touch_log (tenant_id, care_task_id);

CREATE TABLE crm_service_appointment (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    appt_no VARCHAR(64) NOT NULL COMMENT '预约单号',
    care_task_id BIGINT COMMENT '来源关怀任务ID',
    customer_id BIGINT NOT NULL COMMENT '客户ID',
    customer_vehicle_id BIGINT NOT NULL COMMENT '客户车辆档案ID',
    vin VARCHAR(32) NOT NULL COMMENT '车架号',
    plate_no VARCHAR(32) COMMENT '车牌号',
    service_advisor_id BIGINT COMMENT '服务顾问用户ID',
    appointed_at DATETIME(3) NOT NULL COMMENT '预约到店时间（命名对齐 *_at）',
    service_type VARCHAR(32) NOT NULL COMMENT '预约服务类型（MAINTENANCE-保养/REPAIR-维修/INSURANCE-保险）',
    remark VARCHAR(512) COMMENT '备注',
    status VARCHAR(32) NOT NULL COMMENT '预约状态（CONFIRMED-已确认/ARRIVED-已到店/CANCELLED-已取消/NO_SHOW-未到店）',
    reception_id BIGINT COMMENT '到店后转接车环检单ID',
    arrived_at DATETIME(3) NULL COMMENT '实际到店核销时间',
    cancelled_at DATETIME(3) NULL COMMENT '取消时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='维保预约表';

CREATE UNIQUE INDEX uk_crm_appt_no ON crm_service_appointment (tenant_id, appt_no);
CREATE INDEX idx_crm_appt_store_time ON crm_service_appointment (tenant_id, store_id, appointed_at, status);
CREATE INDEX idx_crm_appt_arrived ON crm_service_appointment (tenant_id, store_id, arrived_at);

-- ---------------------------------------------------------------------------
-- 数据分析域（erp-analytics，只读分析轻汇总表）
-- ---------------------------------------------------------------------------

CREATE TABLE ana_daily_sales_summary (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    stat_date DATE NOT NULL COMMENT '统计日期',
    brand_id BIGINT NOT NULL DEFAULT 0 COMMENT '品牌ID（0表示未分品牌汇总）',
    spu_id BIGINT NOT NULL DEFAULT 0 COMMENT '整车SPU ID（0表示未分车系汇总）',
    new_order_count INT NOT NULL DEFAULT 0 COMMENT '当日新增订单台数（下单口径，不含草稿）',
    new_order_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日新增订单金额（分）',
    signed_contract_count INT NOT NULL DEFAULT 0 COMMENT '当日电子签约合同数',
    delivery_count INT NOT NULL DEFAULT 0 COMMENT '当日交车台数',
    delivery_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日交车成交总额（分）',
    vehicle_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日整车收入（分）',
    derivative_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日衍生品收入（分，非赠送）',
    finance_count INT NOT NULL DEFAULT 0 COMMENT '当日按揭交车台数',
    delivery_cycle_days_sum BIGINT NOT NULL DEFAULT 0 COMMENT '当日交车周期合计天数（分子）',
    delivery_cycle_count INT NOT NULL DEFAULT 0 COMMENT '当日交车周期统计台数（分母）',
    refund_order_count INT NOT NULL DEFAULT 0 COMMENT '当日退订订单数',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='每日销售经营汇总表';

CREATE UNIQUE INDEX uk_ana_daily_sales_grain ON ana_daily_sales_summary (tenant_id, store_id, stat_date, brand_id, spu_id);
CREATE INDEX idx_ana_daily_sales_store_date ON ana_daily_sales_summary (tenant_id, store_id, stat_date);

CREATE TABLE ana_daily_inventory_snapshot (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    snapshot_date DATE NOT NULL COMMENT '快照日期',
    brand_id BIGINT NOT NULL DEFAULT 0 COMMENT '品牌ID（0表示未分品牌汇总）',
    spu_id BIGINT NOT NULL DEFAULT 0 COMMENT '整车SPU ID（0表示未分车系汇总）',
    in_transit_count INT NOT NULL DEFAULT 0 COMMENT '在途台数',
    in_stock_count INT NOT NULL DEFAULT 0 COMMENT '可售现车台数',
    sales_locked_count INT NOT NULL DEFAULT 0 COMMENT '销售锁定台数',
    transfer_locked_count INT NOT NULL DEFAULT 0 COMMENT '调拨锁定台数',
    pdi_passed_count INT NOT NULL DEFAULT 0 COMMENT '待交车（PDI合格）台数',
    damaged_locked_count INT NOT NULL DEFAULT 0 COMMENT '质损隔离台数',
    age_0_30_count INT NOT NULL DEFAULT 0 COMMENT '库龄0-30天台数',
    age_31_60_count INT NOT NULL DEFAULT 0 COMMENT '库龄31-60天台数',
    age_61_90_count INT NOT NULL DEFAULT 0 COMMENT '库龄61-90天台数',
    age_90_plus_count INT NOT NULL DEFAULT 0 COMMENT '库龄90天以上台数',
    cert_pledged_count INT NOT NULL DEFAULT 0 COMMENT '合格证质押台数',
    stock_purchase_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '在库采购成本占用总额（分）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='每日整车库存快照表';

CREATE UNIQUE INDEX uk_ana_daily_inventory_grain ON ana_daily_inventory_snapshot (tenant_id, store_id, snapshot_date, brand_id, spu_id);
CREATE INDEX idx_ana_daily_inventory_store_date ON ana_daily_inventory_snapshot (tenant_id, store_id, snapshot_date);

CREATE TABLE ana_monthly_finance_summary (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    accounting_period VARCHAR(7) NOT NULL COMMENT '会计账期（YYYY-MM）',
    brand_id BIGINT NOT NULL DEFAULT 0 COMMENT '品牌ID（0表示未分品牌汇总）',
    is_internal_transfer BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否内部调拨往来（集团合并口径抵消标识）',
    delivery_count INT NOT NULL DEFAULT 0 COMMENT '当期交车台数',
    delivery_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当期交车收入（分）',
    snapshot_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '交车账期快照成本（分）',
    snapshot_gross_margin_cents BIGINT NOT NULL DEFAULT 0 COMMENT '交车账期快照毛利（分，历史关账后锁定）',
    dynamic_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '动态累计成本（分，含跨期返利）',
    dynamic_gross_margin_cents BIGINT NOT NULL DEFAULT 0 COMMENT '动态累计毛利（分）',
    rebate_deduction_cents BIGINT NOT NULL DEFAULT 0 COMMENT '主机厂返利冲减额（分）',
    negative_margin_count INT NOT NULL DEFAULT 0 COMMENT '负毛利台数',
    internal_transfer_count INT NOT NULL DEFAULT 0 COMMENT '内部调拨往来笔数',
    internal_transfer_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '内部调拨往来金额（分，集团合并口径抵消）',
    received_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当期实收总额（分）',
    paid_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当期实付总额（分）',
    refund_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当期退款总额（分）',
    penalty_retained_cents BIGINT NOT NULL DEFAULT 0 COMMENT '违约金留存（分）',
    invoice_count INT NOT NULL DEFAULT 0 COMMENT '当期开票台数',
    invoice_amount_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当期开票金额（分）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='月度业务财务汇总表';

CREATE UNIQUE INDEX uk_ana_monthly_finance_grain ON ana_monthly_finance_summary (tenant_id, store_id, accounting_period, brand_id, is_internal_transfer);
CREATE INDEX idx_ana_monthly_finance_store_period ON ana_monthly_finance_summary (tenant_id, store_id, accounting_period);

CREATE TABLE ana_daily_aftersales_summary (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    stat_date DATE NOT NULL COMMENT '统计日期（结算或离厂确认日期）',
    repair_type VARCHAR(32) NOT NULL COMMENT '维修类型（MAINTENANCE/REPAIR/ACCIDENT/WARRANTY/PDI_INSTALL/REWORK）',
    visit_count INT NOT NULL DEFAULT 0 COMMENT '进厂台次（已结算/关闭工单数）',
    net_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '工单净产值（分）',
    labor_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '工时收入（分）',
    part_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '配件收入（分）',
    fifo_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '工单配件FIFO出库成本（分）',
    direct_margin_cents BIGINT NOT NULL DEFAULT 0 COMMENT '售后直接毛利（分）',
    rework_count INT NOT NULL DEFAULT 0 COMMENT '返修工单台次（关联原工单）',
    reversal_count INT NOT NULL DEFAULT 0 COMMENT '已完成反结算次数',
    reversal_refund_cents BIGINT NOT NULL DEFAULT 0 COMMENT '反结算退款金额（分）',
    reversal_supplement_cents BIGINT NOT NULL DEFAULT 0 COMMENT '反结算补收金额（分）',
    part_outbound_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日配件出库FIFO成本（分）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='每日售后维保与配件经营汇总表';

CREATE UNIQUE INDEX uk_ana_daily_aftersales_grain ON ana_daily_aftersales_summary (tenant_id, store_id, stat_date, repair_type);
CREATE INDEX idx_ana_daily_aftersales_store_date ON ana_daily_aftersales_summary (tenant_id, store_id, stat_date);

CREATE TABLE ana_daily_crm_funnel_summary (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    stat_date DATE NOT NULL COMMENT '统计日期',
    channel_id BIGINT NOT NULL DEFAULT 0 COMMENT '二级渠道ID（0表示未分渠道）',
    campaign_id BIGINT NOT NULL DEFAULT 0 COMMENT '市场活动ID（0表示无活动）',
    new_lead_count INT NOT NULL DEFAULT 0 COMMENT '当日新增线索数',
    following_lead_count INT NOT NULL DEFAULT 0 COMMENT '当日处于跟进中或已试驾的线索数',
    visited_lead_count INT NOT NULL DEFAULT 0 COMMENT '当日到店试驾线索数',
    ordered_lead_count INT NOT NULL DEFAULT 0 COMMENT '当日成交线索数',
    lost_lead_count INT NOT NULL DEFAULT 0 COMMENT '当日战败线索数',
    ad_spend_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日渠道活动投放花费（分）',
    deal_revenue_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日归因成交收入（分）',
    deal_gross_margin_cents BIGINT NOT NULL DEFAULT 0 COMMENT '当日归因交车快照毛利（分）',
    care_due_count INT NOT NULL DEFAULT 0 COMMENT '当日到期关怀任务数',
    care_completed_count INT NOT NULL DEFAULT 0 COMMENT '当日到期已履约关怀任务数',
    care_overdue_count INT NOT NULL DEFAULT 0 COMMENT '当日到期未履约逾期任务数',
    care_appointed_count INT NOT NULL DEFAULT 0 COMMENT '当日到期转预约任务数',
    care_appointed_arrived_count INT NOT NULL DEFAULT 0 COMMENT '当日到期预约且已到店任务数',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='每日CRM获客与留存漏斗汇总表';

CREATE UNIQUE INDEX uk_ana_daily_crm_funnel_grain ON ana_daily_crm_funnel_summary (tenant_id, store_id, stat_date, channel_id, campaign_id);
CREATE INDEX idx_ana_daily_crm_funnel_store_date ON ana_daily_crm_funnel_summary (tenant_id, store_id, stat_date);

-- ---------------------------------------------------------------------------
-- 人力组织、考勤同步与绩效域（erp-hr）
-- ---------------------------------------------------------------------------

CREATE TABLE hr_department (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL DEFAULT 0 COMMENT '归属门店ID（0表示集团直属部门）',
    parent_id BIGINT NOT NULL DEFAULT 0 COMMENT '父部门ID（0表示顶级部门）',
    tree_path VARCHAR(512) NOT NULL COMMENT '部门树路径（以/分隔的祖先ID路径）',
    dept_code VARCHAR(64) NOT NULL COMMENT '部门编码',
    dept_name VARCHAR(128) NOT NULL COMMENT '部门名称',
    manager_employee_id BIGINT COMMENT '部门负责人员工ID（逻辑关联hr_employee.id）',
    ext_dept_id VARCHAR(128) COMMENT '外部平台部门ID（钉钉/企微）',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '同级排序号',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '部门状态（ACTIVE-启用/INACTIVE-停用）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR部门组织表';

CREATE UNIQUE INDEX uk_hr_department_code ON hr_department (tenant_id, dept_code);
CREATE INDEX idx_hr_department_parent ON hr_department (tenant_id, parent_id);
CREATE INDEX idx_hr_department_store ON hr_department (tenant_id, store_id, status);
CREATE INDEX idx_hr_department_ext ON hr_department (tenant_id, ext_dept_id);

CREATE TABLE hr_employee (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '主门店ID',
    department_id BIGINT NOT NULL COMMENT '主部门ID',
    user_id BIGINT COMMENT '关联系统账号ID（可空，无登录需求员工为空）',
    employee_no VARCHAR(64) NOT NULL COMMENT '员工工号（租户内唯一）',
    employee_name VARCHAR(128) NOT NULL COMMENT '员工姓名',
    mobile_masked VARCHAR(32) COMMENT '脱敏手机号',
    mobile_encrypted VARCHAR(512) COMMENT '手机号密文（AES-GCM加密）',
    job_title VARCHAR(128) COMMENT '岗位/职级',
    employment_status VARCHAR(16) NOT NULL COMMENT '在职状态（ACTIVE-在职/PROBATION-试用/RESIGNED-离职）',
    hire_date DATE COMMENT '入职日期',
    resign_date DATE COMMENT '离职日期',
    ext_user_id VARCHAR(128) COMMENT '外部平台员工ID（钉钉/企微）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR员工档案表';

CREATE UNIQUE INDEX uk_hr_employee_no ON hr_employee (tenant_id, employee_no);
CREATE INDEX idx_hr_employee_dept ON hr_employee (tenant_id, department_id, employment_status);
CREATE INDEX idx_hr_employee_store ON hr_employee (tenant_id, store_id, employment_status);
CREATE INDEX idx_hr_employee_user ON hr_employee (tenant_id, user_id);
CREATE INDEX idx_hr_employee_ext ON hr_employee (tenant_id, ext_user_id);

CREATE TABLE hr_ext_sync_config (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    provider_type VARCHAR(16) NOT NULL COMMENT '外部同步供应商类型（DINGTALK-钉钉/WECOM-企业微信/MANUAL-本地手工）',
    corp_id VARCHAR(128) COMMENT '企业ID/CorpId',
    app_key VARCHAR(128) COMMENT '应用Key/AgentId',
    app_secret_encrypted VARCHAR(1024) COMMENT '应用Secret密文（严禁回显明文）',
    sync_enabled BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否启用自动同步',
    auto_sync_cron VARCHAR(64) COMMENT '自动同步Cron表达式',
    last_sync_at DATETIME(3) COMMENT '最近一次同步时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR外部同步配置表';

CREATE UNIQUE INDEX uk_hr_ext_sync_config_tenant ON hr_ext_sync_config (tenant_id);

CREATE TABLE hr_ext_sync_log (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL DEFAULT 0 COMMENT '门店ID（0表示全集团）',
    provider_type VARCHAR(16) NOT NULL COMMENT '外部同步供应商类型（DINGTALK/WECOM/MANUAL）',
    sync_type VARCHAR(16) NOT NULL COMMENT '同步类型（ORG-组织员工/ATTENDANCE-考勤）',
    start_date DATE COMMENT '同步开始日期',
    end_date DATE COMMENT '同步结束日期',
    status VARCHAR(16) NOT NULL COMMENT '同步状态（RUNNING-执行中/SUCCESS-成功/PARTIAL_SUCCESS-部分成功/FAILED-失败）',
    total_count INT NOT NULL DEFAULT 0 COMMENT '总记录数',
    success_count INT NOT NULL DEFAULT 0 COMMENT '成功数',
    failed_count INT NOT NULL DEFAULT 0 COMMENT '失败数',
    skipped_adjusted_count INT NOT NULL DEFAULT 0 COMMENT '跳过人工修正记录数',
    error_summary VARCHAR(1024) COMMENT '错误摘要',
    triggered_by VARCHAR(128) NOT NULL COMMENT '触发人/触发方式',
    triggered_by_user_id BIGINT COMMENT '触发人用户ID（定时任务为空）',
    started_at DATETIME(3) NOT NULL COMMENT '开始时间',
    finished_at DATETIME(3) COMMENT '结束时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR外部同步批次日志表';

CREATE INDEX idx_hr_ext_sync_log_lookup ON hr_ext_sync_log (tenant_id, provider_type, sync_type, started_at);

CREATE TABLE hr_attendance_daily (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '归属门店ID快照',
    department_id BIGINT NOT NULL COMMENT '归属部门ID快照',
    employee_id BIGINT NOT NULL COMMENT '员工ID',
    work_date DATE NOT NULL COMMENT '考勤日期',
    attendance_status VARCHAR(32) NOT NULL COMMENT '考勤状态（NORMAL-正常/LATE-迟到/EARLY_LEAVE-早退/MISSING_CARD-缺卡/ABSENT-旷工/LEAVE-请假/BUSINESS_TRIP-出差/REST-休息）',
    late_minutes INT NOT NULL DEFAULT 0 COMMENT '迟到分钟数',
    early_leave_minutes INT NOT NULL DEFAULT 0 COMMENT '早退分钟数',
    leave_type VARCHAR(32) COMMENT '请假类型（SICK-病假/PERSONAL-事假/ANNUAL-年假/OTHER-其他）',
    leave_hours DECIMAL(6, 2) NOT NULL DEFAULT 0 COMMENT '请假小时数',
    overtime_hours DECIMAL(6, 2) NOT NULL DEFAULT 0 COMMENT '加班小时数',
    work_day_value DECIMAL(4, 2) NOT NULL DEFAULT 1.00 COMMENT '出勤折算天数',
    source_type VARCHAR(16) NOT NULL COMMENT '来源类型（DINGTALK/WECOM/MANUAL/IMPORT）',
    raw_snapshot_json JSON COMMENT '外部原始考勤快照JSON',
    adjust_status VARCHAR(32) NOT NULL DEFAULT 'ORIGINAL' COMMENT '调整状态（ORIGINAL-原始/MANUALLY_ADJUSTED-人工修正）',
    adjust_reason VARCHAR(512) COMMENT '人工修正原因',
    adjusted_by BIGINT COMMENT '修正人用户ID',
    adjusted_at DATETIME(3) COMMENT '修正时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR考勤日结表';

CREATE UNIQUE INDEX uk_hr_attendance_daily_key ON hr_attendance_daily (tenant_id, employee_id, work_date);
CREATE INDEX idx_hr_attendance_daily_store ON hr_attendance_daily (tenant_id, store_id, work_date);
CREATE INDEX idx_hr_attendance_daily_dept ON hr_attendance_daily (tenant_id, department_id, work_date);

CREATE TABLE hr_attendance_period_lock (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    period_month VARCHAR(7) NOT NULL COMMENT '考勤月份（YYYY-MM）',
    lock_status VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT '锁定状态（OPEN-开放/LOCKED-已锁定）',
    locked_by BIGINT COMMENT '锁定人用户ID',
    locked_at DATETIME(3) COMMENT '锁定时间',
    unlock_reason VARCHAR(512) COMMENT '解锁原因',
    unlocked_by BIGINT COMMENT '解锁人用户ID',
    unlocked_at DATETIME(3) COMMENT '解锁时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR考勤月度锁定表';

CREATE UNIQUE INDEX uk_hr_attendance_lock_key ON hr_attendance_period_lock (tenant_id, store_id, period_month);

CREATE TABLE hr_perf_plan (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL DEFAULT 0 COMMENT '适用门店ID（0表示集团通用）',
    department_id BIGINT COMMENT '适用部门ID（NULL表示不限）',
    job_title VARCHAR(128) COMMENT '适用岗位（NULL表示不限）',
    plan_code VARCHAR(64) NOT NULL COMMENT '考核方案编码',
    plan_name VARCHAR(128) NOT NULL COMMENT '考核方案名称',
    period_type VARCHAR(16) NOT NULL COMMENT '考核周期类型（MONTHLY-月度/QUARTERLY-季度）',
    enable_self_eval BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否开启员工自评',
    grade_rules_json JSON NOT NULL COMMENT '定档区间JSON（如[{"grade":"S","min":95},...]）',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '方案状态（ACTIVE-启用/INACTIVE-停用）',
    created_by BIGINT COMMENT '创建人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR绩效考核方案表';

CREATE UNIQUE INDEX uk_hr_perf_plan_code ON hr_perf_plan (tenant_id, plan_code);
CREATE INDEX idx_hr_perf_plan_scope ON hr_perf_plan (tenant_id, store_id, status);

CREATE TABLE hr_perf_plan_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL DEFAULT 0 COMMENT '适用门店ID（0表示集团通用）',
    plan_id BIGINT NOT NULL COMMENT '考核方案ID',
    item_code VARCHAR(64) NOT NULL COMMENT '指标编码',
    item_name VARCHAR(128) NOT NULL COMMENT '指标名称',
    source_type VARCHAR(32) NOT NULL COMMENT '指标来源（BIZ_AUTO-业务自动/ATTENDANCE_AUTO-考勤自动/MANUAL-人工打分）',
    scoring_mode VARCHAR(16) NOT NULL DEFAULT 'WEIGHTED' COMMENT '计分模式（WEIGHTED-加权得分/DEDUCTION-扣分项）',
    direction VARCHAR(16) NOT NULL DEFAULT 'POSITIVE' COMMENT '指标方向（POSITIVE-正向/NEGATIVE-反向）',
    weight DECIMAL(6, 2) NOT NULL DEFAULT 0 COMMENT '权重百分比（0-100）',
    default_target DECIMAL(12, 4) COMMENT '默认目标值',
    cap_score DECIMAL(8, 2) NOT NULL DEFAULT 120.00 COMMENT '封顶分',
    deduction_rule_json JSON COMMENT '扣分规则JSON（如{"per_unit":2,"cap":20}）',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '排序号',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR绩效考核方案指标项表';

CREATE INDEX idx_hr_perf_plan_item_plan ON hr_perf_plan_item (tenant_id, plan_id);

CREATE TABLE hr_perf_review (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '归属门店ID快照',
    department_id BIGINT NOT NULL COMMENT '归属部门ID快照',
    plan_id BIGINT NOT NULL COMMENT '考核方案ID',
    period_type VARCHAR(16) NOT NULL COMMENT '考核周期类型（MONTHLY/QUARTERLY）',
    period_key VARCHAR(16) NOT NULL COMMENT '考核周期键（YYYY-MM或YYYY-Qn）',
    employee_id BIGINT NOT NULL COMMENT '员工ID',
    review_no VARCHAR(64) NOT NULL COMMENT '考核单号',
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT' COMMENT '考核单状态（DRAFT-草稿/SELF_EVAL-待自评/MANAGER_EVAL-主管评分/PENDING_APPROVAL-待审批/CONFIRMED-已确认）',
    approval_instance_id BIGINT COMMENT '定档审批实例ID（逻辑关联apr_instance.id）',
    self_eval_score DECIMAL(8, 2) COMMENT '员工自评分数',
    self_eval_comment VARCHAR(1024) COMMENT '员工自评说明',
    system_total_score DECIMAL(8, 2) NOT NULL DEFAULT 0 COMMENT '系统计算总分',
    system_grade VARCHAR(8) COMMENT '系统定档等级',
    final_grade VARCHAR(8) COMMENT '最终定档等级',
    calibration_reason VARCHAR(512) COMMENT '校准调整理由',
    snapshot_frozen BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否已固化快照',
    confirmed_at DATETIME(3) COMMENT '定档确认时间',
    confirmed_by BIGINT COMMENT '定档确认人用户ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR绩效考核单表';

CREATE UNIQUE INDEX uk_hr_perf_review_key ON hr_perf_review (tenant_id, employee_id, plan_id, period_key);
CREATE UNIQUE INDEX uk_hr_perf_review_no ON hr_perf_review (tenant_id, review_no);
CREATE INDEX idx_hr_perf_review_store ON hr_perf_review (tenant_id, store_id, period_key, status);
CREATE INDEX idx_hr_perf_review_employee ON hr_perf_review (tenant_id, employee_id, period_key);

CREATE TABLE hr_perf_review_item (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '归属门店ID快照',
    review_id BIGINT NOT NULL COMMENT '考核单ID',
    plan_item_id BIGINT NOT NULL COMMENT '考核方案指标项ID',
    item_code VARCHAR(64) NOT NULL COMMENT '指标编码快照',
    item_name VARCHAR(128) NOT NULL COMMENT '指标名称快照',
    source_type VARCHAR(32) NOT NULL COMMENT '指标来源（BIZ_AUTO/ATTENDANCE_AUTO/MANUAL）',
    scoring_mode VARCHAR(16) NOT NULL COMMENT '计分模式（WEIGHTED/DEDUCTION）',
    direction VARCHAR(16) NOT NULL COMMENT '指标方向（POSITIVE/NEGATIVE）',
    weight DECIMAL(6, 2) NOT NULL DEFAULT 0 COMMENT '权重百分比',
    target_value DECIMAL(12, 4) COMMENT '目标值（可在考核单覆写）',
    actual_value DECIMAL(12, 4) COMMENT '实际值',
    score DECIMAL(8, 2) NOT NULL DEFAULT 0 COMMENT '指标得分',
    cap_score DECIMAL(8, 2) NOT NULL DEFAULT 120.00 COMMENT '封顶分',
    weighted_score DECIMAL(8, 2) NOT NULL DEFAULT 0 COMMENT '加权得分',
    deduction_score DECIMAL(8, 2) NOT NULL DEFAULT 0 COMMENT '扣分分值',
    manual_comment VARCHAR(1024) COMMENT '主管评价/说明',
    snapshot_flag BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否已固化为快照',
    snapshot_value_json JSON COMMENT '快照原始数据JSON',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='HR绩效考核单明细表';

CREATE INDEX idx_hr_perf_review_item_review ON hr_perf_review_item (tenant_id, review_id);

-- ---------------------------------------------------------------------------
-- ERP 帮助助手域（erp-assistant，租户级，按 (tenant_id, user_id) 本人隔离）
-- ---------------------------------------------------------------------------

CREATE TABLE ai_assistant_session (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    user_id BIGINT NOT NULL COMMENT '所属用户ID',
    title VARCHAR(128) NOT NULL COMMENT '会话标题',
    last_page_path VARCHAR(256) COMMENT '最近提问页面路径',
    message_count INT NOT NULL DEFAULT 0 COMMENT '消息条数',
    deleted BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否逻辑删除（FALSE-未删除/TRUE-已删除）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='ERP帮助助手问答会话表';

CREATE INDEX idx_ai_assistant_session_owner ON ai_assistant_session (tenant_id, user_id, deleted, updated_at);

CREATE TABLE ai_assistant_message (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    session_id BIGINT NOT NULL COMMENT '会话ID（逻辑关联ai_assistant_session.id）',
    user_id BIGINT NOT NULL COMMENT '所属用户ID',
    role VARCHAR(16) NOT NULL COMMENT '消息角色（USER-用户/ASSISTANT-助手）',
    content TEXT NOT NULL COMMENT '消息内容',
    page_path VARCHAR(256) COMMENT '提问页面路径',
    references_json JSON COMMENT '参考章节JSON',
    routes_json JSON COMMENT '授权站内路由JSON',
    model VARCHAR(128) COMMENT '模型名称',
    prompt_tokens INT NOT NULL DEFAULT 0 COMMENT '提示Token数',
    completion_tokens INT NOT NULL DEFAULT 0 COMMENT '生成Token数',
    latency_ms INT NOT NULL DEFAULT 0 COMMENT '响应耗时（毫秒）',
    fallback_mode VARCHAR(32) NOT NULL DEFAULT 'LLM' COMMENT '回答模式（LLM-模型/ OFFLINE_SEARCH-离线检索/LLM_ERROR-模型降级）',
    feedback VARCHAR(16) COMMENT '反馈类型（UP-点赞/DOWN-点踩）',
    feedback_reason VARCHAR(256) COMMENT '反馈原因',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='ERP帮助助手问答消息表';

CREATE INDEX idx_ai_assistant_message_session ON ai_assistant_message (tenant_id, session_id, user_id, created_at);
CREATE INDEX idx_ai_assistant_message_owner ON ai_assistant_message (tenant_id, user_id, created_at);

-- ---------------------------------------------------------------------------
-- 外部 Agent 调用网关域（erp-agent，租户级；agt_oauth_client 支持全局或租户级预注册）
-- ---------------------------------------------------------------------------

CREATE TABLE agt_oauth_client (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NULL COMMENT '租户ID（NULL表示全局预注册客户端）',
    client_id VARCHAR(128) NOT NULL COMMENT 'OAuth客户端标识（全局唯一）',
    client_name VARCHAR(128) NOT NULL COMMENT 'OAuth客户端名称',
    client_type VARCHAR(32) NOT NULL COMMENT '客户端类型（PRE_REGISTERED-预注册/DCR-动态注册）',
    redirect_uris_json JSON NOT NULL COMMENT '允许的回调地址JSON数组',
    allowed_scopes VARCHAR(512) NOT NULL COMMENT '允许申请的权限范围（空格分隔）',
    status VARCHAR(32) NOT NULL COMMENT '客户端状态（ACTIVE-启用/INACTIVE-停用/REVOKED-已撤销）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='外部Agent OAuth客户端表';

CREATE UNIQUE INDEX uk_agt_oauth_client_client_id ON agt_oauth_client (client_id);
CREATE INDEX idx_agt_oauth_client_tenant ON agt_oauth_client (tenant_id, status);

CREATE TABLE agt_oauth_grant (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    user_id BIGINT NOT NULL COMMENT '被委托员工用户ID',
    client_id VARCHAR(128) NOT NULL COMMENT 'OAuth客户端标识（逻辑关联agt_oauth_client.client_id）',
    scopes VARCHAR(512) NOT NULL COMMENT '本次授权权限范围（空格分隔）',
    allowed_store_ids_json JSON NOT NULL COMMENT '授权门店子集JSON数组',
    refresh_token_hash VARCHAR(128) COMMENT 'Refresh Token哈希（轮换后更新）',
    status VARCHAR(32) NOT NULL COMMENT '授权状态（ACTIVE-生效/REVOKED-已撤销）',
    last_used_at DATETIME(3) COMMENT '最近调用时间',
    revoked_at DATETIME(3) COMMENT '撤销时间',
    expires_at DATETIME(3) COMMENT '授权到期时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'
) COMMENT='员工Agent OAuth授权记录表';

CREATE INDEX idx_agt_oauth_grant_owner ON agt_oauth_grant (tenant_id, user_id, status);
CREATE INDEX idx_agt_oauth_grant_client ON agt_oauth_grant (tenant_id, client_id, status);
CREATE UNIQUE INDEX uk_agt_oauth_grant_refresh ON agt_oauth_grant (refresh_token_hash);

-- Demo-only seed fragment. Included into db/init/demo/V1__demo_init.sql.
-- Never load this fragment in production.
-- Flattened demo seed: baseline plus all historical incremental seeds in former execution order.
INSERT INTO plt_tenant
    (id, tenant_code, tenant_name, status, created_at, logo_url, theme_color,
     contact_name, contact_mobile, plan_id, max_stores, max_users, expired_at, updated_at)
VALUES
    (1001, 'TENANT_A', '华东汽车集团', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00',
     '/tenant-logos/tenant-a.svg', '#1f6feb', '王集团', '13800000001', 8102, 5, 100,
     TIMESTAMP '2027-12-31 23:59:59', TIMESTAMP '2026-12-19 09:00:00'),
    (1002, 'TENANT_B', '北方汽车集团', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00',
     '/tenant-logos/tenant-b.svg', '#0f766e', '赵集团', '13900000001', 8101, 1, 10,
     TIMESTAMP '2027-12-31 23:59:59', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_store (id, tenant_id, store_code, store_name, status, created_at, updated_at) VALUES
    (1101, 1001, 'A1', 'A1 旗舰店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (1102, 1001, 'A2', 'A2 城东店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (1103, 1001, 'A3', 'A3 城西店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (1201, 1002, 'B1', 'B1 北方店', 'OPEN', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at, updated_at) VALUES
    (2001, 1001, 'GROUP_ADMIN', '集团管理员', 'ALL_TENANT', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (2002, 1001, 'SALES_CONSULTANT', '销售顾问', 'SELF', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (2003, 1001, 'STORE_FINANCE', '门店财务', 'STORE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (2004, 1002, 'SALES_CONSULTANT', '销售顾问', 'SELF', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (2005, 1001, 'STORE_GM', '门店总经理', 'STORE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (2006, 1001, 'GROUP_FINANCE', '集团财务主管', 'ALL_TENANT', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at) VALUES
    (3001, 1001, 'admin-a', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '王集团', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3002, 1001, 'sales-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '李销售', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3003, 1001, 'cashier-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '陈出纳', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3004, 1002, 'sales-b1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '赵销售', 1201, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3005, 1001, 'gm-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '张店总', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3006, 1001, 'gfinance-a', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '刘财务', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3101, 1001, 3001, 2001, 0),
    (3102, 1001, 3002, 2002, 1101),
    (3103, 1001, 3003, 2003, 1101),
    (3104, 1002, 3004, 2004, 1201),
    (3105, 1001, 3005, 2005, 1101),
    (3107, 1001, 3005, 2005, 1102),
    (3106, 1001, 3006, 2006, 0);

INSERT INTO mst_brand (id, tenant_id, brand_code, brand_name, brand_scope, logo_url, sort_order, status, created_at, updated_at) VALUES
    (3501, 1001, 'LYNKCO', '领克', 'VEHICLE', NULL, 1, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3502, 1001, 'ZEEKR', '极氪', 'VEHICLE', NULL, 2, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3503, 1001, 'GEELY', '吉利', 'VEHICLE', NULL, 3, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3504, 1001, 'BMW', '宝马', 'VEHICLE', NULL, 4, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3505, 1001, 'BENZ', '奔驰', 'VEHICLE', NULL, 5, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3511, 1002, 'LYNKCO', '领克', 'VEHICLE', NULL, 1, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO mst_vehicle_spu (id, tenant_id, brand_id, spu_code, spu_name, body_type, segment, status, created_at, updated_at) VALUES
    (3601, 1001, 3501, 'SPU-LYNKCO-03', '领克 03', 'SEDAN', 'B', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3602, 1001, 3502, 'SPU-ZEEKR-001', '极氪 001', 'HATCHBACK', 'C', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3603, 1001, 3503, 'SPU-GEELY-星越L', '吉利 星越L', 'SUV', 'C', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3604, 1001, 3504, 'SPU-BMW-3', '宝马 3 系', 'SEDAN', 'B', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3605, 1001, 3505, 'SPU-BENZ-C', '奔驰 C 级', 'SEDAN', 'B', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3611, 1002, 3511, 'SPU-LYNKCO-08', '领克 08', 'SUV', 'C', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO mst_vehicle_sku (id, tenant_id, spu_id, sku_code, sku_name, model_year, fuel_type, trim_name, spec_json, msrp_cents, min_retail_price_cents, max_retail_price_cents, approval_status, status, created_at, updated_at) VALUES
    (4001, 1001, 3601, 'LYNKCO-03-2026', '领克 03 2026 2.0TD 劲Pro', 2026, 'ICE', '劲Pro', NULL,
     16000000, 14500000, 16000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (4002, 1001, 3602, 'ZEEKR-001-2026', '极氪 001 2026 WE 版', 2026, 'EV', 'WE 版', NULL,
     26900000, 25000000, 26900000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (4003, 1001, 3603, 'GEELY-XINGYUE-2026', '吉利 星越L 2026 2.0T 豪华型', 2026, 'ICE', '豪华型', NULL,
     16000000, 14500000, 16000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (4004, 1001, 3604, 'BMW-325LI-2026', '宝马 325Li 2026 M 运动套装', 2026, 'ICE', 'M 运动套装', NULL,
     34000000, 29000000, 34000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (4005, 1001, 3605, 'BENZ-C260L-2026', '奔驰 C 260 L 2026 运动版', 2026, 'ICE', '运动版', NULL,
     36500000, 31000000, 36500000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (4011, 1002, 3611, 'LYNKCO-08-2026', '领克 08 2026 EM-P 长续航', 2026, 'PHEV', '长续航', NULL,
     22000000, 20000000, 22000000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_store_brand (id, tenant_id, store_id, brand_id, status, created_at, updated_at) VALUES
    (3701, 1001, 1101, 3501, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3702, 1001, 1101, 3502, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3703, 1001, 1101, 3503, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3704, 1001, 1101, 3504, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3705, 1001, 1101, 3505, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3706, 1001, 1102, 3501, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3707, 1001, 1102, 3504, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3708, 1001, 1103, 3505, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (3709, 1002, 1201, 3511, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO veh_vehicle_unit
    (id, tenant_id, store_id, vin, vehicle_sku_id, purchase_price_cents, cert_status, status, damage_status, pdi_status,
     locked_biz_type, locked_biz_id, inbound_at, version)
VALUES
    (5001, 1001, 1101, 'VIN-LYNKCO-03-001', 4001, 14500000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5002, 1001, 1101, 'VIN-ZEEKR-001-001', 4002, 25000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5003, 1001, 1101, 'VIN-BMW-325-001', 4004, 29000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5004, 1001, 1101, 'VIN-BENZ-C260-001', 4005, 31000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5005, 1001, 1101, 'VIN-GEELY-XY-001', 4003, 14500000, 'IN_STORE', 'SALES_LOCKED', 'NONE', 'PENDING', 'SALES_ORDER', 7101, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5006, 1001, 1102, 'VIN-LYNKCO-03-002', 4001, 14500000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5007, 1001, 1102, 'VIN-BMW-325-002', 4004, 29000000, 'PLEDGED', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5008, 1001, 1103, 'VIN-BENZ-C260-002', 4005, 31000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5101, 1002, 1201, 'VIN-LYNKCO-08-001', 4011, 20000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0),
    (5102, 1002, 1201, 'VIN-LYNKCO-08-002', 4011, 20000000, 'IN_STORE', 'IN_STOCK', 'NONE', 'PENDING', NULL, NULL, TIMESTAMP '2026-12-18 09:30:00', 0);

INSERT INTO mst_customer (id, tenant_id, customer_no, customer_name, mobile, id_card_no, created_at, updated_at) VALUES
    (6001, 1001, 'CUS-A-001', '周先生', '13800001001', '330102199001011234', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (6002, 1001, 'CUS-A-002', '吴女士', '13800001002', '330102199202022345', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (6003, 1001, 'CUS-A-003', '孙先生', '13800001003', '330102198803033456', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (6101, 1002, 'CUS-B-001', '郑先生', '13900002001', '110102198804044567', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO apr_rule (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at, updated_at) VALUES
    (8001, 1001, 0, 'SPECIAL_DELIVERY', '交车特批（店长 + 财务）', NULL,
     '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"STORE_FINANCE"}]',
     1, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sal_order (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin, vehicle_sale_price_cents, paid_amount_cents, status, created_at, signed_at, deposit_paid_at, full_paid_at, delivery_approved_at, expected_delivery_date, cancelled_at, delivered_at, updated_at) VALUES
    (7101, 1001, 1101, 'SO-DEMO-SIGNED-001', 6003, 3002, 5005, 'VIN-GEELY-XY-001',
     16000000, 0, 'SIGNED', TIMESTAMP '2026-12-18 09:05:00', TIMESTAMP '2026-12-18 09:05:00',
     NULL, NULL, NULL, DATE '2026-12-28', NULL, NULL, TIMESTAMP '2026-12-18 09:05:00');


INSERT INTO fin_receivable (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category, receivable_cents, received_cents, status, due_date, paid_at, closed_at, created_at, updated_at) VALUES
    (9401, 1001, 1101, 'AR-7101-BALANCE', 'VEHICLE_SALES', 7101, '孙先生', 'BALANCE',
     16000000, 0, 'UNPAID', DATE '2027-01-17', NULL, NULL, TIMESTAMP '2026-12-18 09:05:00', TIMESTAMP '2026-12-18 09:05:00');

INSERT INTO sal_order_item
    (id, tenant_id, store_id, order_id, item_type, item_name, amount_cents, is_gift)
VALUES
    (9451, 1001, 1101, 7101, 'VEHICLE', 'VIN-GEELY-XY-001', 16000000, FALSE);

INSERT INTO ext_esign_contract (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id, provider, ext_flow_id, sign_status, signed_file_id, sent_at, signed_at, expires_at, voided_at, created_at, updated_at) VALUES
    (9001, 1001, 1101, 'CONTRACT-A-2026-0001', 'MAIN', 'VEHICLE_SALES', 7101, 'DEMO_ESIGN',
     NULL, 'SIGNED', NULL, TIMESTAMP '2026-12-18 09:05:00', TIMESTAMP '2026-12-18 09:10:00',
     TIMESTAMP '2026-12-25 09:05:00', NULL, TIMESTAMP '2026-12-18 09:05:00', TIMESTAMP '2026-12-18 09:05:00');

INSERT INTO fin_accounting_period (id, tenant_id, store_id, period_month, status, closed_by, closed_at, reopened_at, reopen_approval_id, reopen_reason, created_at, updated_at) VALUES
    (9101, 1001, 1101, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (9102, 1001, 1102, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (9103, 1001, 1103, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00'),
    (9104, 1001, 1101, '2026-11', 'CLOSED', 3001, TIMESTAMP '2026-12-01 09:00:00', NULL, NULL, NULL, TIMESTAMP '2026-11-01 09:00:00', TIMESTAMP '2026-11-01 09:00:00'),
    (9105, 1001, 1101, '2026-10', 'CLOSED', 3001, TIMESTAMP '2026-11-01 09:00:00', NULL, NULL, NULL, TIMESTAMP '2026-10-01 09:00:00', TIMESTAMP '2026-10-01 09:00:00'),
    (9111, 1002, 1201, '2026-12', 'OPEN', NULL, NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-18 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO fin_vehicle_cost_item (id, tenant_id, store_id, vehicle_unit_id, vin, cost_type, direction, amount_cents, biz_occurred_at, accounting_period, biz_type, biz_id, remark, created_at, updated_at) VALUES
    (9201, 1001, 1101, 5001, 'VIN-LYNKCO-03-001', 'PURCHASE', 'ADD', 14500000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5001, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9202, 1001, 1101, 5001, 'VIN-LYNKCO-03-001', 'OEM_REBATE', 'DEDUCT', 500000,
     TIMESTAMP '2026-12-18 10:00:00', '2026-12', 'REBATE', 9202, '演示主机厂返利', TIMESTAMP '2026-12-18 10:00:00', TIMESTAMP '2026-12-18 10:00:00'),
    (9203, 1001, 1101, 5002, 'VIN-ZEEKR-001-001', 'PURCHASE', 'ADD', 25000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5002, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9204, 1001, 1101, 5003, 'VIN-BMW-325-001', 'PURCHASE', 'ADD', 29000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5003, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9205, 1001, 1101, 5004, 'VIN-BENZ-C260-001', 'PURCHASE', 'ADD', 31000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5004, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9206, 1001, 1101, 5005, 'VIN-GEELY-XY-001', 'PURCHASE', 'ADD', 14500000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5005, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9207, 1001, 1102, 5006, 'VIN-LYNKCO-03-002', 'PURCHASE', 'ADD', 14500000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5006, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9208, 1001, 1102, 5007, 'VIN-BMW-325-002', 'PURCHASE', 'ADD', 29000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5007, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9209, 1001, 1103, 5008, 'VIN-BENZ-C260-002', 'PURCHASE', 'ADD', 31000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5008, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9211, 1002, 1201, 5101, 'VIN-LYNKCO-08-001', 'PURCHASE', 'ADD', 20000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5101, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00'),
    (9212, 1002, 1201, 5102, 'VIN-LYNKCO-08-002', 'PURCHASE', 'ADD', 20000000,
     TIMESTAMP '2026-12-18 09:30:00', '2026-12', 'VEHICLE_INBOUND', 5102, '演示采购成本', TIMESTAMP '2026-12-18 09:30:00', TIMESTAMP '2026-12-18 09:30:00');

INSERT INTO veh_vehicle_txn
    (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status, to_status, biz_type, biz_id, remark, created_at, updated_at)
SELECT 9300 + id, tenant_id, store_id, id, vin, 'INBOUND', NULL, 'IN_STOCK',
       'VEHICLE_INBOUND', id, '演示期初入库', inbound_at, inbound_at
FROM veh_vehicle_unit
WHERE id IN (5001, 5002, 5003, 5004, 5006, 5007, 5008, 5101, 5102);

INSERT INTO veh_vehicle_txn (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status, to_status, biz_type, biz_id, remark, created_at, updated_at) VALUES
    (9805, 1001, 1101, 5005, 'VIN-GEELY-XY-001', 'LOCK', 'IN_STOCK', 'SALES_LOCKED',
     'SALES_ORDER', 7101, '演示签约锁车', TIMESTAMP '2026-12-18 09:05:00', TIMESTAMP '2026-12-18 09:05:00');

-- 售后维保、配件 FIFO 与仓库演示数据

-- Demo-only aftersales seed: roles, users, parts, FIFO stock, approval rule and one closed work order.

INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at, updated_at) VALUES
    (2011, 1001, 'SERVICE_ADVISOR', '服务顾问', 'STORE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (2012, 1001, 'TECHNICIAN', '维修技师', 'STORE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (2013, 1001, 'QC_INSPECTOR', '质检员', 'STORE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (2014, 1001, 'WAREHOUSE_KEEPER', '配件库管', 'STORE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (2015, 1001, 'AFTERSALES_MANAGER', '售后经理', 'STORE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at) VALUES
    (3011, 1001, 'sa-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '钱顾问', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (3012, 1001, 'tech-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '吴技师', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (3013, 1001, 'qc-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '郑质检', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (3014, 1001, 'parts-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '冯库管', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (3015, 1001, 'aftmgr-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '褚经理', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3201, 1001, 3011, 2011, 1101),
    (3202, 1001, 3012, 2012, 1101),
    (3203, 1001, 3013, 2013, 1101),
    (3204, 1001, 3014, 2014, 1101),
    (3205, 1001, 3015, 2015, 1101);

INSERT INTO apr_rule (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at, updated_at) VALUES
    (8002, 1001, 0, 'AFTER_DISCOUNT', '售后折让审批（售后经理）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_part_spu (id, tenant_id, brand_id, spu_code, spu_name, category_code, is_accessory, unit, common_spec_json, status, created_at, updated_at) VALUES
    (4201, 1001, 3501, 'PART-SPU-FILTER', '机油滤清器', 'FILTER', FALSE, '个', NULL,
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (4202, 1001, 3501, 'PART-SPU-BRAKE', '前刹车片', 'BRAKE', FALSE, '套', NULL,
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (4203, 1001, 3501, 'PART-SPU-AIR', '空调滤芯', 'FILTER', FALSE, '个', NULL,
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_part_sku (id, tenant_id, spu_id, sku_code, sku_name, oem_part_no, pack_spec, retail_price_cents, min_retail_price_cents, max_retail_price_cents, ref_cost_cents, approval_status, status, created_at, updated_at) VALUES
    (4301, 1001, 4201, 'PART-OIL-FILTER', '原厂机油滤清器', 'OEM-90915-YZZE1', '1个/盒',
     8000, 6000, 9000, 4500, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (4302, 1001, 4202, 'PART-BRAKE-FRONT', '原厂前刹车片', 'OEM-BRAKE-001', '1套',
     30000, 26000, 32000, 12500, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (4303, 1001, 4203, 'PART-AIR-FILTER', '原厂空调滤芯', 'OEM-AIR-001', '1个/盒',
     9000, 7000, 10000, 4500, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_warehouse (id, tenant_id, store_id, warehouse_code, warehouse_name, warehouse_type, address, status, created_at, updated_at) VALUES
    (5501, 1001, 1101, 'WH-A1-PART', 'A1 配件仓', 'PART', 'A1 旗舰店售后配件仓',
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO aft_part_stock (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty, total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at, updated_at) VALUES
    (5601, 1001, 1101, 5501, 4301, 8, 0, 8, 37000, 2, 20, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (5602, 1001, 1101, 5501, 4302, 5, 0, 5, 63000, 1, 10, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (5603, 1001, 1101, 5501, 4303, 8, 0, 8, 37000, 2, 20, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO aft_part_stock_batch (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_no, source_type, source_biz_id, initial_qty, remaining_qty, unit_cost_cents, received_at, created_at, updated_at) VALUES
    (5701, 1001, 1101, 5501, 4301, 'B-OIL-20261201', 'PURCHASE_IN', 1, 3, 3, 4000,
     TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00'),
    (5702, 1001, 1101, 5501, 4301, 'B-OIL-20261210', 'PURCHASE_IN', 1, 5, 5, 5000,
     TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00'),
    (5703, 1001, 1101, 5501, 4302, 'B-BRAKE-20261205', 'PURCHASE_IN', 1, 2, 2, 12000,
     TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-05 09:00:00'),
    (5704, 1001, 1101, 5501, 4302, 'B-BRAKE-20261212', 'PURCHASE_IN', 1, 3, 3, 13000,
     TIMESTAMP '2026-12-12 09:00:00', TIMESTAMP '2026-12-12 09:00:00', TIMESTAMP '2026-12-12 09:00:00'),
    (5705, 1001, 1101, 5501, 4303, 'B-AIR-20261201', 'PURCHASE_IN', 1, 3, 3, 4000,
     TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00'),
    (5706, 1001, 1101, 5501, 4303, 'B-AIR-20261210', 'PURCHASE_IN', 1, 5, 5, 5000,
     TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00');

INSERT INTO aft_part_stock_txn (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_id, txn_type, direction, qty, unit_cost_cents, total_cost_cents, balance_after_qty, biz_type, biz_id, biz_line_id, ref_txn_id, biz_no, created_at, updated_at) VALUES
    (5801, 1001, 1101, 5501, 4301, 5701, 'PURCHASE_IN', 'IN', 3, 4000, 12000, 3,
     'PART_PURCHASE', 1, NULL, NULL, 'PO-DEMO-OIL-1', TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00'),
    (5802, 1001, 1101, 5501, 4301, 5702, 'PURCHASE_IN', 'IN', 5, 5000, 25000, 5,
     'PART_PURCHASE', 1, NULL, NULL, 'PO-DEMO-OIL-2', TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00'),
    (5803, 1001, 1101, 5501, 4302, 5703, 'PURCHASE_IN', 'IN', 2, 12000, 24000, 2,
     'PART_PURCHASE', 2, NULL, NULL, 'PO-DEMO-BRAKE-1', TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-05 09:00:00'),
    (5804, 1001, 1101, 5501, 4302, 5704, 'PURCHASE_IN', 'IN', 3, 13000, 39000, 3,
     'PART_PURCHASE', 2, NULL, NULL, 'PO-DEMO-BRAKE-2', TIMESTAMP '2026-12-12 09:00:00', TIMESTAMP '2026-12-12 09:00:00');

INSERT INTO mst_customer_vehicle (id, tenant_id, vin, customer_id, vehicle_sku_id, brand_name, model_name, source_type, sold_store_id, sold_order_id, delivered_at, created_at, last_service_store_id, last_service_at, last_service_mileage_km, updated_at) VALUES
    (6501, 1001, 'VIN-DEMO-AFT-001', 6001, 4001, '领克', '领克 03 2026 2.0TD 劲Pro', 'EXTERNAL',
     1101, NULL, NULL, TIMESTAMP '2026-12-15 09:20:00', 1101, TIMESTAMP '2026-12-15 12:20:00', 23000, TIMESTAMP '2026-12-15 09:20:00');

INSERT INTO aft_reception (id, tenant_id, store_id, reception_no, customer_id, customer_vehicle_id, vin, plate_no, service_advisor_id, mileage_km, fuel_level_pct, ocr_raw_json, inspection_photo_ids_json, damage_marks_json, customer_complaint, status, arrived_at, converted_at, cancelled_at, created_at, updated_at) VALUES
    (7101, 1001, 1101, 'RC-DEMO-001', 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01',
     3011, 23000, 60, NULL, NULL, NULL, '常规保养（演示样例）', 'CONVERTED',
     TIMESTAMP '2026-12-15 09:30:00', TIMESTAMP '2026-12-15 09:40:00', NULL,
     TIMESTAMP '2026-12-15 09:30:00', TIMESTAMP '2026-12-15 09:40:00');

INSERT INTO aft_work_order (id, tenant_id, store_id, wo_no, reception_id, orig_wo_id, customer_id, customer_vehicle_id, vin, plate_no, service_advisor_id, repair_type, is_waiting_parts, has_pending_addendum, claim_doc_file_id, labor_total_cents, part_total_cents, discount_cents, discount_approval_id, receivable_total_cents, paid_total_cents, status, dispatched_at, repair_started_at, promised_finish_at, qc_by, qc_at, settled_at, closed_at, cancelled_at, created_at, updated_at) VALUES
    (7001, 1001, 1101, 'WO-DEMO-CLOSED-001', 7101, NULL, 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01',
     3011, 'MAINTENANCE', FALSE, FALSE, NULL, 15000, 8000, 0, NULL, 23000, 23000, 'CLOSED',
     TIMESTAMP '2026-12-15 09:45:00', TIMESTAMP '2026-12-15 09:50:00', TIMESTAMP '2026-12-15 12:20:00',
     3013, TIMESTAMP '2026-12-15 11:50:00', TIMESTAMP '2026-12-15 12:00:00',
     TIMESTAMP '2026-12-15 12:20:00', NULL, TIMESTAMP '2026-12-15 09:40:00', TIMESTAMP '2026-12-15 12:20:00');

INSERT INTO aft_work_order_labor (id, tenant_id, store_id, wo_id, labor_code, labor_name, std_hours, hour_price_cents, discount_cents, amount_cents, payer_type, payer_id, is_addendum, addendum_confirmed, technician_id, status, created_at, updated_at) VALUES
    (7301, 1001, 1101, 7001, 'OIL_CHANGE', '常规保养工时', 1.00, 15000, 0, 15000, 'CUSTOMER', 6001,
     FALSE, TRUE, 3012, 'COMPLETED', TIMESTAMP '2026-12-15 09:40:00', TIMESTAMP '2026-12-15 09:40:00');

INSERT INTO aft_work_order_part (id, tenant_id, store_id, wo_id, part_sku_id, part_code, part_name, req_qty, issued_qty, returned_qty, sale_price_cents, fifo_cost_total_cents, discount_cents, amount_cents, payer_type, payer_id, is_addendum, addendum_confirmed, created_at, updated_at) VALUES
    (7401, 1001, 1101, 7001, 4301, 'PART-OIL-FILTER', '原厂机油滤清器', 1, 1, 0, 8000, 4000, 0, 8000,
     'CUSTOMER', 6001, FALSE, TRUE, TIMESTAMP '2026-12-15 09:40:00', TIMESTAMP '2026-12-15 09:40:00');

INSERT INTO ext_esign_contract (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id, provider, ext_flow_id, sign_status, signed_file_id, sent_at, signed_at, expires_at, voided_at, created_at, updated_at) VALUES
    (7601, 1001, 1101, 'AFTERSALES-WO-DEMO-CLOSED-001-MAIN', 'MAIN', 'AFTERSALES_AUTH', 7001,
     'DEMO_ESIGN', NULL, 'SIGNED', NULL, TIMESTAMP '2026-12-15 09:32:00', TIMESTAMP '2026-12-15 09:35:00',
     TIMESTAMP '2026-12-22 09:32:00', NULL, TIMESTAMP '2026-12-15 09:32:00', TIMESTAMP '2026-12-15 09:32:00');

INSERT INTO fin_receivable (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category, receivable_cents, received_cents, status, due_date, paid_at, closed_at, created_at, updated_at) VALUES
    (7501, 1001, 1101, 'AR-WO-DEMO-CLOSED-001-CUSTOMER-6001', 'WORK_ORDER', 7001, '周先生',
     'AFTERSALES_SETTLE', 23000, 23000, 'PAID', DATE '2026-12-15', TIMESTAMP '2026-12-15 12:00:00', NULL,
     TIMESTAMP '2026-12-15 12:00:00', TIMESTAMP '2026-12-15 12:00:00');

-- 平台运营演示数据（租户品牌与套餐配额已并入上方 plt_tenant 初始行）

-- Demo-only platform seed: plans, platform admin, and tenant quota/contact fields.

INSERT INTO plt_tenant_plan (id, plan_code, plan_name, default_max_stores, default_max_users, feature_flags_json, status, created_at, updated_at) VALUES
    (8101, 'STARTER', '基础版', 1, 10, NULL, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8102, 'GROWTH', '成长版', 5, 100, NULL, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8103, 'ENTERPRISE', '企业版', 1000, 1000, NULL, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO plt_platform_user (id, username, password_hash, real_name, status, created_at, updated_at) VALUES (8201, 'platform-admin',
        '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa',
        '平台运营', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO apr_rule (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at, updated_at) VALUES
    (8003, 1001, 0, 'PERIOD_REOPEN', '反关账审批（集团财务主管）', NULL,
     '[{"step":1,"role":"GROUP_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_warehouse (id, tenant_id, store_id, warehouse_code, warehouse_name, warehouse_type, address, status, created_at, updated_at) VALUES
    (5502, 1001, 1102, 'WH-A2-PART', 'A2 配件仓', 'PART', 'A2 城东店售后配件仓',
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at) VALUES
    (3016, 1001, 'parts-a2', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', 'A2 库管', 1102, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3206, 1001, 3016, 2014, 1102);

INSERT INTO aft_part_stock (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty, total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at, updated_at) VALUES
    (5611, 1001, 1102, 5502, 4301, 3, 0, 3, 15000, 1, 20, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (5612, 1001, 1102, 5502, 4302, 2, 0, 2, 26000, 1, 10, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO aft_part_stock_batch (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_no, source_type, source_biz_id, initial_qty, remaining_qty, unit_cost_cents, received_at, created_at, updated_at) VALUES
    (5711, 1001, 1102, 5502, 4301, 'B-A2-OIL-20261215', 'PURCHASE_IN', 1, 3, 3, 5000,
     TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00'),
    (5712, 1001, 1102, 5502, 4302, 'B-A2-BRAKE-20261215', 'PURCHASE_IN', 1, 2, 2, 13000,
     TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00');

INSERT INTO aft_part_stock_txn (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_id, txn_type, direction, qty, unit_cost_cents, total_cost_cents, balance_after_qty, biz_type, biz_id, biz_line_id, ref_txn_id, biz_no, created_at, updated_at) VALUES
    (5811, 1001, 1102, 5502, 4301, 5711, 'PURCHASE_IN', 'IN', 3, 5000, 15000, 3,
     'PART_PURCHASE', 1, NULL, NULL, 'PO-A2-OIL-1', TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00'),
    (5812, 1001, 1102, 5502, 4302, 5712, 'PURCHASE_IN', 'IN', 2, 13000, 26000, 2,
     'PART_PURCHASE', 2, NULL, NULL, 'PO-A2-BRAKE-1', TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00');

INSERT INTO apr_rule (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at, updated_at) VALUES
    (8004, 1001, 0, 'AFTER_TRANSFER', '跨店调拨审批（售后经理）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8005, 1001, 0, 'AFTER_STOCKTAKE', '配件盘点审批（售后经理）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8006, 1001, 0, 'AFTER_REVERSAL', '反结算审批（售后经理 + 门店财务）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"},{"step":2,"role":"STORE_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_supplier (id, tenant_id, supplier_code, supplier_name, status, created_at, updated_at) VALUES
    (6201, 1001, 'SUP-OEM-A', '华东原厂配件供应中心', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (6202, 1001, 'SUP-LOCAL-A', '城东汽配经销部', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (6203, 1001, 'SUP-OLD-A', '停用供应商', 'INACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at) VALUES
    (3017, 1001, 'aftmgr-a2', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', 'A2 售后经理', 1102, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3207, 1001, 3017, 2015, 1102);

INSERT INTO apr_rule (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at, updated_at) VALUES
    (8007, 1001, 0, 'PART_PURCHASE', '配件采购审批（低额：售后经理）',
     '{"amount_cents":{"lt":5000000}}',
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8008, 1001, 0, 'PART_PURCHASE', '配件采购审批（高额：售后经理 + 集团财务）',
     '{"amount_cents":{"gte":5000000}}',
     '[{"step":1,"role":"AFTERSALES_MANAGER"},{"step":2,"role":"GROUP_FINANCE"}]', 2, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

-- Demo-only CRM seed: sales manager account, channels, campaign, lead, rules, tasks and appointment.

INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at, updated_at) VALUES
    (2016, 1001, 'SALES_MANAGER', '展厅经理', 'STORE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at) VALUES
    (3018, 1001, 'salesmgr-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', 'A1 展厅经理', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3208, 1001, 3018, 2016, 1101);

INSERT INTO crm_channel (id, tenant_id, parent_id, channel_level, channel_code, channel_name, channel_type, status, created_at, updated_at) VALUES
    (8101, 1001, 0, 1, 'ONLINE_MEDIA', '线上垂媒', 'ONLINE_MEDIA', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8102, 1001, 0, 1, 'SHORT_VIDEO', '短视频', 'SHORT_VIDEO', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8103, 1001, 8101, 2, 'DCD', '懂车帝', 'ONLINE_MEDIA', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8104, 1001, 8102, 2, 'DOUYIN', '抖音', 'SHORT_VIDEO', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO crm_campaign (id, tenant_id, store_id, campaign_code, campaign_name, channel_id, start_at, end_at, budget_cents, actual_cost_cents, status, created_at, updated_at) VALUES
    (8201, 1001, 1101, 'CAMP-2026-12-DCD', '十二月懂车帝线索活动', 8103,
     TIMESTAMP '2026-12-01 00:00:00', TIMESTAMP '2026-12-31 23:59:59', 5000000, 1200000, 'ACTIVE', TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00');

INSERT INTO crm_lead (id, tenant_id, store_id, lead_no, customer_id, customer_name, mobile, channel_id, campaign_id, intention_vehicle_sku_id, intention_level, owner_user_id, status, is_group_duplicate, next_follow_at, first_followed_at, last_followed_at, converted_at, lost_at, created_at, updated_at) VALUES
    (8301, 1001, 1101, 'LEAD-8301', 6001, '周先生', '13800001001', 8103, 8201, 4001, 'A', 3002, 'FOLLOWING', FALSE,
     TIMESTAMP '2026-12-20 10:00:00', TIMESTAMP '2026-12-19 09:30:00', TIMESTAMP '2026-12-19 09:30:00',
     NULL, NULL, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:30:00');

INSERT INTO crm_lead_follow_up (id, tenant_id, store_id, lead_id, operator_id, follow_type, content, next_follow_at, created_at, updated_at) VALUES
    (8401, 1001, 1101, 8301, 3002, 'PHONE', '已电话沟通，客户关注领克 03 现车', TIMESTAMP '2026-12-20 10:00:00', TIMESTAMP '2026-12-19 09:30:00', TIMESTAMP '2026-12-19 09:30:00');

INSERT INTO crm_care_rule (id, tenant_id, store_id, brand_id, fuel_type, care_type, trigger_months, trigger_km, advance_days, auto_touch_channels_json, msg_template_code, freq_limit_days, status, created_at, updated_at) VALUES
    (8501, 1001, 0, NULL, 'ALL', 'FIRST_MAINTENANCE', 3, 5000, 15, '["SMS"]', 'CARE_FIRST_MAINT', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8502, 1001, 0, NULL, 'ICE', 'REGULAR_MAINTENANCE', 6, 10000, 15, '["SMS"]', 'CARE_REGULAR_MAINT', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8503, 1001, 0, NULL, 'ALL', 'DELIVERY_FOLLOW_UP', NULL, NULL, 0, '["SMS"]', 'CARE_DELIVERY_FOLLOW', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8504, 1001, 0, NULL, 'ALL', 'SERVICE_FOLLOW_UP', NULL, NULL, 0, '["SMS"]', 'CARE_SERVICE_FOLLOW', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8505, 1001, 0, NULL, 'ALL', 'BIRTHDAY_CARE', NULL, NULL, 0, '["SMS"]', 'CARE_BIRTHDAY', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO crm_care_task (id, tenant_id, store_id, task_no, rule_id, care_type, cycle_key, customer_id, customer_vehicle_id, vin, due_date, assignee_user_id, status, appointment_id, completed_at, closed_at, created_at, updated_at) VALUES
    (8601, 1001, 1101, 'CT-8601', 8504, 'SERVICE_FOLLOW_UP', 'SERVICE_3D-20261215', 6001, 6501, 'VIN-DEMO-AFT-001', DATE '2026-12-20', 3011, 'PENDING', NULL, NULL, NULL, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8602, 1001, 1101, 'CT-8602', 8503, 'DELIVERY_FOLLOW_UP', 'DELIVERY_3D-20261218', 6001, 6501, 'VIN-DEMO-AFT-001', DATE '2026-12-21', 3011, 'APPOINTED', 8701, NULL, NULL, TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO crm_service_appointment (id, tenant_id, store_id, appt_no, care_task_id, customer_id, customer_vehicle_id, vin, plate_no, service_advisor_id, appointed_at, service_type, remark, status, arrived_at, cancelled_at, created_at, updated_at) VALUES
    (8701, 1001, 1101, 'APPT-8701', 8602, 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01', 3011,
     TIMESTAMP '2026-12-22 10:00:00', 'MAINTENANCE', '演示预约', 'CONFIRMED', NULL, NULL,
     TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');



INSERT INTO apr_rule (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at, updated_at) VALUES
    (8009, 1001, 0, 'VEH_PURCHASE', '整车采购审批（店长 + 集团财务）', NULL,
     '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"GROUP_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8010, 1001, 0, 'VEH_TRANSFER', '整车跨店调拨审批（调入门店店长）', NULL,
     '[{"step":1,"role":"STORE_GM"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8011, 1001, 0, 'SALES_REFUND', '新车退订审批（店长 + 门店财务）', NULL,
     '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"STORE_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8012, 1001, 0, 'VEH_STOCKTAKE', '整车盘点审批（店长）', NULL,
     '[{"step":1,"role":"STORE_GM"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_store_sku_price
    (id, tenant_id, store_id, sku_type, sku_id, store_retail_price_cents, status, updated_by, created_at, updated_at)
VALUES
    (8801, 1001, 1101, 'VEHICLE_SKU', 4001, 15800000, 'ACTIVE', 3001,
     TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8802, 1001, 1101, 'PART_SKU', 4301, 7800, 'ACTIVE', 3001,
     TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

-- 数据分析演示种子：跨月销售/财务汇总与每日库存快照（租户 1001 门店 1101/1102/1103）

INSERT INTO ana_daily_sales_summary
    (id, tenant_id, store_id, stat_date, brand_id, spu_id, new_order_count, new_order_amount_cents,
     signed_contract_count, delivery_count, delivery_revenue_cents, vehicle_revenue_cents,
     derivative_revenue_cents, finance_count, delivery_cycle_days_sum, delivery_cycle_count,
     refund_order_count, created_at, updated_at)
VALUES
    (9601, 1001, 1101, DATE '2026-10-18', 3501, 3601, 4, 62400000, 4, 3, 47400000, 46200000, 1200000, 1, 42, 3, 0, TIMESTAMP '2026-10-18 23:00:00', TIMESTAMP '2026-10-18 23:00:00'),
    (9602, 1001, 1101, DATE '2026-11-12', 3501, 3601, 5, 79000000, 5, 4, 63200000, 61600000, 1600000, 2, 48, 4, 0, TIMESTAMP '2026-11-12 23:00:00', TIMESTAMP '2026-11-12 23:00:00'),
    (9603, 1001, 1101, DATE '2026-11-20', 3502, 3602, 2, 53800000, 2, 2, 53600000, 52000000, 1600000, 1, 30, 2, 0, TIMESTAMP '2026-11-20 23:00:00', TIMESTAMP '2026-11-20 23:00:00'),
    (9604, 1001, 1101, DATE '2026-12-05', 3501, 3601, 3, 47400000, 3, 2, 31800000, 31000000, 800000, 1, 20, 2, 0, TIMESTAMP '2026-12-05 23:00:00', TIMESTAMP '2026-12-05 23:00:00'),
    (9605, 1001, 1101, DATE '2026-12-16', 3504, 3604, 2, 68000000, 2, 1, 33800000, 33000000, 800000, 0, 12, 1, 0, TIMESTAMP '2026-12-16 23:00:00', TIMESTAMP '2026-12-16 23:00:00'),
    (9611, 1001, 1102, DATE '2026-11-15', 3501, 3601, 3, 47400000, 3, 2, 31800000, 31000000, 800000, 1, 22, 2, 0, TIMESTAMP '2026-11-15 23:00:00', TIMESTAMP '2026-11-15 23:00:00'),
    (9612, 1001, 1102, DATE '2026-12-10', 3504, 3604, 2, 68000000, 2, 2, 67200000, 65600000, 1600000, 1, 26, 2, 0, TIMESTAMP '2026-12-10 23:00:00', TIMESTAMP '2026-12-10 23:00:00'),
    (9621, 1001, 1103, DATE '2026-12-08', 3505, 3605, 2, 72000000, 2, 1, 36000000, 35200000, 800000, 1, 15, 1, 0, TIMESTAMP '2026-12-08 23:00:00', TIMESTAMP '2026-12-08 23:00:00');

INSERT INTO ana_daily_inventory_snapshot
    (id, tenant_id, store_id, snapshot_date, brand_id, spu_id, in_transit_count, in_stock_count,
     sales_locked_count, transfer_locked_count, pdi_passed_count, damaged_locked_count,
     age_0_30_count, age_31_60_count, age_61_90_count, age_90_plus_count, cert_pledged_count,
     stock_purchase_cost_cents, created_at, updated_at)
VALUES
    (9701, 1001, 1101, DATE '2026-12-16', 3501, 3601, 0, 1, 1, 0, 0, 0, 2, 0, 0, 0, 0, 29000000, TIMESTAMP '2026-12-16 23:00:00', TIMESTAMP '2026-12-16 23:00:00'),
    (9702, 1001, 1101, DATE '2026-12-17', 3501, 3601, 0, 1, 1, 0, 0, 0, 2, 0, 0, 0, 0, 29000000, TIMESTAMP '2026-12-17 23:00:00', TIMESTAMP '2026-12-17 23:00:00'),
    (9703, 1001, 1101, DATE '2026-12-18', 3501, 3601, 0, 4, 1, 0, 0, 1, 4, 0, 1, 0, 0, 105500000, TIMESTAMP '2026-12-18 23:00:00', TIMESTAMP '2026-12-18 23:00:00'),
    (9704, 1001, 1101, DATE '2026-12-19', 3501, 3601, 0, 4, 1, 0, 0, 1, 3, 1, 1, 0, 0, 105500000, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9705, 1001, 1101, DATE '2026-12-20', 3501, 3601, 0, 4, 1, 0, 0, 1, 3, 1, 1, 0, 0, 105500000, TIMESTAMP '2026-12-20 00:30:00', TIMESTAMP '2026-12-20 00:30:00'),
    (9711, 1001, 1102, DATE '2026-12-18', 3501, 3601, 0, 2, 0, 0, 0, 0, 2, 0, 0, 0, 1, 43500000, TIMESTAMP '2026-12-18 23:00:00', TIMESTAMP '2026-12-18 23:00:00'),
    (9712, 1001, 1102, DATE '2026-12-19', 3501, 3601, 0, 2, 0, 0, 0, 0, 2, 0, 0, 0, 1, 43500000, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9713, 1001, 1102, DATE '2026-12-20', 3501, 3601, 0, 2, 0, 0, 0, 0, 2, 0, 0, 0, 1, 43500000, TIMESTAMP '2026-12-20 00:30:00', TIMESTAMP '2026-12-20 00:30:00'),
    (9721, 1001, 1103, DATE '2026-12-18', 3505, 3605, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 31000000, TIMESTAMP '2026-12-18 23:00:00', TIMESTAMP '2026-12-18 23:00:00'),
    (9722, 1001, 1103, DATE '2026-12-19', 3505, 3605, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 31000000, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9723, 1001, 1103, DATE '2026-12-20', 3505, 3605, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 31000000, TIMESTAMP '2026-12-20 00:30:00', TIMESTAMP '2026-12-20 00:30:00');

INSERT INTO ana_monthly_finance_summary
    (id, tenant_id, store_id, accounting_period, brand_id, is_internal_transfer, delivery_count,
     delivery_revenue_cents, snapshot_cost_cents, snapshot_gross_margin_cents, dynamic_cost_cents,
     dynamic_gross_margin_cents, rebate_deduction_cents, negative_margin_count,
     internal_transfer_count, internal_transfer_amount_cents, received_cents,
     paid_cents, refund_cents, penalty_retained_cents, invoice_count, invoice_amount_cents,
     created_at, updated_at)
VALUES
    (9801, 1001, 1101, '2026-10', 3501, FALSE, 3, 47400000, 43500000, 3900000, 43500000, 3900000, 0, 0, 0, 0, 47400000, 18000000, 0, 0, 3, 47400000, TIMESTAMP '2026-10-31 23:00:00', TIMESTAMP '2026-10-31 23:00:00'),
    (9802, 1001, 1101, '2026-11', 3501, FALSE, 4, 63200000, 58000000, 5200000, 58000000, 5200000, 0, 0, 0, 0, 63200000, 24000000, 0, 0, 4, 63200000, TIMESTAMP '2026-11-30 23:00:00', TIMESTAMP '2026-11-30 23:00:00'),
    (9803, 1001, 1101, '2026-11', 3502, FALSE, 2, 53600000, 50000000, 3600000, 50000000, 3600000, 0, 0, 0, 0, 53600000, 20000000, 0, 0, 2, 53600000, TIMESTAMP '2026-11-30 23:00:00', TIMESTAMP '2026-11-30 23:00:00'),
    (9804, 1001, 1101, '2026-12', 3501, FALSE, 2, 31800000, 29000000, 2800000, 28500000, 3300000, 500000, 0, 0, 0, 31800000, 12000000, 0, 0, 1, 15800000, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9805, 1001, 1101, '2026-12', 3504, FALSE, 1, 33800000, 29000000, 4800000, 29000000, 4800000, 0, 0, 0, 0, 33800000, 15000000, 0, 0, 1, 33800000, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9806, 1001, 1101, '2026-12', 3501, TRUE, 0, 0, 0, 0, 0, 0, 0, 0, 1, 18000000, 0, 0, 0, 0, 0, 0, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9811, 1001, 1102, '2026-11', 3501, FALSE, 2, 31800000, 29000000, 2800000, 29000000, 2800000, 0, 0, 0, 0, 31800000, 12000000, 0, 0, 2, 31800000, TIMESTAMP '2026-11-30 23:00:00', TIMESTAMP '2026-11-30 23:00:00'),
    (9812, 1001, 1102, '2026-12', 3504, FALSE, 2, 67200000, 58000000, 9200000, 58000000, 9200000, 0, 0, 0, 0, 67200000, 30000000, 0, 0, 2, 67200000, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9813, 1001, 1102, '2026-12', 3501, TRUE, 0, 0, 0, 0, 0, 0, 0, 0, 1, 18000000, 0, 0, 0, 0, 0, 0, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00'),
    (9821, 1001, 1103, '2026-12', 3505, FALSE, 1, 36000000, 31000000, 5000000, 31000000, 5000000, 0, 0, 0, 0, 36000000, 16000000, 0, 0, 1, 36000000, TIMESTAMP '2026-12-19 23:00:00', TIMESTAMP '2026-12-19 23:00:00');

-- Phase 3B-2 售后维保与 CRM 获客分析演示补充数据（独立 ID 段，不修改既有演示单据）

INSERT INTO mst_part_spu (id, tenant_id, brand_id, spu_code, spu_name, category_code, is_accessory, unit, common_spec_json, status, created_at, updated_at) VALUES
    (4291, 1001, 3501, 'PART-SPU-SLOW', '180天呆滞滤芯', 'FILTER', FALSE, '个', NULL,
     'ACTIVE', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00');

INSERT INTO mst_part_sku (id, tenant_id, spu_id, sku_code, sku_name, oem_part_no, pack_spec, retail_price_cents, min_retail_price_cents, max_retail_price_cents, ref_cost_cents, approval_status, status, created_at, updated_at) VALUES
    (4391, 1001, 4291, 'PART-SLOW-FILTER', '慢周转空调滤芯（呆滞演示）', 'OEM-SLOW-001', '1个/盒',
     6500, 5000, 7000, 3000, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00');

INSERT INTO aft_part_stock (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty, total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at, updated_at) VALUES
    (5681, 1001, 1101, 5501, 4391, 10, 0, 10, 30000, 2, 20, NULL, FALSE, 0, TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00');

INSERT INTO mst_warehouse (id, tenant_id, store_id, warehouse_code, warehouse_name, warehouse_type, address, status, created_at, updated_at) VALUES
    (5503, 1001, 1101, 'WH-A1-LOWSTOCK', 'A1 精品配件仓', 'PART', 'A1 旗舰店精品配件仓',
     'ACTIVE', TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00');

INSERT INTO aft_part_stock (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty, total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at, updated_at) VALUES
    (5682, 1001, 1101, 5503, 4303, 1, 0, 1, 5000, 3, 20, TIMESTAMP '2026-12-18 09:00:00', FALSE, 0, TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO aft_part_stock_batch (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_no, source_type, source_biz_id, initial_qty, remaining_qty, unit_cost_cents, received_at, created_at, updated_at) VALUES
    (5781, 1001, 1101, 5501, 4391, 'B-SLOW-20260501', 'PURCHASE_IN', 1, 10, 10, 3000,
     TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00');

INSERT INTO aft_part_stock_txn (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_id, txn_type, direction, qty, unit_cost_cents, total_cost_cents, balance_after_qty, biz_type, biz_id, biz_line_id, ref_txn_id, biz_no, created_at, updated_at) VALUES
    (5881, 1001, 1101, 5501, 4391, 5781, 'PURCHASE_IN', 'IN', 10, 3000, 30000, 10,
     'PART_PURCHASE', 1, NULL, NULL, 'PO-DEMO-SLOW-1', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00'),
    (5882, 1001, 1101, 5501, 4302, 5703, 'WO_ISSUE', 'OUT', 1, 12000, 12000, 1,
     'WORK_ORDER', 7901, 7791, NULL, 'WO-DEMO-CLOSED-003', TIMESTAMP '2026-12-15 12:05:00', TIMESTAMP '2026-12-15 12:05:00');

INSERT INTO mst_customer_vehicle (id, tenant_id, vin, customer_id, vehicle_sku_id, brand_name, model_name, source_type, sold_store_id, sold_order_id, delivered_at, created_at, last_service_store_id, last_service_at, last_service_mileage_km, updated_at) VALUES
    (6591, 1001, 'VIN-DEMO-RET-SELF', 6002, 4001, '领克', '领克 03 2026 2.0TD 劲Pro', 'SELF_SOLD',
     1101, 7911, TIMESTAMP '2026-06-01 10:00:00', TIMESTAMP '2026-06-01 10:00:00', 1101, TIMESTAMP '2026-11-15 10:00:00', 12300, TIMESTAMP '2026-11-15 10:00:00'),
    (6592, 1001, 'VIN-DEMO-RET-CROSS', 6003, 4001, '领克', '领克 03 2026 2.0TD 劲Pro', 'SELF_SOLD',
     1101, 7912, TIMESTAMP '2026-04-10 10:00:00', TIMESTAMP '2026-04-10 10:00:00', 1102, TIMESTAMP '2026-10-20 10:00:00', 9800, TIMESTAMP '2026-10-20 10:00:00'),
    (6593, 1001, 'VIN-DEMO-RET-DORMANT', 6001, 4001, '领克', '领克 03 2026 2.0TD 劲Pro', 'SELF_SOLD',
     1101, 7913, TIMESTAMP '2026-05-15 10:00:00', TIMESTAMP '2026-05-15 10:00:00', NULL, NULL, NULL, TIMESTAMP '2026-05-15 10:00:00'),
    (6594, 1001, 'VIN-DEMO-RET-OLD', 6002, 4002, '极氪', '极氪 001', 'SELF_SOLD',
     1101, 7914, TIMESTAMP '2025-10-15 10:00:00', TIMESTAMP '2025-10-15 10:00:00', 1101, TIMESTAMP '2026-01-15 10:00:00', 5500, TIMESTAMP '2026-01-15 10:00:00');

INSERT INTO veh_vehicle_unit (id, tenant_id, store_id, vin, vehicle_sku_id, purchase_price_cents, cert_status, status, damage_status, pdi_status, inbound_at, delivered_at, version, created_at, updated_at) VALUES
    (5091, 1001, 1101, 'VIN-DEMO-RET-SELF', 4001, 14500000, 'HANDED_OVER', 'DELIVERED', 'NONE', 'PASSED',
     TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-06-01 10:00:00', 0, TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-06-01 10:00:00'),
    (5092, 1001, 1101, 'VIN-DEMO-RET-CROSS', 4001, 14500000, 'HANDED_OVER', 'DELIVERED', 'NONE', 'PASSED',
     TIMESTAMP '2026-04-01 09:00:00', TIMESTAMP '2026-04-10 10:00:00', 0, TIMESTAMP '2026-04-01 09:00:00', TIMESTAMP '2026-04-10 10:00:00'),
    (5093, 1001, 1101, 'VIN-DEMO-RET-DORMANT', 4001, 14500000, 'HANDED_OVER', 'DELIVERED', 'NONE', 'PASSED',
     TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-15 10:00:00', 0, TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-15 10:00:00'),
    (5094, 1001, 1101, 'VIN-DEMO-RET-OLD', 4002, 25000000, 'HANDED_OVER', 'DELIVERED', 'NONE', 'PASSED',
     TIMESTAMP '2025-10-01 09:00:00', TIMESTAMP '2025-10-15 10:00:00', 0, TIMESTAMP '2025-10-01 09:00:00', TIMESTAMP '2025-10-15 10:00:00');

INSERT INTO sal_order (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin, vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method, created_at, signed_at, deposit_paid_at, full_paid_at, delivery_approved_at, expected_delivery_date, cancelled_at, delivered_at, updated_at) VALUES
    (7911, 1001, 1101, 'SO-DEMO-RET-SELF', 6002, 3018, 5091, 'VIN-DEMO-RET-SELF', 15000000, 15000000, 'DELIVERED', 'SPOT', 'FULL', TIMESTAMP '2026-05-20 09:00:00', TIMESTAMP '2026-05-20 09:00:00', TIMESTAMP '2026-05-20 09:10:00', TIMESTAMP '2026-05-25 09:00:00', TIMESTAMP '2026-06-01 09:30:00', DATE '2026-06-01', NULL, TIMESTAMP '2026-06-01 10:00:00', TIMESTAMP '2026-06-01 10:00:00'),
    (7912, 1001, 1101, 'SO-DEMO-RET-CROSS', 6003, 3005, 5092, 'VIN-DEMO-RET-CROSS', 15000000, 15000000, 'DELIVERED', 'SPOT', 'FULL', TIMESTAMP '2026-04-01 09:00:00', TIMESTAMP '2026-04-01 09:00:00', TIMESTAMP '2026-04-01 09:10:00', TIMESTAMP '2026-04-05 09:00:00', TIMESTAMP '2026-04-10 09:30:00', DATE '2026-04-10', NULL, TIMESTAMP '2026-04-10 10:00:00', TIMESTAMP '2026-04-10 10:00:00'),
    (7913, 1001, 1101, 'SO-DEMO-RET-DORMANT', 6001, 3002, 5093, 'VIN-DEMO-RET-DORMANT', 15000000, 15000000, 'DELIVERED', 'SPOT', 'FULL', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:10:00', TIMESTAMP '2026-05-08 09:00:00', TIMESTAMP '2026-05-15 09:30:00', DATE '2026-05-15', NULL, TIMESTAMP '2026-05-15 10:00:00', TIMESTAMP '2026-05-15 10:00:00'),
    (7914, 1001, 1101, 'SO-DEMO-RET-OLD', 6002, 3018, 5094, 'VIN-DEMO-RET-OLD', 26000000, 26000000, 'DELIVERED', 'SPOT', 'FULL', TIMESTAMP '2025-10-01 09:00:00', TIMESTAMP '2025-10-01 09:00:00', TIMESTAMP '2025-10-01 09:10:00', TIMESTAMP '2025-10-10 09:00:00', TIMESTAMP '2025-10-15 09:30:00', DATE '2025-10-15', NULL, TIMESTAMP '2025-10-15 10:00:00', TIMESTAMP '2025-10-15 10:00:00');

INSERT INTO sal_order_item (id, tenant_id, store_id, order_id, item_type, item_name, amount_cents, is_gift) VALUES
    (7951, 1001, 1101, 7911, 'VEHICLE', 'VIN-DEMO-RET-SELF', 15000000, FALSE),
    (7952, 1001, 1101, 7912, 'VEHICLE', 'VIN-DEMO-RET-CROSS', 15000000, FALSE),
    (7953, 1001, 1101, 7913, 'VEHICLE', 'VIN-DEMO-RET-DORMANT', 15000000, FALSE),
    (7954, 1001, 1101, 7914, 'VEHICLE', 'VIN-DEMO-RET-OLD', 26000000, FALSE);

INSERT INTO sal_delivery_record (id, tenant_id, store_id, order_id, vehicle_unit_id, vin, customer_vehicle_id, delivered_by, delivered_at, certificate_handed_over, accounting_period, created_at, updated_at) VALUES
    (7921, 1001, 1101, 7911, 5091, 'VIN-DEMO-RET-SELF', 6591, 3002, TIMESTAMP '2026-06-01 10:00:00', TRUE, '2026-06', TIMESTAMP '2026-06-01 10:00:00', TIMESTAMP '2026-06-01 10:00:00'),
    (7922, 1001, 1101, 7912, 5092, 'VIN-DEMO-RET-CROSS', 6592, 3002, TIMESTAMP '2026-04-10 10:00:00', TRUE, '2026-04', TIMESTAMP '2026-04-10 10:00:00', TIMESTAMP '2026-04-10 10:00:00'),
    (7923, 1001, 1101, 7913, 5093, 'VIN-DEMO-RET-DORMANT', 6593, 3002, TIMESTAMP '2026-05-15 10:00:00', TRUE, '2026-05', TIMESTAMP '2026-05-15 10:00:00', TIMESTAMP '2026-05-15 10:00:00'),
    (7924, 1001, 1101, 7914, 5094, 'VIN-DEMO-RET-OLD', 6594, 3002, TIMESTAMP '2025-10-15 10:00:00', TRUE, '2025-10', TIMESTAMP '2025-10-15 10:00:00', TIMESTAMP '2025-10-15 10:00:00');

INSERT INTO fin_vehicle_cost_item (id, tenant_id, store_id, vehicle_unit_id, vin, cost_type, direction, amount_cents, biz_occurred_at, accounting_period, biz_type, biz_id, remark, created_at, updated_at) VALUES
    (9291, 1001, 1101, 5091, 'VIN-DEMO-RET-SELF', 'PURCHASE', 'ADD', 12000000, TIMESTAMP '2026-05-01 09:00:00', '2026-06', 'VEHICLE_INBOUND', 5091, '留存演示采购成本', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00'),
    (9292, 1001, 1101, 5092, 'VIN-DEMO-RET-CROSS', 'PURCHASE', 'ADD', 12000000, TIMESTAMP '2026-04-01 09:00:00', '2026-04', 'VEHICLE_INBOUND', 5092, '跨店留存演示采购成本', TIMESTAMP '2026-04-01 09:00:00', TIMESTAMP '2026-04-01 09:00:00'),
    (9293, 1001, 1101, 5093, 'VIN-DEMO-RET-DORMANT', 'PURCHASE', 'ADD', 12000000, TIMESTAMP '2026-05-01 09:00:00', '2026-05', 'VEHICLE_INBOUND', 5093, '沉默车籍演示采购成本', TIMESTAMP '2026-05-01 09:00:00', TIMESTAMP '2026-05-01 09:00:00'),
    (9294, 1001, 1101, 5094, 'VIN-DEMO-RET-OLD', 'PURCHASE', 'ADD', 22000000, TIMESTAMP '2025-10-01 09:00:00', '2025-10', 'VEHICLE_INBOUND', 5094, '超期未回厂演示采购成本', TIMESTAMP '2025-10-01 09:00:00', TIMESTAMP '2025-10-01 09:00:00');

INSERT INTO aft_work_order (id, tenant_id, store_id, wo_no, reception_id, orig_wo_id, customer_id, customer_vehicle_id, vin, plate_no, service_advisor_id, repair_type, is_waiting_parts, has_pending_addendum, claim_doc_file_id, labor_total_cents, part_total_cents, discount_cents, discount_approval_id, receivable_total_cents, paid_total_cents, status, dispatched_at, repair_started_at, promised_finish_at, qc_by, qc_at, settled_at, closed_at, cancelled_at, created_at, updated_at) VALUES
    (7901, 1001, 1101, 'WO-DEMO-CLOSED-003', NULL, NULL, 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01',
     3011, 'REPAIR', FALSE, FALSE, NULL, 22000, 18000, 0, NULL, 40000, 40000, 'CLOSED',
     TIMESTAMP '2026-12-15 09:55:00', TIMESTAMP '2026-12-15 10:00:00', TIMESTAMP '2026-12-15 12:05:00',
     3013, TIMESTAMP '2026-12-15 11:50:00', TIMESTAMP '2026-12-15 11:55:00',
     TIMESTAMP '2026-12-15 12:05:00', NULL, TIMESTAMP '2026-12-15 09:50:00', TIMESTAMP '2026-12-15 12:05:00'),
    (7902, 1001, 1101, 'WO-DEMO-REWORK-001', NULL, 7001, 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01',
     3011, 'REWORK', FALSE, FALSE, NULL, 5000, 0, 0, NULL, 5000, 5000, 'CLOSED',
     TIMESTAMP '2026-12-17 09:55:00', TIMESTAMP '2026-12-17 10:00:00', TIMESTAMP '2026-12-17 12:10:00',
     3013, TIMESTAMP '2026-12-17 11:50:00', TIMESTAMP '2026-12-17 11:55:00',
     TIMESTAMP '2026-12-17 12:10:00', NULL, TIMESTAMP '2026-12-17 09:50:00', TIMESTAMP '2026-12-17 12:10:00'),
    (7903, 1001, 1101, 'WO-DEMO-ACCIDENT-001', NULL, NULL, 6002, 6591, 'VIN-DEMO-RET-SELF', '浙A·DEMO02',
     3011, 'ACCIDENT', FALSE, FALSE, NULL, 30000, 15000, 0, NULL, 45000, 45000, 'CLOSED',
     TIMESTAMP '2026-11-15 09:35:00', TIMESTAMP '2026-11-15 09:40:00', TIMESTAMP '2026-11-15 10:20:00',
     3013, TIMESTAMP '2026-11-15 09:50:00', TIMESTAMP '2026-11-15 10:00:00',
     TIMESTAMP '2026-11-15 10:20:00', NULL, TIMESTAMP '2026-11-15 09:30:00', TIMESTAMP '2026-11-15 10:20:00'),
    (7904, 1001, 1102, 'WO-DEMO-CROSS-001', NULL, NULL, 6003, 6592, 'VIN-DEMO-RET-CROSS', '浙A·DEMO03',
     3016, 'WARRANTY', FALSE, FALSE, NULL, 18000, 10000, 0, NULL, 28000, 28000, 'SETTLED',
     TIMESTAMP '2026-12-08 09:35:00', TIMESTAMP '2026-12-08 09:40:00', TIMESTAMP '2026-12-08 10:20:00',
     3013, TIMESTAMP '2026-12-08 09:50:00', TIMESTAMP '2026-12-08 10:00:00',
     NULL, NULL, TIMESTAMP '2026-12-08 09:30:00', TIMESTAMP '2026-12-08 10:00:00'),
    (7905, 1001, 1101, 'WO-DEMO-BODY-001', NULL, NULL, 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01',
     3011, 'PDI_INSTALL', FALSE, FALSE, NULL, 9000, 6000, 0, NULL, 15000, 15000, 'CLOSED',
     TIMESTAMP '2026-10-18 09:35:00', TIMESTAMP '2026-10-18 09:40:00', TIMESTAMP '2026-10-18 10:20:00',
     3013, TIMESTAMP '2026-10-18 09:50:00', TIMESTAMP '2026-10-18 10:00:00',
     TIMESTAMP '2026-10-18 10:20:00', NULL, TIMESTAMP '2026-10-18 09:30:00', TIMESTAMP '2026-10-18 10:20:00');

INSERT INTO aft_work_order_part (id, tenant_id, store_id, wo_id, part_sku_id, part_code, part_name, req_qty, issued_qty, returned_qty, sale_price_cents, fifo_cost_total_cents, discount_cents, amount_cents, payer_type, payer_id, addendum_confirmed, created_at, updated_at) VALUES
    (7791, 1001, 1101, 7901, 4302, 'PART-BRAKE-FRONT', '原厂前刹车片', 1, 1, 0, 18000, 12000, 0, 18000,
     'CUSTOMER', 6001, TRUE, TIMESTAMP '2026-12-15 09:50:00', TIMESTAMP '2026-12-15 09:50:00'),
    (7792, 1001, 1101, 7903, 4301, 'PART-OIL-FILTER', '原厂机油滤清器', 2, 2, 0, 16000, 8000, 0, 16000,
     'CUSTOMER', 6002, TRUE, TIMESTAMP '2026-11-15 09:30:00', TIMESTAMP '2026-11-15 09:30:00'),
    (7793, 1001, 1102, 7904, 4302, 'PART-BRAKE-FRONT', '原厂前刹车片', 1, 1, 0, 10000, 6000, 0, 10000,
     'OEM_WARRANTY', 6003, TRUE, TIMESTAMP '2026-12-08 09:30:00', TIMESTAMP '2026-12-08 09:30:00');

INSERT INTO aft_work_order_reversal (id, tenant_id, store_id, wo_id, approval_instance_id, reason, status, original_receivable_cents, new_receivable_cents, refund_cents, supplement_cents, approved_at, completed_at, cancelled_at, created_at, updated_at) VALUES
    (7891, 1001, 1101, 7905, NULL, '演示反结算退补', 'COMPLETED', 16000, 15000, 1000, 0,
     TIMESTAMP '2026-10-18 09:55:00', TIMESTAMP '2026-10-18 10:00:00', NULL, TIMESTAMP '2026-10-18 09:30:00', TIMESTAMP '2026-10-18 10:00:00'),
    (7892, 1001, 1101, 7903, NULL, '演示反结算补收', 'COMPLETED', 45000, 46000, 0, 1000,
     TIMESTAMP '2026-11-15 10:28:00', TIMESTAMP '2026-11-15 10:30:00', NULL, TIMESTAMP '2026-11-15 10:25:00', TIMESTAMP '2026-11-15 10:30:00'),
    (7893, 1001, 1101, 7901, NULL, '演示反结算退补', 'COMPLETED', 40000, 40700, 1000, 700,
     TIMESTAMP '2026-12-15 12:28:00', TIMESTAMP '2026-12-15 12:30:00', NULL, TIMESTAMP '2026-12-15 12:25:00', TIMESTAMP '2026-12-15 12:30:00');

INSERT INTO mst_customer_vehicle (id, tenant_id, vin, customer_id, vehicle_sku_id, brand_name, model_name, source_type, sold_store_id, sold_order_id, delivered_at, created_at, last_service_store_id, last_service_at, last_service_mileage_km, updated_at) VALUES
    (6595, 1001, 'VIN-DEMO-CRM-DEC', 6003, 4001, '领克', '领克 03 2026 2.0TD 劲Pro', 'SELF_SOLD',
     1101, 7915, TIMESTAMP '2026-12-06 10:00:00', TIMESTAMP '2026-12-06 10:00:00', 1101, TIMESTAMP '2026-12-06 10:00:00', 100, TIMESTAMP '2026-12-06 10:00:00');

INSERT INTO veh_vehicle_unit (id, tenant_id, store_id, vin, vehicle_sku_id, purchase_price_cents, cert_status, status, damage_status, pdi_status, inbound_at, delivered_at, version, created_at, updated_at) VALUES
    (5095, 1001, 1101, 'VIN-DEMO-CRM-DEC', 4001, 12000000, 'HANDED_OVER', 'DELIVERED', 'NONE', 'PASSED',
     TIMESTAMP '2026-11-20 09:00:00', TIMESTAMP '2026-12-06 10:00:00', 0, TIMESTAMP '2026-11-20 09:00:00', TIMESTAMP '2026-12-06 10:00:00');

INSERT INTO sal_order (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin, vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method, created_at, signed_at, deposit_paid_at, full_paid_at, delivery_approved_at, expected_delivery_date, cancelled_at, delivered_at, updated_at) VALUES
    (7915, 1001, 1101, 'SO-DEMO-CRM-DEC', 6003, 3005, 5095, 'VIN-DEMO-CRM-DEC', 16000000, 16000000, 'DELIVERED', 'SPOT', 'FULL', TIMESTAMP '2026-12-02 09:00:00', TIMESTAMP '2026-12-02 09:00:00', TIMESTAMP '2026-12-02 09:10:00', TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-06 09:30:00', DATE '2026-12-06', NULL, TIMESTAMP '2026-12-06 10:00:00', TIMESTAMP '2026-12-06 10:00:00');

INSERT INTO sal_order_item (id, tenant_id, store_id, order_id, item_type, item_name, amount_cents, is_gift) VALUES
    (7955, 1001, 1101, 7915, 'VEHICLE', 'VIN-DEMO-CRM-DEC', 16000000, FALSE);

INSERT INTO sal_delivery_record (id, tenant_id, store_id, order_id, vehicle_unit_id, vin, customer_vehicle_id, delivered_by, delivered_at, certificate_handed_over, accounting_period, created_at, updated_at) VALUES
    (7925, 1001, 1101, 7915, 5095, 'VIN-DEMO-CRM-DEC', 6595, 3002, TIMESTAMP '2026-12-06 10:00:00', TRUE, '2026-12', TIMESTAMP '2026-12-06 10:00:00', TIMESTAMP '2026-12-06 10:00:00');

INSERT INTO fin_vehicle_cost_item (id, tenant_id, store_id, vehicle_unit_id, vin, cost_type, direction, amount_cents, biz_occurred_at, accounting_period, biz_type, biz_id, remark, created_at, updated_at) VALUES
    (9295, 1001, 1101, 5095, 'VIN-DEMO-CRM-DEC', 'PURCHASE', 'ADD', 12000000, TIMESTAMP '2026-11-20 09:00:00', '2026-12', 'VEHICLE_INBOUND', 5095, 'CRM归因成交演示成本', TIMESTAMP '2026-11-20 09:00:00', TIMESTAMP '2026-11-20 09:00:00');

INSERT INTO aft_part_stock_txn (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_id, txn_type, direction, qty, unit_cost_cents, total_cost_cents, balance_after_qty, biz_type, biz_id, biz_line_id, ref_txn_id, biz_no, created_at, updated_at) VALUES
    (5883, 1001, 1101, 5501, 4301, 5701, 'WO_ISSUE', 'OUT', 1, 4000, 4000, 2,
     'WORK_ORDER', 7905, NULL, NULL, 'WO-DEMO-BODY-001', TIMESTAMP '2026-10-18 10:10:00', TIMESTAMP '2026-10-18 10:10:00');

INSERT INTO crm_channel (id, tenant_id, parent_id, channel_level, channel_code, channel_name, channel_type, status, created_at, updated_at) VALUES
    (8191, 1001, 8102, 2, 'WECHAT_CHANNEL', '视频号', 'SHORT_VIDEO', 'ACTIVE', TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00');

INSERT INTO crm_campaign (id, tenant_id, store_id, campaign_code, campaign_name, channel_id, start_at, end_at, budget_cents, actual_cost_cents, status, created_at, updated_at) VALUES
    (8291, 1001, 1101, 'CAMP-2026-11-VIDEO', '十一月短视频投放', 8104,
     TIMESTAMP '2026-11-01 00:00:00', TIMESTAMP '2026-11-30 23:59:59', 3000000, 800000, 'INACTIVE', TIMESTAMP '2026-11-01 09:00:00', TIMESTAMP '2026-11-01 09:00:00');

INSERT INTO crm_lead (id, tenant_id, store_id, lead_no, customer_id, customer_name, mobile, channel_id, campaign_id, intention_vehicle_sku_id, intention_level, owner_user_id, status, is_group_duplicate, converted_order_id, lost_reason, first_followed_at, last_followed_at, converted_at, lost_at, created_at, updated_at) VALUES
    (8391, 1001, 1101, 'LEAD-DEMO-NEW', 6001, '周先生', '13800001001', 8103, 8201, 4001, 'A', 3002, 'NEW', FALSE, NULL, NULL, NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-05 09:00:00'),
    (8392, 1001, 1101, 'LEAD-DEMO-FOLLOW', 6001, '周先生', '13800001001', 8103, 8201, 4001, 'B', 3002, 'TEST_DRIVEN', FALSE, NULL, NULL, TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-11 09:00:00', NULL, NULL, TIMESTAMP '2026-12-08 09:00:00', TIMESTAMP '2026-12-11 09:00:00'),
    (8393, 1001, 1101, 'LEAD-DEMO-ORDERED', 6001, '周先生', '13800001001', 8103, 8201, 4001, 'A', 3002, 'ORDERED', FALSE, 7911, NULL, TIMESTAMP '2026-12-02 09:10:00', TIMESTAMP '2026-12-02 09:20:00', TIMESTAMP '2026-12-02 09:30:00', NULL, TIMESTAMP '2026-12-02 09:00:00', TIMESTAMP '2026-12-02 09:30:00'),
    (8394, 1001, 1101, 'LEAD-DEMO-LOST', 6001, '周先生', '13800001001', 8104, 8291, 4001, 'C', 3002, 'LOST', FALSE, NULL, '预算不匹配', TIMESTAMP '2026-12-04 09:10:00', TIMESTAMP '2026-12-04 09:20:00', NULL, TIMESTAMP '2026-12-04 09:30:00', TIMESTAMP '2026-12-04 09:00:00', TIMESTAMP '2026-12-04 09:30:00'),
    (8395, 1001, 1101, 'LEAD-DEMO-OTHER-OWNER', 6003, '孙先生', '13800001003', 8103, 8201, 4001, 'B', 3018, 'FOLLOWING', FALSE, NULL, NULL, TIMESTAMP '2026-12-09 09:10:00', TIMESTAMP '2026-12-09 09:10:00', NULL, NULL, TIMESTAMP '2026-12-09 09:00:00', TIMESTAMP '2026-12-09 09:10:00'),
    (8396, 1001, 1102, 'LEAD-DEMO-STORE2', 6003, '孙先生', '13800001003', 8104, 8291, 4001, 'A', 3002, 'FOLLOWING', FALSE, NULL, NULL, TIMESTAMP '2026-11-16 09:10:00', TIMESTAMP '2026-11-16 09:10:00', NULL, NULL, TIMESTAMP '2026-11-16 09:00:00', TIMESTAMP '2026-11-16 09:10:00'),
    (8397, 1001, 1101, 'LEAD-DEMO-DEC-ORDERED', 6003, '孙先生', '13800001003', 8103, 8201, 4001, 'A', 3002, 'ORDERED', FALSE, 7915, NULL, TIMESTAMP '2026-12-02 09:10:00', TIMESTAMP '2026-12-02 09:20:00', TIMESTAMP '2026-12-02 09:30:00', NULL, TIMESTAMP '2026-12-02 09:00:00', TIMESTAMP '2026-12-02 09:30:00');

INSERT INTO crm_lead_follow_up (id, tenant_id, store_id, lead_id, operator_id, follow_type, content, created_at, updated_at) VALUES
    (8491, 1001, 1101, 8392, 3002, 'TEST_DRIVE', '邀约到店试驾', TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00'),
    (8492, 1001, 1101, 8392, 3002, 'VISIT', '展厅二次到店洽谈', TIMESTAMP '2026-12-11 09:00:00', TIMESTAMP '2026-12-11 09:00:00');

INSERT INTO crm_care_task (id, tenant_id, store_id, task_no, rule_id, care_type, cycle_key, customer_id, customer_vehicle_id, vin, due_date, assignee_user_id, status, follow_result, appointment_id, completed_at, closed_at, created_at, updated_at) VALUES
    (8691, 1001, 1101, 'CT-DEMO-DONE', 8504, 'SERVICE_FOLLOW_UP', 'SERVICE_DONE-20261210', 6001, 6501, 'VIN-DEMO-AFT-001', DATE '2026-12-10', 3011, 'COMPLETED', '客户满意', NULL, TIMESTAMP '2026-12-10 10:00:00', NULL, TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-10 10:00:00'),
    (8692, 1001, 1101, 'CT-DEMO-APPT', 8503, 'DELIVERY_FOLLOW_UP', 'DELIVERY_APPT-20261208', 6002, 6591, 'VIN-DEMO-RET-SELF', DATE '2026-12-08', 3011, 'APPOINTED', '已预约保养', 8791, NULL, NULL, TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-05 09:00:00'),
    (8693, 1001, 1101, 'CT-DEMO-OVERDUE', 8504, 'SERVICE_FOLLOW_UP', 'SERVICE_OVERDUE-20261205', 6003, 6592, 'VIN-DEMO-RET-CROSS', DATE '2026-12-05', 3011, 'PENDING', NULL, NULL, NULL, NULL, TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00'),
    (8694, 1001, 1101, 'CT-DEMO-CONTACT', 8504, 'SERVICE_FOLLOW_UP', 'SERVICE_CONTACT-20261212', 6001, 6501, 'VIN-DEMO-AFT-001', DATE '2026-12-12', 3011, 'CONTACTED', '已联系待确认', NULL, NULL, NULL, TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-12 09:00:00');

INSERT INTO crm_service_appointment (id, tenant_id, store_id, appt_no, care_task_id, customer_id, customer_vehicle_id, vin, plate_no, service_advisor_id, appointed_at, service_type, remark, status, arrived_at, cancelled_at, created_at, updated_at) VALUES
    (8791, 1001, 1101, 'APPT-DEMO-APPT', 8692, 6001, 6591, 'VIN-DEMO-RET-SELF', '浙A·DEMO02', 3011,
     TIMESTAMP '2026-12-12 10:00:00', 'MAINTENANCE', '演示已到店预约', 'ARRIVED', TIMESTAMP '2026-12-12 09:55:00', NULL, TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-12 09:55:00');

INSERT INTO ana_daily_aftersales_summary
    (id, tenant_id, store_id, stat_date, repair_type, visit_count, net_revenue_cents,
     labor_revenue_cents, part_revenue_cents, fifo_cost_cents, direct_margin_cents,
     rework_count, reversal_count, reversal_refund_cents, reversal_supplement_cents,
     part_outbound_cost_cents, created_at, updated_at)
VALUES
    (9951, 1001, 1101, DATE '2026-10-18', 'PDI_INSTALL', 1, 15000, 9000, 6000, 4000, 11000, 0, 1, 1000, 0, 4000, TIMESTAMP '2026-10-18 23:00:00', TIMESTAMP '2026-10-18 23:00:00'),
    (9952, 1001, 1101, DATE '2026-11-15', 'ACCIDENT', 1, 45000, 30000, 15000, 8000, 37000, 0, 0, 0, 0, 8000, TIMESTAMP '2026-11-15 23:00:00', TIMESTAMP '2026-11-15 23:00:00'),
    (9953, 1001, 1101, DATE '2026-12-08', 'MAINTENANCE', 3, 78000, 37000, 26000, 16000, 62000, 1, 0, 0, 0, 16000, TIMESTAMP '2026-12-08 23:00:00', TIMESTAMP '2026-12-08 23:00:00'),
    (9954, 1001, 1101, DATE '2026-12-15', 'REPAIR', 1, 40000, 22000, 18000, 12000, 28000, 0, 0, 0, 0, 12000, TIMESTAMP '2026-12-15 23:00:00', TIMESTAMP '2026-12-15 23:00:00'),
    (9955, 1001, 1101, DATE '2026-12-17', 'REWORK', 1, 0, 5000, 0, 0, 0, 1, 0, 0, 0, 0, TIMESTAMP '2026-12-17 23:00:00', TIMESTAMP '2026-12-17 23:00:00'),
    (9956, 1001, 1102, DATE '2026-12-08', 'WARRANTY', 1, 28000, 18000, 10000, 6000, 22000, 0, 0, 0, 0, 6000, TIMESTAMP '2026-12-08 23:00:00', TIMESTAMP '2026-12-08 23:00:00');

INSERT INTO ana_daily_crm_funnel_summary
    (id, tenant_id, store_id, stat_date, channel_id, campaign_id, new_lead_count,
     following_lead_count, visited_lead_count, ordered_lead_count, lost_lead_count,
     ad_spend_cents, deal_revenue_cents, deal_gross_margin_cents, care_due_count,
     care_completed_count, care_overdue_count, care_appointed_count,
     care_appointed_arrived_count, created_at, updated_at)
VALUES
    (9961, 1001, 1101, DATE '2026-12-02', 8103, 8201, 2, 1, 1, 1, 0, 1200000, 15000000, 3000000, 0, 0, 0, 0, 0, TIMESTAMP '2026-12-02 23:00:00', TIMESTAMP '2026-12-02 23:00:00'),
    (9962, 1001, 1101, DATE '2026-12-05', 8103, 8201, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, TIMESTAMP '2026-12-05 23:00:00', TIMESTAMP '2026-12-05 23:00:00'),
    (9963, 1001, 1101, DATE '2026-12-08', 8104, 8291, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 1, 1, TIMESTAMP '2026-12-08 23:00:00', TIMESTAMP '2026-12-08 23:00:00'),
    (9964, 1001, 1101, DATE '2026-12-10', 8103, 8201, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, TIMESTAMP '2026-12-10 23:00:00', TIMESTAMP '2026-12-10 23:00:00'),
    (9965, 1001, 1101, DATE '2026-12-12', 8103, 8201, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, TIMESTAMP '2026-12-12 23:00:00', TIMESTAMP '2026-12-12 23:00:00'),
    (9966, 1001, 1102, DATE '2026-11-16', 8104, 8291, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, TIMESTAMP '2026-11-16 23:00:00', TIMESTAMP '2026-11-16 23:00:00');

-- ---------------------------------------------------------------------------
-- HR 人力组织、考勤与绩效演示数据（租户 1001，门店 1101/1102）
-- ---------------------------------------------------------------------------

INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at, updated_at) VALUES
    (2021, 1001, 'HR_ADMIN', '集团人事主管', 'ALL_TENANT', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2022, 1001, 'STORE_HR', '门店人事专员', 'STORE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO sys_permission (id, tenant_id, perm_code, perm_name, created_at, updated_at) VALUES
    (2921, 1001, 'hr:department:view', '查看部门', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2922, 1001, 'hr:department:manage', '管理部门', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2923, 1001, 'hr:employee:view', '查看员工档案', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2924, 1001, 'hr:employee:manage', '管理员工档案', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2925, 1001, 'hr:sync:view', '查看同步配置与日志', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2926, 1001, 'hr:sync:manage', '配置并触发同步', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2927, 1001, 'hr:attendance:view', '查看考勤', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2928, 1001, 'hr:attendance:adjust', '修正考勤', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2929, 1001, 'hr:attendance:lock', '锁定考勤月度', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2930, 1001, 'hr:attendance:unlock', '解锁考勤月度', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2931, 1001, 'hr:performance:view', '查看绩效', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2932, 1001, 'hr:performance:plan', '管理考核方案', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2933, 1001, 'hr:performance:evaluate', '绩效评分与发起', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2934, 1001, 'hr:performance:approve', '绩效定档审批', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO sys_permission (id, tenant_id, perm_code, perm_name, created_at, updated_at) VALUES
    (2901, 1001, 'audit:log:view', '查看操作审计日志', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (2902, 1002, 'audit:log:view', '查看操作审计日志', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at) VALUES
    (3021, 1001, 'hradmin-a', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '林人事', 1101, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (3022, 1001, 'storehr-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '周人事', 1101, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3121, 1001, 3021, 2021, 0),
    (3122, 1001, 3022, 2022, 1101);

INSERT INTO apr_rule (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at, updated_at) VALUES
    (8020, 1001, 0, 'HR_PERFORMANCE', '绩效定档审批（门店总经理）', NULL,
     '[{"step":1,"role":"STORE_GM"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO hr_department (id, tenant_id, store_id, parent_id, tree_path, dept_code, dept_name, manager_employee_id, ext_dept_id, sort_order, status, created_at, updated_at) VALUES
    (20001, 1001, 0, 0, '/20001', 'GROUP_HR', '集团人力资源部', 5201, 'D-GROUP-HR', 1, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (20002, 1001, 0, 0, '/20002', 'GROUP_FIN', '集团财务部', NULL, 'D-GROUP-FIN', 2, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (20003, 1001, 1101, 0, '/20003', 'A1_SHOWROOM', 'A1 展厅销售部', 5101, 'D-A1-SALES', 1, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (20004, 1001, 1101, 0, '/20004', 'A1_AFTERSALES', 'A1 售后车间', 5102, 'D-A1-AFT', 2, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (20005, 1001, 1101, 20004, '/20004/20005', 'A1_AFT_TECH', 'A1 维修技师组', 5102, 'D-A1-AFT-TECH', 1, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (20006, 1001, 1101, 0, '/20006', 'A1_HR', 'A1 门店人事部', 5202, 'D-A1-HR', 3, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (20007, 1001, 1102, 0, '/20007', 'A2_SHOWROOM', 'A2 展厅销售部', NULL, 'D-A2-SALES', 1, 'ACTIVE', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO hr_employee (id, tenant_id, store_id, department_id, user_id, employee_no, employee_name, mobile_masked, mobile_encrypted, job_title, employment_status, hire_date, resign_date, ext_user_id, created_at, updated_at) VALUES
    (5101, 1001, 1101, 20003, 3002, 'EMP-A1-001', '李销售', '138****2001', NULL, '销售顾问', 'ACTIVE', DATE '2024-03-01', NULL, 'U-A1-SALES', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (5102, 1001, 1101, 20004, 3012, 'EMP-A1-002', '吴技师', '138****2002', NULL, '维修技师', 'ACTIVE', DATE '2023-06-15', NULL, 'U-A1-TECH', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (5103, 1001, 1101, 20003, NULL, 'EMP-A1-003', '赵技师', '138****2003', NULL, '售后技师（无账号）', 'PROBATION', DATE '2026-10-08', NULL, 'U-A1-TECH2', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (5104, 1001, 1101, 20006, 3022, 'EMP-A1-004', '周人事', '138****2004', NULL, '门店人事专员', 'ACTIVE', DATE '2024-01-10', NULL, 'U-A1-HR', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (5105, 1001, 1101, 20003, 3018, 'EMP-A1-005', 'A1 展厅经理', '138****2005', NULL, '展厅经理', 'ACTIVE', DATE '2022-05-20', NULL, 'U-A1-MGR', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (5106, 1001, 1101, 20003, 3005, 'EMP-A1-006', '张店总', '138****2006', NULL, '门店总经理', 'ACTIVE', DATE '2021-01-05', NULL, 'U-A1-GM', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (5107, 1001, 1102, 20007, 3016, 'EMP-A2-001', 'A2 库管', '138****2007', NULL, '库管', 'ACTIVE', DATE '2024-04-01', NULL, 'U-A2-KEEPER', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (5201, 1001, 1101, 20001, 3021, 'EMP-G-001', '林人事', '138****2101', NULL, '集团人事主管', 'ACTIVE', DATE '2022-02-01', NULL, 'U-G-HR', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO hr_ext_sync_config (id, tenant_id, provider_type, corp_id, app_key, app_secret_encrypted, sync_enabled, auto_sync_cron, last_sync_at, created_at, updated_at) VALUES
    (21001, 1001, 'MOCK', 'CORP-A1-DEMO', 'ding-demo-key', NULL, FALSE, '0 2 * * *', TIMESTAMP '2026-12-20 02:00:00', TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO hr_ext_sync_log (id, tenant_id, store_id, provider_type, sync_type, start_date, end_date, status, total_count, success_count, failed_count, skipped_adjusted_count, error_summary, triggered_by, triggered_by_user_id, started_at, finished_at, created_at, updated_at) VALUES
    (22001, 1001, 1101, 'MOCK', 'ATTENDANCE', DATE '2026-12-01', DATE '2026-12-10', 'SUCCESS', 60, 60, 0, 0, NULL, 'DEMO_SEED', 3021, TIMESTAMP '2026-12-20 02:00:00', TIMESTAMP '2026-12-20 02:01:00', TIMESTAMP '2026-12-20 02:00:00', TIMESTAMP '2026-12-20 02:01:00');

INSERT INTO hr_attendance_daily (id, tenant_id, store_id, department_id, employee_id, work_date, attendance_status, late_minutes, early_leave_minutes, leave_type, leave_hours, overtime_hours, work_day_value, source_type, raw_snapshot_json, adjust_status, adjust_reason, adjusted_by, adjusted_at, created_at, updated_at) VALUES
    (23001, 1001, 1101, 20003, 5101, DATE '2026-12-01', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23002, 1001, 1101, 20003, 5101, DATE '2026-12-02', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23003, 1001, 1101, 20003, 5101, DATE '2026-12-03', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23004, 1001, 1101, 20003, 5101, DATE '2026-12-04', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23005, 1001, 1101, 20003, 5101, DATE '2026-12-05', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23006, 1001, 1101, 20003, 5101, DATE '2026-12-08', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23007, 1001, 1101, 20003, 5101, DATE '2026-12-09', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23008, 1001, 1101, 20003, 5101, DATE '2026-12-10', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23011, 1001, 1101, 20004, 5102, DATE '2026-12-01', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23012, 1001, 1101, 20004, 5102, DATE '2026-12-02', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23013, 1001, 1101, 20004, 5102, DATE '2026-12-03', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23014, 1001, 1101, 20004, 5102, DATE '2026-12-04', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23015, 1001, 1101, 20004, 5102, DATE '2026-12-05', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23016, 1001, 1101, 20004, 5102, DATE '2026-12-08', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23017, 1001, 1101, 20004, 5102, DATE '2026-12-09', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (23018, 1001, 1101, 20004, 5102, DATE '2026-12-10', 'NORMAL', 0, 0, NULL, 0, 0, 1.00, 'MOCK', '{"status":"NORMAL"}', 'ORIGINAL', NULL, NULL, NULL, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO hr_perf_plan (id, tenant_id, store_id, department_id, job_title, plan_code, plan_name, period_type, enable_self_eval, grade_rules_json, status, created_by, created_at, updated_at) VALUES
    (24001, 1001, 1101, NULL, NULL, 'PLAN-A1-SALES-M', 'A1 销售顾问月度绩效', 'MONTHLY', TRUE,
     '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
     'ACTIVE', 3021, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (24002, 1001, 0, NULL, NULL, 'PLAN-GROUP-ALL-Q', '集团通用季度绩效', 'QUARTERLY', FALSE,
     '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
     'ACTIVE', 3021, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO hr_perf_plan_item (id, tenant_id, store_id, plan_id, item_code, item_name, source_type, scoring_mode, direction, weight, default_target, cap_score, deduction_rule_json, sort_order, created_at, updated_at) VALUES
    (24101, 1001, 1101, 24001, 'SALES_DELIVERED_COUNT', '交车台数', 'BIZ_AUTO', 'WEIGHTED', 'POSITIVE', 60.00, 10.0000, 120.00, NULL, 1, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (24102, 1001, 1101, 24001, 'ATTENDANCE_RATE', '考勤出勤率', 'ATTENDANCE_AUTO', 'WEIGHTED', 'POSITIVE', 20.00, 100.0000, 100.00, NULL, 2, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (24103, 1001, 1101, 24001, 'MANAGER_REVIEW', '主管评分', 'MANUAL', 'WEIGHTED', 'POSITIVE', 20.00, 100.0000, 100.00, NULL, 3, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (24104, 1001, 1101, 24001, 'ATTENDANCE_LATE', '迟到扣分', 'ATTENDANCE_AUTO', 'DEDUCTION', 'NEGATIVE', 0.00, 0.0000, 0.00, '{"per_unit":2,"cap":20}', 4, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00'),
    (24201, 1001, 0, 24002, 'ATTENDANCE_RATE', '季度出勤率', 'ATTENDANCE_AUTO', 'WEIGHTED', 'POSITIVE', 100.00, 100.0000, 100.00, NULL, 1, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-21 09:00:00');

INSERT INTO hr_perf_review (id, tenant_id, store_id, department_id, plan_id, period_type, period_key, employee_id, review_no, status, approval_instance_id, self_eval_score, self_eval_comment, system_total_score, system_grade, final_grade, calibration_reason, snapshot_frozen, confirmed_at, confirmed_by, created_at, updated_at) VALUES
    (25001, 1001, 1101, 20003, 24001, 'MONTHLY', '2026-11', 5101, 'PR-DEMO-202611-5101', 'CONFIRMED', NULL, 90.00, '本月完成重点客户跟进', 86.00, 'A', 'A', NULL, TRUE, TIMESTAMP '2026-12-03 10:00:00', 3005, TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-03 10:00:00');

INSERT INTO hr_perf_review_item (id, tenant_id, store_id, review_id, plan_item_id, item_code, item_name, source_type, scoring_mode, direction, weight, target_value, actual_value, score, cap_score, weighted_score, deduction_score, manual_comment, snapshot_flag, snapshot_value_json, created_at, updated_at) VALUES
    (25101, 1001, 1101, 25001, 24101, 'SALES_DELIVERED_COUNT', '交车台数', 'BIZ_AUTO', 'WEIGHTED', 'POSITIVE', 60.00, 10.0000, 8.0000, 80.00, 120.00, 48.00, 0.00, NULL, TRUE, '{"actual":8}', TIMESTAMP '2026-12-03 10:00:00', TIMESTAMP '2026-12-03 10:00:00'),
    (25102, 1001, 1101, 25001, 24102, 'ATTENDANCE_RATE', '考勤出勤率', 'ATTENDANCE_AUTO', 'WEIGHTED', 'POSITIVE', 20.00, 100.0000, 100.0000, 100.00, 100.00, 20.00, 0.00, NULL, TRUE, '{"actual":100}', TIMESTAMP '2026-12-03 10:00:00', TIMESTAMP '2026-12-03 10:00:00'),
    (25103, 1001, 1101, 25001, 24103, 'MANAGER_REVIEW', '主管评分', 'MANUAL', 'WEIGHTED', 'POSITIVE', 20.00, 100.0000, 90.0000, 90.00, 100.00, 18.00, 0.00, '稳定发挥', TRUE, '{"actual":90}', TIMESTAMP '2026-12-03 10:00:00', TIMESTAMP '2026-12-03 10:00:00'),
    (25104, 1001, 1101, 25001, 24104, 'ATTENDANCE_LATE', '迟到扣分', 'ATTENDANCE_AUTO', 'DEDUCTION', 'NEGATIVE', 0.00, 0.0000, 0.0000, 0.00, 0.00, 0.00, 0.00, NULL, TRUE, '{"actual":0}', TIMESTAMP '2026-12-03 10:00:00', TIMESTAMP '2026-12-03 10:00:00');

INSERT INTO agt_oauth_client (id, tenant_id, client_id, client_name, client_type, redirect_uris_json,
                              allowed_scopes, status, created_at, updated_at) VALUES
    (40101, 1001, 'demo-mcp-client', 'Demo MCP Client', 'PRE_REGISTERED',
     '["http://127.0.0.1:*/callback","http://localhost:*/callback"]',
     'erp:l1:read', 'ACTIVE', TIMESTAMP '2026-12-26 09:00:00', TIMESTAMP '2026-12-26 09:00:00');
