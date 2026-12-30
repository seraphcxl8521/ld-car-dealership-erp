# 子任务 Spec：F04 清理前端旧键与修复核心/平台/助手/主题 E2E（`DEF-04` P1、`DEF-05` 前 2 项、`DEF-06`/`11` P2）

- 所属计划：[Issue #50 验收缺陷修复实现计划](../2026-12-30-issue50-acceptance-bugfix.md)
- 波次：Wave 1（并行）
- 预估时长：6 分钟
- 难度分：3
- 委派智能体：`claude`
- 独立工作树 / 分支：是 / `feat/issue50-F04`
- 前置依赖：无

## 独占文件范围

- `frontend-admin/src/api/http.ts`（及对应单测如受影响）
- `e2e/tests/main-flow.spec.ts`
- `e2e/tests/platform-flow.spec.ts`
- `e2e/tests/assistant.spec.ts`
- `e2e/tests/theme-responsive.spec.ts`

## 修复要求

1. **修复 `DEF-11`（`frontend-admin/src/api/http.ts:112`）**：
   - 删除 `clearChannelSession` 降级分支残留的 `removeStorage('demo-refresh-token')`。
2. **修复 `DEF-04`（`e2e/tests/main-flow.spec.ts`）**：
   - 对照 `frontend-admin/src/views/vehicle/PurchaseInboundView.vue`（L145「新建」按钮、L201 `el-drawer`、L204 VIN 输入框）及后续锁车/PDI/收款/出纳复核/交车各页面源码，修复 `/purchases` 入库需先点「新建」打开抽屉的定位器，并顺手核查同一 spec 后续步骤是否存在其他抽屉化/按钮文案漂移。
3. **修复 `DEF-06`（`e2e/tests/platform-flow.spec.ts:98`）**：
   - 将撤销技术支持代登授权后的状态码断言从 `403` 对齐为 `401`（与 T15 `PlatformIntegrationTest` 和 Sa-Token 会话失效语义一致）。
4. **修复 `DEF-05` 前 2 项**：
   - `e2e/tests/assistant.spec.ts`（L20、L39）：对照 `AdminLayout.vue:169-174` 改为点击顶栏 `AI助手` 按钮，并核查抽屉内输入与消息断言是否与当前组件一致；
   - `e2e/tests/theme-responsive.spec.ts`（L63）：对照 `CashierReviewView.vue:452` 将标题断言从「出纳复核」更新为「收款与资金」。

## 本地基础验证

- `cd frontend-admin && pnpm test && pnpm run typecheck` 全绿；
- `rg -n 'demo-refresh-token' frontend-admin/src` 为空；
- 不在此子任务内启停本地共享 Demo 栈（6 个 E2E spec 统一由 Wave 2 `F07` 在主工作树实跑验证）。

## 25 分钟预警 / 30 分钟熔断交接要求

收到预警或熔断指令时，记录已修复的 spec 与核查到的页面定位器清单，保留分支现场并停止。
