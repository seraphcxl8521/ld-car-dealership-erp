package com.ld.cardealer.infra.tenant;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class DataTableRegistry {

    private static final Map<String, DataTableCategory> TABLES = new LinkedHashMap<>();
    private static final Set<String> TENANT_SHARED_TABLES = Set.of(
            "plt_tenant", "plt_tenant_plan", "plt_support_grant",
            "plt_platform_user", "plt_support_session", "plt_audit_log",
            "sys_store", "sys_role", "sys_permission", "sys_user", "sys_user_role",
            "sys_audit_log", "mst_brand", "mst_vehicle_spu", "mst_vehicle_sku",
            "mst_part_spu", "mst_part_sku", "mst_customer", "mst_customer_vehicle",
            "mst_file_object", "mst_supplier", "sys_store_brand", "ext_esign_contract",
            "apr_rule", "sys_outbox_event", "crm_channel", "crm_processed_event",
            "hr_ext_sync_config", "ai_assistant_session", "ai_assistant_message",
            "agt_oauth_client", "agt_oauth_grant"
    );
    private static final Set<String> STORE_SINGLE_TABLES = Set.of(
            "veh_vehicle_unit", "veh_vehicle_txn", "veh_purchase_order",
            "veh_stocktake_order",
            "sal_order", "sal_order_item", "sal_delivery_record",
            "fin_receivable", "fin_payment_order", "fin_payment_txn",
            "fin_refund_order", "fin_invoice_record", "fin_vehicle_cost_item", "fin_accounting_period",
            "fin_payable", "fin_reconciliation_batch", "mst_store_sku_price",
            "apr_instance", "apr_task",
            "mst_warehouse",
            "aft_reception", "aft_work_order", "aft_work_order_labor", "aft_work_order_part",
            "aft_work_order_reversal",
            "aft_part_stock", "aft_part_stock_batch", "aft_part_stock_txn",
            "aft_part_stocktake_order", "aft_part_stocktake_item",
            "crm_lead", "crm_lead_follow_up", "crm_care_task", "crm_touch_log",
            "crm_service_appointment",
            "ana_daily_sales_summary", "ana_daily_inventory_snapshot",
            "ana_monthly_finance_summary", "ana_daily_aftersales_summary",
            "ana_daily_crm_funnel_summary",
            "hr_employee", "hr_ext_sync_log", "hr_attendance_daily",
            "hr_attendance_period_lock", "hr_perf_review", "hr_perf_review_item"
    );
    private static final Set<String> STORE_ITEM_INHERITED_TABLES = Set.of(
            "veh_purchase_order_item", "aft_part_purchase_order_item", "veh_transfer_order_item",
            "veh_stocktake_order_item", "fin_reconciliation_diff",
            "aft_part_transfer_order_item", "aft_part_purchase_receipt_item",
            "aft_part_purchase_return_item"
    );
    private static final Set<String> COLLABORATIVE_TABLES = Set.of(
            "veh_transfer_order", "aft_part_transfer_order", "aft_part_purchase_order",
            "aft_part_purchase_receipt", "aft_part_purchase_return",
            "crm_campaign", "crm_care_rule",
            "hr_department", "hr_perf_plan", "hr_perf_plan_item"
    );

    static {
        TENANT_SHARED_TABLES.forEach(table -> TABLES.put(table, table.startsWith("plt_")
                ? DataTableCategory.PLATFORM : DataTableCategory.TENANT_SHARED));
        TABLES.put("shedlock", DataTableCategory.PLATFORM);
        STORE_SINGLE_TABLES.stream()
                .filter(table -> !STORE_ITEM_INHERITED_TABLES.contains(table))
                .forEach(table -> TABLES.put(table, DataTableCategory.STORE_SINGLE));
        STORE_ITEM_INHERITED_TABLES.forEach(table -> TABLES.put(table, DataTableCategory.STORE_ITEM_INHERITED));
        COLLABORATIVE_TABLES.forEach(table -> TABLES.put(table, DataTableCategory.STORE_COLLABORATIVE));
    }

    private DataTableRegistry() {
    }

    public static Map<String, DataTableCategory> tables() {
        return Collections.unmodifiableMap(TABLES);
    }

    public static DataTableCategory categoryOf(String tableName) {
        if (tableName == null) {
            return null;
        }
        return TABLES.get(tableName.toLowerCase(Locale.ROOT));
    }

}
