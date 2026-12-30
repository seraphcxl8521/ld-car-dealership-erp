# 验收子任务 Spec：A07 后端集成验收（3）分析缓存/导出/单据/CRM/HR（8 类）

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 2 / 通道 A（串行第 3 组，与通道 B 并行）
- 预估时长：5 分钟
- 难度分：3
- 委派智能体：`codex`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：`A06` 完成 + **主任务已重新重置 `erp_test` 与 Redis DB 1**
- 环境红线：严禁操作 Docker、建删库、Redis 清库或 8080/5173 进程；仅运行定向 Maven Surefire 命令。

## 验收目标

重点验证 `erp-analytics` 迁移 Redisson 缓存与 `deleteByPattern`（消灭 `KEYS *`）、受控流式 CSV 导出（含限流与双留痕审计）、ADR-012/013 单据时间与分页筛选、CRM 获客与 HR 考勤绩效（含 ShedLock 关联服务）在真实 MySQL 8.0 + Redis 7 上无回归。

## 测试范围（8 类）

1. `Phase3BDataAnalyticsIntegrationTest`
2. `Phase3B2AftersalesCrmAnalyticsIntegrationTest`
3. `DocumentExportServiceIntegrationTest`
4. `DocumentTimeQueryIntegrationTest`
5. `VehicleSalesDocumentQueryIntegrationTest`
6. `FinanceDocumentQueryIntegrationTest`
7. `CrmAcquisitionIntegrationTest`
8. `HrAttendancePerformanceIntegrationTest`

## 执行命令

```bash
cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-bootstrap -am test \
  -Dgroups=integration -Derp.test.excludedGroups=none -Dsurefire.failIfNoSpecifiedTests=false \
  -Dtest=Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,DocumentExportServiceIntegrationTest,DocumentTimeQueryIntegrationTest,VehicleSalesDocumentQueryIntegrationTest,FinanceDocumentQueryIntegrationTest,CrmAcquisitionIntegrationTest,HrAttendancePerformanceIntegrationTest
```

## 交付物

逐类汇报 Surefire 用例数、耗时与失败详情（若有失败附复现命令与堆栈摘要，不修改代码）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，记录已完成测试类与结果、剩余未跑测试类并停止。
