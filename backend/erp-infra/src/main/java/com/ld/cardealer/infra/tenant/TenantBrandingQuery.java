package com.ld.cardealer.infra.tenant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class TenantBrandingQuery {

    public record TenantBranding(String tenantName, String logoUrl, String themeColor) {
    }

    private final JdbcTemplate jdbcTemplate;

    public TenantBrandingQuery(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public TenantBranding branding(long tenantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT tenant_name, logo_url, theme_color
                FROM plt_tenant
                WHERE id = ?
                """, tenantId);
        if (rows.isEmpty()) {
            return new TenantBranding("", null, null);
        }
        Map<String, Object> row = rows.getFirst();
        String name = row.get("tenant_name") == null ? "" : row.get("tenant_name").toString();
        String logoUrl = row.get("logo_url") == null ? null : row.get("logo_url").toString();
        if (logoUrl != null && logoUrl.isBlank()) {
            logoUrl = null;
        }
        Object rawColor = row.get("theme_color");
        String color = rawColor == null ? null : rawColor.toString();
        return new TenantBranding(name, logoUrl, color);
    }
}
