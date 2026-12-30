package com.ld.cardealer.finance.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.application.AccountingPeriodService;
import com.ld.cardealer.finance.application.InvoiceService;
import com.ld.cardealer.finance.application.PaymentService;
import com.ld.cardealer.finance.application.PayableService;
import com.ld.cardealer.finance.application.ReconciliationService;
import com.ld.cardealer.finance.application.RefundService;
import com.ld.cardealer.finance.application.VoucherExportService;
import com.ld.cardealer.finance.domain.AccountingPeriod;
import com.ld.cardealer.finance.domain.PaymentOrder;
import com.ld.cardealer.finance.domain.PaymentTxn;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.finance.domain.RefundOrder;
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
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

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
    public ApiResponse<PageResult<PaymentOrder>> paymentOrders(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String payChannel,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(paymentService.pagePaymentOrders(PageRequest.of(page, size),
                new PaymentService.PaymentOrderQuery(status, payChannel, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/payment-orders/export")
    public ResponseEntity<StreamingResponseBody> exportPaymentOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String payChannel,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return paymentService.exportPaymentOrders(new PaymentService.PaymentOrderQuery(status,
                payChannel, keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/payment-txns")
    public ApiResponse<PageResult<PaymentTxn>> paymentTxns(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String payChannel,
            @RequestParam(required = false) String accountingPeriod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(paymentService.pagePaymentTxns(PageRequest.of(page, size),
                new PaymentService.PaymentTxnQuery(direction, payChannel, accountingPeriod,
                        keyword, timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/payment-txns/export")
    public ResponseEntity<StreamingResponseBody> exportPaymentTxns(
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String payChannel,
            @RequestParam(required = false) String accountingPeriod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return paymentService.exportPaymentTxns(new PaymentService.PaymentTxnQuery(direction,
                payChannel, accountingPeriod, keyword, timeField, startDate, endDate, sortField, sortOrder));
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
    public ApiResponse<PageResult<AccountingPeriod>> accountingPeriods(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String periodMonth,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(accountingPeriodService.pagePeriods(PageRequest.of(page, size),
                new AccountingPeriodService.PeriodQuery(status, periodMonth, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/accounting-periods/export")
    public ResponseEntity<StreamingResponseBody> exportAccountingPeriods(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String periodMonth,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return accountingPeriodService.exportPeriods(new AccountingPeriodService.PeriodQuery(
                status, periodMonth, keyword, timeField, startDate, endDate, sortField, sortOrder));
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
    public ApiResponse<PageResult<Map<String, Object>>> payables(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) Boolean overdueOnly,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(payableService.page(PageRequest.of(page, size),
                new PayableService.PayableQuery(status, supplierId, overdueOnly, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/payables/export")
    public ResponseEntity<StreamingResponseBody> exportPayables(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) Boolean overdueOnly,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return payableService.export(new PayableService.PayableQuery(status, supplierId,
                overdueOnly, keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/receivables")
    public ApiResponse<PageResult<Receivable>> receivables(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) Boolean overdueOnly,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(receivableFacade.page(PageRequest.of(page, size),
                new ReceivableFacade.ReceivableQuery(status, bizType, overdueOnly, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/receivables/export")
    public ResponseEntity<StreamingResponseBody> exportReceivables(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) Boolean overdueOnly,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return receivableFacade.export(new ReceivableFacade.ReceivableQuery(status, bizType,
                overdueOnly, keyword, timeField, startDate, endDate, sortField, sortOrder));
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
    public ApiResponse<PageResult<Map<String, Object>>> invoices(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String accountingPeriod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(invoiceService.page(PageRequest.of(page, size),
                new InvoiceService.InvoiceQuery(direction, bizType, status, accountingPeriod,
                        keyword, timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/invoices/export")
    public ResponseEntity<StreamingResponseBody> exportInvoices(
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String accountingPeriod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return invoiceService.export(new InvoiceService.InvoiceQuery(direction, bizType, status,
                accountingPeriod, keyword, timeField, startDate, endDate, sortField, sortOrder));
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
    public ApiResponse<PageResult<RefundOrder>> refunds(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(refundService.page(PageRequest.of(page, size),
                new RefundService.RefundQuery(status, bizType, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/refunds/export")
    public ResponseEntity<StreamingResponseBody> exportRefunds(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return refundService.export(new RefundService.RefundQuery(status, bizType, keyword,
                timeField, startDate, endDate, sortField, sortOrder));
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
    public ApiResponse<PageResult<ReconciliationService.BatchView>> reconciliationBatches(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String billDate,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(reconciliationService.page(PageRequest.of(page, size),
                new ReconciliationService.ReconciliationQuery(status, parseBillDate(billDate), month,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/reconciliation-batches/export")
    public ResponseEntity<StreamingResponseBody> exportReconciliationBatches(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String billDate,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return reconciliationService.export(new ReconciliationService.ReconciliationQuery(status,
                parseBillDate(billDate), month, timeField, startDate, endDate, sortField, sortOrder));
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

    private LocalDate parseBillDate(String billDate) {
        if (billDate == null || billDate.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(billDate.trim());
        } catch (Exception ex) {
            throw BizException.badRequest("billDate must use YYYY-MM-DD");
        }
    }
}
