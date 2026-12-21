package com.ld.cardealer.bootstrap;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ModuleBoundaryArchitectureTest {

    private static final Pattern TABLE_REF = Pattern.compile(
            "(?i)\\b(?:FROM|JOIN|INTO|UPDATE|DELETE\\s+FROM)\\s+([a-z][a-z0-9_]+)");
    private static final Pattern JDBC_SQL_CALL = Pattern.compile(
            "(?s)jdbcTemplate\\s*\\.\\s*(queryForList|queryForObject|queryForMap|query|update|execute)\\s*\\(\\s*(?:[a-zA-Z0-9_]+\\s*,\\s*)?(\"\"\"(.*?)\"\"\"|\"(?:[^\"\\\\]|\\\\.)*\")");

    private static final Map<String, String> MODULE_OWN_PREFIXES = Map.ofEntries(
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
            "aft_", "ana_", "apr_", "crm_", "ext_", "fin_", "hr_", "mst_", "plt_", "sal_", "sys_", "veh_"
    );

    private static final Set<String> PLATFORM_TABLES = Set.of(
            "plt_tenant", "plt_tenant_plan", "plt_support_grant", "plt_platform_user",
            "plt_platform_session", "plt_support_session", "plt_audit_log"
    );

    private static final Set<String> LEGACY_CROSS_MODULE_READS = Set.of(
            // Explicit historical read-only SQL exceptions. Keep this set small and document additions in TD-003.
            "erp-master:MasterController:crm_lead",
            "erp-master:MasterCatalogService:aft_part_stock",
            "erp-master:MasterCatalogService:aft_work_order_part",
            "erp-master:MasterCatalogService:aft_work_order",
            "erp-master:MasterCatalogService:sal_order",
            "erp-master:MasterCatalogService:veh_vehicle_unit",
            "erp-master:MasterCatalogService:mst_warehouse",
            "erp-aftersales:AftersalesInventoryService:mst_part_sku",
            "erp-aftersales:AftersalesInventoryService:mst_part_spu",
            "erp-aftersales:AftersalesInventoryService:sys_store_brand",
            "erp-aftersales:AftersalesPayableReferenceResolver:mst_supplier",
            "erp-aftersales:AftersalesPurchaseService:mst_part_sku",
            "erp-aftersales:AftersalesPurchaseService:mst_part_spu",
            "erp-aftersales:AftersalesPurchaseService:mst_supplier",
            "erp-aftersales:AftersalesPurchaseService:mst_warehouse",
            "erp-aftersales:AftersalesPurchaseService:sys_store_brand",
            "erp-aftersales:AftersalesReversalService:apr_instance",
            "erp-aftersales:AftersalesReversalService:fin_receivable",
            "erp-aftersales:AftersalesService:mst_customer_vehicle",
            "erp-aftersales:AftersalesService:mst_part_sku",
            "erp-aftersales:AftersalesService:mst_part_spu",
            "erp-aftersales:AftersalesService:sys_store_brand",
            "erp-aftersales:AftersalesStocktakeService:mst_part_sku",
            "erp-aftersales:AftersalesStocktakeService:mst_warehouse",
            "erp-aftersales:AftersalesTransferService:mst_warehouse",
            "erp-approval:ApprovalFacade:sys_role",
            "erp-approval:ApprovalFacade:sys_user",
            "erp-approval:ApprovalFacade:sys_user_role",
            "erp-approval:ApprovalRuleService:sys_role",
            "erp-approval:ApprovalRuleService:sys_store",
            "erp-approval:ApprovalRuleService:sys_user",
            "erp-finance:InvoiceService:veh_purchase_order",
            "erp-iam:IamManagementService:mst_brand",
            "erp-iam:EmployeeResignedListener:sys_audit_log",
            "erp-iam:AuthService:plt_tenant",
            "erp-platform:PlatformTenantService:sys_store",
            "erp-platform:PlatformTenantService:sys_user",
            "erp-platform:SupportGrantService:sys_audit_log",
            "erp-master:MasterCatalogService:mst_brand",
            "erp-master:MasterCatalogService:mst_part_spu",
            "erp-master:MasterCatalogService:mst_store_sku_price",
            "erp-master:MasterCatalogService:mst_vehicle_spu",
            "erp-master:MasterCatalogService:sys_store"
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
            if (code.matches("(?s).*\\b(?:INSERT\\s+INTO|UPDATE\\s+|DELETE\\s+FROM)\\s+(?!ana_)[a-z][a-z0-9_]+.*")) {
                violations.add("erp-analytics:" + source.getFileName() + ":unexpected DML on business tables");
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
            return stream.filter(path -> path.toString().endsWith(".java")).sorted().toList();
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
