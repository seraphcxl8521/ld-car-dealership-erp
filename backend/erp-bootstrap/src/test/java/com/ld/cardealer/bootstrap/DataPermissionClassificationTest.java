package com.ld.cardealer.bootstrap;

import com.ld.cardealer.infra.tenant.DataTableCategory;
import com.ld.cardealer.infra.tenant.DataTableRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@SpringBootTest
@ActiveProfiles("demo")
class DataPermissionClassificationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void everyBusinessTableIsClassified() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);
        List<String> unclassified = new ArrayList<>();
        for (String table : tables) {
            DataTableCategory category = DataTableRegistry.categoryOf(table);
            if (category == null) {
                unclassified.add(table);
            }
        }
        assertThat(unclassified).isEmpty();
        assertThat(tables).hasSize(97);
        assertThat(DataTableRegistry.categoryOf("veh_vehicle_unit"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("mst_customer"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("veh_purchase_order_item"))
                .isEqualTo(DataTableCategory.STORE_ITEM_INHERITED);
        assertThat(DataTableRegistry.categoryOf("veh_transfer_order"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("mst_warehouse"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("aft_work_order"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("aft_part_transfer_order"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("aft_part_transfer_order_item"))
                .isEqualTo(DataTableCategory.STORE_ITEM_INHERITED);
        assertThat(DataTableRegistry.categoryOf("aft_work_order_reversal"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("aft_part_purchase_order_item"))
                .isEqualTo(DataTableCategory.STORE_ITEM_INHERITED);
        assertThat(DataTableRegistry.categoryOf("mst_supplier"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("fin_payable"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("aft_part_purchase_receipt"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("aft_part_purchase_return"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("aft_part_purchase_receipt_item"))
                .isEqualTo(DataTableCategory.STORE_ITEM_INHERITED);
        assertThat(DataTableRegistry.categoryOf("aft_part_purchase_return_item"))
                .isEqualTo(DataTableCategory.STORE_ITEM_INHERITED);
        assertThat(DataTableRegistry.categoryOf("plt_tenant_plan"))
                .isEqualTo(DataTableCategory.PLATFORM);
        assertThat(DataTableRegistry.categoryOf("plt_platform_user"))
                .isEqualTo(DataTableCategory.PLATFORM);
        assertThat(DataTableRegistry.categoryOf("plt_support_grant"))
                .isEqualTo(DataTableCategory.PLATFORM);
        assertThat(DataTableRegistry.categoryOf("plt_audit_log"))
                .isEqualTo(DataTableCategory.PLATFORM);
        assertThat(DataTableRegistry.categoryOf("sys_outbox_event"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("crm_channel"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("crm_processed_event"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("crm_campaign"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("crm_care_rule"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("crm_lead"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("crm_lead_follow_up"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("crm_care_task"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("crm_touch_log"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("crm_service_appointment"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("veh_stocktake_order"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("veh_stocktake_order_item"))
                .isEqualTo(DataTableCategory.STORE_ITEM_INHERITED);
        assertThat(DataTableRegistry.categoryOf("fin_refund_order"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("fin_reconciliation_batch"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("fin_reconciliation_diff"))
                .isEqualTo(DataTableCategory.STORE_ITEM_INHERITED);
        assertThat(DataTableRegistry.categoryOf("mst_store_sku_price"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("ana_daily_sales_summary"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("ana_daily_inventory_snapshot"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("ana_monthly_finance_summary"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("ana_daily_aftersales_summary"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("ana_daily_crm_funnel_summary"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("hr_department"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("hr_employee"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("hr_ext_sync_config"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("hr_ext_sync_log"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("hr_attendance_daily"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("hr_attendance_period_lock"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("hr_perf_plan"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("hr_perf_plan_item"))
                .isEqualTo(DataTableCategory.STORE_COLLABORATIVE);
        assertThat(DataTableRegistry.categoryOf("hr_perf_review"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("hr_perf_review_item"))
                .isEqualTo(DataTableCategory.STORE_SINGLE);
        assertThat(DataTableRegistry.categoryOf("ai_assistant_session"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("ai_assistant_message"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("agt_oauth_client"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
        assertThat(DataTableRegistry.categoryOf("agt_oauth_grant"))
                .isEqualTo(DataTableCategory.TENANT_SHARED);
    }
}
