package com.ld.cardealer.approval.application;

import com.ld.cardealer.common.BizException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApprovalConditionEvaluatorTest {

    private final ApprovalConditionEvaluator evaluator = new ApprovalConditionEvaluator();

    @Test
    void emptyConditionAlwaysMatches() {
        assertThat(evaluator.matches(null, Map.of())).isTrue();
        assertThat(evaluator.matches("", Map.of())).isTrue();
        assertThat(evaluator.matches("{}", Map.of())).isTrue();
    }

    @Test
    void numericThresholdsAndInOperatorsWork() {
        String condition = "{\"amount_cents\":{\"gte\":50000},\"store_ids\":[1101,1102]}";
        assertThat(evaluator.matches(condition, Map.of("amount_cents", 50000, "store_id", 1101))).isTrue();
        assertThat(evaluator.matches(condition, Map.of("amount_cents", 49999, "store_id", 1101))).isFalse();
        assertThat(evaluator.matches(condition, Map.of("amount_cents", 50000, "store_id", 1103))).isFalse();

        assertThat(evaluator.matches("{\"amount_cents\":{\"in\":[100,200]}}",
                Map.of("amount_cents", 200))).isTrue();
        assertThat(evaluator.matches("{\"amount_cents\":{\"lte\":100,\"gt\":50}}",
                Map.of("amount_cents", 75))).isTrue();
    }

    @Test
    void exceptionTypesMatchStringArrayAndContains() {
        Map<String, Object> facts = Map.of("exception_types", List.of("FINANCE_BALANCE", "CERT_DEFERRED"));
        assertThat(evaluator.matches("{\"exception_types\":[\"CERT_DEFERRED\"]}", facts)).isTrue();
        assertThat(evaluator.matches("{\"exception_types\":\"FINANCE_BALANCE\"}", facts)).isTrue();
        assertThat(evaluator.matches("{\"exception_types\":{\"in\":[\"OTHER\"]}}", facts)).isFalse();
        assertThat(evaluator.matches("{\"exception_types\":{\"eq\":\"OTHER\"}}", facts)).isFalse();
    }

    @Test
    void procurementScopeAndSettlementOwnerMatchStrings() {
        Map<String, Object> facts = Map.of(
                "purchase_scope", "GROUP_CENTRAL",
                "settlement_owner", "GROUP");
        assertThat(evaluator.matches("{\"purchase_scope\":\"GROUP_CENTRAL\"}", facts)).isTrue();
        assertThat(evaluator.matches("{\"settlement_owner\":{\"in\":[\"GROUP\",\"TARGET_STORE\"]}}", facts))
                .isTrue();
        assertThat(evaluator.matches("{\"purchase_scope\":\"STORE\"}", facts)).isFalse();
        evaluator.validate("{\"settlement_owner\":{\"in\":[\"GROUP\"]}}");
        assertThatThrownBy(() -> evaluator.validate("{\"purchase_scope\":{\"regex\":\".*\"}}"))
                .isInstanceOf(BizException.class);
    }

    @Test
    void invalidConditionsAreRejected() {
        assertThatThrownBy(() -> evaluator.validate("not-json")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> evaluator.validate("{\"unknown\":1}")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> evaluator.validate("{\"amount_cents\":{\"regex\":\".*\"}}"))
                .isInstanceOf(BizException.class);
        assertThat(evaluator.matches("{\"amount_cents\":{\"gte\":50000}}", Map.of())).isFalse();
    }
}
