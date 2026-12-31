# deploy

本目录提供同一份代码在本机 Demo、本地 Docker 仿真和阿里云双 ECS 生产环境中的部署定义。所有 `.env` 实值只保存在对应节点的宿主机并执行 `chmod 600`，不得提交到 Git；仓库只提供 `.env.example` 占位模板。

## 目录结构

- `docker/`：通用多阶段镜像定义。
  - `backend.Dockerfile`：`maven:3.9-eclipse-temurin-21` 构建 `backend/`，产出 `erp-bootstrap` 可执行 jar；运行阶段为 `eclipse-temurin:21-jre-alpine`，非 root 用户启动，暴露 `8080`，`HEALTHCHECK` 检查 `/actuator/health/readiness`，通过 `SPRING_PROFILES_ACTIVE`（默认 `prod`）与 `JAVA_OPTS` 启动。构建阶段使用 BuildKit cache mount 缓存 Maven 仓库（`/root/.m2/repository`）并通过 `maven_settings` secret 指定镜像源。
  - `web.Dockerfile`：`node:22-alpine` + `corepack enable pnpm` 构建 `frontend-admin`（生产构建默认关闭 demo 快捷登录，可用构建时环境变量 `VITE_DEMO_MODE` 控制），运行阶段为 `nginx:1.27-alpine`；`/etc/nginx/templates/default.conf.template` 渲染 SPA `try_files`、`/api/` 反向代理、`BACKEND_UPSTREAM`（默认 `erp-backend:8080`）以及 `/actuator/` 404 拦截。构建阶段通过 `npmrc` secret 指定 registry，并缓存 corepack 与 pnpm store。
  - `maven-settings.xml` / `npmrc`：仓库内默认国内镜像模板（阿里云 Maven public、npmmirror），不含凭据；宿主机存在 `~/.m2/settings.xml` / `~/.npmrc` 时优先使用宿主机配置。
- `compose/`：共享服务定义。`base.yml` 定义 `mysql:8.0` + `redis:7-alpine`（健康检查、日志轮转、命名卷），由 Demo、本地仿真和生产数据节点通过 `include` 复用；各层只覆盖端口、凭据、数据卷和部署差异。
- `local/`：本机发版前 Docker 仿真编排（复用 `base.yml`，追加 MinIO 与使用通用镜像的 `erp-backend` / `erp-web`）。
- `prod/ecs-app/`：阿里云应用节点 `ECS-App` 的编排、HTTPS Nginx 模板、健康巡检脚本与环境模板。
- `prod/ecs-data/`：阿里云数据节点 `ECS-Data` 的编排（复用 `base.yml`，固定 `/data/mysql`、`/data/redis` 与生产限额）、`my.cnf`、备份/归档/告警脚本与环境模板。

## 本地 Docker 仿真（deploy/local）

`deploy/local/docker-compose.yml` 通过 `include` 复用 `deploy/compose/base.yml`，并追加完整应用栈：

- `mysql`：`mysql:8.0`，首次启动创建 `erp_local` 库，带健康检查与 `mysql_data` 命名卷；默认映射 `127.0.0.1:3307`，避免和 Demo 的 3306 冲突。
- `redis`：`redis:7-alpine`，开启 `requirepass`，使用 `redis_data` 命名卷；默认映射 `127.0.0.1:6380`。
- `minio`：`chainguard/minio`（Docker Hub 可用的 MinIO 社区镜像），模拟 OSS，暴露 9000（API）/ 9001（Console），使用 `minio_data` 命名卷，健康检查使用镜像内置 `mc ready`。
- `erp-backend`：从 `deploy/docker/backend.Dockerfile` 构建，`SPRING_PROFILES_ACTIVE=local-docker`，启动时走 Flyway 单一 demo 初始化基线 `db/init/demo/V1__demo_init.sql`（含最终 schema 与 demo seed）；后续迁移追加 `db/migration/common` 与 `db/migration/mysql`。
- `erp-web`：从 `deploy/docker/web.Dockerfile` 构建，反向代理 `/api/` 到 `erp-backend:8080`。

默认端口（只绑定 `127.0.0.1`）：

| 服务 | 地址 |
| --- | --- |
| Web（SPA + `/api/`） | `http://localhost:8080` |
| Backend（含 SpringDoc） | `http://localhost:18080`（`/v3/api-docs`、`/swagger-ui.html`） |
| MySQL | `127.0.0.1:3307`（`erp_local`，可用 `MYSQL_PORT` 覆盖） |
| Redis | `127.0.0.1:6380`（可用 `REDIS_PORT` 覆盖） |
| MinIO API / Console | `127.0.0.1:9000` / `127.0.0.1:9001` |

```bash
make local-up      # 构建并启动整套本地仿真
make local-down    # 停止服务（保留命名卷）
```

需要覆盖默认值时，复制 `deploy/local/.env.example` 为 `deploy/local/.env` 后修改；Compose 会自动读取同目录 `.env`。若只想使用依赖容器并在宿主机运行后端，启动依赖后可执行 `MYSQL_PORT=3306 REDIS_PORT=6379 SPRING_PROFILES_ACTIVE=local-docker mvn -pl erp-bootstrap -am spring-boot:run`（`application-local-docker.yml` 默认连接 `127.0.0.1:3306/erp_local`、`root` 和示例本地密码，可用 `LOCAL_DB_URL` / `LOCAL_DB_USERNAME` / `LOCAL_DB_PASSWORD` / `FLYWAY_LOCATIONS` 覆盖）。

ERP 帮助助手默认按离线知识检索运行；如需在线 AI 回答，在 `.env` 中配置 `ERP_AI_ENABLED`、`ERP_AI_BASE_URL`、`ERP_AI_API_KEY`、`ERP_AI_MODEL`（OpenAI 兼容 `/v1/chat/completions`）。构建镜像时 `deploy/docker/backend.Dockerfile` 的 `kb-builder` 阶段会运行 `scripts/build-knowledge-bundle.mjs` 生成 `KnowledgeBundle`。

## 镜像构建与推送

在仓库根目录执行（构建上下文为仓库根目录，`.dockerignore` 已排除 `node_modules`、`target`、`dist`、本地数据目录与 `.env*`）：

```bash
make docker-build                       # 默认 TAG=当前 git short sha，PLATFORM=linux/amd64
make docker-build TAG=abc1234 PLATFORM=linux/amd64

export ACR_REGISTRY=registry.cn-hangzhou.aliyuncs.com
export ACR_NAMESPACE=<your-acr-namespace>
make docker-push TAG=abc1234            # 校验必填变量并禁止 TAG=latest
```

`docker-build` 使用 `docker buildx build` 构建并加载 `erp-backend:${TAG}` 与 `erp-web:${TAG}`；`docker-push` 重新标记并推送到 `${ACR_REGISTRY}/${ACR_NAMESPACE}/erp-backend:${TAG}` 与 `erp-web:${TAG}`。推送前请先完成 `docker login` 到 ACR。

### 构建镜像源（BuildKit secret）

Docker 构建默认复用宿主机的包管理镜像配置，避免容器内直连 Maven Central / npmjs：

- `MAVEN_SETTINGS_FILE`：默认取 `$HOME/.m2/settings.xml`，不存在时回退 `deploy/docker/maven-settings.xml`。
- `NPMRC_FILE`：默认取 `$HOME/.npmrc`，不存在时回退 `deploy/docker/npmrc`。
- `make docker-build` 通过 `--secret id=maven_settings,src=...` 与 `--secret id=npmrc,src=...` 传入；`deploy/local/docker-compose.yml` 通过顶层 `secrets:` 传入同名文件（`make local-up` 读取 `MAVEN_SETTINGS_FILE` / `NPMRC_FILE`）。
- secret 只在对应 `RUN` 期间挂载到 `/tmp`，不写入镜像层；需要换源时修改宿主机配置或显式覆盖环境变量后重新构建即可。

```bash
MAVEN_SETTINGS_FILE=/path/to/settings.xml NPMRC_FILE=/path/to/.npmrc make local-up
```

## 应用节点 ECS-App（deploy/prod/ecs-app）

`docker-compose.yml` 编排：

- `erp-backend`：拉取 `${ACR_REGISTRY}/${ACR_NAMESPACE}/erp-backend:${IMAGE_TAG}`，固定 `SPRING_PROFILES_ACTIVE=prod`，不向宿主机发布端口（仅内网 `expose: 8080`），`json-file` 日志轮转 `50m × 5`。
- `erp-web`：拉取 `${ACR_REGISTRY}/${ACR_NAMESPACE}/erp-web:${IMAGE_TAG}`，发布 `80/443`，挂载 `nginx/erp-https.conf.template`（覆盖镜像内置 HTTP 模板）以及 `acme_certs`、`acme_webroot` 命名卷，供 HTTPS 终止与 ACME HTTP-01 校验使用。
- `acme-sh`：证书续期服务骨架（`neilpang/acme.sh` daemon 模式），共享 `acme_home` / `acme_certs` / `acme_webroot` 卷。

`nginx/erp-https.conf.template` 行为：

- HTTP 80 仅保留 `/.well-known/acme-challenge/`，其余 301 跳转 HTTPS。
- HTTPS 443 终止 TLS，托管 SPA，`/api/` 反向代理至 `erp-backend:8080`。
- 显式对 `/actuator/` 与 `/actuator` 返回 404，确保 Actuator 不暴露公网。
- 配置 `limit_conn_zone` / `limit_conn` 连接数兜底限流（阈值较高，避免误伤共用出口 IP 的门店）；业务级限流仍在后端 Redis 实现。

部署步骤：

1. 参考 `.env.example` 在 `ECS-App` 的 `deploy/prod/ecs-app/` 下创建 `.env`（`chmod 600`），填写 ACR 信息、`IMAGE_TAG`、域名、ECS-Data 内网地址与账号密码、OSS 内网 Endpoint 及最小权限 RAM 凭据。
   - 如需启用帮助助手在线回答，同时填写 `ERP_AI_*`；留空 `ERP_AI_API_KEY` 时自动降级为离线知识检索。
2. 首次启动前准备证书到 `acme_certs` 卷（例如用 `acme.sh` 一次性签发并把 `fullchain.pem` / `privkey.pem` 安装到 `/etc/nginx/certs/`；也可用 DNS-01 避免首次签发依赖 80 端口），`acme-sh` 的 daemon 负责后续续期，续期后执行 `docker compose -f deploy/prod/ecs-app/docker-compose.yml exec -T erp-web nginx -s reload` 使证书生效。
3. 启动：`docker compose -f deploy/prod/ecs-app/docker-compose.yml up -d`。
4. 发布：先在停机窗口外构建并推送带不可变 Commit Tag 的镜像（`make docker-build` / `make docker-push`），再更新 `.env` 中的 `IMAGE_TAG` 并执行 `docker compose -f deploy/prod/ecs-app/docker-compose.yml up -d --no-build`；详见 [RELIABILITY.md](../docs/RELIABILITY.md) 与 ADR-014。
5. 宿主机 cron 定时执行 `deploy/prod/ecs-app/scripts/health-alert.sh`（建议每 5 分钟），巡检 `erp-backend` / `erp-web` 容器存活、`erp-backend` readiness 以及 `/`、`/data` 磁盘水位（`>80%`），异常时推送企微/钉钉群机器人 Webhook（`ALERT_WEBHOOK_URL`，消息带关键词「ERP应用节点告警」，DingTalk 机器人需配置相同关键词或加签）。

## 数据节点 ECS-Data（deploy/prod/ecs-data）

该节点**禁止绑定公网 IP**，安全组仅允许 `ECS-App` 私网 IP 访问 `3306/6379`。

`docker-compose.yml` 通过 `include` 复用 `deploy/compose/base.yml`，覆盖生产差异：

- `mysql`：`mysql:8.0`，绑定宿主机 `/data/mysql`（独立云盘），挂载 `mysql/my.cnf` 到 `/etc/mysql/conf.d/erp.cnf`，`json-file` 日志轮转 `50m × 5`，`stop_grace_period: 60s`。
- `redis`：`redis:7-alpine`，绑定宿主机 `/data/redis`，开启 `requirepass`、`maxmemory` 与 `volatile-lru`，`json-file` 日志轮转 `50m × 5`。

`mysql/my.cnf` 已配置 `utf8mb4`、`binlog_format=ROW`、`sync_binlog=1`、`innodb_flush_log_at_trx_commit=1`、`slow_query_log=1`、binlog 保留 7 天及 `+08:00` 时区。

部署步骤：

1. 参考 `.env.example` 在 `deploy/prod/ecs-data/` 创建 `.env`（`chmod 600`），填写 MySQL/Redis 密码、OSS 内网 Endpoint、备份桶、审计 WORM 桶及告警 Webhook。
2. 确保 `/data/mysql`、`/data/redis` 位于独立数据盘并已挂载；启动：`docker compose -f deploy/prod/ecs-data/docker-compose.yml up -d`。
3. 为 cron 运行用户配置只读/最小权限的 `ossutil` 凭据（`~/.ossutilconfig` 或受限环境变量 `OSS_ACCESS_KEY_ID` / `OSS_ACCESS_KEY_SECRET`），不要写进脚本或提交到 Git。
4. 建议宿主机 cron（按实际路径调整）：

```cron
0 2 * * * /opt/erp/deploy/prod/ecs-data/scripts/backup-to-oss.sh full
*/10 * * * * /opt/erp/deploy/prod/ecs-data/scripts/backup-to-oss.sh binlog
15 3 1 * * /opt/erp/deploy/prod/ecs-data/scripts/audit-archive.sh
*/5 * * * * /opt/erp/deploy/prod/ecs-data/scripts/data-alert.sh
```

脚本说明：

- `backup-to-oss.sh full|binlog`：`full` 使用 `mysqldump --single-transaction --source-data=2 --routines --triggers --events` 做每日全量备份，本地生成 SHA-256 校验文件后经 OSS 内网 Endpoint 上传；`binlog` 通过 `SHOW BINARY LOGS` 找出已关闭的 binlog 文件（跳过当前活跃文件），增量上传到 OSS；失败时通过 `ALERT_WEBHOOK_URL` 推送告警。
- `audit-archive.sh [YYYY-MM]`：默认归档上个月，优先按 `sys_audit_log` 月度分区（`pYYYYMM`）导出；若分区尚未建立则回退按 `created_at` 区间导出。生成 `.tsv.gz` 与 `.sha256`，校验后上传到 `OSS_AUDIT_BUCKET`（需预先开启 5 年 WORM 合规保留）。脚本不自动删除或 DROP 分区，人工确认归档成功后再按流程清理。
- `data-alert.sh`：巡检 `mysql`/`redis` 容器存活、MySQL ping 与连接数水位、Redis 存活与内存使用率、`/` 与 `/data` 磁盘水位（>80%）以及全量/binlog 备份新鲜度（状态文件 `last_full_success` / `last_binlog_success`），异常时合并推送企微/钉钉 Webhook。

## 本机 Demo（docker-compose.demo.yml）

本地请使用仓库根目录的 `docker-compose.demo.yml`（复用 `deploy/compose/base.yml`，MySQL 8.0 `erp_demo` + Redis 7 DB 0）与 `make demo-up`。`make demo-up` 使用 `demo` Profile 连接 Docker MySQL 8.0（`erp_demo`）与 Redis 7（DB 0），生产 Profile 只加载 `db/init/common`，不加载 `db/init/demo` 演示数据。原 `deploy/h2/` 历史说明已在 ADR-018 去 H2 后移除。

## 单机 Docker 发布（192.168.0.200 / 兼容本机）

单机部署复用 `deploy/prod/ecs-app/docker-compose.yml`（`image: erp-backend:${IMAGE_TAG}`、`image: erp-web:${IMAGE_TAG}`，默认 `.env` 为 `deploy/prod/ecs-app/.env`）。发布时不要直接执行 `up -d --build`，而使用 `scripts/release-local.sh`：

```bash
scripts/release-local.sh <git-commit-sha>          # 先构建，再切换，失败自动回滚
scripts/release-local.sh --rollback <previous-tag> # 手动回滚到上一稳定 tag
```

脚本会校验 `.env` 中的 `IMAGE_TAG` 非空、禁止 `latest`，构建完成后才替换容器；切换后检查后端 readiness 与公网入口，失败回退到上一 tag。Docker 29 的 `start_interval` 让健康检查在启动阶段每 2 秒探一次，30 秒内完成切换（2026-12-26 在 200 实测 9.20–9.24 秒）。后端 `server.shutdown=graceful`、`stop_grace_period: 25s` 与前端 `SIGQUIT`、`stop_grace_period: 10s` 保证在途请求收尾。

`.env` 只存在于宿主机，至少包含 `IMAGE_TAG` 以及 MySQL/Redis/应用密钥和 `ERP_AI_*`；脚本只改写 `IMAGE_TAG=` 这一行，不会覆盖其他配置。脚本默认 `PUBLIC_URL=http://127.0.0.1/`，可通过环境变量覆盖。

## Compose 配置校验

```bash
docker compose -f docker-compose.demo.yml config
docker compose -f deploy/local/docker-compose.yml config
docker compose --env-file deploy/prod/ecs-app/.env.example -f deploy/prod/ecs-app/docker-compose.yml config
docker compose --env-file deploy/prod/ecs-data/.env.example -f deploy/prod/ecs-data/docker-compose.yml config
```

生产编排在缺少 `.env` 时执行 `docker compose config` 会出现未设置变量警告，这是预期行为；实际部署前必须准备宿主机受限 `.env`。
