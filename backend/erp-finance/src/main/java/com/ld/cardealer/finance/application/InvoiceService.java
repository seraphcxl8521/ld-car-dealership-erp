package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.finance.domain.InvoiceRecord;
import com.ld.cardealer.finance.infrastructure.InvoiceRecordMapper;
import com.ld.cardealer.finance.api.PayableReferenceResolver;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.port.VehiclePurchaseQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InvoiceService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "issuedAt", new DocumentTimeQuery.Field("issuedAt", "issued_at", DocumentTimeQuery.Kind.DATETIME),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME));

    public record IssueRequest(String bizType, long bizId, String invoiceType, String buyerName,
                               String buyerTaxNo, String invoiceCode, BigDecimal taxRate,
                               String archiveRef, LocalDateTime issuedAt) {
    }

    public record ActionRequest(String reason) {
    }

    public record InputInvoiceRequest(String bizType, long bizId, String invoiceType,
                                      String invoiceCode, String invoiceNo, String sellerName,
                                      String sellerTaxNo, long amountCents, long taxCents,
                                      String archiveRef, LocalDateTime issuedAt) {
    }

    private final InvoiceRecordMapper invoiceRecordMapper;
    private final List<TaxInvoiceProvider> providers;
    private final Map<String, InvoiceSource> sources;
    private final VehiclePurchaseQuery vehiclePurchaseQuery;
    private final AuditService auditService;
    private final FinancePeriodGuard financePeriodGuard;
    private final PayableReferenceResolver referenceResolver;

    public InvoiceService(InvoiceRecordMapper invoiceRecordMapper, List<TaxInvoiceProvider> providers,
                          List<InvoiceSource> sources, VehiclePurchaseQuery vehiclePurchaseQuery,
                          AuditService auditService,
                          FinancePeriodGuard financePeriodGuard,
                          PayableReferenceResolver referenceResolver) {
        this.invoiceRecordMapper = invoiceRecordMapper;
        this.providers = providers;
        this.sources = sources.stream().collect(Collectors.toMap(InvoiceSource::bizType, Function.identity()));
        this.vehiclePurchaseQuery = vehiclePurchaseQuery;
        this.auditService = auditService;
        this.financePeriodGuard = financePeriodGuard;
        this.referenceResolver = referenceResolver;
    }

    public List<Map<String, Object>> list(String direction, String bizType, String status) {
        return list(direction, bizType, status, null, null, null);
    }

    public List<Map<String, Object>> list(String direction, String bizType, String status,
                                          String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS, "issuedAt");
        LambdaQueryWrapper<InvoiceRecord> query = new LambdaQueryWrapper<InvoiceRecord>()
                .eq(InvoiceRecord::getTenantId, current.tenantId())
                .orderByDesc(InvoiceRecord::getCreatedAt)
                .orderByDesc(InvoiceRecord::getId);
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")) {
            query.eq(InvoiceRecord::getStoreId, current.currentStoreId());
        }
        if (direction != null && !direction.isBlank()) {
            query.eq(InvoiceRecord::getInvoiceDirection, direction);
        }
        if (bizType != null && !bizType.isBlank()) {
            query.eq(InvoiceRecord::getBizType, bizType);
        }
        if (status != null && !status.isBlank()) {
            query.eq(InvoiceRecord::getStatus, status);
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("createdAt".equals(resolved.timeField())) {
                query.ge(InvoiceRecord::getCreatedAt, range.startInclusive())
                        .lt(InvoiceRecord::getCreatedAt, range.endExclusive());
            } else {
                query.ge(InvoiceRecord::getIssuedAt, range.startInclusive())
                        .lt(InvoiceRecord::getIssuedAt, range.endExclusive());
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (InvoiceRecord record : invoiceRecordMapper.selectList(query)) {
            result.add(toRow(record));
        }
        return result;
    }

    public Map<String, Object> detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        InvoiceRecord invoice = requireInvoice(current, id);
        return toRow(invoice);
    }

    public List<Map<String, Object>> byBiz(String bizType, long bizId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Map<String, Object>> result = new ArrayList<>();
        for (InvoiceRecord record : invoiceRecordMapper.selectList(
                new LambdaQueryWrapper<InvoiceRecord>()
                        .eq(InvoiceRecord::getTenantId, current.tenantId())
                        .eq(InvoiceRecord::getBizType, bizType)
                        .eq(InvoiceRecord::getBizId, bizId)
                        .orderByDesc(InvoiceRecord::getCreatedAt)
                        .orderByDesc(InvoiceRecord::getId))) {
            result.add(toRow(record));
        }
        return result;
    }

    @Transactional
    public Map<String, Object> issue(IssueRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        String bizType = requireText(request.bizType(), "bizType");
        InvoiceSource source = sources.get(bizType);
        if (source == null) {
            throw BizException.badRequest("Unsupported invoice business type: " + bizType);
        }
        Long bizStoreId = source.findStoreId(current.tenantId(), request.bizId());
        if (bizStoreId == null) {
            throw BizException.notFound("Business document not found");
        }
        boolean groupFinance = current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE");
        if (!groupFinance && !bizStoreId.equals(current.currentStoreId())) {
            throw BizException.notFound("Business document not found in the current store");
        }
        InvoiceSource.InvoiceSnapshot snapshot = source.snapshot(current.tenantId(),
                bizStoreId, request.bizId());
        if (!snapshot.issuable()) {
            throw BizException.conflict(snapshot.message() == null
                    ? "Business document is not ready for invoicing" : snapshot.message());
        }
        long storeId = bizStoreId;
        financePeriodGuard.requireOpen(storeId, YearMonth.now().toString());
        Long active = invoiceRecordMapper.selectCount(new LambdaQueryWrapper<InvoiceRecord>()
                .eq(InvoiceRecord::getTenantId, current.tenantId())
                .eq(InvoiceRecord::getBizType, bizType)
                .eq(InvoiceRecord::getBizId, request.bizId())
                .eq(InvoiceRecord::getInvoiceDirection, "OUTPUT")
                .eq(InvoiceRecord::getStatus, "ISSUED"));
        if (active != null && active > 0) {
            throw BizException.conflict("An ISSUED invoice already exists for this business document");
        }
        BigDecimal rate = request.taxRate() == null ? new BigDecimal("0.13") : request.taxRate();
        if (rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) >= 0) {
            throw BizException.badRequest("taxRate must be between 0 and 1");
        }
        long total = snapshot.totalCents();
        long amount = BigDecimal.valueOf(total)
                .divide(BigDecimal.ONE.add(rate), 0, RoundingMode.HALF_UP).longValueExact();
        long tax = total - amount;
        String invoiceType = request.invoiceType() == null || request.invoiceType().isBlank()
                ? ("VEHICLE_SALES".equals(bizType) ? "MOTOR_VEHICLE_UNIFIED" : "VAT_NORMAL")
                : request.invoiceType();
        TaxInvoiceProvider provider = providers.getFirst();
        TaxInvoiceProvider.TaxInvoiceIssueResult issued = provider.issue(
                new TaxInvoiceProvider.TaxInvoiceIssueCommand(invoiceType,
                        request.buyerName() == null ? snapshot.buyerName() : request.buyerName(),
                        request.buyerTaxNo() == null ? snapshot.buyerTaxNo() : request.buyerTaxNo(),
                        amount, tax, bizType, request.bizId()));
        LocalDateTime now = LocalDateTime.now();
        InvoiceRecord invoice = new InvoiceRecord();
        invoice.setId(IdWorker.getId());
        invoice.setTenantId(current.tenantId());
        invoice.setStoreId(storeId);
        invoice.setBizType(bizType);
        invoice.setBizId(request.bizId());
        invoice.setInvoiceType(invoiceType);
        invoice.setInvoiceCode(request.invoiceCode());
        invoice.setInvoiceNo(issued.externalInvoiceNo());
        invoice.setBuyerName(request.buyerName() == null ? snapshot.buyerName() : request.buyerName());
        invoice.setBuyerTaxNo(request.buyerTaxNo() == null ? snapshot.buyerTaxNo() : request.buyerTaxNo());
        invoice.setAmountCents(amount);
        invoice.setTaxCents(tax);
        invoice.setFileId(null);
        invoice.setStatus("ISSUED");
        invoice.setIssuedAt(request.issuedAt() == null ? now : request.issuedAt());
        invoice.setAccountingPeriod(YearMonth.now().toString());
        invoice.setCreatedAt(now);
        invoice.setUpdatedAt(now);
        invoice.setInvoiceDirection("OUTPUT");
        invoice.setProvider(provider.code());
        invoice.setExternalInvoiceNo(issued.externalInvoiceNo());
        invoice.setArchiveRef(request.archiveRef() == null ? issued.archiveRef() : request.archiveRef());
        invoiceRecordMapper.insert(invoice);
        auditService.record("WRITE", "OUTPUT_INVOICE_ISSUED", "INVOICE", invoice.getId(),
                snapshot.bizNo(), null, "Issued invoice " + invoice.getInvoiceNo(), "SUCCESS");
        return detail(invoice.getId());
    }

    @Transactional
    public Map<String, Object> redFlush(long invoiceId, ActionRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("Red-flush reason is required");
        }
        InvoiceRecord invoice = requireInvoice(current, invoiceId);
        if (!"OUTPUT".equals(invoice.getInvoiceDirection()) || !"ISSUED".equals(invoice.getStatus())) {
            throw BizException.conflict("Only an ISSUED output invoice can be red-flushed");
        }
        financePeriodGuard.requireOpen(invoice.getStoreId(), YearMonth.now().toString());
        TaxInvoiceProvider provider = providers.getFirst();
        TaxInvoiceProvider.TaxInvoiceActionResult result = provider.redFlush(
                new TaxInvoiceProvider.TaxInvoiceActionCommand(invoice.getId(),
                        invoice.getExternalInvoiceNo(), invoice.getInvoiceType(), request.reason(),
                        invoice.getAccountingPeriod()));
        if (!result.allowed()) {
            throw BizException.conflict(result.message());
        }
        invoice.setStatus("RED_DASHED");
        invoice.setRedDashedAt(LocalDateTime.now());
        invoice.setRedFlushReason(request.reason());
        invoice.setActionPeriod(YearMonth.now().toString());
        invoice.setExternalActionNo(result.externalActionNo());
        invoice.setUpdatedAt(LocalDateTime.now());
        invoiceRecordMapper.updateById(invoice);
        auditService.record("WRITE", "OUTPUT_INVOICE_RED_DASHED", "INVOICE", invoice.getId(),
                invoice.getInvoiceNo(), null, "Red-flushed: " + request.reason(), "SUCCESS");
        return detail(invoice.getId());
    }

    @Transactional
    public Map<String, Object> voidInvoice(long invoiceId, ActionRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("Void reason is required");
        }
        InvoiceRecord invoice = requireInvoice(current, invoiceId);
        if (!"OUTPUT".equals(invoice.getInvoiceDirection()) || !"ISSUED".equals(invoice.getStatus())) {
            throw BizException.conflict("Only an ISSUED output invoice can be voided");
        }
        financePeriodGuard.requireOpen(invoice.getStoreId(), YearMonth.now().toString());
        TaxInvoiceProvider provider = providers.getFirst();
        TaxInvoiceProvider.TaxInvoiceActionResult result = provider.voidInvoice(
                new TaxInvoiceProvider.TaxInvoiceActionCommand(invoice.getId(),
                        invoice.getExternalInvoiceNo(), invoice.getInvoiceType(), request.reason(),
                        invoice.getAccountingPeriod()));
        if (!result.allowed()) {
            throw BizException.conflict(result.message());
        }
        invoice.setStatus("VOIDED");
        invoice.setVoidedAt(LocalDateTime.now());
        invoice.setActionReason(request.reason());
        invoice.setActionPeriod(YearMonth.now().toString());
        invoice.setExternalActionNo(result.externalActionNo());
        invoice.setUpdatedAt(LocalDateTime.now());
        invoiceRecordMapper.updateById(invoice);
        auditService.record("WRITE", "OUTPUT_INVOICE_VOIDED", "INVOICE", invoice.getId(),
                invoice.getInvoiceNo(), null, "Voided: " + request.reason(), "SUCCESS");
        return detail(invoice.getId());
    }

    @Transactional
    public Map<String, Object> reissue(long invoiceId, ActionRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        InvoiceRecord original = requireInvoice(current, invoiceId);
        if (!"OUTPUT".equals(original.getInvoiceDirection())
                || !List.of("RED_DASHED", "VOIDED").contains(original.getStatus())) {
            throw BizException.conflict("Only a RED_DASHED or VOIDED invoice can be reissued");
        }
        InvoiceSource source = sources.get(original.getBizType());
        if (source == null) {
            throw BizException.badRequest("Unsupported invoice business type");
        }
        InvoiceSource.InvoiceSnapshot snapshot = source.snapshot(current.tenantId(),
                original.getStoreId(), original.getBizId());
        if (!snapshot.issuable()) {
            throw BizException.conflict(snapshot.message() == null
                    ? "Business document is not ready for reissue" : snapshot.message());
        }
        financePeriodGuard.requireOpen(original.getStoreId(), YearMonth.now().toString());
        Long active = invoiceRecordMapper.selectCount(new LambdaQueryWrapper<InvoiceRecord>()
                .eq(InvoiceRecord::getTenantId, current.tenantId())
                .eq(InvoiceRecord::getBizType, original.getBizType())
                .eq(InvoiceRecord::getBizId, original.getBizId())
                .eq(InvoiceRecord::getInvoiceDirection, "OUTPUT")
                .eq(InvoiceRecord::getStatus, "ISSUED"));
        if (active != null && active > 0) {
            throw BizException.conflict("An ISSUED invoice already exists for this business document");
        }
        long total = snapshot.totalCents();
        BigDecimal rate = original.getAmountCents() == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(original.getTaxCents())
                .divide(BigDecimal.valueOf(original.getAmountCents()), 6, RoundingMode.HALF_UP);
        long amount = BigDecimal.valueOf(total)
                .divide(BigDecimal.ONE.add(rate), 0, RoundingMode.HALF_UP).longValueExact();
        long tax = total - amount;
        TaxInvoiceProvider provider = providers.getFirst();
        TaxInvoiceProvider.TaxInvoiceIssueResult issued = provider.issue(
                new TaxInvoiceProvider.TaxInvoiceIssueCommand(original.getInvoiceType(),
                        original.getBuyerName(), original.getBuyerTaxNo(), amount, tax,
                        original.getBizType(), original.getBizId()));
        LocalDateTime now = LocalDateTime.now();
        InvoiceRecord invoice = new InvoiceRecord();
        invoice.setId(IdWorker.getId());
        invoice.setTenantId(current.tenantId());
        invoice.setStoreId(original.getStoreId());
        invoice.setBizType(original.getBizType());
        invoice.setBizId(original.getBizId());
        invoice.setInvoiceType(original.getInvoiceType());
        invoice.setInvoiceCode(original.getInvoiceCode());
        invoice.setInvoiceNo(issued.externalInvoiceNo());
        invoice.setBuyerName(original.getBuyerName());
        invoice.setBuyerTaxNo(original.getBuyerTaxNo());
        invoice.setAmountCents(amount);
        invoice.setTaxCents(tax);
        invoice.setStatus("ISSUED");
        invoice.setIssuedAt(now);
        invoice.setAccountingPeriod(YearMonth.now().toString());
        invoice.setCreatedAt(now);
        invoice.setUpdatedAt(now);
        invoice.setInvoiceDirection("OUTPUT");
        invoice.setOriginalInvoiceId(original.getId());
        invoice.setProvider(provider.code());
        invoice.setExternalInvoiceNo(issued.externalInvoiceNo());
        invoice.setArchiveRef(issued.archiveRef());
        invoiceRecordMapper.insert(invoice);
        auditService.record("WRITE", "OUTPUT_INVOICE_REISSUED", "INVOICE", invoice.getId(),
                snapshot.bizNo(), null, "Reissued from invoice " + original.getId(), "SUCCESS");
        return detail(invoice.getId());
    }

    @Transactional
    public Map<String, Object> registerInput(InputInvoiceRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        if (!List.of("PART_PURCHASE_RECEIPT", "VEHICLE_PURCHASE_RECEIPT",
                "VEHICLE_PURCHASE").contains(request.bizType())) {
            throw BizException.badRequest("Unsupported input invoice business type: " + request.bizType());
        }
        if (request.invoiceNo() == null || request.invoiceNo().isBlank()) {
            throw BizException.badRequest("invoiceNo is required");
        }
        Long duplicate = invoiceRecordMapper.selectCount(new LambdaQueryWrapper<InvoiceRecord>()
                .eq(InvoiceRecord::getTenantId, current.tenantId())
                .eq(InvoiceRecord::getInvoiceNo, request.invoiceNo()));
        if (duplicate != null && duplicate > 0) {
            throw BizException.conflict("Invoice number already exists");
        }
        Long receiptStoreId = referenceResolver.findStoreId(current.tenantId(), request.bizId());
        if (receiptStoreId == null && ("VEHICLE_PURCHASE_RECEIPT".equals(request.bizType())
                || "VEHICLE_PURCHASE".equals(request.bizType()))) {
            receiptStoreId = vehiclePurchaseQuery.findStoreId(current.tenantId(), request.bizId());
        }
        if (receiptStoreId == null) {
            throw BizException.notFound("Purchase receipt not found");
        }
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")
                && !receiptStoreId.equals(current.currentStoreId())) {
            throw BizException.notFound("Purchase receipt not found in the current store");
        }
        financePeriodGuard.requireOpen(receiptStoreId, YearMonth.now().toString());
        if (request.amountCents() < 0 || request.taxCents() < 0) {
            throw BizException.badRequest("Invoice amount and tax must be non-negative");
        }
        LocalDateTime now = LocalDateTime.now();
        InvoiceRecord invoice = new InvoiceRecord();
        invoice.setId(IdWorker.getId());
        invoice.setTenantId(current.tenantId());
        invoice.setStoreId(receiptStoreId);
        invoice.setBizType(request.bizType());
        invoice.setBizId(request.bizId());
        invoice.setInvoiceType(request.invoiceType() == null ? "VAT_SPECIAL" : request.invoiceType());
        invoice.setInvoiceCode(request.invoiceCode());
        invoice.setInvoiceNo(request.invoiceNo());
        invoice.setBuyerName(request.sellerName());
        invoice.setBuyerTaxNo(request.sellerTaxNo());
        invoice.setAmountCents(request.amountCents());
        invoice.setTaxCents(request.taxCents());
        invoice.setStatus("REGISTERED");
        invoice.setIssuedAt(request.issuedAt() == null ? now : request.issuedAt());
        invoice.setAccountingPeriod(YearMonth.now().toString());
        invoice.setCreatedAt(now);
        invoice.setUpdatedAt(now);
        invoice.setInvoiceDirection("INPUT");
        invoice.setProvider("MANUAL");
        invoice.setArchiveRef(request.archiveRef());
        invoiceRecordMapper.insert(invoice);
        auditService.record("WRITE", "INPUT_INVOICE_REGISTERED", "INVOICE", invoice.getId(),
                invoice.getInvoiceNo(), null, "Registered input invoice", "SUCCESS");
        return detail(invoice.getId());
    }

    private InvoiceRecord requireInvoice(TenantContext.CurrentUser current, long invoiceId) {
        InvoiceRecord invoice = invoiceRecordMapper.selectById(invoiceId);
        if (invoice == null || !invoice.getTenantId().equals(current.tenantId())
                || (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")
                && !invoice.getStoreId().equals(current.currentStoreId()))) {
            throw BizException.notFound("Invoice not found in the current store");
        }
        return invoice;
    }

    private void requireFinanceRole(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot manage invoices");
        }
    }

    private String requireText(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw BizException.badRequest(field + " is required");
        }
        return raw.trim();
    }

    private Map<String, Object> toRow(InvoiceRecord record) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", record.getId());
        row.put("tenant_id", record.getTenantId());
        row.put("store_id", record.getStoreId());
        row.put("biz_type", record.getBizType());
        row.put("biz_id", record.getBizId());
        row.put("invoice_type", record.getInvoiceType());
        row.put("invoice_code", record.getInvoiceCode());
        row.put("invoice_no", record.getInvoiceNo());
        row.put("buyer_name", record.getBuyerName());
        row.put("buyer_tax_no", record.getBuyerTaxNo());
        row.put("amount_cents", record.getAmountCents());
        row.put("tax_cents", record.getTaxCents());
        row.put("file_id", record.getFileId());
        row.put("status", record.getStatus());
        row.put("issued_at", record.getIssuedAt());
        row.put("voided_at", record.getVoidedAt());
        row.put("red_dashed_at", record.getRedDashedAt());
        row.put("accounting_period", record.getAccountingPeriod());
        row.put("created_at", record.getCreatedAt());
        row.put("invoice_direction", record.getInvoiceDirection());
        row.put("original_invoice_id", record.getOriginalInvoiceId());
        row.put("provider", record.getProvider());
        row.put("external_invoice_no", record.getExternalInvoiceNo());
        row.put("archive_ref", record.getArchiveRef());
        row.put("red_flush_reason", record.getRedFlushReason());
        row.put("action_reason", record.getActionReason());
        row.put("action_period", record.getActionPeriod());
        row.put("external_action_no", record.getExternalActionNo());
        row.put("updated_at", record.getUpdatedAt());
        return row;
    }
}
