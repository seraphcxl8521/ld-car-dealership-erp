package com.ld.cardealer.infra.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

public final class AuditRequestContext {

    private static final Pattern VALID_TRACE = Pattern.compile("^[A-Za-z0-9._:-]{8,128}$");
    private static final ThreadLocal<String> CLIENT_IP = new ThreadLocal<>();
    private static final ThreadLocal<String> TRACE_ID = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> FAILURE_RECORDED = ThreadLocal.withInitial(() -> false);

    public record Snapshot(String clientIp, String traceId, boolean failureRecorded) {
    }

    private AuditRequestContext() {
    }

    public static void begin(HttpServletRequest request) {
        CLIENT_IP.set(resolveClientIp(request));
        TRACE_ID.set(resolveTraceId(request.getHeader("X-Trace-Id")));
        FAILURE_RECORDED.set(false);
    }

    public static String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote.trim();
    }

    public static String resolveTraceId(String incoming) {
        if (incoming != null && VALID_TRACE.matcher(incoming.trim()).matches()) {
            return incoming.trim();
        }
        String mdc = MDC.get("traceId");
        if (mdc != null && VALID_TRACE.matcher(mdc).matches()) {
            return mdc;
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static String clientIp() {
        return CLIENT_IP.get();
    }

    public static String traceId() {
        String traceId = TRACE_ID.get();
        return traceId != null ? traceId : MDC.get("traceId");
    }

    public static boolean failureRecorded() {
        return Boolean.TRUE.equals(FAILURE_RECORDED.get());
    }

    public static void markFailureRecorded() {
        FAILURE_RECORDED.set(true);
    }

    public static Snapshot capture() {
        return new Snapshot(CLIENT_IP.get(), TRACE_ID.get(), failureRecorded());
    }

    public static void restore(Snapshot snapshot) {
        if (snapshot == null) {
            clear();
            return;
        }
        if (snapshot.clientIp() == null) {
            CLIENT_IP.remove();
        } else {
            CLIENT_IP.set(snapshot.clientIp());
        }
        if (snapshot.traceId() == null) {
            TRACE_ID.remove();
        } else {
            TRACE_ID.set(snapshot.traceId());
        }
        FAILURE_RECORDED.set(snapshot.failureRecorded());
    }

    public static void clear() {
        CLIENT_IP.remove();
        TRACE_ID.remove();
        FAILURE_RECORDED.remove();
    }
}
