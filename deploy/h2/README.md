# H2 demo database

默认数据库文件按启动工作目录位于 `data/demo.mv.db`（`make demo-up` 从 `backend/erp-bootstrap` 启动时为 `backend/erp-bootstrap/data/demo.mv.db`），由 Spring Boot 通过 Flyway 执行单一 `db/init/demo/V1__demo_init.sql` 初始化。

连接串：

```text
jdbc:h2:file:./data/demo;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH
```

H2 只用于本地演示，不是正式 MySQL 基线。正式环境使用 `db/init/common/V1__init_schema.sql`，并应在 MySQL 8.0 上执行同一基线验证。
