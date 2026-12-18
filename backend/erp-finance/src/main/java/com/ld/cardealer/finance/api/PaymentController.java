package com.ld.cardealer.finance.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.finance.application.PaymentService;
import com.ld.cardealer.finance.domain.PaymentOrder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/finance")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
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
}
