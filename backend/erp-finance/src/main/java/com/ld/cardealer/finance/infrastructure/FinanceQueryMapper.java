package com.ld.cardealer.finance.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface FinanceQueryMapper {

    @Select("""
            SELECT COUNT(*) FROM fin_payment_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND status = 'PENDING_CASHIER_CONFIRM'
              AND created_at >= #{from} AND created_at < #{to}
            """)
    Long countPendingCashier(@Param("tenantId") long tenantId,
                             @Param("storeId") long storeId,
                             @Param("from") LocalDateTime from,
                             @Param("to") LocalDateTime to);

    @Select("""
            SELECT COUNT(*) FROM fin_payment_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND biz_type = #{bizType} AND biz_id = #{bizId}
              AND status IN ('PAYING', 'PENDING_CASHIER_CONFIRM')
            """)
    Long countPendingPayment(@Param("tenantId") long tenantId,
                             @Param("storeId") long storeId,
                             @Param("bizType") String bizType,
                             @Param("bizId") long bizId);

    @Select("""
            SELECT id, pay_order_no, amount_cents, status, voucher_note, voucher_file_id,
                   confirmed_by, confirmed_at, created_at
            FROM fin_payment_order
            WHERE tenant_id = #{tenantId} AND payable_id = #{payableId}
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> listPayablePaymentOrders(@Param("tenantId") long tenantId,
                                                       @Param("payableId") long payableId);

    @Select("""
            SELECT COUNT(*) FROM fin_reconciliation_diff d
            JOIN fin_reconciliation_batch b ON b.id = d.batch_id AND b.tenant_id = d.tenant_id
            WHERE d.tenant_id = #{tenantId} AND b.store_id = #{storeId} AND d.handle_status = 'OPEN'
              AND b.bill_date >= #{from} AND b.bill_date <= #{to}
            """)
    Long countOpenReconciliationDiffs(@Param("tenantId") long tenantId,
                                      @Param("storeId") long storeId,
                                      @Param("from") LocalDate from,
                                      @Param("to") LocalDate to);

    @Select("""
            SELECT COUNT(*) FROM fin_payment_order
            WHERE tenant_id = #{tenantId} AND pay_order_no = #{payOrderNo}
            """)
    Long countPaymentOrderByNo(@Param("tenantId") long tenantId,
                               @Param("payOrderNo") String payOrderNo);

    @Select("""
            SELECT COUNT(*) FROM fin_receivable
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND biz_type = 'RECONCILIATION_SUPPLEMENT' AND biz_id = #{bizId}
            """)
    Long countSupplementReceivable(@Param("tenantId") long tenantId,
                                   @Param("storeId") long storeId,
                                   @Param("bizId") long bizId);
}
