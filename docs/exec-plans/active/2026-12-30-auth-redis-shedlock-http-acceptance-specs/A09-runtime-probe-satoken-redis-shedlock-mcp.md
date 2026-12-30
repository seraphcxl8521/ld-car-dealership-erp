# 验收子任务 Spec：A09 运行时联调探针（Sa-Token / Redis / ShedLock / MCP 实态核验）

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 2 / 通道 B（串行第 1 组，与通道 A 并行）
- 预估时长：6 分钟
- 难度分：3
- 委派智能体：`codex`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：Wave 1 完成 + **主任务已启动并确认 Demo 后端 `:8080`（`erp_demo` + Redis DB 0）健康**
- 环境红线：
  - 严禁启停/重启后端、前端或 Docker 容器；
  - 对 MySQL 与 Redis 仅允许执行**只读查询**（`SELECT`、`SCAN`、`TTL`、`TYPE`），严禁 `FLUSHDB`、`DEL`、`DROP` 或 `KEYS *`。

## 验收目标

针对真实运行中的 Demo 后端（`http://127.0.0.1:8080`）+ MySQL `erp_demo` + Redis DB 0 做端到端协议级与存储级状态核验，确认新基础设施在真实进程（非 MockMvc）下真实生效。

## 验收清单

1. **Sa-Token 租户登录与滑动续期**：
   - 使用 Demo 租户账号（如 `1001 / sales-a1 / demo1234`）调用登录接口，确认返回有状态随机 Token（非三段式 JWT）且不含 `refreshToken`；
   - 只读查询 Redis DB 0（用 `SCAN`，禁止 `KEYS`），确认 Sa-Token 会话 Key 真实落地且 TTL > 0；
   - 携该 Token 访问业务受保护接口返回 200，确认滑动续期生效。
2. **下线接口校验**：
   - 调用 `POST /api/auth/refresh` 确认返回 404/405（已彻底下线）。
3. **登出 / 踢下线与 `token_version`**：
   - 登出后复用旧 Token 访问受保护接口返回 401；
   - 确认平台运营登录（双 `StpLogic` 隔离）与租户 Token 不互通（平台 Token 不可直接当租户 Token 使用，反之亦然）。
4. **ShedLock 真实落地**：
   - 只读查询 MySQL `erp_demo.shedlock` 表，确认表结构存在且定时任务触发后写入锁记录（`name`、`lock_until`、`locked_at`、`locked_by`）。
5. **外部 Agent / MCP 元数据探活**：
   - 访问 OAuth/MCP 公开发现端点（如 `/.well-known/oauth-authorization-server` 或 `/mcp` 未鉴权探测），确认网关正常响应且未泄露敏感信息。

## 交付物

输出每项探针的真实请求路径、HTTP 状态码、脱敏响应摘要及 Redis/MySQL 只读观测证据（严禁在日志/报告中打印真实密码或完整生产级凭证）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，记录已完成探针项与证据、剩余未核验项并停止。
