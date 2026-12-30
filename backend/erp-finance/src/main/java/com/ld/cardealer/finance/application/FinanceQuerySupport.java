package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.cardealer.common.CsvExportWriter;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.infra.tenant.TenantContext;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class FinanceQuerySupport {

    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private FinanceQuerySupport() {
    }

    public static void applySort(QueryWrapper<?> query, String sortField, String sortOrder,
                                 Map<String, String> columns, String defaultColumn, boolean defaultAsc,
                                 String tieColumn, boolean tieAsc) {
        DocumentSort.Spec sort = DocumentSort.resolve(sortField, sortOrder, columns.keySet());
        if (sort == null) {
            query.orderBy(true, defaultAsc, defaultColumn);
            if (tieColumn != null) {
                query.orderBy(true, tieAsc, tieColumn);
            }
            return;
        }
        query.orderBy(true, sort.asc(), columns.get(sort.field()));
        if (tieColumn != null) {
            query.orderBy(true, sort.asc(), tieColumn);
        }
    }

    public static void applyTenantAndStoreScope(QueryWrapper<?> query, TenantContext.CurrentUser current) {
        query.eq("tenant_id", current.tenantId());
        if (current.hasAllTenantScope()) {
            return;
        }
        if (current.hasRegionScope()) {
            List<Long> stores = current.permittedStoreIds();
            if (stores.isEmpty()) {
                query.eq("store_id", -1L);
            } else {
                query.in("store_id", stores);
            }
            return;
        }
        query.eq("store_id", current.currentStoreId());
    }

    public static void applyStatus(QueryWrapper<?> query, String status, Set<String> allowed) {
        Set<String> statuses = PageRequest.parseStatuses(upperToNull(status), allowed);
        if (statuses.size() == 1) {
            query.eq("status", statuses.iterator().next());
        } else if (statuses.size() > 1) {
            query.in("status", statuses);
        }
    }

    public static void applyDateTimeRange(QueryWrapper<?> query, DocumentTimeQuery.Resolved resolved,
                                   String datetimeColumn) {
        DocumentTimeQuery.Range range = resolved.range();
        if (!range.hasBound()) {
            return;
        }
        query.ge(datetimeColumn, range.startInclusive()).lt(datetimeColumn, range.endExclusive());
    }

    public static void applyDateRange(QueryWrapper<?> query, DocumentTimeQuery.Resolved resolved,
                               String dateColumn) {
        DocumentTimeQuery.Range range = resolved.range();
        if (!range.hasBound()) {
            return;
        }
        query.ge(dateColumn, range.dateStart()).le(dateColumn, range.dateEnd());
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String upperToNull(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    public static Long parseNumericId(String keyword) {
        String trimmed = trimToNull(keyword);
        if (trimmed == null) {
            return null;
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static Map<String, Object> summary(Long totalCount, Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("totalCount", totalCount);
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        return map;
    }

    public static long longValue(Map<String, Object> row, String alias) {
        if (row == null) {
            return 0L;
        }
        Object value = row.get(alias);
        if (value == null) {
            value = row.get(alias.toLowerCase(Locale.ROOT));
        }
        if (value == null) {
            value = row.get(alias.toUpperCase(Locale.ROOT));
        }
        if (value == null) {
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(alias)) {
                    value = entry.getValue();
                    break;
                }
            }
        }
        return value instanceof Number number ? number.longValue() : 0L;
    }

    public static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    public static String date(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    public static String dateTime(LocalDateTime value) {
        return value == null ? "" : value.format(DATE_TIME);
    }

    public static String cents(Long value) {
        return value == null ? "" : CsvExportWriter.formatCents(value);
    }

    public static String totalCents(Long amountCents, Long taxCents) {
        if (amountCents == null && taxCents == null) {
            return "";
        }
        long amount = amountCents == null ? 0L : amountCents;
        long tax = taxCents == null ? 0L : taxCents;
        return CsvExportWriter.formatCents(amount + tax);
    }
}
