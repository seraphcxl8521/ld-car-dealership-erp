package com.ld.cardealer.agent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "erp.agent")
public class AgentProperties {

    private boolean enabled = true;
    private OAuth oauth = new OAuth();
    private RateLimit rateLimit = new RateLimit();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public OAuth getOauth() {
        return oauth;
    }

    public void setOauth(OAuth oauth) {
        this.oauth = oauth;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public void setRateLimit(RateLimit rateLimit) {
        this.rateLimit = rateLimit;
    }

    public static class OAuth {
        private String issuer = "http://localhost:8080";
        private boolean dcrEnabled = true;
        private List<String> allowedRedirectHosts = new ArrayList<>();
        private long accessTokenTtlSeconds = 3600;
        private long refreshTokenTtlSeconds = 2592000;
        private int dcrRateLimitPerMinute = 30;
        private long dcrRateLimitWindowSeconds = 60;

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public boolean isDcrEnabled() {
            return dcrEnabled;
        }

        public void setDcrEnabled(boolean dcrEnabled) {
            this.dcrEnabled = dcrEnabled;
        }

        public List<String> getAllowedRedirectHosts() {
            return allowedRedirectHosts;
        }

        public void setAllowedRedirectHosts(List<String> allowedRedirectHosts) {
            this.allowedRedirectHosts = allowedRedirectHosts == null
                    ? new ArrayList<>() : new ArrayList<>(allowedRedirectHosts);
        }

        public long getAccessTokenTtlSeconds() {
            return accessTokenTtlSeconds;
        }

        public void setAccessTokenTtlSeconds(long accessTokenTtlSeconds) {
            this.accessTokenTtlSeconds = accessTokenTtlSeconds;
        }

        public long getRefreshTokenTtlSeconds() {
            return refreshTokenTtlSeconds;
        }

        public void setRefreshTokenTtlSeconds(long refreshTokenTtlSeconds) {
            this.refreshTokenTtlSeconds = refreshTokenTtlSeconds;
        }

        public int getDcrRateLimitPerMinute() {
            return dcrRateLimitPerMinute;
        }

        public void setDcrRateLimitPerMinute(int dcrRateLimitPerMinute) {
            this.dcrRateLimitPerMinute = dcrRateLimitPerMinute;
        }

        public long getDcrRateLimitWindowSeconds() {
            return dcrRateLimitWindowSeconds;
        }

        public void setDcrRateLimitWindowSeconds(long dcrRateLimitWindowSeconds) {
            this.dcrRateLimitWindowSeconds = dcrRateLimitWindowSeconds;
        }
    }

    public static class RateLimit {
        private int perMinute = 30;
        private int perDay = 1000;

        public int getPerMinute() {
            return perMinute;
        }

        public void setPerMinute(int perMinute) {
            this.perMinute = perMinute;
        }

        public int getPerDay() {
            return perDay;
        }

        public void setPerDay(int perDay) {
            this.perDay = perDay;
        }
    }
}
