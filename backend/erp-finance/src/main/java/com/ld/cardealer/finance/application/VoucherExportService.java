package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.domain.PaymentTxn;
import com.ld.cardealer.finance.infrastructure.PaymentTxnMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;

@Service
public class VoucherExportService {

    private final PaymentTxnMapper paymentTxnMapper;
    private final AuditService auditService;

    public VoucherExportService(PaymentTxnMapper paymentTxnMapper, AuditService auditService) {
        this.paymentTxnMapper = paymentTxnMapper;
        this.auditService = auditService;
    }

    public byte[] exportVouchers(String period, String template) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot export finance vouchers");
        }
        YearMonth month;
        try {
            month = YearMonth.parse(period == null ? "" : period.trim());
        } catch (Exception ex) {
            throw BizException.badRequest("period must be YYYY-MM");
        }
        String normalizedTemplate = template == null ? "" : template.trim().toUpperCase();
        if (!"KINGDEE".equals(normalizedTemplate) && !"YONYOU".equals(normalizedTemplate)) {
            throw BizException.badRequest("template must be KINGDEE or YONYOU");
        }
        LambdaQueryWrapper<PaymentTxn> query = new LambdaQueryWrapper<PaymentTxn>()
                .eq(PaymentTxn::getTenantId, current.tenantId())
                .eq(PaymentTxn::getAccountingPeriod, month.toString())
                .orderByAsc(PaymentTxn::getOccurredAt)
                .orderByAsc(PaymentTxn::getId);
        boolean tenantWide = current.hasAllTenantScope();
        if (!tenantWide) {
            if (current.hasRegionScope()) {
                if (current.permittedStoreIds().isEmpty()) {
                    query.eq(PaymentTxn::getStoreId, -1L);
                } else {
                    query.in(PaymentTxn::getStoreId, current.permittedStoreIds());
                }
            } else {
                query.eq(PaymentTxn::getStoreId, current.currentStoreId());
            }
        }
        List<PaymentTxn> txns = paymentTxnMapper.selectList(query);
        StringBuilder csv = new StringBuilder("\uFEFF");
        if ("KINGDEE".equals(normalizedTemplate)) {
            csv.append("FDate,FVoucherGroupID,FExplanation,FAccountID,FAccountName,FDebit,FCredit,FCurrencyID,FExchangeRate\n");
            long group = 1;
            for (PaymentTxn txn : txns) {
                boolean incoming = "IN".equals(txn.getDirection());
                String amount = String.format(java.util.Locale.ROOT, "%.2f", txn.getAmountCents() / 100.0);
                csv.append(txn.getOccurredAt().toLocalDate()).append(',')
                        .append(group++).append(',')
                        .append("资金" + (incoming ? "收款" : "付款") + " " + txn.getTxnNo()).append(',')
                        .append(incoming ? "1002" : "2202").append(',')
                        .append(incoming ? "银行存款" : "应付/退款").append(',')
                        .append(incoming ? amount : "0.00").append(',')
                        .append(incoming ? "0.00" : amount).append(',')
                        .append("CNY,1\n");
                csv.append(txn.getOccurredAt().toLocalDate()).append(',')
                        .append(group++).append(',')
                        .append("资金" + (incoming ? "收款" : "付款") + " " + txn.getTxnNo()).append(',')
                        .append(incoming ? "1122" : "1002").append(',')
                        .append(incoming ? "应收账款" : "银行存款").append(',')
                        .append(incoming ? "0.00" : amount).append(',')
                        .append(incoming ? amount : "0.00").append(',')
                        .append("CNY,1\n");
            }
        } else {
            csv.append("凭证类别,制单日期,摘要,科目编码,科目名称,借方金额,贷方金额,币种\n");
            for (PaymentTxn txn : txns) {
                boolean incoming = "IN".equals(txn.getDirection());
                String amount = String.format(java.util.Locale.ROOT, "%.2f", txn.getAmountCents() / 100.0);
                String summary = "资金" + (incoming ? "收款" : "付款") + " " + txn.getTxnNo();
                csv.append("记账凭证,").append(txn.getOccurredAt().toLocalDate()).append(',')
                        .append(summary).append(',')
                        .append(incoming ? "1002" : "2202").append(',')
                        .append(incoming ? "银行存款" : "其他应付款").append(',')
                        .append(incoming ? amount : "0.00").append(',')
                        .append(incoming ? "0.00" : amount).append(",CNY\n");
                csv.append("记账凭证,").append(txn.getOccurredAt().toLocalDate()).append(',')
                        .append(summary).append(',')
                        .append(incoming ? "1122" : "1002").append(',')
                        .append(incoming ? "应收账款" : "银行存款").append(',')
                        .append(incoming ? "0.00" : amount).append(',')
                        .append(incoming ? amount : "0.00").append(",CNY\n");
            }
        }
        auditService.record("SENSITIVE_READ", "FINANCE_VOUCHER_EXPORTED", "VOUCHER_EXPORT", null,
                period + "-" + normalizedTemplate, null,
                "Exported " + txns.size() + " payment transactions with " + normalizedTemplate
                        + " template", "SUCCESS");
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }
}
