package com.ld.cardealer.sales.api;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.infra.approval.ApprovalFacade;
import com.ld.cardealer.infra.integration.ContractFacade;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DeliveryGuardFacade {

    private final ReceivableFacade receivableFacade;
    private final ContractFacade contractFacade;
    private final ApprovalFacade approvalFacade;

    public DeliveryGuardFacade(ReceivableFacade receivableFacade, ContractFacade contractFacade,
                               ApprovalFacade approvalFacade) {
        this.receivableFacade = receivableFacade;
        this.contractFacade = contractFacade;
        this.approvalFacade = approvalFacade;
    }

    public record GuardResult(boolean certificateDeferred, boolean financeDeferred,
                              Long approvalInstanceId) {
    }

    public List<String> requiredExceptions(SalesOrder order, VehicleUnit unit) {
        List<String> required = new java.util.ArrayList<>();
        if ("FINANCE".equals(order.getPaymentMethod())) {
            TenantContext.CurrentUser current = TenantContext.require();
            List<Receivable> receivables = receivableFacade.listForOrder(
                    current.tenantId(), current.currentStoreId(), order.getId());
            receivables.stream()
                    .filter(ar -> "LOAN_BALANCE".equals(ar.getFeeCategory()) && !"PAID".equals(ar.getStatus()))
                    .findFirst()
                    .ifPresent(ar -> required.add("FINANCE_BALANCE"));
        }
        if (certificateDeferredOnly(unit)) {
            required.add("CERT_DEFERRED");
        }
        return required;
    }

    public boolean certificateDeferredOnly(VehicleUnit unit) {
        return !"IN_STORE".equals(unit.getCertStatus())
                && !"REDEEMED".equals(unit.getCertStatus())
                && !"HANDED_OVER".equals(unit.getCertStatus());
    }

    public GuardResult guardDelivery(SalesOrder order, VehicleUnit unit) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!"PASSED".equals(unit.getPdiStatus())) {
            throw BizException.conflict("PDI must pass before delivery");
        }
        if (!contractFacade.hasSignedContractWithLatestSupplement(current.currentStoreId(), order.getId())) {
            throw BizException.conflict("Main contract and latest supplement must be signed before delivery");
        }

        List<Receivable> receivables = receivableFacade.listForOrder(
                current.tenantId(), current.currentStoreId(), order.getId());
        if (receivables.isEmpty()) {
            throw BizException.conflict("Sales order has no receivable");
        }
        boolean full = !"FINANCE".equals(order.getPaymentMethod());
        boolean financeDeferred = false;
        if (full) {
            if (receivables.stream().anyMatch(ar -> !"PAID".equals(ar.getStatus()))) {
                throw BizException.conflict("All receivables must be PAID before delivery");
            }
        } else {
            List<Receivable> loanBalances = receivables.stream()
                    .filter(ar -> "LOAN_BALANCE".equals(ar.getFeeCategory())).toList();
            if (loanBalances.size() != 1) {
                throw BizException.conflict("Finance order must have exactly one LOAN_BALANCE receivable");
            }
            financeDeferred = !"PAID".equals(loanBalances.getFirst().getStatus());
            if (financeDeferred && order.getFinanceApprovalFileId() == null) {
                throw BizException.conflict("Finance approval document is required for FINANCE_BALANCE");
            }
            for (Receivable ar : receivables) {
                if ("LOAN_BALANCE".equals(ar.getFeeCategory()) && financeDeferred) {
                    continue;
                }
                if (!"PAID".equals(ar.getStatus())) {
                    throw BizException.conflict("Down payment and fees must be PAID before delivery");
                }
            }
        }

        boolean certificateDeferred = !"IN_STORE".equals(unit.getCertStatus())
                && !"REDEEMED".equals(unit.getCertStatus())
                && !"HANDED_OVER".equals(unit.getCertStatus());
        Long approvalId = null;
        if (financeDeferred || certificateDeferred) {
            ApprovalFacade.ApprovalResult approval = approvalFacade.findSpecialDelivery(
                    current.currentStoreId(), order.getId());
            if (approval == null || !approval.approved()) {
                throw BizException.conflict("SPECIAL_DELIVERY approval is required before delivery");
            }
            if (financeDeferred && !approval.exceptionTypes().contains("FINANCE_BALANCE")) {
                throw BizException.conflict("FINANCE_BALANCE approval is missing");
            }
            if (certificateDeferred && !approval.exceptionTypes().contains("CERT_DEFERRED")) {
                throw BizException.conflict("CERT_DEFERRED approval is missing");
            }
            approvalId = approval.instanceId();
        }
        if (!full && !"FINANCE".equals(order.getPaymentMethod())) {
            throw BizException.badRequest("Unsupported payment method");
        }
        return new GuardResult(certificateDeferred, financeDeferred, approvalId);
    }
}
