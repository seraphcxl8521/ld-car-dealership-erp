# 验收子任务 Spec：A03 后端非集成单测与静态架构/配置/SQL 门禁复核

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 1（并行）
- 预估时长：4 分钟
- 难度分：2
- 委派智能体：`codex`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：无
- 环境红线：仅执行免 DB/Redis 的 `make verify-backend`；严禁启动/重启/停止 Docker 容器或操作任何数据库/Redis。

## 验收目标

独立验证后端快速验证层（排除 `@Tag("integration")`）在无需外部 DB/Redis 依赖下的完整通过率，确认模块边界守卫、生产配置校验、AI SPI 单测与静态门禁均有效执行且未被跳过。

## 验收清单

1. 执行 `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend`；
2. 核对 Surefire 报告，确认以下关键测试类均真实运行并通过（非 0 用例、非 skipped）：
   - `ModuleBoundaryArchitectureTest`（含去 H2、去 `StringRedisTemplate`、去 MCP 直接声明、`erp-infra` 零 `cxl-ai` 依赖守卫）；
   - `ProductionConfigTest`；
   - `erp-assistant` / `erp-agent` / `erp-approval` / `erp-bootstrap` 非集成单测。
3. 确认构建后 `git status` 无意外脏文件。

## 交付物

输出命令退出码、各模块 Surefire 用例统计表（运行数/失败数/跳过数）及任何异常日志。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，立即记录已通过模块与阻塞模块日志并停止。
