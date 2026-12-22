package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.finance.api.PayableReferenceResolver;
import com.ld.cardealer.aftersales.infrastructure.AftersalesQueryMapper;
import com.ld.cardealer.infra.port.PartCatalogQuery;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class AftersalesPayableReferenceResolver implements PayableReferenceResolver {

    private final AftersalesQueryMapper queryMapper;
    private final PartCatalogQuery partCatalogQuery;

    public AftersalesPayableReferenceResolver(AftersalesQueryMapper queryMapper,
                                              PartCatalogQuery partCatalogQuery) {
        this.queryMapper = queryMapper;
        this.partCatalogQuery = partCatalogQuery;
    }

    @Override
    public Map<Long, PayableReference> resolve(long tenantId, Collection<Long> receiptIds) {
        Map<Long, PayableReference> result = new LinkedHashMap<>();
        if (receiptIds == null || receiptIds.isEmpty()) {
            return result;
        }
        List<Map<String, Object>> rows = queryMapper.resolvePayableReceipts(tenantId, receiptIds);
        java.util.List<Long> supplierIds = rows.stream()
                .map(row -> row.get("supplier_id"))
                .filter(java.util.Objects::nonNull)
                .map(value -> ((Number) value).longValue())
                .distinct()
                .toList();
        Map<Long, String> supplierNames = partCatalogQuery.supplierNames(tenantId, supplierIds);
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
                    row.get("supplier_id") == null ? null
                            : supplierNames.get(((Number) row.get("supplier_id")).longValue())));
        }
        return result;
    }

    @Override
    public Long findStoreId(long tenantId, long receiptId) {
        return queryMapper.findReceiptStoreId(tenantId, receiptId);
    }
}
