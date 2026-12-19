package com.ld.cardealer.platform.application;

import com.ld.cardealer.infra.port.ActiveTenantQuery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class PlatformActiveTenantQuery implements ActiveTenantQuery {

    private final JdbcTemplate jdbcTemplate;

    public PlatformActiveTenantQuery(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Long> activeTenantIds() {
        return jdbcTemplate.queryForList(
                "SELECT id FROM plt_tenant WHERE status = 'ACTIVE' ORDER BY id", Long.class);
    }
}
