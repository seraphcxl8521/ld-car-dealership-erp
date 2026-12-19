INSERT INTO apr_rule
    (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at)
VALUES
    (8009, 1001, 0, 'VEH_PURCHASE', '整车采购审批（店长 + 集团财务）', NULL,
     '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"GROUP_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8010, 1001, 0, 'VEH_TRANSFER', '整车跨店调拨审批（调入门店店长）', NULL,
     '[{"step":1,"role":"STORE_GM"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8011, 1001, 0, 'SALES_REFUND', '新车退订审批（店长 + 门店财务）', NULL,
     '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"STORE_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8012, 1001, 0, 'VEH_STOCKTAKE', '整车盘点审批（店长）', NULL,
     '[{"step":1,"role":"STORE_GM"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO mst_store_sku_price
    (id, tenant_id, store_id, sku_type, sku_id, store_retail_price_cents, status, updated_by, created_at, updated_at)
VALUES
    (8801, 1001, 1101, 'VEHICLE_SKU', 4001, 15800000, 'ACTIVE', 3001,
     TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8802, 1001, 1101, 'PART_SKU', 4301, 7800, 'ACTIVE', 3001,
     TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');
