package com.ld.cardealer.infra.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.CsvExportWriter;
import com.ld.cardealer.infra.audit.AuditRequestContext;
import com.ld.cardealer.infra.audit.AuditSanitizer;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.RateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongSupplier;

@Service
public class DocumentExportService {

    private static final Logger log = LoggerFactory.getLogger(DocumentExportService.class);
    private static final DateTimeFormatter FILE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final long HOUR_SECONDS = 3_600L;
    private static final long DAY_SECONDS = 86_400L;
    private static final int MAX_FILTER_JSON_LENGTH = 240;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final ExportProperties exportProperties;
    private final RateLimiter rateLimiter;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public DocumentExportService(ExportProperties exportProperties,
                                 RateLimiter rateLimiter,
                                 AuditService auditService,
                                 ObjectMapper objectMapper) {
        this(exportProperties, rateLimiter, auditService, objectMapper,
                Clock.system(BUSINESS_ZONE));
    }

    public DocumentExportService(ExportProperties exportProperties,
                                 RateLimiter rateLimiter,
                                 AuditService auditService) {
        this(exportProperties, rateLimiter, auditService, new ObjectMapper(),
                Clock.system(BUSINESS_ZONE));
    }

    public DocumentExportService(ExportProperties exportProperties,
                                 RateLimiter rateLimiter,
                                 AuditService auditService,
                                 ObjectMapper objectMapper,
                                 Clock clock) {
        this.exportProperties = Objects.requireNonNull(exportProperties, "exportProperties");
        this.exportProperties.validate();
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public <T> ResponseEntity<StreamingResponseBody> export(
            String module,
            String documentType,
            Object filters,
            List<String> headers,
            Function<T, List<?>> rowMapper,
            LongSupplier countSupplier,
            BiFunction<Integer, Integer, List<T>> pageFetcher) {
        return export(module, documentType, documentType, filters, headers, rowMapper,
                countSupplier, pageFetcher);
    }

    public <T> ResponseEntity<StreamingResponseBody> export(
            String module,
            String documentType,
            String fileNamePrefix,
            Object filters,
            List<String> headers,
            Function<T, List<?>> rowMapper,
            LongSupplier countSupplier,
            BiFunction<Integer, Integer, List<T>> pageFetcher) {
        TenantContext.CurrentUser current = TenantContext.require();
        Objects.requireNonNull(rowMapper, "rowMapper");
        Objects.requireNonNull(countSupplier, "countSupplier");
        Objects.requireNonNull(pageFetcher, "pageFetcher");
        List<String> safeHeaders = headers == null ? List.of() : headers;
        String effectiveModule = normalizeLabel(module, "UNKNOWN");
        String effectiveDocumentType = normalizeLabel(documentType, "UNKNOWN");
        String filtersJson = serializeFilters(filters);

        RateLimiter.Decision quota = checkQuota(current);
        if (!quota.allowed()) {
            log.warn("export rejected: reason=rate_limited bizType={} docType={} total=0 maxRows={} "
                            + "retryAfterSeconds={} filters={}",
                    effectiveModule, effectiveDocumentType, exportProperties.getMaxRows(),
                    quota.retryAfterSeconds(), filtersJson);
            auditFailure(effectiveModule, effectiveDocumentType, filtersJson, 0L, 0L,
                    "rate-limited; retryAfterSeconds=" + quota.retryAfterSeconds(), current);
            throw BizException.tooManyRequests(
                    "导出次数已达上限，请 " + quota.retryAfterSeconds() + " 秒后重试",
                    quota.retryAfterSeconds());
        }

        long total;
        try {
            total = countSupplier.getAsLong();
        } catch (RuntimeException ex) {
            log.warn("export rejected: reason=count_failed bizType={} docType={} maxRows={} "
                            + "filters={} error={}",
                    effectiveModule, effectiveDocumentType, exportProperties.getMaxRows(),
                    filtersJson, ex.getClass().getSimpleName());
            auditFailure(effectiveModule, effectiveDocumentType, filtersJson, 0L, 0L,
                    "count-failed: " + ex.getClass().getSimpleName(), current);
            throw ex;
        }
        if (total <= 0) {
            log.warn("export rejected: reason=empty bizType={} docType={} total=0 maxRows={} filters={}",
                    effectiveModule, effectiveDocumentType, exportProperties.getMaxRows(), filtersJson);
            auditFailure(effectiveModule, effectiveDocumentType, filtersJson, 0L, 0L,
                    "no-exportable-data", current);
            throw BizException.badRequest("当前筛选条件下无可导出数据");
        }
        if (total > exportProperties.getMaxRows()) {
            log.warn("export rejected: reason=max_rows_exceeded bizType={} docType={} total={} "
                            + "maxRows={} filters={}",
                    effectiveModule, effectiveDocumentType, total,
                    exportProperties.getMaxRows(), filtersJson);
            auditFailure(effectiveModule, effectiveDocumentType, filtersJson, 0L, total,
                    "max-rows-exceeded", current);
            throw BizException.badRequest("当前筛选共 " + total + " 条，超过单次最大导出上限 "
                    + exportProperties.getMaxRows() + " 条，请缩小时间或条件范围后重试");
        }

        String fileName = buildFileName(fileNamePrefix, effectiveDocumentType);
        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.set(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8");
        responseHeaders.set(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(fileName));
        responseHeaders.set(HttpHeaders.CACHE_CONTROL, "no-store");
        AuditRequestContext.Snapshot requestAudit = AuditRequestContext.capture();
        Map<String, String> requestMdc = MDC.getCopyOfContextMap();
        long startedAtNanos = System.nanoTime();

        StreamingResponseBody body = outputStream -> streamCsv(
                outputStream, current, effectiveModule, effectiveDocumentType, filtersJson,
                safeHeaders, rowMapper, pageFetcher, total, requestAudit, requestMdc,
                startedAtNanos);
        return ResponseEntity.ok().headers(responseHeaders).body(body);
    }

    private RateLimiter.Decision checkQuota(TenantContext.CurrentUser current) {
        String userKey = current.tenantId() + ":" + current.userId();
        RateLimiter.Decision hourly = rateLimiter.tryAcquire(
                "export:" + userKey + ":hour", exportProperties.getHourlyLimit(), HOUR_SECONDS);
        if (!hourly.allowed()) {
            return hourly;
        }
        RateLimiter.Decision daily = rateLimiter.tryAcquire(
                "export:" + userKey + ":day", exportProperties.getDailyLimit(), DAY_SECONDS);
        if (!daily.allowed()) {
            return daily;
        }
        return RateLimiter.Decision.allow(Math.min(hourly.remaining(), daily.remaining()));
    }

    private <T> void streamCsv(OutputStream outputStream,
                               TenantContext.CurrentUser current,
                               String module,
                               String documentType,
                               String filtersJson,
                               List<String> headers,
                               Function<T, List<?>> rowMapper,
                               BiFunction<Integer, Integer, List<T>> pageFetcher,
                               long total,
                               AuditRequestContext.Snapshot requestAudit,
                               Map<String, String> requestMdc,
                               long startedAtNanos) throws IOException {
        TenantContext.CurrentUser previousUser = TenantContext.peek();
        AuditRequestContext.Snapshot previousAudit = AuditRequestContext.capture();
        Map<String, String> previousMdc = MDC.getCopyOfContextMap();
        TenantContext.set(current);
        AuditRequestContext.restore(requestAudit == null ? previousAudit
                : new AuditRequestContext.Snapshot(
                        requestAudit.clientIp(), requestAudit.traceId(), false));
        restoreMdc(requestMdc);
        long written = 0L;
        try {
            try (BufferedWriter writer = CsvExportWriter.open(outputStream)) {
                CsvExportWriter.writeRow(writer, headers);
                writer.flush();
                int page = 1;
                int batchSize = exportProperties.getBatchSize();
                while (written < total) {
                    List<T> batch = pageFetcher.apply(page, batchSize);
                    if (batch == null || batch.isEmpty()) {
                        break;
                    }
                    for (T item : batch) {
                        if (written >= total) {
                            break;
                        }
                        CsvExportWriter.writeRow(writer, rowMapper.apply(item));
                        written++;
                    }
                    writer.flush();
                    page++;
                }
            }
            auditSuccess(module, documentType, filtersJson, written, current);
            long elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000L;
            log.info("export succeeded: bizType={} docType={} rowCount={} elapsedMs={} filters={}",
                    module, documentType, written, elapsedMs, filtersJson);
        } catch (RuntimeException | IOException ex) {
            long elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000L;
            log.warn("export failed: bizType={} docType={} rowCount={} total={} elapsedMs={} "
                            + "reason={} filters={}",
                    module, documentType, written, total, elapsedMs,
                    ex.getClass().getSimpleName(), filtersJson);
            auditFailure(module, documentType, filtersJson, written, total,
                    "stream-failed: " + ex.getClass().getSimpleName(), current);
            throw ex;
        } finally {
            restoreContext(previousUser, previousAudit, previousMdc);
        }
    }

    private void restoreContext(TenantContext.CurrentUser previousUser,
                                AuditRequestContext.Snapshot previousAudit,
                                Map<String, String> previousMdc) {
        if (previousUser == null) {
            TenantContext.clear();
        } else {
            TenantContext.set(previousUser);
        }
        AuditRequestContext.restore(previousAudit);
        restoreMdc(previousMdc);
    }

    private void restoreMdc(Map<String, String> context) {
        MDC.clear();
        if (context != null && !context.isEmpty()) {
            MDC.setContextMap(context);
        }
    }

    private String buildFileName(String prefix, String documentType) {
        String raw = prefix == null || prefix.isBlank() ? documentType : prefix;
        String cleaned = normalizeLabel(raw, "export")
                .replaceAll("[\\s\"\\\\/;:*?<>|]", "_");
        if (cleaned.isBlank()) {
            cleaned = "export";
        }
        String timestamp = LocalDateTime.now(clock).format(FILE_TIME);
        return cleaned + "_" + timestamp + ".csv";
    }

    private String contentDisposition(String fileName) {
        String asciiFallback = fileName.replaceAll("[^\\x20-\\x7E]", "_")
                .replace("\"", "");
        String header = "attachment; filename=\"" + asciiFallback + "\"";
        if (!asciiFallback.equals(fileName)) {
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8)
                    .replace("+", "%20");
            header += "; filename*=UTF-8''" + encoded;
        }
        return header;
    }

    private String serializeFilters(Object filters) {
        if (filters == null) {
            return "{}";
        }
        try {
            String json = objectMapper.writeValueAsString(filters);
            if (json.length() > MAX_FILTER_JSON_LENGTH) {
                Map<String, Object> truncated = new LinkedHashMap<>();
                truncated.put("truncated", true);
                truncated.put("preview", json.substring(0, MAX_FILTER_JSON_LENGTH - 48));
                return sanitizeFilters(objectMapper.writeValueAsString(truncated));
            }
            return sanitizeFilters(json);
        } catch (Exception ex) {
            return "{\"serializationError\":\"" + ex.getClass().getSimpleName() + "\"}";
        }
    }

    private String sanitizeFilters(String json) {
        return AuditSanitizer.sanitizeSummary(json);
    }

    private void auditSuccess(String module, String documentType, String filtersJson,
                              long total, TenantContext.CurrentUser current) {
        audit("SUCCESS", module, documentType, filtersJson, total, total, null, current, false);
    }

    private void auditFailure(String module, String documentType, String filtersJson,
                              long rows, long total, String reason,
                              TenantContext.CurrentUser current) {
        audit("FAIL", module, documentType, filtersJson, rows, total, reason, current, true);
    }

    private void audit(String result, String module, String documentType, String filtersJson,
                       long rows, long total, String reason,
                       TenantContext.CurrentUser current, boolean requiresNew) {
        String summary = "actionType=EXPORT; module=" + module
                + "; documentType=" + documentType
                + "; filters=" + filtersJson
                + "; rows=" + rows
                + "; total=" + total
                + "; result=" + result
                + (reason == null || reason.isBlank() ? "" : "; reason=" + reason);
        if (requiresNew) {
            auditService.recordRequiresNew("EXPORT", "EXPORT", documentType, null,
                    documentType, null, summary, result, "HIGH", null, current);
        } else {
            auditService.record("EXPORT", "EXPORT", documentType, null,
                    documentType, null, summary, result, "HIGH", null, current);
        }
    }

    private static String normalizeLabel(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().replaceAll("[\\r\\n]", " ");
    }
}
