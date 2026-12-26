# 需求设计文档：`ld-car-dealership-erp` 项目文档全面同步与补齐

- **目标项目**：`seraphcxl8521/ld-car-dealership-erp`
- **工作树 / 分支**：`docs-refresh` / `docs/project-docs-refresh`
- **GitHub Issue**：[#41](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/41)
- **日期**：2026-12-26
- **状态**：Approved（已由 Owner 确认）
- **变更性质**：纯文档更新（不改业务代码、前端代码或脚本代码）

## 1. 背景与目标

`ld-car-dealership-erp` 在 `2026-12-25` 完成了多轮高强度迭代（PR #34 ~ #39），落地了帮助知识库补齐、前端侧栏按域重构、ADR-012（单据时间模型与全库 `DATETIME(3)`）以及 ADR-013（统一服务端分页与受控流式 CSV 导出）等核心能力。

当前全仓约 85 份文档中，顶层入口、治理规范、产品规格索引与执行计划归档仍停留在 `2026-12-20 ~ 2026-12-24`，存在代码与文档脱节、索引遗漏、缺失文档与无用空占位等问题。

**本次目标**：
- 将全仓文档恢复为**内部研发与 AI Agent 协作的唯一事实源**；
- 让 `README.md` 兼顾对外项目展示与快速上手；
- 保持现有文档目录架构稳定，仅做纠偏同步、补缺与无用占位清理。

## 2. 需求范围（In Scope）

### 2.1 顶层入口与治理文档现状同步
- 同步更新 `README.md`、`AGENTS.md`、`ARCHITECTURE.md`、`docs/FRONTEND.md`、`docs/DESIGN.md`、`docs/QUALITY_SCORE.md`、`docs/exec-plans/tech-debt-tracker.md`、`docs/design-docs/index.md`、`docs/product-specs/index.md` 等，统一对齐至 `2026-12-25` 最新代码现状：
  - 完整反映 ADR-001 ~ ADR-013（特别是 ADR-012 单据时间模型 / 全库 `DATETIME(3)` 与 ADR-013 统一服务端分页 / 受控 CSV 导出）；
  - 对齐 15 个后端 Maven 模块与最新前端视图域；
  - 统一更新文档状态日期与描述，消除过时计数和滞后表述。
- 修正 `AGENTS.md` 目录树与索引遗漏（补全 `docs/help/`、`GLOSSARY.md` 等），修正 `docs/references/` 状态描述（`design-system-reference-llms.txt` 已填实采用）。
- 在 `README.md` 仓库结构中补全 `demo-promo/`、`demo-video/` 的用途说明，在 `QUALITY_SCORE.md` / `tech-debt-tracker.md` 核对并更新已知债务与脚本状态（不修改脚本代码）。

### 2.2 补齐缺失文档
- **新增 CRM 产品规格（`docs/product-specs/crm.md`）**：
  - 严格基于当前已落地代码、`ADR-005` 及 `docs/help/crm-*` 反向整理为 `Approved` 规格；
  - 未实现的能力明确标为 Out of Scope / 后续规划，不凭空扩展未开发需求；
  - 同步更新 `docs/product-specs/index.md`。
- **补齐执行计划时间线断档**：
  - 在 `docs/exec-plans/completed/` 新增 1 份结构化的 `2026-12-21 ~ 12-25` 阶段完成归档文档，集中记录期间完成的各里程碑（HR、审计补齐、AI 帮助助手、导航重构、ADR-012、ADR-013 等）、关联 PR/ADR 与验证状态。

### 2.3 增量核查与同步（不推倒重做）
- **`docs/help/`（15 篇操作手册）**：核查现有内容，增量补齐 ADR-012（时间筛选）与 ADR-013（统一服务端分页、受控 CSV 导出）带来的操作说明，并验证 `scripts/build-knowledge-bundle.mjs` 构建通过。
- **`docs/diagrams/`**：核查架构与模块图；凡因模块或能力演进而改动 Mermaid 源码的图表，必须同步更新对应的离线 HTML 图，确保源码与产物一致。

### 2.4 空占位与暂缓资产处置
- **删除无用空占位**：删除未采用工具的空占位文件 `docs/references/nixpacks-llms.txt` 和 `docs/references/uv-llms.txt`，并清理全仓所有引用。
- **保留并标清暂缓项**：保留 `docs/product-specs/new-user-onboarding.md` 与 `frontend-mobile/`，在文档正文与索引中明确标注「暂缓/规划中」状态与边界。

### 2.5 过程文档落盘规范
- 本次变更的需求设计文档、技术架构/实施方案文档、任务说明书统一落盘在 `docs/exec-plans/active/docs-refresh/`：
  - `requirements.md`（本文档）
  - `architecture.md`
  - `tasks.md`

## 3. 明确不做（Out of Scope）
- 不重构现有文档目录体系结构。
- 不新增静态 OpenAPI/Swagger 文件，不引入新的文档站点框架或复杂 CI 工具链。
- 不修改任何业务代码、前端代码或演示脚本代码（包括不顺手修复 `demo-promo/scripts/capture-demo.mjs`）。
- 不推倒重写全套 `docs/help/` 手册或整套 `docs/diagrams/` HTML。
- 不在产品规格中新增未落地的功能需求。

## 4. 验收标准（Definition of Done）
- [ ] 顶层入口、索引、治理文档与产品规格索引全部对齐至 `2026-12-25` 最新代码与 ADR-001 ~ ADR-013，无过时日期、ADR 计数或模块描述。
- [ ] `docs/product-specs/crm.md` 已落地且与代码、`ADR-005`、`docs/help/crm-*` 一致，`docs/product-specs/index.md` 已同步。
- [ ] `docs/exec-plans/completed/` 已补齐 `2026-12-21 ~ 12-25` 阶段归档文档。
- [ ] `docs/references/nixpacks-llms.txt` 与 `docs/references/uv-llms.txt` 已删除且全仓无悬空引用；`new-user-onboarding.md` 与 `frontend-mobile/` 状态标注清晰。
- [ ] 凡改动的 `docs/diagrams/` Mermaid 源码与对应离线 HTML 图完全一致。
- [ ] 所有改动文档的内部相对链接有效，索引文件与实际文件一一对应。
- [ ] 现有仓库门禁脚本验证通过（包括 `scripts/build-knowledge-bundle.mjs` 无报错，且未破坏 `db-schema` 等校验）。
