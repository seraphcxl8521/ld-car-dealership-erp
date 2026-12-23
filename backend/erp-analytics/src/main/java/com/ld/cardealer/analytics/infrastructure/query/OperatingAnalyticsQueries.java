package com.ld.cardealer.analytics.infrastructure.query;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class OperatingAnalyticsQueries {

    private final AnalyticsQueryExecutor query;

    public OperatingAnalyticsQueries(AnalyticsQueryExecutor query) {
        this.query = query;
    }

    public List<Map<String, Object>> funnel(long tenantId, LocalDateTime start, LocalDateTime end,
                                            SqlCondition scopeCondition, Long brandId, Long spuId, Long skuId) {
        StringBuilder sql = new StringBuilder("""
                SELECT s.status AS status, COUNT(*) AS cnt,
                       COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS amount_cents
                FROM sal_order s
                LEFT JOIN veh_vehicle_unit u ON u.id = s.vehicle_unit_id AND u.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = COALESCE(u.vehicle_sku_id, s.vehicle_sku_id) AND sku.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ?""");
        sql.append(scopeCondition.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(scopeCondition.args());
        appendScopeFilters(sql, args, brandId, spuId, skuId);
        sql.append(" GROUP BY s.status");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> brandRankingDelivery(long tenantId, LocalDateTime start, LocalDateTime end,
                                                          SqlCondition scopeCondition, Long brandId) {
        StringBuilder sql = new StringBuilder("""
                SELECT COALESCE(b.id, 0) AS brand_id, COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COUNT(*) AS cnt, COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?""");
        sql.append(scopeCondition.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(scopeCondition.args());
        if (brandId != null) {
            sql.append(" AND COALESCE(b.id, 0) = ?");
            args.add(brandId);
        }
        sql.append(" GROUP BY COALESCE(b.id, 0), COALESCE(b.brand_name, '未分品牌') ORDER BY cnt DESC, revenue_cents DESC");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> brandRankingOrder(long tenantId, LocalDateTime start, LocalDateTime end,
                                                       SqlCondition scopeCondition, Long brandId) {
        StringBuilder sql = new StringBuilder("""
                SELECT COALESCE(b.id, 0) AS brand_id, COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COUNT(*) AS cnt, COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                FROM sal_order s
                LEFT JOIN veh_vehicle_unit u ON u.id = s.vehicle_unit_id AND u.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = COALESCE(u.vehicle_sku_id, s.vehicle_sku_id) AND sku.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = s.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ? AND s.status <> 'DRAFT'""");
        sql.append(scopeCondition.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(scopeCondition.args());
        if (brandId != null) {
            sql.append(" AND COALESCE(b.id, 0) = ?");
            args.add(brandId);
        }
        sql.append(" GROUP BY COALESCE(b.id, 0), COALESCE(b.brand_name, '未分品牌') ORDER BY cnt DESC, revenue_cents DESC");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> storeRankingDelivery(long tenantId, LocalDateTime start, LocalDateTime end,
                                                          SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                  SELECT s.store_id, st.store_name, COUNT(*) AS cnt,
                         COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                  FROM sal_delivery_record d
                  JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                  JOIN sys_store st ON st.id = s.store_id AND st.tenant_id = s.tenant_id
                  WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                  """);
        sql.append(storeFilter.clause())
                .append(" GROUP BY s.store_id, st.store_name ORDER BY revenue_cents DESC, cnt DESC");
        return query.query(sql.toString(), baseArgs(tenantId, start, end, storeFilter));
    }

    public List<Map<String, Object>> storeRankingOrder(long tenantId, LocalDateTime start, LocalDateTime end,
                                                       SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT s.store_id, st.store_name, COUNT(*) AS cnt,
                       COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                FROM sal_order s
                JOIN sys_store st ON st.id = s.store_id AND st.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ? AND s.status <> 'DRAFT'
                """);
        sql.append(storeFilter.clause())
                .append(" GROUP BY s.store_id, st.store_name ORDER BY revenue_cents DESC, cnt DESC");
        return query.query(sql.toString(), baseArgs(tenantId, start, end, storeFilter));
    }

    public List<Map<String, Object>> deliveryFacts(long tenantId, LocalDateTime start, LocalDateTime end,
                                                   SqlCondition scopeCondition, Long brandId, Long spuId, Long skuId) {
        StringBuilder sql = new StringBuilder("""
                SELECT d.id, d.order_id, d.store_id, d.vehicle_unit_id, d.vin, d.delivered_at,
                       d.accounting_period, d.delivery_approval_id, d.certificate_handed_over,
                       s.order_no, s.vehicle_sale_price_cents, s.payment_method, s.order_mode,
                       s.order_no AS order_no_alias, s.created_at AS order_created_at,
                       s.customer_id, s.sales_consultant_id,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name,
                       (SELECT COALESCE(SUM(i.amount_cents), 0) FROM sal_order_item i
                         WHERE i.order_id = s.id AND i.tenant_id = s.tenant_id
                           AND i.is_gift = FALSE AND i.item_type <> 'VEHICLE') AS derivative_revenue_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?""");
        sql.append(scopeCondition.clause());
        List<Object> args = baseArgs(tenantId, start, end, scopeCondition);
        appendScopeFilters(sql, args, brandId, spuId, skuId);
        sql.append(" ORDER BY d.delivered_at DESC, d.id DESC");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> orderFacts(long tenantId, LocalDateTime start, LocalDateTime end,
                                                SqlCondition scopeCondition, Long brandId, Long spuId, Long skuId) {
        StringBuilder sql = new StringBuilder("""
                SELECT s.id, s.order_no, s.store_id, s.customer_id, s.sales_consultant_id,
                       s.vehicle_unit_id, s.vin, s.vehicle_sale_price_cents, s.status,
                       s.order_mode, s.payment_method, s.created_at, s.delivered_at,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name
                FROM sal_order s
                LEFT JOIN veh_vehicle_unit u ON u.id = s.vehicle_unit_id AND u.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = COALESCE(u.vehicle_sku_id, s.vehicle_sku_id) AND sku.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = s.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ? AND s.status <> 'DRAFT'""");
        sql.append(scopeCondition.clause());
        List<Object> args = baseArgs(tenantId, start, end, scopeCondition);
        appendScopeFilters(sql, args, brandId, spuId, skuId);
        sql.append(" ORDER BY s.created_at DESC, s.id DESC");
        return query.query(sql.toString(), args);
    }

    public Long countDeliveries(long tenantId, LocalDateTime start, LocalDateTime end,
                                SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) FROM sal_delivery_record d
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?""");
        sql.append(scopeCondition.clause());
        return query.queryLong(sql.toString(), baseArgs(tenantId, start, end, scopeCondition));
    }

    public List<Map<String, Object>> inventoryVehicleRows(long tenantId, SqlCondition scopeCondition,
                                                          Long brandId, Long spuId, Long skuId) {
        StringBuilder sql = new StringBuilder("""
                SELECT u.id, u.store_id, u.vin, u.vehicle_sku_id, u.purchase_price_cents, u.cert_status,
                       u.status, u.damage_status, u.pdi_status, u.locked_biz_type, u.locked_biz_id,
                       u.lock_expire_at, u.inbound_at,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name
                FROM veh_vehicle_unit u
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = u.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = u.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = u.tenant_id
                WHERE u.tenant_id = ? AND u.status <> 'DELIVERED'""");
        sql.append(scopeCondition.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(scopeCondition.args());
        if (brandId != null) {
            sql.append(" AND b.id = ?");
            args.add(brandId);
        }
        if (spuId != null) {
            sql.append(" AND spu.id = ?");
            args.add(spuId);
        }
        if (skuId != null) {
            sql.append(" AND sku.id = ?");
            args.add(skuId);
        }
        sql.append(" ORDER BY u.inbound_at ASC, u.id ASC");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> brandSellThrough(long tenantId, LocalDateTime start, LocalDateTime end,
                                                       SqlCondition storeFilter, SqlCondition deliveryFilter,
                                                       SqlCondition storeBrandFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COALESCE(stb.brand_id, 0) AS brand_id, COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       (SELECT COUNT(*) FROM veh_vehicle_unit u
                         WHERE u.tenant_id = ? AND u.status <> 'DELIVERED'
                           AND COALESCE((SELECT spu.brand_id FROM mst_vehicle_sku sku
                                          JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id
                                         WHERE sku.id = u.vehicle_sku_id
                                           AND sku.tenant_id = u.tenant_id
                                           AND spu.tenant_id = u.tenant_id), 0) = COALESCE(stb.brand_id, 0)""");
        sql.append(storeFilter.clause());
        sql.append("""
                       ) AS stock_count,
                       (SELECT COUNT(*) FROM sal_delivery_record d
                          JOIN veh_vehicle_unit du ON du.id = d.vehicle_unit_id AND du.tenant_id = d.tenant_id
                          LEFT JOIN mst_vehicle_sku dsku ON dsku.id = du.vehicle_sku_id AND dsku.tenant_id = d.tenant_id
                          LEFT JOIN mst_vehicle_spu dspu ON dspu.id = dsku.spu_id AND dspu.tenant_id = d.tenant_id
                         WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                           AND COALESCE(dspu.brand_id, 0) = COALESCE(stb.brand_id, 0)""");
        sql.append(deliveryFilter.clause());
        sql.append("""
                       ) AS delivery_count
                FROM sys_store_brand stb
                JOIN mst_brand b ON b.id = stb.brand_id AND b.tenant_id = stb.tenant_id
                WHERE stb.tenant_id = ? AND stb.status = 'ACTIVE'""");
        sql.append(storeBrandFilter.clause());
        sql.append("""
                GROUP BY stb.brand_id, b.brand_name
                ORDER BY stock_count DESC
                """);
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(storeFilter.args());
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(deliveryFilter.args());
        args.add(tenantId);
        args.addAll(storeBrandFilter.args());
        return query.query(sql.toString(), args);
    }

    public Long countCustomerVehicles(long tenantId, SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) FROM mst_customer_vehicle cv
                WHERE cv.tenant_id = ?""");
        sql.append(storeFilter.clause());
        return query.queryLong(sql.toString(), baseArgs(tenantId, storeFilter));
    }

    public List<Map<String, Object>> customerVehicleSources(long tenantId, SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT cv.source_type, COUNT(*) AS cnt FROM mst_customer_vehicle cv
                WHERE cv.tenant_id = ?""");
        sql.append(storeFilter.clause()).append(" GROUP BY cv.source_type");
        return query.query(sql.toString(), baseArgs(tenantId, storeFilter));
    }

    public List<Map<String, Object>> customerVehicleBrands(long tenantId, SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COALESCE(cv.brand_name, '未分品牌') AS brand_name, COUNT(*) AS cnt
                FROM mst_customer_vehicle cv
                WHERE cv.tenant_id = ?""");
        sql.append(storeFilter.clause())
                .append(" GROUP BY COALESCE(cv.brand_name, '未分品牌') ORDER BY cnt DESC");
        return query.query(sql.toString(), baseArgs(tenantId, storeFilter));
    }

    public Long countMultiVehicleCustomers(long tenantId, SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) FROM (
                    SELECT cv.customer_id FROM mst_customer_vehicle cv
                    WHERE cv.tenant_id = ?""");
        sql.append(storeFilter.clause()).append("""
                    GROUP BY cv.customer_id HAVING COUNT(*) >= 2
                ) multi
                """);
        return query.queryLong(sql.toString(), baseArgs(tenantId, storeFilter));
    }

    public Long countRepeatCustomers(long tenantId, SqlCondition repeatCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(DISTINCT s.customer_id) FROM sal_order s
                WHERE s.tenant_id = ? AND s.status = 'DELIVERED'""");
        sql.append(repeatCondition.clause());
        return query.queryLong(sql.toString(), baseArgs(tenantId, repeatCondition));
    }

    public List<Map<String, Object>> customerRowsForSelf(long tenantId, long consultantId) {
        return query.query("""
                SELECT DISTINCT c.id, c.customer_no, c.customer_name, c.created_at,
                       (SELECT COUNT(*) FROM mst_customer_vehicle cv WHERE cv.tenant_id = c.tenant_id AND cv.customer_id = c.id) AS vehicle_count
                FROM sal_order s
                JOIN mst_customer c ON c.id = s.customer_id AND c.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.sales_consultant_id = ? AND s.status <> 'DRAFT'
                ORDER BY c.id
                """, tenantId, consultantId);
    }

    public List<Map<String, Object>> customerRows(long tenantId, LocalDateTime start, LocalDateTime end,
                                                  Long brandId) {
        StringBuilder sql = new StringBuilder("""
                SELECT c.id, c.customer_no, c.customer_name, c.created_at,
                       (SELECT COUNT(*) FROM mst_customer_vehicle cv
                         WHERE cv.tenant_id = c.tenant_id AND cv.customer_id = c.id) AS vehicle_count
                FROM mst_customer c
                WHERE c.tenant_id = ? AND c.created_at >= ? AND c.created_at < ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        if (brandId != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM mst_customer_vehicle cv WHERE cv.tenant_id = c.tenant_id AND cv.customer_id = c.id AND cv.brand_name = (SELECT brand_name FROM mst_brand WHERE id = ? AND tenant_id = c.tenant_id))");
            args.add(brandId);
        }
        sql.append(" ORDER BY c.created_at DESC, c.id DESC");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> settledWorkOrders(long tenantId, LocalDateTime start, LocalDateTime end,
                                                       SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT wo.id, wo.store_id, wo.wo_no, wo.orig_wo_id, wo.customer_id,
                       wo.customer_vehicle_id, wo.vin, wo.repair_type, wo.service_advisor_id,
                       wo.labor_total_cents, wo.part_total_cents, wo.discount_cents,
                       wo.receivable_total_cents, wo.status, wo.settled_at, wo.closed_at,
                       COALESCE(wo.closed_at, wo.settled_at) AS confirmed_at,
                       COALESCE((SELECT SUM(p.fifo_cost_total_cents) FROM aft_work_order_part p
                                  WHERE p.tenant_id = wo.tenant_id AND p.wo_id = wo.id), 0) AS fifo_cost_cents,
                       COALESCE((SELECT SUM(r.refund_cents) FROM aft_work_order_reversal r
                                  WHERE r.tenant_id = wo.tenant_id AND r.wo_id = wo.id
                                    AND r.status = 'COMPLETED'), 0) AS reversal_refund_cents,
                       COALESCE((SELECT SUM(r.supplement_cents) FROM aft_work_order_reversal r
                                  WHERE r.tenant_id = wo.tenant_id AND r.wo_id = wo.id
                                    AND r.status = 'COMPLETED'), 0) AS reversal_supplement_cents
                FROM aft_work_order wo
                WHERE wo.tenant_id = ? AND wo.status IN ('SETTLED', 'CLOSED')
                  AND COALESCE(wo.closed_at, wo.settled_at) >= ?
                  AND COALESCE(wo.closed_at, wo.settled_at) < ?""");
        sql.append(scopeCondition.clause()).append(" ORDER BY COALESCE(wo.closed_at, wo.settled_at) DESC, wo.id DESC");
        return query.query(sql.toString(), baseArgs(tenantId, start, end, scopeCondition));
    }

    public List<Map<String, Object>> reversals(long tenantId, LocalDateTime start, LocalDateTime end,
                                               SqlCondition scopeCondition, String repairType) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.store_id, r.wo_id, r.status, r.refund_cents, r.supplement_cents,
                       r.original_receivable_cents, r.new_receivable_cents, r.completed_at, r.created_at,
                       wo.repair_type
                FROM aft_work_order_reversal r
                LEFT JOIN aft_work_order wo ON wo.id = r.wo_id AND wo.tenant_id = r.tenant_id
                WHERE r.tenant_id = ? AND r.status = 'COMPLETED'
                  AND COALESCE(r.completed_at, r.created_at) >= ?
                  AND COALESCE(r.completed_at, r.created_at) < ?""");
        sql.append(scopeCondition.clause());
        List<Object> args = baseArgs(tenantId, start, end, scopeCondition);
        if (repairType != null) {
            sql.append(" AND wo.repair_type = ?");
            args.add(repairType);
        }
        sql.append(" ORDER BY r.completed_at DESC, r.id DESC");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> partStockRows(long tenantId, SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT st.id, st.store_id, st.warehouse_id, st.part_sku_id, st.on_hand_qty,
                       st.reserved_qty, st.available_qty, st.total_cost_cents, st.min_safety_qty,
                       st.max_safety_qty, st.last_outbound_at, st.created_at,
                       COALESCE(sku.sku_code, '') AS part_code,
                       COALESCE(sku.sku_name, '未分配配件') AS part_name,
                       w.warehouse_name
                FROM aft_part_stock st
                LEFT JOIN mst_part_sku sku ON sku.id = st.part_sku_id AND sku.tenant_id = st.tenant_id
                LEFT JOIN mst_warehouse w ON w.id = st.warehouse_id AND w.tenant_id = st.tenant_id
                WHERE st.tenant_id = ? AND st.on_hand_qty > 0""");
        sql.append(scopeCondition.clause()).append(" ORDER BY st.last_outbound_at ASC, st.id ASC");
        return query.query(sql.toString(), baseArgs(tenantId, scopeCondition));
    }

    public List<Map<String, Object>> lowStockPartRows(long tenantId, SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT st.id, st.store_id, st.warehouse_id, st.part_sku_id, st.on_hand_qty,
                       st.reserved_qty, st.available_qty, st.total_cost_cents, st.min_safety_qty,
                       st.max_safety_qty, st.last_outbound_at, st.created_at,
                       COALESCE(sku.sku_code, '') AS part_code,
                       COALESCE(sku.sku_name, '未分配配件') AS part_name,
                       w.warehouse_name
                FROM aft_part_stock st
                LEFT JOIN mst_part_sku sku ON sku.id = st.part_sku_id AND sku.tenant_id = st.tenant_id
                LEFT JOIN mst_warehouse w ON w.id = st.warehouse_id AND w.tenant_id = st.tenant_id
                WHERE st.tenant_id = ? AND st.min_safety_qty > 0
                  AND st.available_qty < st.min_safety_qty""");
        sql.append(scopeCondition.clause()).append(" ORDER BY st.available_qty - st.min_safety_qty ASC, st.id ASC");
        return query.query(sql.toString(), baseArgs(tenantId, scopeCondition));
    }

    public List<Map<String, Object>> partOutboundRows(long tenantId, LocalDateTime start, LocalDateTime end,
                                                      SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT t.store_id, t.part_sku_id, t.direction, t.qty, t.total_cost_cents, t.created_at
                FROM aft_part_stock_txn t
                WHERE t.tenant_id = ? AND t.created_at >= ? AND t.created_at < ?
                  AND t.txn_type IN ('WO_ISSUE', 'WO_RETURN', 'TRANSFER_OUT', 'TRANSFER_IN',
                                     'PURCHASE_RETURN', 'STOCK_ADJUST')""");
        sql.append(scopeCondition.clause());
        return query.query(sql.toString(), baseArgs(tenantId, start, end, scopeCondition));
    }

    public List<Map<String, Object>> crmLeads(long tenantId, LocalDateTime start, LocalDateTime end,
                                              SqlCondition scopeCondition, Long salesConsultantId) {
        StringBuilder sql = new StringBuilder("""
                SELECT l.id, l.store_id, l.lead_no, l.customer_id, l.customer_name, l.mobile,
                       l.channel_id, l.campaign_id, l.owner_user_id, l.status, l.intention_level,
                       l.converted_order_id, l.lost_reason, l.created_at, l.updated_at,
                       COALESCE(c.channel_name, '未分渠道') AS channel_name,
                       COALESCE(p.channel_name, '未分渠道') AS parent_channel_name,
                       COALESCE(cp.campaign_name, '无活动') AS campaign_name
                FROM crm_lead l
                LEFT JOIN crm_channel c ON c.id = l.channel_id AND c.tenant_id = l.tenant_id
                LEFT JOIN crm_channel p ON p.id = c.parent_id AND p.tenant_id = c.tenant_id
                LEFT JOIN crm_campaign cp ON cp.id = l.campaign_id AND cp.tenant_id = l.tenant_id
                WHERE l.tenant_id = ? AND l.created_at >= ? AND l.created_at < ?""");
        sql.append(scopeCondition.clause());
        List<Object> args = baseArgs(tenantId, start, end, scopeCondition);
        if (salesConsultantId != null) {
            sql.append(" AND l.owner_user_id = ?");
            args.add(salesConsultantId);
        }
        sql.append(" ORDER BY l.created_at DESC, l.id DESC");
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> crmOverdueCare(long tenantId, LocalDate start, LocalDate end,
                                                    SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT t.id, t.store_id, t.task_no, t.care_type, t.customer_id, t.customer_vehicle_id,
                       t.vin, t.due_date, t.assignee_user_id, t.status, t.follow_result,
                       t.appointment_id, t.completed_at, t.created_at
                FROM crm_care_task t
                WHERE t.tenant_id = ? AND t.due_date >= ? AND t.due_date <= ?
                  AND t.status NOT IN ('COMPLETED', 'CLOSED', 'SKIPPED')
                  AND t.due_date < ?""");
        sql.append(scopeCondition.clause()).append(" ORDER BY t.due_date ASC, t.id ASC");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.add(end);
        args.addAll(scopeCondition.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> retentionVehicles(long tenantId, SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT cv.id, cv.vin, cv.customer_id, cv.brand_name, cv.model_name, cv.sold_store_id,
                       cv.sold_order_id, cv.delivered_at, cv.last_service_store_id,
                       cv.last_service_at, cv.last_service_mileage_km,
                       s.store_name AS sold_store_name, ls.store_name AS last_service_store_name
                FROM mst_customer_vehicle cv
                LEFT JOIN sys_store s ON s.id = cv.sold_store_id AND s.tenant_id = cv.tenant_id
                LEFT JOIN sys_store ls ON ls.id = cv.last_service_store_id AND ls.tenant_id = cv.tenant_id
                WHERE cv.tenant_id = ? AND cv.source_type = 'SELF_SOLD'""");
        sql.append(scopeCondition.clause()).append(" ORDER BY cv.delivered_at ASC, cv.id ASC");
        return query.query(sql.toString(), baseArgs(tenantId, scopeCondition));
    }

    public List<Map<String, Object>> campaignsInRange(long tenantId, LocalDateTime endExclusive,
                                                      LocalDateTime startAt, SqlCondition storeFilter) {
        StringBuilder sql = new StringBuilder("""
                SELECT cp.id, cp.store_id, cp.channel_id, cp.campaign_name, cp.actual_cost_cents
                FROM crm_campaign cp
                WHERE cp.tenant_id = ? AND cp.actual_cost_cents > 0
                  AND (cp.start_at IS NULL OR cp.start_at < ?)
                  AND (cp.end_at IS NULL OR cp.end_at >= ?)""");
        sql.append(storeFilter.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(endExclusive);
        args.add(startAt);
        args.addAll(storeFilter.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> attributedDeals(long tenantId, long leadId,
                                                     LocalDateTime start, LocalDateTime end) {
        return query.query("""
                SELECT d.id, d.vehicle_unit_id, d.delivered_at, d.accounting_period, s.vehicle_sale_price_cents,
                       COALESCE((SELECT SUM(i.amount_cents) FROM sal_order_item i
                                  WHERE i.order_id = s.id AND i.tenant_id = s.tenant_id AND i.is_gift = FALSE
                                    AND i.item_type <> 'VEHICLE'), 0) AS derivative_cents
                FROM crm_lead l
                JOIN sal_delivery_record d ON d.order_id = l.converted_order_id AND d.tenant_id = l.tenant_id
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                WHERE l.tenant_id = ? AND l.id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                """, tenantId, leadId, start, end);
    }

    public Long snapshotCost(long tenantId, long vehicleUnitId, String period) {
        return query.queryLong("""
                SELECT COALESCE(SUM(CASE WHEN direction = 'DEDUCT' THEN -amount_cents ELSE amount_cents END), 0)
                FROM fin_vehicle_cost_item
                WHERE tenant_id = ? AND vehicle_unit_id = ? AND accounting_period <= ?
                """, tenantId, vehicleUnitId, period);
    }

    public List<Map<String, Object>> careTasks(long tenantId, LocalDate start, LocalDate end,
                                               SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT t.id, t.store_id, t.due_date, t.status, t.appointment_id,
                       a.status AS appointment_status
                FROM crm_care_task t
                LEFT JOIN crm_service_appointment a ON a.id = t.appointment_id AND a.tenant_id = t.tenant_id
                WHERE t.tenant_id = ? AND t.due_date >= ? AND t.due_date <= ?""");
        sql.append(scopeCondition.clause());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(scopeCondition.args());
        return query.query(sql.toString(), args);
    }

    public List<Map<String, Object>> retentionSummaryVehicles(long tenantId, SqlCondition scopeCondition) {
        StringBuilder sql = new StringBuilder("""
                SELECT cv.id, cv.source_type, cv.sold_store_id, cv.delivered_at,
                       cv.last_service_store_id, cv.last_service_at
                FROM mst_customer_vehicle cv
                WHERE cv.tenant_id = ? AND cv.source_type = 'SELF_SOLD'""");
        sql.append(scopeCondition.clause());
        return query.query(sql.toString(), baseArgs(tenantId, scopeCondition));
    }

    public Map<String, Object> vehicleMarginCost(String period, long tenantId, long vehicleUnitId) {
        return query.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN direction = 'DEDUCT' THEN -amount_cents ELSE amount_cents END), 0) AS dynamic_cost,
                       COALESCE(SUM(CASE WHEN accounting_period <= ? AND direction = 'DEDUCT' THEN -amount_cents
                                         WHEN accounting_period <= ? THEN amount_cents ELSE 0 END), 0) AS snapshot_cost
                FROM fin_vehicle_cost_item WHERE tenant_id = ? AND vehicle_unit_id = ?
                """, period, period, tenantId, vehicleUnitId);
    }

    private void appendScopeFilters(StringBuilder sql, List<Object> args,
                                    Long brandId, Long spuId, Long skuId) {
        if (brandId != null) {
            sql.append(" AND b.id = ?");
            args.add(brandId);
        }
        if (spuId != null) {
            sql.append(" AND spu.id = ?");
            args.add(spuId);
        }
        if (skuId != null) {
            sql.append(" AND sku.id = ?");
            args.add(skuId);
        }
    }

    private List<Object> baseArgs(long tenantId, LocalDateTime start, LocalDateTime end,
                                  SqlCondition condition) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(start);
        args.add(end);
        args.addAll(condition.args());
        return args;
    }

    private List<Object> baseArgs(long tenantId, SqlCondition condition) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(condition.args());
        return args;
    }
}
