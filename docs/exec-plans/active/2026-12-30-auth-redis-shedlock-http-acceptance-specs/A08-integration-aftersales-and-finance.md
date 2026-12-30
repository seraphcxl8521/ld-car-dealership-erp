# 验收子任务 Spec：A08 后端集成验收（4）售后维保/采购/反结算/应付开票（6 类）

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 2 / 通道 A（串行第 4 组，与通道 B 并行）
- 预估时长：5 分钟
- 难度分：3
- 委派智能体：`codex`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：`A07` 完成 + **主任务已重新重置 `erp_test` 与 Redis DB 1**
- 环境红线：严禁操作 Docker、建删库、Redis 清库或 8080/5173 进程；仅运行定向 Maven Surefire 命令。

## 验收目标

验证售后工单、配件 FIFO/盘点/调拨、配件采购、售后反结算与返工、应付登记与税务开票在真实 MySQL 8.0（严格 SQL 模式、真实事务与时间精度 `DATETIME(3)`）与 Sa-Token 鉴权下无回归。

## 测试范围（6 类）

1. `AftersalesIntegrationTest`
2. `AftersalesPartsOpsIntegrationTest`
3. `AftersalesPurchaseIntegrationTest`
4. `AftersalesReversalReworkIntegrationTest`
5. `PayableAndInvoiceRegistrationIntegrationTest`
6. `TaxInvoiceIntegrationTest`

## 执行命令

```bash
cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-bootstrap -am test \
  -Dgroups=integration -Derp.test.excludedGroups=none -Dsurefire.failIfNoSpecifiedTests=false \
  -Dtest=AftersalesIntegrationTest,AftersalesPartsOpsIntegrationTest,AftersalesPurchaseIntegrationTest,AftersalesReversalReworkIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,TaxInvoiceIntegrationTest
```

## 交付物

逐类汇报 Surefire 用例数、耗时与失败详情（若有失败附复现命令与堆栈摘要，不修改代码）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，记录已完成测试类与结果、剩余未跑测试类并停止。
