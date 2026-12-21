package com.ld.cardealer.infra.tenant;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;

import java.util.List;
import java.util.Locale;

public class ErpDataPermissionHandler implements MultiDataPermissionHandler {

    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        String tableName = table.getName().toLowerCase(Locale.ROOT);
        DataTableCategory category = DataTableRegistry.categoryOf(tableName);
        if (category == null) {
            throw new IllegalStateException("Unclassified business table is blocked: " + tableName);
        }
        if (category == DataTableCategory.PLATFORM || category == DataTableCategory.TENANT_SHARED) {
            return null;
        }
        TenantContext.CurrentUser current = TenantContext.require();
        if (current.hasAllTenantScope()) {
            return null;
        }
        if (current.hasAllStores()) {
            return null;
        }
        long storeId = current.currentStoreId();
        String alias = table.getAlias() != null ? table.getAlias().getName() : tableName;
        if (current.hasRegionScope()) {
            return regionCondition(tableName, category, alias, current);
        }
        if (current.hasSelfScope()) {
            return selfCondition(tableName, category, alias, current);
        }
        if ("hr_department".equals(tableName)) {
            return or(or(storeCondition(alias + ".store_id", 0L),
                            storeCondition(alias + ".store_id", storeId)),
                    existsParent("hr_employee", "department_id", alias + ".id",
                            "p.user_id = " + current.userId()));
        }
        if ("hr_perf_plan".equals(tableName) || "hr_perf_plan_item".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L),
                    storeCondition(alias + ".store_id", storeId));
        }
        if ("hr_ext_sync_log".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L),
                    storeCondition(alias + ".store_id", storeId));
        }
        return switch (category) {
            case STORE_SINGLE -> storeCondition(alias + ".store_id", storeId);
            case STORE_ITEM_INHERITED -> inheritedCondition(tableName, alias, storeId);
            case STORE_COLLABORATIVE -> collaborativeCondition(tableName, alias, storeId);
            default -> throw new IllegalStateException("Unsupported data table category for " + tableName);
        };
    }

    private Expression regionCondition(String tableName, DataTableCategory category, String alias,
                                       TenantContext.CurrentUser current) {
        if (current.permittedStoreIds().isEmpty()) {
            return new EqualsTo(new LongValue(1), new LongValue(0));
        }
        return switch (category) {
            case STORE_SINGLE -> storeIn(alias + ".store_id", current.permittedStoreIds());
            case STORE_ITEM_INHERITED -> inheritedRegionCondition(tableName, alias, current.permittedStoreIds());
            case STORE_COLLABORATIVE -> hrOrCollaborativeRegion(tableName, alias, current.permittedStoreIds());
            default -> throw new IllegalStateException("Unsupported data table category for " + tableName);
        };
    }

    private Expression selfCondition(String tableName, DataTableCategory category, String alias,
                                     TenantContext.CurrentUser current) {
        if ("hr_ext_sync_log".equals(tableName) || "hr_attendance_period_lock".equals(tableName)) {
            return new EqualsTo(new LongValue(1), new LongValue(0));
        }
        String ownerColumn = switch (tableName) {
            case "sal_order" -> "sales_consultant_id";
            case "sal_order_item" -> null;
            case "crm_lead" -> "owner_user_id";
            case "crm_care_task" -> "assignee_user_id";
            case "crm_service_appointment" -> "service_advisor_id";
            case "hr_employee" -> "user_id";
            case "hr_attendance_daily" -> "employee_id";
            case "hr_perf_review" -> "employee_id";
            case "hr_perf_review_item" -> "review_id";
            default -> null;
        };
        if ("sal_order_item".equals(tableName)) {
            return existsParent("sal_order", "id", alias + ".order_id",
                    "p.sales_consultant_id = " + current.userId());
        }
        if ("hr_attendance_daily".equals(tableName)) {
            return existsParent("hr_employee", "id", alias + ".employee_id",
                    "p.user_id = " + current.userId());
        }
        if ("hr_perf_review".equals(tableName)) {
            return existsParent("hr_employee", "id", alias + ".employee_id",
                    "p.user_id = " + current.userId());
        }
        if ("hr_perf_review_item".equals(tableName)) {
            return existsParent("hr_perf_review", "id", alias + ".review_id",
                    "EXISTS (SELECT 1 FROM hr_employee e WHERE e.id = p.employee_id AND e.user_id = "
                            + current.userId() + ")");
        }
        if ("hr_department".equals(tableName)) {
            return or(or(storeCondition(alias + ".store_id", 0L),
                            storeCondition(alias + ".store_id", current.currentStoreId())),
                    existsParent("hr_employee", "department_id", alias + ".id",
                            "p.user_id = " + current.userId()));
        }
        if ("hr_perf_plan".equals(tableName) || "hr_perf_plan_item".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L),
                    storeCondition(alias + ".store_id", current.currentStoreId()));
        }
        if ("hr_ext_sync_log".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L),
                    storeCondition(alias + ".store_id", current.currentStoreId()));
        }
        if (ownerColumn != null) {
            return new EqualsTo(new Column(alias + "." + ownerColumn), new LongValue(current.userId()));
        }
        if (category == DataTableCategory.STORE_ITEM_INHERITED) {
            return inheritedCondition(tableName, alias, current.currentStoreId());
        }
        if (category == DataTableCategory.STORE_COLLABORATIVE) {
            return collaborativeCondition(tableName, alias, current.currentStoreId());
        }
        return storeCondition(alias + ".store_id", current.currentStoreId());
    }

    private Expression inheritedRegionCondition(String tableName, String alias, List<Long> stores) {
        String ids = joinStores(stores);
        return switch (tableName) {
            case "veh_purchase_order_item" -> existsParent("veh_purchase_order", "id", alias + ".po_id",
                    "p.store_id IN (" + ids + ")");
            case "aft_part_purchase_order_item" -> existsParent("aft_part_purchase_order", "id", alias + ".po_id",
                    "p.store_id IN (" + ids + ") OR p.target_store_id IN (" + ids + ")");
            case "aft_part_purchase_receipt_item" -> existsParent("aft_part_purchase_receipt", "id",
                    alias + ".receipt_id",
                    "p.store_id IN (" + ids + ") OR EXISTS (SELECT 1 FROM aft_part_purchase_order po WHERE po.id = p.po_id AND po.target_store_id IN (" + ids + "))");
            case "aft_part_purchase_return_item" -> existsParent("aft_part_purchase_return", "id",
                    alias + ".return_id",
                    "p.store_id IN (" + ids + ") OR EXISTS (SELECT 1 FROM aft_part_purchase_order po WHERE po.id = p.po_id AND po.target_store_id IN (" + ids + "))");
            case "veh_transfer_order_item" -> existsParent("veh_transfer_order", "id",
                    alias + ".transfer_order_id",
                    "p.from_store_id IN (" + ids + ") OR p.to_store_id IN (" + ids + ")");
            case "veh_stocktake_order_item" -> existsParent("veh_stocktake_order", "id",
                    alias + ".stocktake_id", "p.store_id IN (" + ids + ")");
            case "fin_reconciliation_diff" -> existsParent("fin_reconciliation_batch", "id",
                    alias + ".batch_id", "p.store_id IN (" + ids + ")");
            case "aft_part_transfer_order_item" -> existsParent("aft_part_transfer_order", "id",
                    alias + ".transfer_order_id",
                    "p.from_store_id IN (" + ids + ") OR p.to_store_id IN (" + ids + ")");
            default -> throw new IllegalStateException("Unclassified inherited table: " + tableName);
        };
    }

    private Expression collaborativeRegionCondition(String tableName, String alias, List<Long> stores) {
        if ("hr_ext_sync_log".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L), storeIn(alias + ".store_id", stores));
        }
        if ("hr_department".equals(tableName)) {
            return or(or(storeCondition(alias + ".store_id", 0L), storeIn(alias + ".store_id", stores)),
                    existsParent("hr_employee", "department_id", alias + ".id",
                            "p.user_id = " + TenantContext.require().userId()));
        }
        if ("hr_perf_plan".equals(tableName) || "hr_perf_plan_item".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L), storeIn(alias + ".store_id", stores));
        }
        if ("aft_part_purchase_order".equals(tableName)) {
            return or(storeIn(alias + ".store_id", stores),
                    storeIn(alias + ".target_store_id", stores));
        }
        if ("aft_part_purchase_receipt".equals(tableName)
                || "aft_part_purchase_return".equals(tableName)) {
            return or(storeIn(alias + ".store_id", stores),
                    existsParent("aft_part_purchase_order", "id", alias + ".po_id",
                            "p.target_store_id IN (" + joinStores(stores) + ")"));
        }
        if ("crm_campaign".equals(tableName) || "crm_care_rule".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L), storeIn(alias + ".store_id", stores));
        }
        return or(or(storeIn(alias + ".store_id", stores),
                        storeIn(alias + ".from_store_id", stores)),
                storeIn(alias + ".to_store_id", stores));
    }

    private Expression storeIn(String column, List<Long> stores) {
        try {
            String ids = joinStores(stores);
            return CCJSqlParserUtil.parseExpression(column + " IN (" + ids + ")");
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to build region data permission expression", ex);
        }
    }

    private String joinStores(List<Long> stores) {
        return stores.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("-1");
    }

    private Expression hrOrCollaborativeRegion(String tableName, String alias, List<Long> stores) {
        if ("hr_ext_sync_log".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L), storeIn(alias + ".store_id", stores));
        }
        if ("hr_department".equals(tableName)) {
            return or(or(storeCondition(alias + ".store_id", 0L), storeIn(alias + ".store_id", stores)),
                    existsParent("hr_employee", "department_id", alias + ".id",
                            "p.user_id = " + TenantContext.require().userId()));
        }
        if ("hr_perf_plan".equals(tableName) || "hr_perf_plan_item".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L), storeIn(alias + ".store_id", stores));
        }
        return collaborativeRegionCondition(tableName, alias, stores);
    }

    private Expression inheritedCondition(String tableName, String alias, long storeId) {
        return switch (tableName) {
            case "veh_purchase_order_item" -> existsParent("veh_purchase_order", "id", alias + ".po_id",
                    "p.store_id = " + storeId);
            case "aft_part_purchase_order_item" -> existsParent("aft_part_purchase_order", "id", alias + ".po_id",
                    "p.store_id = " + storeId + " OR p.target_store_id = " + storeId);
            case "aft_part_purchase_receipt_item" -> existsParent("aft_part_purchase_receipt", "id",
                    alias + ".receipt_id", "p.store_id = " + storeId + " OR EXISTS (SELECT 1 FROM aft_part_purchase_order po WHERE po.id = p.po_id AND po.target_store_id = " + storeId + ")");
            case "aft_part_purchase_return_item" -> existsParent("aft_part_purchase_return", "id",
                    alias + ".return_id", "p.store_id = " + storeId + " OR EXISTS (SELECT 1 FROM aft_part_purchase_order po WHERE po.id = p.po_id AND po.target_store_id = " + storeId + ")");
            case "veh_transfer_order_item" -> existsParent("veh_transfer_order", "id",
                    alias + ".transfer_order_id",
                    "p.from_store_id = " + storeId + " OR p.to_store_id = " + storeId);
            case "veh_stocktake_order_item" -> existsParent("veh_stocktake_order", "id",
                    alias + ".stocktake_id", "p.store_id = " + storeId);
            case "fin_reconciliation_diff" -> existsParent("fin_reconciliation_batch", "id",
                    alias + ".batch_id", "p.store_id = " + storeId);
            case "aft_part_transfer_order_item" -> existsParent("aft_part_transfer_order", "id",
                    alias + ".transfer_order_id",
                    "p.from_store_id = " + storeId + " OR p.to_store_id = " + storeId);
            default -> throw new IllegalStateException("Unclassified inherited table: " + tableName);
        };
    }

    private Expression collaborativeCondition(String tableName, String alias, long storeId) {
        if ("hr_ext_sync_log".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L),
                    storeCondition(alias + ".store_id", storeId));
        }
        if ("hr_department".equals(tableName)) {
            return or(or(storeCondition(alias + ".store_id", 0L),
                            storeCondition(alias + ".store_id", storeId)),
                    existsParent("hr_employee", "department_id", alias + ".id",
                            "p.user_id = " + TenantContext.require().userId()));
        }
        if ("hr_perf_plan".equals(tableName) || "hr_perf_plan_item".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L),
                    storeCondition(alias + ".store_id", storeId));
        }
        if ("aft_part_purchase_order".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", storeId),
                    storeCondition(alias + ".target_store_id", storeId));
        }
        if ("aft_part_purchase_receipt".equals(tableName)
                || "aft_part_purchase_return".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", storeId),
                    existsParent("aft_part_purchase_order", "id", alias + ".po_id",
                            "p.target_store_id = " + storeId));
        }
        if ("crm_campaign".equals(tableName) || "crm_care_rule".equals(tableName)) {
            return or(storeCondition(alias + ".store_id", 0L),
                    storeCondition(alias + ".store_id", storeId));
        }
        return or(or(storeCondition(alias + ".store_id", storeId),
                        storeCondition(alias + ".from_store_id", storeId)),
                storeCondition(alias + ".to_store_id", storeId));
    }

    private Expression existsParent(String parentTable, String parentIdColumn, String childExpression,
                                    String parentCondition) {
        String sql = "EXISTS (SELECT 1 FROM " + parentTable + " p WHERE p." + parentIdColumn
                + " = " + childExpression + " AND (" + parentCondition + "))";
        try {
            return CCJSqlParserUtil.parseExpression(sql);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to build data permission expression", ex);
        }
    }

    private Expression storeCondition(String column, long storeId) {
        return new EqualsTo(new Column(column), new LongValue(storeId));
    }

    private Expression or(Expression left, Expression right) {
        return new ParenthesedExpressionList<>(new OrExpression(left, right));
    }
}
