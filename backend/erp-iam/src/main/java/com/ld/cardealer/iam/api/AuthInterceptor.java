package com.ld.cardealer.iam.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.application.AuthService;
import com.ld.cardealer.infra.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final AuthService authService;
    private final ObjectMapper objectMapper;

    public AuthInterceptor(AuthService authService, ObjectMapper objectMapper) {
        this.authService = authService;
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
            TenantContext.CurrentUser current = authService.authenticate(header.substring(7));
            String storeHeader = request.getHeader("X-Store-Id");
            if (storeHeader != null && !storeHeader.isBlank()) {
                long requested = Long.parseLong(storeHeader);
                if (requested != current.currentStoreId()) {
                    current = authService.switchStore(current, requested);
                    authService.updateSessionStore(header.substring(7), requested);
                }
            }
            TenantContext.set(current);
            return true;
        } catch (BizException ex) {
            writeError(response, ex.getCode(), ex.getMessage());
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
    }

    private void writeError(HttpServletResponse response, int code, String message) throws IOException {
        response.setStatus(code);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(code, message));
    }
}
