package com.ld.cardealer.crm.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.Collection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface CrmQueryMapper {

    @Select("""
            SELECT store_id, owner_user_id, status, mobile
            FROM crm_lead
            WHERE tenant_id = #{tenantId} AND store_id <> #{storeId}
              AND status IN ('NEW', 'FOLLOWING', 'TEST_DRIVEN')
            """)
    List<Map<String, Object>> listOtherActiveLeads(@Param("tenantId") long tenantId,
                                                   @Param("storeId") long storeId);

    @Select("""
            SELECT freq_limit_days FROM crm_care_rule
            WHERE tenant_id = #{tenantId} AND care_type = #{careType} AND status = 'ACTIVE'
            ORDER BY CASE WHEN store_id = #{storeId} THEN 0 ELSE 1 END, id
            LIMIT 1
            """)
    Integer frequencyLimitDays(@Param("tenantId") long tenantId,
                               @Param("careType") String careType,
                               @Param("storeId") long storeId);

    @Select("""
            SELECT COUNT(*)
            FROM crm_lead
            WHERE tenant_id = #{tenantId} AND owner_user_id = #{userId}
              AND created_at >= #{start} AND created_at < #{end}
            """)
    Long countLeads(@Param("tenantId") long tenantId,
                    @Param("userId") long userId,
                    @Param("start") LocalDateTime start,
                    @Param("end") LocalDateTime end);

    @Select("""
            SELECT COUNT(*)
            FROM crm_lead
            WHERE tenant_id = #{tenantId} AND owner_user_id = #{userId} AND status = 'ORDERED'
              AND created_at >= #{start} AND created_at < #{end}
            """)
    Long countOrderedLeads(@Param("tenantId") long tenantId,
                           @Param("userId") long userId,
                           @Param("start") LocalDateTime start,
                           @Param("end") LocalDateTime end);

    @Select("""
            SELECT COUNT(*)
            FROM crm_care_task
            WHERE tenant_id = #{tenantId} AND assignee_user_id = #{userId}
              AND due_date >= #{start} AND due_date <= #{end}
            """)
    Long countCareTasks(@Param("tenantId") long tenantId,
                        @Param("userId") long userId,
                        @Param("start") LocalDate start,
                        @Param("end") LocalDate end);

    @Select("""
            SELECT COUNT(*)
            FROM crm_care_task
            WHERE tenant_id = #{tenantId} AND assignee_user_id = #{userId}
              AND due_date >= #{start} AND due_date <= #{end} AND status = 'COMPLETED'
              AND completed_at IS NOT NULL
              AND CAST(completed_at AS DATE) <= due_date
            """)
    Long countCompletedCareTasksOnTime(@Param("tenantId") long tenantId,
                                       @Param("userId") long userId,
                                       @Param("start") LocalDate start,
                                       @Param("end") LocalDate end);

    @Select("""
            SELECT COUNT(*) FROM crm_lead
            WHERE tenant_id = #{tenantId} AND customer_id = #{customerId}
              AND owner_user_id = #{ownerUserId}
            """)
    Long countLeadsOwnedByCustomer(@Param("tenantId") long tenantId,
                                   @Param("customerId") long customerId,
                                   @Param("ownerUserId") long ownerUserId);

    @Select("""
            SELECT id FROM mst_customer
            WHERE tenant_id = #{tenantId}
              AND (customer_name LIKE #{pattern} OR customer_no LIKE #{pattern})
            """)
    List<Long> findCustomerIdsByKeyword(@Param("tenantId") long tenantId,
                                        @Param("pattern") String pattern);

    @Select("""
            SELECT DISTINCT care_task_id FROM crm_service_appointment
            WHERE tenant_id = #{tenantId} AND care_task_id IS NOT NULL
              AND plate_no LIKE #{pattern}
            """)
    List<Long> findCareTaskIdsByPlate(@Param("tenantId") long tenantId,
                                      @Param("pattern") String pattern);

    @Select("""
            <script>
            SELECT id, customer_name, mobile FROM mst_customer
            WHERE tenant_id = #{tenantId} AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Map<String, Object>> findCustomersByIds(@Param("tenantId") long tenantId,
                                                 @Param("ids") Collection<Long> ids);
}
