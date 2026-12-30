package com.ld.cardealer.bootstrap;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ModuleBoundaryArchitectureTest {

    private static final Pattern TABLE_REF = Pattern.compile(
            "(?i)\\b(?:FROM|JOIN|INTO|UPDATE|DELETE\\s+FROM)\\s+([a-z][a-z0-9_]+)");
    private static final Pattern JDBC_SQL_CALL = Pattern.compile(
            "(?s)jdbcTemplate\\s*\\.\\s*(queryForList|queryForObject|queryForMap|query|update|execute)\\s*\\(\\s*(?:[a-zA-Z0-9_]+\\s*,\\s*)?(\"\"\"(.*?)\"\"\"|\"(?:[^\"\\\\]|\\\\.)*\")");
    private static final Pattern SQL_ANNOTATION = Pattern.compile(
            "(?s)@(?:Select|Update|Insert|Delete)\\s*\\(\\s*(\"\"\"(.*?)\"\"\"|\"(?:[^\"\\\\]|\\\\.)*\")");
    private static final Pattern SQL_STRING_LITERAL = Pattern.compile(
            "(?s)(\"\"\"(.*?)\"\"\"|\"(?:[^\"\\\\]|\\\\.)*\")");
    private static final Pattern SQL_KEYWORD = Pattern.compile(
            "(?i)(^|[\"\\s])(SELECT\\b[\\s\\S]*\\bFROM\\b|INSERT\\s+INTO|DELETE\\s+FROM)");
    private static final Pattern SQL_UPDATE = Pattern.compile(
            "(?i)(^|[\"\\s])UPDATE\\s+(?!PDI\\b|VEHICLE\\b|CERTIFICATE\\b|THIS\\b|TENANT\\b|RULE\\b)[a-z][a-z0-9_]*\\s+SET\\b");
    private static final Pattern DOLLAR_PLACEHOLDER = Pattern.compile("\\$\\{[^}]+\\}");
    // erp-bootstrap is the composition root (e.g. ShedLock JdbcTemplateLockProvider).
    private static final Set<String> JDBC_WHITELIST_MODULES = Set.of("erp-analytics", "erp-platform", "erp-infra", "erp-bootstrap");
    private static final String JDBC_BASELINE_RESOURCE = "src/test/resources/persistence/jdbc-template-baseline.txt";

    private static final Map<String, String> MODULE_OWN_PREFIXES = Map.ofEntries(
            Map.entry("erp-assistant", "ai_"),
            Map.entry("erp-aftersales", "aft_"),
            Map.entry("erp-approval", "apr_"),
            Map.entry("erp-crm", "crm_"),
            Map.entry("erp-finance", "fin_"),
            Map.entry("erp-hr", "hr_"),
            Map.entry("erp-iam", "sys_"),
            Map.entry("erp-master", "mst_"),
            Map.entry("erp-sales", "sal_"),
            Map.entry("erp-vehicle", "veh_")
    );

    private static final Set<String> ALL_TABLE_PREFIXES = Set.of(
            "aft_", "agt_", "ai_", "ana_", "apr_", "crm_", "ext_", "fin_", "hr_", "mst_", "plt_", "sal_", "sys_", "veh_"
    );

    private static final Set<String> ASSISTANT_ALLOWED_MODULES = Set.of("erp-common", "erp-infra");
    private static final Set<String> AGENT_ALLOWED_TABLES = Set.of("agt_oauth_client", "agt_oauth_grant");

    private static final Set<String> PLATFORM_TABLES = Set.of(
            "plt_tenant", "plt_tenant_plan", "plt_support_grant", "plt_platform_user",
            "plt_support_session", "plt_audit_log", "shedlock"
    );

    private static final Set<String> LEGACY_CROSS_MODULE_READS = Set.of(
            // Explicit historical read-only SQL exceptions. Keep this set small and document additions in TD-003.
            // All historical cross-module reads have been routed through Facade/erp-infra ports (2026-12-22).
    );

    @Test
    void businessModulesDoNotAddUnexpectedCrossModuleDirectSql() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, String> module : MODULE_OWN_PREFIXES.entrySet()) {
            Path root = findRepoFile("backend/" + module.getKey() + "/src/main/java");
            for (Path source : javaFiles(root)) {
                String code = Files.readString(source);
                String className = source.getFileName().toString().replace(".java", "");
                for (String table : tablesReferencedInJdbc(code)) {
                    if (!isBusinessTable(table)) {
                        continue;
                    }
                    if (table.startsWith(module.getValue()) || allowedTenantShared(module.getKey(), table)) {
                        continue;
                    }
                    String key = module.getKey() + ":" + className + ":" + table;
                    if (!LEGACY_CROSS_MODULE_READS.contains(key)) {
                        violations.add(key);
                    }
                }
            }
        }
        // erp-analytics is a read-only analytics module and is intentionally allowed to read other modules' tables.
        Path analyticsRoot = findRepoFile("backend/erp-analytics/src/main/java");
        for (Path source : javaFiles(analyticsRoot)) {
            String code = Files.readString(source);
            Matcher dml = Pattern.compile("(?i)\\b(?:INSERT\\s+INTO|UPDATE|DELETE\\s+FROM)\\s+([a-z][a-z0-9_]+)")
                    .matcher(code);
            while (dml.find()) {
                String table = dml.group(1).toLowerCase(Locale.ROOT);
                if (isBusinessTable(table) && !table.startsWith("ana_")) {
                    violations.add("erp-analytics:" + source.getFileName() + ":unexpected DML on business tables");
                }
            }
        }
        assertThat(violations)
                .as("Cross-module JdbcTemplate SQL must use a Facade/port or be explicitly whitelisted in TD-003")
                .isEmpty();
    }

    @Test
    void everyJdbcQueryAgainstTenantTablesCarriesTenantPredicate() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String module : MODULE_OWN_PREFIXES.keySet()) {
            Path root = findRepoFile("backend/" + module + "/src/main/java");
            for (Path source : javaFiles(root)) {
                String code = Files.readString(source);
                String className = source.getFileName().toString().replace(".java", "");
                Matcher matcher = JDBC_SQL_CALL.matcher(code);
                while (matcher.find()) {
                    String sql = matcher.group(3) != null ? matcher.group(3) : matcher.group(2);
                    if (sql == null) {
                        continue;
                    }
                    List<String> tables = tablesReferenced(sql).stream()
                            .filter(this::isBusinessTable)
                            .filter(table -> !PLATFORM_TABLES.contains(table))
                            .toList();
                    if (tables.isEmpty()) {
                        continue;
                    }
                    String normalized = sql.toLowerCase(Locale.ROOT);
                    if (!normalized.contains("tenant_id")) {
                        violations.add(module + ":" + className + ":" + tables + " missing tenant_id");
                    }
                }
            }
        }
        assertThat(violations)
                .as("All JdbcTemplate SQL touching tenant tables must constrain tenant_id")
                .isEmpty();
    }

    @Test
    void businessModulesDoNotAddNewJdbcTemplateFiles() throws IOException {
        Set<String> baseline = new TreeSet<>(Files.readAllLines(findRepoFile(JDBC_BASELINE_RESOURCE)).stream()
                .map(String::trim).filter(line -> !line.isEmpty() && !line.startsWith("#")).toList());
        Set<String> current = new TreeSet<>();
        for (Path source : javaFiles(findRepoFile("backend"))) {
            String rel = repoRelative(source);
            if (!rel.contains("/src/main/") || !rel.startsWith("backend/")) {
                continue;
            }
            String module = rel.split("/")[1];
            if (JDBC_WHITELIST_MODULES.contains(module)) {
                continue;
            }
            if (Files.readString(source).contains("JdbcTemplate")) {
                current.add(rel);
            }
        }
        Set<String> added = new TreeSet<>(current);
        added.removeAll(baseline);
        assertThat(added)
                .as("New JdbcTemplate usage must go through MyBatis-Plus Mapper or an ADR-010 whitelist module")
                .isEmpty();
    }

    @Test
    void businessApplicationLayerDoesNotHoldSqlLiterals() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String module : MODULE_OWN_PREFIXES.keySet()) {
            Path applicationRoot = findRepoFile("backend/" + module + "/src/main/java");
            for (Path source : javaFiles(applicationRoot)) {
                String rel = repoRelative(source);
                if (!rel.contains("/application/") || !rel.contains("/src/main/")) {
                    continue;
                }
                String code = Files.readString(source);
                Matcher matcher = SQL_STRING_LITERAL.matcher(code);
                while (matcher.find()) {
                    String literal = matcher.group();
                    if (SQL_KEYWORD.matcher(literal).find() || SQL_UPDATE.matcher(literal).find()) {
                        violations.add(rel + ":" + literal.substring(0, Math.min(60, literal.length())));
                    }
                }
            }
        }
        assertThat(violations)
                .as("SQL literals must live in infrastructure Mapper/query classes, not application services")
                .isEmpty();
    }

    @Test
    void mapperSqlRespectsModuleBoundaryAndTenantScope() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, String> module : MODULE_OWN_PREFIXES.entrySet()) {
            Path root = findRepoFile("backend/" + module.getKey() + "/src/main/java");
            for (Path source : javaFiles(root)) {
                String rel = repoRelative(source);
                String className = source.getFileName().toString().replace(".java", "");
                String code = Files.readString(source);
                Matcher annotations = SQL_ANNOTATION.matcher(code);
                while (annotations.find()) {
                    String sql = annotations.group(2) != null ? annotations.group(2) : annotations.group(1);
                    if (sql == null) {
                        continue;
                    }
                    for (String table : tablesReferenced(sql)) {
                        if (!isBusinessTable(table)) {
                            continue;
                        }
                        if (table.startsWith(module.getValue()) || allowedTenantShared(module.getKey(), table)) {
                            continue;
                        }
                        String key = module.getKey() + ":" + className + ":" + table;
                        if (!LEGACY_CROSS_MODULE_READS.contains(key)) {
                            violations.add(key + ":" + rel);
                        }
                    }
                }
            }
        }
        assertThat(violations)
                .as("Mapper SQL must stay inside the owning module or a documented Facade/port")
                .isEmpty();
    }

    @Test
    void analyticsModuleUsesOnlyReadOnlyQueryExecutorForJdbc() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path source : javaFiles(findRepoFile("backend/erp-analytics/src/main/java"))) {
            String code = Files.readString(source);
            if (code.contains("JdbcTemplate") && !source.getFileName().toString().equals("AnalyticsQueryExecutor.java")) {
                violations.add(source.getFileName().toString());
            }
            if (code.contains("jdbcTemplate.") && !source.getFileName().toString().equals("AnalyticsQueryExecutor.java")) {
                violations.add(source.getFileName().toString() + ":direct-jdbcTemplate");
            }
        }
        assertThat(violations)
                .as("Only AnalyticsQueryExecutor may hold JdbcTemplate in erp-analytics")
                .isEmpty();
    }

    @Test
    void sqlAnnotationsAndMutableQueriesStayParameterized() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path source : javaFiles(findRepoFile("backend"))) {
            String rel = repoRelative(source);
            if (!rel.contains("/src/main/") || !rel.startsWith("backend/")) {
                continue;
            }
            String code = Files.readString(source);
            if (code.contains("@InterceptorIgnore")) {
                violations.add(rel + ":InterceptorIgnore");
            }
            Matcher annotations = SQL_ANNOTATION.matcher(code);
            while (annotations.find()) {
                String sql = annotations.group(2) != null ? annotations.group(2) : annotations.group(1);
                if (sql == null) {
                    continue;
                }
                if (DOLLAR_PLACEHOLDER.matcher(sql).find()) {
                    violations.add(rel + ":dollar-placeholder");
                }
                List<String> tables = tablesReferenced(sql).stream()
                        .filter(this::isBusinessTable)
                        .filter(table -> !PLATFORM_TABLES.contains(table))
                        .toList();
                if (!tables.isEmpty() && !sql.toLowerCase(Locale.ROOT).contains("tenant_id")) {
                    violations.add(rel + ":" + tables + ":missing-tenant_id");
                }
            }
        }
        assertThat(violations)
                .as("SQL must be parameterized and tenant-scoped; ${} and @InterceptorIgnore are forbidden")
                .isEmpty();
    }

    @Test
    void assistantModuleOnlyDependsOnCommonAndInfraAndIsNeverReferencedByBusinessModules() throws IOException {
        List<String> violations = new ArrayList<>();
        Path assistantPom = findRepoFile("backend/erp-assistant/pom.xml");
        String pom = Files.readString(assistantPom);
        Matcher dependencies = Pattern.compile(
                "(?s)<dependency>\\s*<groupId>com\\.ld\\.cardealer</groupId>\\s*<artifactId>([^<]+)</artifactId>")
                .matcher(pom);
        while (dependencies.find()) {
            String artifact = dependencies.group(1).trim();
            if (!ASSISTANT_ALLOWED_MODULES.contains(artifact)) {
                violations.add("erp-assistant/pom.xml depends on " + artifact);
            }
        }
        for (Path moduleDir : repoDirectories(findRepoFile("backend"))) {
            String module = moduleDir.getFileName().toString();
            if (!module.startsWith("erp-") || "erp-assistant".equals(module)
                    || "erp-bootstrap".equals(module) || "erp-common".equals(module)
                    || "erp-infra".equals(module) || "erp-agent".equals(module)) {
                continue;
            }
            Path pomFile = moduleDir.resolve("pom.xml");
            if (Files.isRegularFile(pomFile)
                    && Files.readString(pomFile).contains("<artifactId>erp-assistant</artifactId>")) {
                violations.add(module + " must not depend on erp-assistant");
            }
        }
        for (Path source : javaFiles(findRepoFile("backend/erp-assistant/src/main/java"))) {
            String code = Files.readString(source);
            Matcher imports = Pattern.compile("import\\s+com\\.ld\\.cardealer\\.([a-z]+)\\.").matcher(code);
            while (imports.find()) {
                String pkg = imports.group(1);
                if (!Set.of("assistant", "common", "infra").contains(pkg)) {
                    violations.add(source.getFileName() + " imports com.ld.cardealer." + pkg);
                }
            }
        }
        assertThat(violations)
                .as("erp-assistant depends only on erp-common/erp-infra; business modules never depend on it")
                .isEmpty();
    }

    @Test
    void businessModulesNeverDependOnErpAgent() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path moduleDir : repoDirectories(findRepoFile("backend"))) {
            String module = moduleDir.getFileName().toString();
            if (!module.startsWith("erp-") || "erp-agent".equals(module)
                    || "erp-bootstrap".equals(module) || "erp-common".equals(module)
                    || "erp-infra".equals(module)) {
                continue;
            }
            Path pomFile = moduleDir.resolve("pom.xml");
            if (Files.isRegularFile(pomFile)
                    && Files.readString(pomFile).contains("<artifactId>erp-agent</artifactId>")) {
                violations.add(module + " must not depend on erp-agent");
            }
            Path sourceRoot = moduleDir.resolve("src/main/java");
            if (Files.isDirectory(sourceRoot)) {
                for (Path source : javaFiles(sourceRoot)) {
                    String code = Files.readString(source);
                    if (Pattern.compile("import\\s+com\\.ld\\.cardealer\\.agent\\.").matcher(code).find()) {
                        violations.add(module + ":" + source.getFileName() + " imports com.ld.cardealer.agent");
                    }
                }
            }
        }
        assertThat(violations)
                .as("Business modules must never depend on or import erp-agent")
                .isEmpty();
    }

    @Test
    void agentModuleOnlyWritesItsOwnAgtTables() throws IOException {
        List<String> violations = new ArrayList<>();
        Path agentRoot = findRepoFile("backend/erp-agent/src/main/java");
        for (Path source : javaFiles(agentRoot)) {
            String rel = repoRelative(source);
            String code = Files.readString(source);
            for (String table : tablesWrittenInSql(code)) {
                if (!AGENT_ALLOWED_TABLES.contains(table)) {
                    violations.add(rel + ":DML on " + table);
                }
            }
            Matcher annotations = SQL_ANNOTATION.matcher(code);
            while (annotations.find()) {
                String sql = annotations.group(2) != null ? annotations.group(2) : annotations.group(1);
                for (String table : tablesWrittenInSql(sql)) {
                    if (!AGENT_ALLOWED_TABLES.contains(table)) {
                        violations.add(rel + ":annotation DML on " + table);
                    }
                }
            }
            if (code.contains("jdbcTemplate.")) {
                Matcher calls = Pattern.compile(
                        "(?s)jdbcTemplate\\s*\\.\\s*(update|execute|batchUpdate)\\s*\\(")
                        .matcher(code);
                if (calls.find()) {
                    violations.add(rel + ":raw JdbcTemplate write");
                }
            }
        }
        assertThat(violations)
                .as("erp-agent may only INSERT/UPDATE/DELETE its own agt_* tables")
                .isEmpty();
    }

    @Test
    void backendSourcesNeverImportMcpSdkDirectlyOrDeclareItInPoms() throws IOException {
        List<String> violations = new ArrayList<>();
        Path backend = findRepoFile("backend");
        Pattern importPattern = Pattern.compile("import\\s+(?:static\\s+)?io\\.modelcontextprotocol\\.");
        for (Path source : javaFiles(backend)) {
            if (importPattern.matcher(Files.readString(source)).find()) {
                violations.add(repoRelative(source) + ":import io.modelcontextprotocol");
            }
        }
        for (Path pom : configFiles(backend)) {
            if ("pom.xml".equals(pom.getFileName().toString())
                    && Files.readString(pom).contains("io.modelcontextprotocol.sdk")) {
                violations.add(repoRelative(pom) + ":declares io.modelcontextprotocol.sdk");
            }
        }
        assertThat(violations)
                .as("MCP SDK must be managed transitively by agent-mcp-spring-boot-starter (ADR-018)")
                .isEmpty();
    }

    @Test
    void productionSourcesNeverUseRedisTemplate() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path source : javaFiles(findRepoFile("backend"))) {
            String rel = repoRelative(source);
            if (!rel.contains("/src/main/")) {
                continue;
            }
            String code = Files.readString(source);
            if (code.contains("StringRedisTemplate") || code.contains("RedisTemplate")) {
                violations.add(rel);
            }
        }
        assertThat(violations)
                .as("Production code must use RedissonClient (ADR-018), not StringRedisTemplate/RedisTemplate")
                .isEmpty();
    }

    @Test
    void backendNeverReintroducesH2() throws IOException {
        List<String> violations = new ArrayList<>();
        Pattern h2Pattern = Pattern.compile("com\\.h2database|org\\.h2\\.Driver|jdbc:h2:");
        for (Path file : configFiles(findRepoFile("backend"))) {
            Matcher matcher = h2Pattern.matcher(Files.readString(file));
            if (matcher.find()) {
                violations.add(repoRelative(file) + ":" + matcher.group());
            }
        }
        assertThat(violations)
                .as("H2 must not be reintroduced into backend POMs or configs (ADR-018)")
                .isEmpty();
    }

    @Test
    void infraModuleKeepsZeroDependencyOnCxlAiKit() throws IOException {
        List<String> violations = new ArrayList<>();
        Path pom = findRepoFile("backend/erp-infra/pom.xml");
        if (Files.readString(pom).contains("com.cxl.ai")) {
            violations.add(repoRelative(pom));
        }
        Pattern importPattern = Pattern.compile("import\\s+(?:static\\s+)?com\\.cxl\\.ai\\.");
        for (Path source : javaFiles(findRepoFile("backend/erp-infra/src/main/java"))) {
            if (importPattern.matcher(Files.readString(source)).find()) {
                violations.add(repoRelative(source));
            }
        }
        assertThat(violations)
                .as("erp-infra must keep zero dependency on cxl-ai-copilot-kit (ADR-016)")
                .isEmpty();
    }

    private List<String> tablesWrittenInSql(String sql) {
        if (sql == null) {
            return List.of();
        }
        List<String> tables = new ArrayList<>();
        Matcher matcher = Pattern.compile(
                "(?i)\\b(?:INSERT\\s+INTO|UPDATE|DELETE\\s+FROM)\\s+([a-z][a-z0-9_]+)")
                .matcher(sql);
        while (matcher.find()) {
            tables.add(matcher.group(1).toLowerCase(Locale.ROOT));
        }
        return tables;
    }

    private String repoRelative(Path source) {
        Path root = findRepoFile("backend").getParent();
        return root.relativize(source.toAbsolutePath()).toString().replace('\\', '/');
    }

    private boolean allowedTenantShared(String module, String table) {
        if ("erp-iam".equals(module) && table.startsWith("sys_")) {
            return true;
        }
        if ("erp-platform".equals(module) && (table.startsWith("plt_") || table.startsWith("sys_"))) {
            return true;
        }
        if ("erp-approval".equals(module) && table.startsWith("apr_")) {
            return true;
        }
        return "mst_file_object".equals(table) && "erp-infra".equals(module);
    }

    private boolean isBusinessTable(String table) {
        return ALL_TABLE_PREFIXES.stream().anyMatch(table::startsWith);
    }

    private List<String> tablesReferencedInJdbc(String code) {
        List<String> tables = new ArrayList<>();
        Matcher matcher = JDBC_SQL_CALL.matcher(code);
        while (matcher.find()) {
            String sql = matcher.group(3) != null ? matcher.group(3) : matcher.group(2);
            tables.addAll(tablesReferenced(sql));
        }
        return tables;
    }

    private List<String> tablesReferenced(String sql) {
        if (sql == null) {
            return List.of();
        }
        List<String> tables = new ArrayList<>();
        Matcher matcher = TABLE_REF.matcher(sql);
        while (matcher.find()) {
            String table = matcher.group(1).toLowerCase(Locale.ROOT);
            if (isBusinessTable(table)) {
                tables.add(table);
            }
        }
        return tables;
    }

    private List<Path> javaFiles(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.toString().contains("/target/"))
                    .sorted().toList();
        }
    }

    private List<Path> configFiles(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> !path.toString().contains("/target/"))
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        return "pom.xml".equals(name) || name.endsWith(".yml") || name.endsWith(".yaml")
                                || name.endsWith(".properties");
                    })
                    .sorted().toList();
        }
    }

    private List<Path> repoDirectories(Path root) throws IOException {
        try (Stream<Path> stream = Files.list(root)) {
            return stream.filter(Files::isDirectory).sorted().toList();
        }
    }

    private Path findRepoFile(String relative) {
        Path current = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6 && current != null; i++) {
            Path candidate = current.resolve(relative);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate " + relative);
    }
}
