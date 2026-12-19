ALTER TABLE plt_tenant ADD COLUMN contact_name VARCHAR(64) COMMENT '联系人姓名';

ALTER TABLE plt_tenant ADD COLUMN contact_mobile VARCHAR(32) COMMENT '联系人手机号';

ALTER TABLE plt_tenant ADD COLUMN plan_id BIGINT COMMENT '套餐ID（逻辑关联 plt_tenant_plan.id）';

ALTER TABLE plt_tenant ADD COLUMN max_stores INT COMMENT '允许开通门店数上限';

ALTER TABLE plt_tenant ADD COLUMN max_users INT COMMENT '允许开通用户数上限';

ALTER TABLE plt_tenant ADD COLUMN expired_at TIMESTAMP COMMENT '租户服务到期时间';

ALTER TABLE plt_tenant ADD COLUMN updated_at TIMESTAMP COMMENT '更新时间';

CREATE TABLE plt_tenant_plan (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    plan_code VARCHAR(64) NOT NULL COMMENT '套餐编码',
    plan_name VARCHAR(128) NOT NULL COMMENT '套餐名称',
    default_max_stores INT NOT NULL COMMENT '默认门店数上限',
    default_max_users INT NOT NULL COMMENT '默认用户数上限',
    feature_flags_json JSON COMMENT '功能开关配置JSON',
    status VARCHAR(16) NOT NULL COMMENT '套餐状态（ACTIVE-启用/INACTIVE-停用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='租户套餐表';

CREATE UNIQUE INDEX uk_plt_tenant_plan_code ON plt_tenant_plan (plan_code);

CREATE TABLE plt_platform_user (
    id BIGINT PRIMARY KEY COMMENT '主键ID',
    username VARCHAR(64) NOT NULL COMMENT '平台账号登录名',
    password_hash VARCHAR(128) NOT NULL COMMENT '平台账号密码哈希',
    real_name VARCHAR(128) NOT NULL COMMENT '平台账号姓名',
    status VARCHAR(16) NOT NULL COMMENT '平台账号状态（ACTIVE-正常/DISABLED-禁用）',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='平台运营账号表';

CREATE UNIQUE INDEX uk_plt_platform_user_username ON plt_platform_user (username);

CREATE TABLE plt_platform_session (
    token VARCHAR(96) PRIMARY KEY COMMENT '平台会话令牌',
    platform_user_id BIGINT NOT NULL COMMENT '平台账号ID',
    expires_at TIMESTAMP NOT NULL COMMENT '过期时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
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
    expires_at TIMESTAMP NOT NULL COMMENT '授权到期时间',
    revoked_at TIMESTAMP COMMENT '撤销时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='平台限时技术支持授权表';

CREATE INDEX idx_plt_support_grant_tenant ON plt_support_grant (target_tenant_id, status, expires_at);

CREATE TABLE plt_support_session (
    token VARCHAR(96) PRIMARY KEY COMMENT '支持会话令牌',
    platform_user_id BIGINT NOT NULL COMMENT '平台运维用户ID',
    grant_id BIGINT NOT NULL COMMENT '授权单ID',
    target_tenant_id BIGINT NOT NULL COMMENT '目标租户ID',
    expires_at TIMESTAMP NOT NULL COMMENT '过期时间',
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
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
    created_at TIMESTAMP NOT NULL COMMENT '创建时间'
) COMMENT='平台运营审计日志表';

CREATE INDEX idx_plt_audit_tenant ON plt_audit_log (target_tenant_id, created_at);

CREATE INDEX idx_plt_audit_user ON plt_audit_log (platform_user_id, created_at);
