-- Demo-only platform seed: plans, platform admin, and tenant quota/contact fields.

INSERT INTO plt_tenant_plan
    (id, plan_code, plan_name, default_max_stores, default_max_users, feature_flags_json, status, created_at)
VALUES
    (8101, 'STARTER', '基础版', 1, 10, NULL, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8102, 'GROWTH', '成长版', 5, 100, NULL, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8103, 'ENTERPRISE', '企业版', 1000, 1000, NULL, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO plt_platform_user (id, username, password_hash, real_name, status, created_at)
VALUES (8201, 'platform-admin',
        '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa',
        '平台运营', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

UPDATE plt_tenant
SET contact_name = '王集团', contact_mobile = '13800000001', plan_id = 8102,
    max_stores = 5, max_users = 100, expired_at = TIMESTAMP '2027-12-31 23:59:59',
    updated_at = TIMESTAMP '2026-12-19 09:00:00'
WHERE id = 1001;

UPDATE plt_tenant
SET contact_name = '赵集团', contact_mobile = '13900000001', plan_id = 8101,
    max_stores = 1, max_users = 10, expired_at = TIMESTAMP '2027-12-31 23:59:59',
    updated_at = TIMESTAMP '2026-12-19 09:00:00'
WHERE id = 1002;
