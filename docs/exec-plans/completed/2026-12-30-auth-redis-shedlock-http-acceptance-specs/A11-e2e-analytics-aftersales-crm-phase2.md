# 验收子任务 Spec：A11 Playwright E2E 验收（2）分析/售后/CRM/Phase2（4 spec）

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 2 / 通道 B（串行第 3 组，与通道 A 并行）
- 预估时长：6 分钟
- 难度分：3
- 委派智能体：`devin`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：`A10` 完成 + **主任务已复位 `erp_demo` / Redis DB 0 并确认 `:8080` 与 `:5173` 健康**
- 环境红线：
  - **严禁**运行 `make verify-e2e` 或带 `webServer` 的默认 `e2e/playwright.config.ts`；
  - 严禁启停后端/前端/Docker 容器或执行 `demo-infra-reset`；
  - 仅使用无 `webServer` 配置直连主任务托管的 `http://127.0.0.1:5173`。

## 验收目标

验证大范围业务页面（经营/财务分析与 Redisson 缓存、售后维保流程、CRM 获客与关怀、Phase 2 闭环及列表筛选/CSV 导出）在 axios + Sa-Token + MySQL 8.0 / Redis 7 全栈下的端到端表现。

## 测试范围（4 个 spec）

1. `e2e/tests/analytics.spec.ts`
2. `e2e/tests/aftersales-flow.spec.ts`
3. `e2e/tests/crm-flow.spec.ts`
4. `e2e/tests/phase2-core-closure.spec.ts`

## 执行方式

```bash
cd e2e && pnpm exec playwright test --config=<主任务指定的无webServer配置路径> \
  tests/analytics.spec.ts tests/aftersales-flow.spec.ts tests/crm-flow.spec.ts tests/phase2-core-closure.spec.ts
```

## 交付物

逐 spec 汇报通过/失败用例数与耗时；若有失败，附失败用例名、错误信息、Console/Network 报错摘要及截图路径（不修改仓库代码）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，立即记录已跑完 spec 与结果、当前卡住 spec 并停止。
