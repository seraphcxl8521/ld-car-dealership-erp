package com.ld.cardealer.approval.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface AprTaskMapper {

    @Insert("""
            INSERT INTO apr_task
            (id, tenant_id, store_id, instance_id, step_no, assignee_role_id,
             assignee_user_id, action, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{instanceId}, #{stepNo}, #{assigneeRoleId},
                    #{assigneeUserId}, 'PENDING', #{now}, #{now})
            """)
    int insert(@Param("id") long id,
               @Param("tenantId") long tenantId,
               @Param("storeId") long storeId,
               @Param("instanceId") long instanceId,
               @Param("stepNo") int stepNo,
               @Param("assigneeRoleId") Long assigneeRoleId,
               @Param("assigneeUserId") Long assigneeUserId,
               @Param("now") LocalDateTime now);

    @Update("""
            UPDATE apr_task SET action = #{action}, comment = #{comment},
                   assignee_user_id = #{assigneeUserId}, acted_at = #{now}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateAction(@Param("tenantId") long tenantId,
                     @Param("id") long id,
                     @Param("action") String action,
                     @Param("comment") String comment,
                     @Param("assigneeUserId") long assigneeUserId,
                     @Param("now") LocalDateTime now);

    @Update("""
            UPDATE apr_task SET action = 'CANCELLED', updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND instance_id = #{instanceId} AND action = 'PENDING'
            """)
    int cancelPending(@Param("tenantId") long tenantId,
                      @Param("instanceId") long instanceId,
                      @Param("now") LocalDateTime now);

    @Select("""
            SELECT COUNT(*) FROM apr_task
            WHERE tenant_id = #{tenantId} AND instance_id = #{instanceId}
              AND action IN ('APPROVE', 'REJECT')
            """)
    Long countActed(@Param("tenantId") long tenantId, @Param("instanceId") long instanceId);

    @Select("""
            SELECT t.id, t.step_no, t.assignee_role_id, t.assignee_user_id
            FROM apr_task t
            WHERE t.tenant_id = #{tenantId} AND t.instance_id = #{instanceId}
              AND t.step_no = #{stepNo} AND t.action = 'PENDING'
            """)
    List<Map<String, Object>> findPendingStep(@Param("tenantId") long tenantId,
                                              @Param("instanceId") long instanceId,
                                              @Param("stepNo") int stepNo);

    @Select("""
            SELECT t.id, t.instance_id, t.step_no, t.assignee_role_id,
                   t.action, t.assignee_user_id, t.comment
            FROM apr_task t
            WHERE t.tenant_id = #{tenantId} AND t.instance_id = #{instanceId}
            ORDER BY t.step_no
            """)
    List<Map<String, Object>> listViews(@Param("tenantId") long tenantId,
                                        @Param("instanceId") long instanceId);
}
