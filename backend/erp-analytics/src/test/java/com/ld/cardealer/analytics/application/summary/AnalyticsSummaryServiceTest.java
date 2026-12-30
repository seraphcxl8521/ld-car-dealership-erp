package com.ld.cardealer.analytics.application.summary;

import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsSummaryServiceTest {

    @Test
    void supportDateTimeConvertsLocalDateTime() {
        LocalDateTime value = LocalDateTime.of(2026, 12, 30, 10, 15, 30);

        assertThat(AnalyticsSummaryService.supportDateTime(value)).isEqualTo(value);
    }

    @Test
    void supportDateTimeConvertsTimestamp() {
        LocalDateTime expected = LocalDateTime.of(2026, 12, 30, 10, 15, 30);
        Timestamp timestamp = Timestamp.valueOf(expected);

        assertThat(AnalyticsSummaryService.supportDateTime(timestamp)).isEqualTo(expected);
    }

    @Test
    void supportDateTimeHandlesNull() {
        assertThat(AnalyticsSummaryService.supportDateTime(null)).isNull();
    }

    @Test
    void supportDateTimeHandlesDateAndText() {
        assertThat(AnalyticsSummaryService.supportDateTime(java.sql.Date.valueOf("2026-12-30")))
                .isEqualTo(LocalDate.of(2026, 12, 30).atStartOfDay());
        assertThat(AnalyticsSummaryService.supportDateTime(LocalDate.of(2026, 12, 30)))
                .isEqualTo(LocalDate.of(2026, 12, 30).atStartOfDay());
        assertThat(AnalyticsSummaryService.supportDateTime("2026-12-30 10:15:30"))
                .isEqualTo(LocalDateTime.of(2026, 12, 30, 10, 15, 30));
    }
}
