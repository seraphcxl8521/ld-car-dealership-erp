-- Demo-only CRM seed: sales manager account, channels, campaign, lead, rules, tasks and appointment.

INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at) VALUES
    (2016, 1001, 'SALES_MANAGER', '展厅经理', 'STORE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at) VALUES
    (3018, 1001, 'salesmgr-a1', '$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa', 'A1 展厅经理', 1101, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id) VALUES
    (3208, 1001, 3018, 2016, 1101);

INSERT INTO crm_channel (id, tenant_id, parent_id, channel_level, channel_code, channel_name, channel_type, status, created_at) VALUES
    (8101, 1001, 0, 1, 'ONLINE_MEDIA', '线上垂媒', 'ONLINE_MEDIA', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8102, 1001, 0, 1, 'SHORT_VIDEO', '短视频', 'SHORT_VIDEO', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8103, 1001, 8101, 2, 'DCD', '懂车帝', 'ONLINE_MEDIA', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00'),
    (8104, 1001, 8102, 2, 'DOUYIN', '抖音', 'SHORT_VIDEO', 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO crm_campaign (id, tenant_id, store_id, campaign_code, campaign_name, channel_id, start_at, end_at, budget_cents, actual_cost_cents, status, created_at) VALUES
    (8201, 1001, 1101, 'CAMP-2026-12-DCD', '十二月懂车帝线索活动', 8103,
     TIMESTAMP '2026-12-01 00:00:00', TIMESTAMP '2026-12-31 23:59:59', 5000000, 1200000, 'ACTIVE', TIMESTAMP '2026-12-01 09:00:00');

INSERT INTO crm_lead (id, tenant_id, store_id, lead_no, customer_id, customer_name, mobile, channel_id, campaign_id, intention_vehicle_sku_id, intention_level, owner_user_id, status, is_group_duplicate, next_follow_at, created_at, updated_at) VALUES
    (8301, 1001, 1101, 'LEAD-8301', 6001, '周先生', '13800001001', 8103, 8201, 4001, 'A', 3002, 'FOLLOWING', FALSE, TIMESTAMP '2026-12-20 10:00:00', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO crm_lead_follow_up (id, tenant_id, store_id, lead_id, operator_id, follow_type, content, next_follow_at, created_at) VALUES
    (8401, 1001, 1101, 8301, 3002, 'PHONE', '已电话沟通，客户关注领克 03 现车', TIMESTAMP '2026-12-20 10:00:00', TIMESTAMP '2026-12-19 09:30:00');

INSERT INTO crm_care_rule (id, tenant_id, store_id, brand_id, fuel_type, care_type, trigger_months, trigger_km, advance_days, auto_touch_channels_json, msg_template_code, freq_limit_days, status, created_at, updated_at) VALUES
    (8501, 1001, 0, NULL, 'ALL', 'FIRST_MAINTENANCE', 3, 5000, 15, '["SMS"]', 'CARE_FIRST_MAINT', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8502, 1001, 0, NULL, 'ICE', 'REGULAR_MAINTENANCE', 6, 10000, 15, '["SMS"]', 'CARE_REGULAR_MAINT', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8503, 1001, 0, NULL, 'ALL', 'DELIVERY_FOLLOW_UP', NULL, NULL, 0, '["SMS"]', 'CARE_DELIVERY_FOLLOW', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8504, 1001, 0, NULL, 'ALL', 'SERVICE_FOLLOW_UP', NULL, NULL, 0, '["SMS"]', 'CARE_SERVICE_FOLLOW', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8505, 1001, 0, NULL, 'ALL', 'BIRTHDAY_CARE', NULL, NULL, 0, '["SMS"]', 'CARE_BIRTHDAY', 7, 'ACTIVE', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO crm_care_task (id, tenant_id, store_id, task_no, rule_id, care_type, cycle_key, customer_id, customer_vehicle_id, vin, due_date, assignee_user_id, status, created_at, updated_at) VALUES
    (8601, 1001, 1101, 'CT-8601', 8504, 'SERVICE_FOLLOW_UP', 'SERVICE_3D-20261215', 6001, 6501, 'VIN-DEMO-AFT-001', DATE '2026-12-20', 3011, 'PENDING', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00'),
    (8602, 1001, 1101, 'CT-8602', 8503, 'DELIVERY_FOLLOW_UP', 'DELIVERY_3D-20261218', 6001, 6501, 'VIN-DEMO-AFT-001', DATE '2026-12-21', 3011, 'APPOINTED', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

INSERT INTO crm_service_appointment (id, tenant_id, store_id, appt_no, care_task_id, customer_id, customer_vehicle_id, vin, plate_no, service_advisor_id, appt_time, service_type, remark, status, created_at, updated_at) VALUES
    (8701, 1001, 1101, 'APPT-8701', 8602, 6001, 6501, 'VIN-DEMO-AFT-001', '浙A·DEMO01', 3011,
     TIMESTAMP '2026-12-22 10:00:00', 'MAINTENANCE', '演示预约', 'CONFIRMED', TIMESTAMP '2026-12-19 09:00:00', TIMESTAMP '2026-12-19 09:00:00');

UPDATE crm_care_task SET appointment_id = 8701 WHERE id = 8602;
