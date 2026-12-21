package com.ld.cardealer.iam.application;

import java.util.List;

public final class DefaultRoleTemplates {

    public static final List<String[]> ROLES = List.of(
            new String[]{"GROUP_ADMIN", "集团管理员", "ALL_TENANT"},
            new String[]{"GROUP_FINANCE", "集团财务主管", "ALL_TENANT"},
            new String[]{"REGION_MANAGER", "大区/品牌经理", "REGION"},
            new String[]{"STORE_GM", "门店总经理", "STORE"},
            new String[]{"SALES_MANAGER", "展厅经理", "STORE"},
            new String[]{"SALES_CONSULTANT", "销售顾问", "SELF"},
            new String[]{"SERVICE_ADVISOR", "服务顾问", "STORE"},
            new String[]{"WAREHOUSE_KEEPER", "整车/配件库管", "STORE"},
            new String[]{"STORE_FINANCE", "门店财务/出纳", "STORE"},
            new String[]{"HR_ADMIN", "集团人事主管", "ALL_TENANT"},
            new String[]{"STORE_HR", "门店人事专员", "STORE"}
    );

    public static final List<String> AUDIT_VIEW_ROLES = List.of(
            "GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER", "STORE_GM", "STORE_FINANCE");

    public static final List<String[]> PERMISSIONS = List.of(
            new String[]{"audit:log:view", "查看操作审计日志"},
            new String[]{"hr:department:view", "查看部门"},
            new String[]{"hr:department:manage", "管理部门"},
            new String[]{"hr:employee:view", "查看员工档案"},
            new String[]{"hr:employee:manage", "管理员工档案"},
            new String[]{"hr:sync:view", "查看同步配置与日志"},
            new String[]{"hr:sync:manage", "配置并触发同步"},
            new String[]{"hr:attendance:view", "查看考勤"},
            new String[]{"hr:attendance:adjust", "修正考勤"},
            new String[]{"hr:attendance:lock", "锁定考勤月度"},
            new String[]{"hr:attendance:unlock", "解锁考勤月度"},
            new String[]{"hr:performance:view", "查看绩效"},
            new String[]{"hr:performance:plan", "管理考核方案"},
            new String[]{"hr:performance:evaluate", "绩效评分与发起"},
            new String[]{"hr:performance:approve", "绩效定档审批"}
    );

    private DefaultRoleTemplates() {
    }
}
