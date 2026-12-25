package com.ld.cardealer.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PageResultTest {

    @Test
    void factoryWithoutSummaryKeepsSummaryNullAndDefensivelyCopiesItems() {
        List<String> items = new ArrayList<>(List.of("A"));
        PageResult<String> page = PageResult.of(items, 25L, 2, 20);
        items.add("B");

        assertThat(page.items()).containsExactly("A");
        assertThat(page.total()).isEqualTo(25L);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.summary()).isNull();
    }

    @Test
    void factoryWithSummaryPreservesOrderAndOmitsNullWhenSerialized() throws Exception {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", 25L);
        summary.put("totalAmountCents", "245000000");
        PageResult<String> page = PageResult.of(List.of("A"), 25L, 1, 20, summary);

        assertThat(page.summary()).containsExactly(
                Map.entry("totalCount", 25L),
                Map.entry("totalAmountCents", "245000000"));

        ObjectMapper mapper = new ObjectMapper();
        mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        JsonNode json = mapper.readTree(mapper.writeValueAsString(page));
        assertThat(json.get("items").get(0).asText()).isEqualTo("A");
        assertThat(json.get("summary").get("totalAmountCents").asText()).isEqualTo("245000000");

        JsonNode withoutSummary = mapper.readTree(mapper.writeValueAsString(
                PageResult.of(List.of("A"), 1L, 1, 20)));
        assertThat(withoutSummary.has("summary")).isFalse();
    }
}
