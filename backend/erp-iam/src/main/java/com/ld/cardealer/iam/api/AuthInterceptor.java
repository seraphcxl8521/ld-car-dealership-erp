package com.ld.cardealer.iam.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.application.AuthService;
import com.ld.cardealer.infra.audit.AuditRequestContext;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.platform.PlatformContext;
import com.ld.cardealer.infra.platform.PlatformSessionResolver;
import com.ld.cardealer.infra.platform.SupportSessionResolver;
import com.ld.cardealer.infra.security.JwtTokenProvider;
import com.ld.cardealer.infra.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final AuthService authService;
    private final PlatformSessionResolver platformSessionResolver;
    private final SupportSessionResolver supportSessionResolver;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final JwtTokenProvider jwtTokenProvider;

    public AuthInterceptor(AuthService authService, PlatformSessionResolver platformSessionResolver,
                           SupportSessionResolver supportSessionResolver, AuditService auditService,
                           ObjectMapper objectMapper, JwtTokenProvider jwtTokenProvider) {
        this.authService = authService;
        this.platformSessionResolver = platformSessionResolver;
        this.supportSessionResolver = supportSessionResolver;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            recordFailureIfKnown(request, 401, "Missing bearer token");
            writeError(response, 401, "Missing bearer token");
            return false;
        }
        try {
            String token = header.substring(7);
            if (request.getRequestURI().startsWith("/api/platform/")) {
                PlatformContext.PlatformUser platformUser = platformSessionResolver.resolve(token);
                if (platformUser == null) {
                    recordFailureIfKnown(request, 403, "Platform session expired or invalid");
                    writeError(response, 403, "Platform session expired or invalid");
                    return false;
                }
                PlatformContext.set(platformUser);
                return true;
            }
            if (platformSessionResolver.resolve(token) != null) {
                recordFailureIfKnown(request, 403, "Platform token cannot access tenant business APIs");
                writeError(response, 403, "Platform token cannot access tenant business APIs");
                return false;
            }
            TenantContext.CurrentUser current = authService.authenticate(token);
            TenantContext.set(current);
            try {
                SupportSessionResolver.SupportSession support = supportSessionResolver.resolve(token);
                if (support != null && !"GET".equalsIgnoreCase(request.getMethod())
                        && !"HEAD".equalsIgnoreCase(request.getMethod())) {
                    recordTenantFailure(current, request, 403, "Support session is read-only");
                    writeError(response, 403, "Support session is read-only");
                    return false;
                }
                String storeHeader = request.getHeader("X-Store-Id");
                if (storeHeader != null && !storeHeader.isBlank()) {
                    String normalizedStore = storeHeader.trim();
                    if ("ALL".equalsIgnoreCase(normalizedStore)) {
                        current = authService.switchToAllStores(current);
                    } else {
                        long requested = Long.parseLong(normalizedStore);
                        if (requested != current.currentStoreId()) {
                            current = authService.switchStore(current, requested);
                            if (support == null) {
                                authService.updateSessionStore(token, requested);
                            }
                        }
                    }
                }
                TenantContext.set(current);
                MDC.put("tenantId", String.valueOf(current.tenantId()));
                MDC.put("storeId", String.valueOf(current.currentStoreId()));
                MDC.put("userId", String.valueOf(current.userId()));
                if (support != null) {
                    auditService.record("SENSITIVE_READ", "SUPPORT_ACCESS", "HTTP", null, null, null,
                            current.userName() + " " + request.getMethod() + " " + request.getRequestURI(),
                            "SUCCESS");
                }
                return true;
            } catch (RuntimeException ex) {
                TenantContext.clear();
                throw ex;
            }
        } catch (BizException ex) {
            recordFailureForException(request, ex);
            writeError(response, ex.getCode(), ex.getMessage());
            return false;
        } catch (IllegalStateException ex) {
            recordFailureIfKnown(request, 401, "Session expired or invalid");
            writeError(response, 401, "Session expired or invalid");
            return false;
        } catch (NumberFormatException ex) {
            recordFailureIfKnown(request, 400, "X-Store-Id must be numeric");
            writeError(response, 400, "X-Store-Id must be numeric");
            return false;
        }
    }

    private void recordFailureForException(HttpServletRequest request, BizException ex) {
        if (ex.getCode() != 401 && ex.getCode() != 403) {
            return;
        }
        TenantContext.CurrentUser current = TenantContext.peek();
        if (current != null) {
            recordTenantFailure(current, request, ex.getCode(), ex.getMessage());
            return;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        try {
            if (header != null && header.startsWith("Bearer ")) {
                String token = header.substring(7);
                TenantContext.CurrentUser resolved = authService.authenticate(token);
                TenantContext.set(resolved);
                try {
                    recordTenantFailure(resolved, request, ex.getCode(), ex.getMessage());
                } finally {
                    TenantContext.clear();
                }
                return;
            }
            throw ex;
        } catch (RuntimeException ignored) {
            Long tenantId = header != null && header.startsWith("Bearer ")
                    ? extractTenantId(header.substring(7)) : null;
            if (tenantId != null && tenantId > 0) {
                auditService.recordAuth(tenantId, 0L, 0L, "UNKNOWN",
                        "HTTP_" + request.getMethod() + "_" + ex.getCode(),
                        request.getRequestURI(),
                        ex.getCode() + " " + request.getMethod() + " " + request.getRequestURI()
                                + ": " + ex.getMessage(), "FAIL");
            }
        }
    }

    private void recordFailureIfKnown(HttpServletRequest request, int code, String message) {
        TenantContext.CurrentUser current = TenantContext.peek();
        if (current != null) {
            recordTenantFailure(current, request, code, message);
            return;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            return;
        }
        Long tenantId = extractTenantId(header.substring(7));
        if (tenantId != null && tenantId > 0) {
            auditService.recordAuth(tenantId, 0L, 0L, "UNKNOWN",
                    "HTTP_" + request.getMethod() + "_" + code,
                    request.getRequestURI(),
                    code + " " + request.getMethod() + " " + request.getRequestURI() + ": " + message,
                    "FAIL");
        }
    }

    private void recordTenantFailure(TenantContext.CurrentUser current, HttpServletRequest request,
                                     int code, String message) {
        if (AuditRequestContext.failureRecorded()) {
            return;
        }
        auditService.recordRequiresNew("AUTH", "HTTP_" + request.getMethod() + "_" + code,
                "HTTP", null, request.getRequestURI(), null,
                code + " " + request.getMethod() + " " + request.getRequestURI() + ": " + message,
                "FAIL", "HIGH", null);
    }

    private Long extractTenantId(String token) {
        try {
            JwtTokenProvider.Claims claims = jwtTokenProvider.parseAndVerify(token);
            return claims == null ? null : claims.tenantId();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        TenantContext.clear();
        PlatformContext.clear();
        MDC.remove("tenantId");
        MDC.remove("storeId");
        MDC.remove("userId");
    }

    private void writeError(HttpServletResponse response, int code, String message) throws IOException {
        response.setStatus(code);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(code, message));
    }
}
