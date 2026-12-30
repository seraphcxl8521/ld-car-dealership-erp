# 子任务 Spec：V03 真实 MySQL 8.0 + Redis 7 定向集成回归

- 所属计划：[Issue #50 验收缺陷修复独立集成验收计划](../2026-12-30-issue50-bugfix-acceptance.md)
- 波次：Wave 1（并行）
- 委派智能体：`devin`
- 工作树 / 分支：独立子工作树 `issue50-bugfix-accept-v03` / `accept/issue50-bugfix-v03`
- 前置依赖：无

## 任务与边界

- 独立复跑受影响的 6 个集成测试类，不修改业务源码、不提交、不推送、不启动 Demo 栈/前端。
- 允许执行 `make verify-integration`（其会重置 `erp_test` 库 + Redis DB 1，使用共享 Docker MySQL 8.0 / Redis 7 容器）；不得重置 `erp_demo` / Redis DB 0，不得停止 Docker 容器。
- 在子工作树当前基线执行：

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='AftersalesPurchaseIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,AuditTrailIntegrationTest,Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,AgentOAuthIntegrationTest'
```

- 核查 surefire 报告逐类用例数与失败情况：期望 6 类 35/35 通过（AftersalesPurchase 5、PayableAndInvoiceRegistration 3、AuditTrail 5、Phase3BDataAnalytics 10、Phase3B2AftersalesCrmAnalytics 5、AgentOAuth 7）；如实际计数不同，如实记录并按实际为准。
- 记录 `backend/erp-bootstrap/target/surefire-reports/` 相关汇总与退出码。

## 交付物与报告

- 完整命令输出/退出码/逐类 counts 写入 `/tmp/issue50-bugfix-acceptance/V03-report.md`；
- worker_done 中给出 Pass/Fail、逐类计数与任何失败堆栈摘要；不得自行修改代码，失败如实上报。

## 25/30 分钟交接

收到预警或熔断指令时，记录已跑通用例、当前失败/卡点与日志路径，保留现场并停止。
