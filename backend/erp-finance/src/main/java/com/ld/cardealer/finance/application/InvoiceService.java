package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.domain.InvoiceRecord;
import com.ld.cardealer.finance.infrastructure.InvoiceRecordMapper;
import com.ld.cardealer.finance.api.PayableReferenceResolver;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.port.VehiclePurchaseQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InvoiceService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "issuedAt", new DocumentTimeQuery.Field("issuedAt", "issued_at", DocumentTimeQuery.Kind.DATETIME),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME));

    private static final Set<String> STATUSES =
            Set.of("ISSUED", "VOIDED", "RED_DASHED", "REGISTERED");
    private static final Set<String> DIRECTIONS = Set.of("OUTPUT", "INPUT");

    public record InvoiceQuery(String direction, String bizType, String status, String accountingPeriod,
                               String keyword, String timeField, String startDate, String endDate,
                               String sortField, String sortOrder, Boolean withTotal) {
        public InvoiceQuery(String direction, String bizType, String status, String accountingPeriod,
                            String keyword, String timeField, String startDate, String endDate) {
            this(direction, bizType, status, accountingPeriod, keyword, timeField, startDate, endDate,
                    null, null, null);
        }

        public InvoiceQuery(String direction, String bizType, String status, String accountingPeriod,
                            String keyword, String timeField, String startDate, String endDate,
                            String sortField, String sortOrder) {
            this(direction, bizType, status, accountingPeriod, keyword, timeField, startDate, endDate,
                    sortField, sortOrder, null);
        }
    }

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "invoice_no", "invoice_no",
            "biz_type", "biz_type",
            "biz_id", "biz_id",
            "buyer_name", "buyer_name",
            "amount_cents", "amount_cents",
            "tax_cents", "tax_cents",
            "accounting_period", "accounting_period",
            "status", "status");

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
    private final DocumentExportService exportService;

    public InvoiceService(InvoiceRecordMapper invoiceRecordMapper, List<TaxInvoiceProvider> providers,
                          List<InvoiceSource> sources, VehiclePurchaseQuery vehiclePurchaseQuery,
                          AuditService auditService,
                          FinancePeriodGuard financePeriodGuard,
                          PayableReferenceResolver referenceResolver,
                          DocumentExportService exportService) {
        this.invoiceRecordMapper = invoiceRecordMapper;
        this.providers = providers;
        this.sources = sources.stream().collect(Collectors.toMap(InvoiceSource::bizType, Function.identity()));
        this.vehiclePurchaseQuery = vehiclePurchaseQuery;
        this.auditService = auditService;
        this.financePeriodGuard = financePeriodGuard;
        this.referenceResolver = referenceResolver;
        this.exportService = exportService;
    }

    public PageResult<Map<String, Object>> page(PageRequest pageRequest, InvoiceQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? count(current, filter) : 0L;
        List<Map<String, Object>> items = new ArrayList<>();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            QueryWrapper<InvoiceRecord> query = filterQuery(current, filter);
            FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                    SORT_COLUMNS, "created_at", false, "id", false);
            List<InvoiceRecord> records = invoiceRecordMapper.selectList(query
                    .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
            for (InvoiceRecord record : records) {
                items.add(toRow(record));
            }
        }
        Map<String, Object> summary = summary(current, filter, withTotal ? total : null);
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> export(InvoiceQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("direction", filter.direction());
        auditFilters.put("bizType", filter.bizType());
        auditFilters.put("status", filter.status());
        auditFilters.put("accountingPeriod", filter.accountingPeriod());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("FINANCE", "FIN_INVOICE_RECORD", "finance_invoices", auditFilters,
                List.of("发票号", "归属门店", "方向", "业务类型", "业务单据ID", "发票类型",
                        "发票代码", "购方/销方名称", "购方/销方税号", "不含税金额(元)", "税额(元)",
                        "含税总额(元)", "状态", "账期", "开票时间", "作废时间", "红冲时间",
                        "原发票ID", "归档引用", "创建时间"),
                (InvoiceRecord invoice) -> List.of(
                        FinanceQuerySupport.text(invoice.getInvoiceNo()),
                        invoice.getStoreId() == null ? "" : invoice.getStoreId(),
                        FinanceQuerySupport.text(invoice.getInvoiceDirection()),
                        FinanceQuerySupport.text(invoice.getBizType()),
                        invoice.getBizId() == null ? "" : invoice.getBizId(),
                        FinanceQuerySupport.text(invoice.getInvoiceType()),
                        FinanceQuerySupport.text(invoice.getInvoiceCode()),
                        FinanceQuerySupport.text(invoice.getBuyerName()),
                        FinanceQuerySupport.text(invoice.getBuyerTaxNo()),
                        FinanceQuerySupport.cents(invoice.getAmountCents()),
                        FinanceQuerySupport.cents(invoice.getTaxCents()),
                        FinanceQuerySupport.totalCents(invoice.getAmountCents(), invoice.getTaxCents()),
                        FinanceQuerySupport.text(invoice.getStatus()),
                        FinanceQuerySupport.text(invoice.getAccountingPeriod()),
                        FinanceQuerySupport.dateTime(invoice.getIssuedAt()),
                        FinanceQuerySupport.dateTime(invoice.getVoidedAt()),
                        FinanceQuerySupport.dateTime(invoice.getRedDashedAt()),
                        invoice.getOriginalInvoiceId() == null ? "" : invoice.getOriginalInvoiceId(),
                        FinanceQuerySupport.text(invoice.getArchiveRef()),
                        FinanceQuerySupport.dateTime(invoice.getCreatedAt())),
                () -> count(current, filter),
                (page, size) -> {
                    QueryWrapper<InvoiceRecord> query = filterQuery(current, filter);
                    FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                            SORT_COLUMNS, "created_at", false, "id", false);
                    return invoiceRecordMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                });
    }

    private long count(TenantContext.CurrentUser current, InvoiceQuery filter) {
        Long count = invoiceRecordMapper.selectCount(filterQuery(current, filter));
        return count == null ? 0L : count;
    }

    private Map<String, Object> summary(TenantContext.CurrentUser current, InvoiceQuery filter,
                                        Long total) {
        QueryWrapper<InvoiceRecord> query = baseQuery(current, filter)
                .select("COALESCE(SUM(amount_cents + tax_cents), 0) AS total_amount_cents",
                        "COALESCE(SUM(tax_cents), 0) AS total_tax_cents");
        List<Map<String, Object>> rows = invoiceRecordMapper.selectMaps(query);
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.getFirst();
        return FinanceQuerySupport.summary(total,
                "totalAmountCents", FinanceQuerySupport.longValue(row, "total_amount_cents"),
                "totalTaxCents", FinanceQuerySupport.longValue(row, "total_tax_cents"));
    }

    private QueryWrapper<InvoiceRecord> filterQuery(TenantContext.CurrentUser current, InvoiceQuery filter) {
        return baseQuery(current, filter);
    }

    private QueryWrapper<InvoiceRecord> baseQuery(TenantContext.CurrentUser current, InvoiceQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(),
                        TIME_FIELDS, "issuedAt");
        QueryWrapper<InvoiceRecord> query = new QueryWrapper<>();
        FinanceQuerySupport.applyTenantAndStoreScope(query, current);
        FinanceQuerySupport.applyStatus(query, filter.status(), STATUSES);
        String direction = FinanceQuerySupport.upperToNull(filter.direction());
        if (direction != null) {
            if (!DIRECTIONS.contains(direction)) {
                throw BizException.badRequest("Invalid direction: " + direction);
            }
            query.eq("invoice_direction", direction);
        }
        String bizType = FinanceQuerySupport.upperToNull(filter.bizType());
        if (bizType != null) {
            query.eq("biz_type", bizType);
        }
        String accountingPeriod = FinanceQuerySupport.trimToNull(filter.accountingPeriod());
        if (accountingPeriod != null) {
            query.eq("accounting_period", accountingPeriod);
        }
        String keyword = FinanceQuerySupport.trimToNull(filter.keyword());
        if (keyword != null) {
            Long numericId = FinanceQuerySupport.parseNumericId(keyword);
            query.and(w -> {
                w.like("invoice_no", keyword).or().like("buyer_name", keyword)
                        .or().like("external_invoice_no", keyword);
                if (numericId != null) {
                    w.or().eq("biz_id", numericId);
                }
            });
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("createdAt".equals(resolved.timeField())) {
                FinanceQuerySupport.applyDateTimeRange(query, resolved, "created_at");
            } else {
                FinanceQuerySupport.applyDateTimeRange(query, resolved, "issued_at");
            }
        }
        return query;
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
