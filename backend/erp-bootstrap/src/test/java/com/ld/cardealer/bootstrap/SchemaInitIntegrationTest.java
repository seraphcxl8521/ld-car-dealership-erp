package com.ld.cardealer.bootstrap;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.Supplier;
import com.ld.cardealer.master.infrastructure.SupplierMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("demo")
@Tag("integration")
class SchemaInitIntegrationTest {

    private static final Pattern CREATE_DDL = Pattern.compile(
            "(?is)CREATE\\s+(?:UNIQUE\\s+)?(?:TABLE|INDEX)\\b.*?;");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SupplierMapper supplierMapper;

    @Test
    void demoBaselineRunsAsSingleMigrationAndDocumentsEveryTable() {
        assertThat(jdbcTemplate.queryForList(
                "SELECT script FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank",
                String.class))
                .containsExactly("V1__demo_init.sql");

        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);

        assertThat(tables)
                .hasSize(97)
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
                        "plt_tenant_plan", "plt_platform_user", "shedlock",
                        "plt_support_grant", "plt_support_session", "plt_audit_log",
                        "sys_outbox_event", "crm_processed_event",
                        "crm_channel", "crm_campaign", "crm_lead", "crm_lead_follow_up",
                        "crm_care_rule", "crm_care_task", "crm_touch_log", "crm_service_appointment",
                        "ana_daily_sales_summary", "ana_daily_inventory_snapshot",
                        "ana_monthly_finance_summary", "ana_daily_aftersales_summary",
                        "ana_daily_crm_funnel_summary")
                .contains("hr_department", "hr_employee", "hr_ext_sync_config", "hr_ext_sync_log",
                        "hr_attendance_daily", "hr_attendance_period_lock",
                        "hr_perf_plan", "hr_perf_plan_item", "hr_perf_review", "hr_perf_review_item")
                .contains("agt_oauth_client", "agt_oauth_grant")
                .doesNotContain("mst_vehicle_model", "sys_user_session", "plt_platform_session");

        List<Map<String, Object>> tableComments = jdbcTemplate.queryForList("""
                SELECT table_name, table_comment FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                """);
        assertThat(tableComments).hasSize(97).allSatisfy(row ->
                assertChineseRemark("table " + row.get("table_name"), (String) row.get("table_comment")));

        List<Map<String, Object>> columns = jdbcTemplate.queryForList("""
                SELECT table_name, column_name, column_comment FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                """);
        assertThat(columns).isNotEmpty().allSatisfy(row ->
                assertChineseRemark("column " + row.get("table_name") + "." + row.get("column_name"),
                        (String) row.get("column_comment")));

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = DATABASE() AND constraint_type = 'FOREIGN KEY'
                """, Integer.class)).isZero();

        List<Map<String, Object>> auditColumns = jdbcTemplate.queryForList("""
                SELECT t.table_name, c.column_name, c.is_nullable, c.column_default, c.column_comment
                FROM information_schema.tables t
                JOIN information_schema.columns c
                  ON c.table_schema = t.table_schema AND c.table_name = t.table_name
                WHERE t.table_schema = DATABASE()
                  AND t.table_name <> 'flyway_schema_history'
                  AND t.table_name <> 'shedlock'
                  AND c.column_name IN ('created_at', 'updated_at')
                """);
        assertThat(auditColumns).hasSize(96 * 2).allSatisfy(row -> {
            assertThat(row.get("is_nullable")).as("NOT NULL for %s.%s",
                    row.get("table_name"), row.get("column_name")).isEqualTo("NO");
            assertThat(row.get("column_default")).as("CURRENT_TIMESTAMP default for %s.%s",
                    row.get("table_name"), row.get("column_name")).isNotNull();
            assertChineseRemark("column " + row.get("table_name") + "." + row.get("column_name"),
                    (String) row.get("column_comment"));
        });

        List<Map<String, Object>> auditConsistency = jdbcTemplate.queryForList("""
                SELECT table_name,
                       COUNT(CASE WHEN column_name = 'created_at' THEN 1 END) AS created_count,
                       COUNT(CASE WHEN column_name = 'updated_at' THEN 1 END) AS updated_count,
                       MAX(CASE WHEN column_name = 'created_at' THEN column_default END) AS created_default,
                       MAX(CASE WHEN column_name = 'updated_at' THEN column_default END) AS updated_default,
                       MAX(CASE WHEN column_name = 'created_at' THEN data_type END) AS created_type,
                       MAX(CASE WHEN column_name = 'updated_at' THEN data_type END) AS updated_type,
                       MAX(CASE WHEN column_name = 'created_at' THEN datetime_precision END) AS created_precision,
                       MAX(CASE WHEN column_name = 'updated_at' THEN datetime_precision END) AS updated_precision
                FROM information_schema.columns
                WHERE table_schema = DATABASE()
                  AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name IN ('created_at', 'updated_at')
                GROUP BY table_name
                ORDER BY table_name
                """);
        assertThat(auditConsistency).hasSize(96).allSatisfy(row -> {
            assertThat(row.get("created_count")).as("created_at on %s", row.get("table_name")).isEqualTo(1L);
            assertThat(row.get("updated_count")).as("updated_at on %s", row.get("table_name")).isEqualTo(1L);
            assertThat(String.valueOf(row.get("created_default")))
                    .as("created_at default on %s", row.get("table_name"))
                    .containsIgnoringCase("CURRENT_TIMESTAMP(3)");
            assertThat(String.valueOf(row.get("updated_default")))
                    .as("updated_at default on %s", row.get("table_name"))
                    .containsIgnoringCase("CURRENT_TIMESTAMP(3)");
            assertThat(row.get("created_type")).isEqualTo("datetime");
            assertThat(row.get("updated_type")).isEqualTo("datetime");
            assertThat(((Number) row.get("created_precision")).intValue()).isEqualTo(3);
            assertThat(((Number) row.get("updated_precision")).intValue()).isEqualTo(3);
        });

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name IN ('created_at', 'updated_at')
                  AND (data_type <> 'datetime' OR datetime_precision <> 3)
                """, Integer.class)).isZero();

        assertThat(jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name IN ('created_at', 'updated_at')
                  AND (is_nullable <> 'NO' OR column_default IS NULL)
                """)).isEmpty();

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name = 'updated_at'
                  AND extra LIKE '%on update CURRENT_TIMESTAMP%'
        """, Integer.class)).isEqualTo(96);

        List<Map<String, Object>> extraColumns = jdbcTemplate.queryForList("""
                SELECT table_name, column_name, data_type, is_nullable, column_default, column_comment
                FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND column_name = 'extra_json'
                ORDER BY table_name
                """);
        assertThat(extraColumns).hasSize(96).allSatisfy(row -> {
            assertThat(row.get("data_type")).as("JSON type for %s.extra_json", row.get("table_name"))
                    .isEqualTo("json");
            assertThat(row.get("is_nullable")).as("nullable for %s.extra_json", row.get("table_name"))
                    .isEqualTo("YES");
            assertThat(row.get("column_default")).as("no default for %s.extra_json", row.get("table_name"))
                    .isNull();
            assertChineseRemark("column " + row.get("table_name") + ".extra_json",
                    (String) row.get("column_comment"));
            assertThat(String.valueOf(row.get("column_comment")))
                    .as("reserved extension comment for %s.extra_json", row.get("table_name"))
                    .contains("预留扩展JSON")
                    .contains("NULL表示未使用");
        });
        assertThat(jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND table_name NOT IN (
                    SELECT table_name FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND column_name = 'extra_json'
                  )
                ORDER BY table_name
                """, String.class)).isEmpty();

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM mst_brand
                WHERE id IN (3501, 3502, 3503, 3504, 3505, 3511)
                  AND updated_at <> created_at
                """, Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stock_txn
                WHERE id IN (5801, 5802, 5803, 5804, 5811, 5812)
                  AND updated_at <> created_at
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
        assertThat(jdbcTemplate.queryForMap(
                "SELECT client_id, client_name, client_type, status, allowed_scopes FROM agt_oauth_client WHERE id = 40101"))
                .containsEntry("client_id", "demo-mcp-client")
                .containsEntry("client_name", "Demo MCP Client")
                .containsEntry("client_type", "PRE_REGISTERED")
                .containsEntry("status", "ACTIVE")
                .containsEntry("allowed_scopes", "erp:l1:read");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT vin FROM veh_vehicle_unit WHERE id = 5001", String.class))
                .isEqualTo("VIN-LYNKCO-03-001");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mst_brand WHERE tenant_id = 1001", Integer.class))
                .isEqualTo(8);
        assertThat(jdbcTemplate.queryForList(
                "SELECT brand_name FROM mst_brand WHERE tenant_id = 1001 ORDER BY sort_order", String.class))
                .containsExactly("领克", "极氪", "吉利", "宝马", "奔驰", "奥迪", "沃尔沃", "凯迪拉克");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='sal_order' AND column_name IN ('order_mode','payment_method','finance_approval_file_id')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='sys_audit_log' AND column_name IN ('actor_type','delegated_by_user_id')",
                Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='mst_customer_vehicle' AND column_name IN ('last_service_store_id','last_service_at','last_service_mileage_km')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='mst_customer' AND column_name IN ('customer_type','birthday','source_store_id','first_channel_id','first_campaign_id','referrer_customer_id','do_not_disturb')",
                Integer.class)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='mst_customer_vehicle' AND column_name IN ('insurance_expire_at','first_reg_date','avg_daily_km')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='sal_order' AND column_name IN ('lead_id','source_channel_id','source_campaign_id','referrer_customer_id')",
                Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='sal_order'
                  AND column_name IN ('signed_at','deposit_paid_at','full_paid_at',
                                      'delivery_approved_at','expected_delivery_date','cancelled_at')
                """, Integer.class)).isEqualTo(6);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='veh_purchase_order'
                  AND column_name IN ('approved_at','expected_arrival_date','completed_at','cancelled_at')
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='veh_transfer_order'
                  AND column_name IN ('approved_at','cancelled_at')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='veh_stocktake_order'
                  AND column_name IN ('stocktake_date','cancelled_at')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='ext_esign_contract'
                  AND column_name IN ('sent_at','expires_at','voided_at')
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_reception'
                  AND column_name IN ('arrived_at','converted_at','cancelled_at')
                  AND is_nullable = CASE WHEN column_name = 'arrived_at' THEN 'NO' ELSE 'YES' END
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_work_order'
                  AND column_name IN ('dispatched_at','repair_started_at','promised_finish_at','cancelled_at')
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_work_order_reversal'
                  AND column_name IN ('approved_at','cancelled_at')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_part_purchase_order'
                  AND column_name IN ('approved_at','expected_arrival_date','completed_at','cancelled_at')
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_part_purchase_return'
                  AND column_name = 'returned_at' AND is_nullable = 'NO'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_part_transfer_order'
                  AND column_name IN ('approved_at','shipped_at','received_at','cancelled_at')
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_part_stocktake_order'
                  AND column_name IN ('stocktake_date','completed_at','approved_at','cancelled_at')
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='aft_part_stocktake_order'
                  AND column_name = 'finished_at'
                """, Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='fin_receivable'
                  AND column_name IN ('due_date','paid_at','closed_at')
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='fin_payable'
                  AND column_name IN ('due_date','paid_at','closed_at')
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='fin_payment_order'
                  AND column_name IN ('paid_at','expires_at')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='fin_refund_order'
                  AND column_name = 'approved_at'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='fin_invoice_record'
                  AND column_name IN ('voided_at','red_dashed_at')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='fin_accounting_period'
                  AND column_name = 'reopened_at'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='fin_reconciliation_batch'
                  AND column_name = 'resolved_at'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='crm_lead'
                  AND column_name IN ('first_followed_at','last_followed_at','converted_at','lost_at')
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='crm_service_appointment'
                  AND column_name IN ('appointed_at','arrived_at','cancelled_at')
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='crm_service_appointment'
                  AND column_name = 'appt_time'
                """, Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name='crm_care_task'
                  AND column_name = 'closed_at'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='sys_outbox_event' AND column_name IN ('event_type','biz_key','payload_json','status','retry_count','max_retries','next_retry_at','last_error')",
                Integer.class)).isEqualTo(8);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='plt_tenant' AND column_name IN ('logo_url','theme_color')",
                Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='sys_user' AND column_name = 'token_version'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='mst_customer' AND column_name IN ('mobile_hash','id_card_hash')",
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
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='plt_tenant' AND column_name IN ('contact_name','contact_mobile','plan_id','max_stores','max_users','expired_at','updated_at')",
                Integer.class)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='apr_instance' AND column_name IN ('updated_at','cancel_reason','cancelled_by')",
                Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name='apr_task' AND column_name = 'updated_at'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE()
                  AND table_name IN ('aft_part_purchase_order_item','aft_part_stocktake_item',
                                     'crm_processed_event','fin_payment_txn','sal_delivery_record',
                                     'sal_order_item','sys_permission','sys_user_role',
                                     'veh_purchase_order_item','veh_vehicle_unit')
                  AND column_name IN ('created_at','updated_at')
                """, Integer.class)).isEqualTo(20);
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
                .containsEntry("plan_id", 8102L).containsEntry("max_stores", 5).containsEntry("max_users", 100);
    }

    @Test
    void commonAndDemoBaselinesShareTheSameSchema() throws IOException {
        String commonSchema = resource("db/init/common/V1__init_schema.sql");
        String demoInit = resource("db/init/demo/V1__demo_init.sql");

        assertThat(ddlStatements(demoInit)).isEqualTo(ddlStatements(commonSchema));
        assertThat(commonSchema.toUpperCase(Locale.ROOT)).doesNotContain("INSERT INTO");
        assertThat(demoInit).contains("INSERT INTO plt_tenant");
        assertThat(demoInit).contains("INSERT INTO agt_oauth_client");
    }

    @Test
    void auditTimestampColumnsAreCompleteAndNotNullAcrossAllBusinessTables() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);
        assertThat(tables).hasSize(97).contains("shedlock");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT table_name, column_name, is_nullable, column_default, column_comment
                FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name IN ('created_at', 'updated_at')
                """);
        List<String> seen = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String table = (String) row.get("table_name");
            String column = (String) row.get("column_name");
            seen.add(table + "." + column);
            assertThat(row.get("is_nullable"))
                    .as("NOT NULL for %s.%s", table, column).isEqualTo("NO");
            assertChineseRemark("column " + table + "." + column, (String) row.get("column_comment"));
            assertThat(String.valueOf(row.get("column_default")))
                    .as("CURRENT_TIMESTAMP default for %s.%s", table, column)
                    .containsIgnoringCase("CURRENT_TIMESTAMP");
            assertThat(String.valueOf(row.get("column_comment")))
                    .as("Chinese comment for %s.%s", table, column)
                    .contains(column.equals("created_at") ? "创建时间" : "更新时间");
        }
        for (String table : tables) {
            if ("shedlock".equals(table)) {
                continue;
            }
            assertThat(seen).as("created_at/updated_at on %s", table)
                    .contains(table + ".created_at", table + ".updated_at");
        }
    }

    @Test
    void metaObjectHandlerFillsAuditTimestampsOnInsertAndUpdate() throws Exception {
        Supplier supplier = new Supplier();
        supplier.setId(900000001L);
        supplier.setTenantId(1001L);
        supplier.setSupplierCode("META-TEST-" + System.nanoTime());
        supplier.setSupplierName("时间戳自动填充测试供应商");
        supplier.setStatus("ACTIVE");
        supplierMapper.insert(supplier);
        try {
            assertThat(supplier.getCreatedAt()).isNotNull();
            assertThat(supplier.getUpdatedAt()).isEqualTo(supplier.getCreatedAt());
            Map<String, Object> inserted = jdbcTemplate.queryForMap(
                    "SELECT created_at, updated_at FROM mst_supplier WHERE id = ?", supplier.getId());
            assertThat(inserted.get("created_at")).isNotNull();
            assertThat(inserted.get("updated_at")).isNotNull();
            LocalDateTime createdAt = localDateTime(inserted.get("created_at"));
            LocalDateTime updatedAt = localDateTime(inserted.get("updated_at"));
            assertThat(updatedAt.isBefore(createdAt)).isFalse();

            Thread.sleep(20);
            TenantContext.set(new TenantContext.CurrentUser(1001L, 3001L, "admin-a", 1101L,
                    List.of("GROUP_ADMIN")));
            try {
                long draftId = 900000002L;
                String draftCode = "META-DB-TEST-" + System.nanoTime();
                LocalDateTime seedTime = LocalDateTime.now().minusHours(1).withNano(0);
                jdbcTemplate.update("""
                        INSERT INTO mst_supplier (id, tenant_id, supplier_code, supplier_name, status, created_at, updated_at)
                        VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?)
                        """, draftId, 1001L, draftCode, "数据库时间戳兜底测试供应商", seedTime, seedTime);
                jdbcTemplate.update("""
                        UPDATE mst_supplier SET supplier_name = ? WHERE id = ?
                        """, "数据库兜底更新后的供应商名称", draftId);
                Map<String, Object> dbUpdated = jdbcTemplate.queryForMap(
                        "SELECT created_at, updated_at FROM mst_supplier WHERE id = ?", draftId);
                LocalDateTime dbCreatedAt = localDateTime(dbUpdated.get("created_at"));
                LocalDateTime dbUpdatedAt = localDateTime(dbUpdated.get("updated_at"));
                assertThat(dbCreatedAt).isEqualTo(seedTime);
                assertThat(dbUpdatedAt.isBefore(dbCreatedAt)).isFalse();
                assertThat(dbUpdatedAt).isAfter(seedTime);

                Supplier loaded = supplierMapper.selectOne(new LambdaQueryWrapper<Supplier>()
                        .eq(Supplier::getId, supplier.getId()));
                assertThat(loaded.getUpdatedAt()).isEqualTo(loaded.getCreatedAt());
                LocalDateTime createdBeforeUpdate = loaded.getCreatedAt();
                LocalDateTime updatedBeforeUpdate = loaded.getUpdatedAt();
                Thread.sleep(20);
                loaded.setSupplierName("ORM 更新后的供应商名称");
                supplierMapper.updateById(loaded);
                Supplier updated = supplierMapper.selectById(supplier.getId());
                assertThat(updated.getCreatedAt()).isEqualTo(createdBeforeUpdate);
                assertThat(!updated.getUpdatedAt().isBefore(updated.getCreatedAt())).isTrue();
                assertThat(updated.getUpdatedAt().isAfter(updatedBeforeUpdate)).isTrue();
            } finally {
                TenantContext.clear();
                jdbcTemplate.update("DELETE FROM mst_supplier WHERE id = ?", 900000002L);
            }
        } finally {
            jdbcTemplate.update("DELETE FROM mst_supplier WHERE id = ?", supplier.getId());
        }
    }

    @Test
    void datetime3ColumnsKeepMillisecondsAndDatesBeyond2038() {
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name LIKE '%\\_at'
                  AND data_type <> 'datetime' AND column_name <> 'insurance_expire_at'
                """, Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForList("""
                SELECT table_name, column_name, datetime_precision FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name LIKE '%\\_at' AND column_name <> 'insurance_expire_at'
                  AND datetime_precision <> 3
                """)).isEmpty();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                  AND column_name LIKE '%\\_date'
                  AND data_type <> 'date'
                """, Integer.class)).isZero();

        long id = 900000100L;
        try {
            jdbcTemplate.update("""
                    INSERT INTO veh_purchase_order
                    (id, tenant_id, store_id, po_no, supplier_name, total_amount_cents, status,
                     approved_at, created_at, updated_at)
                    VALUES (?, 1001, 1101, ?, 'Beyond 2038 Supplier', 100, 'APPROVED',
                            '2045-01-01 00:00:00.123', '2045-01-01 00:00:00.123',
                            '2045-01-01 00:00:00.123')
                    """, id, "PO-2045-" + System.nanoTime());
            Map<String, Object> row = jdbcTemplate.queryForMap("""
                    SELECT approved_at, created_at, updated_at
                    FROM veh_purchase_order WHERE id = ?
                    """, id);
            assertThat(localDateTime(row.get("approved_at")))
                    .isEqualTo(LocalDateTime.of(2045, 1, 1, 0, 0, 0, 123_000_000));
            assertThat(localDateTime(row.get("created_at")).getNano())
                    .isEqualTo(123_000_000);
            assertThat(localDateTime(row.get("updated_at")).getNano())
                    .isEqualTo(123_000_000);
        } finally {
            jdbcTemplate.update("DELETE FROM veh_purchase_order WHERE id = ?", id);
        }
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

    @Test
    void v1BaselineIsCleanSingleFileWithAllTablesAndNoAlterStatements() throws IOException {
        String schema = resource("db/init/common/V1__init_schema.sql");
        String upper = schema.toUpperCase(Locale.ROOT);

        assertThat(schema).doesNotContain("ALTER TABLE");
        assertThat(upper).doesNotContain("AUTO_INCREMENT");
        assertThat(upper).doesNotContain("FOREIGN KEY");
        String[] tableBlocks = schema.split("(?m)^CREATE TABLE ");
        assertThat(tableBlocks).hasSize(98);
        String createdAtPrefix = "created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间";
        String updatedAtLine = "updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'";
        String extraJsonLine = "    extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）',";
        assertThat(upper).doesNotContain(" TIMESTAMP ");
        int auditedTables = 0;
        for (int i = 1; i < tableBlocks.length; i++) {
            String tableName = tableBlocks[i].substring(0, tableBlocks[i].indexOf(' '));
            if ("shedlock".equals(tableName)) {
                continue;
            }
            auditedTables++;
            String block = tableBlocks[i].substring(0, tableBlocks[i].indexOf(") COMMENT="));
            assertThat(block).as("audit columns on table block %d", i)
                    .contains(createdAtPrefix).contains(updatedAtLine);
            assertThat(block.split(java.util.regex.Pattern.quote(
                    "created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)"), -1))
                    .as("single created_at on table block %d", i).hasSize(2);
            assertThat(block.split(java.util.regex.Pattern.quote(updatedAtLine), -1))
                    .as("single updated_at on table block %d", i).hasSize(2);
            assertThat(block.split(java.util.regex.Pattern.quote(extraJsonLine), -1))
                    .as("single extra_json on table block %d", i).hasSize(2);
        }
        assertThat(auditedTables)
                .as("business tables with audit columns (shedlock exempt)")
                .isEqualTo(96);
    }

    @Test
    void demoSeedCoversEveryBusinessTableAndCoreStatuses() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                  AND table_name <> 'shedlock'
                ORDER BY table_name
                """, String.class);
        assertThat(tables).hasSize(96);
        List<String> empty = new ArrayList<>();
        for (String table : tables) {
            Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
            if (count == null || count == 0) {
                empty.add(table);
            }
        }
        assertThat(empty).as("demo seed must cover every business table").isEmpty();

        assertThat(distinctValues("sal_order", "status")).contains(
                "DRAFT", "PENDING_APPROVAL", "SIGNED", "DEPOSIT_PAID", "FULL_PAID",
                "DELIVERY_APPROVED", "DELIVERED", "REFUNDING", "CANCELLED");
        assertThat(distinctValues("veh_vehicle_unit", "status")).contains(
                "IN_TRANSIT", "IN_STOCK", "TRANSFER_LOCKED", "SALES_LOCKED", "PDI_PASSED", "DELIVERED");
        assertThat(distinctValues("veh_vehicle_unit", "damage_status")).contains(
                "NONE", "DAMAGED_LOCKED", "REPAIRED");
        assertThat(distinctValues("veh_vehicle_unit", "pdi_status")).contains("PENDING", "PASSED", "FAILED");
        assertThat(distinctValues("veh_vehicle_unit", "cert_status")).contains(
                "NOT_ARRIVED", "IN_STORE", "PLEDGED", "REDEEMED", "HANDED_OVER");
        assertThat(distinctValues("aft_work_order", "status")).contains(
                "RECEPTION", "ESTIMATED", "DISPATCHED", "IN_REPAIR", "QC_PASSED", "SETTLED",
                "CLOSED", "CANCELLED");
        assertThat(distinctValues("aft_part_purchase_order", "status")).contains(
                "DRAFT", "PENDING_APPROVAL", "APPROVED", "PARTIAL_RECEIVED", "COMPLETED", "CANCELLED");
        assertThat(distinctValues("veh_purchase_order", "status")).contains(
                "DRAFT", "PENDING_APPROVAL", "APPROVED", "PARTIAL_RECEIVED", "COMPLETED", "CANCELLED");
        assertThat(distinctValues("veh_transfer_order", "status")).contains(
                "DRAFT", "PENDING_APPROVAL", "APPROVED", "SHIPPED", "RECEIVED", "CANCELLED");
        assertThat(distinctValues("aft_part_transfer_order", "status")).contains(
                "DRAFT", "APPROVED", "SHIPPED", "RECEIVED", "CANCELLED");
        assertThat(distinctValues("aft_part_stocktake_order", "status")).contains(
                "IN_PROGRESS", "PENDING_APPROVAL", "COMPLETED", "CANCELLED");
        assertThat(distinctValues("veh_stocktake_order", "status")).contains(
                "IN_PROGRESS", "COMPLETED", "CANCELLED");
        assertThat(distinctValues("fin_payment_order", "status")).contains(
                "INIT", "PAYING", "PENDING_CASHIER_CONFIRM", "SUCCESS", "REJECTED", "FAILED", "CLOSED");
        assertThat(distinctValues("fin_payable", "status")).contains(
                "UNPAID", "PARTIAL_PAID", "PAID", "CLOSED");
        assertThat(distinctValues("fin_refund_order", "status")).contains(
                "PENDING_APPROVAL", "APPROVED", "PROCESSING", "SUCCESS", "FAILED", "REJECTED");
        assertThat(distinctValues("fin_invoice_record", "status")).contains("ISSUED", "VOIDED", "RED_DASHED");
        assertThat(distinctValues("fin_reconciliation_batch", "status")).contains(
                "MATCHED", "HAS_DIFF", "RESOLVED");
        assertThat(distinctValues("fin_reconciliation_diff", "handle_status")).contains(
                "OPEN", "RESOLVED", "CLOSED");
        assertThat(distinctValues("apr_instance", "status")).contains(
                "PENDING", "APPROVED", "REJECTED", "CANCELLED");
        assertThat(distinctValues("apr_task", "action")).contains("PENDING", "APPROVE", "REJECT", "TRANSFER");
        assertThat(distinctValues("crm_touch_log", "send_status")).contains(
                "QUEUED", "SENT", "DELIVERED", "FAILED", "BLOCKED_DND", "BLOCKED_FREQ");
        assertThat(distinctValues("crm_care_task", "status")).contains(
                "PENDING", "CONTACTED", "APPOINTED", "COMPLETED", "CLOSED", "SKIPPED");
        assertThat(distinctValues("crm_service_appointment", "status")).contains(
                "CONFIRMED", "ARRIVED", "CANCELLED", "NO_SHOW");
        assertThat(distinctValues("sys_outbox_event", "status")).contains(
                "PENDING", "PROCESSING", "SENT", "DEAD_LETTER");
        assertThat(distinctValues("sys_audit_log", "category")).contains(
                "WRITE", "SENSITIVE_READ", "AUTH", "APPROVAL");
        assertThat(distinctValues("plt_support_grant", "status")).contains("ACTIVE", "REVOKED", "EXPIRED");
        assertThat(distinctValues("hr_attendance_daily", "attendance_status")).contains(
                "NORMAL", "LATE", "EARLY_LEAVE", "MISSING_CARD", "ABSENT", "LEAVE",
                "BUSINESS_TRIP", "REST");
        assertThat(distinctValues("hr_perf_review", "status")).contains(
                "DRAFT", "SELF_EVAL", "MANAGER_EVAL", "PENDING_APPROVAL", "CONFIRMED");
        assertThat(distinctValues("ai_assistant_message", "fallback_mode")).contains(
                "LLM", "OFFLINE_SEARCH", "LLM_ERROR");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT period_month) FROM fin_accounting_period WHERE tenant_id = 1001 AND period_month LIKE '2026-%'",
                Integer.class)).isEqualTo(12);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT accounting_period) FROM ana_monthly_finance_summary WHERE tenant_id = 1001",
                Integer.class)).isEqualTo(12);
    }

    private List<String> distinctValues(String table, String column) {
        return jdbcTemplate.queryForList(
                "SELECT DISTINCT " + column + " FROM " + table + " WHERE " + column + " IS NOT NULL", String.class);
    }

    private List<String> ddlStatements(String sql) {
        List<String> statements = new ArrayList<>();
        Matcher matcher = CREATE_DDL.matcher(sql);
        while (matcher.find()) {
            statements.add(matcher.group().trim());
        }
        return statements;
    }

    private LocalDateTime localDateTime(Object value) {
        if (value instanceof LocalDateTime localDateTime) {
            return localDateTime;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        throw new IllegalArgumentException("Unsupported datetime value: " + value);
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
