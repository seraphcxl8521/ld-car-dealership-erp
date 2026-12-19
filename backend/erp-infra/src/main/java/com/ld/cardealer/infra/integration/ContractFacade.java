package com.ld.cardealer.infra.integration;

import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class ContractFacade {

    private final JdbcTemplate jdbcTemplate;

    public ContractFacade(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean hasSignedContractWithLatestSupplement(long storeId, long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT contract_type, sign_status
                FROM ext_esign_contract
                WHERE tenant_id = ? AND store_id = ? AND biz_type = 'VEHICLE_SALES' AND biz_id = ?
                ORDER BY created_at ASC
                """, current.tenantId(), storeId, orderId);
        if (rows.isEmpty()) {
            return false;
        }
        boolean hasMain = rows.stream().anyMatch(row -> "MAIN".equals(row.get("contract_type"))
                && "SIGNED".equals(row.get("sign_status")));
        if (!hasMain) {
            return false;
        }
        Map<String, Object> latestSupplement = rows.stream()
                .filter(row -> "SUPPLEMENT".equals(row.get("contract_type")))
                .reduce((first, second) -> second)
                .orElse(null);
        return latestSupplement == null || "SIGNED".equals(latestSupplement.get("sign_status"));
    }

    public void createSignedDemoContract(long tenantId, long storeId, long orderId,
                                         String orderNo, String vin) {
        String suffix = Long.toUnsignedString(orderId);
        jdbcTemplate.update("""
                        INSERT INTO ext_esign_contract
                        (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id,
                         provider, ext_flow_id, sign_status, signed_file_id, signed_at, created_at)
                        VALUES (?, ?, ?, ?, 'MAIN', 'VEHICLE_SALES', ?, 'DEMO_ESIGN',
                                NULL, 'SIGNED', NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                        """,
                com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(),
                tenantId, storeId, "CONTRACT-" + orderNo + "-" + suffix, orderId);
    }
}
