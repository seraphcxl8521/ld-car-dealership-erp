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
public interface AprRuleMapper {

    @Select("""
            SELECT id, tenant_id, store_id, biz_type, rule_name, condition_json,
                   steps_json, priority, status, created_at
            FROM apr_rule
            WHERE tenant_id = #{tenantId}
            ORDER BY biz_type, store_id, priority, id
            """)
    List<Map<String, Object>> list(@Param("tenantId") long tenantId);

    @Select("""
            SELECT id, tenant_id, store_id, biz_type, rule_name, condition_json,
                   steps_json, priority, status, created_at
            FROM apr_rule
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT id, tenant_id, store_id, biz_type, rule_name, condition_json,
                   steps_json, priority, status, created_at
            FROM apr_rule
            WHERE tenant_id = #{tenantId} AND biz_type = #{bizType} AND status = 'ACTIVE'
              AND (store_id = #{storeId} OR store_id = 0)
            ORDER BY CASE WHEN store_id = #{storeId} THEN 0 ELSE 1 END, priority ASC, id ASC
            """)
    List<Map<String, Object>> match(@Param("tenantId") long tenantId,
                                    @Param("bizType") String bizType,
                                    @Param("storeId") long storeId);

    @Insert("""
            INSERT INTO apr_rule
            (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json,
             priority, status, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{bizType}, #{ruleName}, #{conditionJson},
                    #{stepsJson}, #{priority}, #{status}, #{now}, #{now})
            """)
    int insert(@Param("id") long id,
               @Param("tenantId") long tenantId,
               @Param("storeId") long storeId,
               @Param("bizType") String bizType,
               @Param("ruleName") String ruleName,
               @Param("conditionJson") String conditionJson,
               @Param("stepsJson") String stepsJson,
               @Param("priority") int priority,
               @Param("status") String status,
               @Param("now") LocalDateTime now);

    @Update("""
            UPDATE apr_rule
            SET store_id = #{storeId}, biz_type = #{bizType}, rule_name = #{ruleName},
                condition_json = #{conditionJson}, steps_json = #{stepsJson},
                priority = #{priority}, status = #{status}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int update(@Param("tenantId") long tenantId,
               @Param("id") long id,
               @Param("storeId") long storeId,
               @Param("bizType") String bizType,
               @Param("ruleName") String ruleName,
               @Param("conditionJson") String conditionJson,
               @Param("stepsJson") String stepsJson,
               @Param("priority") int priority,
               @Param("status") String status,
               @Param("now") LocalDateTime now);
}
