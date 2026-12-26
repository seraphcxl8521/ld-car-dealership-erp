# 任务说明书：`ld-car-dealership-erp` 项目文档全面同步与补齐

## 批次总览

- **目标项目与工作树（必填）**：
  - 项目 / 仓库：`seraphcxl8521/ld-car-dealership-erp`
  - 工作树名称：`docs-refresh`
  - 分支：`docs/project-docs-refresh`（基于 `origin/main`）
  - 工作树本地路径：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/docs-refresh`
- **上游文档**：
  - 需求设计文档：`docs/exec-plans/active/docs-refresh/requirements.md`（GitHub Issue：https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/41）
  - 技术架构与实施方案：`docs/exec-plans/active/docs-refresh/architecture.md`
- **总目标**：将 `ld-car-dealership-erp` 全仓文档同步至 `2026-12-26` 最新代码与 `ADR-001 ~ ADR-014` 现状，补齐 CRM 产品规格与执行计划归档，清理无用空占位，刷新帮助知识包并通过全部文档门禁校验。

### 执行波次与并行表

| 任务 ID | 标题 | 波次 | 可并行 | 前置依赖 | 难度 | 预估改动规模 | 涉及模块/目录 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| T1 | 新增 CRM 产品规格文档 `crm.md` | Wave 1 | 是 | 无 | 中 | M（新建 1 文件，~180-240 行） | `docs/product-specs/crm.md` |
| T2 | 补齐 `12-21~25` 执行计划归档并刷新质量与债务文档 | Wave 1 | 是 | 无 | 中 | M（新建 1 文件 + 修改 2 文件） | `docs/exec-plans/`、`docs/QUALITY_SCORE.md` |
| T3 | 增量同步 `docs/help/` 9 篇列表密集型操作手册 | Wave 1 | 是 | 无 | 中 | M（修改 9 文件） | `docs/help/` |
| T4 | 同步 `docs/diagrams/` 系统架构图与离线 HTML | Wave 1 | 是 | 无 | 低 | S（修改 3 文件） | `docs/diagrams/` |
| T5 | 清理空占位并同步前端与设计治理文档 | Wave 1 | 是 | 无 | 低 | S（删除 2 文件 + 修改 4 文件） | `docs/references/`、`frontend-mobile/`、`docs/FRONTEND.md`、`docs/DESIGN.md`、`docs/product-specs/new-user-onboarding.md` |
| T6 | 顶层入口与索引收口、知识包构建与全量门禁验收 | Wave 2 | 否（串行） | T1, T2, T3, T4, T5 | 中 | M（修改 5 文档 + 刷新知识包产物） | 根目录文档、`docs/*/index.md`、`backend/erp-assistant/src/main/resources/knowledge/` |

---

## T1：新增 CRM 产品规格文档 `crm.md`

- **难度**：中
- **预估改动规模**：M（新建 1 个文件：`docs/product-specs/crm.md`，约 180-240 行）
- **并行与依赖**：Wave 1，可与 T2、T3、T4、T5 并行；无前置依赖
- **目标**：严格基于当前仓库已落地的 CRM 代码、`ADR-005` 与 `docs/help/crm-*`，补齐 Approved 状态的 CRM 产品规格文档。

### 边界
- **In Scope（只做这些）**：
  - 新建 `docs/product-specs/crm.md`，沿用 `docs/product-specs/hr-attendance-and-performance.md` 或 `vehicle-sales-flow.md` 的标准章节结构。
  - 元数据头标记 `- 状态：Approved`、`- 最近更新：2026-12-26`，并关联 `index.md`、`ARCHITECTURE.md`、`GLOSSARY.md`、`ADR-005`、`ADR-012`、`ADR-013`、`SECURITY.md`。
  - 覆盖已落地的 9 张表、31 个 `/api/crm/*` 端点能力（二级渠道、活动预算、线索全生命周期/撞单提示/PII 明文审计/分页导出、渠道活动 ROI、关怀规则与任务/DND 与 7 天频控、触达记录、维保预约）、5 类自动生成关怀、4 个前端视图及跨模块集成边界（`erp-sales`、`erp-aftersales`、`erp-hr`、`erp-analytics`）。
  - 在 Non-goals / 后续规划中明确标注 4 类仅保留枚举不自动生成的关怀类型（`INSURANCE_RENEWAL`、`ANNUAL_INSPECTION`、`ANNIVERSARY_CARE`、`CHURN_WINBACK`）、真实短信/企微网关、撞单裁决审批与手机号加密迁移。
- **Out of Scope（明确不做）**：
  - 不修改 `docs/product-specs/index.md`（归 T6 统一收口）。
  - 不修改任何 `backend/erp-crm/` 或 `frontend-admin/` 代码。
  - 不在规格中凭空新增未开发功能。

### 接口与契约
- 对齐 `docs/design-docs/005-crm-acquisition-and-lifecycle-care.md`、`backend/erp-crm/`（`CrmController.java`、`CrmCareService.java`、`CrmEventConsumer.java`）、`frontend-admin/src/views/crm/`（4 个视图）与 `docs/help/crm-leads-care-and-roi.md`。
- 必须满足 `scripts/build-knowledge-bundle.mjs` 对 Approved 产品规格的简体中文语言门禁。

### 联调方式
- 独立起草并对照源码核验字段/状态枚举；完成后由 T6 统一更新 `docs/product-specs/index.md` 并运行 `make build-knowledge` 验证知识包自动收录与中文门禁通过。

### 回滚方案
- 直接 `git rm docs/product-specs/crm.md` 即可完全回滚，无代码或数据影响。

### 约束与注意点
- 正文务必保持简体中文，避免非白名单裸英文词（接口路径、表名、枚举值用反引号包裹），防止 `make build-knowledge` 语言门禁失败。
- 权限边界需准确反映现状（如二级渠道仅 `GROUP_ADMIN` 可维护、线索 PII 明文查看记 `SENSITIVE_READ` 审计、CSV 导出手机号脱敏）。

### 验收标准（Definition of Done）
- [ ] `docs/product-specs/crm.md` 存在，包含完整标准章节（背景、Goals/Non-goals、核心业务规则与状态机、异常与边界、Given/When/Then 验收标准、后续规划）。
- [ ] 文中所述表、接口能力、自动关怀类型（5 类）与未自动生成枚举（4 类）与 `backend/erp-crm/` 代码完全一致。
- [ ] 文档内所有相对链接有效。
- [ ] 无非白名单英文词触发 `make build-knowledge` 语言门禁失败（由 T6 集成验证）。

---

## T2：补齐 `12-21~25` 执行计划归档并刷新质量与债务文档

- **难度**：中
- **预估改动规模**：M（新建 1 文件 + 修改 2 文件）
- **并行与依赖**：Wave 1，可与 T1、T3、T4、T5 并行；无前置依赖
- **目标**：补齐 `docs/exec-plans/completed/` 自 `2026-12-20` 之后的迭代归档断档，并将 `QUALITY_SCORE.md` 与 `tech-debt-tracker.md` 对齐至 `2026-12-26` 实测现状。

### 边界
- **In Scope（只做这些）**：
  - 新建 `docs/exec-plans/completed/2026-12-25-phase-4-hr-assistant-time-pagination-summary.md`，按时间顺序汇总 `2026-12-21 ~ 12-25`（PR #24 ~ #39）全部里程碑、关联 ADR（ADR-009 ~ ADR-013）与验证结果，并在文末附注 `2026-12-26` PR #40 / ADR-014 单槽发布窗口。
  - 更新 `docs/QUALITY_SCORE.md`：顶部日期更新至 `2026-12-26`；补充 `2026-12-25`（ADR-012、ADR-013、前端修复）与 `2026-12-26`（ADR-014 单槽发布实测 9.20–9.24s）验证记录；刷新测试基线（后端 39 个测试类、前端 10 个 `*.spec.ts`、全库 `DATETIME(3)`）；核对 `demo-promo/scripts/capture-demo.mjs` 陈旧记录保持真实透明。
  - 更新 `docs/exec-plans/tech-debt-tracker.md`：更新日期至 `2026-12-26`；更新 `TD-017`（标明 CORS 已通过 `erp.cors.allowed-origins` 可配置，仅 JSON 结构化日志待切换）；更新 `TD-010`（标明 axe-core WCAG 2.2 AA 自动化已 0 violations 通过，仅屏幕阅读器与 incomplete 人工复核未做）。
- **Out of Scope（明确不做）**：
  - 不修改 `docs/exec-plans/completed/` 下 `2026-12-20` 及之前的历史归档文件。
  - 不修改 `README.md`、`AGENTS.md`、`ARCHITECTURE.md`（归 T6）。
  - 不修改任何业务或测试脚本代码。

### 接口与契约
- 遵循 `docs/PLANS.md` 及 `docs/exec-plans/completed/2026-12-20-phase-3b2-aftersales-crm-analytics.md` 的文档风格与命名约定。
- 里程碑与测试基线数字严格以 `git log` 及仓库实测为准（参见 `architecture.md` 第 3.2 节）。

### 联调方式
- 与 `docs/DESIGN.md`（T5）中 axe/WCAG 口径保持一致（均表述为“自动化 axe-core WCAG 2.2 AA 已通过，仅人工屏幕阅读器与 incomplete 复核待办”）；Wave 2 由 T6 统一核查跨文档日期与链接一致性。

### 回滚方案
- `git rm docs/exec-plans/completed/2026-12-25-phase-4-hr-assistant-time-pagination-summary.md && git checkout -- docs/QUALITY_SCORE.md docs/exec-plans/tech-debt-tracker.md`。

### 约束与注意点
- `QUALITY_SCORE.md` 约 637 行，采用增量补充与精准修改，不要破坏已有历史验证记录。
- 区分“实测已验证”与“未验证项”，不夸大 MySQL 8 / Redis 7 真实环境压测状态。

### 验收标准（Definition of Done）
- [ ] `docs/exec-plans/completed/2026-12-25-phase-4-hr-assistant-time-pagination-summary.md` 已落地，完整覆盖 PR #24 ~ #39 并附注 PR #40 / ADR-014。
- [ ] `docs/QUALITY_SCORE.md` 已更新日期至 `2026-12-26`，补齐 12-25/12-26 验证记录并刷新 39 后端测试类 / 10 前端单测文件 / `DATETIME(3)` 基线。
- [ ] `docs/exec-plans/tech-debt-tracker.md` 已校正 TD-017 与 TD-010 状态。
- [ ] 文档内所有相对链接有效。

---

## T3：增量同步 `docs/help/` 9 篇列表密集型操作手册

- **难度**：中
- **预估改动规模**：M（修改 `docs/help/` 下 9 个 Markdown 文件，每篇增量补充 10-30 行）
- **并行与依赖**：Wave 1，可与 T1、T2、T4、T5 并行；无前置依赖
- **目标**：为已接入 ADR-012 与 ADR-013 的 9 篇操作手册增量补充时间筛选、统一服务端分页、新建抽屉与受控流式 CSV 导出说明，保持帮助知识库与最新 UI 一致。

### 边界
- **In Scope（只做这些）**：
  - 仅增量更新以下 9 篇 `docs/help/` 手册（同步更新各篇最近更新日期至 `2026-12-26`）：
    1. `docs/help/vehicle-sales-and-delivery.md`（销售订单、交车记录台账、新建订单收进抽屉、时间筛选/分页/CSV 导出）
    2. `docs/help/vehicle-procurement-and-transfer.md`（整车采购单、调拨单、整车盲盘台账 Tab、时间筛选/分页/CSV 导出）
    3. `docs/help/aftersales-workorder-and-parts.md`（维保工单、接车环检单 Tab、配件采购/调拨/盘点单、时间筛选/分页/CSV 导出）
    4. `docs/help/finance-reconciliation-and-closing.md`（出纳复核/应收/支付/实收实付流水台账、账期、日终对账、时间筛选/分页/CSV 导出）
    5. `docs/help/finance-invoices-payables-refunds.md`（发票、应付单、退款单的时间筛选/分页/汇总条/CSV 导出）
    6. `docs/help/crm-leads-care-and-roi.md`（线索、关怀任务、维保预约的时间筛选/分页/CSV 导出及手机号脱敏说明）
    7. `docs/help/approval-center-and-rules.md`（审批实例时间筛选、关键词过滤与受控 CSV 导出）
    8. `docs/help/hr-org-attendance-and-performance.md`（绩效考核单分页/筛选/CSV 导出）
    9. `docs/help/help-assistant-and-knowledge.md`（补充单据通用筛选、分页与受控导出问答覆盖说明）
- **Out of Scope（明确不做）**：
  - 不重写整套 15 篇手册，不改动其余 6 篇手册（`analytics-operating-and-finance.md`、`audit-and-vin-trace.md`、`iam-roles-and-store-switching.md`、`master-data-customer-and-catalog.md`、`platform-tenants-plans-and-support.md`、`special-approval.md`）。
  - 不修改 `scripts/build-knowledge-bundle.mjs` 或 `backend/erp-assistant/` 源码。
  - 不在本任务提交知识包构建产物（由 T6 在 T1+T3 均完成后统一运行 `make build-knowledge` 生成）。

### 接口与契约
- 对齐 `docs/design-docs/012-document-time-model-and-query-standards.md` 与 `docs/design-docs/013-document-query-pagination-and-csv-export.md`（单次导出上限 10,000 条、双留痕审计、新建表单收进抽屉/弹窗、快捷日期预设与时间字段选择）。
- 严格遵守 `scripts/build-knowledge-bundle.mjs` 的简体中文语言门禁与 frontmatter/路由覆盖规范。

### 联调方式
- 本任务完成后可先本地干跑一次 `node scripts/build-knowledge-bundle.mjs` 检查是否触发中文门禁（检查后用 `git checkout -- backend/erp-assistant/src/main/resources/knowledge/` 还原构建产物，避免与 T1/T6 冲突；最终构建产物由 T6 统一生成并提交）。

### 回滚方案
- `git checkout -- docs/help/` 即可一键回滚全部手册修改。

### 约束与注意点
- 严禁删改手册中已有的路由路径、权限说明或必选标题结构，防止破坏 `build-knowledge-bundle.mjs` 的 32 条路由与 15 篇必选手册门禁。
- 业务正文保持纯简体中文，避免引入非白名单英文词。

### 验收标准（Definition of Done）
- [ ] 上述 9 篇手册均已补充 ADR-012 / ADR-013 对应的操作说明且与当前前端页面一致。
- [ ] 其余 6 篇手册未被误改。
- [ ] 9 篇手册均能通过 `scripts/build-knowledge-bundle.mjs` 的覆盖率与简体中文语言门禁校验。

---

## T4：同步 `docs/diagrams/` 系统架构图与离线 HTML

- **难度**：低
- **预估改动规模**：S（修改 3 个文件）
- **并行与依赖**：Wave 1，可与 T1、T2、T3、T5 并行；无前置依赖
- **目标**：使系统架构 Mermaid 源码与离线 HTML 架构图同步反映当前 15 个后端模块、规划模块虚线边界及 ADR-012/013 底座能力。

### 边界
- **In Scope（只做这些）**：
  - 更新 `docs/diagrams/mermaid/01-system-architecture.md`：
    - 分层图补齐 `erp-analytics`、`erp-hr`、`erp-assistant`；
    - 依赖图补齐 `SAL --> CRM`、`VEH --> FIN`，并将规划中的 `erp-integration` 改为虚线依赖；
    - 标清 `frontend-mobile` 为「暂缓/规划中」；
    - 在公共/底座层体现 ADR-012（`DATETIME(3)`）与 ADR-013（统一分页/受控 CSV 导出）能力。
  - 同步更新 `docs/diagrams/architecture-overview.html`：
    - 标注 `erp-integration` 与 `frontend-mobile` 为规划中；
    - 在 `erp-common` / `erp-infra` 详情卡补充 ADR-012 / ADR-013 能力说明。
  - 更新 `docs/diagrams/index.md`：同步更新日期与说明。
- **Out of Scope（明确不做）**：
  - 不改动 5 份业务域 Mermaid（`mermaid/02~06`）、6 份交互泳道图（`interactive/01~06`）和 `flows-portal.html`。

### 接口与契约
- 模块列表与依赖边严格对齐 `ARCHITECTURE.md`（15 个已落地后端 Maven 模块 + 1 个规划中 `erp-integration`）。

### 联调方式
- 修改后直接核对 `01-system-architecture.md` 与 `architecture-overview.html` 的模块名称、状态标签和依赖关系完全一致；由 T6 统一检查 `docs/diagrams/index.md` 与顶层文档的互相引用。

### 回滚方案
- `git checkout -- docs/diagrams/mermaid/01-system-architecture.md docs/diagrams/architecture-overview.html docs/diagrams/index.md`。

### 约束与注意点
- `architecture-overview.html` 为离线自包含 HTML，修改时不要破坏原有样式、脚本或外部无依赖特性，确保浏览器直接打开可正常渲染。

### 验收标准（Definition of Done）
- [ ] `01-system-architecture.md` 分层图与依赖图均包含全部 15 个已落地后端模块，依赖边准确，`erp-integration` 与 `frontend-mobile` 明确标注规划中。
- [ ] `architecture-overview.html` 与 `01-system-architecture.md` 口径完全一致，且 HTML 结构合法无语法错误。
- [ ] `docs/diagrams/index.md` 更新日期与链接有效。

---

## T5：清理空占位并同步前端与设计治理文档

- **难度**：低
- **预估改动规模**：S（删除 2 个文件 + 修改 4 个文件）
- **并行与依赖**：Wave 1，可与 T1、T2、T3、T4 并行；无前置依赖
- **目标**：删除无用工具空占位文件，给暂缓规划项标清状态，并将 `docs/FRONTEND.md` 与 `docs/DESIGN.md` 对齐至最新代码与 ADR-012/013。

### 边界
- **In Scope（只做这些）**：
  - 删除 `docs/references/nixpacks-llms.txt` 与 `docs/references/uv-llms.txt`。
  - 更新 `docs/product-specs/new-user-onboarding.md`：在元数据状态与开头明确标注「暂缓/规划中（Draft，未排期）」，保留原有规划框架。
  - 更新 `frontend-mobile/README.md`：明确标注「暂缓/规划中（当前仅保留边界说明，未启动移动端开发）」。
  - 更新 `docs/FRONTEND.md`：更新日期至 `2026-12-26`；单测文件数更新为 10 个（补 `api/client.download.spec.ts`、`composables/useDocumentQuery.spec.ts`）；补充 ADR-012/013 前端底座（`composables/useDocumentQuery.ts`、`DocumentFilterBar.vue`、`DocumentPagination.vue`、`DocumentSummaryBar.vue`、URL Query 同步、新建表单收进抽屉/弹窗、受控 CSV 导出）；补全目录树（`composables/`、`directives/`、`styles/` 及 `views/` 中漏列的 `analytics`、`crm`、`hr`、`system`）；标清 `frontend-mobile/` 暂缓状态。
  - 更新 `docs/DESIGN.md`：更新日期至 `2026-12-26`；补充 ADR-013 列表页布局规范（标题+新建按钮 → `DocumentFilterBar` → `DocumentSummaryBar` → 表格 → `DocumentPagination`，新建收进抽屉/弹窗）；更新可访问性现状（axe-core WCAG 2.2 AA 自动化已 0 violations 通过，仅屏幕阅读器与 incomplete 人工复核待办）。
- **Out of Scope（明确不做）**：
  - 不修改 `AGENTS.md`、`README.md`、`ARCHITECTURE.md`、`docs/product-specs/index.md`（这些文件里的 `nixpacks`/`uv` 引用和暂缓项索引统一由 T6 在 Wave 2 清理）。
  - 不删除 `docs/references/design-system-reference-llms.txt`（已采用）。
  - 不修改任何前端业务代码或单测代码。

### 接口与契约
- `docs/FRONTEND.md` 的目录树与单测清单以 `frontend-admin/src/` 实际文件为准。
- `docs/DESIGN.md` 的 WCAG/axe 口径与 T2 的 `QUALITY_SCORE.md` / `tech-debt-tracker.md` 保持一致。

### 联调方式
- 本任务完成后，T6 在 Wave 2 清理 `AGENTS.md` 等顶层文件中对 `nixpacks-llms.txt`/`uv-llms.txt` 的引用并做全仓 `rg` 零残留验证。

### 回滚方案
- `git checkout -- docs/references/nixpacks-llms.txt docs/references/uv-llms.txt docs/product-specs/new-user-onboarding.md frontend-mobile/README.md docs/FRONTEND.md docs/DESIGN.md`。

### 约束与注意点
- 核实 `frontend-admin/src/` 下 10 个 `*.spec.ts` 的实际文件名与用例总数后再落笔，不要编造数字。

### 验收标准（Definition of Done）
- [ ] `docs/references/nixpacks-llms.txt` 与 `docs/references/uv-llms.txt` 已从工作树删除，`design-system-reference-llms.txt` 完好保留。
- [ ] `docs/product-specs/new-user-onboarding.md` 与 `frontend-mobile/README.md` 已清晰标注「暂缓/规划中」。
- [ ] `docs/FRONTEND.md` 与 `docs/DESIGN.md` 已同步至 `2026-12-26`，单测计数、目录树、ADR-012/013 底座与 WCAG 口径全部准确。

---

## T6：顶层入口与索引收口、知识包构建与全量门禁验收

- **难度**：中
- **预估改动规模**：M（修改 5 个核心文档 + 运行脚本刷新知识包产物）
- **并行与依赖**：Wave 2（串行）；前置依赖 T1、T2、T3、T4、T5 全部完成
- **目标**：在全部底层文档更新就绪后，统一收敛顶层入口与全局索引，重新构建帮助知识包产物，并完成全量门禁与一致性集成验证。

### 边界
- **In Scope（只做这些）**：
  - 更新 `README.md`：状态日期更新至 `2026-12-26`；ADR 覆盖更新为 `ADR-001 ~ ADR-014`；产品规格计数更新为 `11 份 Approved + 1 份暂缓/规划中`；仓库结构补全 `demo-promo/`、`demo-video/` 并标清 `frontend-mobile/` 暂缓；同步 ADR-013 补齐台账与统一分页/导出说明；**移除硬编码的知识包切片数字 `232`**（改为说明由构建期门禁自动打包校验）。
  - 更新 `AGENTS.md`：首行状态日期更新至 `2026-12-26`；目录树补齐 `GLOSSARY.md`、`docs/help/`、`docs/demo-operation-manual.md`、`docs/demo-playbook.md`；补提 ADR-012 / ADR-013；删除对 `nixpacks-llms.txt` 和 `uv-llms.txt` 的所有引用，修正 `docs/references/design-system-reference-llms.txt` 描述为“已填实采用”；将 `new-user-onboarding.md` 标为「暂缓/规划中」。
  - 更新 `ARCHITECTURE.md`：状态头部与第 8 节补齐 `ADR-012 / ADR-013 / ADR-014`；第 4.4 节同步全库 `DATETIME(3)` + `Asia/Shanghai` 约束；仓库布局补齐 `e2e/`、`scripts/`、`demo-promo/`、`demo-video/`、`GLOSSARY.md`、`Makefile`，标清 `frontend-mobile/` 为暂缓/规划中。
  - 更新 `docs/product-specs/index.md`：纳入 T1 新增的 `crm.md`（Approved），更新计数与现状描述（反映全业务域均已落地），将 `new-user-onboarding.md` 明确标注为「暂缓/规划中（Draft）」。
  - 核对 `docs/design-docs/index.md`：确认 ADR-001 ~ ADR-014 链接完整有效、日期无误。
  - 运行 `make build-knowledge` 刷新 `backend/erp-assistant/src/main/resources/knowledge/` 下的知识包产物并纳入提交。
- **Out of Scope（明确不做）**：
  - 不修改任何 Java、TypeScript、Vue 或 Shell 源码。
  - 不新增静态 OpenAPI 文档或外部文档工具链。

### 接口与契约
- 所有顶层入口中的模块数（15 个后端模块 + 1 个规划中 `erp-integration`）、ADR 数（14 篇）、产品规格数（11 Approved + 1 暂缓）、测试基线、目录列表必须与 Wave 1 产出及仓库现状 100% 一致。

### 联调方式
- 依赖 T1~T5 全部合入同一工作树后按序执行：
  1. 完成上述 5 份顶层/索引文档更新；
  2. 连续执行两次 `make build-knowledge`，确认两次生成的 `manifest.json` SHA-256 完全一致且无语言门禁报错；
  3. 执行悬空引用、相对链接与 `git diff --stat` 范围检查；
  4. 执行后端知识包测试（`mvn -f backend/pom.xml -pl erp-bootstrap -am -Dtest=AssistantIntegrationTest test` 或 `make verify-backend`）确认新知识包加载通过。

### 回滚方案
- `git checkout -- README.md AGENTS.md ARCHITECTURE.md docs/product-specs/index.md docs/design-docs/index.md backend/erp-assistant/src/main/resources/knowledge/`。

### 约束与注意点
- 若 `make build-knowledge` 报出 T1 (`crm.md`) 或 T3 (`docs/help/`) 的中文门禁/路由覆盖错误，需定位具体文件退回修复后重跑，不可绕过门禁。
- 提交前确认 `git status --short` 不包含多余临时文件。

### 验收标准（Definition of Done）
- [ ] `README.md`、`AGENTS.md`、`ARCHITECTURE.md`、`docs/product-specs/index.md`、`docs/design-docs/index.md` 全部对齐至 `2026-12-26` 与 `ADR-001 ~ ADR-014`，无硬编码知识包切片数。
- [ ] `make build-knowledge` 连续两次运行成功，输出确定性 SHA-256，简体中文与覆盖率门禁全部通过。
- [ ] `rg -n "nixpacks-llms\.txt|uv-llms\.txt" --hidden --glob '!.git' --glob '!docs/exec-plans/active/docs-refresh/*'` 返回 0 命中。
- [ ] 本次所有新增/修改 `.md` 文件的站内相对链接 100% 有效。
- [ ] `git diff --stat` 确认仅改动文档文件与 `backend/erp-assistant/src/main/resources/knowledge/` 知识包产物，零业务代码/前端代码/脚本代码改动。
- [ ] 后端 `AssistantIntegrationTest`（或 `make verify-backend`）验证通过。
