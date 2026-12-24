package com.ld.cardealer.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "erp.ai")
public class AssistantProperties {

    private boolean enabled = true;
    private String baseUrl = "";
    private String apiKey = "";
    private String model = "gpt-4o-mini";
    private int maxTokens = 1500;
    private int timeoutSeconds = 60;
    private int firstTokenTimeoutSeconds = 15;
    private int retentionDays = 90;
    private String knowledgeDir = "";
    private String cleanupCron = "0 30 3 * * *";
    private RateLimit rateLimit = new RateLimit();

    public static class RateLimit {
        private int perMinute = 10;
        private int perDay = 200;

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

    public boolean isOnline() {
        return enabled && hasText(apiKey) && hasText(baseUrl);
    }

    public String effectiveModel() {
        return hasText(model) ? model.trim() : "gpt-4o-mini";
    }

    public String effectiveBaseUrl() {
        return baseUrl == null ? "" : baseUrl.trim();
    }

    public String effectiveApiKey() {
        return apiKey == null ? "" : apiKey.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(int maxTokens) {
        this.maxTokens = maxTokens;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }

    public int getFirstTokenTimeoutSeconds() {
        return firstTokenTimeoutSeconds;
    }

    public void setFirstTokenTimeoutSeconds(int firstTokenTimeoutSeconds) {
        this.firstTokenTimeoutSeconds = firstTokenTimeoutSeconds;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = retentionDays;
    }

    public String getKnowledgeDir() {
        return knowledgeDir;
    }

    public void setKnowledgeDir(String knowledgeDir) {
        this.knowledgeDir = knowledgeDir;
    }

    public String getCleanupCron() {
        return cleanupCron;
    }

    public void setCleanupCron(String cleanupCron) {
        this.cleanupCron = cleanupCron;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public void setRateLimit(RateLimit rateLimit) {
        this.rateLimit = rateLimit;
    }
}
