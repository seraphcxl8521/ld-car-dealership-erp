package com.ld.cardealer.analytics.infrastructure.query;

import java.util.List;

public record SqlCondition(String clause, List<Object> args) {

    public SqlCondition {
        args = List.copyOf(args);
    }

    public static SqlCondition empty() {
        return new SqlCondition("", List.of());
    }
}
