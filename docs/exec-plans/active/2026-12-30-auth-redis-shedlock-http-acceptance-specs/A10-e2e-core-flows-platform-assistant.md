# 验收子任务 Spec：A10 Playwright E2E 验收（1）主流程/平台/助手/主题（4 spec）

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 2 / 通道 B（串行第 2 组，与通道 A 并行）
- 预估时长：6 分钟
- 难度分：3
- 委派智能体：`codex`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：`A09` 完成 + **主任务已复位 `erp_demo` / Redis DB 0 并确认 `:8080` 与 `:5173` 健康**
- 环境红线：
  - **严禁**直接运行 `make verify-e2e` 或使用带 `webServer` 的默认 `e2e/playwright.config.ts`；
  - 严禁启停后端/前端/Docker 容器或执行 `demo-infra-reset`；
  - 必须使用主任务提供的无 `webServer` 临时配置（或在临时目录生成无 `webServer` 的只读 config，直连 `baseURL: http://127.0.0.1:5173`）执行定向 Playwright 用例。

## 验收目标

验证前端迁移 axios 双实例、移除 Refresh 机制与保留助手 SSE `getHeaders` 桥接后，核心端到端用户旅程（租户主流程、平台运营、AI 帮助助手、主题与响应式）在真实浏览器 + 真实后端栈下稳定通过。

## 测试范围（4 个 spec）

1. `e2e/tests/main-flow.spec.ts`
2. `e2e/tests/platform-flow.spec.ts`
3. `e2e/tests/assistant.spec.ts`
4. `e2e/tests/theme-responsive.spec.ts`

## 执行方式

使用无 `webServer` 的临时 Playwright 配置（`baseURL: 'http://127.0.0.1:5173'`、`headless: true`、`channel: 'chrome'`、`timeout: 60_000`）在 `e2e/` 目录运行：

```bash
cd e2e && pnpm exec playwright test --config=<主任务指定的无webServer配置路径> \
  tests/main-flow.spec.ts tests/platform-flow.spec.ts tests/assistant.spec.ts tests/theme-responsive.spec.ts
```

## 交付物

逐 spec 汇报通过/失败用例数与耗时；若有失败，附失败用例名、错误信息、Console/Network 报错摘要及截图路径（不修改仓库代码）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，立即记录已跑完 spec 与结果、当前卡住 spec 并停止。
