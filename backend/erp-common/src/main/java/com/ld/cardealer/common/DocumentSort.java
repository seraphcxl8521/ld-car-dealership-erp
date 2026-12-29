package com.ld.cardealer.common;

import java.util.Set;

public final class DocumentSort {

    public record Spec(String field, boolean asc) {
    }

    private DocumentSort() {
    }

    public static Spec resolve(String sortField, String sortOrder, Set<String> allowedFields) {
        if (sortField == null || sortField.isBlank()) {
            return null;
        }
        String field = sortField.trim();
        if (allowedFields == null || !allowedFields.contains(field)) {
            throw BizException.badRequest("Unsupported sortField: " + field);
        }
        boolean asc = sortOrder != null && "asc".equalsIgnoreCase(sortOrder.trim());
        return new Spec(field, asc);
    }

    public static String field(Spec spec) {
        return spec == null ? null : spec.field();
    }

    public static boolean asc(Spec spec) {
        return spec != null && spec.asc();
    }
}
