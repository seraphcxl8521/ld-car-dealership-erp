package com.ld.cardealer.platform.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class PlatformPlanService {

    public record PlanRequest(String planCode, String planName, Integer defaultMaxStores,
                              Integer defaultMaxUsers, String featureFlagsJson, String status) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final PlatformAuditService auditService;

    public PlatformPlanService(JdbcTemplate jdbcTemplate, PlatformAuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
    }

    public List<Map<String, Object>> list() {
        return jdbcTemplate.queryForList("""
                SELECT id, plan_code, plan_name, default_max_stores, default_max_users,
                       feature_flags_json, status, created_at
                FROM plt_tenant_plan
                ORDER BY id
                """);
    }

    @Transactional
    public Map<String, Object> create(PlanRequest request) {
        validate(request);
        Long existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_tenant_plan WHERE plan_code = ?", Long.class,
                request.planCode().trim());
        if (existing != null && existing > 0) {
            throw BizException.conflict("Plan code already exists");
        }
        long id = IdWorker.getId();
        jdbcTemplate.update("""
                        INSERT INTO plt_tenant_plan
                        (id, plan_code, plan_name, default_max_stores, default_max_users,
                         feature_flags_json, status, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                id, request.planCode().trim(), request.planName().trim(),
                request.defaultMaxStores(), request.defaultMaxUsers(), request.featureFlagsJson(),
                request.status() == null ? "ACTIVE" : request.status(), LocalDateTime.now());
        auditService.recordPlatform("PLAN_CREATED", null, "PLT_TENANT_PLAN", id,
                "Created plan " + request.planCode(), "SUCCESS");
        return jdbcTemplate.queryForMap("""
                SELECT id, plan_code, plan_name, default_max_stores, default_max_users,
                       feature_flags_json, status, created_at
                FROM plt_tenant_plan WHERE id = ?
                """, id);
    }

    @Transactional
    public Map<String, Object> update(long planId, PlanRequest request) {
        validate(request);
        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_tenant_plan WHERE id = ?", Long.class, planId);
        if (exists == null || exists == 0) {
            throw BizException.notFound("Plan not found");
        }
        jdbcTemplate.update("""
                        UPDATE plt_tenant_plan
                        SET plan_name = ?, default_max_stores = ?, default_max_users = ?,
                            feature_flags_json = ?, status = ?
                        WHERE id = ?
                        """,
                request.planName().trim(), request.defaultMaxStores(), request.defaultMaxUsers(),
                request.featureFlagsJson(), request.status() == null ? "ACTIVE" : request.status(),
                planId);
        auditService.recordPlatform("PLAN_UPDATED", null, "PLT_TENANT_PLAN", planId,
                "Updated plan " + request.planCode(), "SUCCESS");
        return jdbcTemplate.queryForMap("""
                SELECT id, plan_code, plan_name, default_max_stores, default_max_users,
                       feature_flags_json, status, created_at
                FROM plt_tenant_plan WHERE id = ?
                """, planId);
    }

    private void validate(PlanRequest request) {
        if (request.planCode() == null || request.planCode().isBlank()
                || request.planName() == null || request.planName().isBlank()) {
            throw BizException.badRequest("planCode and planName are required");
        }
        if (request.defaultMaxStores() == null || request.defaultMaxStores() < 1
                || request.defaultMaxUsers() == null || request.defaultMaxUsers() < 1) {
            throw BizException.badRequest("defaultMaxStores and defaultMaxUsers must be at least 1");
        }
    }
}
