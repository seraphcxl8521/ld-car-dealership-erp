package com.ld.cardealer.bootstrap;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.export.ExportProperties;
import com.ld.cardealer.infra.security.RateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.infra.web.GlobalExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@SpringBootTest
@ActiveProfiles("demo")
class DocumentExportServiceIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DocumentExportService exportService;

    @Autowired
    private ExportProperties exportProperties;

    @Autowired
    private RateLimiter rateLimiter;

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void defaultExportPropertiesAreBoundFromConfiguration() {
        assertThat(exportProperties.getMaxRows()).isEqualTo(10_000);
        assertThat(exportProperties.getBatchSize()).isEqualTo(1_000);
        assertThat(exportProperties.getHourlyLimit()).isEqualTo(30);
        assertThat(exportProperties.getDailyLimit()).isEqualTo(100);
    }

    @Test
    void exportStreamsCsvWritesStrongAuditAndReturnsHeaders() throws Exception {
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 991001L, "export-test-a", 1101L, List.of("GROUP_ADMIN")));

        ResponseEntity<StreamingResponseBody> response = exportService.export(
                "SALES", "SALES_ORDER",
                Map.of("status", "SIGNED", "keyword", "13812345678"),
                List.of("订单号", "手机号", "金额"),
                row -> List.of(row, "13812345678", "-120.50"),
                () -> 2L,
                (page, size) -> page == 1 ? List.of("SO-1", "SO-2") : List.of());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType().toString())
                .isEqualTo("text/csv;charset=UTF-8");
        assertThat(response.getHeaders().getContentDisposition().getFilename())
                .matches("SALES_ORDER_\\d{8}_\\d{6}\\.csv");

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        response.getBody().writeTo(output);
        byte[] bytes = output.toByteArray();
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        String csv = new String(bytes, StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF订单号,手机号,金额\r\n");
        assertThat(csv).contains("SO-1", "SO-2", "-120.50");

        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT category, risk_level, action, target_type, summary, result
                FROM sys_audit_log
                WHERE tenant_id = 1001 AND operator_id = 991001
                  AND action = 'EXPORT' AND target_type = 'SALES_ORDER'
                  AND summary LIKE '%module=SALES%'
                ORDER BY created_at DESC, id DESC LIMIT 1
                """);
        assertThat(audit.get("category")).isEqualTo("EXPORT");
        assertThat(audit.get("risk_level")).isEqualTo("HIGH");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");
        assertThat(String.valueOf(audit.get("summary")))
                .contains("actionType=EXPORT", "module=SALES", "documentType=SALES_ORDER",
                        "rows=2", "total=2", "result=SUCCESS")
                .contains("138****5678")
                .doesNotContain("13812345678");
    }

    @Test
    void emptyAndOverLimitExportsAreRejectedAndAudited() {
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 991002L, "export-test-b", 1101L, List.of("SALES_CONSULTANT")));

        assertThatThrownBy(() -> exportService.export(
                "SALES", "SALES_ORDER", Map.of("status", "DRAFT"),
                List.of("订单号"), row -> List.of(row),
                () -> 0L, (page, size) -> List.of()))
                .isInstanceOf(BizException.class)
                .hasMessage("当前筛选条件下无可导出数据")
                .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(400));

        assertThatThrownBy(() -> exportService.export(
                "SALES", "SALES_ORDER", Map.of("status", "DRAFT"),
                List.of("订单号"), row -> List.of(row),
                () -> 10_001L, (page, size) -> List.of()))
                .isInstanceOf(BizException.class)
                .hasMessage("当前筛选共 10001 条，超过单次最大导出上限 10000 条，请缩小时间或条件范围后重试");

        List<Map<String, Object>> audits = jdbcTemplate.queryForList("""
                SELECT summary, result FROM sys_audit_log
                WHERE tenant_id = 1001 AND operator_id = 991002
                  AND action = 'EXPORT' AND target_type = 'SALES_ORDER'
                ORDER BY created_at DESC, id DESC LIMIT 2
                """);
        assertThat(audits).hasSize(2).allSatisfy(row -> {
            assertThat(row.get("result")).isEqualTo("FAIL");
            assertThat(String.valueOf(row.get("summary"))).contains("actionType=EXPORT");
        });
        assertThat(audits.stream().map(row -> String.valueOf(row.get("summary"))).toList())
                .anyMatch(summary -> summary.contains("reason=no-exportable-data"))
                .anyMatch(summary -> summary.contains("reason=max-rows-exceeded")
                        && summary.contains("total=10001"));
    }

    @Test
    void rateLimitedExportThrows429WithRetryAfterAndWritesFailAudit() {
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 991003L, "export-test-c", 1101L, List.of("SALES_CONSULTANT")));
        for (int i = 0; i < exportProperties.getHourlyLimit(); i++) {
            exportService.export("SALES", "SALES_ORDER", null,
                    List.of("订单号"), row -> List.of(row),
                    () -> 1L, (page, size) -> List.of("SO-1"));
        }

        assertThatThrownBy(() -> exportService.export(
                "SALES", "SALES_ORDER", Map.of("status", "SIGNED"),
                List.of("订单号"), row -> List.of(row),
                () -> 1L, (page, size) -> List.of("SO-1")))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> {
                    BizException biz = (BizException) ex;
                    assertThat(biz.getCode()).isEqualTo(429);
                    assertThat(biz.getRetryAfterSeconds()).isBetween(1L, 3600L);
                });

        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT result, summary FROM sys_audit_log
                WHERE tenant_id = 1001 AND operator_id = 991003
                  AND action = 'EXPORT' AND target_type = 'SALES_ORDER'
                ORDER BY created_at DESC, id DESC LIMIT 1
                """);
        assertThat(audit.get("result")).isEqualTo("FAIL");
        assertThat(String.valueOf(audit.get("summary"))).contains("reason=rate-limited");
    }

    @Test
    void globalExceptionHandlerReturnsHttp429WithRetryAfter() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler(null);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/sales-orders/export");

        ResponseEntity<ApiResponse<Void>> response = handler.handleBiz(
                BizException.tooManyRequests("导出次数已达上限", 125L), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("125");
        assertThat(response.getBody().code()).isEqualTo(429);
    }

    @Test
    void rateLimiterRejectsAfterConfiguredHourlyQuota() {
        RateLimiter.Decision first = rateLimiter.tryAcquire("export:test:quota", 1, 60);
        RateLimiter.Decision second = rateLimiter.tryAcquire("export:test:quota", 1, 60);

        assertThat(first.allowed()).isTrue();
        assertThat(second.allowed()).isFalse();
        assertThat(second.retryAfterSeconds()).isBetween(1L, 60L);
    }
}
