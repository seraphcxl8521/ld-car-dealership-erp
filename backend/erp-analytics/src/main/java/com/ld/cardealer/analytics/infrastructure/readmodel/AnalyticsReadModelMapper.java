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

    @Delete("""
            DELETE FROM ana_daily_sales_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND stat_date = #{statDate}
            """)
    int deleteDailySales(long tenantId, long storeId, LocalDate statDate);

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
            """)
    int insertDailySales(Map<String, Object> row);

    @Delete("""
            DELETE FROM ana_daily_inventory_snapshot
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND snapshot_date = #{snapshotDate}
            """)
    int deleteDailyInventory(long tenantId, long storeId, LocalDate snapshotDate);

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
            """)
    int insertDailyInventory(Map<String, Object> row);

    @Delete("""
            DELETE FROM ana_monthly_finance_summary
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND accounting_period = #{accountingPeriod}
            """)
    int deleteMonthlyFinance(long tenantId, long storeId, String accountingPeriod);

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
            """)
    int insertMonthlyFinance(Map<String, Object> row);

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
            WHERE tenant_id = #{tenantId} AND stat_date >= #{startDate} AND stat_date <= #{endDate}
              AND store_id IN (${storeIds})
            GROUP BY stat_date
            ORDER BY stat_date
            """)
    List<Map<String, Object>> dailySalesByDate(long tenantId, String startDate, String endDate,
                                                @Param("storeIds") String storeIds);

    @Select("""
            SELECT accounting_period, SUM(delivery_count) AS delivery_count,
                   SUM(delivery_revenue_cents) AS delivery_revenue_cents,
                   SUM(snapshot_gross_margin_cents) AS snapshot_gross_margin_cents,
                   SUM(dynamic_gross_margin_cents) AS dynamic_gross_margin_cents
            FROM ana_monthly_finance_summary
            WHERE tenant_id = #{tenantId} AND accounting_period >= #{fromPeriod}
              AND accounting_period <= #{toPeriod} AND is_internal_transfer = FALSE
              AND store_id IN (${storeIds})
            GROUP BY accounting_period
            ORDER BY accounting_period
            """)
    List<Map<String, Object>> monthlyFinanceByPeriod(long tenantId, String fromPeriod, String toPeriod,
                                                      @Param("storeIds") String storeIds);
}
