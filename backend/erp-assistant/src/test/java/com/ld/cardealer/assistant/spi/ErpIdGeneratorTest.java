package com.ld.cardealer.assistant.spi;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ErpIdGeneratorTest {

    @Test
    void generatesPositiveUniqueIds() {
        ErpIdGenerator generator = new ErpIdGenerator();
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < 100; i += 1) {
            long id = generator.nextId();
            assertThat(id).isPositive();
            ids.add(id);
        }
        assertThat(ids).hasSize(100);
    }
}
