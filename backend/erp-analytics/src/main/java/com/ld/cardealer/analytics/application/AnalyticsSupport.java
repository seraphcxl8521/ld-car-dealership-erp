package com.ld.cardealer.analytics.application;

import com.ld.cardealer.analytics.api.AnalyticsModels;
import com.ld.cardealer.analytics.infrastructure.query.AnalyticsStoreQueries;
import com.ld.cardealer.analytics.infrastructure.query.SqlCondition;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class AnalyticsSupport {

    public static final String DEFAULT_BRAND = "未分品牌";
    public static final String DEFAULT_STORE = "全集团";

    private final AnalyticsStoreQueries storeQueries;

    public AnalyticsSupport(AnalyticsStoreQueries storeQueries) {
        this.storeQueries = storeQueries;
    }

    public record DateRange(LocalDate start, LocalDate end, String period) {
        public LocalDateTime startAt() {
            return start.atStartOfDay();
        }

        public LocalDateTime endExclusive() {
            return end.plusDays(1).atStartOfDay();
        }

        public boolean isFullMonth() {
            return start.getDayOfMonth() == 1 && end.equals(YearMonth.from(start).atEndOfMonth());
        }

        public int days() {
            return (int) (end.toEpochDay() - start.toEpochDay() + 1);
        }

        public String month() {
            return YearMonth.from(start).toString();
        }
    }

    public TenantContext.CurrentUser requireAnalyticsViewer() {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "SALES_CONSULTANT",
                "AFTERSALES_MANAGER", "WAREHOUSE_KEEPER", "SERVICE_ADVISOR")) {
            throw BizException.forbidden("Current role cannot view analytics");
        }
        return current;
    }

    public TenantContext.CurrentUser requireOrdersViewer() {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot view order analytics");
        }
        return current;
    }

    public TenantContext.CurrentUser requireCrmViewer() {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot view CRM analytics");
        }
        return current;
    }

    public void requireInventoryViewer(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "AFTERSALES_MANAGER",
                "WAREHOUSE_KEEPER")) {
            throw BizException.forbidden("Current role cannot view inventory analytics");
        }
    }

    public TenantContext.CurrentUser requireInventoryViewerWithReturn() {
        TenantContext.CurrentUser current = requireAnalyticsViewer();
        requireInventoryViewer(current);
        return current;
    }

    public void requireFinanceViewer(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot view finance analytics");
        }
    }

    public TenantContext.CurrentUser requireFinanceViewerWithReturn() {
        TenantContext.CurrentUser current = requireAnalyticsViewer();
        requireFinanceViewer(current);
        return current;
    }

    public void requireExporter(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "AFTERSALES_MANAGER",
                "WAREHOUSE_KEEPER")) {
            throw BizException.forbidden("Current role cannot export analytics");
        }
    }

    public TenantContext.CurrentUser requireAftersalesViewer() {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER", "STORE_GM",
                "STORE_FINANCE", "SALES_MANAGER", "AFTERSALES_MANAGER", "WAREHOUSE_KEEPER",
                "SERVICE_ADVISOR")) {
            throw BizException.forbidden("Current role cannot view aftersales analytics");
        }
        if (isSalesConsultantOnly(current)) {
            throw BizException.forbidden("Sales consultants cannot view aftersales analytics");
        }
        return current;
    }

    public boolean isSalesConsultantOnly(TenantContext.CurrentUser current) {
        return (current.hasSelfScope() || current.hasRole("SALES_CONSULTANT"))
                && !current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER");
    }

    public String effectiveScopeType(TenantContext.CurrentUser current) {
        if (current.hasSelfScope() || (current.hasRole("SALES_CONSULTANT")
                && !current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER"))) {
            return "SELF";
        }
        if (current.hasAllTenantScope()) {
            return "ALL_TENANT";
        }
        if (current.hasRegionScope()) {
            return "REGION";
        }
        return "STORE";
    }

    public String costFlag(TenantContext.CurrentUser current) {
        return current.canViewVehicleCost() ? "COST" : "NOCOST";
    }

    public boolean canViewAftersalesCost(TenantContext.CurrentUser current) {
        return current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_GM", "STORE_FINANCE",
                "AFTERSALES_MANAGER", "WAREHOUSE_KEEPER");
    }

    public String aftersalesCostFlag(TenantContext.CurrentUser current) {
        return canViewAftersalesCost(current) ? "PART_COST" : "NO_PART_COST";
    }

    public List<String> allowedOperatingTabs(TenantContext.CurrentUser current) {
        List<String> tabs = new ArrayList<>();
        if (current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "SALES_CONSULTANT")) {
            tabs.add("orders");
        }
        if (current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "AFTERSALES_MANAGER",
                "WAREHOUSE_KEEPER")) {
            tabs.add("inventory");
        }
        if (current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "SALES_CONSULTANT")) {
            tabs.add("customers");
        }
        if (!isSalesConsultantOnly(current) && current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE",
                "REGION_MANAGER", "STORE_GM", "STORE_FINANCE", "SALES_MANAGER",
                "AFTERSALES_MANAGER", "WAREHOUSE_KEEPER", "SERVICE_ADVISOR")) {
            tabs.add("aftersales");
        }
        if (current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE", "SALES_MANAGER", "SALES_CONSULTANT")) {
            tabs.add("crm");
        }
        return tabs;
    }

    public DateRange resolveDateRange(AnalyticsModels.AnalyticsFilter filter) {
        String period = filter == null ? null : filter.period();
        String startDate = filter == null ? null : filter.startDate();
        String endDate = filter == null ? null : filter.endDate();
        LocalDate start;
        LocalDate end;
        if (startDate != null && !startDate.isBlank() || endDate != null && !endDate.isBlank()) {
            if (startDate == null || startDate.isBlank() || endDate == null || endDate.isBlank()) {
                throw BizException.badRequest("startDate and endDate must be provided together");
            }
            try {
                start = LocalDate.parse(startDate.trim());
                end = LocalDate.parse(endDate.trim());
            } catch (DateTimeParseException ex) {
                throw BizException.badRequest("startDate and endDate must use YYYY-MM-DD");
            }
            if (end.isBefore(start)) {
                throw BizException.badRequest("endDate must not be before startDate");
            }
        } else {
            YearMonth month;
            try {
                month = YearMonth.parse(period == null || period.isBlank()
                        ? YearMonth.now().toString() : period.trim());
            } catch (DateTimeParseException ex) {
                throw BizException.badRequest("period must use YYYY-MM");
            }
            start = month.atDay(1);
            end = month.atEndOfMonth();
        }
        if (start.plusMonths(12).isBefore(end.plusDays(1))) {
            throw BizException.badRequest("Analytics date range must not exceed 12 months");
        }
        return new DateRange(start, end, YearMonth.from(start).toString());
    }

    /**
     * Returns the store predicate for scoped analytics. SELF users never read aggregate tables because
     * they are forced to their own sales consultant id in OLTP queries.
     */
    public Scope resolveScope(TenantContext.CurrentUser current, AnalyticsModels.AnalyticsFilter filter,
                              boolean finance) {
        String scopeType = effectiveScopeType(current);
        Long requestedStoreId = filter == null ? null : filter.storeId();
        if ("SELF".equals(scopeType)) {
            if (finance) {
                throw BizException.forbidden("Current role cannot view finance analytics");
            }
            return new Scope("SELF", null, List.of(current.currentStoreId()), current.userId());
        }
        if ("ALL_TENANT".equals(scopeType)) {
            if (requestedStoreId != null) {
                Long storeCount = storeQueries.countOpenStore(current.tenantId(), requestedStoreId);
                if (storeCount == null || storeCount == 0) {
                    throw BizException.forbidden("Store is outside the current tenant");
                }
                return new Scope("STORE", requestedStoreId, List.of(requestedStoreId), null);
            }
            List<Long> storeIds = storeQueries.listOpenStoreIds(current.tenantId());
            return new Scope("ALL_TENANT", null, storeIds, null);
        }
        if ("REGION".equals(scopeType)) {
            List<Long> allowed = current.permittedStoreIds();
            if (allowed.isEmpty()) {
                return new Scope("REGION", null, List.of(), null);
            }
            if (requestedStoreId != null) {
                if (!allowed.contains(requestedStoreId)) {
                    throw BizException.forbidden("Store is outside the current data scope");
                }
                return new Scope("STORE", requestedStoreId, List.of(requestedStoreId), null);
            }
            return new Scope("REGION", null, allowed, null);
        }
        long currentStoreId = current.currentStoreId();
        if (requestedStoreId != null && requestedStoreId != currentStoreId) {
            throw BizException.forbidden("Store is outside the current data scope");
        }
        return new Scope("STORE", currentStoreId, List.of(currentStoreId), null);
    }

    public record Scope(String type, Long selectedStoreId, List<Long> storeIds, Long selfConsultantId) {
        public boolean isSelf() {
            return "SELF".equals(type);
        }

        public boolean isAllTenant() {
            return "ALL_TENANT".equals(type);
        }
    }

    public SqlCondition storeCondition(Scope scope, String column) {
        if (scope.isSelf() || scope.storeIds().isEmpty()) {
            return new SqlCondition(" AND 1 = 0", List.of());
        }
        String placeholders = String.join(", ", java.util.Collections.nCopies(scope.storeIds().size(), "?"));
        return new SqlCondition(" AND " + column + " IN (" + placeholders + ")", new ArrayList<>(scope.storeIds()));
    }

    public SqlCondition storeOrTenantWideCondition(Scope scope, String column) {
        if (scope.storeIds().isEmpty()) {
            return new SqlCondition(" AND " + column + " = 0", List.of());
        }
        String placeholders = String.join(", ", java.util.Collections.nCopies(scope.storeIds().size(), "?"));
        return new SqlCondition(" AND (" + column + " = 0 OR " + column + " IN (" + placeholders + "))",
                new ArrayList<>(scope.storeIds()));
    }

    public SqlCondition selfCondition(Scope scope, String column) {
        return new SqlCondition(" AND " + column + " = ?", List.of(scope.selfConsultantId()));
    }

    public SqlCondition userCondition(long userId, String column) {
        return new SqlCondition(" AND " + column + " = ?", List.of(userId));
    }

    public String normalizedTimeCaliber(String value) {
        String caliber = value == null || value.isBlank() ? "DELIVERY" : value.trim().toUpperCase(Locale.ROOT);
        if (!List.of("DELIVERY", "ORDER").contains(caliber)) {
            throw BizException.badRequest("timeCaliber must be DELIVERY or ORDER");
        }
        return caliber;
    }

    public String normalizedMarginCaliber(String value) {
        String caliber = value == null || value.isBlank() ? "SNAPSHOT" : value.trim().toUpperCase(Locale.ROOT);
        if (!List.of("SNAPSHOT", "DYNAMIC").contains(caliber)) {
            throw BizException.badRequest("marginCaliber must be SNAPSHOT or DYNAMIC");
        }
        return caliber;
    }

    public Double ratio(long numerator, long denominator) {
        if (denominator == 0) {
            return null;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 6, RoundingMode.HALF_UP)
                .doubleValue();
    }

    public Double ratioNullable(Number numerator, Number denominator) {
        if (numerator == null || denominator == null || denominator.longValue() == 0) {
            return null;
        }
        return ratio(numerator.longValue(), denominator.longValue());
    }

    public Long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.longValue();
        }
        if (value instanceof Boolean bool) {
            return bool ? 1L : 0L;
        }
        return ((Number) value).longValue();
    }

    public LocalDateTime toDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value instanceof LocalDate date) {
            return date.atStartOfDay();
        }
        if (value instanceof Date date) {
            return date.toLocalDate().atStartOfDay();
        }
        return LocalDateTime.parse(value.toString().replace(' ', 'T'));
    }

    public LocalDate toDate(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDate date) {
            return date;
        }
        if (value instanceof Date date) {
            return date.toLocalDate();
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime().toLocalDate();
        }
        return LocalDate.parse(value.toString().substring(0, 10));
    }

    public String string(Object value) {
        return value == null ? null : value.toString();
    }

    public List<AnalyticsModels.MetricValue> emptyMetrics() {
        return new ArrayList<>();
    }
}
