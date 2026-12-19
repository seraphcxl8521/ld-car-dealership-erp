package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.finance.api.PayableReferenceResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class AftersalesPayableReferenceResolver implements PayableReferenceResolver {

    private final JdbcTemplate jdbcTemplate;

    public AftersalesPayableReferenceResolver(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Map<Long, PayableReference> resolve(long tenantId, Collection<Long> receiptIds) {
        Map<Long, PayableReference> result = new LinkedHashMap<>();
        if (receiptIds == null || receiptIds.isEmpty()) {
            return result;
        }
        String placeholders = String.join(",", receiptIds.stream().map(id -> "?").toList());
        List<Object> args = new java.util.ArrayList<>();
        args.add(tenantId);
        args.addAll(receiptIds);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT r.id, r.receipt_no, r.po_id, r.received_at,
                       o.po_no, o.purchase_scope, o.target_store_id,
                       s.supplier_name
                FROM aft_part_purchase_receipt r
                LEFT JOIN aft_part_purchase_order o ON o.id = r.po_id AND o.tenant_id = r.tenant_id
                LEFT JOIN mst_supplier s ON s.id = o.supplier_id AND s.tenant_id = o.tenant_id
                WHERE r.tenant_id = ? AND r.id IN (""" + placeholders + ")",
                args.toArray());
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            result.put(id, new PayableReference(
                    (String) row.get("receipt_no"),
                    row.get("po_id") == null ? null : ((Number) row.get("po_id")).longValue(),
                    (String) row.get("po_no"),
                    (String) row.get("purchase_scope"),
                    row.get("target_store_id") == null ? null
                            : ((Number) row.get("target_store_id")).longValue(),
                    row.get("received_at") == null ? null : row.get("received_at").toString(),
                    (String) row.get("supplier_name")));
        }
        return result;
    }

    @Override
    public Long findStoreId(long tenantId, long receiptId) {
        List<Long> stores = jdbcTemplate.queryForList("""
                SELECT store_id FROM aft_part_purchase_receipt
                WHERE tenant_id = ? AND id = ?
                """, Long.class, tenantId, receiptId);
        return stores.isEmpty() ? null : stores.getFirst();
    }
}
