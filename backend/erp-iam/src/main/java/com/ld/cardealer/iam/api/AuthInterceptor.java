package com.ld.cardealer.iam.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.application.AuthService;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.platform.PlatformContext;
import com.ld.cardealer.infra.platform.PlatformSessionResolver;
import com.ld.cardealer.infra.platform.SupportSessionResolver;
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

    public AuthInterceptor(AuthService authService, PlatformSessionResolver platformSessionResolver,
                           SupportSessionResolver supportSessionResolver, AuditService auditService,
                           ObjectMapper objectMapper) {
        this.authService = authService;
        this.platformSessionResolver = platformSessionResolver;
        this.supportSessionResolver = supportSessionResolver;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            writeError(response, 401, "Missing bearer token");
            return false;
        }
        try {
            String token = header.substring(7);
            if (request.getRequestURI().startsWith("/api/platform/")) {
                PlatformContext.PlatformUser platformUser = platformSessionResolver.resolve(token);
                if (platformUser == null) {
                    writeError(response, 403, "Platform session expired or invalid");
                    return false;
                }
                PlatformContext.set(platformUser);
                return true;
            }
            if (platformSessionResolver.resolve(token) != null) {
                writeError(response, 403, "Platform token cannot access tenant business APIs");
                return false;
            }
            TenantContext.CurrentUser current = authService.authenticate(token);
            SupportSessionResolver.SupportSession support = supportSessionResolver.resolve(token);
            if (support != null && !"GET".equalsIgnoreCase(request.getMethod())
                    && !"HEAD".equalsIgnoreCase(request.getMethod())) {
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
        } catch (BizException ex) {
            writeError(response, ex.getCode(), ex.getMessage());
            return false;
        } catch (IllegalStateException ex) {
            writeError(response, 401, "Session expired or invalid");
            return false;
        } catch (NumberFormatException ex) {
            writeError(response, 400, "X-Store-Id must be numeric");
            return false;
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
