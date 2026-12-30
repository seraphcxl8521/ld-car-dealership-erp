package com.ld.cardealer.sales.application;

import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

public record SalesDocumentQuery(
        PageRequest page,
        String status,
        String keyword,
        Long salesConsultantId,
        String orderMode,
        String paymentMethod,
        String accountingPeriod,
        String timeField,
        String startDate,
        String endDate,
        String sortField,
        String sortOrder,
        Boolean withTotal
) {

    public static SalesDocumentQuery of(Integer page, Integer size, String status, String keyword,
                                        Long salesConsultantId, String orderMode,
                                        String paymentMethod, String timeField,
                                        String startDate, String endDate) {
        return of(page, size, status, keyword, salesConsultantId, orderMode, paymentMethod,
                timeField, startDate, endDate, null, null, null);
    }

    public static SalesDocumentQuery of(Integer page, Integer size, String status, String keyword,
                                        Long salesConsultantId, String orderMode,
                                        String paymentMethod, String timeField,
                                        String startDate, String endDate,
                                        String sortField, String sortOrder) {
        return of(page, size, status, keyword, salesConsultantId, orderMode, paymentMethod,
                timeField, startDate, endDate, sortField, sortOrder, null);
    }

    public static SalesDocumentQuery of(Integer page, Integer size, String status, String keyword,
                                        Long salesConsultantId, String orderMode,
                                        String paymentMethod, String timeField,
                                        String startDate, String endDate,
                                        String sortField, String sortOrder, Boolean withTotal) {
        return new SalesDocumentQuery(
                PageRequest.of(page, size),
                status,
                normalize(keyword),
                salesConsultantId,
                normalize(orderMode),
                normalize(paymentMethod),
                null,
                timeField,
                startDate,
                endDate,
                normalize(sortField),
                normalize(sortOrder),
                withTotal);
    }

    public static SalesDocumentQuery forDelivery(Integer page, Integer size, String keyword,
                                                 String accountingPeriod, String timeField,
                                                 String startDate, String endDate) {
        return forDelivery(page, size, keyword, accountingPeriod, timeField, startDate, endDate,
                null, null, null);
    }

    public static SalesDocumentQuery forDelivery(Integer page, Integer size, String keyword,
                                                 String accountingPeriod, String timeField,
                                                 String startDate, String endDate,
                                                 String sortField, String sortOrder) {
        return forDelivery(page, size, keyword, accountingPeriod, timeField, startDate, endDate,
                sortField, sortOrder, null);
    }

    public static SalesDocumentQuery forDelivery(Integer page, Integer size, String keyword,
                                                 String accountingPeriod, String timeField,
                                                 String startDate, String endDate,
                                                 String sortField, String sortOrder,
                                                 Boolean withTotal) {
        return new SalesDocumentQuery(
                PageRequest.of(page, size),
                null,
                normalize(keyword),
                null,
                null,
                null,
                normalize(accountingPeriod),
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

        public static TimeWindow resolve(String timeField, String startDate, String endDate,
                                         Map<String, DocumentTimeQuery.Field> fields,
                                         String defaultField) {
            DocumentTimeQuery.Resolved resolved =
                    DocumentTimeQuery.resolve(timeField, startDate, endDate, fields, defaultField);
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
