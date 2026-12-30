# 子任务 Spec：F02 修复 `AnalyticsSummaryService` 时间强转异常（`DEF-02` P1）

- 所属计划：[Issue #50 验收缺陷修复实现计划](../2026-12-30-issue50-acceptance-bugfix.md)
- 波次：Wave 1（并行）
- 预估时长：4 分钟
- 难度分：2
- 委派智能体：`pi`
- 独立工作树 / 分支：是 / `feat/issue50-F02`
- 前置依赖：无

## 独占文件范围

- `backend/erp-analytics/src/main/java/com/ld/cardealer/analytics/application/summary/AnalyticsSummaryService.java`
- `backend/erp-analytics/src/test/java/com/ld/cardealer/analytics/application/summary/`（可选新增 1 个轻量纯单测）

## 根因与修复要求

1. **修复 `DEF-02`（`AnalyticsSummaryService.java:229`）**：
   - 在真实 MySQL 8.0 + `mysql-connector-j` 下，`JdbcTemplate.queryForList` 对 `DATETIME(3)` 列 `veh_vehicle_unit.inbound_at` 返回 `java.time.LocalDateTime`，强转 `(Timestamp) unit.get("inbound_at")` 抛出 `ClassCastException`，导致 `POST /api/analytics/recalc` 返回 500 及每日定时汇总失败；
   - 参考同模块 `OperatingAnalyticsService.java:639`（`support.toDateTime(...)`）或引入/复用安全时间转换辅助方法，兼容 `LocalDateTime`、`Timestamp` 与 `null`（及 `CharSequence` 如有需要），同时排查同文件内是否还有其他 `(Timestamp)` 或 JDBC 时间类型强转。
2. **补轻量纯单测（基础范围）**：
   - 覆盖 `LocalDateTime`、`Timestamp`、`null` 三种输入转换，确保免 DB/Redis 可秒级运行。

## 本地基础验证

- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-analytics test` 全绿。

## 25 分钟预警 / 30 分钟熔断交接要求

收到预警或熔断指令时，记录已完成改动与单测状态，保留分支现场并停止。
