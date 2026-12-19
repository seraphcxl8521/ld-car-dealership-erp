INSERT INTO mst_warehouse
    (id, tenant_id, store_id, warehouse_code, warehouse_name, warehouse_type, address, status, created_at)
VALUES
    (5502, 1001, 1102, 'WH-A2-PART', 'A2 配件仓', 'PART', 'A2 城东店售后配件仓',
     'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at) VALUES
    (3016, 1001, 'parts-a2', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', 'A2 库管', 1102, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3206, 1001, 3016, 2014, 1102);

INSERT INTO aft_part_stock
    (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty,
     total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at)
VALUES
    (5611, 1001, 1102, 5502, 4301, 3, 0, 3, 15000, 1, 20, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00'),
    (5612, 1001, 1102, 5502, 4302, 2, 0, 2, 26000, 1, 10, NULL, FALSE, 0, TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO aft_part_stock_batch
    (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_no, source_type, source_biz_id,
     initial_qty, remaining_qty, unit_cost_cents, received_at, created_at)
VALUES
    (5711, 1001, 1102, 5502, 4301, 'B-A2-OIL-20261215', 'PURCHASE_IN', 1, 3, 3, 5000,
     TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00'),
    (5712, 1001, 1102, 5502, 4302, 'B-A2-BRAKE-20261215', 'PURCHASE_IN', 1, 2, 2, 13000,
     TIMESTAMP '2026-12-15 09:00:00', TIMESTAMP '2026-12-15 09:00:00');

INSERT INTO aft_part_stock_txn
    (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_id, txn_type, direction, qty,
     unit_cost_cents, total_cost_cents, balance_after_qty, biz_type, biz_id, biz_line_id,
     ref_txn_id, biz_no, created_at)
VALUES
    (5811, 1001, 1102, 5502, 4301, 5711, 'PURCHASE_IN', 'IN', 3, 5000, 15000, 3,
     'PART_PURCHASE', 1, NULL, NULL, 'PO-A2-OIL-1', TIMESTAMP '2026-12-15 09:00:00'),
    (5812, 1001, 1102, 5502, 4302, 5712, 'PURCHASE_IN', 'IN', 2, 13000, 26000, 2,
     'PART_PURCHASE', 2, NULL, NULL, 'PO-A2-BRAKE-1', TIMESTAMP '2026-12-15 09:00:00');

INSERT INTO apr_rule
    (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at)
VALUES
    (8004, 1001, 0, 'AFTER_TRANSFER', '跨店调拨审批（售后经理）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8005, 1001, 0, 'AFTER_STOCKTAKE', '配件盘点审批（售后经理）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8006, 1001, 0, 'AFTER_REVERSAL', '反结算审批（售后经理 + 门店财务）', NULL,
     '[{"step":1,"role":"AFTERSALES_MANAGER"},{"step":2,"role":"STORE_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');
