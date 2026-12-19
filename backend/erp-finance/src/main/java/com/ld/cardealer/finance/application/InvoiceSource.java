package com.ld.cardealer.finance.application;

public interface InvoiceSource {

    String bizType();

    Long findStoreId(long tenantId, long bizId);

    InvoiceSnapshot snapshot(long tenantId, long storeId, long bizId);

    record InvoiceSnapshot(boolean issuable, long totalCents, String buyerName, String buyerTaxNo,
                           String bizNo, String message, Long storeId) {
    }
}
