# T16：E2E 配置切 MySQL/Redis 与权威文档同步

- **所属波次**：Wave 5（串行，主工作树）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：6 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：主工作树 / `seraphcxl8521/auth-redis-scheduler-http`
- **前置依赖**：`T15`

## 目标

将 Playwright E2E 配置切换到真实 Docker MySQL + Redis 演示库，静态重生成 `docs/generated/db-schema.md`，并按仓库 `AGENTS.md` 约定同步更新全部权威文档与验证证据。

## 独占改动文件

- `e2e/playwright.config.ts`
- `e2e/playwright-demo.config.ts`（如存在）
- `docs/generated/db-schema.md`（由 `make generate-db-schema` 生成，禁止手改）
- `ARCHITECTURE.md`
- `docs/SECURITY.md`
- `docs/FRONTEND.md`
- `docs/RELIABILITY.md`
- `docs/QUALITY_SCORE.md`
- `AGENTS.md`

## 实施要求

1. **E2E 配置适配**：
   - 更新 `e2e/playwright.config.ts`（及 `playwright-demo.config.ts` 如有），在启动后端前确认或拉起 `docker-compose.demo.yml` 的 MySQL + Redis 并重置 `erp_demo` 库，去掉对 H2 文件库的清理假设。
2. **重生成 Schema 文档**：
   - 运行 `make generate-db-schema`，确认 `docs/generated/db-schema.md` 反映 97 张表（移除 `sys_user_session` / `plt_platform_session`，新增 `shedlock`）。
3. **同步权威文档**（只记录已验证的真实状态，不编造未运行的验证）：
   - `ARCHITECTURE.md` & `AGENTS.md`：更新当前状态（97 表、Sa-Token + Redis、Redisson 单连接池、ShedLock JDBC、axios、MCP SDK 传递管理、去 H2 分层测试）并登记 ADR-018 链接；
   - `docs/SECURITY.md`：更新会话管理（Sa-Token 双通道 + 滑动续期 + `kickout` + `token_version` 联动）、删除双模式内存降级与 JWT 黑名单描述；
   - `docs/FRONTEND.md`：记录 `axios` 双实例与 SSE 原生 `fetch` 边界；
   - `docs/RELIABILITY.md`：记录 `docker-compose.demo.yml` 与 ShedLock 分布式锁；
   - `docs/QUALITY_SCORE.md`：如实登记 `T15` 跑通的命令与基础验证范围（标注未跑的全量项）。

## 基础验收标准

- `make generate-db-schema` 再次运行无 diff；
- `rg "sys_user_session|plt_platform_session" docs/generated/db-schema.md` 输出为空，且包含 `shedlock`；
- `GLOSSARY.md` 未被污染（未新增底层框架词）。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
