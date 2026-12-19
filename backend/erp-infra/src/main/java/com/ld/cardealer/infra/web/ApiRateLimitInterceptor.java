package com.ld.cardealer.infra.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.infra.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

@Component
public class ApiRateLimitInterceptor implements HandlerInterceptor {

    private final RateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final int loginLimit;
    private final long loginWindowSeconds;
    private final int readLimit;
    private final int writeLimit;
    private final long apiWindowSeconds;

    public ApiRateLimitInterceptor(RateLimiter rateLimiter, ObjectMapper objectMapper,
                                   @Value("${erp.security.login-rate-limit:60}") int loginLimit,
                                   @Value("${erp.security.login-rate-window-seconds:60}") long loginWindowSeconds,
                                   @Value("${erp.security.api-read-limit:60}") int readLimit,
                                   @Value("${erp.security.api-write-limit:20}") int writeLimit,
                                   @Value("${erp.security.api-rate-window-seconds:10}") long apiWindowSeconds) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.loginLimit = loginLimit;
        this.loginWindowSeconds = loginWindowSeconds;
        this.readLimit = readLimit;
        this.writeLimit = writeLimit;
        this.apiWindowSeconds = apiWindowSeconds;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        RateLimiter.Decision decision;
        if ("/api/auth/login".equals(uri) || "/api/platform/auth/login".equals(uri)) {
            String ip = clientIp(request);
            decision = rateLimiter.tryAcquire("login:" + uri + ":" + ip, loginLimit, loginWindowSeconds);
            if (!decision.allowed()) {
                writeRateLimitResponse(response, decision);
                return false;
            }
            return true;
        }
        boolean read = "GET".equalsIgnoreCase(request.getMethod())
                || "HEAD".equalsIgnoreCase(request.getMethod());
        int limit = read ? readLimit : writeLimit;
        String authorization = request.getHeader("Authorization");
        String subject = authorization != null && !authorization.isBlank()
                ? "token:" + Integer.toHexString(authorization.hashCode())
                : "ip:" + clientIp(request);
        decision = rateLimiter.tryAcquire(
                "api:" + subject + ":" + request.getMethod() + ":" + uri, limit, apiWindowSeconds);
        if (decision.allowed()) {
            return true;
        }
        writeRateLimitResponse(response, decision);
        return false;
    }

    private void writeRateLimitResponse(HttpServletResponse response, RateLimiter.Decision decision)
            throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(),
                ApiResponse.error(429, "Too many requests; retry after "
                        + decision.retryAfterSeconds() + " seconds"));
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }
}
