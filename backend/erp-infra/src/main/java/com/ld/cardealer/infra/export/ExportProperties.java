package com.ld.cardealer.infra.export;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "erp.export")
public class ExportProperties {

    private int maxRows = 10_000;
    private int batchSize = 1_000;
    private int hourlyLimit = 30;
    private int dailyLimit = 100;

    public void validate() {
        requirePositive(maxRows, "erp.export.max-rows");
        requirePositive(batchSize, "erp.export.batch-size");
        requirePositive(hourlyLimit, "erp.export.hourly-limit");
        requirePositive(dailyLimit, "erp.export.daily-limit");
    }

    public int getMaxRows() {
        return maxRows;
    }

    public void setMaxRows(int maxRows) {
        this.maxRows = maxRows;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getHourlyLimit() {
        return hourlyLimit;
    }

    public void setHourlyLimit(int hourlyLimit) {
        this.hourlyLimit = hourlyLimit;
    }

    public int getDailyLimit() {
        return dailyLimit;
    }

    public void setDailyLimit(int dailyLimit) {
        this.dailyLimit = dailyLimit;
    }

    private static void requirePositive(int value, String property) {
        if (value <= 0) {
            throw new IllegalArgumentException(property + " must be positive");
        }
    }
}
