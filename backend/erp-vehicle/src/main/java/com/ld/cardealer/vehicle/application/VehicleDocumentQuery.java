package com.ld.cardealer.vehicle.application;

import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

public record VehicleDocumentQuery(
        PageRequest page,
        String status,
        String keyword,
        String direction,
        String timeField,
        String startDate,
        String endDate,
        String sortField,
        String sortOrder,
        Boolean withTotal
) {

    public static VehicleDocumentQuery of(Integer page, Integer size, String status, String keyword,
                                          String direction, String timeField, String startDate,
                                          String endDate) {
        return of(page, size, status, keyword, direction, timeField, startDate, endDate, null, null, null);
    }

    public static VehicleDocumentQuery of(Integer page, Integer size, String status, String keyword,
                                          String direction, String timeField, String startDate,
                                          String endDate, String sortField, String sortOrder) {
        return of(page, size, status, keyword, direction, timeField, startDate, endDate,
                sortField, sortOrder, null);
    }

    public static VehicleDocumentQuery of(Integer page, Integer size, String status, String keyword,
                                          String direction, String timeField, String startDate,
                                          String endDate, String sortField, String sortOrder,
                                          Boolean withTotal) {
        return new VehicleDocumentQuery(
                PageRequest.of(page, size),
                status,
                normalize(keyword),
                normalize(direction),
                timeField,
                startDate,
                endDate,
                normalize(sortField),
                normalize(sortOrder),
                withTotal);
    }

    public String likeKeyword() {
        return keyword == null ? null : "%" + keyword + "%";
    }

    public record TimeWindow(String field, LocalDateTime start, LocalDateTime end,
                             LocalDate dateStart, LocalDate dateEnd) {

        public static TimeWindow resolve(String timeField, String startDate, String endDate,
                                         Map<String, DocumentTimeQuery.Field> fields) {
            DocumentTimeQuery.Resolved resolved =
                    DocumentTimeQuery.resolve(timeField, startDate, endDate, fields);
            if (!resolved.range().hasBound()) {
                return new TimeWindow(resolved.timeField(), null, null, null, null);
            }
            return new TimeWindow(resolved.timeField(),
                    resolved.range().startInclusive(),
                    resolved.range().endExclusive(),
                    resolved.range().dateStart(),
                    resolved.range().dateEnd());
        }

        public LocalDateTime dateTimeStart(String name) {
            return name.equals(field) ? start : null;
        }

        public LocalDateTime dateTimeEnd(String name) {
            return name.equals(field) ? end : null;
        }

        public LocalDate dateStart(String name) {
            return name.equals(field) ? dateStart : null;
        }

        public LocalDate dateEnd(String name) {
            return name.equals(field) ? dateEnd : null;
        }
    }

    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
