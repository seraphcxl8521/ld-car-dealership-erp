# 验收子任务 Spec：A01 代码/POM/ADR-018 静态合规与架构红线审计

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 1（并行）
- 预估时长：5 分钟
- 难度分：2
- 委派智能体：`codex`
- 工作树 / 分支：主工作树（`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`，`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：无
- 环境红线：纯只读审计，严禁修改仓库代码、严禁操作 Docker/DB/Redis 或任何运行中服务进程。

## 验收目标

对照 [ADR-018](../../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md) 与 [ADR-016](../../../design-docs/016-cxl-ai-copilot-kit-integration.md) 逐项静态审计源码、POM、配置与 SQL，确认 6 项改造无残留、无架构红线回退。

## 验收清单

1. **Sa-Token 鉴权收口**：
   - `backend/` 下无 `JwtTokenProvider`、`IamSessionMapper`、`/api/auth/refresh`、`sys_user_session`、`plt_platform_session` 业务引用；
   - `ErpStpKit` 定义租户/平台双 `StpLogic`；改密/停用/离职路径同步调用 Sa-Token `kickout` 与 `token_version` 递增；
   - 平台只读代登（`plt_support_session`）与外部 Agent OAuth 2.1（`/mcp`）保持独立。
2. **Redisson 收敛与去降级**：
   - `backend/` 主代码无 `StringRedisTemplate`、`KEYS *`、`erp.redis.enabled`、生产态 `InMemory*`（分布式锁/限流/安全状态/分析缓存）残留；
   - `erp-infra` 的 `pom.xml` 对 `cxl-ai-copilot-kit`（`com.cxl.ai` / `ai-runtime-satoken` 等）保持**零依赖**；
   - 16 个后端 Maven 模块数不变。
3. **ShedLock 覆盖**：
   - 确认全部 5 个业务 `@Scheduled` 任务（`OutboxDispatcher`、`VehicleLockScheduler`、`CrmCareTaskScheduler`、`AnalyticsSummaryService`、`HrSyncService`）均标注 `@SchedulerLock`；
   - `ShedLockConfig` 使用 JDBC `JdbcTemplateLockProvider` + `usingDbTime()`。
4. **MCP SDK 与去 H2**：
   - `backend/pom.xml` 与 `backend/erp-agent/pom.xml` 无 `io.modelcontextprotocol.sdk` 直接声明；
   - 全仓 `pom.xml` 与 `application*.yml` 无 `com.h2database` / `jdbc:h2` 残留；
   - `application*.yml` 中 `cxl.ai.oauth.jwt-secret` 保持 `${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}` 向后兼容。
5. **敏感信息检查**：确认新增/改动配置与脚本无硬编码真实密钥、Token 或生产密码。

## 交付物

输出结构化验收记录（逐项 Pass/Fail + 真实 `rg` 命令与结果摘要 + 发现缺陷的精确文件路径与行号）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，立即停止剩余审计项，输出已完成条目列表、已发现问题与剩余未核查项清单。
