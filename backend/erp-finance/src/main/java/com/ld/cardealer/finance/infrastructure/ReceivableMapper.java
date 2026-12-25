package com.ld.cardealer.finance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.finance.domain.Receivable;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ReceivableMapper extends BaseMapper<Receivable> {

    @Update("""
            UPDATE fin_receivable
            SET received_cents = received_cents + #{amountCents},
                status = CASE WHEN received_cents + #{amountCents} >= receivable_cents
                              THEN 'PAID' ELSE 'PARTIAL_PAID' END,
                paid_at = CASE WHEN received_cents + #{amountCents} >= receivable_cents
                               THEN CURRENT_TIMESTAMP ELSE paid_at END
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND id = #{id}
              AND status IN ('UNPAID', 'PARTIAL_PAID')
              AND received_cents + #{amountCents} <= receivable_cents
            """)
    int applyPayment(long tenantId, long storeId, long id, long amountCents);

    @Update("""
            UPDATE fin_receivable
            SET status = 'CLOSED', closed_at = COALESCE(closed_at, CURRENT_TIMESTAMP)
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND id = #{id}
            """)
    int closeById(@Param("tenantId") long tenantId,
                  @Param("storeId") long storeId,
                  @Param("id") long id);
}
