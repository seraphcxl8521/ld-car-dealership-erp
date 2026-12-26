# 技术架构与详细实施方案：`ld-car-dealership-erp` 项目文档全面同步与补齐

- **目标项目**：`seraphcxl8521/ld-car-dealership-erp`
- **工作树 / 分支**：`docs-refresh` / `docs/project-docs-refresh`
- **工作树本地路径**：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/docs-refresh`
- **上游需求文档**：[requirements.md](requirements.md) · GitHub Issue [#41](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/41)
- **日期**：2026-12-26
- **状态**：Approved（已由 Owner 确认）

## 1. 架构目标与单一事实源（SSOT）基准

本次变更定位为**纯文档同步与知识包产物刷新**，以当前 `origin/main`（含 `2026-12-25` PR #34~#39 与 `2026-12-26` PR #40 / ADR-014）的代码与 14 篇 Accepted ADR（`ADR-001 ~ ADR-014`）作为唯一事实基准，消除顶层入口、治理文档、产品规格、操作手册、架构图与代码现状之间的漂移。

### 核心设计原则
1. **底层事实先于顶层索引**：先并行完成各子域文档的补齐、纠偏与占位清理，再统一执行知识包构建与顶层入口/索引收口，避免跨文件重复编辑与计数冲突。
2. **文件级硬隔离（零重叠并行）**：Wave 1 拆分为 5 个互斥文件集合，支持多 worker 安全并行；Wave 2 串行收敛顶层共享入口与构建产物。
3. **反漂移约束**：易变的构建指标（如知识包具体切片数）不再在 `README.md` 硬编码，改由构建门禁保障。
4. **严格遵守仓库语言与构建门禁**：`docs/help/*.md` 与所有 `Approved` 状态的 `docs/product-specs/*.md` 受 `scripts/build-knowledge-bundle.mjs` 简体中文门禁与覆盖率门禁约束。

## 2. 分层与模块边界设计

```text
Wave 1（可并行 · 5 个互斥文档域）
├── T1 [中] CRM 产品规格新增       -> docs/product-specs/crm.md
├── T2 [中] 执行计划归档与质量/债务 -> docs/exec-plans/completed/2026-12-25-*.md
│                                     docs/QUALITY_SCORE.md
│                                     docs/exec-plans/tech-debt-tracker.md
├── T3 [中] 帮助手册增量同步        -> docs/help/ (9 篇列表密集型手册)
├── T4 [低] 架构图与离线 HTML 同步  -> docs/diagrams/mermaid/01-system-architecture.md
│                                     docs/diagrams/architecture-overview.html
│                                     docs/diagrams/index.md
└── T5 [低] 占位清理与前端/设计同步 -> 删 docs/references/{nixpacks,uv}-llms.txt
                                      docs/product-specs/new-user-onboarding.md
                                      frontend-mobile/README.md
                                      docs/FRONTEND.md, docs/DESIGN.md
                     │
                     ▼（全部完成后）
Wave 2（串行收口 · 顶层入口 + 索引 + 知识包构建）
└── T6 [中] 顶层收敛与全量验收      -> README.md, AGENTS.md, ARCHITECTURE.md,
                                      docs/product-specs/index.md,
                                      docs/design-docs/index.md,
                                      make build-knowledge 产出知识包产物
```

## 3. 各文档域详细设计

### 3.1 域 A：CRM 产品规格（`docs/product-specs/crm.md`）
- **模板契约**：沿用仓库 Approved 产品规格标准结构（元数据头 + 背景与目标用户 + Goals/Non-goals + 核心业务规则与状态机 + 异常与边界处理 + Given/When/Then 验收标准 + 依赖/后续规划）。
- **事实边界（严格限定已落地实现）**：
  - 数据表（9 张）：`crm_channel`、`crm_campaign`、`crm_lead`、`crm_lead_follow_up`、`crm_care_rule`、`crm_care_task`、`crm_touch_log`、`crm_service_appointment`、`crm_processed_event`（联动 `sys_outbox_event`）。
  - 能力域（31 个 `/api/crm/*` 端点）：二级渠道（`GROUP_ADMIN` 维护）、活动与预算、线索建档/跟进/分配/战败/集团撞单提示（不阻断建档）/明文手机号 PII 审计查看/分页与脱敏 CSV 导出、渠道活动 ROI 汇总（CPL/CAC；毛利 ROI 归 `erp-analytics`）、关怀规则（租户默认 `store_id=0` + 门店/品牌/动力覆盖）、关怀任务（结果登记/分配/模拟触达 + DND 与 7 天频控拦截 `BLOCKED_DND`/`BLOCKED_FREQ`）、触达记录、维保预约（新建/改约/取消/到店/爽约 + 分页导出）。
  - 已落地自动生成关怀类型（5 类）：`FIRST_MAINTENANCE`、`REGULAR_MAINTENANCE`、`DELIVERY_FOLLOW_UP`、`SERVICE_FOLLOW_UP`、`BIRTHDAY_CARE`。
  - 明确 Out of Scope / 仅枚举未自动生成（4 类）：`INSURANCE_RENEWAL`、`ANNUAL_INSPECTION`、`ANNIVERSARY_CARE`、`CHURN_WINBACK`，以及真实短信/企微网关、撞单裁决审批、手机号加密迁移。
  - 前端视图（4 个）：`CrmLeadsView.vue`、`CrmCareTasksView.vue`、`CrmAppointmentsView.vue`、`CrmRoiView.vue`。
  - 跨模块集成边界：`CrmLeadFacade`（`erp-sales`）、`CrmEventConsumer`（`VehicleDeliveredEvent`/`WorkOrderClosedEvent` 幂等消费）、`CrmAppointmentLookup`（`erp-aftersales`）、`CrmPerformanceMetricProvider`（`erp-hr`）。

### 3.2 域 B：执行计划补档与质量/债务刷新
- **新建归档**：`docs/exec-plans/completed/2026-12-25-phase-4-hr-assistant-time-pagination-summary.md`，按时间线汇总 `2026-12-21 ~ 12-25`（PR #24 ~ #39）全部里程碑（金额元/分统一、`extra_json`、HR 模块 ADR-009、架构守卫、MySQL 保留字与 CORS 可配置、ADR-010 持久层去 `JdbcTemplate`、ADR-011 AI 帮助助手、PR #34/#35 知识包与导航重构、ADR-012 单据时间模型、ADR-013 统一分页与受控 CSV 导出、PR #38/#39 前端修复），并附注 `2026-12-26` PR #40 / ADR-014 单槽发布窗口。
- **`docs/QUALITY_SCORE.md`**：更新顶部日期至 `2026-12-26`，补记 `12-25` 与 `12-26` 验证事实；将基线数字更新为实测值（后端 39 个测试类、前端 10 个 `*.spec.ts`、全库 `DATETIME(3)`）。
- **`docs/exec-plans/tech-debt-tracker.md`**：更新日期至 `2026-12-26`；校正 `TD-017`（CORS 已通过 `erp.cors.allowed-origins` 可配置，仅 JSON 结构化日志待切换）；校正 `TD-010`（axe-core WCAG 2.2 AA 自动化审计已通过 0 violations，仅屏幕阅读器与 incomplete 人工复核待做）。

### 3.3 域 C：`docs/help/` 增量同步
- 针对 9 篇列表密集型操作手册增量补充 ADR-012（时间维度选择、快捷日期预设）与 ADR-013（统一服务端分页、筛选重置、右上角新建抽屉/弹窗、受控流式 CSV 导出 10,000 条上限与权限/脱敏规则）：
  1. `docs/help/vehicle-sales-and-delivery.md`
  2. `docs/help/vehicle-procurement-and-transfer.md`
  3. `docs/help/aftersales-workorder-and-parts.md`
  4. `docs/help/finance-reconciliation-and-closing.md`
  5. `docs/help/finance-invoices-payables-refunds.md`
  6. `docs/help/crm-leads-care-and-roi.md`
  7. `docs/help/approval-center-and-rules.md`
  8. `docs/help/hr-org-attendance-and-performance.md`
  9. `docs/help/help-assistant-and-knowledge.md`
- 其余 6 篇手册保持不变，不推倒重做。

### 3.4 域 D：`docs/diagrams/` 图表同步
- **`docs/diagrams/mermaid/01-system-architecture.md`**：分层图补齐 `erp-analytics`、`erp-hr`、`erp-assistant`；依赖图补齐 `SAL --> CRM`、`VEH --> FIN`，将规划中的 `erp-integration` 改为虚线标注，标清 `frontend-mobile` 为规划中，并在底座/护栏区体现 ADR-012/013 能力。
- **`docs/diagrams/architecture-overview.html`**：同步标注 `erp-integration` 与 `frontend-mobile` 为规划中；在 `erp-common` / `erp-infra` 详情卡补充 ADR-012（`DATETIME(3)`）与 ADR-013（统一 `PageResult` 与受控流式 CSV 导出/审计限流）。
- **`docs/diagrams/index.md`**：更新日期与简要说明。
- 业务泳道图 `mermaid/02~06`、`interactive/01~06`、`flows-portal.html` 不改动。

### 3.5 域 E：空占位清理与前端/设计规范同步
- **删除文件**：`docs/references/nixpacks-llms.txt`、`docs/references/uv-llms.txt`。
- **暂缓项标注**：在 `docs/product-specs/new-user-onboarding.md` 与 `frontend-mobile/README.md` 明确标注「暂缓/规划中」状态与当前边界。
- **`docs/FRONTEND.md`**：更新日期至 `2026-12-26`，单测文件数更新为 10 个（补 `client.download.spec.ts`、`useDocumentQuery.spec.ts`），补齐 ADR-012/013 前端底座（`composables/useDocumentQuery.ts`、`DocumentFilterBar.vue`、`DocumentPagination.vue`、`DocumentSummaryBar.vue`、URL Query 同步、新建抽屉、受控 CSV 导出），补全目录树（`composables/`、`directives/`、`styles/` 与 `views/` 漏列域），标清 `frontend-mobile/` 暂缓状态。
- **`docs/DESIGN.md`**：更新日期至 `2026-12-26`，补入 ADR-013 标准列表页布局规范，并同步 axe-core WCAG 2.2 AA 自动化审计已通过（仅屏幕阅读器与 incomplete 人工复核待办）的现状。

### 3.6 域 F：顶层入口、索引收敛与知识包刷新（Wave 2）
- **`README.md`**：状态日期更新为 `2026-12-26`，ADR 范围更新为 `ADR-001 ~ ADR-014`，产品规格更新为 `11 份 Approved + 1 份暂缓/规划中`；仓库结构补全 `demo-promo/`、`demo-video/` 并标清 `frontend-mobile/` 暂缓；同步 ADR-013 补齐台账与统一分页/导出能力；**移除硬编码的知识包切片数 `232`**。
- **`AGENTS.md`**：状态日期更新为 `2026-12-26`，目录树补齐 `GLOSSARY.md`、`docs/help/`、`docs/demo-operation-manual.md`、`docs/demo-playbook.md`；移除 `nixpacks-llms.txt`、`uv-llms.txt` 引用并修正 `docs/references/design-system-reference-llms.txt` 为已填实采用；补提 ADR-012 / ADR-013；标清 `new-user-onboarding.md` 暂缓状态。
- **`ARCHITECTURE.md`**：状态头部与第 8 节补齐 `ADR-012 / ADR-013 / ADR-014`；第 4.4 节同步全库 `DATETIME(3)` + `Asia/Shanghai` 约束；仓库布局补齐 `e2e/`、`scripts/`、`demo-promo/`、`demo-video/`、`GLOSSARY.md`、`Makefile`，标清 `frontend-mobile/` 为暂缓/规划中。
- **`docs/product-specs/index.md`**：加入 `crm.md`（Approved），更新计数为 11 份 Approved，并将 `new-user-onboarding.md` 明确标注为「暂缓/规划中（Draft）」。
- **`docs/design-docs/index.md`**：核对链接与日期无漂移。
- **知识包构建产物刷新**：执行 `make build-knowledge`（连续两次验证确定性 SHA-256），同步生成 `backend/erp-assistant/src/main/resources/knowledge/` 下的打包产物。

## 4. 关键风险与约束

| 风险 | 影响 | 防控措施 |
| --- | --- | --- |
| `crm.md` 或 `docs/help/` 出现非白名单英文词 | `make build-knowledge` 简体中文语言门禁报错 | 业务正文一律使用简体中文，技术标识/枚举/路径用反引号包裹，并在 Wave 2 必跑 `make build-knowledge` 校验 |
| 知识包产物未随 `docs/help/` 与 `crm.md` 同步提交 | `AssistantIntegrationTest` 或门禁失败 | 明确将 `make build-knowledge` 生成的知识包构建产物纳入 Wave 2 交付范围，同时禁止改动任何 Java/TS/Shell 源码 |
| 删除 `nixpacks-llms.txt`/`uv-llms.txt` 留下悬空引用 | 索引失效或 AI Agent 误读 | Wave 2 运行全局 `rg` 校验，确保除本次过程文档外 0 命中 |
| 并行任务误触共享顶层文件导致合并冲突 | 返工 | Wave 1 严格限定各任务文件白名单，顶层文件与 `index.md` 全部归入 Wave 2 串行收口 |

## 5. 集成验收与门禁矩阵

1. **知识包构建与确定性校验**：`make build-knowledge` 连跑两次，均退出码 0，语言门禁通过且 `manifest.json` SHA-256 一致；
2. **悬空引用校验**：`rg -n "nixpacks-llms\.txt|uv-llms\.txt" --hidden --glob '!.git' --glob '!docs/exec-plans/active/docs-refresh/*'` 结果为空；
3. **相对链接有效性校验**：遍历本次新增/修改的所有 `.md` 文件，确认全部站内相对链接指向真实存在文件；
4. **纯文档范围校验**：`git status --short` / `git diff --stat` 确认仅修改文档文件与 `backend/erp-assistant/src/main/resources/knowledge/` 构建产物，零业务代码/前端代码/脚本代码修改；
5. **后端知识包加载回归**：运行 `mvn -f backend/pom.xml -pl erp-bootstrap -am -Dtest=AssistantIntegrationTest test`（或 `make verify-backend`）确认新知识包可正常加载通过。
