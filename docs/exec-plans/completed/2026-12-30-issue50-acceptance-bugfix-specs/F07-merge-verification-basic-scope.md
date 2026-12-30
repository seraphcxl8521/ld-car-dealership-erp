# 子任务 Spec：F07 合流基础范围回归验证与验收证据更新

- 所属计划：[Issue #50 验收缺陷修复实现计划](../2026-12-30-issue50-acceptance-bugfix.md)
- 波次：Wave 2（串行收口）
- 预估时长：8 分钟
- 难度分：3
- 委派智能体：`claude`
- 独立工作树 / 分支：否 / 主工作树（`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`，`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：`F01` ~ `F06` 全部合并回主分支并清理子工作树

## 验证范围（基础范围，不要求全量）

1. **后端纯单测与静态门禁**：
   - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend`
2. **前端单测与构建**：
   - `cd frontend-admin && pnpm test`
   - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend`
3. **后端真实 MySQL 8.0 + Redis 7 定向集成回归（受影响的 6 个类）**：
   - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='AftersalesPurchaseIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,AuditTrailIntegrationTest,Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,AgentOAuthIntegrationTest'`
4. **真实 Demo 栈 E2E 定向回归（修复的 6 个 spec）**：
   - 复位 `erp_demo` + Redis DB 0，确保 `:8080` 后端（使用最新打包 JAR）与 `:5173` 前端健康；
   - 定向运行 `main-flow.spec.ts`、`platform-flow.spec.ts`、`assistant.spec.ts`、`theme-responsive.spec.ts`、`aftersales-flow.spec.ts`、`crm-flow.spec.ts`；
   - 若发现因抽屉化/文案引发的极少量连锁定位器小瑕疵，当场修复并复跑至全绿。
5. **权威质量记录与收尾**：
   - 将真实命令与通过证据更新至 `docs/QUALITY_SCORE.md` 与本修复计划「结果」节；
   - 确认无临时未跟踪垃圾文件（如清理临时 Playwright 配置文件）。

## 交付物

完整真实命令与输出汇总、全绿提交，以及可供评论更新至 Draft PR #51 的修复验证摘要。

## 25 分钟预警 / 30 分钟熔断交接要求

收到预警或熔断指令时，记录已通过的验证项与命令输出、当前卡点用例与日志，保留现场并停止（如无法再拆细则难度 +1 升级为 4 分 `antigravity` 续跑）。
