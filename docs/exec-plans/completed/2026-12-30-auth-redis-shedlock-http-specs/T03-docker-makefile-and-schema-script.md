# T03：Docker MySQL/Redis 底座、`Makefile` 分层与静态 Schema 生成器

- **所属波次**：Wave 1（与 T01/T02/T04 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：6 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T03`
- **前置依赖**：无

## 目标

参照 `ld-distro-dms`，建立轻量 Docker MySQL 8.0 + Redis 7 本地底座，改造 `Makefile` 支持演示库（`erp_demo` / Redis DB 0）与集成测试库（`erp_test` / Redis DB 1）物理隔离，并将 `generate-db-schema` 改为免数据库的 Node 静态 SQL 解析脚本。

## 独占改动文件

- `docker-compose.demo.yml`（新增）
- `Makefile`
- `scripts/generate-db-schema.sh`
- `scripts/generate-db-schema.mjs`（新增）
- `deploy/local/.env.example`
- `deploy/prod/ecs-app/.env.example`

## 实施要求

1. **新增 `docker-compose.demo.yml`**（仅 `mysql:8.0` + `redis:7-alpine`）：
   - `mysql:8.0`：`utf8mb4` / `utf8mb4_0900_ai_ci` / `+08:00`，暴露 `127.0.0.1:${DEMO_MYSQL_PORT:-3306}:3306`，默认库 `erp_demo`，配置 healthcheck；
   - `redis:7-alpine`：暴露 `127.0.0.1:${DEMO_REDIS_PORT:-6379}:6379`，支持可选密码（本地 demo 默认密码与 `application-demo.yml` 对齐），配置 healthcheck。
2. **改造 `Makefile`**：
   - `demo-up`：先 `docker compose -f docker-compose.demo.yml up -d --wait`，确保 `erp_demo` 库存在后启动后端（`demo` profile 连接 `erp_demo` + Redis DB 0）与前端；
   - `demo-reset`：停止进程并重置 `erp_demo` 库与清空 Redis DB 0（不再删除 H2 `.mv.db` 文件）；
   - `verify-backend`：`cd backend && mvn -q test`（默认排除 `integration` 组，免 DB/Redis 秒级跑）；
   - 新增 `verify-integration`：确保 `docker-compose.demo.yml` 就绪，重建干净的 `erp_test` 库并 `FLUSHDB` Redis DB 1，执行 `cd backend && mvn -pl erp-bootstrap -am test -Dgroups=integration -Derp.test.excludedGroups=none`（支持 `TEST_CLASS=...` 过滤以便冒烟）；
   - `generate-db-schema`：调用 `node scripts/generate-db-schema.mjs`（通过 `scripts/generate-db-schema.sh` 转发也可保持兼容）。
3. **新增 `scripts/generate-db-schema.mjs`**：
   - 参考 `/Volumes/Data_Mac/Workspace/orca/workspaces/ld-distro-dms/scripts/generate-db-schema.mjs` 思路，静态解析 `backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql` 生成 `docs/generated/db-schema.md`（表清单、字段、类型、非空、默认值、中文注释、索引），无需启动 H2 或 MySQL。
4. **更新 `.env.example`**：
   - 补充 `ERP_AGENT_OAUTH_JWT_SECRET` 说明（可留空回退 `APP_JWT_SECRET`），保持 `APP_JWT_SECRET` 注释清晰。

## 基础验收标准

- `docker compose -f docker-compose.demo.yml config >/dev/null` 校验通过；
- `node scripts/generate-db-schema.mjs` 能成功解析当前 `V1__init_schema.sql`（不依赖 Maven/H2）；
- `Makefile` 语法检查无错误（`make -n verify-backend && make -n verify-integration`）。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
