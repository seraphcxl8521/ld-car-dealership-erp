# 子任务 Spec：V02 后端纯单测/静态门禁与前端检查独立复跑

- 所属计划：[Issue #50 验收缺陷修复独立集成验收计划](../2026-12-30-issue50-bugfix-acceptance.md)
- 波次：Wave 1（并行）
- 委派智能体：`devin`
- 工作树 / 分支：主工作树（`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`）
- 前置依赖：无

## 任务与边界

- 只做独立复跑取证，不修改业务源码、不提交、不推送、不运行 Docker/MySQL/Redis 集成测试、不启动 Demo 栈。
- 在主工作树当前 `984a344`（含验收计划文档改动前基线）执行以下真实命令，原样记录退出码、关键输出/测试计数与失败摘要：

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend
cd frontend-admin && pnpm test
JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend
```

- 同时独立执行静态扫描并保存输出：
  - `rg -n 'new InMemory' backend --glob '**/src/main/**'`（必须为空）
  - `rg -n 'demo-refresh-token' frontend-admin/src`（必须为空）
  - `rg -n 'excludedGroups' backend/pom.xml backend/erp-bootstrap/pom.xml`（确认父 POM 统一配置、bootstrap 无重复）
  - `git status --short`（确认没有业务源码未提交改动）

## 交付物与报告

- 将完整命令、退出码、测试数量/失败摘要写入 `/tmp/issue50-bugfix-acceptance/V02-report.md`；
- 在 worker_done 中明确给出三个验证命令的结论（Pass/Fail）与任何新发现问题；不得因为命令失败而自行修改代码，应如实汇报并附错误摘要。

## 25/30 分钟交接

收到预警或熔断指令时，记录已通过的验证项、命令输出与剩余项，保留现场并停止。
