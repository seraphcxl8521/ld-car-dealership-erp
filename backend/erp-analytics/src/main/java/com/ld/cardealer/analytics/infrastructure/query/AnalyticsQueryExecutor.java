package com.ld.cardealer.analytics.infrastructure.query;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Read-only JDBC helper for analytics queries. Tenant and data-permission predicates are always supplied
 * explicitly by the analytics services; this class never executes DML.
 */
@Component
public class AnalyticsQueryExecutor {

    private final JdbcTemplate jdbcTemplate;

    public AnalyticsQueryExecutor(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Map<String, Object>> query(String sql, Object... args) {
        return jdbcTemplate.queryForList(sql, args);
    }

    public <T> List<T> query(String sql, Class<T> type, Object... args) {
        return jdbcTemplate.queryForList(sql, type, args);
    }

    public Map<String, Object> queryForMap(String sql, Object... args) {
        return jdbcTemplate.queryForMap(sql, args);
    }

    public Long queryLong(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Long.class, args);
    }
}
