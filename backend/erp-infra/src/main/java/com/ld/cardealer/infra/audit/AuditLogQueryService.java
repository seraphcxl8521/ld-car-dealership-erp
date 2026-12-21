package com.ld.cardealer.infra.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class AuditLogQueryService {

    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> COST_SENSITIVE_ACTIONS = Set.of(
            "VEHICLE_PURCHASE_CREATED", "VEHICLE_PURCHASE_SUBMITTED", "VEHICLE_PURCHASE_RECEIVED",
            "VEHICLE_PURCHASE_APPROVED", "VEHICLE_INBOUND", "VEHICLE_TRANSFER_CREATED",
            "SALES_ORDER_UPDATE_PRICE", "SALES_ORDER_PRICE_CHANGED", "SALES_ORDER_CHANGE_PRICE",
            "PURCHASE_PRICE_UPDATED", "VEHICLE_COST_RECORDED", "PART_COST_RECORDED",
            "AFT_PURCHASE_CREATED", "AFT_PURCHASE_APPROVED", "AFT_TRANSFER_CREATED",
            "SALES_DISCOUNT", "AFTER_DISCOUNT_REQUESTED"
    );

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public AuditLogQueryService(JdbcTemplate jdbcTemplate, AuditService auditService,
                                ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public record PageResult<T>(List<T> items, long total, int page, int size) {
    }

    public record AuditLogView(
            long id, long tenantId, long storeId, String category, String riskLevel,
            long operatorId, String operatorName, String action, String targetType, Long targetId,
            String bizNo, String vin, String summary, String result, String actorType,
            Long delegatedByUserId, String clientIp, String traceId,
            List<Map<String, Object>> changedFields, String createdAt
    ) {
    }

    public PageResult<AuditLogView> list(String startTime, String endTime, Long storeId,
                                         String operatorName, String category, String riskLevel,
                                         String result, String action, String bizNo, String vin,
                                         String actorType, String keyword, int page, int size) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!auditService.canViewAuditLogs(current)) {
            throw BizException.forbidden("audit:log:view permission is required");
        }
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(100, size));
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE tenant_id = ?");
        args.add(current.tenantId());
        applyScope(where, args, current, storeId);
        LocalDateTime start = parseBoundary(startTime, false);
        LocalDateTime end = parseBoundary(endTime, true);
        if (start != null) {
            where.append(" AND created_at >= ?");
            args.add(Timestamp.valueOf(start));
        }
        if (end != null) {
            where.append(" AND created_at <= ?");
            args.add(Timestamp.valueOf(end));
        }
        appendFilter(where, args, "operator_name LIKE ?", operatorName, true);
        appendFilter(where, args, "category = ?", category, false);
        appendFilter(where, args, "risk_level = ?", riskLevel, false);
        appendFilter(where, args, "result = ?", result, false);
        appendFilter(where, args, "action LIKE ?", action, true);
        appendFilter(where, args, "biz_no LIKE ?", bizNo, true);
        appendFilter(where, args, "vin = ?", vin, false);
        appendFilter(where, args, "actor_type = ?", actorType, false);
        if (keyword != null && !keyword.isBlank()) {
            String pattern = "%" + keyword.trim() + "%";
            where.append(" AND (summary LIKE ? OR action LIKE ? OR operator_name LIKE ?"
                    + " OR biz_no LIKE ? OR vin LIKE ? OR trace_id LIKE ?)");
            for (int i = 0; i < 6; i++) {
                args.add(pattern);
            }
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        int offset = (safePage - 1) * safeSize;
        pageArgs.add(safeSize);
        pageArgs.add(offset);
        String sql = """
                SELECT id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                       action, target_type, target_id, biz_no, vin, summary, result, actor_type,
                       delegated_by_user_id, client_ip, trace_id, changed_fields_json, created_at
                FROM sys_audit_log
                """ + where + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
        List<AuditLogView> items = jdbcTemplate.query(sql, (rs, rowNum) -> mapRow(rs), pageArgs.toArray());
        return new PageResult<>(items, total == null ? 0 : total, safePage, safeSize);
    }

    public List<AuditLogView> vinTimeline(String vin) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!auditService.canViewAuditLogs(current)) {
            throw BizException.forbidden("audit:log:view permission is required");
        }
        if (vin == null || vin.isBlank()) {
            throw BizException.badRequest("vin is required");
        }
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                       action, target_type, target_id, biz_no, vin, summary, result, actor_type,
                       delegated_by_user_id, client_ip, trace_id, changed_fields_json, created_at
                FROM sys_audit_log
                WHERE tenant_id = ? AND vin = ?
                """);
        args.add(current.tenantId());
        args.add(vin.trim());
        applyScope(sql, args, current, null);
        sql.append(" ORDER BY created_at DESC, id DESC");
        List<AuditLogView> rows = jdbcTemplate.query(sql.toString(), (rs, rowNum) -> mapRow(rs), args.toArray());
        return filterSensitive(rows, current);
    }

    public List<AuditLogView> targetTimeline(String targetType, long targetId, Long storeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (targetType == null || targetType.isBlank()) {
            throw BizException.badRequest("targetType is required");
        }
        String normalizedType = targetType.trim().toUpperCase(Locale.ROOT);
        TargetOwner targetOwner = resolveTargetOwner(current, normalizedType, targetId);
        Long targetStoreId = storeId == null ? targetOwner.storeId() : resolveRequestedStore(current, storeId);
        if (storeId != null && !targetStoreId.equals(targetOwner.storeId())) {
            throw BizException.notFound("Audit target not found in the requested store");
        }
        if (!canAccessStore(current, targetStoreId)) {
            throw BizException.forbidden("Target document belongs to a store outside your data scope");
        }
        if (current.hasSelfScope() && !current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE",
                "REGION_MANAGER", "STORE_GM", "STORE_FINANCE")) {
            if (targetOwner.ownerUserId() == null || !targetOwner.ownerUserId().equals(current.userId())) {
                throw BizException.forbidden("Target document is owned by another user");
            }
        }
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                       action, target_type, target_id, biz_no, vin, summary, result, actor_type,
                       delegated_by_user_id, client_ip, trace_id, changed_fields_json, created_at
                FROM sys_audit_log
                WHERE tenant_id = ? AND target_type = ? AND target_id = ?
                """);
        args.add(current.tenantId());
        args.add(normalizedType);
        args.add(targetId);
        sql.append(" ORDER BY created_at DESC, id DESC");
        List<AuditLogView> rows = jdbcTemplate.query(sql.toString(), (rs, rowNum) -> mapRow(rs), args.toArray());
        return filterSensitive(rows, current);
    }

    private record TargetOwner(long storeId, Long ownerUserId) {
    }

    private Long resolveRequestedStore(TenantContext.CurrentUser current, long requestedStoreId) {
        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_store WHERE tenant_id = ? AND id = ?",
                Long.class, current.tenantId(), requestedStoreId);
        if (exists == null || exists == 0) {
            throw BizException.notFound("Store not found");
        }
        return requestedStoreId;
    }

    private TargetOwner resolveTargetOwner(TenantContext.CurrentUser current, String targetType,
                                           long targetId) {
        String sql = switch (targetType) {
            case "SALES_ORDER" -> "SELECT store_id, sales_consultant_id AS owner_user_id FROM sal_order WHERE tenant_id = ? AND id = ?";
            case "SALES_ORDER_ITEM" -> "SELECT s.store_id, s.sales_consultant_id AS owner_user_id FROM sal_order_item i JOIN sal_order s ON s.id = i.order_id AND s.tenant_id = i.tenant_id WHERE i.tenant_id = ? AND i.id = ?";
            case "WORK_ORDER" -> "SELECT store_id, service_advisor_id AS owner_user_id FROM aft_work_order WHERE tenant_id = ? AND id = ?";
            case "AFT_RECEPTION" -> "SELECT store_id, service_advisor_id AS owner_user_id FROM aft_reception WHERE tenant_id = ? AND id = ?";
            case "REFUND_ORDER" -> "SELECT store_id, created_by AS owner_user_id FROM fin_refund_order WHERE tenant_id = ? AND id = ?";
            case "PAYMENT_ORDER" -> "SELECT store_id, confirmed_by AS owner_user_id FROM fin_payment_order WHERE tenant_id = ? AND id = ?";
            default -> throw BizException.badRequest("Unsupported audit targetType: " + targetType);
        };
        List<TargetOwner> owners = jdbcTemplate.query(sql, (rs, rowNum) ->
                new TargetOwner(rs.getLong("store_id"), rs.getObject("owner_user_id", Long.class)),
                current.tenantId(), targetId);
        if (owners.isEmpty()) {
            throw BizException.notFound("Audit target not found");
        }
        return owners.getFirst();
    }

    private boolean canAccessStore(TenantContext.CurrentUser current, long storeId) {
        if (current.hasAllTenantScope()) {
            return true;
        }
        if (current.hasRegionScope()) {
            return current.permittedStoreIds().contains(storeId);
        }
        return storeId == current.currentStoreId();
    }

    private void applyScope(StringBuilder sql, List<Object> args,
                            TenantContext.CurrentUser current, Long storeId) {
        if (current.hasAllTenantScope()) {
            if (storeId != null) {
                sql.append(" AND store_id = ?");
                args.add(storeId);
            }
            return;
        }
        if (current.hasRegionScope()) {
            List<Long> stores = current.permittedStoreIds().stream()
                    .filter(id -> storeId == null || id.equals(storeId)).toList();
            if (stores.isEmpty()) {
                sql.append(" AND 1 = 0");
                return;
            }
            sql.append(" AND store_id IN (").append(join(stores)).append(")");
            return;
        }
        if (storeId != null && storeId != current.currentStoreId()) {
            sql.append(" AND 1 = 0");
            return;
        }
        sql.append(" AND store_id = ?");
        args.add(current.currentStoreId());
    }

    private List<AuditLogView> filterSensitive(List<AuditLogView> rows, TenantContext.CurrentUser current) {
        boolean vehicleCost = current.canViewVehicleCost();
        boolean partCost = current.canViewPartCost();
        if (vehicleCost && partCost) {
            return rows;
        }
        List<AuditLogView> filtered = new ArrayList<>();
        for (AuditLogView row : rows) {
            if (isVehicleCostSensitive(row.action())) {
                if (vehicleCost) {
                    filtered.add(row);
                }
                continue;
            }
            if (isPartCostSensitive(row.action())) {
                if (partCost) {
                    filtered.add(row);
                }
                continue;
            }
            filtered.add(row);
        }
        return filtered;
    }

    private boolean isVehicleCostSensitive(String action) {
        if (action == null) {
            return false;
        }
        return action.contains("VEHICLE_PURCHASE")
                || action.contains("VEHICLE_INBOUND")
                || action.contains("VEHICLE_COST")
                || action.contains("SALES_ORDER_UPDATE_PRICE")
                || action.contains("SALES_ORDER_PRICE")
                || action.contains("SALES_ORDER_CHANGE_PRICE")
                || action.contains("PURCHASE_PRICE")
                || action.contains("STORE_SKU_PRICE")
                || action.contains("SALES_DISCOUNT")
                || action.contains("AFTER_DISCOUNT");
    }

    private boolean isPartCostSensitive(String action) {
        if (action == null) {
            return false;
        }
        return action.contains("AFT_PURCHASE")
                || action.contains("AFT_STOCKTAKE")
                || action.contains("AFT_TRANSFER")
                || action.contains("PART_COST")
                || action.contains("PART_PURCHASE")
                || action.contains("WO_PARTS");
    }

    private AuditLogView mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Object rawCreated = rs.getObject("created_at");
        String createdAt = rawCreated instanceof Timestamp ts ? ts.toLocalDateTime().format(DISPLAY)
                : (rawCreated == null ? null : String.valueOf(rawCreated).replace('T', ' '));
        return new AuditLogView(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("store_id"),
                rs.getString("category"),
                rs.getString("risk_level"),
                rs.getLong("operator_id"),
                rs.getString("operator_name"),
                rs.getString("action"),
                rs.getString("target_type"),
                rs.getObject("target_id", Long.class),
                rs.getString("biz_no"),
                rs.getString("vin"),
                rs.getString("summary"),
                rs.getString("result"),
                rs.getString("actor_type"),
                rs.getObject("delegated_by_user_id", Long.class),
                rs.getString("client_ip"),
                rs.getString("trace_id"),
                parseChangedFields(rs.getString("changed_fields_json")),
                createdAt
        );
    }

    private List<Map<String, Object>> parseChangedFields(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            String payload = raw.trim();
            if (payload.startsWith("\"") && payload.endsWith("\"")) {
                payload = objectMapper.readValue(payload, String.class);
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> parsed = objectMapper.readValue(payload, List.class);
            return parsed;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private void appendFilter(StringBuilder where, List<Object> args, String expression,
                              String value, boolean contains) {
        if (value == null || value.isBlank()) {
            return;
        }
        where.append(" AND ").append(expression);
        args.add(contains ? "%" + value.trim() + "%" : value.trim());
    }

    private LocalDateTime parseBoundary(String value, boolean endOfDay) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        try {
            if (trimmed.length() <= 10) {
                LocalDate date = LocalDate.parse(trimmed);
                return endOfDay ? date.atTime(23, 59, 59, 999_000_000) : date.atStartOfDay();
            }
            return LocalDateTime.parse(trimmed.replace(' ', 'T'));
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("Invalid time format; use yyyy-MM-dd HH:mm:ss");
        }
    }

    private String join(List<Long> ids) {
        return ids.stream().map(String::valueOf)
                .reduce((a, b) -> a + "," + b).orElse("-1");
    }
}
