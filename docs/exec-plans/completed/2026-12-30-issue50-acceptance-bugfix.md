# Issue #50 验收缺陷修复实现计划（A12 打回缺陷 `DEF-01` ~ `DEF-12`）

- 状态：Completed（2026-12-30）
- 负责人：主任务协调器
- 创建日期：2026-12-30
- 关联 Issue：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50)
- 关联 Draft PR：[PR #51](https://github.com/seraphcxl8521/ld-car-dealership-erp/pull/51)（复用已有 Draft PR #51 更新修复提交）
- 关联验收报告：[2026-12-30-auth-redis-shedlock-http-acceptance.md](../completed/2026-12-30-auth-redis-shedlock-http-acceptance.md)（验收结论：打回修复，P0 × 1、P1 × 3、P2 × 8）
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`
- 主分支：`seraphcxl8521/auth-redis-scheduler-http`（基线提交 `2be704c`）
- 子任务 Spec 目录：`docs/exec-plans/completed/2026-12-30-issue50-acceptance-bugfix-specs/`

## 目标与修复范围

一次性收口 Issue #50 独立集成验收（A12 报告）暴露的全部 12 项缺陷（P0 × 1、P1 × 3、P2 × 8），并通过基础范围定向回归验证：

1. **P0 `DEF-01` + P1 `DEF-03`**：修复 `PayableMapper.reduceUnpaid` 与 `applyPayment` 在 MySQL 8.0 单表 `UPDATE` 从左到右求值下误读已更新金额列的问题，并补齐 50% 部分付款保持 `PARTIAL_PAID` 的回归测试；
2. **P1 `DEF-02`**：修复 `AnalyticsSummaryService.java:229` 将 `LocalDateTime` 强转 `Timestamp` 导致的 `/api/analytics/recalc` 500 与定时汇总失败；
3. **P1 `DEF-04` + P2 `DEF-05`/`DEF-06`**：同步 6 个 E2E spec（`main-flow`、`platform-flow`、`assistant`、`theme-responsive`、`aftersales-flow`、`crm-flow`）的抽屉化定位器、默认渠道与撤销代登 401 断言；
4. **P2 `DEF-09`/`DEF-10`/`DEF-11`/`DEF-12`**：补齐 `/mcp` 绝对 `resource-metadata-url`、AI `RedissonClient` 缺失 fail-fast、删除前端 `demo-refresh-token` 残留清理语句、将 Surefire `excludedGroups` 上提至父 POM `pluginManagement`；
5. **P2 `DEF-07`/`DEF-08`**：同步遗留文档中的 H2 / 98 表 / `plt_platform_session` / Bearer JWT 旧描述及 ADR-018 集成测试计数（35→34）。

## 并行性分析与工作树策略

- **并行可行性**：可拆分为 **2 个波次、7 个子任务**，运行并发上限 **5 个**：
  - **Wave 1（6 个完全文件互斥的可并行修复任务，调度并发上限 5）**：首批并行派发 `F01`~`F05`（5 并发），任一槽位释放即补位派发 `F06`（始终保持运行并发 ≤ 5）；
  - **Wave 2（串行合流基础验证）**：Wave 1 全部合并回主分支并清理子工作树后，执行 `F07`。
- **工作树策略**：
  - **`F01` ~ `F06`**：每个子任务开**独立子工作树**（分支 `feat/issue50-F01` ~ `feat/issue50-F06`，基于 `2be704c`），避免 Git 工作区、Maven 编译与 E2E/文档修改互相冲突；每项完成后由主任务复核并合并回 `seraphcxl8521/auth-redis-scheduler-http`，清理子工作树；
  - **`F07`**：**不开新工作树**，直接在主工作树执行合流后的基础范围回归验证。
- **超 10 分钟 / 初评 4 分二次拆分记录**：
  - 原「后端代码与配置缺陷修复（`DEF-01`/`02`/`03`/`09`/`10`/`12`，初评 4 分 / 15 分钟）」→ 拆为 `F01`（5m/3 分）+ `F02`（4m/2 分）+ `F03`（6m/3 分）；
  - 原「E2E 6 处漂移修复（`DEF-04`/`05`/`06`，初评 3 分 / 12 分钟）」→ 拆为 `F04`（6m/3 分）+ `F05`（6m/2 分）。

## 智能体委派映射与子任务总表

> 委派规则：**4 分 → `antigravity`**｜**3 分 → `claude`**｜**2 / 1 分 → `pi`**

| 编号 | 波次 | 子任务名称（覆盖缺陷） | 预估时长 | 难度分 | 委派智能体 | 独立工作树 / 分支 | 前置依赖 | Spec 链接 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `F01` | W1 并行 | 修复 `PayableMapper` MySQL UPDATE 求值缺陷并补测（`DEF-01` P0、`DEF-03` P1） | 5 分钟 | 3 | `claude` | 是 / `feat/issue50-F01` | 无 | [F01](2026-12-30-issue50-acceptance-bugfix-specs/F01-payable-mapper-mysql-update-fix.md) |
| `F02` | W1 并行 | 修复 `AnalyticsSummaryService` 时间强转异常（`DEF-02` P1） | 4 分钟 | 2 | `pi` | 是 / `feat/issue50-F02` | 无 | [F02](2026-12-30-issue50-acceptance-bugfix-specs/F02-analytics-summary-datetime-fix.md) |
| `F03` | W1 并行 | MCP 绝对 URL、AI fail-fast 与父 POM Surefire 统一配置（`DEF-09`/`10`/`12` P2） | 6 分钟 | 3 | `claude` | 是 / `feat/issue50-F03` | 无 | [F03](2026-12-30-issue50-acceptance-bugfix-specs/F03-mcp-url-ai-failfast-surefire-pom.md) |
| `F04` | W1 并行 | 清理前端旧键与修复核心/平台/助手/主题 E2E（`DEF-04` P1、`DEF-05` 前 2 项、`DEF-06`/`11` P2） | 6 分钟 | 3 | `claude` | 是 / `feat/issue50-F04` | 无 | [F04](2026-12-30-issue50-acceptance-bugfix-specs/F04-frontend-cleanup-and-core-e2e-fix.md) |
| `F05` | W1 并行 | 修复售后与 CRM E2E 抽屉定位器与渠道断言（`DEF-05` 后 2 项 P2） | 6 分钟 | 2 | `pi` | 是 / `feat/issue50-F05` | 无 | [F05](2026-12-30-issue50-acceptance-bugfix-specs/F05-aftersales-and-crm-e2e-fix.md) |
| `F06` | W1 补位 | 遗留文档 H2 / 98 表 / `plt_platform_session` 与 ADR-018 计数同步（`DEF-07`/`08` P2） | 6 分钟 | 1 | `pi` | 是 / `feat/issue50-F06` | 空出并发槽即派 | [F06](2026-12-30-issue50-acceptance-bugfix-specs/F06-legacy-docs-and-count-sync.md) |
| `F07` | W2 串行 | 合流基础范围回归验证与验收证据更新 | 8 分钟 | 3 | `claude` | 否 / 主工作树 | `F01`~`F06` 合并 | [F07](2026-12-30-issue50-acceptance-bugfix-specs/F07-merge-verification-basic-scope.md) |

## 调度、台账、5 分钟巡检与 25/30 分钟熔断治理规则

1. **并发上限**：同时运行的子任务数不超过 **5 个**（Wave 1 先跑 `F01`~`F05`，任一完成立即补位 `F06`）。
2. **派发即登记台账**：派发子任务瞬间更新下方实时台账；Wave 1 全部合并后进入 Wave 2 `F07`。
3. **每 5 分钟巡检播报**：主任务每 5 分钟巡检所有在跑子任务的工作树状态、日志与汇报，并**直接在主任务对话中播报台账进度**（严禁派完即结束回合，严禁无超时死等）。
4. **第 25 分钟预警交接**：任意子任务满 25 分钟未完成，主任务立即发出预警指令，要求智能体停止新增改动，将「已完成清单 + 已改动文件 + 剩余未完成点与卡点」落盘回报。
5. **第 30 分钟硬熔断（停止）**：满 30 分钟强制停止子任务并保留分支现场；主任务读取已完成记录（**后续绝不重复执行已完成部分**）：
   - 剩余工作可拆细 → 拆为更小增量任务派发；
   - 无法再拆细 → **难度分 +1 升级智能体**（`pi` → `claude` → `antigravity`）基于该分支断点续跑。

### 主任务实时台账（启动执行时维护）

| 编号 | 波次 | 智能体 | 难度分 | 工作树 / 分支 | 派发时间 | 状态 | 最近巡检时间与摘要 | 已完成工作（熔断交接用） |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `F01` | W1 | `devin` | 3 | `feat/issue50-F01` | 2026-12-30 22:53 | Done（`ctx_6ac551d70de8`，已合并） | 2026-12-30 22:56 worker_done：修复 `PayableMapper` 两处 UPDATE 求值，新增 50% 付款回归用例 | `PayableMapper.java`、`PayableAndInvoiceRegistrationIntegrationTest.java` |
| `F02` | W1 | `devin` | 2 | `feat/issue50-F02` | 2026-12-30 22:53 | Done（`ctx_ee8de60535fd`，已合并） | 2026-12-30 22:59 worker_done：`AnalyticsSummaryService` 改用 `supportDateTime`，新增 4 个单测，`mvn -q -pl erp-analytics test` 通过 | `AnalyticsSummaryService.java`、`AnalyticsSummaryServiceTest.java`、`erp-analytics/pom.xml` |
| `F03` | W1 | `devin` | 3 | `feat/issue50-F03` | 2026-12-30 22:53 | Done（`ctx_1c3abaa45118`，已合并） | 2026-12-30 23:05 worker_done：补齐 MCP 绝对 `resource-metadata-url`、AI `RedissonClient` fail-fast、父 POM Surefire 统一配置；`mvn -q test` 通过且 `new InMemory` 主代码扫描为空 | `application.yml`、`AgentOAuthIntegrationTest.java`、`ErpAiRateLimiter.java`、`AssistantConfig.java`、`ErpEphemeralStateStore.java`、`backend/pom.xml`、`erp-bootstrap/pom.xml` 及对应单测 |
| `F04` | W1 | `devin` | 3 | `feat/issue50-F04` | 2026-12-30 22:53 | Done（`ctx_8df25a59f80a`，已合并） | 2026-12-30 23:01 worker_done：删除 `demo-refresh-token` 残留，修复 4 个 E2E spec 抽屉/文案/401 断言；frontend 57 tests + typecheck 通过 | `http.ts`、`main-flow/platform-flow/assistant/theme-responsive.spec.ts` |
| `F05` | W1 | `devin` | 2 | `feat/issue50-F05` | 2026-12-30 22:53 | Done（`ctx_29638e2cad8d`，已合并） | 2026-12-30 23:00 worker_done：售后/CRM E2E 改为抽屉化定位与渠道占位符断言，tsc 校验通过 | `aftersales-flow.spec.ts`、`crm-flow.spec.ts` |
| `F06` | W1 | `devin` | 1 | `feat/issue50-F06` | 2026-12-30 22:56 | Done（`ctx_d1dc3cafca0a`，已合并） | 2026-12-30 23:02 worker_done：同步 15 个遗留文档/报告文件口径与 ADR-018 计数 35→34；rg 校验剩余命中均为历史/废弃说明 | `README.md`、`README-DEMO.md`、`docs/*` 等 15 个文件 |
| `F07` | W2 | `devin` | 3 | 主工作树 | 2026-12-30 23:07 | Done（`ctx_89476750319f`） | 2026-12-30 23:12 worker_done：全部定向回归通过，补 `@Autowired` 修复合流启动回归，更新 `QUALITY_SCORE.md` 与本计划结果 | `ErpEphemeralStateStore.java`、`docs/QUALITY_SCORE.md`、本计划 |

## 验证（基础范围）

- `make verify-backend`：纯单测与静态架构/配置/POM 门禁全绿；
- `make verify-frontend` + `cd frontend-admin && pnpm test`：Vitest + typecheck + build 全绿；
- 真实 Docker MySQL 8.0（`erp_test`）+ Redis 7（DB 1）定向复跑受影响的 **6 个后端集成测试类**：`AftersalesPurchaseIntegrationTest`、`PayableAndInvoiceRegistrationIntegrationTest`、`AuditTrailIntegrationTest`、`Phase3BDataAnalyticsIntegrationTest`、`Phase3B2AftersalesCrmAnalyticsIntegrationTest`、`AgentOAuthIntegrationTest`；
- 真实 Demo 栈（`erp_demo` + Redis DB 0 + `:8080/:5173`）复跑修复的 **6 个 E2E spec**：`main-flow.spec.ts`、`platform-flow.spec.ts`、`assistant.spec.ts`、`theme-responsive.spec.ts`、`aftersales-flow.spec.ts`、`crm-flow.spec.ts`。

## 结果（完成后填写）

- 实际结果：F01~F06 已合流到主工作树，F07 完成基础范围回归验证且全部通过；验证过程中发现并修复合流引入的 1 处启动回归（`ErpEphemeralStateStore` 在 F03 增加测试用 delegate 构造器后形成多构造器且未标注注入点，Spring 报 `No default constructor found`，导致集成测试上下文加载失败；为 `ObjectProvider<RedissonClient>` 构造器补 `@Autowired` 后恢复）。6 个受影响 E2E spec 无需追加修改即全绿。
- 验证证据（均为 2026-12-30 本轮真实执行，工作树基于 `eb1ed47` + 本次修复/文档改动）：
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend` -> exit 0（知识包构建 + 非 integration 单测/静态门禁；22 个测试类 / 106 项，0 failures / 0 errors / 0 skipped）。
  - `cd frontend-admin && pnpm test` -> exit 0（13 test files / 57 tests passed）；`JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend` -> exit 0（`vue-tsc --noEmit` + `vite build`）。
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='AftersalesPurchaseIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,AuditTrailIntegrationTest,Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,AgentOAuthIntegrationTest'` -> exit 0，真实 Docker MySQL 8.0（`erp_test`）+ Redis 7（DB 1）上 6 类 35/35 通过（AftersalesPurchase 5、PayableAndInvoiceRegistration 3、AuditTrail 5、Phase3BDataAnalytics 10、Phase3B2AftersalesCrmAnalytics 5、AgentOAuth 7）。
  - `cd e2e && pnpm exec playwright test tests/main-flow.spec.ts tests/platform-flow.spec.ts tests/assistant.spec.ts tests/theme-responsive.spec.ts tests/aftersales-flow.spec.ts tests/crm-flow.spec.ts` -> exit 0，默认 `playwright.config.ts` 自动复位 `erp_demo` + Redis DB 0、重建最新 JAR 并启动 `:8080/:5173`，6 个 spec 共 9 passed (36.0s)；运行结束后 `:8080/:5173` 无残留监听进程。
  - 详细记录已写入 `docs/QUALITY_SCORE.md` 验证记录首条与「当前基线」自动化测试行。
- 遗留问题：其余历史业务集成测试类与全量 Playwright E2E 未在本轮运行（本轮为受影响的 6 个集成类 + 6 个 E2E spec 定向回归）；Docker 镜像构建、外部 LLM 在线链路与生产环境备份恢复演练未运行。另发现范围外同源缺陷：`backend/erp-finance/src/main/java/com/ld/cardealer/finance/infrastructure/ReceivableMapper.java` 的 `applyPayment`（L12-23）同样先更新 `received_cents` 再在 `CASE` 中重复加 `#{amountCents}`，可导致累计收款 50% 即提前置 `PAID`；本轮未改动，已登记 `docs/exec-plans/tech-debt-tracker.md` 的 `TD-020`。
