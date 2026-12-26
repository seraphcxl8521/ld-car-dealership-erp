package com.ld.cardealer.agent.gateway;

public class AgentRateLimitException extends RuntimeException {

    private final long retryAfterSeconds;

    public AgentRateLimitException(long retryAfterSeconds, String message) {
        super(message);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
