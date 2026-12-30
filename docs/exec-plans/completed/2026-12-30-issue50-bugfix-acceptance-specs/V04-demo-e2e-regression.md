# 子任务 Spec：V04 真实 Demo 栈 E2E 独立回归

- 所属计划：[Issue #50 验收缺陷修复独立集成验收计划](../2026-12-30-issue50-bugfix-acceptance.md)
- 波次：Wave 2（在主工作树 V02 完成后串行启动）
- 委派智能体：`devin`
- 工作树 / 分支：主工作树（`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`）
- 前置依赖：V02 完成（避免共享 `target` 目录冲突）

## 任务与边界

- 独立复跑受影响的 6 个 Playwright spec，不修改业务源码、不提交、不推送。
- 使用仓库默认 `e2e/playwright.config.ts`，其会自动复位 `erp_demo` + Redis DB 0、重建最新 JAR 并启动 `:8080/:5173`；运行前确认 `:8080`、`:5173` 无残留进程，运行后停止残留 demo 进程并确认端口释放。
- 在 V02 已完成且主工作树可用的前提下执行：

```bash
cd e2e && pnpm exec playwright test tests/main-flow.spec.ts tests/platform-flow.spec.ts tests/assistant.spec.ts tests/theme-responsive.spec.ts tests/aftersales-flow.spec.ts tests/crm-flow.spec.ts
```

- 记录 Playwright 输出、pass/fail 数、耗时、失败截图/trace 路径（如有）；期望 6 spec 全部通过（UG 阶段 F07 为 9 passed）。

## 交付物与报告

- 将完整命令、输出摘要与进程清理确认写入 `/tmp/issue50-bugfix-acceptance/V04-report.md`；
- worker_done 中给出 Pass/Fail、passed/failed/skipped 计数与任何失败用例详情；不得自行修改代码。

## 25/30 分钟交接

收到预警或熔断指令时，记录已通过/失败用例、日志与进程状态，保留现场并停止。
