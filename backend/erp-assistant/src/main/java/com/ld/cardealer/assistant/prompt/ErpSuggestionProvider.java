package com.ld.cardealer.assistant.prompt;

import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.core.principal.PrincipalContext;

import java.util.ArrayList;
import java.util.List;

/**
 * 按当前页面路由返回 4S 店 ERP 快捷问题，保留原有业务问法。
 */
public class ErpSuggestionProvider implements SuggestionProvider {

    @Override
    public List<String> suggestedQuestions(PrincipalContext principal, String currentPath,
                                           List<KnowledgeModels.Route> permittedRoutes) {
        String path = currentPath == null ? "" : currentPath.trim();
        List<String> questions = new ArrayList<>();
        if (path.startsWith("/sales-orders") || path.startsWith("/delivery")) {
            questions.addAll(List.of(
                    "新车订单满足什么条件才能交车？",
                    "交车时提示 PDI 未通过怎么处理？",
                    "怎么申请特批放车？"
            ));
        } else if (path.startsWith("/vehicles") || path.startsWith("/purchases") || path.startsWith("/vehicle/")) {
            questions.addAll(List.of(
                    "整车采购入库怎么操作？",
                    "车辆质损隔离后怎么处理？",
                    "怎么发起跨店调拨？"
            ));
        } else if (path.startsWith("/finance")) {
            questions.addAll(List.of(
                    "日终对账差异怎么处理？",
                    "月度关账前需要检查什么？",
                    "反关账怎么发起和审批？"
            ));
        } else if (path.startsWith("/aftersales")) {
            questions.addAll(List.of(
                    "售后工单派工前要签什么？",
                    "配件 FIFO 领料怎么操作？",
                    "售后反结算怎么走？"
            ));
        } else if (path.startsWith("/iam") || path.startsWith("/system")) {
            questions.addAll(List.of(
                    "怎么给员工分配角色？",
                    "门店切换后数据范围怎么生效？",
                    "怎么给门店开通品牌授权？"
            ));
        } else if (path.startsWith("/hr")) {
            questions.addAll(List.of(
                    "考勤月度锁定后怎么解锁？",
                    "绩效考核单怎么提交审批？",
                    "系统支持给员工算工资和个税吗？"
            ));
        } else if (path.startsWith("/crm")) {
            questions.addAll(List.of(
                    "怎么新建线索？",
                    "关怀任务怎么完成？",
                    "预约到店后怎么接车？"
            ));
        } else {
            questions.addAll(List.of(
                    "新车订单满足什么条件才能交车？",
                    "怎么发起跨店调拨？",
                    "日终对账差异怎么处理？",
                    "系统支持给员工算工资和个税吗？"
            ));
        }
        for (String extra : List.of(
                "怎么发起特批放车？",
                "配件 FIFO 领料怎么操作？",
                "月度关账前需要检查什么？"
        )) {
            if (questions.size() < 5 && !questions.contains(extra)) {
                questions.add(extra);
            }
        }
        return questions.stream().limit(5).toList();
    }
}
