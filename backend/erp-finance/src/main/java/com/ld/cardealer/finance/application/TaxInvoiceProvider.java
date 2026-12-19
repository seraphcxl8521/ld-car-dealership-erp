package com.ld.cardealer.finance.application;

public interface TaxInvoiceProvider {

    String code();

    TaxInvoiceIssueResult issue(TaxInvoiceIssueCommand command);

    TaxInvoiceActionResult redFlush(TaxInvoiceActionCommand command);

    TaxInvoiceActionResult voidInvoice(TaxInvoiceActionCommand command);

    record TaxInvoiceIssueCommand(String invoiceType, String buyerName, String buyerTaxNo,
                                  long amountCents, long taxCents, String bizType, long bizId) {
    }

    record TaxInvoiceActionCommand(long invoiceId, String externalInvoiceNo, String invoiceType,
                                   String reason, String originalPeriod) {
    }

    record TaxInvoiceIssueResult(String externalInvoiceNo, String archiveRef) {
    }

    record TaxInvoiceActionResult(boolean allowed, String externalActionNo, String archiveRef, String message) {
    }
}
