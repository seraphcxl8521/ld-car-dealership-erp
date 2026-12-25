package com.ld.cardealer.common;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentTimeQueryTest {

    private static final Map<String, DocumentTimeQuery.Field> WHITELIST = Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "signedAt", new DocumentTimeQuery.Field("signedAt", "signed_at", DocumentTimeQuery.Kind.DATETIME),
            "expectedDeliveryDate",
            new DocumentTimeQuery.Field("expectedDeliveryDate", "expected_delivery_date", DocumentTimeQuery.Kind.DATE));

    @Test
    void defaultsToCreatedAtWithoutDateBound() {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(null, null, null, WHITELIST);

        assertThat(resolved.timeField()).isEqualTo("createdAt");
        assertThat(resolved.field().column()).isEqualTo("created_at");
        assertThat(resolved.range().hasBound()).isFalse();
    }

    @Test
    void datetimeEndDateIsExclusiveAtNextMidnight() {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve("signedAt", "2026-12-25", "2026-12-25", WHITELIST);

        assertThat(resolved.range().startInclusive())
                .isEqualTo(LocalDateTime.of(2026, 12, 25, 0, 0, 0, 0));
        assertThat(resolved.range().endExclusive())
                .isEqualTo(LocalDateTime.of(2026, 12, 26, 0, 0, 0, 0));
        assertThat(resolved.range().endExclusive().minusNanos(1_000_000))
                .isEqualTo(LocalDateTime.of(2026, 12, 25, 23, 59, 59, 999_000_000));
        assertThat(LocalDateTime.of(2026, 12, 25, 23, 59, 59, 999_000_000)
                .isBefore(resolved.range().endExclusive())).isTrue();
        assertThat(LocalDateTime.of(2026, 12, 26, 0, 0, 0, 0)
                .isBefore(resolved.range().endExclusive())).isFalse();
    }

    @Test
    void dateFieldUsesInclusiveDateRange() {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve("expectedDeliveryDate", "2026-12-25", "2026-12-25", WHITELIST);

        assertThat(resolved.range().dateStart()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(resolved.range().dateEnd()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(resolved.range().startInclusive()).isNull();
    }

    @Test
    void rejectsUnknownFieldAndInvalidRange() {
        assertThatThrownBy(() -> DocumentTimeQuery.resolve("created_at", null, null, WHITELIST))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("Unsupported timeField");
        assertThatThrownBy(() -> DocumentTimeQuery.resolve("createdAt", "2026-12-25", null, WHITELIST))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("together");
        assertThatThrownBy(() -> DocumentTimeQuery.resolve("createdAt", "2026-12-26", "2026-12-25", WHITELIST))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("before");
        assertThatThrownBy(() -> DocumentTimeQuery.resolve("createdAt", "20261225", "20261225", WHITELIST))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("YYYY-MM-DD");
    }
}
