# H2 demo database（已废弃）

> **已废弃**：ADR-018（2026-12-30）已全面移除 H2 依赖与本地 H2 文件库，本文件仅作历史记录保留。本地 Demo 请改用仓库根目录的 `docker-compose.demo.yml`（Docker MySQL 8.0 `erp_demo` + Redis 7 DB 0）与 `make demo-up`。

以下为历史说明，不再适用：

默认数据库文件按启动工作目录位于 `data/demo.mv.db`（`make demo-up` 从 `backend/erp-bootstrap` 启动时为 `backend/erp-bootstrap/data/demo.mv.db`），由 Spring Boot 通过 Flyway 执行单一 `db/init/demo/V1__demo_init.sql` 初始化。

连接串：

```text
jdbc:h2:file:./data/demo;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH
```

H2 只用于本地演示，不是正式 MySQL 基线。正式环境使用 `db/init/common/V1__init_schema.sql`；同一基线已在 MySQL 8.0.46 空库验证（2026-12-19），结果见 `docs/QUALITY_SCORE.md`。
