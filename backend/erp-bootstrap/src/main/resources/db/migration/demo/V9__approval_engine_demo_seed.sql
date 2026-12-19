INSERT INTO apr_rule
    (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json, priority, status, created_at)
VALUES
    (8003, 1001, 0, 'PERIOD_REOPEN', '反关账审批（集团财务主管）', NULL,
     '[{"step":1,"role":"GROUP_FINANCE"}]', 1, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');
