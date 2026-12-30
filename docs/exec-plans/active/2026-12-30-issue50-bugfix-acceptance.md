# Issue #50 验收缺陷修复独立集成验收计划（F01~F07 / DEF-01~DEF-12）

- 状态：Active（待执行，2026-12-30）
- 负责人：主任务协调器（环境协调、汇总与 PR 更新） + `devin`（独立验收执行）
- 创建日期：2026-12-30
- 关联 Issue：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50)
- 关联 Draft PR：[PR #51](https://github.com/seraphcxl8521/ld-car-dealership-erp/pull/51)
- 关联缺陷修复计划：[2026-12-30-issue50-acceptance-bugfix.md](../completed/2026-12-30-issue50-acceptance-bugfix.md)（已完成）
- 关联前置验收报告：[2026-12-30-auth-redis-shedlock-http-acceptance.md](../completed/2026-12-30-auth-redis-shedlock-http-acceptance.md)（打回修复，DEF-01~DEF-12）
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`
- 主分支：`seraphcxl8521/auth-redis-scheduler-http`（验收基线提交 `984a344`）
- 子任务 Spec 目录：`docs/exec-plans/active/2026-12-30-issue50-bugfix-acceptance-specs/`

## 目标与独立验收范围

对 F01~F07 修复后的提交做独立复核，不直接采信修复阶段 F07 的自测结论，覆盖：

1. **静态与文档独立复核（V01）**：逐项核对 `DEF-01`~`DEF-12` 的源码改动、测试断言、遗留文档口径、ADR-018 计数 34、归档计划与 `QUALITY_SCORE.md` / `AGENTS.md` / `tech-debt-tracker.md`；
2. **纯单测与前端检查（V02）**：独立复跑 `make verify-backend`、`pnpm test`、`make verify-frontend`，并确认静态扫描（主代码无 `new InMemory*`、前端无 `demo-refresh-token`、父 POM Surefire 统一配置）；
3. **真实 MySQL 8.0 + Redis 7 集成回归（V03）**：独立复跑受影响的 6 个集成测试类：`AftersalesPurchaseIntegrationTest`、`PayableAndInvoiceRegistrationIntegrationTest`、`AuditTrailIntegrationTest`、`Phase3BDataAnalyticsIntegrationTest`、`Phase3B2AftersalesCrmAnalyticsIntegrationTest`、`AgentOAuthIntegrationTest`；
4. **真实 Demo 栈 E2E 回归（V04）**：独立复跑受影响的 6 个 Playwright spec：`main-flow.spec.ts`、`platform-flow.spec.ts`、`assistant.spec.ts`、`theme-responsive.spec.ts`、`aftersales-flow.spec.ts`、`crm-flow.spec.ts`；
5. **验收结论与文档更新（V05）**：汇总 V01~V04 证据，给出 Pass/Fail 结论，更新验收计划结果与 `docs/QUALITY_SCORE.md` 独立验收记录；不在验收任务中修改业务源码。

## 并行性与工作树策略

- **Wave 1（并发 3）**：
  - `V01`：独立子工作树 `issue50-bugfix-accept-v01` / 分支 `accept/issue50-bugfix-v01`（只读复核，基于基线提交）；
  - `V02`：主工作树（使用已有真实 `node_modules`，运行后端纯单测与前端测试/构建）；
  - `V03`：独立子工作树 `issue50-bugfix-accept-v03` / 分支 `accept/issue50-bugfix-v03`（真实 MySQL/Redis 定向集成，避免与 V02 共享 Maven `target`）。
- **Wave 2（串行）**：
  - `V04`：主工作树（V02 结束后启动，真实 Demo 栈 E2E，默认 `playwright.config.ts` 自行复位 `erp_demo`/Redis DB 0 并启停 `:8080/:5173`）；
  - `V05`：主工作树（V01~V04 全部结束后启动，汇总并更新验收文档）。
- **委派规则**：全部子任务统一使用 `devin` 智能体；验收阶段只取证、定级与更新验收文档，不修改业务代码、不提交、不推送。

## 调度、台账与 5 分钟巡检规则

1. 同时运行子任务不超过 3 个；派发即更新台账；
2. 每 5 分钟巡检在跑工作树状态、日志与汇报并播报台账；
3. 子任务满 25 分钟未完成发预警，满 30 分钟停止并按已完成记录拆细/升级续跑；
4. V05 汇总结论后由主任务复核、归档验收计划、提交文档、推送分支并评论 Draft PR #51。

### 主任务实时台账

| 编号 | 波次 | 智能体 | 工作树 / 分支 | 派发时间 | 状态 | 最近巡检与摘要 | 验收结论 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `V01` | W1 | `devin` | `issue50-bugfix-accept-v01` / `accept/issue50-bugfix-v01` | 待派发 | Pending | - | - |
| `V02` | W1 | `devin` | 主工作树 | 待派发 | Pending | - | - |
| `V03` | W1 | `devin` | `issue50-bugfix-accept-v03` / `accept/issue50-bugfix-v03` | 待派发 | Pending | - | - |
| `V04` | W2 | `devin` | 主工作树 | 待派发 | Pending | - | - |
| `V05` | W2 | `devin` | 主工作树 | 待派发 | Pending | - | - |

## 验收结果（完成后填写）

- 验收结论：待执行
- 分项证据：待执行
- 遗留问题：待执行
