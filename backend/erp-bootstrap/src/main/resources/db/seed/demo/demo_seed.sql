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
