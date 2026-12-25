package com.ld.cardealer.finance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.finance.domain.Payable;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PayableMapper extends BaseMapper<Payable> {

    @Update("""
            UPDATE fin_payable
            SET paid_amount_cents = paid_amount_cents + #{amountCents},
                status = CASE WHEN paid_amount_cents + #{amountCents} >= adjusted_amount_cents
                              THEN 'PAID' ELSE 'PARTIAL_PAID' END,
                paid_at = CASE WHEN paid_amount_cents + #{amountCents} >= adjusted_amount_cents
                               THEN CURRENT_TIMESTAMP ELSE paid_at END,
                updated_at = CURRENT_TIMESTAMP
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND id = #{id}
              AND status IN ('UNPAID', 'PARTIAL_PAID')
              AND paid_amount_cents + #{amountCents} <= adjusted_amount_cents
            """)
    int applyPayment(long tenantId, long storeId, long id, long amountCents);

    @Update("""
            UPDATE fin_payable
            SET adjusted_amount_cents = adjusted_amount_cents - #{reductionCents},
                status = CASE WHEN adjusted_amount_cents - #{reductionCents} <= paid_amount_cents
                              THEN 'CLOSED' ELSE status END,
                closed_at = CASE WHEN adjusted_amount_cents - #{reductionCents} <= paid_amount_cents
                                 THEN CURRENT_TIMESTAMP ELSE closed_at END,
                updated_at = CURRENT_TIMESTAMP
            WHERE tenant_id = #{tenantId} AND id = #{id}
              AND status IN ('UNPAID', 'PARTIAL_PAID')
              AND adjusted_amount_cents - paid_amount_cents >= #{reductionCents}
            """)
    int reduceUnpaid(long tenantId, long id, long reductionCents);
}
