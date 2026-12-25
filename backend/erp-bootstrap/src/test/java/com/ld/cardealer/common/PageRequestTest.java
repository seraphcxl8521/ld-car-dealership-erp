package com.ld.cardealer.common;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageRequestTest {

    @Test
    void appliesDefaultsWhenArgumentsAreNull() {
        PageRequest request = PageRequest.of(null, null);

        assertThat(request.page()).isEqualTo(1);
        assertThat(request.size()).isEqualTo(20);
        assertThat(request.offset()).isZero();
    }

    @Test
    void acceptsValidBoundaries() {
        PageRequest first = PageRequest.of(1, 1);
        PageRequest last = PageRequest.of(3, 100);

        assertThat(first.offset()).isZero();
        assertThat(last.offset()).isEqualTo(200L);
    }

    @Test
    void rejectsInvalidPageAndSize() {
        assertThatThrownBy(() -> PageRequest.of(0, 20))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("page");
        assertThatThrownBy(() -> PageRequest.of(1, 0))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("size");
        assertThatThrownBy(() -> PageRequest.of(1, 101))
                .isInstanceOf(BizException.class)
                .hasMessage("size must be between 1 and 100");
    }

    @Test
    void parseStatusesReturnsEmptyForBlankInput() {
        assertThat(PageRequest.parseStatuses(null, Set.of("DRAFT"))).isEmpty();
        assertThat(PageRequest.parseStatuses("   ", Set.of("DRAFT"))).isEmpty();
    }

    @Test
    void parseStatusesAcceptsSingleAndCommaSeparatedWhitelistedStatuses() {
        Set<String> allowed = Set.of("DRAFT", "SIGNED", "DELIVERED");

        assertThat(PageRequest.parseStatuses("DRAFT", allowed))
                .containsExactly("DRAFT");
        assertThat(PageRequest.parseStatuses(" DRAFT , SIGNED,DELIVERED ", allowed))
                .containsExactly("DRAFT", "SIGNED", "DELIVERED");
    }

    @Test
    void parseStatusesRejectsUnknownStatusAndEmptyToken() {
        Set<String> allowed = Set.of("DRAFT", "SIGNED");

        assertThatThrownBy(() -> PageRequest.parseStatuses("DRAFT,UNKNOWN", allowed))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("UNKNOWN");
        assertThatThrownBy(() -> PageRequest.parseStatuses("DRAFT,,SIGNED", allowed))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("empty");
    }
}
