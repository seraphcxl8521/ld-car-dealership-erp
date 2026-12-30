package com.ld.cardealer.agent.spi;

import com.cxl.ai.copilot.core.security.InMemoryEphemeralStateStore;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ErpEphemeralStateStoreTest {

    @Test
    @SuppressWarnings("unchecked")
    void failsFastWithoutRedissonClient() {
        ObjectProvider<RedissonClient> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> new ErpEphemeralStateStore(provider))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RedissonClient");
    }

    @Test
    void delegatesToConfiguredStore() {
        ErpEphemeralStateStore store = new ErpEphemeralStateStore(new InMemoryEphemeralStateStore());

        store.put("oauth:state", "value-1", Duration.ofMinutes(5));

        assertThat(store.consume("oauth:state")).contains("value-1");
        assertThat(store.consume("oauth:state")).isEmpty();
    }
}
