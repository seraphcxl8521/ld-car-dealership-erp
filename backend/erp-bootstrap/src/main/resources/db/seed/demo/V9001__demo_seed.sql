-- Demo-only seed data. Never include classpath:db/seed/demo in production.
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
    (2004, 1002, 'SALES_CONSULTANT', '销售顾问', 'SELF', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at) VALUES
    (3001, 1001, 'admin-a', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '王集团', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3002, 1001, 'sales-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '李销售', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3003, 1001, 'cashier-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '陈出纳', 1101, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00'),
    (3004, 1002, 'sales-b1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '赵销售', 1201, 'ACTIVE', TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3101, 1001, 3001, 2001, 0),
    (3102, 1001, 3002, 2002, 1101),
    (3103, 1001, 3003, 2003, 1101),
    (3104, 1002, 3004, 2004, 1201);

INSERT INTO mst_vehicle_model (id, tenant_id, model_code, model_name, msrp_cents, created_at) VALUES
    (4001, 1001, 'MODEL-A', 'A 型轿车', 20000000, TIMESTAMP '2026-12-18 09:00:00'),
    (4002, 1001, 'MODEL-B', 'B 型 SUV', 26000000, TIMESTAMP '2026-12-18 09:00:00'),
    (4003, 1002, 'MODEL-BB', 'B 型轿车', 18000000, TIMESTAMP '2026-12-18 09:00:00');

INSERT INTO veh_vehicle_unit
    (id, tenant_id, store_id, vin, model_id, purchase_price_cents, status, damage_status, pdi_status,
     inbound_at, version)
VALUES
    (5001, 1001, 1101, 'VIN-A1-001', 4001, 18000000, 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5002, 1001, 1101, 'VIN-A1-002', 4002, 23000000, 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5003, 1001, 1102, 'VIN-A2-001', 4001, 18000000, 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5004, 1001, 1103, 'VIN-A3-001', 4002, 23000000, 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5101, 1002, 1201, 'VIN-B1-001', 4003, 16000000, 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0),
    (5102, 1002, 1201, 'VIN-B1-002', 4003, 16000000, 'IN_STOCK', 'NONE', 'PENDING', TIMESTAMP '2026-12-18 09:30:00', 0);

INSERT INTO mst_customer (id, tenant_id, customer_no, customer_name, mobile, created_at) VALUES
    (6001, 1001, 'CUS-A-001', '周先生', '13800001001', TIMESTAMP '2026-12-18 09:00:00'),
    (6002, 1001, 'CUS-A-002', '吴女士', '13800001002', TIMESTAMP '2026-12-18 09:00:00'),
    (6101, 1002, 'CUS-B-001', '郑先生', '13900002001', TIMESTAMP '2026-12-18 09:00:00');
