package com.ld.cardealer.common;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

public final class DocumentTimeQuery {

    public enum Kind {
        DATETIME,
        DATE
    }

    public record Field(String property, String column, Kind kind) {
    }

    public record Range(LocalDateTime startInclusive, LocalDateTime endExclusive,
                        LocalDate dateStart, LocalDate dateEnd) {

        public boolean hasBound() {
            return startInclusive != null || endExclusive != null
                    || dateStart != null || dateEnd != null;
        }
    }

    public record Resolved(String timeField, Field field, Range range) {
    }

    private DocumentTimeQuery() {
    }

    public static Resolved resolve(String requestedField, String startDate, String endDate,
                                   Map<String, Field> whitelist) {
        return resolve(requestedField, startDate, endDate, whitelist, "createdAt");
    }

    public static Resolved resolve(String requestedField, String startDate, String endDate,
                                   Map<String, Field> whitelist, String defaultField) {
        String fieldName = requestedField == null || requestedField.isBlank()
                ? defaultField : requestedField.trim();
        Field field = whitelist.get(fieldName);
        if (field == null) {
            throw BizException.badRequest("Unsupported timeField: " + fieldName);
        }
        boolean hasStart = startDate != null && !startDate.isBlank();
        boolean hasEnd = endDate != null && !endDate.isBlank();
        if (hasStart != hasEnd) {
            throw BizException.badRequest("startDate and endDate must be provided together");
        }
        if (!hasStart) {
            return new Resolved(fieldName, field, new Range(null, null, null, null));
        }
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(startDate.trim());
            end = LocalDate.parse(endDate.trim());
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("startDate and endDate must use YYYY-MM-DD");
        }
        if (end.isBefore(start)) {
            throw BizException.badRequest("endDate must not be before startDate");
        }
        if (field.kind() == Kind.DATE) {
            return new Resolved(fieldName, field, new Range(null, null, start, end));
        }
        return new Resolved(fieldName, field,
                new Range(start.atStartOfDay(), end.plusDays(1).atStartOfDay(), null, null));
    }

    public static void validateColumn(String column, String allowedPattern) {
        if (column == null || !column.matches(allowedPattern)) {
            throw new IllegalArgumentException("Unsupported time column: " + column);
        }
    }
}
