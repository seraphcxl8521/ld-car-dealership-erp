package com.ld.cardealer.infra.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditRequestContext;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.RateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentExportServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-25T04:05:06Z"), ZoneId.of("Asia/Shanghai"));

    private RecordingAuditService auditService;
    private RateLimiter rateLimiter;
    private TenantContext.CurrentUser currentUser;

    @BeforeEach
    void setUp() {
        auditService = new RecordingAuditService();
        rateLimiter = new TestRateLimiter();
        currentUser = new TenantContext.CurrentUser(
                1001L, 3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT"));
        TenantContext.set(currentUser);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AuditRequestContext.clear();
    }

    @Test
    void rejectsEmptyDatasetWithAudit() {
        DocumentExportService service = newService(properties(100, 2, 30, 100));

        assertThatThrownBy(() -> service.export(
                "SALES", "SALES_ORDER", Map.of("status", "SIGNED"),
                List.of("订单号"), row -> List.of("SO-1"),
                () -> 0L, (page, size) -> List.of()))
                .isInstanceOf(BizException.class)
                .hasMessage("当前筛选条件下无可导出数据")
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(400);

        assertThat(auditService.entries).hasSize(1);
        AuditEntry entry = auditService.entries.getFirst();
        assertThat(entry.result()).isEqualTo("FAIL");
        assertThat(entry.category()).isEqualTo("EXPORT");
        assertThat(entry.action()).isEqualTo("EXPORT");
        assertThat(entry.targetType()).isEqualTo("SALES_ORDER");
        assertThat(entry.riskLevel()).isEqualTo("HIGH");
        assertThat(entry.summary()).contains("actionType=EXPORT", "module=SALES",
                "documentType=SALES_ORDER", "filters={\"status\":\"SIGNED\"}",
                "rows=0", "total=0", "reason=no-exportable-data");
        assertThat(entry.requiresNew()).isTrue();
    }

    @Test
    void rejectsDatasetOverMaxRowsWithActualCountAndLimit() {
        DocumentExportService service = newService(properties(2, 2, 30, 100));

        assertThatThrownBy(() -> service.export(
                "SALES", "SALES_ORDER", Map.of("keyword", "test"),
                List.of("订单号"), row -> List.of("SO-1"),
                () -> 5L, (page, size) -> List.of()))
                .isInstanceOf(BizException.class)
                .hasMessage("当前筛选共 5 条，超过单次最大导出上限 2 条，请缩小时间或条件范围后重试");

        assertThat(auditService.entries).hasSize(1);
        AuditEntry entry = auditService.entries.getFirst();
        assertThat(entry.result()).isEqualTo("FAIL");
        assertThat(entry.summary()).contains("total=5", "reason=max-rows-exceeded");
    }

    @Test
    void streamsBatchesWithBomHeadersFlushAndSuccessAudit() throws Exception {
        DocumentExportService service = newService(properties(10, 2, 30, 100));
        List<String> requestedBatches = new ArrayList<>();
        BiFunction<Integer, Integer, List<String>> fetcher = (page, size) -> {
            requestedBatches.add(page + ":" + size);
            return switch (page) {
                case 1 -> List.of("SO-1", "SO-2");
                case 2 -> List.of("SO-3");
                default -> List.of();
            };
        };

        ResponseEntity<StreamingResponseBody> response = service.export(
                "SALES", "SALES_ORDER", null,
                Map.of("keyword", "A,B", "status", "SIGNED"),
                List.of("订单号", "备注"),
                row -> List.of(row, "=CMD()"),
                () -> 3L,
                fetcher);

        assertThat(response.getHeaders().getContentType().toString())
                .isEqualTo("text/csv;charset=UTF-8");
        assertThat(response.getHeaders().getContentDisposition().getFilename())
                .isEqualTo("SALES_ORDER_20261225_120506.csv");
        assertThat(response.getHeaders().getFirst("Content-Disposition"))
                .startsWith("attachment; filename=\"SALES_ORDER_20261225_120506.csv\"");

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        response.getBody().writeTo(output);
        String csv = new String(output.toByteArray(), StandardCharsets.UTF_8);
        assertThat(output.toByteArray()[0]).isEqualTo((byte) 0xEF);
        assertThat(csv).isEqualTo("\uFEFF订单号,备注\r\nSO-1,'=CMD()\r\nSO-2,'=CMD()\r\nSO-3,'=CMD()\r\n");
        assertThat(requestedBatches).containsExactly("1:2", "2:2");

        assertThat(auditService.entries).hasSize(1);
        AuditEntry entry = auditService.entries.getFirst();
        assertThat(entry.result()).isEqualTo("SUCCESS");
        assertThat(entry.summary()).contains("rows=3", "total=3", "result=SUCCESS");
        assertThat(entry.summary()).contains("\"keyword\":\"A,B\"", "\"status\":\"SIGNED\"");
        assertThat(TenantContext.peek()).isEqualTo(currentUser);
    }

    @Test
    void stopsAtTotalEvenWhenLastBatchReturnsMoreRows() throws Exception {
        DocumentExportService service = newService(properties(10, 2, 30, 100));

        ResponseEntity<StreamingResponseBody> response = service.export(
                "SALES", "SALES_ORDER", null,
                List.of("订单号"),
                row -> List.of(row),
                () -> 2L,
                (page, size) -> List.of("SO-1", "SO-2", "SO-3"));

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        response.getBody().writeTo(output);
        String csv = new String(output.toByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).contains("SO-1", "SO-2").doesNotContain("SO-3");
        assertThat(auditService.entries.getFirst().summary()).contains("rows=2", "total=2");
    }

    @Test
    void auditsStreamFailureWhenPageFetcherThrows() {
        DocumentExportService service = newService(properties(10, 2, 30, 100));
        ResponseEntity<StreamingResponseBody> response = service.export(
                "SALES", "SALES_ORDER", null,
                List.of("订单号"),
                row -> List.of(row),
                () -> 3L,
                (page, size) -> {
                    if (page == 2) {
                        throw new IllegalStateException("db down");
                    }
                    return List.of("SO-1", "SO-2");
                });

        assertThatThrownBy(() -> response.getBody().writeTo(new ByteArrayOutputStream()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("db down");
        AuditEntry entry = auditService.entries.getFirst();
        assertThat(entry.result()).isEqualTo("FAIL");
        assertThat(entry.summary()).contains("rows=2", "total=3", "reason=stream-failed");
    }

    @Test
    void enforcesHourlyQuotaAndWritesFailAudit() {
        DocumentExportService service = newService(properties(10, 2, 2, 100));
        for (int i = 0; i < 2; i++) {
            service.export("SALES", "SALES_ORDER", null,
                    List.of("订单号"), row -> List.of(row), () -> 1L,
                    (page, size) -> List.of("SO-1"));
        }

        assertThatThrownBy(() -> service.export("SALES", "SALES_ORDER", null,
                List.of("订单号"), row -> List.of(row), () -> 1L,
                (page, size) -> List.of("SO-1")))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> {
                    BizException biz = (BizException) ex;
                    assertThat(biz.getCode()).isEqualTo(429);
                    assertThat(biz.getRetryAfterSeconds()).isBetween(1L, 3600L);
                    assertThat(biz.getMessage()).contains("秒后重试");
                });
        AuditEntry last = auditService.entries.getLast();
        assertThat(last.result()).isEqualTo("FAIL");
        assertThat(last.summary()).contains("reason=rate-limited");
    }

    @Test
    void enforcesDailyQuotaIndependently() {
        DocumentExportService service = newService(properties(10, 2, 100, 2));
        for (int i = 0; i < 2; i++) {
            service.export("SALES", "SALES_ORDER", null,
                    List.of("订单号"), row -> List.of(row), () -> 1L,
                    (page, size) -> List.of("SO-1"));
        }

        assertThatThrownBy(() -> service.export("SALES", "SALES_ORDER", null,
                List.of("订单号"), row -> List.of(row), () -> 1L,
                (page, size) -> List.of("SO-1")))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> {
                    BizException biz = (BizException) ex;
                    assertThat(biz.getCode()).isEqualTo(429);
                    assertThat(biz.getRetryAfterSeconds()).isBetween(1L, 86400L);
                });
    }

    @Test
    void masksSensitiveValuesInFilterAuditAndLogs() throws Exception {
        DocumentExportService service = newService(properties(10, 2, 30, 100));
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("keyword", "13812345678");
        filters.put("idCard", "330102199001011234");

        ResponseEntity<StreamingResponseBody> response = service.export(
                "CRM", "CRM_LEAD", null, filters,
                List.of("线索号"), row -> List.of(row), () -> 1L,
                (page, size) -> List.of("LEAD-1"));
        response.getBody().writeTo(new ByteArrayOutputStream());

        String summary = auditService.entries.getFirst().summary();
        assertThat(summary).contains("138****5678")
                .doesNotContain("13812345678")
                .doesNotContain("330102199001011234");
    }

    @Test
    void sanitizesFileNameAndEncodesNonAsciiName() {
        DocumentExportService service = newService(properties(10, 2, 30, 100));

        ResponseEntity<StreamingResponseBody> response = service.export(
                "SALES", "SALES_ORDER", "销售订单/2026\r\n", null,
                List.of("订单号"), row -> List.of(row), () -> 1L,
                (page, size) -> List.of("SO-1"));

        String disposition = response.getHeaders().getFirst("Content-Disposition");
        assertThat(disposition).doesNotContain("\r", "\n", "/");
        assertThat(disposition).contains("filename*=UTF-8''");
    }

    @Test
    void exportPropertiesRejectNonPositiveValues() {
        assertThatThrownBy(() -> properties(0, 10, 30, 100).validate())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("erp.export.max-rows");
        assertThatThrownBy(() -> properties(10, 0, 30, 100).validate())
                .hasMessageContaining("erp.export.batch-size");
        assertThatThrownBy(() -> properties(10, 10, 0, 100).validate())
                .hasMessageContaining("erp.export.hourly-limit");
        assertThatThrownBy(() -> properties(10, 10, 30, 0).validate())
                .hasMessageContaining("erp.export.daily-limit");
    }

    private DocumentExportService newService(ExportProperties properties) {
        return new DocumentExportService(properties, rateLimiter, auditService,
                new ObjectMapper(), FIXED_CLOCK);
    }

    private ExportProperties properties(int maxRows, int batchSize, int hourlyLimit, int dailyLimit) {
        ExportProperties properties = new ExportProperties();
        properties.setMaxRows(maxRows);
        properties.setBatchSize(batchSize);
        properties.setHourlyLimit(hourlyLimit);
        properties.setDailyLimit(dailyLimit);
        return properties;
    }

    private static class TestRateLimiter implements RateLimiter {

        private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();

        @Override
        public Decision tryAcquire(String key, int limit, long windowSeconds) {
            long now = System.currentTimeMillis();
            long windowMillis = Math.max(1, windowSeconds) * 1000L;
            Deque<Long> timestamps = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
            synchronized (timestamps) {
                while (!timestamps.isEmpty() && timestamps.peekFirst() <= now - windowMillis) {
                    timestamps.pollFirst();
                }
                if (timestamps.size() < limit) {
                    timestamps.addLast(now);
                    return Decision.allow(limit - timestamps.size());
                }
                long retryAfterMillis = Math.max(1, timestamps.peekFirst() + windowMillis - now);
                return Decision.reject((retryAfterMillis + 999) / 1000);
            }
        }
    }

    private record AuditEntry(String category, String action, String targetType, String summary,
                              String result, String riskLevel, boolean requiresNew) {
    }

    private static class RecordingAuditService extends AuditService {

        private final List<AuditEntry> entries = new ArrayList<>();

        RecordingAuditService() {
            super(null, new ObjectMapper());
        }

        @Override
        public void record(String category, String action, String targetType, Long targetId,
                           String bizNo, String vin, String summary, String result,
                           String riskLevel, List<com.ld.cardealer.infra.audit.AuditFieldDiff> changedFields,
                           TenantContext.CurrentUser user) {
            entries.add(new AuditEntry(category, action, targetType, summary, result,
                    riskLevel, false));
        }

        @Override
        public void recordRequiresNew(String category, String action, String targetType, Long targetId,
                                      String bizNo, String vin, String summary, String result,
                                      String riskLevel,
                                      List<com.ld.cardealer.infra.audit.AuditFieldDiff> changedFields,
                                      TenantContext.CurrentUser user) {
            entries.add(new AuditEntry(category, action, targetType, summary, result,
                    riskLevel, true));
        }
    }
}
