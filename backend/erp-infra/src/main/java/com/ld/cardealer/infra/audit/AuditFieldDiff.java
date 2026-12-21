package com.ld.cardealer.infra.audit;

public record AuditFieldDiff(String field, String label, String before, String after) {

    public static AuditFieldDiff of(String field, String label, Object before, Object after) {
        return new AuditFieldDiff(field, label, stringValue(before), stringValue(after));
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
