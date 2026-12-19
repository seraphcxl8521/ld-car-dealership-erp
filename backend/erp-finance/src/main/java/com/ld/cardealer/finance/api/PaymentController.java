package com.ld.cardealer.finance.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.finance.api.VehicleMarginFacade;
import com.ld.cardealer.finance.application.AccountingPeriodService;
import com.ld.cardealer.finance.application.PaymentService;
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

    public PaymentController(PaymentService paymentService, AccountingPeriodService accountingPeriodService,
                             VehicleMarginFacade vehicleMarginFacade) {
        this.paymentService = paymentService;
        this.accountingPeriodService = accountingPeriodService;
        this.vehicleMarginFacade = vehicleMarginFacade;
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

    public record ReopenRequest(String reason) {
    }
}
