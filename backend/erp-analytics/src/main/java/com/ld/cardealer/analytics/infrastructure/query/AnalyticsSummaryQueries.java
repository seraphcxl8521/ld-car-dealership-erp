package com.ld.cardealer.analytics.infrastructure.query;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Component
public class AnalyticsSummaryQueries {

    private final AnalyticsQueryExecutor query;

    public AnalyticsSummaryQueries(AnalyticsQueryExecutor query) {
        this.query = query;
    }

    public List<Long> activeTenantIds() {
        return query.query("SELECT id FROM plt_tenant WHERE status = 'ACTIVE' ORDER BY id", Long.class);
    }

    public List<Map<String, Object>> latestDeliveryForVehicle(long tenantId, long vehicleUnitId) {
        return query.query("""
                SELECT d.store_id, d.accounting_period, d.delivered_at
                FROM sal_delivery_record d
                WHERE d.tenant_id = ? AND d.vehicle_unit_id = ?
                ORDER BY d.delivered_at DESC, d.id DESC
                LIMIT 1
                """, tenantId, vehicleUnitId);
    }

    public List<Map<String, Object>> inventoryUnits(long tenantId, long storeId, LocalDate snapshotDate) {
        return query.query("""
                SELECT b.id AS brand_id, spu.id AS spu_id, u.status, u.damage_status, u.cert_status,
                       u.purchase_price_cents, u.inbound_at
                FROM veh_vehicle_unit u
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = u.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = u.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = u.tenant_id
                WHERE u.tenant_id = ? AND u.store_id = ? AND u.status <> 'DELIVERED'
                  AND (u.delivered_at IS NULL OR u.delivered_at >= ?)
                """, tenantId, storeId, snapshotDate.plusDays(1).atStartOfDay());
    }

    public List<Map<String, Object>> monthlyDeliveries(long tenantId, long storeId, String period,
                                                       LocalDateTime periodStart, LocalDateTime periodEnd) {
        return query.query("""
                SELECT b.id AS brand_id, d.id AS delivery_id, d.vehicle_unit_id, d.vin,
                       s.vehicle_sale_price_cents,
                       (SELECT COALESCE(SUM(CASE WHEN i.is_gift = FALSE THEN i.amount_cents ELSE 0 END), 0)
                          FROM sal_order_item i WHERE i.order_id = s.id AND i.tenant_id = d.tenant_id
                            AND i.item_type <> 'VEHICLE') AS derivative_cents,
                       (SELECT COALESCE(SUM(CASE WHEN c.direction = 'DEDUCT' THEN -c.amount_cents ELSE c.amount_cents END), 0)
                          FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id
                           AND c.accounting_period <= d.accounting_period) AS snapshot_cost_cents,
                       (SELECT COALESCE(SUM(CASE WHEN c.direction = 'DEDUCT' THEN -c.amount_cents ELSE c.amount_cents END), 0)
                          FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id) AS dynamic_cost_cents,
                       (SELECT COALESCE(SUM(c.amount_cents), 0)
                          FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id
                           AND c.cost_type = 'OEM_REBATE' AND c.direction = 'DEDUCT') AS rebate_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.store_id = ?
                  AND (d.accounting_period = ? OR (d.accounting_period IS NULL AND d.delivered_at >= ? AND d.delivered_at < ?))
                ORDER BY d.id
                """, tenantId, storeId, period, periodStart, periodEnd);
    }

    public Long transferReceipts(long tenantId, long storeId, String period) {
        return query.queryLong("""
                SELECT COALESCE(SUM(amount_cents), 0) FROM fin_payment_txn
                WHERE tenant_id = ? AND store_id = ? AND direction = 'IN' AND accounting_period = ?
                """, tenantId, storeId, period);
    }

    public List<Map<String, Object>> transferReceivables(long tenantId, long storeId, String period,
                                                         LocalDateTime periodStart, LocalDateTime periodEnd) {
        return query.query("""
                SELECT id, receivable_cents, received_cents, status
                FROM fin_receivable
                WHERE tenant_id = ? AND store_id = ? AND biz_type = 'TRANSFER'
                  AND created_at >= ? AND created_at < ?
                """, tenantId, storeId, periodStart, periodEnd);
    }

    public List<Map<String, Object>> dailyWorkOrders(long tenantId, long storeId,
                                                     LocalDateTime from, LocalDateTime to) {
        return query.query("""
                SELECT wo.id, wo.repair_type, wo.orig_wo_id, wo.labor_total_cents, wo.part_total_cents,
                       wo.receivable_total_cents,
                       COALESCE((SELECT SUM(p.fifo_cost_total_cents) FROM aft_work_order_part p
                                  WHERE p.tenant_id = wo.tenant_id AND p.wo_id = wo.id), 0) AS fifo_cost_cents,
                       COALESCE((SELECT SUM(r.refund_cents) FROM aft_work_order_reversal r
                                  WHERE r.tenant_id = wo.tenant_id AND r.wo_id = wo.id
                                    AND r.status = 'COMPLETED'), 0) AS reversal_refund_cents,
                       COALESCE((SELECT SUM(r.supplement_cents) FROM aft_work_order_reversal r
                                  WHERE r.tenant_id = wo.tenant_id AND r.wo_id = wo.id
                                    AND r.status = 'COMPLETED'), 0) AS reversal_supplement_cents
                FROM aft_work_order wo
                WHERE wo.tenant_id = ? AND wo.store_id = ? AND wo.status IN ('SETTLED', 'CLOSED')
                  AND COALESCE(wo.closed_at, wo.settled_at) >= ? AND COALESCE(wo.closed_at, wo.settled_at) < ?
                """, tenantId, storeId, from, to);
    }

    public List<Map<String, Object>> dailyReversals(long tenantId, long storeId,
                                                    LocalDateTime from, LocalDateTime to) {
        return query.query("""
                SELECT r.repair_type, rv.refund_cents, rv.supplement_cents
                FROM aft_work_order_reversal rv
                JOIN aft_work_order r ON r.id = rv.wo_id AND r.tenant_id = rv.tenant_id
                WHERE rv.tenant_id = ? AND rv.store_id = ? AND rv.status = 'COMPLETED'
                  AND COALESCE(rv.completed_at, rv.created_at) >= ?
                  AND COALESCE(rv.completed_at, rv.created_at) < ?
                """, tenantId, storeId, from, to);
    }

    public List<Map<String, Object>> dailyOutboundByRepairType(long tenantId, long storeId,
                                                               LocalDateTime from, LocalDateTime to) {
        return query.query("""
                SELECT wo.repair_type, t.total_cost_cents
                FROM aft_part_stock_txn t
                LEFT JOIN aft_work_order wo ON wo.id = t.biz_id AND wo.tenant_id = t.tenant_id
                WHERE t.tenant_id = ? AND t.store_id = ? AND t.txn_type = 'WO_ISSUE'
                  AND t.created_at >= ? AND t.created_at < ?
                """, tenantId, storeId, from, to);
    }

    public List<Map<String, Object>> dailyCrmLeads(long tenantId, long storeId,
                                                   LocalDateTime from, LocalDateTime to) {
        return query.query("""
                SELECT COALESCE(c.parent_id, l.channel_id) AS channel_id, COALESCE(l.campaign_id, 0) AS campaign_id,
                       l.status, COUNT(*) AS cnt
                FROM crm_lead l
                LEFT JOIN crm_channel c ON c.id = l.channel_id AND c.tenant_id = l.tenant_id
                WHERE l.tenant_id = ? AND l.store_id = ? AND l.created_at >= ? AND l.created_at < ?
                GROUP BY COALESCE(c.parent_id, l.channel_id), COALESCE(l.campaign_id, 0), l.status
                """, tenantId, storeId, from, to);
    }

    public List<Map<String, Object>> dailyCrmCampaigns(long tenantId, LocalDateTime to, LocalDateTime from) {
        return query.query("""
                SELECT COALESCE(c.parent_id, cp.channel_id) AS channel_id, cp.id AS campaign_id,
                       cp.store_id, cp.channel_id AS raw_channel_id, cp.actual_cost_cents
                FROM crm_campaign cp
                LEFT JOIN crm_channel c ON c.id = cp.channel_id AND c.tenant_id = cp.tenant_id
                WHERE cp.tenant_id = ? AND cp.actual_cost_cents > 0
                  AND (cp.start_at IS NULL OR cp.start_at < ?)
                  AND (cp.end_at IS NULL OR cp.end_at >= ?)
                """, tenantId, to, from);
    }

    public List<Map<String, Object>> dailyCrmDeals(long tenantId, long storeId,
                                                   LocalDateTime from, LocalDateTime to) {
        return query.query("""
                SELECT COALESCE(c.parent_id, l.channel_id) AS channel_id, COALESCE(l.campaign_id, 0) AS campaign_id,
                       d.accounting_period, d.vehicle_unit_id, s.vehicle_sale_price_cents,
                       COALESCE((SELECT SUM(i.amount_cents) FROM sal_order_item i
                                  WHERE i.order_id = s.id AND i.tenant_id = s.tenant_id AND i.is_gift = FALSE
                                    AND i.item_type <> 'VEHICLE'), 0) AS derivative_cents
                FROM crm_lead l
                JOIN sal_delivery_record d ON d.order_id = l.converted_order_id AND d.tenant_id = l.tenant_id
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                LEFT JOIN crm_channel c ON c.id = l.channel_id AND c.tenant_id = l.tenant_id
                WHERE l.tenant_id = ? AND l.store_id = ? AND l.status = 'ORDERED'
                  AND d.delivered_at >= ? AND d.delivered_at < ?
                """, tenantId, storeId, from, to);
    }

    public Long snapshotCost(long tenantId, long vehicleUnitId, String period) {
        return query.queryLong("""
                SELECT COALESCE(SUM(CASE WHEN direction = 'DEDUCT' THEN -amount_cents ELSE amount_cents END), 0)
                FROM fin_vehicle_cost_item
                WHERE tenant_id = ? AND vehicle_unit_id = ? AND accounting_period <= ?
                """, tenantId, vehicleUnitId, period);
    }

    public List<Map<String, Object>> dailyCrmCareTasks(long tenantId, long storeId, LocalDate statDate) {
        return query.query("""
                SELECT COALESCE(c.parent_id, l.channel_id, 0) AS channel_id,
                       COALESCE(l.campaign_id, 0) AS campaign_id,
                       t.status, t.appointment_id, a.status AS appointment_status
                FROM crm_care_task t
                LEFT JOIN crm_service_appointment a ON a.id = t.appointment_id AND a.tenant_id = t.tenant_id
                LEFT JOIN crm_lead l ON l.customer_id = t.customer_id AND l.store_id = t.store_id
                                    AND l.tenant_id = t.tenant_id
                LEFT JOIN crm_channel c ON c.id = l.channel_id AND c.tenant_id = l.tenant_id
                WHERE t.tenant_id = ? AND t.store_id = ? AND t.due_date >= ? AND t.due_date <= ?
                """, tenantId, storeId, statDate, statDate);
    }

    public Map<String, Object> monthlyCash(long tenantId, long storeId, String period) {
        return query.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN direction = 'IN' THEN amount_cents ELSE 0 END), 0) AS received_cents,
                       COALESCE(SUM(CASE WHEN direction = 'OUT' THEN amount_cents ELSE 0 END), 0) AS paid_cents
                FROM fin_payment_txn
                WHERE tenant_id = ? AND store_id = ? AND accounting_period = ?
                """, tenantId, storeId, period);
    }

    public Map<String, Object> monthlyRefunds(long tenantId, long storeId, String period) {
        return query.queryForMap("""
                SELECT COALESCE(SUM(refund_cents), 0) AS refund_cents,
                       COALESCE(SUM(penalty_cents), 0) AS penalty_cents
                FROM fin_refund_order
                WHERE tenant_id = ? AND store_id = ? AND status = 'SUCCESS' AND accounting_period = ?
                  AND biz_type = 'VEHICLE_SALES'
                """, tenantId, storeId, period);
    }

    public Map<String, Object> monthlyInvoices(long tenantId, long storeId, String period) {
        return query.queryForMap("""
                SELECT COUNT(DISTINCT biz_id) AS invoice_count, COALESCE(SUM(amount_cents), 0) AS invoice_amount_cents
                FROM fin_invoice_record
                WHERE tenant_id = ? AND store_id = ? AND status = 'ISSUED'
                  AND invoice_type = 'MOTOR_VEHICLE_UNIFIED' AND accounting_period = ?
                """, tenantId, storeId, period);
    }

    public List<Map<String, Object>> dailyOrderSales(long tenantId, long storeId,
                                                     LocalDateTime from, LocalDateTime to) {
        return query.query("""
                SELECT COALESCE(b.id, 0) AS brand_id, COALESCE(spu.id, 0) AS spu_id,
                       COUNT(*) AS order_count, COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS order_amount
                FROM sal_order s
                LEFT JOIN veh_vehicle_unit u ON u.id = s.vehicle_unit_id AND u.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = COALESCE(u.vehicle_sku_id, s.vehicle_sku_id) AND sku.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = s.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.store_id = ? AND s.created_at >= ? AND s.created_at < ?
                  AND s.status <> 'DRAFT'
                GROUP BY COALESCE(b.id, 0), COALESCE(spu.id, 0)
                """, tenantId, storeId, from, to);
    }

    public Long signedContracts(long tenantId, long storeId, LocalDateTime from, LocalDateTime to) {
        return query.queryLong("""
                SELECT COUNT(*) FROM ext_esign_contract c
                WHERE c.tenant_id = ? AND c.store_id = ? AND c.biz_type = 'VEHICLE_SALES'
                  AND c.sign_status = 'SIGNED' AND c.signed_at >= ? AND c.signed_at < ?
                """, tenantId, storeId, from, to);
    }

    public List<Map<String, Object>> dailyDeliverySales(long tenantId, long storeId,
                                                        LocalDateTime from, LocalDateTime to) {
        return query.query("""
                SELECT COALESCE(b.id, 0) AS brand_id, COALESCE(spu.id, 0) AS spu_id,
                       COUNT(*) AS delivery_count,
                       COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS vehicle_revenue_cents,
                       COALESCE(SUM(COALESCE(o.derivative_revenue_cents, 0)), 0) AS derivative_revenue_cents,
                       SUM(CASE WHEN s.payment_method = 'FINANCE' THEN 1 ELSE 0 END) AS finance_count,
                       COALESCE(SUM(CASE WHEN s.created_at IS NOT NULL
                                         THEN TIMESTAMPDIFF(DAY, s.created_at, d.delivered_at) ELSE 0 END), 0) AS cycle_days_sum
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                LEFT JOIN (
                    SELECT order_id, SUM(CASE WHEN is_gift = FALSE THEN amount_cents ELSE 0 END) AS derivative_revenue_cents
                    FROM sal_order_item WHERE tenant_id = ? AND item_type <> 'VEHICLE' GROUP BY order_id
                ) o ON o.order_id = s.id
                LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.store_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                GROUP BY COALESCE(b.id, 0), COALESCE(spu.id, 0)
                """, tenantId, tenantId, storeId, from, to);
    }

    public Long refundedOrders(long tenantId, long storeId, LocalDateTime from, LocalDateTime to) {
        return query.queryLong("""
                SELECT COUNT(*) FROM sal_order
                WHERE tenant_id = ? AND store_id = ? AND status = 'CANCELLED'
                  AND delivered_at IS NULL AND created_at >= ? AND created_at < ?
                """, tenantId, storeId, from, to);
    }
}
