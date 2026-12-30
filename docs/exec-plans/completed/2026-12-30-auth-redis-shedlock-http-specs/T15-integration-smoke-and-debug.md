# T15：真实 MySQL 8.0 + Redis 7 基础集成冒烟与跨层联调修复

- **所属波次**：Wave 4（串行，主工作树）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：8 分钟
- **难度分**：4（跨 MySQL 8.0 + Redisson + Sa-Token Redis + ShedLock + Agent OAuth 首次端到端合流排障，不可再拆）
- **委派智能体**：`antigravity`
- **工作树 / 分支**：主工作树 / `seraphcxl8521/auth-redis-scheduler-http`
- **前置依赖**：`T08`、`T09`、`T11`、`T13`、`T14`（Wave 1~3 已全部合并回主工作树）

## 目标

在真实 Docker MySQL 8.0 + Redis 7 环境下完成首次全栈合流编译、静态门禁与**基础核心集成测试冒烟回归**，修复合流暴露的跨层问题（Sa-Token 序列化、Redisson 编解码、ShedLock 锁表、MySQL 8.0 严格模式差异、多测试类状态隔离等）。

> **测试覆盖原则**：仅覆盖本次改造相关的核心基础范围，不要求强行重写全部 35 个历史业务集成测试；若非核心业务测试在真实 MySQL 下存在轻微适配问题可顺手修复，否则记录清单留待后续。

## 改动范围

- 主工作树内所有因合流联调暴露缺陷的后端/测试文件。

## 实施要求

1. **先跑快速层验证**：
   - 执行 `make verify-backend`（纯单测 + `ModuleBoundaryArchitectureTest` + `ProductionConfigTest`），确保全绿。
2. **启动本地真实 MySQL 8.0 + Redis 7**：
   - 执行 `docker compose -f docker-compose.demo.yml up -d --wait`，初始化干净 `erp_test` 库与清空 Redis DB 1。
3. **运行基础核心集成测试冒烟组**：
   - `SchemaInitIntegrationTest`（MySQL 8.0 97 表 + 中文注释 + `shedlock` 豁免）
   - `Phase1BSecurityInfraIntegrationTest`（Sa-Token 登录/滑动续期/登出/踢下线、Redisson 分布式锁与滑动窗口限流、登录失败锁定）
   - `PasswordChangeIntegrationTest`（改密同步 `kickout` + `token_version++`）
   - `PlatformIntegrationTest`（平台 `StpLogic("platform")` 登录、防串权、技术支持只读 `IMPERSONATED` 隔离）
   - `OutboxIntegrationTest`（ShedLock + Outbox 调度）
   - `AgentOAuthIntegrationTest` & `AgentMcpGatewayIntegrationTest`（`agent-mcp-spring-boot-starter` 传递 MCP SDK、`ErpAgentJwtTokenCodec` 密钥兼容与 `token_version` 熔断、`RedissonEphemeralStateStore`）
   - `AssistantIntegrationTest`（`RedissonRateLimiter` 与帮助助手 L0 问答）
4. **修复联调中发现的任何问题并复跑通过**，同时补齐前端 `make verify-frontend` 复核。

## 基础验收标准

- `make verify-backend` 全绿；
- 上述 8 个核心基础集成测试类在真实 Docker MySQL 8.0 + Redis 7 上全部通过；
- `make verify-frontend` 全绿；
- 保留真实命令与输出作为验证证据（供 `T16` 登记至 `docs/QUALITY_SCORE.md`）。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成（已通过的测试类清单）**：
- **已改动文件**：
- **剩余未通过的测试类与具体报错堆栈摘要**：
