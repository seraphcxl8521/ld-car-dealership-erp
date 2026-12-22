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
public interface AprInstanceMapper {

    @Select("""
            SELECT id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                   title, summary_json, current_step, total_steps, status, cancel_reason,
                   cancelled_by, finished_at, created_at, updated_at
            FROM apr_instance
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                   title, summary_json, current_step, total_steps, status, cancel_reason,
                   cancelled_by, finished_at, created_at, updated_at
            FROM apr_instance
            WHERE tenant_id = #{tenantId} AND applicant_id = #{applicantId}
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> findByApplicant(@Param("tenantId") long tenantId,
                                              @Param("applicantId") long applicantId);

    @Select("""
            SELECT id, status, summary_json
            FROM apr_instance
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND biz_type = #{bizType} AND biz_id = #{bizId}
            ORDER BY created_at DESC, id DESC
            LIMIT 1
            """)
    Map<String, Object> findLatestByBiz(@Param("tenantId") long tenantId,
                                        @Param("storeId") long storeId,
                                        @Param("bizType") String bizType,
                                        @Param("bizId") long bizId);

    @Select("""
            SELECT id, status, summary_json
            FROM apr_instance
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND biz_type = #{bizType} AND biz_id = #{bizId}
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> findAllByBiz(@Param("tenantId") long tenantId,
                                           @Param("storeId") long storeId,
                                           @Param("bizType") String bizType,
                                           @Param("bizId") long bizId);

    @Select("""
            SELECT i.id, i.store_id, i.tenant_id, i.biz_type, i.biz_id, i.biz_no,
                   i.rule_id, i.applicant_id, i.title, i.summary_json, i.current_step,
                   i.total_steps, i.status, i.cancel_reason, i.cancelled_by, i.finished_at,
                   i.created_at, i.updated_at,
                   t.id AS task_id, t.step_no, t.assignee_role_id, t.assignee_user_id
            FROM apr_instance i
            JOIN apr_task t ON t.instance_id = i.id AND t.tenant_id = i.tenant_id
            WHERE i.tenant_id = #{tenantId} AND i.status = 'PENDING' AND t.action = 'PENDING'
              AND t.step_no = i.current_step + 1
            ORDER BY i.created_at DESC, i.id DESC
            """)
    List<Map<String, Object>> findPendingForTodo(@Param("tenantId") long tenantId);

    @Select("""
            SELECT summary_json FROM apr_instance
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    String findSummaryJson(@Param("tenantId") long tenantId, @Param("id") long id);

    @Insert("""
            INSERT INTO apr_instance
            (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
             title, summary_json, current_step, total_steps, status, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{bizType}, #{bizId}, #{bizNo}, #{ruleId},
                    #{applicantId}, #{title}, #{summaryJson}, 0, #{totalSteps}, 'PENDING',
                    #{now}, #{now})
            """)
    int insert(@Param("id") long id,
               @Param("tenantId") long tenantId,
               @Param("storeId") long storeId,
               @Param("bizType") String bizType,
               @Param("bizId") long bizId,
               @Param("bizNo") String bizNo,
               @Param("ruleId") long ruleId,
               @Param("applicantId") long applicantId,
               @Param("title") String title,
               @Param("summaryJson") String summaryJson,
               @Param("totalSteps") int totalSteps,
               @Param("now") LocalDateTime now);

    @Update("""
            UPDATE apr_instance
            SET current_step = #{currentStep}, status = #{status}, finished_at = #{finishedAt},
                cancel_reason = #{cancelReason}, cancelled_by = #{cancelledBy}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateAfterAction(@Param("tenantId") long tenantId,
                          @Param("id") long id,
                          @Param("currentStep") int currentStep,
                          @Param("status") String status,
                          @Param("finishedAt") LocalDateTime finishedAt,
                          @Param("cancelReason") String cancelReason,
                          @Param("cancelledBy") Long cancelledBy,
                          @Param("now") LocalDateTime now);

    @Update("""
            UPDATE apr_instance
            SET status = 'CANCELLED', cancel_reason = #{cancelReason}, cancelled_by = #{cancelledBy},
                finished_at = #{now}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int cancel(@Param("tenantId") long tenantId,
               @Param("id") long id,
               @Param("cancelReason") String cancelReason,
               @Param("cancelledBy") long cancelledBy,
               @Param("now") LocalDateTime now);
}
