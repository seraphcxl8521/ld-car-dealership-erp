# T10：ShedLock JDBC 配置与 5 个 `@Scheduled` 接入

- **所属波次**：Wave 2（与 T05/T06/T07/T12 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：5 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T10`
- **前置依赖**：`T01`、`T02`

## 目标

参照 `ld-distro-dms` 的 `ShedLockConfig`，启用 `@EnableSchedulerLock` + `JdbcTemplateLockProvider(...usingDbTime())`，并为本仓全部 5 个 `@Scheduled` 任务加上合理的 `@SchedulerLock` 注解。

## 独占改动文件

- `backend/erp-bootstrap/src/main/java/com/ld/cardealer/bootstrap/config/SchedulingConfig.java`
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/outbox/OutboxDispatcher.java`
- `backend/erp-vehicle/src/main/java/com/ld/cardealer/vehicle/application/VehicleLockScheduler.java`
- `backend/erp-crm/src/main/java/com/ld/cardealer/crm/application/CrmCareTaskScheduler.java`
- `backend/erp-analytics/src/main/java/com/ld/cardealer/analytics/application/summary/AnalyticsSummaryService.java`
- `backend/erp-hr/src/main/java/com/ld/cardealer/hr/application/HrSyncService.java`

## 实施要求

1. **`SchedulingConfig.java`**：
   - 添加 `@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")`；
   - 声明 `LockProvider` Bean（对齐 `ld-distro-dms`）：
     ```java
     @Bean
     public LockProvider lockProvider(DataSource dataSource) {
         return new JdbcTemplateLockProvider(
                 JdbcTemplateLockProvider.Configuration.builder()
                         .withJdbcTemplate(new JdbcTemplate(dataSource))
                         .usingDbTime()
                         .build());
     }
     ```
2. **为本仓 5 个 `@Scheduled` 方法加 `@SchedulerLock`**（锁名统一 `erp:` 前缀，长度 ≤ 64）：
   - `OutboxDispatcher`（每 1s 轮询）：`@SchedulerLock(name = "erp:outbox:dispatch", lockAtMostFor = "PT2M", lockAtLeastFor = "PT1S")`
   - `VehicleLockScheduler`（每 60s 扫过期锁车）：`@SchedulerLock(name = "erp:vehicle:lock-scan", lockAtMostFor = "PT5M", lockAtLeastFor = "PT5S")`
   - `CrmCareTaskScheduler`（每日 6:00）：`@SchedulerLock(name = "erp:crm:care-scan", lockAtMostFor = "PT15M", lockAtLeastFor = "PT10S")`
   - `AnalyticsSummaryService`（每日 1:30）：`@SchedulerLock(name = "erp:analytics:daily-refresh", lockAtMostFor = "PT30M", lockAtLeastFor = "PT10S")`
   - `HrSyncService`（每日 2:00）：`@SchedulerLock(name = "erp:hr:attendance-sync", lockAtMostFor = "PT15M", lockAtLeastFor = "PT10S")`
3. **不动 `cxl-ai-copilot-kit` 的知识包本地内存热重载定时任务**（每实例必须各自刷新，不可加分布式锁）。

## 基础验收标准

- `rg -n "@SchedulerLock" backend/` 命中上述 5 处；
- `cd backend && mvn -q -pl erp-infra,erp-vehicle,erp-crm,erp-analytics,erp-hr -am test-compile` 编译通过（若等待其他模块则至少保证改动类无语法错误）。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
