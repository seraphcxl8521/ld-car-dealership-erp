-- Demo-only aftersales seed: roles, users, parts, FIFO stock, approval rule and one closed work order.

INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at) VALUES
    (2011, 1001, 'SERVICE_ADVISOR', '服务顾问', 'STORE', TIMESTAMP '2026-12-19 09:00:00'),
    (2012, 1001, 'TECHNICIAN', '维修技师', 'STORE', TIMESTAMP '2026-12-19 09:00:00'),
    (2013, 1001, 'QC_INSPECTOR', '质检员', 'STORE', TIMESTAMP '2026-12-19 09:00:00'),
    (2014, 1001, 'WAREHOUSE_KEEPER', '配件库管', 'STORE', TIMESTAMP '2026-12-19 09:00:00'),
    (2015, 1001, 'AFTERSALES_MANAGER', '售后经理', 'STORE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at) VALUES
    (3011, 1001, 'sa-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '钱顾问', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (3012, 1001, 'tech-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '吴技师', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (3013, 1001, 'qc-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '郑质检', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (3014, 1001, 'parts-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '冯库管', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (3015, 1001, 'aftmgr-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', '褚经理', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3201, 1001, 3011, 2011, 1101),
    (3202, 1001, 3012, 2012, 1101),
    (3203, 1001, 3013, 2013, 1101),
    (3204, 1001, 3014, 2014, 1101),
    (3205, 1001, 3015, 2015, 1101);

INSERT INTO apr_rule
    (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at)
VALUES
    (8002, 1001, 0, 'AFTER_DISCOUNT', '售后折让审批（售后经理）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_part_spu
    (id, tenant_id, brand_id, spu_code, spu_name, category_code, is_accessory, unit,
     common_spec_json, status, created_at)
VALUES
    (4201, 1001, 3501, 'PART-SPU-FILTER', '机油滤清器', 'FILTER', FALSE, '个', NULL,
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (4202, 1001, 3501, 'PART-SPU-BRAKE', '前刹车片', 'BRAKE', FALSE, '套', NULL,
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (4203, 1001, 3501, 'PART-SPU-AIR', '空调滤芯', 'FILTER', FALSE, '个', NULL,
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_part_sku
    (id, tenant_id, spu_id, sku_code, sku_name, oem_part_no, pack_spec, retail_price_cents,
     min_retail_price_cents, max_retail_price_cents, ref_cost_cents, approval_status, status, created_at)
VALUES
    (4301, 1001, 4201, 'PART-OIL-FILTER', '原厂机油滤清器', 'OEM-90915-YZZE1', '1个/盒',
     8000, 6000, 9000, 4500, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (4302, 1001, 4202, 'PART-BRAKE-FRONT', '原厂前刹车片', 'OEM-BRAKE-001', '1套',
     30000, 26000, 32000, 12500, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (4303, 1001, 4203, 'PART-AIR-FILTER', '原厂空调滤芯', 'OEM-AIR-001', '1个/盒',
     9000, 7000, 10000, 4500, 'APPROVED', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_warehouse
    (id, tenant_id, store_id, warehouse_code, warehouse_name, warehouse_type, address, status, created_at)
VALUES
    (5501, 1001, 1101, 'WH-A1-PART', 'A1 配件仓', 'PART', 'A1 旗舰店售后配件仓',
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO aft_part_stock
    (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty,
     total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at)
VALUES
    (5601, 1001, 1101, 5501, 4301, 8, 0, 8, 37000, 2, 20, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00'),
    (5602, 1001, 1101, 5501, 4302, 5, 0, 5, 63000, 1, 10, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00'),
    (5603, 1001, 1101, 5501, 4303, 8, 0, 8, 37000, 2, 20, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO aft_part_stock_batch
    (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_no, source_type, source_biz_id,
     initial_qty, remaining_qty, unit_cost_cents, received_at, created_at)
VALUES
    (5701, 1001, 1101, 5501, 4301, 'B-OIL-20261201', 'PURCHASE_IN', 1, 3, 3, 4000,
     TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00'),
    (5702, 1001, 1101, 5501, 4301, 'B-OIL-20261210', 'PURCHASE_IN', 1, 5, 5, 5000,
     TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00'),
    (5703, 1001, 1101, 5501, 4302, 'B-BRAKE-20261205', 'PURCHASE_IN', 1, 2, 2, 12000,
     TIMESTAMP '2026-12-05 09:00:00', TIMESTAMP '2026-12-05 09:00:00'),
    (5704, 1001, 1101, 5501, 4302, 'B-BRAKE-20261212', 'PURCHASE_IN', 1, 3, 3, 13000,
     TIMESTAMP '2026-12-12 09:00:00', TIMESTAMP '2026-12-12 09:00:00'),
    (5705, 1001, 1101, 5501, 4303, 'B-AIR-20261201', 'PURCHASE_IN', 1, 3, 3, 4000,
     TIMESTAMP '2026-12-01 09:00:00', TIMESTAMP '2026-12-01 09:00:00'),
    (5706, 1001, 1101, 5501, 4303, 'B-AIR-20261210', 'PURCHASE_IN', 1, 5, 5, 5000,
     TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-10 09:00:00');

INSERT INTO aft_part_stock_txn
    (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_id, txn_type, direction, qty,
     unit_cost_cents, total_cost_cents, balance_after_qty, biz_type, biz_id, biz_line_id,
     ref_txn_id, biz_no, created_at)
VALUES
    (5801, 1001, 1101, 5501, 4301, 5701, 'PURCHASE_IN', 'IN', 3, 4000, 12000, 3,
     'PART_PURCHASE', 1, NULL, NULL, 'PO-DEMO-OIL-1', TIMESTAMP '2026-12-01 09:00:00'),
    (5802, 1001, 1101, 5501, 4301, 5702, 'PURCHASE_IN', 'IN', 5, 5000, 25000, 5,
     'PART_PURCHASE', 1, NULL, NULL, 'PO-DEMO-OIL-2', TIMESTAMP '2026-12-10 09:00:00'),
    (5803, 1001, 1101, 5501, 4302, 5703, 'PURCHASE_IN', 'IN', 2, 12000, 24000, 2,
     'PART_PURCHASE', 2, NULL, NULL, 'PO-DEMO-BRAKE-1', TIMESTAMP '2026-12-05 09:00:00'),
    (5804, 1001, 1101, 5501, 4302, 5704, 'PURCHASE_IN', 'IN', 3, 13000, 39000, 3,
     'PART_PURCHASE', 2, NULL, NULL, 'PO-DEMO-BRAKE-2', TIMESTAMP '2026-12-12 09:00:00');

INSERT INTO mst_customer_vehicle
    (id, tenant_id, vin, customer_id, vehicle_sku_id, brand_name, model_name, source_type,
     sold_store_id, sold_order_id, delivered_at, created_at, last_service_store_id, last_service_at,
     last_service_mileage_km)
VALUES
    (6501, 1001, 'VIN-DEMO-AFT-001', 6001, 4001, '领克', '领克 03 2026 2.0TD 劲Pro', 'EXTERNAL',
     1101, NULL, NULL, TIMESTAMP '2026-12-15 09:20:00', 1101, TIMESTAMP '2026-12-15 12:20:00', 23000);

INSERT INTO aft_reception
    (id, tenant_id, store_id, reception_no, customer_id, customer_vehicle_id, vin, plate_no,
     service_advisor_id, mileage_km, fuel_level_pct, ocr_raw_json, inspection_photo_ids_json,
     damage_marks_json, customer_complaint, status, created_at)
VALUES
    (7101, 1001, 1101, 'RC-DEMO-001', 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01',
     3011, 23000, 60, NULL, NULL, NULL, '常规保养（演示样例）', 'CONVERTED', TIMESTAMP '2026-12-15 09:30:00');

INSERT INTO aft_work_order
    (id, tenant_id, store_id, wo_no, reception_id, orig_wo_id, customer_id, customer_vehicle_id,
     vin, plate_no, service_advisor_id, repair_type, is_waiting_parts, has_pending_addendum,
     claim_doc_file_id, labor_total_cents, part_total_cents, discount_cents, discount_approval_id,
     receivable_total_cents, paid_total_cents, status, qc_by, qc_at, settled_at, closed_at, created_at)
VALUES
    (7001, 1001, 1101, 'WO-DEMO-CLOSED-001', 7101, NULL, 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01',
     3011, 'MAINTENANCE', FALSE, FALSE, NULL, 15000, 8000, 0, NULL, 23000, 23000, 'CLOSED',
     3013, TIMESTAMP '2026-12-15 11:50:00', TIMESTAMP '2026-12-15 12:00:00',
     TIMESTAMP '2026-12-15 12:20:00', TIMESTAMP '2026-12-15 09:40:00');

INSERT INTO aft_work_order_labor
    (id, tenant_id, store_id, wo_id, labor_code, labor_name, std_hours, hour_price_cents,
     discount_cents, amount_cents, payer_type, payer_id, is_addendum, addendum_confirmed,
     technician_id, status, created_at)
VALUES
    (7301, 1001, 1101, 7001, 'OIL_CHANGE', '常规保养工时', 1.00, 15000, 0, 15000, 'CUSTOMER', 6001,
     FALSE, TRUE, 3012, 'COMPLETED', TIMESTAMP '2026-12-15 09:40:00');

INSERT INTO aft_work_order_part
    (id, tenant_id, store_id, wo_id, part_sku_id, part_code, part_name, req_qty, issued_qty,
     returned_qty, sale_price_cents, fifo_cost_total_cents, discount_cents, amount_cents,
     payer_type, payer_id, is_addendum, addendum_confirmed, created_at)
VALUES
    (7401, 1001, 1101, 7001, 4301, 'PART-OIL-FILTER', '原厂机油滤清器', 1, 1, 0, 8000, 4000, 0, 8000,
     'CUSTOMER', 6001, FALSE, TRUE, TIMESTAMP '2026-12-15 09:40:00');

INSERT INTO ext_esign_contract
    (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id, provider,
     ext_flow_id, sign_status, signed_file_id, signed_at, created_at)
VALUES
    (7601, 1001, 1101, 'AFTERSALES-WO-DEMO-CLOSED-001-MAIN', 'MAIN', 'AFTERSALES_AUTH', 7001,
     'DEMO_ESIGN', NULL, 'SIGNED', NULL, TIMESTAMP '2026-12-15 09:35:00', TIMESTAMP '2026-12-15 09:32:00');

INSERT INTO fin_receivable
    (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category,
     receivable_cents, received_cents, status, created_at)
VALUES
    (7501, 1001, 1101, 'AR-WO-DEMO-CLOSED-001-CUSTOMER-6001', 'WORK_ORDER', 7001, '周先生',
     'AFTERSALES_SETTLE', 23000, 23000, 'PAID', TIMESTAMP '2026-12-15 12:00:00');
