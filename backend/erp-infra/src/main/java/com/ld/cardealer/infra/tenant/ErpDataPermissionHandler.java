package com.ld.cardealer.infra.tenant;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;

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
        long storeId = current.currentStoreId();
        String alias = table.getAlias() != null ? table.getAlias().getName() : tableName;
        return switch (category) {
            case STORE_SINGLE -> storeCondition(alias + ".store_id", storeId);
            case STORE_ITEM_INHERITED -> inheritedCondition(tableName, alias, storeId);
            case STORE_COLLABORATIVE -> collaborativeCondition(tableName, alias, storeId);
            default -> throw new IllegalStateException("Unsupported data table category for " + tableName);
        };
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
            case "aft_part_transfer_order_item" -> existsParent("aft_part_transfer_order", "id",
                    alias + ".transfer_order_id",
                    "p.from_store_id = " + storeId + " OR p.to_store_id = " + storeId);
            default -> throw new IllegalStateException("Unclassified inherited table: " + tableName);
        };
    }

    private Expression collaborativeCondition(String tableName, String alias, long storeId) {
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
