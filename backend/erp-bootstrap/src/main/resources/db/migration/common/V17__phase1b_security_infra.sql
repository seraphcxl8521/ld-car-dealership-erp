ALTER TABLE sys_user ADD COLUMN token_version INT NOT NULL DEFAULT 1 COMMENT '令牌版本号（递增后旧令牌立即失效）';

ALTER TABLE sys_user_session ADD COLUMN jti VARCHAR(64) COMMENT '最新 Access Token 的 JTI';

ALTER TABLE sys_user_session ADD COLUMN refresh_jti VARCHAR(64) COMMENT 'Refresh Token 的 JTI';

ALTER TABLE sys_user_session ADD COLUMN refresh_token_hash VARCHAR(128) COMMENT 'Refresh Token 的 SHA-256 哈希';

ALTER TABLE sys_user_session ADD COLUMN refresh_expires_at TIMESTAMP COMMENT 'Refresh Token 过期时间';

ALTER TABLE sys_user_session ADD COLUMN revoked_at TIMESTAMP COMMENT '会话撤销时间（登出或强制踢下线）';

ALTER TABLE sys_user_session ADD COLUMN last_used_at TIMESTAMP COMMENT '会话最近使用时间';

CREATE INDEX idx_sys_user_session_refresh ON sys_user_session (tenant_id, refresh_jti);

CREATE INDEX idx_sys_user_session_active ON sys_user_session (tenant_id, user_id, revoked_at);

ALTER TABLE mst_customer MODIFY COLUMN mobile VARCHAR(256) NOT NULL COMMENT '手机号（AES-256-GCM 密文，兼容历史明文）';

ALTER TABLE mst_customer MODIFY COLUMN id_card_no VARCHAR(256) COMMENT '身份证号（AES-256-GCM 密文，兼容历史明文）';

ALTER TABLE mst_customer ADD COLUMN mobile_hash VARCHAR(128) COMMENT '手机号 HMAC-SHA256 盲索引（精确查重）';

ALTER TABLE mst_customer ADD COLUMN id_card_hash VARCHAR(128) COMMENT '身份证号 HMAC-SHA256 盲索引（精确查重）';

CREATE INDEX idx_mst_customer_mobile_hash ON mst_customer (tenant_id, mobile_hash);

CREATE INDEX idx_mst_customer_id_card_hash ON mst_customer (tenant_id, id_card_hash);
