CREATE TABLE plt_tenant (
    id BIGINT PRIMARY KEY,
    tenant_code VARCHAR(64) NOT NULL,
    tenant_name VARCHAR(128) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE sys_store (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_code VARCHAR(64) NOT NULL,
    store_name VARCHAR(128) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_sys_store_code ON sys_store (tenant_id, store_code);

CREATE TABLE sys_role (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    role_code VARCHAR(64) NOT NULL,
    role_name VARCHAR(128) NOT NULL,
    data_scope VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_sys_role_code ON sys_role (tenant_id, role_code);

CREATE TABLE sys_permission (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    perm_code VARCHAR(128) NOT NULL,
    perm_name VARCHAR(128) NOT NULL
);
CREATE UNIQUE INDEX uk_sys_permission_code ON sys_permission (tenant_id, perm_code);

CREATE TABLE sys_user (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(128) NOT NULL,
    real_name VARCHAR(128) NOT NULL,
    primary_store_id BIGINT,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_sys_user_username ON sys_user (tenant_id, username);

CREATE TABLE sys_user_role (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    scope_store_id BIGINT NOT NULL
);
CREATE UNIQUE INDEX uk_sys_user_role ON sys_user_role (tenant_id, user_id, role_id, scope_store_id);

CREATE TABLE sys_user_session (
    token VARCHAR(96) PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    current_store_id BIGINT NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE sys_audit_log (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    category VARCHAR(32) NOT NULL,
    risk_level VARCHAR(32) NOT NULL,
    operator_id BIGINT NOT NULL,
    operator_name VARCHAR(128) NOT NULL,
    action VARCHAR(128) NOT NULL,
    target_type VARCHAR(64),
    target_id BIGINT,
    biz_no VARCHAR(64),
    vin VARCHAR(32),
    summary VARCHAR(512),
    result VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE INDEX idx_audit_target ON sys_audit_log (tenant_id, target_type, target_id, created_at);

CREATE TABLE mst_vehicle_model (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    model_code VARCHAR(64) NOT NULL,
    model_name VARCHAR(128) NOT NULL,
    msrp_cents BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_mst_vehicle_model ON mst_vehicle_model (tenant_id, model_code);

CREATE TABLE mst_customer (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    customer_no VARCHAR(64) NOT NULL,
    customer_name VARCHAR(128) NOT NULL,
    mobile VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_mst_customer_no ON mst_customer (tenant_id, customer_no);

CREATE TABLE mst_customer_vehicle (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    vin VARCHAR(32) NOT NULL,
    customer_id BIGINT NOT NULL,
    model_id BIGINT NOT NULL,
    sold_store_id BIGINT NOT NULL,
    sold_order_id BIGINT,
    delivered_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_mst_customer_vehicle_vin ON mst_customer_vehicle (tenant_id, vin);

CREATE TABLE veh_purchase_order (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    po_no VARCHAR(64) NOT NULL,
    supplier_name VARCHAR(128) NOT NULL,
    total_amount_cents BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_veh_purchase_order_no ON veh_purchase_order (tenant_id, po_no);

CREATE TABLE veh_purchase_order_item (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    po_id BIGINT NOT NULL,
    model_id BIGINT NOT NULL,
    vin VARCHAR(32) NOT NULL,
    unit_price_cents BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL
);
CREATE UNIQUE INDEX uk_veh_purchase_item_vin ON veh_purchase_order_item (tenant_id, vin);

CREATE TABLE veh_vehicle_unit (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    vin VARCHAR(32) NOT NULL,
    model_id BIGINT NOT NULL,
    purchase_price_cents BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    damage_status VARCHAR(32) NOT NULL,
    pdi_status VARCHAR(32) NOT NULL,
    locked_biz_type VARCHAR(32),
    locked_biz_id BIGINT,
    lock_expire_at TIMESTAMP,
    inbound_at TIMESTAMP,
    delivered_at TIMESTAMP,
    version INT NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uk_veh_vehicle_vin ON veh_vehicle_unit (tenant_id, vin);
CREATE INDEX idx_veh_vehicle_store_status ON veh_vehicle_unit (tenant_id, store_id, status);
CREATE INDEX idx_veh_vehicle_lock_expire ON veh_vehicle_unit (status, lock_expire_at);

CREATE TABLE veh_vehicle_txn (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    vehicle_unit_id BIGINT NOT NULL,
    vin VARCHAR(32) NOT NULL,
    txn_type VARCHAR(32) NOT NULL,
    from_status VARCHAR(32),
    to_status VARCHAR(32) NOT NULL,
    biz_type VARCHAR(32),
    biz_id BIGINT,
    remark VARCHAR(512),
    created_at TIMESTAMP NOT NULL
);
CREATE INDEX idx_veh_txn_vehicle ON veh_vehicle_txn (tenant_id, vehicle_unit_id, created_at);

CREATE TABLE sal_order (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    order_no VARCHAR(64) NOT NULL,
    customer_id BIGINT NOT NULL,
    sales_consultant_id BIGINT NOT NULL,
    vehicle_unit_id BIGINT NOT NULL,
    vin VARCHAR(32) NOT NULL,
    vehicle_sale_price_cents BIGINT NOT NULL,
    paid_amount_cents BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    delivered_at TIMESTAMP
);
CREATE UNIQUE INDEX uk_sal_order_no ON sal_order (tenant_id, order_no);
CREATE INDEX idx_sal_order_store_status ON sal_order (tenant_id, store_id, status);

CREATE TABLE sal_order_item (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    item_type VARCHAR(32) NOT NULL,
    item_name VARCHAR(128) NOT NULL,
    amount_cents BIGINT NOT NULL,
    is_gift BOOLEAN NOT NULL
);

CREATE TABLE sal_delivery_record (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    vehicle_unit_id BIGINT NOT NULL,
    vin VARCHAR(32) NOT NULL,
    customer_vehicle_id BIGINT NOT NULL,
    delivered_by BIGINT NOT NULL,
    delivered_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_sal_delivery_order ON sal_delivery_record (tenant_id, order_id);

CREATE TABLE fin_receivable (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    ar_no VARCHAR(64) NOT NULL,
    biz_type VARCHAR(32) NOT NULL,
    biz_id BIGINT NOT NULL,
    payer_name VARCHAR(128) NOT NULL,
    fee_category VARCHAR(32) NOT NULL,
    receivable_cents BIGINT NOT NULL,
    received_cents BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_fin_receivable_no ON fin_receivable (tenant_id, ar_no);
CREATE INDEX idx_fin_receivable_biz ON fin_receivable (tenant_id, biz_type, biz_id);

CREATE TABLE fin_payment_order (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    pay_order_no VARCHAR(64) NOT NULL,
    ar_id BIGINT NOT NULL,
    biz_type VARCHAR(32) NOT NULL,
    biz_id BIGINT NOT NULL,
    pay_channel VARCHAR(32) NOT NULL,
    amount_cents BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL,
    voucher_note VARCHAR(512),
    confirmed_by BIGINT,
    confirmed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_fin_payment_order_no ON fin_payment_order (tenant_id, pay_order_no);
CREATE INDEX idx_fin_payment_store_status ON fin_payment_order (tenant_id, store_id, status);

CREATE TABLE fin_payment_txn (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL,
    txn_no VARCHAR(64) NOT NULL,
    direction VARCHAR(8) NOT NULL,
    pay_channel VARCHAR(32) NOT NULL,
    pay_order_id BIGINT NOT NULL,
    ar_id BIGINT NOT NULL,
    amount_cents BIGINT NOT NULL,
    operator_id BIGINT NOT NULL,
    occurred_at TIMESTAMP NOT NULL
);
CREATE UNIQUE INDEX uk_fin_payment_txn_no ON fin_payment_txn (tenant_id, txn_no);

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
