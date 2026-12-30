# 验收子任务 Spec：A05 后端集成验收（1）核心鉴权/安全/平台/AI/Outbox（8 类）

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 2 / 通道 A（串行第 1 组，与通道 B 并行）
- 预估时长：5 分钟
- 难度分：3
- 委派智能体：`devin`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：Wave 1 完成 + **主任务已重置 `erp_test` 与 Redis DB 1**
- 环境红线：
  - **严禁**调用 `make verify-integration`（它会自行 `DROP DATABASE` / `FLUSHDB`）；
  - **严禁**操作 Docker、MySQL 建删库、Redis 清库或任何 8080/5173 进程；
  - 仅在主任务确认 `erp_test` + Redis DB 1 就绪后，直接运行定向 Maven Surefire 命令。

## 验收目标

在真实 Docker MySQL 8.0（`erp_test`）+ Redis 7（DB 1）上独立复核核心鉴权、Redisson、ShedLock、平台代登、Agent OAuth/MCP、助手与 Schema 门禁（含 T15 修复的 5 处联调回归）。

## 测试范围（8 类）

1. `SchemaInitIntegrationTest`
2. `Phase1BSecurityInfraIntegrationTest`
3. `PasswordChangeIntegrationTest`
4. `PlatformIntegrationTest`
5. `OutboxIntegrationTest`
6. `AgentOAuthIntegrationTest`
7. `AgentMcpGatewayIntegrationTest`
8. `AssistantIntegrationTest`

## 执行命令

```bash
cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-bootstrap -am test \
  -Dgroups=integration -Derp.test.excludedGroups=none -Dsurefire.failIfNoSpecifiedTests=false \
  -Dtest=SchemaInitIntegrationTest,Phase1BSecurityInfraIntegrationTest,PasswordChangeIntegrationTest,PlatformIntegrationTest,OutboxIntegrationTest,AgentOAuthIntegrationTest,AgentMcpGatewayIntegrationTest,AssistantIntegrationTest
```

## 交付物

逐类汇报 Surefire 用例数（Tests run / Failures / Errors / Skipped）与耗时；若有失败，附完整失败用例名、异常堆栈摘要与最小复现命令（不修改代码）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，立即记录已跑完的测试类与结果、当前卡住的测试类，停止执行并回报。
