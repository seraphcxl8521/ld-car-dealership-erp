package com.ld.cardealer.finance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.finance.domain.PaymentOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PaymentOrderMapper extends BaseMapper<PaymentOrder> {

    @Update("""
            UPDATE fin_payment_order
            SET status = 'SUCCESS', confirmed_by = #{confirmedBy}, confirmed_at = #{confirmedAt},
                paid_at = #{confirmedAt}
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND id = #{id}
              AND status = 'PENDING_CASHIER_CONFIRM'
            """)
    int confirmPending(long tenantId, long storeId, long id, long confirmedBy,
                       java.time.LocalDateTime confirmedAt);

    @Update("""
            UPDATE fin_payment_order
            SET status = 'REJECTED', confirmed_by = #{confirmedBy}, confirmed_at = #{confirmedAt},
                voucher_note = CASE WHEN voucher_note IS NULL OR voucher_note = ''
                    THEN CONCAT('REJECTED: ', #{reason})
                    ELSE CONCAT(voucher_note, ' | REJECTED: ', #{reason}) END
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND id = #{id}
              AND status = 'PENDING_CASHIER_CONFIRM'
            """)
    int rejectPending(long tenantId, long storeId, long id, long confirmedBy,
                      java.time.LocalDateTime confirmedAt, String reason);
}
