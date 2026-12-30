# 子任务 Spec：F05 修复售后与 CRM E2E 抽屉定位器与渠道断言（`DEF-05` 后 2 项 P2）

- 所属计划：[Issue #50 验收缺陷修复实现计划](../2026-12-30-issue50-acceptance-bugfix.md)
- 波次：Wave 1（并行）
- 预估时长：6 分钟
- 难度分：2
- 委派智能体：`pi`
- 独立工作树 / 分支：是 / `feat/issue50-F05`
- 前置依赖：无

## 独占文件范围

- `e2e/tests/aftersales-flow.spec.ts`
- `e2e/tests/crm-flow.spec.ts`

## 修复要求

1. **修复 `e2e/tests/aftersales-flow.spec.ts`（`DEF-05` E2E-3）**：
   - 对照 `frontend-admin/src/views/aftersales/WorkOrderListView.vue`（L399、L554、L573、L629 等）及工单详情/结算相关视图源码：
     - 先点击「新建接车/开单」按钮打开抽屉，再在抽屉内填写 VIN/客户/报修信息并提交；
     - 逐段核查第 34 行之后的全部定位器（接车、派工、领料、完工、结算、收款等），同步任何已抽屉化或文案变更的按钮/输入框定位器。
2. **修复 `e2e/tests/crm-flow.spec.ts`（`DEF-05` E2E-4）**：
   - 对照 `frontend-admin/src/views/crm/CrmLeadsView.vue`（L270、L296-300、L354-390 等）：
     - 将渠道筛选默认断言对齐实际默认空值与占位符「渠道」（可选实际渠道项如「线上垂媒」）；
     - 改为点击「新建线索」打开 `.el-drawer` 并在抽屉内填写线索表单与提交。

## 本地基础验证

- TypeScript 语法校验（`cd e2e && pnpm exec tsc --noEmit` 如存在 tsconfig，或检查脚本无语法错误）；
- 不操作本地共享 Demo 栈（实跑验证统一由 Wave 2 `F07` 执行）。

## 25 分钟预警 / 30 分钟熔断交接要求

收到预警或熔断指令时，记录已完成对齐的 spec 与未核查行段，保留分支现场并停止。
