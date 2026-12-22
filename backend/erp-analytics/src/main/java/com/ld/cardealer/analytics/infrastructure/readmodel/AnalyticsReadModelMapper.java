package com.ld.cardealer.analytics.infrastructure.readmodel;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Mapper
public interface AnalyticsReadModelMapper {

    @Insert("""
            INSERT INTO ana_daily_sales_summary
            (id, tenant_id, store_id, stat_date, brand_id, spu_id, new_order_count, new_order_amount_cents,
             signed_contract_count, delivery_count, delivery_revenue_cents, vehicle_revenue_cents,
             derivative_revenue_cents, finance_count, delivery_cycle_days_sum, delivery_cycle_count,
             refund_order_count, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{statDate}, #{brandId}, #{spuId},
                    #{newOrderCount}, #{newOrderAmountCents}, #{signedContractCount},
                    #{deliveryCount}, #{deliveryRevenueCents}, #{vehicleRevenueCents},
                    #{derivativeRevenueCents}, #{financeCount}, #{deliveryCycleDaysSum},
                    #{deliveryCycleCount}, #{refundOrderCount}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE
                    id = VALUES(id),
                    new_order_count = VALUES(new_order_count),
                    new_order_amount_cents = VALUES(new_order_amount_cents),
                    signed_contract_count = VALUES(signed_contract_count),
                    delivery_count = VALUES(delivery_count),
                    delivery_revenue_cents = VALUES(delivery_revenue_cents),
                    vehicle_revenue_cents = VALUES(vehicle_revenue_cents),
                    derivative_revenue_cents = VALUES(derivative_revenue_cents),
                    finance_count = VALUES(finance_count),
                    delivery_cycle_days_sum = VALUES(delivery_cycle_days_sum),
                    delivery_cycle_count = VALUES(delivery_cycle_count),
                    refund_order_count = VALUES(refund_order_count),
                    updated_at = CURRENT_TIMESTAMP
            """)
    int insertDailySales(Map<String, Object> row);

    @Delete("""
            DELETE FROM ana_daily_sales_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND stat_date = #{statDate}
              AND brand_id = #{brandId} AND spu_id = #{spuId}
            """)
    int deleteDailySalesRow(long tenantId, long storeId, LocalDate statDate, long brandId, long spuId);

    @Select("""
            SELECT brand_id, spu_id FROM ana_daily_sales_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND stat_date = #{statDate}
            """)
    List<Map<String, Object>> listDailySalesKeys(long tenantId, long storeId, LocalDate statDate);

    @Insert("""
            INSERT INTO ana_daily_inventory_snapshot
            (id, tenant_id, store_id, snapshot_date, brand_id, spu_id, in_transit_count, in_stock_count,
             sales_locked_count, transfer_locked_count, pdi_passed_count, damaged_locked_count,
             age_0_30_count, age_31_60_count, age_61_90_count, age_90_plus_count, cert_pledged_count,
             stock_purchase_cost_cents, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{snapshotDate}, #{brandId}, #{spuId},
                    #{inTransitCount}, #{inStockCount}, #{salesLockedCount}, #{transferLockedCount},
                    #{pdiPassedCount}, #{damagedLockedCount}, #{age030Count}, #{age3160Count},
                    #{age6190Count}, #{age90PlusCount}, #{certPledgedCount}, #{stockPurchaseCostCents},
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE
                    id = VALUES(id),
                    in_transit_count = VALUES(in_transit_count),
                    in_stock_count = VALUES(in_stock_count),
                    sales_locked_count = VALUES(sales_locked_count),
                    transfer_locked_count = VALUES(transfer_locked_count),
                    pdi_passed_count = VALUES(pdi_passed_count),
                    damaged_locked_count = VALUES(damaged_locked_count),
                    age_0_30_count = VALUES(age_0_30_count),
                    age_31_60_count = VALUES(age_31_60_count),
                    age_61_90_count = VALUES(age_61_90_count),
                    age_90_plus_count = VALUES(age_90_plus_count),
                    cert_pledged_count = VALUES(cert_pledged_count),
                    stock_purchase_cost_cents = VALUES(stock_purchase_cost_cents),
                    updated_at = CURRENT_TIMESTAMP
            """)
    int insertDailyInventory(Map<String, Object> row);

    @Delete("""
            DELETE FROM ana_daily_inventory_snapshot
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND snapshot_date = #{snapshotDate}
              AND brand_id = #{brandId} AND spu_id = #{spuId}
            """)
    int deleteDailyInventoryRow(long tenantId, long storeId, LocalDate snapshotDate,
                                long brandId, long spuId);

    @Select("""
            SELECT brand_id, spu_id FROM ana_daily_inventory_snapshot
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND snapshot_date = #{snapshotDate}
            """)
    List<Map<String, Object>> listDailyInventoryKeys(long tenantId, long storeId, LocalDate snapshotDate);

    @Insert("""
            INSERT INTO ana_monthly_finance_summary
            (id, tenant_id, store_id, accounting_period, brand_id, is_internal_transfer, delivery_count,
             delivery_revenue_cents, snapshot_cost_cents, snapshot_gross_margin_cents,
             dynamic_cost_cents, dynamic_gross_margin_cents, rebate_deduction_cents,
             negative_margin_count, internal_transfer_count, internal_transfer_amount_cents,
             received_cents, paid_cents, refund_cents, penalty_retained_cents, invoice_count,
             invoice_amount_cents, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{accountingPeriod}, #{brandId}, #{isInternalTransfer},
                    #{deliveryCount}, #{deliveryRevenueCents}, #{snapshotCostCents},
                    #{snapshotGrossMarginCents}, #{dynamicCostCents}, #{dynamicGrossMarginCents},
                    #{rebateDeductionCents}, #{negativeMarginCount}, #{internalTransferCount},
                    #{internalTransferAmountCents}, #{receivedCents}, #{paidCents}, #{refundCents},
                    #{penaltyRetainedCents}, #{invoiceCount}, #{invoiceAmountCents},
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE
                    id = VALUES(id),
                    delivery_count = VALUES(delivery_count),
                    delivery_revenue_cents = VALUES(delivery_revenue_cents),
                    snapshot_cost_cents = VALUES(snapshot_cost_cents),
                    snapshot_gross_margin_cents = VALUES(snapshot_gross_margin_cents),
                    dynamic_cost_cents = VALUES(dynamic_cost_cents),
                    dynamic_gross_margin_cents = VALUES(dynamic_gross_margin_cents),
                    rebate_deduction_cents = VALUES(rebate_deduction_cents),
                    negative_margin_count = VALUES(negative_margin_count),
                    internal_transfer_count = VALUES(internal_transfer_count),
                    internal_transfer_amount_cents = VALUES(internal_transfer_amount_cents),
                    received_cents = VALUES(received_cents),
                    paid_cents = VALUES(paid_cents),
                    refund_cents = VALUES(refund_cents),
                    penalty_retained_cents = VALUES(penalty_retained_cents),
                    invoice_count = VALUES(invoice_count),
                    invoice_amount_cents = VALUES(invoice_amount_cents),
                    updated_at = CURRENT_TIMESTAMP
            """)
    int insertMonthlyFinance(Map<String, Object> row);

    @Delete("""
            DELETE FROM ana_monthly_finance_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND accounting_period = #{accountingPeriod}
              AND brand_id = #{brandId} AND is_internal_transfer = #{isInternalTransfer}
            """)
    int deleteMonthlyFinanceRow(long tenantId, long storeId, String accountingPeriod,
                                long brandId, boolean isInternalTransfer);

    @Select("""
            SELECT brand_id, is_internal_transfer FROM ana_monthly_finance_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND accounting_period = #{accountingPeriod}
            """)
    List<Map<String, Object>> listMonthlyFinanceKeys(long tenantId, long storeId, String accountingPeriod);

    @Insert("""
            INSERT INTO ana_daily_aftersales_summary
            (id, tenant_id, store_id, stat_date, repair_type, visit_count, net_revenue_cents,
             labor_revenue_cents, part_revenue_cents, fifo_cost_cents, direct_margin_cents,
             rework_count, reversal_count, reversal_refund_cents, reversal_supplement_cents,
             part_outbound_cost_cents, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{statDate}, #{repairType}, #{visitCount},
                    #{netRevenueCents}, #{laborRevenueCents}, #{partRevenueCents}, #{fifoCostCents},
                    #{directMarginCents}, #{reworkCount}, #{reversalCount}, #{reversalRefundCents},
                    #{reversalSupplementCents}, #{partOutboundCostCents},
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE
                    id = VALUES(id),
                    visit_count = VALUES(visit_count),
                    net_revenue_cents = VALUES(net_revenue_cents),
                    labor_revenue_cents = VALUES(labor_revenue_cents),
                    part_revenue_cents = VALUES(part_revenue_cents),
                    fifo_cost_cents = VALUES(fifo_cost_cents),
                    direct_margin_cents = VALUES(direct_margin_cents),
                    rework_count = VALUES(rework_count),
                    reversal_count = VALUES(reversal_count),
                    reversal_refund_cents = VALUES(reversal_refund_cents),
                    reversal_supplement_cents = VALUES(reversal_supplement_cents),
                    part_outbound_cost_cents = VALUES(part_outbound_cost_cents),
                    updated_at = CURRENT_TIMESTAMP
            """)
    int insertDailyAftersales(Map<String, Object> row);

    @Delete("""
            DELETE FROM ana_daily_aftersales_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND stat_date = #{statDate}
              AND repair_type = #{repairType}
            """)
    int deleteDailyAftersalesRow(long tenantId, long storeId, LocalDate statDate, String repairType);

    @Select("""
            SELECT repair_type FROM ana_daily_aftersales_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND stat_date = #{statDate}
            """)
    List<Map<String, Object>> listDailyAftersalesKeys(long tenantId, long storeId, LocalDate statDate);

    @Insert("""
            INSERT INTO ana_daily_crm_funnel_summary
            (id, tenant_id, store_id, stat_date, channel_id, campaign_id, new_lead_count,
             following_lead_count, visited_lead_count, ordered_lead_count, lost_lead_count,
             ad_spend_cents, deal_revenue_cents, deal_gross_margin_cents, care_due_count,
             care_completed_count, care_overdue_count, care_appointed_count,
             care_appointed_arrived_count, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{statDate}, #{channelId}, #{campaignId},
                    #{newLeadCount}, #{followingLeadCount}, #{visitedLeadCount}, #{orderedLeadCount},
                    #{lostLeadCount}, #{adSpendCents}, #{dealRevenueCents}, #{dealGrossMarginCents},
                    #{careDueCount}, #{careCompletedCount}, #{careOverdueCount}, #{careAppointedCount},
                    #{careAppointedArrivedCount}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE
                    id = VALUES(id),
                    new_lead_count = VALUES(new_lead_count),
                    following_lead_count = VALUES(following_lead_count),
                    visited_lead_count = VALUES(visited_lead_count),
                    ordered_lead_count = VALUES(ordered_lead_count),
                    lost_lead_count = VALUES(lost_lead_count),
                    ad_spend_cents = VALUES(ad_spend_cents),
                    deal_revenue_cents = VALUES(deal_revenue_cents),
                    deal_gross_margin_cents = VALUES(deal_gross_margin_cents),
                    care_due_count = VALUES(care_due_count),
                    care_completed_count = VALUES(care_completed_count),
                    care_overdue_count = VALUES(care_overdue_count),
                    care_appointed_count = VALUES(care_appointed_count),
                    care_appointed_arrived_count = VALUES(care_appointed_arrived_count),
                    updated_at = CURRENT_TIMESTAMP
            """)
    int insertDailyCrmFunnel(Map<String, Object> row);

    @Delete("""
            DELETE FROM ana_daily_crm_funnel_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND stat_date = #{statDate}
              AND channel_id = #{channelId} AND campaign_id = #{campaignId}
            """)
    int deleteDailyCrmFunnelRow(long tenantId, long storeId, LocalDate statDate,
                                long channelId, long campaignId);

    @Select("""
            SELECT channel_id, campaign_id FROM ana_daily_crm_funnel_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND stat_date = #{statDate}
            """)
    List<Map<String, Object>> listDailyCrmFunnelKeys(long tenantId, long storeId, LocalDate statDate);

    /**
     * Cross-period rebate refresh: only dynamic margin columns are updated; snapshot columns stay immutable.
     */
    @Update("""
            UPDATE ana_monthly_finance_summary
            SET dynamic_cost_cents = #{dynamicCostCents},
                dynamic_gross_margin_cents = #{dynamicGrossMarginCents},
                rebate_deduction_cents = #{rebateDeductionCents},
                updated_at = CURRENT_TIMESTAMP
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND accounting_period = #{accountingPeriod} AND brand_id = #{brandId}
              AND is_internal_transfer = FALSE
            """)
    int updateDynamicMargin(Map<String, Object> row);

    @Select("""
            SELECT id, tenant_id, store_id, stat_date, brand_id, spu_id, new_order_count,
                   new_order_amount_cents, signed_contract_count, delivery_count,
                   delivery_revenue_cents, vehicle_revenue_cents, derivative_revenue_cents,
                   finance_count, delivery_cycle_days_sum, delivery_cycle_count, refund_order_count
            FROM ana_daily_sales_summary
            WHERE tenant_id = #{tenantId}
            ORDER BY stat_date, store_id, brand_id, spu_id
            """)
    List<Map<String, Object>> listSalesSummaries(long tenantId);

    @Select("""
            SELECT id, tenant_id, store_id, snapshot_date, brand_id, spu_id, in_transit_count,
                   in_stock_count, sales_locked_count, transfer_locked_count, pdi_passed_count,
                   damaged_locked_count, age_0_30_count, age_31_60_count, age_61_90_count,
                   age_90_plus_count, cert_pledged_count, stock_purchase_cost_cents
            FROM ana_daily_inventory_snapshot
            WHERE tenant_id = #{tenantId}
            ORDER BY snapshot_date, store_id, brand_id, spu_id
            """)
    List<Map<String, Object>> listInventorySnapshots(long tenantId);

    @Select("""
            SELECT id, tenant_id, store_id, accounting_period, brand_id, is_internal_transfer, delivery_count,
                   delivery_revenue_cents, snapshot_cost_cents, snapshot_gross_margin_cents,
                   dynamic_cost_cents, dynamic_gross_margin_cents, rebate_deduction_cents,
                   negative_margin_count, internal_transfer_count, internal_transfer_amount_cents,
                   received_cents, paid_cents, refund_cents, penalty_retained_cents, invoice_count,
                   invoice_amount_cents
            FROM ana_monthly_finance_summary
            WHERE tenant_id = #{tenantId}
            ORDER BY accounting_period, store_id, brand_id, is_internal_transfer
            """)
    List<Map<String, Object>> listMonthlyFinance(long tenantId);

    @Select("""
            SELECT DISTINCT id AS store_id FROM sys_store
            WHERE tenant_id = #{tenantId} AND status = 'OPEN'
            ORDER BY store_id
            """)
    List<Long> listStoreIds(long tenantId);

    @Select("""
            SELECT DISTINCT store_id FROM ana_monthly_finance_summary
            WHERE tenant_id = #{tenantId} AND accounting_period = #{accountingPeriod}
            ORDER BY store_id
            """)
    List<Long> listFinanceStoreIds(long tenantId, @Param("accountingPeriod") String accountingPeriod);

    @Select("""
            <script>
            SELECT stat_date AS period_date,
                   SUM(new_order_count) AS new_order_count,
                   SUM(new_order_amount_cents) AS new_order_amount_cents,
                   SUM(delivery_count) AS delivery_count,
                   SUM(delivery_revenue_cents) AS delivery_revenue_cents,
                   SUM(vehicle_revenue_cents) AS vehicle_revenue_cents,
                   SUM(derivative_revenue_cents) AS derivative_revenue_cents,
                   SUM(finance_count) AS finance_count,
                   SUM(delivery_cycle_days_sum) AS delivery_cycle_days_sum,
                   SUM(delivery_cycle_count) AS delivery_cycle_count
            FROM ana_daily_sales_summary
            WHERE tenant_id = #{tenantId} AND stat_date >= #{startDate} AND stat_date &lt;= #{endDate}
              AND store_id IN
              <foreach collection="storeIds" item="storeId" open="(" separator="," close=")">#{storeId}</foreach>
            GROUP BY stat_date
            ORDER BY stat_date
            </script>
            """)
    List<Map<String, Object>> dailySalesByDate(long tenantId, String startDate, String endDate,
                                                @Param("storeIds") List<Long> storeIds);

    @Select("""
            <script>
            SELECT stat_date, SUM(visit_count) AS visit_count, SUM(net_revenue_cents) AS net_revenue_cents,
                   SUM(labor_revenue_cents) AS labor_revenue_cents,
                   SUM(part_revenue_cents) AS part_revenue_cents,
                   SUM(fifo_cost_cents) AS fifo_cost_cents,
                   SUM(direct_margin_cents) AS direct_margin_cents,
                   SUM(rework_count) AS rework_count,
                   SUM(part_outbound_cost_cents) AS part_outbound_cost_cents
            FROM ana_daily_aftersales_summary
            WHERE tenant_id = #{tenantId} AND stat_date >= #{startDate} AND stat_date &lt;= #{endDate}
              AND store_id IN
              <foreach collection="storeIds" item="storeId" open="(" separator="," close=")">#{storeId}</foreach>
            GROUP BY stat_date
            ORDER BY stat_date
            </script>
            """)
    List<Map<String, Object>> dailyAftersalesByDate(long tenantId, String startDate, String endDate,
                                                     @Param("storeIds") List<Long> storeIds);

    @Select("""
            <script>
            SELECT stat_date, SUM(new_lead_count) AS new_lead_count,
                   SUM(following_lead_count) AS following_lead_count,
                   SUM(visited_lead_count) AS visited_lead_count,
                   SUM(ordered_lead_count) AS ordered_lead_count,
                   SUM(lost_lead_count) AS lost_lead_count,
                   SUM(ad_spend_cents) AS ad_spend_cents,
                   SUM(deal_revenue_cents) AS deal_revenue_cents,
                   SUM(deal_gross_margin_cents) AS deal_gross_margin_cents,
                   SUM(care_due_count) AS care_due_count,
                   SUM(care_completed_count) AS care_completed_count,
                   SUM(care_overdue_count) AS care_overdue_count
            FROM ana_daily_crm_funnel_summary
            WHERE tenant_id = #{tenantId} AND stat_date >= #{startDate} AND stat_date &lt;= #{endDate}
              AND store_id IN
              <foreach collection="storeIds" item="storeId" open="(" separator="," close=")">#{storeId}</foreach>
            GROUP BY stat_date
            ORDER BY stat_date
            </script>
            """)
    List<Map<String, Object>> dailyCrmByDate(long tenantId, String startDate, String endDate,
                                              @Param("storeIds") List<Long> storeIds);

    @Select("""
            <script>
            SELECT accounting_period, SUM(delivery_count) AS delivery_count,
                   SUM(delivery_revenue_cents) AS delivery_revenue_cents,
                   SUM(snapshot_gross_margin_cents) AS snapshot_gross_margin_cents,
                   SUM(dynamic_gross_margin_cents) AS dynamic_gross_margin_cents
            FROM ana_monthly_finance_summary
            WHERE tenant_id = #{tenantId} AND accounting_period >= #{fromPeriod}
              AND accounting_period &lt;= #{toPeriod} AND is_internal_transfer = FALSE
              AND store_id IN
              <foreach collection="storeIds" item="storeId" open="(" separator="," close=")">#{storeId}</foreach>
            GROUP BY accounting_period
            ORDER BY accounting_period
            </script>
            """)
    List<Map<String, Object>> monthlyFinanceByPeriod(long tenantId, String fromPeriod, String toPeriod,
                                                      @Param("storeIds") List<Long> storeIds);
}
