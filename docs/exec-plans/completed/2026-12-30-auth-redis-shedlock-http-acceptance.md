# Issue #50 独立集成验收计划：鉴权、Redis、定时任务、前端 HTTP、MCP 依赖与去 H2 测试底座标准化

- 状态：Completed（2026-12-30，验收结论：打回修复）
- 负责人：主任务协调器（环境管理与调度） + `devin`（独立验收执行）
- 创建日期：2026-12-30
- 关联 Issue：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50)
- 关联 Draft PR：[PR #51](https://github.com/seraphcxl8521/ld-car-dealership-erp/pull/51)
- 关联实现计划：[2026-12-30-auth-redis-shedlock-http-standardization.md](../completed/2026-12-30-auth-redis-shedlock-http-standardization.md)
- 关联设计：[ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)、[ADR-015](../../design-docs/015-agent-mcp-gateway-and-oauth.md)、[ADR-016](../../design-docs/016-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../../SECURITY.md)、[FRONTEND.md](../../FRONTEND.md)
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`
- 主分支：`seraphcxl8521/auth-redis-scheduler-http`（验收执行基线提交 `dfa1d2b`）
- 子任务 Spec 目录：`docs/exec-plans/completed/2026-12-30-auth-redis-shedlock-http-acceptance-specs/`

## 目标与覆盖策略

对 Issue #50 已完成的 `T01`~`T16` 实现代码与 `T15` 跨层修复执行**独立集成验收**，覆盖大范围关键链路与回归面（不要求 100% 全量覆盖）：

1. **静态合规与架构红线**：验证 6 项标准化改造（Sa-Token + Redis、Redisson 单连接池、ShedLock 5 定时任务、前端 axios 双实例与 SSE 边界、MCP SDK 传递依赖、去 H2 与 97 表 Schema）以及 `erp-infra` 对 `cxl-ai-copilot-kit` 零依赖、环境变量向后兼容（`${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}`）。
2. **纯单测与前端构建**：全量复跑 `make verify-backend`、`pnpm test`、`vue-tsc --noEmit`、`vite build` 与 `generate-db-schema` 幂等性。
3. **后端真实 MySQL 8.0 + Redis 7 集成测试（30 / 34 类，约 88%）**：覆盖核心鉴权/安全/平台/AI/Outbox/Schema、业务主链路/审批/权限/审计/品牌、分析缓存/导出/单据/CRM/HR、售后维保/采购/反结算/应付开票；略过 4 个细粒度补充类（`AftersalesDocumentQueryIntegrationTest`、`CrmCareAndAppointmentIntegrationTest`、`DemoDesignAlignmentIntegrationTest`、`InspectionConvergenceIntegrationTest`）。
4. **运行时联调与 Playwright E2E（1 组状态探针 + 8 / 12 个 E2E spec 文件、17 个用例，约 67%）**：验证真实 Demo 栈（`:8080` + `:5173` + `erp_demo` + Redis DB 0）的 Sa-Token 滑动续期/踢下线、`shedlock` 表记录、Agent OAuth/MCP 与 8 个核心 E2E 场景；略过 `scripted-demo.spec.ts` 及后端已覆盖的 3 个细粒度用例（`approval-parts-ops`、`parts-procurement`、`tenant-branding`）。
5. **独立性原则**：全部验收子任务委派 **`devin` 智能体**执行，**只做取证、复现与缺陷定级，不擅自修改业务代码**。

## 测试环境治理与防冲突红线

1. **主任务独占环境管理**：
   - Docker MySQL 8.0（`ld-car-dealer-erp-mysql`，端口 `3306`）与 Redis 7（`ld-car-dealer-erp-redis`，端口 `6379`）的启停与健康检查；
   - MySQL 建库/清库（`erp_test` / `erp_demo`）与 Redis 清库（DB 1 / DB 0）；
   - Demo 后端（`127.0.0.1:8080`，以预打包 JAR 运行，避免与 Maven Surefire 争抢 `target`）与前端（`127.0.0.1:5173`）的启停、复位与健康检查；
   - 通道 A 每组集成测试切换前，由主任务统一复位 `erp_test` + Redis DB 1；通道 B 在 `A09`→`A10`→`A11` 切换前，由主任务按需复位 `erp_demo` + Redis DB 0 并确认 `:8080`/`:5173` 存活。
2. **子智能体环境红线（严禁触碰）**：
   - 严禁执行 `docker compose up/down/restart`、`docker rm/stop`、`make demo-up`、`make demo-down`、`make demo-reset`、`make demo-infra-reset`、`make verify-e2e`、`make demo-verify`、`pkill`、`kill`；
   - 严禁执行 `DROP DATABASE`、`CREATE DATABASE`、`FLUSHDB`、`FLUSHALL`；
   - E2E 子任务（`A10`、`A11`）严禁使用会触发 `webServer` 自动启停的默认 `e2e/playwright.config.ts`，必须使用无 `webServer` 配置直连主任务托管的 `http://127.0.0.1:5173`。

## 并行性分析与工作树策略

- **并行可行性**：可拆分为 **3 个波次、12 个子任务**，峰值运行并发 **4**（≤ 5 上限）：
  - **Wave 1（并发 4）**：`A01`、`A02`、`A03`、`A04` —— `A01`/`A04` 纯只读，`A02` 独占 `frontend-admin`，`A03` 独占 `backend` 纯单测（免 DB/Redis），零冲突；
  - **Wave 2（双隔离通道并行，并发 2）**：
    - **通道 A（串行链 `A05 → A06 → A07 → A08`）**：独占 MySQL `erp_test` + Redis DB 1 + `backend/erp-bootstrap/target/surefire-reports`（MockMvc，不占 8080）；
    - **通道 B（串行链 `A09 → A10 → A11`）**：独占 MySQL `erp_demo` + Redis DB 0 + 主任务托管的 `:8080`/`:5173`；
    - 通道 A 与通道 B 跨库、跨 Redis DB、跨进程隔离，可稳定并行；同通道内严格串行避免数据污染与目录争抢；
  - **Wave 3（并发 1）**：`A12` 串行汇总 `A01`~`A11` 全部证据与缺陷定级。
- **工作树策略**：全部验收子任务为只读取证（不修改业务代码），统一基于主工作树执行，不额外创建子工作树；验收产物统一写入主任务指定的临时验收目录（不污染仓库工作区）。
- **超 10 分钟 / 初评 4 分二次拆分记录**：
  - 原「后端真实 MySQL/Redis 大范围集成验收（初评 4 分 / 20 分钟）」→ 拆分为 `A05` + `A06` + `A07` + `A08`（每组 6~8 类，均 5 分钟 / 3 分）；
  - 原「Demo 运行时状态探针与 Playwright E2E 大范围回归（初评 4 分 / 18 分钟）」→ 拆分为 `A09`（6 分钟 / 3 分）+ `A10`（6 分钟 / 3 分）+ `A11`（6 分钟 / 3 分）。

## 验收子任务总表（全部委派 `devin`）

| 编号 | 波次 / 通道 | 子任务名称 | 预估时长 | 难度分 | 委派智能体 | 前置依赖 | Spec 链接 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `A01` | Wave 1 并行 | 代码/POM/ADR-018 静态合规与架构红线审计 | 5 分钟 | 2 | `devin` | 无 | [A01](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A01-static-compliance-and-adr018-audit.md) |
| `A02` | Wave 1 并行 | 前端构建、Vitest 与 axios/SSE 边界核验 | 4 分钟 | 2 | `devin` | 无 | [A02](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A02-frontend-build-vitest-and-axios-audit.md) |
| `A03` | Wave 1 并行 | 后端非集成单测与静态架构/配置/SQL 门禁复核 | 4 分钟 | 2 | `devin` | 无 | [A03](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A03-backend-unit-and-static-guards.md) |
| `A04` | Wave 1 并行 | Schema 幂等生成与文档漂移核验 | 4 分钟 | 1 | `devin` | 无 | [A04](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A04-schema-idempotency-and-doc-drift.md) |
| `A05` | Wave 2 通道 A | 后端集成验收（1）：核心鉴权/安全/平台/AI/Outbox（8 类） | 5 分钟 | 3 | `devin` | Wave 1 + 主任务复位 `erp_test` | [A05](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A05-integration-core-auth-security-ai.md) |
| `A06` | Wave 2 通道 A | 后端集成验收（2）：主流程/审批/权限/审计/品牌（8 类） | 5 分钟 | 3 | `devin` | `A05` + 主任务复位 `erp_test` | [A06](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A06-integration-core-business-approval-audit.md) |
| `A07` | Wave 2 通道 A | 后端集成验收（3）：分析缓存/导出/单据/CRM/HR（8 类） | 5 分钟 | 3 | `devin` | `A06` + 主任务复位 `erp_test` | [A07](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A07-integration-analytics-export-crm-hr.md) |
| `A08` | Wave 2 通道 A | 后端集成验收（4）：售后维保/采购/反结算/应付开票（6 类） | 5 分钟 | 3 | `devin` | `A07` + 主任务复位 `erp_test` | [A08](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A08-integration-aftersales-and-finance.md) |
| `A09` | Wave 2 通道 B | 运行时联调探针：Sa-Token / Redis / ShedLock / MCP 实态核验 | 6 分钟 | 3 | `devin` | Wave 1 + 主任务托管 Demo 栈 | [A09](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A09-runtime-probe-satoken-redis-shedlock-mcp.md) |
| `A10` | Wave 2 通道 B | Playwright E2E 验收（1）：主流程/平台/助手/主题（4 spec） | 6 分钟 | 3 | `devin` | `A09` + 主任务复位 `erp_demo` | [A10](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A10-e2e-core-flows-platform-assistant.md) |
| `A11` | Wave 2 通道 B | Playwright E2E 验收（2）：分析/售后/CRM/Phase2（4 spec） | 6 分钟 | 3 | `devin` | `A10` + 主任务复位 `erp_demo` | [A11](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A11-e2e-analytics-aftersales-crm-phase2.md) |
| `A12` | Wave 3 串行 | 独立验收结论汇总与缺陷定级 | 4 分钟 | 2 | `devin` | `A01`~`A11` | [A12](2026-12-30-auth-redis-shedlock-http-acceptance-specs/A12-acceptance-summary-and-defect-triage.md) |

## 调度、台账、5 分钟巡检与 25/30 分钟熔断治理规则

1. **并发上限**：同时运行的 `devin` 子任务不超过 **5 个**（本计划实际峰值 4）。
2. **派发即登记台账**：派发子任务瞬间更新下方实时台账；同通道前序完成后由主任务复位环境再派发下一任务。
3. **每 5 分钟巡检播报**：主任务启动 5 分钟周期巡检，核查在跑子任务状态、输出与日志，并**直接在主任务对话中播报台账进度**（严禁派完即结束回合，严禁无超时死等）。
4. **第 25 分钟预警交接**：单子任务运行满 25 分钟未完成，主任务立即发出预警指令，要求 `devin` 停止启动新测试类/新用例，将「已完成验证清单 + 真实命令与通过/失败输出 + 剩余未完成项与卡点」落盘回报。
5. **第 30 分钟硬熔断（停止与再拆分）**：运行满 30 分钟强制停止子任务；主任务读取其已完成清单，**只对未完成部分再拆细派发，绝不重复执行已完成项**（同时由主任务复位对应测试库后再启动增量任务）。

### 主任务验收实时台账（启动执行时维护）

| 编号 | 波次 / 通道 | 智能体 | 难度分 | 派发时间 | 状态 | 最近巡检时间与摘要 | 已完成工作（熔断交接用） |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `A01` | W1 | `devin` | 2 | 22:13 | Pass | 22:15 静态审计完成：5 项清单全 Pass，3 项 P2 观察 | 报告 `A01-report.md` |
| `A02` | W1 | `devin` | 2 | 22:13 | Pass | 22:14 前端 13 文件 / 57 用例、typecheck/build 全绿；1 项 P2（`http.ts` 旧键清理） | 报告 `A02-report.md` |
| `A03` | W1 | `devin` | 2 | 22:13 | Pass | 22:15 `make verify-backend` 退出码 0：20 类 / 98 用例；3 项 P2 观察 | 报告 `A03-report.md` |
| `A04` | W1 | `devin` | 1 | 22:13 | Pass | 22:14 97 表幂等生成无 diff；遗留文档漂移 P2 清单 | 报告 `A04-report.md` |
| `A05` | W2 / A | `devin` | 3 | 22:17 | Pass | 22:18 8 类 49/49 通过（真实 MySQL 8.0 + Redis 7） | 报告 `A05-report.md` |
| `A06` | W2 / A | `devin` | 3 | 22:18 | Fail | 22:20 8 类 32 用例：1 Error；P1 DEF-02 `AnalyticsSummaryService.java:229` | 报告 `A06-report.md` |
| `A07` | W2 / A | `devin` | 3 | 22:20 | Fail | 22:25 8 类 49 用例：4 Errors（DEF-02 同根因） | 报告 `A07-report.md` |
| `A08` | W2 / A | `devin` | 3 | 22:24 | Fail | 22:34 6 类 20 用例：1 Failure；P0 DEF-01 `PayableMapper.reduceUnpaid` 提前 CLOSED；另报 P1 DEF-03 | 报告 `A08-report.md` |
| `A09` | W2 / B | `devin` | 3 | 22:17 | Pass | 22:21 5 组运行时探针全通过；P2 DEF-09 `resource_metadata` 相对路径 | 报告 `A09-report.md` |
| `A10` | W2 / B | `devin` | 3 | 22:21 | Fail | 22:36 E2E 4 failed / 1 passed；P1 DEF-04 与 P2 DEF-05/06 测试漂移 | 报告 `A10-report.md` |
| `A11` | W2 / B | `devin` | 3 | 22:37 | Fail | 22:39 E2E 10/12 通过、2 失败（DEF-05 定位器/默认值漂移），无功能缺陷 | 报告 `A11-report.md` |
| `A12` | W3 | `devin` | 2 | 22:39 | Pass | 22:41 汇总完成：**打回修复**（P0×1、P1×3、P2×8）；已回复 Draft PR 评论依据 | 报告 `A12-report.md` |

## 验收通过标准与缺陷分级

- **P0（阻断）**：架构红线破坏、鉴权/租户隔离/越权漏洞、核心集成测试或 E2E 失败且稳定复现、Redis/ShedLock 未真实生效。
- **P1（高优修复）**：非核心模块集成测试/E2E 回归失败、错误码或前端交互异常、配置/环境变量兼容缺失。
- **P2（非阻断建议）**：遗留旧文档（如 `README-DEMO.md`）措辞漂移、日志告警优化等。

## 结果（验收完成后填写）

- 验收结论：**打回修复（存在 P0 / P1）**。A01~A11 全部完成（6 Pass / 5 Fail）；Issue #50 六项标准化改造本身（Sa-Token + Redis、Redisson 单连接池、ShedLock JDBC、前端 axios 双实例与 SSE 边界、MCP SDK 传递管理、去 H2 与 97 表 Schema）已通过静态、单测、运行时探针与大部分集成测试验证，但 1 个 P0、3 个 P1 未关闭。所有验收子任务统一由 Devin（`devin`）执行。
- 汇总报告路径：`/tmp/issue50-acceptance/A12-report.md`（分项证据 `A01-report.md` ~ `A11-report.md` 与原始日志同目录；验收结果已同步至 Draft PR #51 评论）。
- 遗留问题与跟踪：
  - **P0 DEF-01**：`backend/erp-finance/src/main/java/com/ld/cardealer/finance/infrastructure/PayableMapper.java:25-37`（`reduceUnpaid`）在 MySQL 单表 UPDATE 从左到右求值下把部分退货后的应付提前置 `CLOSED`，同一采购单第二次退货返回 409（A08 稳定复现，`AftersalesPurchaseIntegrationTest.centralPurchaseReturnFromInitiatingStoreUpdatesTargetStoreStock`；存量代码 `b535c76`，切真实 MySQL 8.0 后暴露）。
  - **P1 DEF-02**：`backend/erp-analytics/src/main/java/com/ld/cardealer/analytics/application/summary/AnalyticsSummaryService.java:229` 将 `LocalDateTime` 强转 `Timestamp`，`POST /api/analytics/recalc` 返回 500 且每日定时刷新失败（A06 + A07 共 5 Errors 同根因；存量代码 `b62e023`）。
  - **P1 DEF-03**：`PayableMapper.applyPayment`（L11-23）同源求值问题，累计付款达应付 50% 及以上可能提前置 `PAID`（静态确认，现有用例未触发）。
  - **P1 DEF-04**：`e2e/tests/main-flow.spec.ts` 旧内联入库表单定位器漂移，核心主流程 E2E 未取得通过证据（测试资产漂移，非产品缺陷；`4f6c64e` 等 UI 改造早于 Issue #50）。
  - **P2 DEF-05~DEF-12**：6 项 E2E 测试漂移（assistant/theme/aftersales/crm/platform 状态码）、遗留文档 H2/98 表/`plt_platform_session`/Bearer JWT 漂移、ADR-018 集成测试数 35→34 与验收计划 E2E 计数（本归档已同步为 8/12）、`/mcp` `resource_metadata` 相对路径、kit `InMemory*` 缺 fail-fast、`http.ts` 旧 `demo-refresh-token` 清理、Surefire `excludedGroups` 仅在 `erp-bootstrap` 配置。
  - **未覆盖声明**：按大范围不要求全覆盖策略未执行 4 个后端补充集成类（`AftersalesDocumentQueryIntegrationTest`、`CrmCareAndAppointmentIntegrationTest`、`DemoDesignAlignmentIntegrationTest`、`InspectionConvergenceIntegrationTest`）与 4 个 E2E spec（`approval-parts-ops.spec.ts`、`parts-procurement.spec.ts`、`tenant-branding.spec.ts`、`scripted-demo.spec.ts`）；未运行 `make verify-integration` / `make verify-e2e` / `make demo-verify`；A09 未实际等待 2 小时活跃超时边界。
  - **后续建议**：按 DEF-01/DEF-03 → DEF-02 → DEF-04/DEF-05/DEF-06 → P2 优先级修复后，定向复跑 A06/A07/A08/A10/A11 再评估合并 PR #51（A12 建议保持打回修复；若负责人接受带存量缺陷合并，须在 PR #51 明确记录 DEF-01~DEF-04 与未覆盖范围）。
