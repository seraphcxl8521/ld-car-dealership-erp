package com.ld.cardealer.bootstrap;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

class SchemaDocGenerator {

    private static final List<String> PREFIX_ORDER = List.of(
            "plt_", "sys_", "mst_", "apr_", "veh_", "sal_", "crm_", "fin_", "ext_", "aft_",
            "ana_", "hr_");

    @Test
    void generateSchemaDoc() throws Exception {
        Path output = Path.of(System.getProperty("schema.doc.path", "../../docs/generated/db-schema.md"))
                .toAbsolutePath()
                .normalize();
        String database = "schema_doc_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:h2:mem:" + database
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, "sa", "");
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/init/common", "classpath:db/migration/common")
                .load();
        flyway.migrate();

        String markdown = render(dataSource, flyway);
        Files.createDirectories(output.getParent());
        Files.writeString(output, markdown, StandardCharsets.UTF_8);
        System.out.println("Generated database schema documentation: " + output);
    }

    private String render(DriverManagerDataSource dataSource, Flyway flyway) throws Exception {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Map<String, TableInfo> tables = loadTables(jdbc);
        Map<String, List<ColumnInfo>> columns = loadColumns(jdbc);
        Map<String, List<IndexInfo>> indexes = loadIndexes(jdbc);
        Integer foreignKeys = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND constraint_type = 'FOREIGN KEY'
                """, Integer.class);

        if (tables.containsKey("mst_vehicle_model")) {
            throw new IllegalStateException("Legacy table mst_vehicle_model must not exist in the baseline");
        }
        if (foreignKeys != null && foreignKeys > 0) {
            throw new IllegalStateException("Unexpected physical foreign keys: " + foreignKeys);
        }
        for (TableInfo table : tables.values()) {
            requireChineseRemark("table " + table.name(), table.remark());
            for (ColumnInfo column : columns.getOrDefault(table.name(), List.of())) {
                requireChineseRemark("column " + table.name() + "." + column.name(), column.remark());
            }
        }

        String product;
        String productVersion;
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            product = metaData.getDatabaseProductName();
            productVersion = metaData.getDatabaseProductVersion();
        }

        StringBuilder markdown = new StringBuilder();
        markdown.append("# Database Schema\n\n");
        markdown.append("> 生成物：由 `db/init/common` 的实际初始化结果自动生成，禁止手工修改。\n\n");
        markdown.append("## 生成信息\n\n");
        markdown.append("- 生成时间：")
                .append(OffsetDateTime.now(ZoneId.of("Asia/Shanghai"))
                        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX")))
                .append('\n');
        markdown.append("- 数据库：").append(cell(product + " " + productVersion))
                .append("（`MODE=MySQL;DATABASE_TO_LOWER=TRUE`；同一基线已在 MySQL 8.0.46 空库验证）\n");
        markdown.append("- 初始化来源：`backend/erp-bootstrap/src/main/resources/db/init/common/` + ")
                .append("`db/migration/common/`（生产基线，不加载 `db/init/demo` 与 `db/migration/demo` 演示数据）\n");
        markdown.append("- 生成命令：`make generate-db-schema`（`scripts/generate-db-schema.sh`）\n");
        markdown.append("- 来源提交：`").append(System.getProperty("schema.doc.commit", "unknown"))
                .append("`（工作区 ").append(System.getProperty("schema.doc.worktree", "unknown"))
                .append("）\n");
        markdown.append("- 业务表数量：").append(tables.size()).append('\n');
        markdown.append("- 物理外键：0（按 ADR-003 约定不使用物理外键）\n\n");

        markdown.append("## 迁移记录\n\n");
        markdown.append("| 版本 | 描述 | 脚本 | 校验和 |\n");
        markdown.append("| --- | --- | --- | --- |\n");
        for (MigrationInfo migration : flyway.info().applied()) {
            markdown.append("| `").append(migration.getVersion()).append("` | ")
                    .append(cell(migration.getDescription())).append(" | `")
                    .append(cell(migration.getScript())).append("` | ")
                    .append(migration.getChecksum() == null ? "-" : migration.getChecksum())
                    .append(" |\n");
        }
        markdown.append('\n');

        List<TableInfo> orderedTables = new ArrayList<>(tables.values());
        orderedTables.sort(Comparator.comparingInt((TableInfo table) -> prefixRank(table.name()))
                .thenComparing(TableInfo::name));

        markdown.append("## 表概览\n\n");
        markdown.append("| 表名 | 中文表备注 | 字段数 | 索引数 |\n");
        markdown.append("| --- | --- | ---: | ---: |\n");
        for (TableInfo table : orderedTables) {
            markdown.append("| `").append(table.name()).append("` | ").append(cell(table.remark()))
                    .append(" | ").append(columns.getOrDefault(table.name(), List.of()).size())
                    .append(" | ").append(indexes.getOrDefault(table.name(), List.of()).size())
                    .append(" |\n");
        }
        markdown.append('\n');

        markdown.append("## 表结构\n\n");
        for (TableInfo table : orderedTables) {
            markdown.append("### `").append(table.name()).append("`\n\n");
            markdown.append("中文表备注：").append(cell(table.remark())).append("\n\n");
            markdown.append("| 字段 | 类型 | 可空 | 默认值 | 中文注释 |\n");
            markdown.append("| --- | --- | --- | --- | --- |\n");
            for (ColumnInfo column : columns.getOrDefault(table.name(), List.of())) {
                markdown.append("| `").append(column.name()).append("` | `").append(column.type())
                        .append("` | ").append(column.nullable() ? "是" : "否")
                        .append(" | ").append(column.defaultValue() == null ? "-"
                                : "`" + column.defaultValue() + "`")
                        .append(" | ").append(cell(column.remark())).append(" |\n");
            }
            markdown.append('\n');
            markdown.append("索引与约束：\n\n");
            List<IndexInfo> tableIndexes = indexes.getOrDefault(table.name(), List.of());
            if (tableIndexes.isEmpty()) {
                markdown.append("- 无\n");
            } else {
                for (IndexInfo index : tableIndexes) {
                    markdown.append("- ").append(index.kind()).append(' ');
                    if (!"PRIMARY KEY".equals(index.kind())) {
                        markdown.append('`').append(index.name()).append("` ");
                    }
                    markdown.append('(');
                    for (int i = 0; i < index.columns().size(); i++) {
                        if (i > 0) {
                            markdown.append(", ");
                        }
                        markdown.append('`').append(index.columns().get(i)).append('`');
                    }
                    markdown.append(")\n");
                }
            }
            markdown.append("\n物理外键：无\n\n");
        }
        return markdown.toString().stripTrailing() + "\n";
    }

    private Map<String, TableInfo> loadTables(JdbcTemplate jdbc) {
        Map<String, TableInfo> tables = new LinkedHashMap<>();
        jdbc.query("""
                SELECT table_name, remarks FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, rs -> {
            tables.put(rs.getString("table_name"),
                    new TableInfo(rs.getString("table_name"), rs.getString("remarks")));
        });
        return tables;
    }

    private Map<String, List<ColumnInfo>> loadColumns(JdbcTemplate jdbc) {
        Map<String, List<ColumnInfo>> columns = new LinkedHashMap<>();
        jdbc.query("""
                SELECT table_name, column_name, data_type, character_maximum_length,
                       numeric_precision, numeric_scale, datetime_precision,
                       is_nullable, column_default, remarks
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name, ordinal_position
                """, rs -> {
            Long length = numberAsLong(rs, "character_maximum_length");
            Integer precision = numberAsInt(rs, "numeric_precision");
            Integer scale = numberAsInt(rs, "numeric_scale");
            Integer datetimePrecision = numberAsInt(rs, "datetime_precision");
            ColumnInfo column = new ColumnInfo(
                    rs.getString("column_name"),
                    formatType(rs.getString("data_type"), length, precision, scale, datetimePrecision),
                    "YES".equalsIgnoreCase(rs.getString("is_nullable")),
                    rs.getString("column_default"),
                    rs.getString("remarks"));
            columns.computeIfAbsent(rs.getString("table_name"), ignored -> new ArrayList<>()).add(column);
        });
        return columns;
    }

    private Map<String, List<IndexInfo>> loadIndexes(JdbcTemplate jdbc) {
        Map<String, Map<String, IndexBuilder>> builders = new LinkedHashMap<>();
        jdbc.query("""
                SELECT i.table_name, i.index_name, i.index_type_name, c.column_name
                FROM information_schema.indexes i
                JOIN information_schema.index_columns c
                  ON c.index_schema = i.index_schema
                 AND c.table_name = i.table_name
                 AND c.index_name = i.index_name
                WHERE i.table_schema = 'public' AND i.table_name <> 'flyway_schema_history'
                ORDER BY i.table_name, i.index_name, c.ordinal_position
                """, rs -> {
            String table = rs.getString("table_name");
            String name = rs.getString("index_name");
            String type = rs.getString("index_type_name");
            builders.computeIfAbsent(table, ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(name, ignored -> new IndexBuilder(name, type, new ArrayList<>()))
                    .columns().add(rs.getString("column_name"));
        });
        Map<String, List<IndexInfo>> indexes = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, IndexBuilder>> entry : builders.entrySet()) {
            List<IndexInfo> tableIndexes = new ArrayList<>();
            for (IndexBuilder builder : entry.getValue().values()) {
                tableIndexes.add(builder.build());
            }
            tableIndexes.sort(Comparator.comparingInt((IndexInfo index) ->
                            "PRIMARY KEY".equals(index.kind()) ? 0 : ("UNIQUE INDEX".equals(index.kind()) ? 1 : 2))
                    .thenComparing(IndexInfo::name));
            indexes.put(entry.getKey(), tableIndexes);
        }
        return indexes;
    }

    private String formatType(String rawType, Long length, Integer precision, Integer scale,
                              Integer datetimePrecision) {
        String type = rawType.toLowerCase(Locale.ROOT);
        return switch (type) {
            case "character varying", "varchar" ->
                    length == null ? "VARCHAR" : "VARCHAR(" + length + ")";
            case "character", "char" ->
                    length == null ? "CHAR" : "CHAR(" + length + ")";
            case "bigint" -> "BIGINT";
            case "integer", "int" -> "INT";
            case "smallint" -> "SMALLINT";
            case "boolean" -> "BOOLEAN";
            case "timestamp", "datetime" ->
                    datetimePrecision == null ? "DATETIME" : "DATETIME(" + datetimePrecision + ")";
            case "numeric", "decimal" -> {
                if (precision == null) {
                    yield "DECIMAL";
                }
                yield scale == null || scale == 0
                        ? "DECIMAL(" + precision + ")"
                        : "DECIMAL(" + precision + ", " + scale + ")";
            }
            default -> rawType.toUpperCase(Locale.ROOT);
        };
    }

    private Long numberAsLong(ResultSet rs, String column) throws SQLException {
        Object value = rs.getObject(column);
        return value == null ? null : ((Number) value).longValue();
    }

    private Integer numberAsInt(ResultSet rs, String column) throws SQLException {
        Object value = rs.getObject(column);
        return value == null ? null : ((Number) value).intValue();
    }

    private int prefixRank(String tableName) {
        for (int i = 0; i < PREFIX_ORDER.size(); i++) {
            if (tableName.startsWith(PREFIX_ORDER.get(i))) {
                return i;
            }
        }
        return PREFIX_ORDER.size();
    }

    private void requireChineseRemark(String subject, String remark) {
        if (remark == null || remark.isBlank() || !remark.matches(".*[\\u4e00-\\u9fff].*")) {
            throw new IllegalStateException("Missing Chinese remark for " + subject);
        }
    }

    private String cell(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value.replace("\\", "\\\\")
                .replace("|", "\\|")
                .replace("\r", " ")
                .replace("\n", " ");
    }

    private record TableInfo(String name, String remark) {
    }

    private record ColumnInfo(String name, String type, boolean nullable,
                              String defaultValue, String remark) {
    }

    private record IndexInfo(String name, String kind, List<String> columns) {
    }

    private record IndexBuilder(String name, String rawType, List<String> columns) {
        private IndexInfo build() {
            String kind = "PRIMARY KEY".equals(rawType) ? "PRIMARY KEY"
                    : "UNIQUE INDEX".equals(rawType) ? "UNIQUE INDEX" : "INDEX";
            return new IndexInfo(name, kind, List.copyOf(columns));
        }
    }
}
