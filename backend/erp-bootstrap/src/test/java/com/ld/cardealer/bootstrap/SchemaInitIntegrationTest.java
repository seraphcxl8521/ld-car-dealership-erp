package com.ld.cardealer.bootstrap;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("demo")
class SchemaInitIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void demoBaselineRunsAsSingleMigrationAndDocumentsEveryTable() {
        assertThat(jdbcTemplate.queryForList(
                "SELECT script FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank",
                String.class))
                .containsExactly("V1__demo_init.sql", "V2__aftersales.sql", "V3__aftersales_demo_seed.sql",
                        "V4__tenant_branding.sql", "V5__tenant_branding_demo_seed.sql",
                        "V6__platform.sql", "V7__platform_demo_seed.sql",
                        "V8__approval_engine.sql", "V9__approval_engine_demo_seed.sql",
                        "V10__aftersales_parts_ops.sql", "V11__aftersales_parts_ops_demo_seed.sql",
                        "V12__parts_procurement_and_payables.sql", "V13__invoice_lifecycle.sql",
                        "V14__parts_procurement_and_invoice_demo_seed.sql",
                        "V15__crm.sql", "V16__crm_demo_seed.sql",
                        "V17__phase1b_security_infra.sql", "V18__phase2_core_closure.sql",
                        "V19__phase2_core_closure_demo_seed.sql");

        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);

        assertThat(tables)
                .hasSize(79)
                .contains("mst_brand", "mst_vehicle_spu", "mst_vehicle_sku",
                        "mst_part_spu", "mst_part_sku", "sys_store_brand",
                        "mst_supplier", "fin_payable", "aft_part_purchase_receipt",
                        "aft_part_purchase_receipt_item", "aft_part_purchase_return",
                        "aft_part_purchase_return_item",
                        "ext_esign_contract", "mst_file_object", "apr_rule", "apr_instance", "apr_task",
                        "fin_refund_order", "fin_invoice_record", "fin_vehicle_cost_item",
                        "fin_accounting_period", "mst_warehouse",
                        "aft_reception", "aft_work_order", "aft_work_order_labor", "aft_work_order_part",
                        "aft_part_stock", "aft_part_stock_batch", "aft_part_stock_txn",
                        "aft_part_purchase_order", "aft_part_purchase_order_item",
                        "aft_part_transfer_order", "aft_part_transfer_order_item",
                        "aft_work_order_reversal",
                        "aft_part_stocktake_order", "aft_part_stocktake_item",
                        "plt_tenant_plan", "plt_platform_user", "plt_platform_session",
                        "plt_support_grant", "plt_support_session", "plt_audit_log",
                        "sys_outbox_event", "crm_processed_event",
                        "crm_channel", "crm_campaign", "crm_lead", "crm_lead_follow_up",
                        "crm_care_rule", "crm_care_task", "crm_touch_log", "crm_service_appointment")
                .doesNotContain("mst_vehicle_model");

        List<Map<String, Object>> tableRemarks = jdbcTemplate.queryForList("""
                SELECT table_name, remarks FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                """);
        assertThat(tableRemarks).hasSize(79).allSatisfy(row ->
                assertChineseRemark("table " + row.get("table_name"), (String) row.get("remarks")));

        List<Map<String, Object>> columns = jdbcTemplate.queryForList("""
                SELECT table_name, column_name, remarks FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                """);
        assertThat(columns).isNotEmpty().allSatisfy(row ->
                assertChineseRemark("column " + row.get("table_name") + "." + row.get("column_name"),
                        (String) row.get("remarks")));

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND constraint_type = 'FOREIGN KEY'
                """, Integer.class)).isZero();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT sku_code FROM mst_vehicle_sku WHERE id = 4001", String.class))
                .isEqualTo("LYNKCO-03-2026");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT sku_name FROM mst_vehicle_sku WHERE id = 4001", String.class))
                .isEqualTo("领克 03 2026 2.0TD 劲Pro");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT spu_id FROM mst_vehicle_sku WHERE id = 4001", Long.class))
                .isEqualTo(3601L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_tenant", Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT vin FROM veh_vehicle_unit WHERE id = 5001", String.class))
                .isEqualTo("VIN-LYNKCO-03-001");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mst_brand WHERE tenant_id = 1001", Integer.class))
                .isEqualTo(5);
        assertThat(jdbcTemplate.queryForList(
                "SELECT brand_name FROM mst_brand WHERE tenant_id = 1001 ORDER BY sort_order", String.class))
                .containsExactly("领克", "极氪", "吉利", "宝马", "奔驰");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='sal_order' AND column_name IN ('order_mode','payment_method','finance_approval_file_id')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='sys_audit_log' AND column_name IN ('actor_type','delegated_by_user_id')",
                Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='mst_customer_vehicle' AND column_name IN ('last_service_store_id','last_service_at','last_service_mileage_km')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='mst_customer' AND column_name IN ('customer_type','birthday','source_store_id','first_channel_id','first_campaign_id','referrer_customer_id','do_not_disturb')",
                Integer.class)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='mst_customer_vehicle' AND column_name IN ('insurance_expire_at','first_reg_date','avg_daily_km')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='sal_order' AND column_name IN ('lead_id','source_channel_id','source_campaign_id','referrer_customer_id')",
                Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='sys_outbox_event' AND column_name IN ('event_type','biz_key','payload_json','status','retry_count','max_retries','next_retry_at','last_error')",
                Integer.class)).isEqualTo(8);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='plt_tenant' AND column_name IN ('logo_url','theme_color')",
                Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='sys_user' AND column_name = 'token_version'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='sys_user_session' AND column_name IN ('jti','refresh_jti','refresh_token_hash','refresh_expires_at','revoked_at','last_used_at')",
                Integer.class)).isEqualTo(6);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='mst_customer' AND column_name IN ('mobile_hash','id_card_hash')",
                Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT token_version FROM sys_user WHERE id = 3001", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForMap(
                "SELECT logo_url, theme_color FROM plt_tenant WHERE id = 1001"))
                .containsEntry("logo_url", "/tenant-logos/tenant-a.svg")
                .containsEntry("theme_color", "#1f6feb");
        assertThat(jdbcTemplate.queryForMap(
                "SELECT logo_url, theme_color FROM plt_tenant WHERE id = 1002"))
                .containsEntry("logo_url", "/tenant-logos/tenant-b.svg")
                .containsEntry("theme_color", "#0f766e");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='plt_tenant' AND column_name IN ('contact_name','contact_mobile','plan_id','max_stores','max_users','expired_at','updated_at')",
                Integer.class)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='apr_instance' AND column_name IN ('updated_at','cancel_reason','cancelled_by')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='public' AND table_name='apr_task' AND column_name = 'updated_at'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_tenant_plan", Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_platform_user WHERE username = 'platform-admin'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForMap(
                "SELECT plan_id, max_stores, max_users FROM plt_tenant WHERE id = 1001"))
                .containsEntry("max_stores", 5).containsEntry("max_users", 100);
        assertThat(jdbcTemplate.queryForMap(
                "SELECT plan_id, max_stores, max_users FROM plt_tenant WHERE id = 1002"))
                .containsEntry("max_stores", 1).containsEntry("max_users", 10);
    }

    @Test
    void commonAndDemoBaselinesShareTheSameSchema() {
        String commonUrl = "jdbc:h2:mem:common_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        String demoUrl = "jdbc:h2:mem:demo_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

        List<String> commonSchema = schemaSnapshot(commonUrl,
                "classpath:db/init/common", "classpath:db/migration/common");
        List<String> demoSchema = schemaSnapshot(demoUrl,
                "classpath:db/init/demo", "classpath:db/migration/common", "classpath:db/migration/demo");

        assertThat(demoSchema).isEqualTo(commonSchema);
        assertThat(new JdbcTemplate(new DriverManagerDataSource(commonUrl, "sa", ""))
                .queryForObject("SELECT COUNT(*) FROM plt_tenant", Integer.class)).isZero();
        assertThat(new JdbcTemplate(new DriverManagerDataSource(demoUrl, "sa", ""))
                .queryForObject("SELECT COUNT(*) FROM plt_tenant", Integer.class)).isEqualTo(2);
    }

    @Test
    void generatedDemoInitMatchesSchemaAndSeedSources() throws IOException {
        String schema = resource("db/init/common/V1__init_schema.sql");
        String seed = resource("db/seed/demo/demo_seed.sql");
        String demoInit = resource("db/init/demo/V1__demo_init.sql");

        assertThat(demoInit).isEqualTo(
                "-- Generated demo baseline: common schema plus demo seed. Do not edit manually.\n\n"
                        + schema + "\n" + seed);
    }

    private List<String> schemaSnapshot(String url, String... locations) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, "sa", "");
        Flyway.configure()
                .dataSource(dataSource)
                .locations(locations)
                .load()
                .migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        List<String> snapshot = new ArrayList<>();
        jdbc.query("""
                SELECT table_name, remarks FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, rs -> {
            snapshot.add("T|" + rs.getString("table_name") + "|" + rs.getString("remarks"));
        });
        jdbc.query("""
                SELECT table_name, column_name, data_type, character_maximum_length,
                       numeric_precision, numeric_scale, is_nullable, column_default, remarks
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name, ordinal_position
                """, rs -> {
            snapshot.add(String.join("|",
                    "C",
                    rs.getString("table_name"),
                    rs.getString("column_name"),
                    rs.getString("data_type"),
                    String.valueOf(rs.getObject("character_maximum_length")),
                    String.valueOf(rs.getObject("numeric_precision")),
                    String.valueOf(rs.getObject("numeric_scale")),
                    rs.getString("is_nullable"),
                    String.valueOf(rs.getObject("column_default")),
                    rs.getString("remarks")));
        });
        jdbc.query("""
                SELECT i.table_name, i.index_name, i.index_type_name, c.column_name
                FROM information_schema.indexes i
                JOIN information_schema.index_columns c
                  ON c.index_schema = i.index_schema
                 AND c.table_name = i.table_name
                 AND c.index_name = i.index_name
                WHERE i.table_schema = 'public' AND i.table_name <> 'flyway_schema_history'
                ORDER BY i.table_name, i.index_type_name, i.index_name, c.ordinal_position
                """, rs -> {
            String type = rs.getString("index_type_name");
            String name = "PRIMARY KEY".equals(type) ? "PRIMARY KEY" : rs.getString("index_name");
            snapshot.add("I|" + rs.getString("table_name") + "|" + name + "|" + type
                    + "|" + rs.getString("column_name"));
        });
        return snapshot;
    }

    private String resource(String path) throws IOException {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(path)) {
            assertThat(stream).as("classpath resource %s", path).isNotNull();
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void assertChineseRemark(String subject, String remark) {
        assertThat(remark)
                .as("Chinese remark for %s", subject)
                .isNotBlank()
                .containsPattern("[\\u4e00-\\u9fff]");
    }
}
