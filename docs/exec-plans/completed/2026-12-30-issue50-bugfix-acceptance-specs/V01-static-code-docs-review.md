# 子任务 Spec：V01 静态与文档独立复核（DEF-01~DEF-12）

- 所属计划：[Issue #50 验收缺陷修复独立集成验收计划](../2026-12-30-issue50-bugfix-acceptance.md)
- 波次：Wave 1（并行）
- 委派智能体：`devin`
- 工作树 / 分支：独立子工作树 `issue50-bugfix-accept-v01` / `accept/issue50-bugfix-v01`
- 前置依赖：无

## 任务与边界

- 仅做只读复核，不修改任何仓库文件、不提交、不推送、不启动/停止 Demo 栈。
- 以基线提交 `984a344` 为目标，阅读修复计划 `docs/exec-plans/completed/2026-12-30-issue50-acceptance-bugfix.md` 与原始验收报告 `docs/exec-plans/completed/2026-12-30-auth-redis-shedlock-http-acceptance.md`，逐项独立核对并对每项给出 `Pass` / `Fail` 与证据（文件:行号或命令输出摘要）。

## 必须核对项

1. `DEF-01` / `DEF-03`：`backend/erp-finance/.../PayableMapper.java` 的 `applyPayment` 与 `reduceUnpaid` 是否将 `status` / `paid_at(closed_at)` 的 `CASE` 放在金额列更新之前；`PayableAndInvoiceRegistrationIntegrationTest.java` 是否有 50% 部分付款保持 `PARTIAL_PAID` 的回归断言；检查是否存在同源遗漏（记录范围外 `ReceivableMapper` 的 `TD-020`）。
2. `DEF-02`：`AnalyticsSummaryService.java` 是否移除 `(Timestamp)` 强转并复用安全时间转换，排查同文件其他 JDBC 时间强转；新增单测覆盖 `LocalDateTime`、`Timestamp`、`null`。
3. `DEF-04` / `DEF-05` / `DEF-06`：6 个 E2E spec（`main-flow`、`platform-flow`、`assistant`、`theme-responsive`、`aftersales-flow`、`crm-flow`）定位器/断言是否对齐当前页面源码（抽样核对页面组件按钮、标题、抽屉、默认渠道与 401 语义）。
4. `DEF-07` / `DEF-08`：遗留文档是否统一为 Docker MySQL 8.0 + Redis 7、97 表（96 业务 + `shedlock`）、Sa-Token 有状态 Token；`deploy/h2/README.md` 是否明确废弃；`e2e/demo-report.ts` footer 是否改为 `erp_demo`；ADR-018 计数是否为 34；抽查 `README.md`、`README-DEMO.md`、`docs/demo-playbook.md`、`docs/demo-operation-manual.md`、`docs/mcp-integration-guide.md`。
5. `DEF-09`：`backend/erp-bootstrap/src/main/resources/application.yml` 是否有 `cxl.ai.mcp.resource-metadata-url` 绝对 URL 配置；`AgentOAuthIntegrationTest` 是否断言 `resource_metadata` 以 `http://` 或 `https://` 开头并指向 `/.well-known/oauth-protected-resource`；核查测试 resources `application.yml` 遮蔽情况是否已有说明或测试属性覆盖。
6. `DEF-10`：`ErpAiRateLimiter`、`ErpEphemeralStateStore`、`AssistantConfig` 是否移除生产路径 `new InMemory*` 回退并 fail-fast；`rg -n 'new InMemory' backend --glob '**/src/main/**'` 必须为空；检查 `ErpEphemeralStateStore` 的 `@Autowired` 注入点是否修复多构造器问题。
7. `DEF-11`：`frontend-admin/src/api/http.ts` 是否不再残留 `demo-refresh-token`；`rg -n 'demo-refresh-token' frontend-admin/src` 必须为空。
8. `DEF-12`：Surefire `excludedGroups` 是否在 `backend/pom.xml` 的 pluginManagement/统一配置生效，`backend/erp-bootstrap/pom.xml` 是否移除重复声明；抽查各模块不覆盖父配置。
9. 文档与归档：确认缺陷修复计划及 Specs 已归档到 `docs/exec-plans/completed/`，`AGENTS.md`、`docs/QUALITY_SCORE.md`、`docs/exec-plans/tech-debt-tracker.md` 的记录与当前提交一致，无临时未跟踪垃圾文件、无残留探测进程依赖。

## 环境与命令

- 可使用只读命令：`git diff 53e5750..984a344`、`git log`、`rg`、`sed`/`cat`、`git status`；不得执行写文件、Docker 操作、测试启动、提交推送。
- 将完整复核结论写入 `/tmp/issue50-bugfix-acceptance/V01-report.md`（包含逐项 Pass/Fail、证据、发现的问题/风险），并在 worker_done 中摘要汇报。

## 25/30 分钟交接

收到预警或熔断指令时，记录已完成核对项与未核对项、已执行命令摘要，保留现场并停止。
