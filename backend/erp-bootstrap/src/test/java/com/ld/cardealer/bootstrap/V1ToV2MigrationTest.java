package com.ld.cardealer.bootstrap;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class V1ToV2MigrationTest {

    @Test
    void migratesV1CatalogAndLedgerDataIntoV2WithoutLoss() {
        String database = "v1_to_v2_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:h2:mem:" + database
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration/common")
                .target("1")
                .load()
                .migrate();

        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(url, "sa", ""));
        insertV1Fixture(jdbc);

        Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration/common")
                .load()
                .migrate();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name = 'mst_vehicle_model'
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM mst_brand
                WHERE id = 1001 AND tenant_id = 1001
                  AND brand_code = 'LEGACY' AND brand_name = '历史品牌（V1迁移）'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM mst_vehicle_spu
                WHERE id = 1001 AND tenant_id = 1001 AND brand_id = 1001
                  AND spu_code = 'LEGACY-SPU'
                """, Integer.class)).isEqualTo(1);

        var sku = jdbc.queryForMap("""
                SELECT spu_id, sku_code, sku_name, model_year, fuel_type, trim_name,
                       msrp_cents, approval_status, status
                FROM mst_vehicle_sku WHERE id = 4001
                """);
        assertThat(((Number) sku.get("spu_id")).longValue()).isEqualTo(1001L);
        assertThat(sku.get("sku_code")).isEqualTo("MODEL-A");
        assertThat(sku.get("sku_name")).isEqualTo("A 型轿车");
        assertThat(((Number) sku.get("model_year")).intValue()).isEqualTo(2026);
        assertThat(sku.get("fuel_type")).isEqualTo("OTHER");
        assertThat(sku.get("trim_name")).isEqualTo("标准版");
        assertThat(((Number) sku.get("msrp_cents")).longValue()).isEqualTo(20000000L);
        assertThat(sku.get("approval_status")).isEqualTo("APPROVED");
        assertThat(sku.get("status")).isEqualTo("ACTIVE");

        var unit = jdbc.queryForMap("""
                SELECT vehicle_sku_id, cert_status, status, purchase_price_cents
                FROM veh_vehicle_unit WHERE id = 5001
                """);
        assertThat(((Number) unit.get("vehicle_sku_id")).longValue()).isEqualTo(4001L);
        assertThat(unit.get("cert_status")).isEqualTo("IN_STORE");
        assertThat(unit.get("status")).isEqualTo("IN_STOCK");
        assertThat(((Number) unit.get("purchase_price_cents")).longValue()).isEqualTo(18000000L);

        assertThat(jdbc.queryForObject("""
                SELECT vehicle_sku_id FROM veh_purchase_order_item WHERE id = 5201
                """, Long.class)).isEqualTo(4001L);

        var customerVehicle = jdbc.queryForMap("""
                SELECT vehicle_sku_id, brand_name, model_name, source_type, sold_order_id
                FROM mst_customer_vehicle WHERE id = 7001
                """);
        assertThat(((Number) customerVehicle.get("vehicle_sku_id")).longValue()).isEqualTo(4001L);
        assertThat(customerVehicle.get("brand_name")).isEqualTo("历史品牌（V1迁移）");
        assertThat(customerVehicle.get("model_name")).isEqualTo("A 型轿车");
        assertThat(customerVehicle.get("source_type")).isEqualTo("SELF_SOLD");
        assertThat(((Number) customerVehicle.get("sold_order_id")).longValue()).isEqualTo(9001L);

        var delivery = jdbc.queryForMap("""
                SELECT delivery_approval_id, certificate_handed_over, accounting_period
                FROM sal_delivery_record WHERE id = 9201
                """);
        assertThat(delivery.get("delivery_approval_id")).isNull();
        assertThat(delivery.get("certificate_handed_over")).isEqualTo(false);
        assertThat(delivery.get("accounting_period")).isNull();

        var paymentTxn = jdbc.queryForMap("""
                SELECT amount_cents, accounting_period FROM fin_payment_txn WHERE id = 9601
                """);
        assertThat(((Number) paymentTxn.get("amount_cents")).longValue()).isEqualTo(20000000L);
        assertThat(paymentTxn.get("accounting_period")).isNull();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                  AND (remarks IS NULL OR TRIM(remarks) = '')
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                  AND (remarks IS NULL OR TRIM(remarks) = '')
                """, Integer.class)).isZero();
    }

    private void insertV1Fixture(JdbcTemplate jdbc) {
        Timestamp time = Timestamp.valueOf(LocalDateTime.of(2026, 12, 18, 9, 0));
        Timestamp deliveredAt = Timestamp.valueOf(LocalDateTime.of(2026, 12, 18, 10, 0));

        jdbc.update("""
                INSERT INTO plt_tenant (id, tenant_code, tenant_name, status, created_at)
                VALUES (1001, 'TENANT_A', '华东汽车集团', 'ACTIVE', ?)
                """, time);
        jdbc.update("""
                INSERT INTO sys_store (id, tenant_id, store_code, store_name, status, created_at)
                VALUES (1101, 1001, 'A1', 'A1 旗舰店', 'OPEN', ?)
                """, time);
        jdbc.update("""
                INSERT INTO mst_vehicle_model (id, tenant_id, model_code, model_name, msrp_cents, created_at)
                VALUES (4001, 1001, 'MODEL-A', 'A 型轿车', 20000000, ?)
                """, time);
        jdbc.update("""
                INSERT INTO mst_customer (id, tenant_id, customer_no, customer_name, mobile, created_at)
                VALUES (6001, 1001, 'CUS-A-001', '周先生', '13800001001', ?)
                """, time);
        jdbc.update("""
                INSERT INTO mst_customer_vehicle
                    (id, tenant_id, vin, customer_id, model_id, sold_store_id, sold_order_id,
                     delivered_at, created_at)
                VALUES (7001, 1001, 'VIN-MIG-001', 6001, 4001, 1101, 9001, ?, ?)
                """, deliveredAt, time);
        jdbc.update("""
                INSERT INTO veh_purchase_order
                    (id, tenant_id, store_id, po_no, supplier_name, total_amount_cents, status, created_at)
                VALUES (5101, 1001, 1101, 'PO-MIG-001', 'Demo OEM supplier', 18000000, 'COMPLETED', ?)
                """, time);
        jdbc.update("""
                INSERT INTO veh_purchase_order_item
                    (id, tenant_id, store_id, po_id, model_id, vin, unit_price_cents, status)
                VALUES (5201, 1001, 1101, 5101, 4001, 'VIN-MIG-001', 18000000, 'RECEIVED')
                """);
        jdbc.update("""
                INSERT INTO veh_vehicle_unit
                    (id, tenant_id, store_id, vin, model_id, purchase_price_cents, status,
                     damage_status, pdi_status, inbound_at, version)
                VALUES (5001, 1001, 1101, 'VIN-MIG-001', 4001, 18000000, 'IN_STOCK',
                        'NONE', 'PASSED', ?, 0)
                """, time);
        jdbc.update("""
                INSERT INTO veh_vehicle_txn
                    (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status,
                     to_status, biz_type, biz_id, remark, created_at)
                VALUES (5301, 1001, 1101, 5001, 'VIN-MIG-001', 'INBOUND', NULL,
                        'IN_STOCK', 'PURCHASE', 5101, 'legacy inbound', ?)
                """, time);
        jdbc.update("""
                INSERT INTO sal_order
                    (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id,
                     vehicle_unit_id, vin, vehicle_sale_price_cents, paid_amount_cents,
                     status, created_at, delivered_at)
                VALUES (9001, 1001, 1101, 'SO-MIG-001', 6001, 3002, 5001, 'VIN-MIG-001',
                        20000000, 20000000, 'DELIVERED', ?, ?)
                """, time, deliveredAt);
        jdbc.update("""
                INSERT INTO sal_order_item
                    (id, tenant_id, store_id, order_id, item_type, item_name, amount_cents, is_gift)
                VALUES (9101, 1001, 1101, 9001, 'VEHICLE', 'VIN-MIG-001', 20000000, FALSE)
                """);
        jdbc.update("""
                INSERT INTO sal_delivery_record
                    (id, tenant_id, store_id, order_id, vehicle_unit_id, vin,
                     customer_vehicle_id, delivered_by, delivered_at)
                VALUES (9201, 1001, 1101, 9001, 5001, 'VIN-MIG-001', 7001, 3002, ?)
                """, deliveredAt);
        jdbc.update("""
                INSERT INTO fin_receivable
                    (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category,
                     receivable_cents, received_cents, status, created_at)
                VALUES (9301, 1001, 1101, 'AR-MIG-001', 'VEHICLE_SALES', 9001, '周先生', 'BALANCE',
                        20000000, 20000000, 'PAID', ?)
                """, time);
        jdbc.update("""
                INSERT INTO fin_payment_order
                    (id, tenant_id, store_id, pay_order_no, ar_id, biz_type, biz_id, pay_channel,
                     amount_cents, status, voucher_note, confirmed_by, confirmed_at, created_at)
                VALUES (9501, 1001, 1101, 'PAY-MIG-001', 9301, 'VEHICLE_SALES', 9001, 'BANK_TRANSFER',
                        20000000, 'SUCCESS', 'legacy transfer', 3003, ?, ?)
                """, deliveredAt, time);
        jdbc.update("""
                INSERT INTO fin_payment_txn
                    (id, tenant_id, store_id, txn_no, direction, pay_channel, pay_order_id, ar_id,
                     amount_cents, operator_id, occurred_at)
                VALUES (9601, 1001, 1101, 'TXN-MIG-001', 'IN', 'BANK_TRANSFER', 9501, 9301,
                        20000000, 3003, ?)
                """, deliveredAt);
    }
}
