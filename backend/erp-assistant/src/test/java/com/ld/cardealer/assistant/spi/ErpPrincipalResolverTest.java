package com.ld.cardealer.assistant.spi;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ErpPrincipalResolverTest {

    private final ErpPrincipalResolver resolver = new ErpPrincipalResolver();

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void returnsEmptyWhenNoTenantContext() {
        assertThat(resolver.resolveCurrent()).isEmpty();
    }

    @Test
    void mapsTenantUserRolesStoresAndActorType() {
        TenantContext.CurrentUser user = new TenantContext.CurrentUser(
                1001L, 3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT", "STORE_GM"),
                "REGION", "AGENT", 3002L, List.of(1101L, 1102L), false);
        TenantContext.set(user);

        PrincipalContext principal = resolver.requireCurrent();

        assertThat(principal.tenantId()).isEqualTo("1001");
        assertThat(principal.userId()).isEqualTo("3002");
        assertThat(principal.audience()).isEqualTo(PrincipalContext.DEFAULT_AUDIENCE);
        assertThat(principal.authorities()).containsExactlyInAnyOrder("SALES_CONSULTANT", "STORE_GM");
        assertThat(principal.scopeValues(ErpPrincipalResolver.SCOPE_STORE))
                .containsExactlyInAnyOrder("1101", "1102");
        assertThat(principal.superScope()).isFalse();
        assertThat(principal.actorType()).isEqualTo(PrincipalContext.ActorType.AGENT);
        assertThat(principal.hasAuthority("SALES_CONSULTANT")).isTrue();
        assertThat(principal.hasAuthority("GROUP_FINANCE")).isFalse();
    }

    @Test
    void mapsAllTenantScopeToSuperScopeAndHumanActor() {
        TenantContext.CurrentUser user = new TenantContext.CurrentUser(
                1001L, 1L, "admin", 1101L, List.of("GROUP_ADMIN"), "ALL_TENANT", "HUMAN", null);
        TenantContext.set(user);

        PrincipalContext principal = resolver.requireCurrent();

        assertThat(principal.superScope()).isTrue();
        assertThat(principal.actorType()).isEqualTo(PrincipalContext.ActorType.HUMAN);
        assertThat(principal.hasAuthority("ANY")).isTrue();
        assertThat(principal.scopeValues(ErpPrincipalResolver.SCOPE_STORE)).containsExactly("1101");
        assertThat(principal.authorities()).containsExactlyInAnyOrder("GROUP_ADMIN");
        assertThat(Set.copyOf(principal.resourceScopes().keySet())).containsExactly(ErpPrincipalResolver.SCOPE_STORE);
    }
}
