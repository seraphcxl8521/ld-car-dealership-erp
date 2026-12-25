package com.ld.cardealer.infra.web;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditRequestContext;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final java.util.Set<String> WRITE_METHODS = java.util.Set.of("POST", "PUT", "PATCH", "DELETE");

    private final AuditService auditService;

    public GlobalExceptionHandler(AuditService auditService) {
        this.auditService = auditService;
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException ex, HttpServletRequest request) {
        HttpStatus status = switch (ex.getCode()) {
            case 400 -> HttpStatus.BAD_REQUEST;
            case 401 -> HttpStatus.UNAUTHORIZED;
            case 403 -> HttpStatus.FORBIDDEN;
            case 404 -> HttpStatus.NOT_FOUND;
            case 409 -> HttpStatus.CONFLICT;
            case 429 -> HttpStatus.TOO_MANY_REQUESTS;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
        recordFailure(ex.getCode(), ex.getMessage(), status, request);
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status);
        if (ex.getRetryAfterSeconds() != null) {
            builder.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()));
        }
        return builder.body(ApiResponse.error(ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleState(IllegalStateException ex, HttpServletRequest request) {
        recordFailure(409, ex.getMessage(), HttpStatus.CONFLICT, request);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(409, ex.getMessage()));
    }

    @ExceptionHandler(DistributedLock.LockAcquisitionException.class)
    public ResponseEntity<ApiResponse<Void>> handleLockBusy(DistributedLock.LockAcquisitionException ex,
                                                            HttpServletRequest request) {
        recordFailure(409, ex.getMessage(), HttpStatus.CONFLICT, request);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(409, ex.getMessage()));
    }

    private void recordFailure(int code, String message, HttpStatus status, HttpServletRequest request) {
        TenantContext.CurrentUser current = TenantContext.peek();
        if (current == null || AuditRequestContext.failureRecorded()) {
            return;
        }
        String method = request.getMethod() == null ? "UNKNOWN" : request.getMethod().toUpperCase();
        boolean forbidden = status == HttpStatus.FORBIDDEN || code == 403;
        if (!forbidden && !WRITE_METHODS.contains(method)) {
            return;
        }
        String uri = request.getRequestURI();
        auditService.recordRequiresNew("WRITE", "REQUEST_REJECTED_" + code, "HTTP", null,
                uri, null, method + " " + uri + " rejected: " + message, "FAIL", "HIGH", null);
    }
}
