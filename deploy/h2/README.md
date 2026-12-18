# H2 demo database

默认数据库文件位于 `backend/data/demo.mv.db`，由 Spring Boot 启动时通过 Flyway 建表和写入 demo seed。

连接串：

```text
jdbc:h2:file:./data/demo;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH
```

H2 只用于本地演示，不是正式 MySQL 基线。正式环境必须用 MySQL 8.0 重跑 Flyway 迁移并执行关键集成测试。
