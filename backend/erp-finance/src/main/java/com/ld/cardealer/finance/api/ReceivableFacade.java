package com.ld.cardealer.finance.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.CsvExportWriter;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.application.FinanceQuerySupport;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.finance.infrastructure.ReceivableMapper;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ReceivableFacade {

    public static final Map<String, DocumentTimeQuery.Field> TIME_FIELDS = Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "dueDate", new DocumentTimeQuery.Field("dueDate", "due_date", DocumentTimeQuery.Kind.DATE),
            "paidAt", new DocumentTimeQuery.Field("paidAt", "paid_at", DocumentTimeQuery.Kind.DATETIME));

    private static final Set<String> STATUSES =
            Set.of("UNPAID", "PARTIAL_PAID", "PAID", "REFUNDED", "CLOSED");

    public record ReceivableQuery(String status, String bizType, Boolean overdueOnly, String keyword,
                                  String timeField, String startDate, String endDate,
                                  String sortField, String sortOrder, Boolean withTotal) {
        public ReceivableQuery(String status, String bizType, Boolean overdueOnly, String keyword,
                               String timeField, String startDate, String endDate) {
            this(status, bizType, overdueOnly, keyword, timeField, startDate, endDate, null, null, null);
        }

        public ReceivableQuery(String status, String bizType, Boolean overdueOnly, String keyword,
                               String timeField, String startDate, String endDate,
                               String sortField, String sortOrder) {
            this(status, bizType, overdueOnly, keyword, timeField, startDate, endDate,
                    sortField, sortOrder, null);
        }
    }

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "arNo", "ar_no",
            "bizType", "biz_type",
            "bizId", "biz_id",
            "payerName", "payer_name",
            "feeCategory", "fee_category",
            "receivableCents", "receivable_cents",
            "receivedCents", "received_cents",
            "unpaid", "(receivable_cents - received_cents)",
            "status", "status",
            "dueDate", "due_date");

    private final ReceivableMapper receivableMapper;
    private final DocumentExportService exportService;

    public ReceivableFacade(ReceivableMapper receivableMapper, DocumentExportService exportService) {
        this.receivableMapper = receivableMapper;
        this.exportService = exportService;
    }

    public Receivable createForOrder(long tenantId, long storeId, long orderId, long amountCents,
                                     String payerName, String feeCategory) {
        Receivable ar = new Receivable();
        ar.setId(IdWorker.getId());
        ar.setStoreId(storeId);
        ar.setArNo("AR-" + orderId + "-" + feeCategory);
        ar.setBizType("VEHICLE_SALES");
        ar.setBizId(orderId);
        ar.setPayerName(payerName);
        ar.setFeeCategory(feeCategory);
        ar.setReceivableCents(amountCents);
        ar.setReceivedCents(0L);
        ar.setStatus("UNPAID");
        ar.setDueDate(java.time.LocalDate.now().plusDays(30));
        ar.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(ar);
        return ar;
    }

    public Receivable createForFinanceOrder(long tenantId, long storeId, long orderId, long totalCents,
                                            long downPaymentCents, long loanCents, String payerName) {
        Receivable down = createForOrder(tenantId, storeId, orderId, downPaymentCents, payerName, "DOWN_PAYMENT");
        Receivable loan = new Receivable();
        loan.setId(IdWorker.getId());
        loan.setStoreId(storeId);
        loan.setArNo("AR-" + orderId + "-LOAN_BALANCE");
        loan.setBizType("VEHICLE_SALES");
        loan.setBizId(orderId);
        loan.setPayerName(payerName);
        loan.setFeeCategory("LOAN_BALANCE");
        loan.setReceivableCents(loanCents);
        loan.setReceivedCents(0L);
        loan.setStatus("UNPAID");
        loan.setDueDate(java.time.LocalDate.now().plusDays(30));
        loan.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(loan);
        return down;
    }

    public Receivable requireForStore(long tenantId, long storeId, long arId) {
        Receivable ar = receivableMapper.selectById(arId);
        if (ar == null || !ar.getTenantId().equals(tenantId) || !ar.getStoreId().equals(storeId)) {
            throw BizException.notFound("Receivable is not in the current store");
        }
        return ar;
    }

    public void close(long tenantId, long storeId, long arId) {
        receivableMapper.closeById(tenantId, storeId, arId);
    }

    public boolean isPaid(long tenantId, long storeId, long orderId) {
        Long count = receivableMapper.selectCount(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getBizType, "VEHICLE_SALES")
                .eq(Receivable::getBizId, orderId)
                .ne(Receivable::getStatus, "PAID"));
        return count == 0;
    }

    public List<Receivable> listForOrder(long tenantId, long storeId, long orderId) {
        return receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getBizType, "VEHICLE_SALES")
                .eq(Receivable::getBizId, orderId)
                .eq(Receivable::getStoreId, storeId)
                .orderByAsc(Receivable::getId));
    }

    public PageResult<Receivable> page(PageRequest pageRequest, ReceivableQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? count(current, filter) : 0L;
        List<Receivable> items = List.of();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            QueryWrapper<Receivable> query = filterQuery(current, filter);
            FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                    SORT_COLUMNS, "created_at", false, "id", false);
            items = receivableMapper.selectList(query
                    .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
        }
        Map<String, Object> summary = summary(current, filter, withTotal ? total : null);
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> export(ReceivableQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("status", filter.status());
        auditFilters.put("bizType", filter.bizType());
        auditFilters.put("overdueOnly", filter.overdueOnly());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("FINANCE", "FIN_RECEIVABLE", "finance_receivables", auditFilters,
                List.of("应收单号", "归属门店", "业务类型", "业务单据ID", "付款方", "费用类别",
                        "应收金额(元)", "已收金额(元)", "未收金额(元)", "状态", "到期日",
                        "结清时间", "创建时间"),
                (Receivable ar) -> List.of(
                        FinanceQuerySupport.text(ar.getArNo()),
                        ar.getStoreId() == null ? "" : ar.getStoreId(),
                        FinanceQuerySupport.text(ar.getBizType()),
                        ar.getBizId() == null ? "" : ar.getBizId(),
                        FinanceQuerySupport.text(ar.getPayerName()),
                        FinanceQuerySupport.text(ar.getFeeCategory()),
                        FinanceQuerySupport.cents(ar.getReceivableCents()),
                        FinanceQuerySupport.cents(ar.getReceivedCents()),
                        FinanceQuerySupport.cents(outstanding(ar)),
                        FinanceQuerySupport.text(ar.getStatus()),
                        FinanceQuerySupport.date(ar.getDueDate()),
                        FinanceQuerySupport.dateTime(ar.getPaidAt()),
                        FinanceQuerySupport.dateTime(ar.getCreatedAt())),
                () -> count(current, filter),
                (page, size) -> {
                    QueryWrapper<Receivable> query = filterQuery(current, filter);
                    FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                            SORT_COLUMNS, "created_at", false, "id", false);
                    return receivableMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                });
    }

    private long count(TenantContext.CurrentUser current, ReceivableQuery filter) {
        Long count = receivableMapper.selectCount(filterQuery(current, filter));
        return count == null ? 0L : count;
    }

    private Map<String, Object> summary(TenantContext.CurrentUser current, ReceivableQuery filter,
                                        Long total) {
        QueryWrapper<Receivable> query = baseQuery(current, filter)
                .select("COALESCE(SUM(receivable_cents), 0) AS total_receivable_cents",
                        "COALESCE(SUM(received_cents), 0) AS total_received_cents",
                        "COALESCE(SUM(receivable_cents - received_cents), 0) AS total_outstanding_cents");
        List<Map<String, Object>> rows = receivableMapper.selectMaps(query);
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.getFirst();
        return FinanceQuerySupport.summary(total,
                "totalReceivableCents", FinanceQuerySupport.longValue(row, "total_receivable_cents"),
                "totalReceivedCents", FinanceQuerySupport.longValue(row, "total_received_cents"),
                "totalOutstandingCents", FinanceQuerySupport.longValue(row, "total_outstanding_cents"));
    }

    private QueryWrapper<Receivable> filterQuery(TenantContext.CurrentUser current,
                                                 ReceivableQuery filter) {
        return baseQuery(current, filter);
    }

    private QueryWrapper<Receivable> baseQuery(TenantContext.CurrentUser current,
                                               ReceivableQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(),
                        TIME_FIELDS);
        QueryWrapper<Receivable> query = new QueryWrapper<>();
        FinanceQuerySupport.applyTenantAndStoreScope(query, current);
        FinanceQuerySupport.applyStatus(query, filter.status(), STATUSES);
        String bizType = FinanceQuerySupport.upperToNull(filter.bizType());
        if (bizType != null) {
            query.eq("biz_type", bizType);
        }
        if (Boolean.TRUE.equals(filter.overdueOnly())) {
            query.apply("due_date < CURRENT_DATE")
                    .in("status", List.of("UNPAID", "PARTIAL_PAID"));
        }
        String keyword = FinanceQuerySupport.trimToNull(filter.keyword());
        if (keyword != null) {
            Long numericId = FinanceQuerySupport.parseNumericId(keyword);
            query.and(w -> {
                w.like("ar_no", keyword).or().like("payer_name", keyword);
                if (numericId != null) {
                    w.or().eq("biz_id", numericId);
                }
            });
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "dueDate" -> FinanceQuerySupport.applyDateRange(query, resolved, "due_date");
                case "paidAt" -> FinanceQuerySupport.applyDateTimeRange(query, resolved, "paid_at");
                default -> FinanceQuerySupport.applyDateTimeRange(query, resolved, "created_at");
            }
        }
        return query;
    }

    private static long outstanding(Receivable ar) {
        long receivable = ar.getReceivableCents() == null ? 0L : ar.getReceivableCents();
        long received = ar.getReceivedCents() == null ? 0L : ar.getReceivedCents();
        return receivable - received;
    }

    public List<Receivable> syncOrderTotal(long tenantId, long storeId, long orderId,
                                           long newTotalCents) {
        if (newTotalCents <= 0) {
            throw BizException.badRequest("newTotalCents must be positive");
        }
        List<Receivable> receivables = listForOrder(tenantId, storeId, orderId);
        if (receivables.isEmpty()) {
            throw BizException.conflict("Sales order has no receivable to adjust");
        }
        long receivedTotal = receivables.stream().mapToLong(Receivable::getReceivedCents).sum();
        if (receivedTotal > newTotalCents) {
            throw BizException.conflict("Received amount exceeds the new sale price");
        }
        long currentTotal = receivables.stream().mapToLong(Receivable::getReceivableCents).sum();
        long delta = newTotalCents - currentTotal;
        if (delta == 0) {
            return receivables;
        }
        Receivable target = receivables.stream()
                .filter(receivable -> "BALANCE".equals(receivable.getFeeCategory()))
                .findFirst()
                .orElseGet(() -> receivables.stream()
                        .filter(receivable -> "LOAN_BALANCE".equals(receivable.getFeeCategory()))
                        .findFirst()
                        .orElse(receivables.getFirst()));
        long adjusted = target.getReceivableCents() + delta;
        if (adjusted < target.getReceivedCents()) {
            throw BizException.conflict("Received amount exceeds the new sale price");
        }
        target.setReceivableCents(adjusted);
        target.setStatus(adjusted == target.getReceivedCents() ? "PAID"
                : target.getReceivedCents() > 0 ? "PARTIAL_PAID" : "UNPAID");
        receivableMapper.updateById(target);
        return listForOrder(tenantId, storeId, orderId);
    }

    public List<Receivable> listByBiz(long tenantId, long storeId, String bizType, long bizId) {
        return receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getBizType, bizType)
                .eq(Receivable::getBizId, bizId)
                .eq(Receivable::getStoreId, storeId)
                .orderByAsc(Receivable::getId));
    }

    public Receivable createForTransfer(long tenantId, long storeId, long fromStoreId,
                                        long transferId, long amountCents) {
        Receivable ar = new Receivable();
        ar.setId(IdWorker.getId());
        ar.setStoreId(storeId);
        ar.setArNo("AR-TRANSFER-" + transferId);
        ar.setBizType("TRANSFER");
        ar.setBizId(transferId);
        ar.setPayerName("内部应收-门店" + fromStoreId);
        ar.setFeeCategory("INTERNAL_TRANSFER");
        ar.setReceivableCents(amountCents);
        ar.setReceivedCents(0L);
        ar.setStatus("UNPAID");
        ar.setDueDate(java.time.LocalDate.now().plusDays(30));
        ar.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(ar);
        return ar;
    }

    public Receivable createForWorkOrder(long tenantId, long storeId, long woId, String arNo,
                                         String payerName, long amountCents) {
        Receivable ar = new Receivable();
        ar.setId(IdWorker.getId());
        ar.setStoreId(storeId);
        ar.setArNo(arNo);
        ar.setBizType("WORK_ORDER");
        ar.setBizId(woId);
        ar.setPayerName(payerName);
        ar.setFeeCategory("AFTERSALES_SETTLE");
        ar.setReceivableCents(amountCents);
        ar.setReceivedCents(0L);
        ar.setStatus("UNPAID");
        ar.setDueDate(java.time.LocalDate.now().plusDays(30));
        ar.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(ar);
        return ar;
    }
}
