-- CRM 用户运营、最小 Outbox 与消费幂等（H2/MySQL 通用语法）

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
    next_retry_at TIMESTAMP COMMENT '下次重试时间',
    last_error VARCHAR(512) COMMENT '最近一次失败原因',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP COMMENT '更新时间'
) COMMENT='事务消息发件箱表';

CREATE INDEX idx_sys_outbox_status ON sys_outbox_event (status, next_retry_at);

CREATE INDEX idx_sys_outbox_biz ON sys_outbox_event (tenant_id, biz_key);

CREATE TABLE crm_processed_event (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    event_type VARCHAR(64) NOT NULL COMMENT '领域事件类型',
    biz_key VARCHAR(128) NOT NULL COMMENT '业务幂等键',
    processed_at TIMESTAMP NOT NULL COMMENT '处理完成时间'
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
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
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
    start_at TIMESTAMP COMMENT '活动开始时间',
    end_at TIMESTAMP COMMENT '活动结束时间',
    budget_cents BIGINT NOT NULL DEFAULT 0 COMMENT '活动预算（分）',
    actual_cost_cents BIGINT NOT NULL DEFAULT 0 COMMENT '实际花费（分）',
    status VARCHAR(16) NOT NULL COMMENT '活动状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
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
    next_follow_at TIMESTAMP COMMENT '下次跟进时间',
    converted_order_id BIGINT COMMENT '转成交的销售订单ID',
    lost_reason VARCHAR(512) COMMENT '战败原因',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP COMMENT '更新时间'
) COMMENT='销售线索表';

CREATE UNIQUE INDEX uk_crm_lead_no ON crm_lead (tenant_id, lead_no);

CREATE INDEX idx_crm_lead_mobile ON crm_lead (tenant_id, mobile);

CREATE INDEX idx_crm_lead_store_status ON crm_lead (tenant_id, store_id, status, next_follow_at);

CREATE INDEX idx_crm_lead_channel ON crm_lead (tenant_id, channel_id, created_at);

CREATE TABLE crm_lead_follow_up (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    tenant_id BIGINT NOT NULL COMMENT '租户ID',
    store_id BIGINT NOT NULL COMMENT '门店ID',
    lead_id BIGINT NOT NULL COMMENT '线索ID',
    operator_id BIGINT NOT NULL COMMENT '跟进人用户ID',
    follow_type VARCHAR(32) NOT NULL COMMENT '跟进方式（PHONE-电话/WECOM-企业微信/VISIT-到店/TEST_DRIVE-试驾）',
    content VARCHAR(1024) NOT NULL COMMENT '跟进内容',
    next_follow_at TIMESTAMP COMMENT '下次跟进时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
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
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP COMMENT '更新时间'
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
    completed_at TIMESTAMP COMMENT '任务完成时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP COMMENT '更新时间'
) COMMENT='关怀任务表';

CREATE UNIQUE INDEX uk_crm_care_task_cycle ON crm_care_task (tenant_id, customer_vehicle_id, care_type, cycle_key);

CREATE INDEX idx_crm_care_task_store ON crm_care_task (tenant_id, store_id, status, due_date);

CREATE INDEX idx_crm_care_task_assignee ON crm_care_task (tenant_id, assignee_user_id, status);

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
    sent_at TIMESTAMP COMMENT '发送时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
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
    appt_time TIMESTAMP NOT NULL COMMENT '预约到店时间',
    service_type VARCHAR(32) NOT NULL COMMENT '预约服务类型（MAINTENANCE-保养/REPAIR-维修/INSURANCE-保险）',
    remark VARCHAR(512) COMMENT '备注',
    status VARCHAR(32) NOT NULL COMMENT '预约状态（CONFIRMED-已确认/ARRIVED-已到店/CANCELLED-已取消/NO_SHOW-未到店）',
    reception_id BIGINT COMMENT '到店后转接车环检单ID',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间',
    updated_at TIMESTAMP COMMENT '更新时间'
) COMMENT='维保预约表';

CREATE UNIQUE INDEX uk_crm_appt_no ON crm_service_appointment (tenant_id, appt_no);

CREATE INDEX idx_crm_appt_store_time ON crm_service_appointment (tenant_id, store_id, appt_time, status);

ALTER TABLE mst_customer ADD COLUMN customer_type VARCHAR(32) NOT NULL DEFAULT 'INDIVIDUAL' COMMENT '客户类型（INDIVIDUAL-个人/ENTERPRISE-企业）';
ALTER TABLE mst_customer ADD COLUMN birthday DATE COMMENT '客户生日';
ALTER TABLE mst_customer ADD COLUMN source_store_id BIGINT COMMENT '首次获客门店ID';
ALTER TABLE mst_customer ADD COLUMN first_channel_id BIGINT COMMENT '首次获客渠道ID';
ALTER TABLE mst_customer ADD COLUMN first_campaign_id BIGINT COMMENT '首次获客活动ID';
ALTER TABLE mst_customer ADD COLUMN referrer_customer_id BIGINT COMMENT '转介绍客户ID';
ALTER TABLE mst_customer ADD COLUMN do_not_disturb BOOLEAN NOT NULL DEFAULT FALSE COMMENT '免打扰或退订标记';

CREATE INDEX idx_mst_customer_first_channel ON mst_customer (tenant_id, first_channel_id);

ALTER TABLE mst_customer_vehicle ADD COLUMN insurance_expire_at DATE COMMENT '保险到期日期';
ALTER TABLE mst_customer_vehicle ADD COLUMN first_reg_date DATE COMMENT '首次登记日期';
ALTER TABLE mst_customer_vehicle ADD COLUMN avg_daily_km DECIMAL(8, 2) COMMENT '推算日均里程（公里）';

ALTER TABLE sal_order ADD COLUMN lead_id BIGINT COMMENT '关联线索ID';
ALTER TABLE sal_order ADD COLUMN source_channel_id BIGINT COMMENT '成交归因渠道ID';
ALTER TABLE sal_order ADD COLUMN source_campaign_id BIGINT COMMENT '成交归因活动ID';
ALTER TABLE sal_order ADD COLUMN referrer_customer_id BIGINT COMMENT '转介绍客户ID';

CREATE INDEX idx_sal_order_lead ON sal_order (tenant_id, lead_id);

CREATE INDEX idx_sal_order_source_channel ON sal_order (tenant_id, source_channel_id, created_at);
