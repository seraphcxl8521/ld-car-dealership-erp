package com.ld.cardealer.infra.integration;

import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class ContractFacade {

    public static final Map<String, DocumentTimeQuery.Field> TIME_FIELDS = Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "signedAt", new DocumentTimeQuery.Field("signedAt", "signed_at", DocumentTimeQuery.Kind.DATETIME),
            "expiresAt", new DocumentTimeQuery.Field("expiresAt", "expires_at", DocumentTimeQuery.Kind.DATETIME));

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
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO ext_esign_contract
                        (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id,
                         provider, ext_flow_id, sign_status, signed_file_id, sent_at, signed_at, created_at)
                        VALUES (?, ?, ?, ?, 'MAIN', 'VEHICLE_SALES', ?, 'DEMO_ESIGN',
                                NULL, 'SIGNED', NULL, ?, ?, ?)
                        """,
                com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(),
                tenantId, storeId, "CONTRACT-" + orderNo + "-" + suffix, orderId, now, now, now);
    }

    public record ContractView(long id, String contractNo, String contractType, String signStatus,
                               String provider, Long signedFileId, LocalDateTime sentAt,
                               LocalDateTime signedAt, LocalDateTime expiresAt, LocalDateTime voidedAt,
                               LocalDateTime createdAt) {
    }

    public List<ContractView> listForBiz(long storeId, String bizType, long bizId) {
        return listForBiz(storeId, bizType, bizId, null, null, null);
    }

    public List<ContractView> listForBiz(long storeId, String bizType, long bizId,
                                         String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS);
        List<ContractView> contracts = jdbcTemplate.query("""
                        SELECT id, contract_no, contract_type, sign_status, provider, signed_file_id,
                               sent_at, signed_at, expires_at, voided_at, created_at
                        FROM ext_esign_contract
                        WHERE tenant_id = ? AND store_id = ? AND biz_type = ? AND biz_id = ?
                        ORDER BY created_at ASC, id ASC
                        """,
                (rs, rowNum) -> new ContractView(
                        rs.getLong("id"), rs.getString("contract_no"),
                        rs.getString("contract_type"), rs.getString("sign_status"),
                        rs.getString("provider"), rs.getObject("signed_file_id", Long.class),
                        rs.getTimestamp("sent_at") == null ? null
                                : rs.getTimestamp("sent_at").toLocalDateTime(),
                        rs.getTimestamp("signed_at") == null ? null
                                : rs.getTimestamp("signed_at").toLocalDateTime(),
                        rs.getTimestamp("expires_at") == null ? null
                                : rs.getTimestamp("expires_at").toLocalDateTime(),
                        rs.getTimestamp("voided_at") == null ? null
                                : rs.getTimestamp("voided_at").toLocalDateTime(),
                        rs.getTimestamp("created_at") == null ? null
                                : rs.getTimestamp("created_at").toLocalDateTime()),
                current.tenantId(), storeId, bizType, bizId);
        if (!resolved.range().hasBound()) {
            return contracts;
        }
        DocumentTimeQuery.Range range = resolved.range();
        return contracts.stream().filter(contract -> {
            LocalDateTime value = switch (resolved.timeField()) {
                case "signedAt" -> contract.signedAt();
                case "expiresAt" -> contract.expiresAt();
                default -> contract.createdAt();
            };
            return value != null && !value.isBefore(range.startInclusive())
                    && value.isBefore(range.endExclusive());
        }).toList();
    }

    public ContractView createDemoContract(long storeId, String bizType, long bizId,
                                           String contractType, String bizNo) {
        TenantContext.CurrentUser current = TenantContext.require();
        String ct = contractType == null ? "MAIN" : contractType;
        if (!"MAIN".equals(ct) && !"SUPPLEMENT".equals(ct)) {
            throw com.ld.cardealer.common.BizException.badRequest(
                    "contractType must be MAIN or SUPPLEMENT");
        }
        long id = com.baomidou.mybatisplus.core.toolkit.IdWorker.getId();
        String prefix = switch (bizType) {
            case "AFTERSALES_AUTH" -> "AFT-AUTH";
            default -> bizType;
        };
        String typeShort = "SUPPLEMENT".equals(ct) ? "SUP" : ct;
        String contractNo = prefix + "-" + bizNo + "-" + typeShort + "-" + Long.toUnsignedString(id);
        if (contractNo.length() > 64) {
            contractNo = contractNo.substring(0, 64);
        }
        jdbcTemplate.update("""
                        INSERT INTO ext_esign_contract
                        (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id,
                         provider, ext_flow_id, sign_status, signed_file_id, sent_at, signed_at,
                         expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 'DEMO_ESIGN', NULL, 'DRAFT', NULL, ?, NULL, ?, ?)
                        """,
                id, current.tenantId(), storeId, contractNo, ct, bizType, bizId,
                LocalDateTime.now(), LocalDateTime.now().plusDays(7), LocalDateTime.now());
        return new ContractView(id, contractNo, ct, "DRAFT", "DEMO_ESIGN", null,
                LocalDateTime.now(), null, LocalDateTime.now().plusDays(7), null, LocalDateTime.now());
    }

    public boolean hasSignedContract(long storeId, String bizType, long bizId, String contractType) {
        return listForBiz(storeId, bizType, bizId).stream()
                .anyMatch(c -> contractType.equals(c.contractType()) && "SIGNED".equals(c.signStatus()));
    }

    public ContractView signLatestDemoContract(long storeId, String bizType, long bizId,
                                               String contractType) {
        List<ContractView> contracts = listForBiz(storeId, bizType, bizId).stream()
                .filter(c -> contractType.equals(c.contractType()))
                .toList();
        if (contracts.isEmpty()) {
            throw com.ld.cardealer.common.BizException.notFound("Contract not found");
        }
        ContractView latest = contracts.getLast();
        if ("VOIDED".equals(latest.signStatus()) || "REJECTED".equals(latest.signStatus())
                || "EXPIRED".equals(latest.signStatus())) {
            throw com.ld.cardealer.common.BizException.conflict(
                    "Contract is " + latest.signStatus() + " and cannot be signed");
        }
        if (!"SIGNED".equals(latest.signStatus())) {
            LocalDateTime now = LocalDateTime.now();
            jdbcTemplate.update("""
                            UPDATE ext_esign_contract
                            SET sign_status = 'SIGNED', sent_at = COALESCE(sent_at, ?), signed_at = ?
                            WHERE tenant_id = ? AND id = ?
                            """,
                    now, now, TenantContext.tenantId(), latest.id());
            return new ContractView(latest.id(), latest.contractNo(), latest.contractType(),
                    "SIGNED", latest.provider(), latest.signedFileId(),
                    latest.sentAt() == null ? now : latest.sentAt(), now, latest.expiresAt(),
                    latest.voidedAt(), latest.createdAt());
        }
        return latest;
    }

    public ContractView voidLatestDemoContract(long storeId, String bizType, long bizId,
                                               String contractType) {
        List<ContractView> contracts = listForBiz(storeId, bizType, bizId).stream()
                .filter(c -> contractType.equals(c.contractType()))
                .toList();
        if (contracts.isEmpty()) {
            throw com.ld.cardealer.common.BizException.notFound("Contract not found");
        }
        ContractView latest = contracts.getLast();
        if ("SIGNED".equals(latest.signStatus())) {
            throw com.ld.cardealer.common.BizException.conflict("Signed contract cannot be voided");
        }
        if ("VOIDED".equals(latest.signStatus())) {
            return latest;
        }
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        UPDATE ext_esign_contract
                        SET sign_status = 'VOIDED', voided_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """,
                now, TenantContext.tenantId(), latest.id());
        return new ContractView(latest.id(), latest.contractNo(), latest.contractType(),
                "VOIDED", latest.provider(), latest.signedFileId(),
                latest.sentAt(), latest.signedAt(), latest.expiresAt(), now, latest.createdAt());
    }
}
