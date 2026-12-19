INSERT INTO mst_supplier (id, tenant_id, supplier_code, supplier_name, status, created_at, updated_at) VALUES
    (6201, 1001, 'SUP-OEM-A', '华东原厂配件供应中心', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (6202, 1001, 'SUP-LOCAL-A', '城东汽配经销部', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (6203, 1001, 'SUP-OLD-A', '停用供应商', 'INACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at) VALUES
    (3017, 1001, 'aftmgr-a2', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', 'A2 售后经理', 1102, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3207, 1001, 3017, 2015, 1102);

INSERT INTO apr_rule
    (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at)
VALUES
    (8007, 1001, 0, 'PART_PURCHASE', '配件采购审批（低额：售后经理）',
     '{"amount_cents":{"lt":5000000}}',
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8008, 1001, 0, 'PART_PURCHASE', '配件采购审批（高额：售后经理 + 集团财务）',
     '{"amount_cents":{"gte":5000000}}',
     '[{"step":1,"role":"AFTERSALES_MANAGER"},{"step":2,"role":"GROUP_FINANCE"}]', 2, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');
