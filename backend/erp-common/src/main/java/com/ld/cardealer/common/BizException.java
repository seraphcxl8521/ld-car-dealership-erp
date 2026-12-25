package com.ld.cardealer.common;

public class BizException extends RuntimeException {

    private final int code;
    private final Long retryAfterSeconds;

    public BizException(int code, String message) {
        this(code, message, null);
    }

    public BizException(int code, String message, Long retryAfterSeconds) {
        super(message);
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public int getCode() {
        return code;
    }

    public Long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    public static BizException badRequest(String message) {
        return new BizException(400, message);
    }

    public static BizException unauthorized(String message) {
        return new BizException(401, message);
    }

    public static BizException forbidden(String message) {
        return new BizException(403, message);
    }

    public static BizException notFound(String message) {
        return new BizException(404, message);
    }

    public static BizException conflict(String message) {
        return new BizException(409, message);
    }

    public static BizException tooManyRequests(String message) {
        return new BizException(429, message);
    }

    public static BizException tooManyRequests(String message, long retryAfterSeconds) {
        return new BizException(429, message, Math.max(1, retryAfterSeconds));
    }
}
