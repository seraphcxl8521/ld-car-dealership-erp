# ADR-014: 单槽 Docker 发布与 30 秒停机窗口

- 状态：Accepted
- 决策日期：2026-12-26
- 关联文档：[006-ecs-oss-docker-production-topology.md](006-ecs-oss-docker-production-topology.md)、[RELIABILITY.md](../RELIABILITY.md)、[deploy/README.md](../../deploy/README.md)

---

## 1. 背景与问题

当前单机 Docker Compose 发布把镜像构建和容器切换混在一次 `docker compose up -d --build` 里：构建耗时由网络和 Maven/pnpm 缓存决定，切换窗口不可控；`erp-web` 与 `erp-backend` 的 healthcheck 间隔为 30 秒，`depends_on: service_healthy` 最坏会多等一个完整周期；后端未开启优雅停机，容器被停止时会直接打断在途写请求和 SSE 流。

## 2. 约束

- 不引入常驻网关、蓝绿双槽、额外应用节点或 ACR 强依赖；保持单机 Compose 运维方式。
- 不改变 MySQL/Redis 等有状态服务，不改变 `.env` 密钥管理方式。
- 生产迁移仍遵守 Flyway 前向兼容规则。

## 3. 决策

1. **构建与切换分离**：发布脚本 `scripts/release-local.sh <tag>` 先在停机窗口外完成 `docker compose build`（默认复用 `deploy/prod/ecs-app/docker-compose.yml` 与同目录 `.env`，可用 `COMPOSE_FILE` / `ENV_FILE` 覆盖），镜像打不可变 tag（Git commit SHA），切换阶段使用 `up -d --no-build`；同一 tag 重复执行不会触发无意义重建。
2. **优雅停机**：后端开启 `server.shutdown=graceful`（`timeout-per-shutdown-phase: 15s`），容器 `stop_grace_period: 25s`；前端 Nginx 使用 `SIGQUIT` 优雅退出，`stop_grace_period: 10s`。写请求和短请求在窗口内收尾，SSE 流最长等待 15 秒。
3. **缩短健康检查响应延迟**：`erp-backend`、`erp-web` healthcheck 调整为 `interval: 3s`、`timeout: 2s`、`start_interval: 2s`，让 `depends_on: service_healthy` 在后端 ready 后尽快放行前端。
4. **自动化校验与回滚**：切换后检查后端 readiness 与公网入口；失败自动回退到上一 tag，同时记录 `.last_release_tag` 供手动回滚；镜像保留最近 3 个 tag。
5. **迁移约束**：发布版本中的 Flyway 脚本只允许向后兼容的轻量变更；大表加列、补数据等耗时迁移提前独立执行（expand 先行）。

## 4. 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 蓝绿双槽 + 常驻网关 | 真正零停机 | 容器数量、网关配置和运维复杂度增加，不符合当前单机阶段 |
| 双节点 + ALB | 无应用单点 | 需要额外云资源，留待后续按 ADR-006 演进 |
| 维持 `up -d --build` | 改动最小 | 构建时间计入停机，健康检查最坏等 30 秒，停机不可控 |

## 5. 影响与验证

- 2026-12-26 在 192.168.0.200 实测真实切换窗口为 **9.20–9.24 秒**（0.2 秒间隔探针），在 30 秒目标内；同一登录 token 在切换前后访问 `/api/auth/me` 均返回 `code=0`。
- 窗口内用户会看到短暂 502/连接失败，刷新后恢复；登录态由 Redis + JWT 承载，不因发布丢失；MySQL/Redis 不重启。（演进说明：ADR-018 已将租户与平台会话迁入 Sa-Token 有状态 Token + Redis，登录态仍由 Redis 承载且不因发布丢失。）
- 该方案不能消除单机硬件故障或数据层维护造成的停机。
