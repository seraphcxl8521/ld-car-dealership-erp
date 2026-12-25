package com.ld.cardealer.finance.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.finance.api.VehicleMarginFacade;
import com.ld.cardealer.finance.application.AccountingPeriodService;
import com.ld.cardealer.finance.application.InvoiceService;
import com.ld.cardealer.finance.application.PaymentService;
import com.ld.cardealer.finance.application.PayableService;
import com.ld.cardealer.finance.application.ReconciliationService;
import com.ld.cardealer.finance.application.RefundService;
import com.ld.cardealer.finance.application.VoucherExportService;
import com.ld.cardealer.finance.domain.RefundOrder;
import com.ld.cardealer.finance.domain.AccountingPeriod;
import com.ld.cardealer.finance.domain.PaymentOrder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/finance")
public class PaymentController {

    private final PaymentService paymentService;
    private final AccountingPeriodService accountingPeriodService;
    private final VehicleMarginFacade vehicleMarginFacade;
    private final PayableService payableService;
    private final InvoiceService invoiceService;
    private final RefundService refundService;
    private final ReconciliationService reconciliationService;
    private final VoucherExportService voucherExportService;
    private final ReceivableFacade receivableFacade;

    public PaymentController(PaymentService paymentService, AccountingPeriodService accountingPeriodService,
                             VehicleMarginFacade vehicleMarginFacade, PayableService payableService,
                             InvoiceService invoiceService, RefundService refundService,
                             ReconciliationService reconciliationService,
                             VoucherExportService voucherExportService,
                             ReceivableFacade receivableFacade) {
        this.paymentService = paymentService;
        this.accountingPeriodService = accountingPeriodService;
        this.vehicleMarginFacade = vehicleMarginFacade;
        this.payableService = payableService;
        this.invoiceService = invoiceService;
        this.refundService = refundService;
        this.reconciliationService = reconciliationService;
        this.voucherExportService = voucherExportService;
        this.receivableFacade = receivableFacade;
    }

    @GetMapping("/cashier-queue")
    public ApiResponse<List<PaymentOrder>> queue(
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(paymentService.pendingCashierQueue(timeField, startDate, endDate));
    }

    @GetMapping("/payment-orders")
    public ApiResponse<List<PaymentOrder>> paymentOrders(
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(paymentService.listPaymentOrders(timeField, startDate, endDate));
    }

    @GetMapping("/payment-txns")
    public ApiResponse<List<com.ld.cardealer.finance.domain.PaymentTxn>> paymentTxns(
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(paymentService.listPaymentTxns(timeField, startDate, endDate));
    }

    @PostMapping("/transfers")
    public ApiResponse<PaymentOrder> createTransfer(
            @RequestBody PaymentService.CreateTransferRequest request) {
        return ApiResponse.ok(paymentService.createTransfer(request));
    }

    @PostMapping("/payments/{paymentOrderId}/confirm")
    public ApiResponse<PaymentOrder> confirm(@PathVariable long paymentOrderId) {
        return ApiResponse.ok(paymentService.confirm(paymentOrderId));
    }

    @PostMapping("/payments/{paymentOrderId}/reject")
    public ApiResponse<PaymentOrder> reject(@PathVariable long paymentOrderId,
                                            @RequestBody RejectRequest request) {
        return ApiResponse.ok(paymentService.reject(paymentOrderId,
                request == null ? null : request.reason()));
    }

    @PostMapping("/accounting-periods/{periodMonth}/close")
    public ApiResponse<AccountingPeriod> closePeriod(@PathVariable String periodMonth) {
        return ApiResponse.ok(accountingPeriodService.close(
                com.ld.cardealer.infra.tenant.TenantContext.storeId(), periodMonth));
    }

    @GetMapping("/accounting-periods")
    public ApiResponse<java.util.List<AccountingPeriod>> accountingPeriods(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String periodMonth,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(accountingPeriodService.listPeriods(
                status, timeField, startDate, endDate, periodMonth));
    }

    @PostMapping("/accounting-periods/{periodMonth}/reopen")
    public ApiResponse<AccountingPeriod> reopenPeriod(@PathVariable String periodMonth,
                                                      @RequestBody ReopenRequest request) {
        return ApiResponse.ok(accountingPeriodService.reopen(
                com.ld.cardealer.infra.tenant.TenantContext.storeId(), periodMonth, request.reason()));
    }

    @GetMapping("/vehicle-margin/{vehicleUnitId}")
    public ApiResponse<VehicleMarginFacade.MarginView> vehicleMargin(
            @PathVariable long vehicleUnitId,
            @RequestParam long revenueCents,
            @RequestParam String deliveryPeriod) {
        return ApiResponse.ok(vehicleMarginFacade.margin(vehicleUnitId, revenueCents, deliveryPeriod));
    }

    @GetMapping("/payables")
    public ApiResponse<List<java.util.Map<String, Object>>> payables(
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(payableService.list(timeField, startDate, endDate));
    }

    @GetMapping("/receivables")
    public ApiResponse<List<com.ld.cardealer.finance.domain.Receivable>> receivables(
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(receivableFacade.list(timeField, startDate, endDate));
    }

    @GetMapping("/payables/{id}")
    public ApiResponse<java.util.Map<String, Object>> payable(@PathVariable long id) {
        return ApiResponse.ok(payableService.detail(id));
    }

    @PostMapping("/payables/{id}/payments")
    public ApiResponse<java.util.Map<String, Object>> payPayable(
            @PathVariable long id, @RequestBody PayableService.PayablePaymentRequest request) {
        return ApiResponse.ok(payableService.recordPayment(id, request));
    }

    @GetMapping("/invoices")
    public ApiResponse<List<java.util.Map<String, Object>>> invoices(
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(invoiceService.list(direction, bizType, status, timeField, startDate, endDate));
    }

    @GetMapping("/invoices/{id}")
    public ApiResponse<java.util.Map<String, Object>> invoice(@PathVariable long id) {
        return ApiResponse.ok(invoiceService.detail(id));
    }

    @GetMapping("/invoices/by-biz")
    public ApiResponse<List<java.util.Map<String, Object>>> invoicesByBiz(
            @RequestParam String bizType, @RequestParam long bizId) {
        return ApiResponse.ok(invoiceService.byBiz(bizType, bizId));
    }

    @PostMapping("/invoices")
    public ApiResponse<java.util.Map<String, Object>> issueInvoice(
            @RequestBody InvoiceService.IssueRequest request) {
        return ApiResponse.ok(invoiceService.issue(request));
    }

    @PostMapping("/invoices/input")
    public ApiResponse<java.util.Map<String, Object>> registerInputInvoice(
            @RequestBody InvoiceService.InputInvoiceRequest request) {
        return ApiResponse.ok(invoiceService.registerInput(request));
    }

    @PostMapping("/invoices/{id}/red-flush")
    public ApiResponse<java.util.Map<String, Object>> redFlushInvoice(
            @PathVariable long id, @RequestBody InvoiceService.ActionRequest request) {
        return ApiResponse.ok(invoiceService.redFlush(id, request));
    }

    @PostMapping("/invoices/{id}/void")
    public ApiResponse<java.util.Map<String, Object>> voidInvoice(
            @PathVariable long id, @RequestBody InvoiceService.ActionRequest request) {
        return ApiResponse.ok(invoiceService.voidInvoice(id, request));
    }

    @PostMapping("/invoices/{id}/reissue")
    public ApiResponse<java.util.Map<String, Object>> reissueInvoice(
            @PathVariable long id, @RequestBody(required = false) InvoiceService.ActionRequest request) {
        return ApiResponse.ok(invoiceService.reissue(id, request));
    }

    public record ReopenRequest(String reason) {
    }

    public record RejectRequest(String reason) {
    }

    @GetMapping("/refunds")
    public ApiResponse<java.util.List<RefundOrder>> refunds(
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(refundService.list(timeField, startDate, endDate));
    }

    @GetMapping("/refunds/{id}")
    public ApiResponse<RefundOrder> refund(@PathVariable long id) {
        return ApiResponse.ok(refundService.findById(id));
    }

    @PostMapping("/refunds/{id}/disburse")
    public ApiResponse<RefundOrder> disburseRefund(@PathVariable long id,
                                                   @RequestBody(required = false) RefundDisburseRequest request) {
        return ApiResponse.ok(refundService.disburse(id, request == null ? null : request.extRefundNo()));
    }

    @PostMapping("/refunds/{id}/review")
    public ApiResponse<Void> reviewRefund(@PathVariable long id,
                                          @RequestBody(required = false) RefundReviewRequest request) {
        refundService.approveOrReject(id, request == null || !Boolean.FALSE.equals(request.approve()),
                request == null ? null : request.reason());
        return ApiResponse.ok(null);
    }

    @GetMapping("/reconciliation-batches")
    public ApiResponse<java.util.List<ReconciliationService.BatchView>> reconciliationBatches(
            @RequestParam(required = false) String billDate,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(reconciliationService.list(
                billDate == null || billDate.isBlank() ? null : java.time.LocalDate.parse(billDate), month,
                timeField, startDate, endDate));
    }

    @PostMapping("/reconciliation-batches")
    public ApiResponse<ReconciliationService.BatchView> createReconciliationBatch(
            @RequestBody ReconciliationService.CreateBatchRequest request) {
        return ApiResponse.ok(reconciliationService.createBatch(request));
    }

    @GetMapping("/reconciliation-batches/{id}")
    public ApiResponse<ReconciliationService.BatchView> reconciliationBatch(@PathVariable long id) {
        return ApiResponse.ok(reconciliationService.detail(id));
    }

    @PostMapping("/reconciliation-diffs/{id}/resolve")
    public ApiResponse<com.ld.cardealer.finance.domain.ReconciliationDiff> resolveReconciliationDiff(
            @PathVariable long id, @RequestBody(required = false) ReconciliationService.DiffActionRequest request) {
        return ApiResponse.ok(reconciliationService.resolveDiff(id, request));
    }

    @GetMapping("/exports/vouchers")
    public ResponseEntity<byte[]> exportVouchers(@RequestParam String period,
                                                 @RequestParam(defaultValue = "KINGDEE") String template) {
        byte[] csv = voucherExportService.exportVouchers(period, template);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"vouchers-" + period + "-" + template.toUpperCase() + ".csv\"");
        return ResponseEntity.ok().headers(headers).body(csv);
    }

    public record RefundDisburseRequest(String extRefundNo) {
    }

    public record RefundReviewRequest(Boolean approve, String reason) {
    }
}
