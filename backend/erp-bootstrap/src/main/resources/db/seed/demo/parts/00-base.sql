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
     '/tenant-logos/tenant-b.svg', '#0f766e', '赵集团', '13900000001', 8102, 5, 100,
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
