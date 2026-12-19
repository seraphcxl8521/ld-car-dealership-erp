package com.ld.cardealer.finance.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.finance.api.VehicleMarginFacade;
import com.ld.cardealer.finance.application.AccountingPeriodService;
import com.ld.cardealer.finance.application.InvoiceService;
import com.ld.cardealer.finance.application.PaymentService;
import com.ld.cardealer.finance.application.PayableService;
import com.ld.cardealer.finance.domain.AccountingPeriod;
import com.ld.cardealer.finance.domain.PaymentOrder;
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

    public PaymentController(PaymentService paymentService, AccountingPeriodService accountingPeriodService,
                             VehicleMarginFacade vehicleMarginFacade, PayableService payableService,
                             InvoiceService invoiceService) {
        this.paymentService = paymentService;
        this.accountingPeriodService = accountingPeriodService;
        this.vehicleMarginFacade = vehicleMarginFacade;
        this.payableService = payableService;
        this.invoiceService = invoiceService;
    }

    @GetMapping("/cashier-queue")
    public ApiResponse<List<PaymentOrder>> queue() {
        return ApiResponse.ok(paymentService.pendingCashierQueue());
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

    @PostMapping("/accounting-periods/{periodMonth}/close")
    public ApiResponse<AccountingPeriod> closePeriod(@PathVariable String periodMonth) {
        return ApiResponse.ok(accountingPeriodService.close(
                com.ld.cardealer.infra.tenant.TenantContext.storeId(), periodMonth));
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
    public ApiResponse<List<java.util.Map<String, Object>>> payables() {
        return ApiResponse.ok(payableService.list());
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
            @RequestParam(required = false) String status) {
        return ApiResponse.ok(invoiceService.list(direction, bizType, status));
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
}
