package com.ld.cardealer.bootstrap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("demo")
class V2SchemaIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void appliesV2CatalogAndCommentsToEveryBusinessTableAndColumn() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);

        assertThat(tables)
                .hasSize(35)
                .contains("mst_brand", "mst_vehicle_spu", "mst_vehicle_sku",
                        "mst_part_spu", "mst_part_sku", "sys_store_brand",
                        "ext_esign_contract", "mst_file_object", "apr_rule", "apr_instance", "apr_task",
                        "fin_refund_order", "fin_invoice_record", "fin_vehicle_cost_item",
                        "fin_accounting_period")
                .doesNotContain("mst_vehicle_model");

        List<Map<String, Object>> tableRemarks = jdbcTemplate.queryForList("""
                SELECT table_name, remarks FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                """);
        assertThat(tableRemarks).hasSize(35).allSatisfy(row ->
                assertChineseRemark("table " + row.get("table_name"), (String) row.get("remarks")));

        List<Map<String, Object>> columns = jdbcTemplate.queryForList("""
                SELECT table_name, column_name, remarks FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                """);
        assertThat(columns).isNotEmpty().allSatisfy(row ->
                assertChineseRemark("column " + row.get("table_name") + "." + row.get("column_name"),
                        (String) row.get("remarks")));

        Integer foreignKeys = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND constraint_type = 'FOREIGN KEY'
                """, Integer.class);
        assertThat(foreignKeys).isZero();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT sku_code FROM mst_vehicle_sku WHERE id = 4001", String.class))
                .isEqualTo("MODEL-A");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT sku_name FROM mst_vehicle_sku WHERE id = 4001", String.class))
                .isEqualTo("A 型轿车 2026 标准版");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT model_year FROM mst_vehicle_sku WHERE id = 4001", Integer.class))
                .isEqualTo(2026);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT spu_id FROM mst_vehicle_sku WHERE id = 4001", Long.class))
                .isEqualTo(3601L);
    }

    private void assertChineseRemark(String subject, String remark) {
        assertThat(remark)
                .as("Chinese remark for %s", subject)
                .isNotBlank()
                .containsPattern("[\\u4e00-\\u9fff]");
    }
}
