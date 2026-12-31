# Reliability

> 职责：记录运行环境、部署拓扑、监控、备份恢复和故障处理方案。
> 当前状态：本地 Docker 与阿里云双 ECS + OSS 全容器化生产拓扑已定稿（基线日期：2026-12-18，详见 [ADR-006](design-docs/006-ecs-oss-docker-production-topology.md)）；2026-12-30 按 [ADR-018](design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md) 新增轻量 `docker-compose.demo.yml`（MySQL 8.0 + Redis 7），演示与集成测试已切到真实 MySQL/Redis，5 个定时任务接入 ShedLock JDBC 分布式锁；生产环境搭建、备份恢复与演练仍属后续工作。

## 运行环境与部署拓扑

### 1. 本地 / 测试环境（Docker Compose）

本地开发、演示与集成测试使用仓库根目录的轻量 `docker-compose.demo.yml`（`mysql:8.0` + `redis:7-alpine`，仅监听 `127.0.0.1`）：

- **库与 Redis 物理隔离**：演示与 Playwright E2E 使用 `erp_demo` + Redis DB 0；集成测试使用独立 `erp_test` + Redis DB 1。`make demo-infra-reset` 重建 `erp_demo` 并清空 Redis DB 0；`make verify-integration` 重建 `erp_test` 并清空 Redis DB 1；`e2e/playwright*.config.ts` 在启动后端前执行 `make demo-infra-reset` 拉起/确认容器健康并重置演示库。
- **快速重置入口**：`make demo-up`、`make demo-reset`、`make demo-infra-reset`、`make verify-integration`、`make verify-e2e`；不再使用 H2 文件库或内存降级。

共享数据服务定义在 `deploy/compose/base.yml`（`mysql:8.0` + `redis:7-alpine`），由根目录 `docker-compose.demo.yml`、`deploy/local/docker-compose.yml` 和 `deploy/prod/ecs-data/docker-compose.yml` 通过 `include` 复用；各层只覆盖端口、凭据、数据卷和部署差异。本地完整仿真 `deploy/local/docker-compose.yml` 一键拉起完整依赖：

- `erp-backend`：Spring Boot 3.x（Java 21）模块化单体容器
- `erp-nginx`：托管 Vue PC 后台与移动端 H5 静态资源，反向代理 `/api/**` 至后端
- `mysql`：MySQL 8.0（挂载持久化 Volume，Flyway 启动自动校验并迁移）
- `redis`：Redis 7.x
- `minio`：S3 兼容对象存储（模拟阿里云 OSS，预置私有桶）

### 2. 阿里云生产环境拓扑（双 ECS + OSS 全容器化起步）

初期仅付费采购 **2 台阿里云 ECS + OSS**（配套免费的 **ACR 个人版** 与 **ECS 基础云监控**），采用**应用与数据双机分离 + 全 Docker 容器化**架构，在严格控本的前提下隔离计算与存储 IO（详细取舍见 [ADR-006](design-docs/006-ecs-oss-docker-production-topology.md)）：

| 节点 / 层级 | 选型与组件 | 部署与隔离约定 |
| --- | --- | --- |
| 应用节点 `ECS-App` | 1 台 ECS（绑定固定 EIP + ICP 备案域名）+ `erp-nginx` + `acme.sh/Certbot` + `erp-backend` | Nginx 负责 HTTPS 443 终止、静态资源托管与 `/api/**` 反向代理，证书自动续期；安全组公网仅放行 80/443，禁止暴露 `/actuator/**`；固定 EIP 同时作为外呼出口满足支付/签章/企微白名单 |
| 数据节点 `ECS-Data` | 1 台 ECS（**禁绑公网 IP**）+ Docker `mysql`（8.0）+ Docker `redis`（7.x）+ 定时备份/归档任务 | 独立云盘挂载 `/data/mysql` 与 `/data/redis`；安全组仅放行 `ECS-App` 内网访问 `3306`/`6379`；通过同地域 OSS 内网 Endpoint 备份、通过 ACR 个人版内网地址拉镜像，全程无公网暴露 |
| 镜像仓库 | 阿里云 ACR 个人版（免费） | CI/本地构建后按 Git Commit Tag 推送，禁止生产拉取 `latest`；两台 ECS 走 VPC 内网拉取，不在生产机编译 |
| 对象存储 | 阿里云 OSS（业务私有桶 + 备份/审计归档私有桶） | 后端与备份任务走 OSS 内网 Endpoint（免流量费）；客户端走公网 HTTPS STS/预签名 URL 直传与短时预览 |
| 合规与演进 | ICP 备案域名 + 固定 EIP；未来可无痛平迁托管 | 业务代码零改造即可按需演进：`ECS-Data` → RDS 高可用版 + Tair 主从版；`ECS-App` 前挂 ALB 并扩容多机（或迁移 SAE/ACK） |

## 数据库迁移与 Schema 变更

- 首次安装使用 `backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql`（demo/local-docker 使用由基线和 demo seed 生成的 `db/init/demo/V1__demo_init.sql`），均为压平后的单一 `V1` 基线（共 97 张表：96 张业务表 + 第三方框架表 `shedlock`；已删除 `sys_user_session` / `plt_platform_session`，业务表含 5 张 `ana_*` 轻汇总表、10 张 `hr_*` 人力表、2 张 `ai_*` 助手表与 2 张 `agt_oauth_*` 外部 Agent 表，0 `ALTER TABLE`；`shedlock` 在 Schema 门禁中豁免审计列/扩展列约束）。**首次生产发布前可将迁移压平回单一 `V1`；一旦发布生产环境，严禁修改既有 `V1` 及任何已发布迁移脚本，所有变更必须通过追加 `V2+` 增量迁移完成**——通过 `db/migration/common/` 与 `db/migration/mysql/` 下的 **Flyway** 版本化 SQL 管理（按 `V{seq}__{desc}.sql` 命名，当前迁移目录仅保留 `.gitkeep`）。
- 遵循向后兼容优先原则（先加列/加表，确认新版本稳定后再清理废弃结构），避免大表锁表导致 4S 店白天高峰期业务中断。
- 每次迁移变更同步重新生成 [docs/generated/db-schema.md](generated/db-schema.md) 并在 CI 校验无漂移。

## 定时任务与分布式锁（ADR-018）

- **ShedLock JDBC**：引入 `shedlock-spring 6.11.0` + `shedlock-provider-jdbc-template 6.11.0`，`LockProvider` 使用 `JdbcTemplateLockProvider` + `usingDbTime()`（数据库权威时钟，抗 Redis 重启丢锁并消除节点时钟漂移）；默认 `lockAtMostFor=PT10M`，锁状态存于 `shedlock` 表。
- **覆盖范围**：全部 5 个 `@Scheduled` 任务均加 `@SchedulerLock`——`AnalyticsSummaryService`（`erp:analytics:daily-refresh`，`PT30M`/`PT10S`）、`CrmCareTaskScheduler`（`erp:crm:care-scan`，`PT15M`/`PT10S`）、`VehicleLockScheduler`（`erp:vehicle:lock-scan`，`PT5M`/`PT5S`）、`HrSyncService`（`erp:hr:attendance-sync`，`PT15M`/`PT10S`）与 `OutboxDispatcher`（`erp:outbox:dispatch`，`PT2M`/`PT1S`）；`cxl-ai-copilot-kit` 的本地内存知识包热重载（30s）保持每实例独立执行，不加分布式锁。
- **Redis 单连接池**：业务侧 `DistributedLock`（Redisson `RLock`，15s 短事务锁，冲突返回 409）与 `RateLimiter`（Redisson `RScript` 滑动窗口）与 Sa-Token、分析缓存共用 `redisson-spring-boot-starter` 管理的单一连接池；已移除 `erp.redis.enabled` 内存降级。

## 数据持久性与备份恢复目标（待演练验证）

- **Docker MySQL（`ECS-Data`）**：
  - 开启 `binlog_format=ROW`、`sync_binlog=1`、`innodb_flush_log_at_trx_commit=1`，数据目录挂载独立云盘（开启云盘自动快照作二道防线）。
  - 定时备份任务每日凌晨执行全量备份（XtraBackup 或 `mysqldump --single-transaction --source-data=2`）并经 OSS 内网 Endpoint 上传私有备份桶（保留 >= 30 天），同时**每 5–15 分钟增量同步 Binlog 至 OSS**，支持按时间点恢复（PITR）。
  - 容灾目标：**RPO <= 15 分钟，RTO <= 1–2 小时**（单机故障需新建节点并从 OSS 全量+Binlog 恢复；上线前必须完成至少一次恢复演练并记录到 [QUALITY_SCORE.md](QUALITY_SCORE.md)）。
- **阿里云 OSS**：业务桶开启版本控制（针对合同与重要单据前缀）及防误删策略，临时未关联业务的孤儿上传文件通过生命周期规则定期清理；审计归档桶开启 **WORM 合规保留 5 年不可删改**。
- **Docker Redis（`ECS-Data`）**：承载 Sa-Token 登录会话、权限缓存、限流窗口、安全状态与短时分布式锁；挂载独立卷并设置合理 `maxmemory` 与淘汰策略（避免 OOM 驱逐会话与分布式锁），重启后允许用户重新登录与缓存回源；ShedLock 锁存于 MySQL `shedlock` 表，不受 Redis 重启影响。

## 可观测性

- **健康检查**：暴露 Spring Boot Actuator `/actuator/health/liveness` 与 `/actuator/health/readiness`（仅宿主机/内网巡检可达，Nginx 严禁暴露公网）。
- **结构化日志**：JSON 格式输出，统一注入 `trace_id`、`tenant_id`、`store_id`、`user_id`（严禁记录敏感明文）；走 Docker `json-file` 严格配置日志轮转（如 `max-size: 50m, max-file: 5`）防打满磁盘。
- **极简监控与告警（ECS 免费云监控 + 宿主机巡检脚本 → 企微/钉钉 Webhook）**：
  - 容器与接口存活：`erp-backend` readiness、`erp-nginx`、`mysql`、`redis` 存活与 5xx/P95 异常
  - 宿主机与存储水位：两台 ECS 的 CPU、内存及 `/`、`/data` 磁盘水位（>80% 告警）
  - 自建数据库与缓存指标：MySQL 连接数、慢查询激增、**当日全量备份与最近 15 分钟 Binlog 上传 OSS 是否成功**；Redis 内存使用率与连接数
  - 业务一致性告警：Outbox 积压量与 `DEAD_LETTER`（死信）数量 > 0；聚合支付日终对账长短款差异 > 0

## 外部依赖失败处理与降级

- **超时与隔离**：所有外呼（企微/钉钉、电子签章、聚合支付、OCR）显式配置连接超时（如 3s）与读取超时（如 5–10s），严禁在数据库事务内发起同步外部 HTTP 请求。
- **Outbox 异步补偿**：外部非实时副作用（合同归档、组织同步等）经 `sys_outbox_event` 指数退避重试，失败转死信并告警，支持人工修复后重放。
- **关键降级路径**：
  - OCR 不可用/超时 → 移动端自动提示并允许人工手录车牌/VIN 码继续接车或入库。
  - 企微/钉钉不可用 → 员工可通过本地账号密码登录回退。
  - 支付回调延迟 → 提供前端/财务端主动向支付通道查单补单入口 + 每日定时对账兜底。

## 发布与回滚清单

- 发布前：确认 Flyway 脚本可前向兼容、镜像 Commit Tag 明确、最近一次全量与 Binlog 备份已成功落入 OSS；耗时迁移（大表加列、补数据）提前独立执行，不放进发布启动路径。
- 发布方式：采用**构建与切换分离的单槽发布**（ADR-014）。先在停机窗口外完成镜像构建（不可变 Commit Tag，禁用 `latest`），切换阶段只做 `docker compose up -d --no-build`；本地/200 使用 `scripts/release-local.sh <tag>`，阿里云 ECS-App 使用同一流程的镜像拉取版本。后端开启优雅停机（`server.shutdown=graceful`，单阶段超时 15s，容器 `stop_grace_period: 25s`），前端 Nginx 使用 `SIGQUIT` 优雅退出。
- 发布窗口：目标 30 秒内；2026-12-26 在 192.168.0.200 实测真实切换窗口为 9.20–9.24 秒（0.2 秒探针）。窗口内会出现短暂连接失败/502，刷新后恢复；MySQL/Redis 不重启，登录态不丢失。
- 发布后验证：检查后端 readiness、公网入口和关键接口；失败时自动回退到上一稳定 Commit Tag，并保留最近 3 个镜像 tag 供手动回滚。
- 回滚：应用异常时执行 `scripts/release-local.sh --rollback <上一 tag>` 或回退 `IMAGE_TAG` 后重启容器；数据库变更优先通过前滚修复脚本处理，避免破坏性降级。

## 安全边界

- 环境配置与密钥通过两台 ECS 宿主机受限 `.env` 文件（`chmod 600`，严禁入 Git）注入容器，AES-GCM 加密主密钥须离线加密备份，遵循 [SECURITY.md](SECURITY.md)。
- 帮助助手为可选外部依赖：部署级 `ERP_AI_*`（`ERP_AI_ENABLED`、`ERP_AI_BASE_URL`、`ERP_AI_API_KEY`、`ERP_AI_MODEL`）仅存于宿主机 `.env`；未配置或外部 LLM 超时/5xx 时自动降级为离线知识检索，不阻塞 ERP 主流程。构建期通过 `make build-knowledge` 与 `deploy/docker/backend.Dockerfile` 生成只读 `KnowledgeBundle`（随镜像发布）。
- 外部 Agent 网关（`/mcp` 与 OAuth 2.1）：
  - Nginx 需将 `/.well-known/oauth-protected-resource`、`/.well-known/oauth-authorization-server`、后端 OAuth 端点（`/oauth/authorize`、`/oauth/authorize/decision`、`/oauth/token`、`/oauth/register`、`/oauth/revoke`）与 `/mcp` 反向代理至后端；`/oauth/consent` 是 `frontend-admin` 的 SPA 页面，必须留在前端 `try_files` 回退，不能被 `/oauth/` 前缀误代理到后端。
  - `/mcp` 使用 Streamable HTTP / SSE，必须关闭代理缓冲与缓存（`proxy_buffering off`、`proxy_cache off`、`chunked_transfer_encoding on`、`proxy_http_version 1.1`、`proxy_set_header Connection ""`），并将 `proxy_read_timeout` / `proxy_send_timeout` 放宽到 `300s`，同时透传 `Host`、`X-Real-IP`、`X-Forwarded-For`、`X-Forwarded-Proto`。
  - 一键熔断：在宿主机 `.env` 设置 `ERP_AGENT_ENABLED=false` 并重启 `erp-backend` 即可整体关闭 `/mcp` 与 OAuth 2.1 端点；也可由员工/租户管理员在个人安全中心撤销单个 Agent 应用授权。`ERP_AGENT_OAUTH_ISSUER` 必须与实际访问的 HTTPS 域名一致，否则发现文档与客户端回调校验会失败。
- 单点风险声明：当前双 ECS 起步拓扑中 `ECS-App` 与 `ECS-Data` 均为单节点，硬件级故障会产生停服窗口；未实际执行过的备份恢复演练或压测必须标为 `Not measured`，不得默认达标。
