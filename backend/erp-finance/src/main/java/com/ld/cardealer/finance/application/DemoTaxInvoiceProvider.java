package com.ld.cardealer.finance.application;

import org.springframework.stereotype.Component;

import java.time.YearMonth;

@Component
public class DemoTaxInvoiceProvider implements TaxInvoiceProvider {

    @Override
    public String code() {
        return "DEMO_TAX";
    }

    @Override
    public TaxInvoiceIssueResult issue(TaxInvoiceIssueCommand command) {
        String no = "DEMO-" + command.bizType() + "-" + command.bizId() + "-" + System.nanoTime();
        return new TaxInvoiceIssueResult(no, "demo://invoice/" + no);
    }

    @Override
    public TaxInvoiceActionResult redFlush(TaxInvoiceActionCommand command) {
        String no = "DEMO-RED-" + command.invoiceId() + "-" + System.nanoTime();
        return new TaxInvoiceActionResult(true, no, "demo://red/" + no, "ok");
    }

    @Override
    public TaxInvoiceActionResult voidInvoice(TaxInvoiceActionCommand command) {
        if (!YearMonth.now().toString().equals(command.originalPeriod())) {
            return new TaxInvoiceActionResult(false, null, null, "Cross-period invoice cannot be voided");
        }
        String no = "DEMO-VOID-" + command.invoiceId() + "-" + System.nanoTime();
        return new TaxInvoiceActionResult(true, no, "demo://void/" + no, "ok");
    }
}
