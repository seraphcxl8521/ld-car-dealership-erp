package com.ld.cardealer.analytics.infrastructure.query;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class FinanceAnalyticsQueries {

    private final AnalyticsQueryExecutor query;

    public FinanceAnalyticsQueries(AnalyticsQueryExecutor query) {
        this.query = query;
    }

    public List<Map<String, Object>> marginVehicles(long tenantId, LocalDateTime start, LocalDateTime end,
                                                    SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT d.id AS delivery_id, d.order_id, d.store_id, st.store_name, d.vehicle_unit_id,
                       d.vin, d.delivered_at, d.accounting_period, d.delivery_approval_id,
                       d.certificate_handed_over, s.order_no, s.vehicle_sale_price_cents,
                       s.customer_id, s.sales_consultant_id,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name,
                       (SELECT COALESCE(SUM(i.amount_cents), 0) FROM sal_order_item i
                         WHERE i.order_id = s.id AND i.tenant_id = d.tenant_id
                           AND i.is_gift = FALSE AND i.item_type <> 'VEHICLE') AS derivative_cents,
                       (SELECT COALESCE(SUM(CASE WHEN c.direction = 'DEDUCT' THEN -c.amount_cents ELSE c.amount_cents END), 0)
                          FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id
                           AND c.accounting_period <= d.accounting_period) AS snapshot_cost_cents,
                       (SELECT COALESCE(SUM(CASE WHEN c.direction = 'DEDUCT' THEN -c.amount_cents ELSE c.amount_cents END), 0)
                          FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id) AS dynamic_cost_cents,
                       (SELECT COALESCE(SUM(c.amount_cents), 0) FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id
                           AND c.cost_type = 'OEM_REBATE' AND c.direction = 'DEDUCT') AS rebate_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                JOIN sys_store st ON st.id = d.store_id AND st.tenant_id = d.tenant_id
                LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?""");
        sql.append(storeFilter.clause()).append("""
                ORDER BY d.delivered_at DESC, d.id DESC
                """);
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> costItems(long tenantId, long vehicleUnitId) {
        return query.query("""
                SELECT id, cost_type, direction, amount_cents, accounting_period, biz_type, biz_id, remark, biz_occurred_at
                FROM fin_vehicle_cost_item
                WHERE tenant_id = ? AND vehicle_unit_id = ?
                ORDER BY accounting_period, id
                """, tenantId, vehicleUnitId);
    }

    public List<Map<String, Object>> paymentTxns(long tenantId, LocalDateTime start, LocalDateTime end,
                                                 SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT t.direction, t.pay_channel, COALESCE(SUM(t.amount_cents), 0) AS amount_cents, COUNT(*) AS cnt
                FROM fin_payment_txn t
                WHERE t.tenant_id = ? AND t.occurred_at >= ? AND t.occurred_at < ?""");
        sql.append(storeFilter.clause());
        sql.append("""
                GROUP BY t.direction, t.pay_channel
                """);
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public Map<String, Object> pendingPaymentSummary(long tenantId, LocalDateTime start, LocalDateTime end,
                                                     SqlCondition pendingFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) AS cnt, COALESCE(SUM(po.amount_cents), 0) AS amount_cents
                FROM fin_payment_order po
                WHERE po.tenant_id = ? AND po.status = 'PENDING_CASHIER_CONFIRM'
                  AND po.created_at >= ? AND po.created_at < ?""");
        sql.append(pendingFilter.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(pendingFilter.args());
        return query.queryForMap(sql.toString(), args);
    }

    public List<Map<String, Object>> pendingPaymentReviews(long tenantId, LocalDateTime start, LocalDateTime end,
                                                           SqlCondition pendingFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT po.id, po.pay_order_no, po.store_id, po.ar_id, po.biz_type, po.biz_id,
                       po.pay_channel, po.amount_cents, po.status, po.voucher_note, po.created_at
                FROM fin_payment_order po
                WHERE po.tenant_id = ? AND po.status = 'PENDING_CASHIER_CONFIRM'
                  AND po.created_at >= ? AND po.created_at < ?""");
        sql.append(pendingFilter.clause()).append(" ORDER BY po.created_at ASC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(pendingFilter.args());
        return query.query(sql.toString(), args);
    }

    public Map<String, Object> refundSummary(long tenantId, LocalDateTime start, LocalDateTime end,
                                             SqlCondition refundFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) AS cnt, COALESCE(SUM(r.refund_cents), 0) AS refund_cents,
                       COALESCE(SUM(r.penalty_cents), 0) AS penalty_cents
                FROM fin_refund_order r
                WHERE r.tenant_id = ? AND r.status = 'SUCCESS'
                  AND COALESCE(r.refunded_at, r.created_at) >= ? AND COALESCE(r.refunded_at, r.created_at) < ?""");
        sql.append(refundFilter.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(refundFilter.args());
        return query.queryForMap(sql.toString(), args);
    }

    public List<Map<String, Object>> refunds(long tenantId, LocalDateTime start, LocalDateTime end,
                                             SqlCondition refundFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.refund_no, r.store_id, r.biz_type, r.biz_id, r.refund_cents,
                       r.penalty_cents, r.penalty_cents > 0 AS has_penalty, r.status, r.refunded_at,
                       r.created_at, r.accounting_period
                FROM fin_refund_order r
                WHERE r.tenant_id = ? AND r.status = 'SUCCESS'
                  AND COALESCE(r.refunded_at, r.created_at) >= ? AND COALESCE(r.refunded_at, r.created_at) < ?""");
        sql.append(refundFilter.clause()).append(" ORDER BY r.created_at DESC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(refundFilter.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> receivables(long tenantId, LocalDateTime start, LocalDateTime end,
                                                 SqlCondition storeFilter, boolean consolidated) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.store_id, r.ar_no, r.biz_type, r.biz_id, r.payer_name,
                       r.fee_category, r.receivable_cents, r.received_cents, r.status, r.created_at,
                       (r.receivable_cents - r.received_cents) AS outstanding_cents
                FROM fin_receivable r
                WHERE r.tenant_id = ? AND r.status IN ('UNPAID', 'PARTIAL_PAID')
                  AND r.created_at >= ? AND r.created_at < ?""");
        sql.append(storeFilter.clause());
        if (consolidated) {
            sql.append(" AND r.biz_type <> 'TRANSFER'");
        }
        sql.append(" ORDER BY r.created_at ASC, r.id ASC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> specialDeliveries(long tenantId, LocalDateTime start, LocalDateTime end,
                                                       SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT d.id AS delivery_id, d.order_id, d.store_id, d.vin, d.vehicle_unit_id,
                       d.delivered_at, d.accounting_period, d.delivery_approval_id,
                       d.certificate_handed_over, s.order_no, s.customer_id,
                       s.sales_consultant_id, s.vehicle_sale_price_cents,
                       (SELECT COALESCE(SUM(CASE WHEN r.status IN ('UNPAID','PARTIAL_PAID')
                                                 THEN r.receivable_cents - r.received_cents ELSE 0 END), 0)
                          FROM fin_receivable r
                         WHERE r.tenant_id = d.tenant_id AND r.biz_type = 'VEHICLE_SALES' AND r.biz_id = d.order_id) AS outstanding_cents,
                       (SELECT COALESCE(SUM(CASE WHEN r.status IN ('UNPAID','PARTIAL_PAID')
                                                 THEN r.receivable_cents - r.received_cents ELSE 0 END), 0)
                          FROM fin_receivable r
                         WHERE r.tenant_id = d.tenant_id AND r.biz_type = 'VEHICLE_SALES' AND r.biz_id = d.order_id
                           AND r.fee_category = 'LOAN_BALANCE') AS loan_outstanding_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                  AND (d.delivery_approval_id IS NOT NULL OR d.certificate_handed_over = FALSE)""");
        sql.append(storeFilter.clause()).append(" ORDER BY d.delivered_at ASC, d.id ASC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> accountingPeriods(long tenantId, String periodFrom, String periodTo,
                                                       SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT p.store_id, st.store_name, p.period_month, p.status, p.closed_by, p.closed_at,
                       p.reopen_approval_id, p.reopen_reason,
                       (SELECT COUNT(*) FROM apr_instance a
                         WHERE a.tenant_id = p.tenant_id AND a.store_id = p.store_id
                           AND a.biz_type = 'PERIOD_REOPEN') AS reopen_count
                FROM fin_accounting_period p
                JOIN sys_store st ON st.id = p.store_id AND st.tenant_id = p.tenant_id
                WHERE p.tenant_id = ? AND p.period_month >= ? AND p.period_month <= ?""");
        sql.append(storeFilter.clause()).append(" ORDER BY p.period_month DESC, p.store_id ASC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(periodFrom);
        args.add(periodTo);
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public Long deliveryCount(long tenantId, LocalDateTime start, LocalDateTime end,
                              SqlCondition deliveryFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) FROM sal_delivery_record d
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?""");
        sql.append(deliveryFilter.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(deliveryFilter.args());
        return query.queryLong(sql.toString(), args);
    }

    public Long invoicedDeliveryCount(long tenantId, LocalDateTime start, LocalDateTime end,
                                      SqlCondition deliveryFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(DISTINCT d.order_id) FROM sal_delivery_record d
                JOIN fin_invoice_record f ON f.tenant_id = d.tenant_id AND f.biz_type = 'VEHICLE_SALES'
                 AND f.biz_id = d.order_id AND f.status = 'ISSUED'
                 AND f.invoice_type = 'MOTOR_VEHICLE_UNIFIED'
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?""");
        sql.append(deliveryFilter.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(deliveryFilter.args());
        return query.queryLong(sql.toString(), args);
    }

    public Map<String, Object> invoiceTotals(long tenantId, LocalDateTime start, LocalDateTime end,
                                             SqlCondition invoiceFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COALESCE(SUM(f.amount_cents), 0) AS invoice_amount_cents,
                       COALESCE(SUM(f.tax_cents), 0) AS invoice_tax_cents
                FROM fin_invoice_record f
                WHERE f.tenant_id = ? AND f.status = 'ISSUED'
                  AND f.invoice_type = 'MOTOR_VEHICLE_UNIFIED'
                  AND f.issued_at >= ? AND f.issued_at < ?""");
        sql.append(invoiceFilter.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(invoiceFilter.args());
        return query.queryForMap(sql.toString(), args);
    }

    public List<Map<String, Object>> reconciliationBatches(long tenantId, LocalDate start, LocalDate end,
                                                           SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT b.id, b.batch_no, b.store_id, b.pay_channel, b.bill_date, b.channel_count,
                       b.channel_amount_cents, b.local_count, b.local_amount_cents, b.diff_count, b.status,
                       (b.channel_amount_cents - b.local_amount_cents) AS diff_cents,
                       (SELECT COUNT(*) FROM fin_reconciliation_diff d
                         WHERE d.batch_id = b.id AND d.tenant_id = b.tenant_id
                           AND d.handle_status = 'OPEN') AS open_diff_count
                FROM fin_reconciliation_batch b
                WHERE b.tenant_id = ? AND b.bill_date >= ? AND b.bill_date <= ?""");
        sql.append(storeFilter.clause()).append(" ORDER BY b.bill_date DESC, b.id DESC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start.toString());
        args.add(end.toString());
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> reconciliationDiffs(long tenantId, LocalDate start, LocalDate end,
                                                         SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT d.id, d.store_id, d.batch_id, d.diff_type, d.pay_order_no, d.ext_trade_no,
                       d.channel_amount_cents, d.local_amount_cents, d.handle_status, d.handle_action,
                       d.handle_remark, d.handled_by, d.handled_at, d.created_at, b.bill_date, b.batch_no
                FROM fin_reconciliation_diff d
                JOIN fin_reconciliation_batch b ON b.id = d.batch_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND b.bill_date >= ? AND b.bill_date <= ?""");
        sql.append(storeFilter.clause()).append(" ORDER BY d.created_at DESC, d.id DESC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start.toString());
        args.add(end.toString());
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> payableSummary(long tenantId, LocalDateTime start, LocalDateTime end,
                                                    SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT p.status, COUNT(*) AS cnt, COALESCE(SUM(p.adjusted_amount_cents), 0) AS total_cents,
                       COALESCE(SUM(p.paid_amount_cents), 0) AS paid_cents,
                       COALESCE(SUM(p.adjusted_amount_cents - p.paid_amount_cents), 0) AS outstanding_cents
                FROM fin_payable p
                WHERE p.tenant_id = ? AND p.created_at >= ? AND p.created_at < ?""");
        sql.append(storeFilter.clause()).append(" GROUP BY p.status");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }
}
