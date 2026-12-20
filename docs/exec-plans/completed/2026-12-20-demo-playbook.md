# Demo 操作手册与演示流程拆分

- 状态：Completed
- 负责人：Derek Chen / Codex
- 开始日期：2026-12-20
- 关联规格/设计/Issue：`docs/demo-operation-manual.md`、`README-DEMO.md`、`docs/QUALITY_SCORE.md`

## 目标

把现有的 Demo 操作手册拆成“操作手册 + 演示流程”两份文档，并用可重复执行的 Playwright 演示脚本固定 5 个演示故事；每个故事产出一个中文离线 HTML 演示页，内嵌本次实际运行的截图与流程说明。

## 背景与约束

- 现有 `docs/demo-operation-manual.md` 同时承担操作步骤、话术、验收记录、排障与边界说明，且多处与当前权限实现不一致（销售不能入库/PDI、反关账需审批、页面没有单车毛利入口等）。
- 核心链路使用 4 个账号：`parts-a1` 入库、`sales-a1` 建单/转账/交车、`cashier-a1` 复核、`sa-a1` PDI。
- 风控故事在 A2 门店使用 `admin-a`、`gm-a1`、`gfinance-a` 三个账号。
- 演示验证必须从重置后的 H2 种子出发，串行执行，失败即停。
- 不提交 git commit；不改 `demo-promo.mp4`；不改另外两个 active 执行计划。

## 范围与非目标

- 范围：`docs/demo-operation-manual.md`、新增 `docs/demo-playbook.md`、`e2e/scripted-demo.spec.ts`、`e2e/playwright-demo.config.ts`、`Makefile`、`README.md`、`README-DEMO.md`、`docs/QUALITY_SCORE.md`、`docs/PLANS.md`；删除 `e2e/detail-check.spec.ts` 与旧根目录截图 `e2e/demo-screenshots/01-17*.png`。
- 非目标：不新增 ADR、不改 `GLOSSARY.md`、不重渲染宣传片、不新增 A2 专用账号、不修改业务代码。

## 步骤

- [x] 建立执行计划并更新 `PLANS.md`、`Makefile`
- [x] 重写 `e2e/scripted-demo.spec.ts` 为 5 个故事，串行执行并生成截图与中文 HTML 演示页
- [x] 调整 `e2e/playwright-demo.config.ts`，删除 `e2e/detail-check.spec.ts`
- [x] 重写 `docs/demo-operation-manual.md`，新增 `docs/demo-playbook.md`
- [x] 修正 `README.md`、`README-DEMO.md` 的过时数字与账号说明
- [x] 运行 `make verify`、`make demo-verify`、`make verify-e2e`
- [x] 记录验证结果到 `docs/QUALITY_SCORE.md` 与手册，归档本计划

## 验证

- 命令：
  - `make verify`
  - `make demo-verify`
  - `make verify-e2e`
- 预期结果：
  - 后端测试、前端 typecheck/build 通过
  - 5 个演示故事串行通过，生成 `e2e/demo-screenshots/<story>/` 截图与 `index.html`
  - 22 条回归 E2E 通过

## 风险与回退

- 演示脚本依赖固定种子与当前页面文案；页面改版时需同步更新脚本和手册。
- 若 `make demo-verify` 失败，按失败故事单独排查；回退方式为恢复脚本与配置到改动前版本。

## 结果（完成时填写）

- 实际结果：已完成操作手册重写、演示流程新增、5 个故事脚本与离线中文 HTML 演示页；每个故事 HTML 内嵌本次运行截图。
- 验证证据：
  - `make verify`：后端测试与前端 typecheck/build 通过
  - `make demo-verify`：5 passed（1.0m；core 12.0s、risk 17.2s、aftersales 9.0s、crm 8.0s、analytics 9.7s），生成 57 张截图与 5 个 HTML
  - `make verify-e2e`：22 passed（22.4s）
- 与计划的偏差：无范围偏差；新增 `e2e/demo-report.ts` 负责生成离线单文件 HTML 演示页；故事 1 采购价从表单默认 18000000 改为 14500000，使演示毛利为正。
- 遗留技术债：MySQL 8 空库验证未重跑；`demo-promo/scripts/capture-demo.mjs` 仍过期且宣传片未重渲染；经营分析故事出现非阻塞 ResizeObserver 控制台告警。
