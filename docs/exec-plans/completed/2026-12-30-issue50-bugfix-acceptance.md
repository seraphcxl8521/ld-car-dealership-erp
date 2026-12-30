# Issue #50 验收缺陷修复独立集成验收计划（F01~F07 / DEF-01~DEF-12）

- 状态：Completed（2026-12-30，验收结论：通过 Pass）
- 负责人：主任务协调器（环境协调、汇总与 PR 更新） + `devin`（独立验收执行）
- 创建日期：2026-12-30
- 关联 Issue：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50)
- 关联 Draft PR：[PR #51](https://github.com/seraphcxl8521/ld-car-dealership-erp/pull/51)
- 关联缺陷修复计划：[2026-12-30-issue50-acceptance-bugfix.md](../completed/2026-12-30-issue50-acceptance-bugfix.md)（已完成）
- 关联前置验收报告：[2026-12-30-auth-redis-shedlock-http-acceptance.md](../completed/2026-12-30-auth-redis-shedlock-http-acceptance.md)（打回修复，DEF-01~DEF-12）
- 主工作树：`/Volumes/Data_Mac/Workspace/orca/workspaces/ld-car-dealership-erp/auth-redis-scheduler-http`
- 主分支：`seraphcxl8521/auth-redis-scheduler-http`（验收基线提交 `984a344`）
- 子任务 Spec 目录：`docs/exec-plans/completed/2026-12-30-issue50-bugfix-acceptance-specs/`

## 目标与独立验收范围

对 F01~F07 修复后的提交做独立复核，不直接采信修复阶段 F07 的自测结论，覆盖：

1. **静态与文档独立复核（V01）**：逐项核对 `DEF-01`~`DEF-12` 的源码改动、测试断言、遗留文档口径、ADR-018 计数 34、归档计划与 `QUALITY_SCORE.md` / `AGENTS.md` / `tech-debt-tracker.md`；
2. **纯单测与前端检查（V02）**：独立复跑 `make verify-backend`、`pnpm test`、`make verify-frontend`，并确认静态扫描（主代码无 `new InMemory*`、前端无 `demo-refresh-token`、父 POM Surefire 统一配置）；
3. **真实 MySQL 8.0 + Redis 7 集成回归（V03）**：独立复跑受影响的 6 个集成测试类：`AftersalesPurchaseIntegrationTest`、`PayableAndInvoiceRegistrationIntegrationTest`、`AuditTrailIntegrationTest`、`Phase3BDataAnalyticsIntegrationTest`、`Phase3B2AftersalesCrmAnalyticsIntegrationTest`、`AgentOAuthIntegrationTest`；
4. **真实 Demo 栈 E2E 回归（V04）**：独立复跑受影响的 6 个 Playwright spec：`main-flow.spec.ts`、`platform-flow.spec.ts`、`assistant.spec.ts`、`theme-responsive.spec.ts`、`aftersales-flow.spec.ts`、`crm-flow.spec.ts`；
5. **验收结论与文档更新（V05）**：汇总 V01~V04 证据，给出 Pass/Fail 结论，更新验收计划结果与 `docs/QUALITY_SCORE.md` 独立验收记录；不在验收任务中修改业务源码。

## 并行性与工作树策略

- **Wave 1（并发 3）**：
  - `V01`：独立子工作树 `issue50-bugfix-accept-v01` / 分支 `accept/issue50-bugfix-v01`（只读复核，基于基线提交）；
  - `V02`：主工作树（使用已有真实 `node_modules`，运行后端纯单测与前端测试/构建）；
  - `V03`：独立子工作树 `issue50-bugfix-accept-v03` / 分支 `accept/issue50-bugfix-v03`（真实 MySQL/Redis 定向集成，避免与 V02 共享 Maven `target`）。
- **Wave 2（串行）**：
  - `V04`：主工作树（V02 结束后启动，真实 Demo 栈 E2E，默认 `playwright.config.ts` 自行复位 `erp_demo`/Redis DB 0 并启停 `:8080/:5173`）；
  - `V05`：主工作树（V01~V04 全部结束后启动，汇总并更新验收文档）。
- **委派规则**：全部子任务统一使用 `devin` 智能体；验收阶段只取证、定级与更新验收文档，不修改业务代码、不提交、不推送。

## 调度、台账与 5 分钟巡检规则

1. 同时运行子任务不超过 3 个；派发即更新台账；
2. 每 5 分钟巡检在跑工作树状态、日志与汇报并播报台账；
3. 子任务满 25 分钟未完成发预警，满 30 分钟停止并按已完成记录拆细/升级续跑；
4. V05 汇总结论后由主任务复核、归档验收计划、提交文档、推送分支并评论 Draft PR #51。

### 主任务实时台账

| 编号 | 波次 | 智能体 | 工作树 / 分支 | 派发时间 | 状态 | 最近巡检与摘要 | 验收结论 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `V01` | W1 | `devin` | `issue50-bugfix-accept-v01` / `accept/issue50-bugfix-v01` | 2026-12-30 23:10 | Done（`ctx_c21fc6bbdb32`，报告 `/tmp/issue50-bugfix-acceptance/V01-report.md`） | 2026-12-30 23:13 worker_done：DEF-01~DEF-12 9 项核对全部 Pass；发现 3 处 P3 文档不一致交 V05 同步（V05 已修正 QUALITY_SCORE.md 3 处并补充测试 application.yml 遮蔽注释，另 3 项观察/范围外债务见遗留问题） | Pass（P3 文档项已由 V05 修正） |
| `V02` | W1 | `devin` | 主工作树 | 2026-12-30 23:10 | Done（`ctx_c14c56f5af0a`） | 2026-12-30 23:11 worker_done：verify-backend 0（22 类/106 项）、pnpm test 13/57、verify-frontend 0，静态扫描通过 | Pass |
| `V03` | W1 | `devin` | `issue50-bugfix-accept-v03` / `accept/issue50-bugfix-v03` | 2026-12-30 23:10 | Done（`ctx_d6842f7b141d`） | 2026-12-30 23:12 worker_done：真实 MySQL 8.0 + Redis 7 6 类 35/35 通过，0 失败/错误/跳过；首次因 compose 项目名冲突未进测试，指定 COMPOSE_PROJECT_NAME 复用共享容器后通过 | Pass |
| `V04` | W2 | `devin` | 主工作树 | 2026-12-30 23:11 | Done（`ctx_6119ee269c5d`） | 2026-12-30 23:12 worker_done：真实 Demo 栈 6 spec 9 passed / 0 failed / 0 skipped，35.4s，运行后无残留进程 | Pass |
| `V05` | W2 | `devin` | 主工作树 | 2026-12-30 23:13 | Done（`ctx_3b81e12320cc`，报告 `/tmp/issue50-bugfix-acceptance/V05-report.md`） | 2026-12-30 23:17 汇总 V01~V04 证据，更新本计划验收结果、修正 `docs/QUALITY_SCORE.md` 3 处 P3 并补充测试 `application.yml` 遮蔽注释、新增独立验收复核记录，生成 `V05-report.md` 与 `pr-comment.md` | Pass |

## 验收结果

- 验收结论：**通过（Pass）**。V01~V04 全部 Pass，无 Fail 项，未发现阻塞缺陷；`DEF-01`~`DEF-12` 修复在源码/测试/文档层面独立复核通过，受影响的 6 个集成测试类与 6 个 E2E spec 已在真实 Docker MySQL 8.0 + Redis 7 与真实 Demo 栈上独立复跑全绿（`9d3e345` 相对验收基线 `984a344` 仅多 1 个仅含验收计划/Spec 的 docs 提交，业务源码完全一致）。V01 发现的 3 处 P3 文档不一致与测试 `application.yml` 遮蔽注释已由 V05 修正（仅文档与测试配置注释，未改业务代码）；范围外同源债务 `TD-020` 与其余观察项不阻塞本次验收，详见「遗留问题」。
- 分项证据：

| 项 | 方式 / 命令 | 退出码 | counts / 关键结果 | 报告与日志 | 结论 |
| --- | --- | --- | --- | --- | --- |
| `V01` 静态与文档独立复核 | 只读核对 `git diff 53e5750..984a344`、`git show`、`rg` 与源码逐项比对（工作树 `issue50-bugfix-accept-v01`，HEAD `9d3e345`；未运行 Maven/Docker/E2E） | — | 9 个核对项全 Pass：DEF-01/03 `PayableMapper` SET 顺序与 50% 回归用例、DEF-02 `supportDateTime` + 4 单测、DEF-04/05/06 6 个 spec 对齐页面源码、DEF-07/08 遗留文档与 ADR-018 计数 34（实测 `rg -l '@Tag("integration")'` = 34）、DEF-09 绝对 `resource-metadata-url` + 断言、DEF-10 主代码无 `InMemory` + fail-fast + `@Autowired`、DEF-11 `demo-refresh-token` 清除、DEF-12 父 POM `excludedGroups` 统一、归档与 AGENTS/QUALITY_SCORE/tech-debt 一致性；0 Fail | `/tmp/issue50-bugfix-acceptance/V01-report.md` | Pass（附 P3） |
| `V02` 后端纯单测/静态门禁 | `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend` | 0 | 知识包构建（chunks=277 helpDocs=16 specDocs=12 routes=33 glossary=62 unsupported=39 guards=164，manifest.sha256=`913c9015…`）+ 非 integration 单测/静态门禁；Surefire XML 聚合 22 suites / 106 tests，0 failures / 0 errors / 0 skipped | `/tmp/issue50-bugfix-acceptance/V02-verify-backend.log`（`.exit`=0） | Pass |
| `V02` 前端单测 | `cd frontend-admin && pnpm test` | 0 | Vitest 5.1.2：13 test files / 57 tests passed（1.51s） | `/tmp/issue50-bugfix-acceptance/V02-frontend-test.log`（`.exit`=0） | Pass |
| `V02` 前端类型检查 + 构建 | `JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend` | 0 | `vue-tsc --noEmit` 无类型错误；`vite build` 2431 modules transformed，built in 479ms | `/tmp/issue50-bugfix-acceptance/V02-verify-frontend.log`（`.exit`=0） | Pass |
| `V02` 静态扫描 | `rg -n 'new InMemory' backend --glob '**/src/main/**'`；`rg -n 'demo-refresh-token' frontend-admin/src`；`rg -n 'excludedGroups' backend/pom.xml backend/erp-bootstrap/pom.xml` | 1 / 1 / 0 | 前两项无匹配（必须为空，已为空）；`excludedGroups` 仅父 POM `backend/pom.xml:47,135` 两处，`erp-bootstrap/pom.xml` 无重复 | `/tmp/issue50-bugfix-acceptance/V02-static-scans.log` | Pass |
| `V03` 真实 MySQL 8.0 + Redis 7 定向集成 | `COMPOSE_PROJECT_NAME=auth-redis-scheduler-http JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='AftersalesPurchaseIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,AuditTrailIntegrationTest,Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,AgentOAuthIntegrationTest'` | 0 | MySQL 8.0.46（`erp_test`，Flyway 1 条迁移）+ Redis 7.4.12（DB 1）：6 类 35/35 通过（AftersalesPurchase 5、PayableAndInvoiceRegistration 3、AuditTrail 5、Phase3BDataAnalytics 10、Phase3B2AftersalesCrmAnalytics 5、AgentOAuth 7），0 failures / 0 errors / 0 skipped；共享容器未重建未停止，`erp_demo` 与 Redis DB 0 未触碰 | `/tmp/issue50-bugfix-acceptance/V03-report.md`、`V03-verify-integration.log` | Pass |
| `V04` 真实 Demo 栈 E2E | `cd e2e && pnpm exec playwright test tests/main-flow.spec.ts tests/platform-flow.spec.ts tests/assistant.spec.ts tests/theme-responsive.spec.ts tests/aftersales-flow.spec.ts tests/crm-flow.spec.ts` | 0 | 默认 `playwright.config.ts` 自动复位 `erp_demo` + Redis DB 0 并启动 `:8080/:5173`；6 spec 共 9 passed / 0 failed / 0 skipped（35.4s；main-flow 1、platform-flow 1、assistant 1、theme-responsive 2、aftersales-flow 1、crm-flow 3）；运行后无残留监听/进程 | `/tmp/issue50-bugfix-acceptance/V04-report.md`、`V04-playwright.log`（`.exit`=0） | Pass |
| `V05` 结论汇总与文档更新 | 读取 V01~V04 报告、`git log --oneline -8`、`docs/QUALITY_SCORE.md` 交叉核对；更新本计划、`docs/QUALITY_SCORE.md` 与测试 `application.yml` 注释，生成报告与 PR 评论草稿（未运行新测试） | — | 本计划台账与验收结果、`docs/QUALITY_SCORE.md` 修正 3 处 P3 并新增独立验收复核记录、测试 `application.yml` 补充遮蔽注释；`/tmp/issue50-bugfix-acceptance/V05-report.md`、`pr-comment.md` | 本文件、`docs/QUALITY_SCORE.md`、`backend/erp-bootstrap/src/test/resources/application.yml`、`/tmp/issue50-bugfix-acceptance/V05-report.md` | Pass |

- 遗留问题：
  1. **范围外同源缺陷 `TD-020`**：`backend/erp-finance/src/main/java/com/ld/cardealer/finance/infrastructure/ReceivableMapper.java:12-23` 的 `applyPayment` 先更新 `received_cents` 再在 `CASE` 中重复累加 `#{amountCents}`，累计收款达 50% 即可能提前置 `PAID` 并写 `paid_at`；已登记 `docs/exec-plans/tech-debt-tracker.md` 的 `TD-020`（Open），本轮未修复，合并前需明确是否接受该存量缺陷或另开修复。
  2. **P3 回归覆盖**：`PayableMapper.reduceUnpaid` 未新增专属 50% 回归用例（新增的 `halfPaymentKeepsPayablePartialPaid` 仅覆盖 `applyPayment`），其回归依赖既有 `AftersalesPurchaseIntegrationTest`。
  3. **未运行范围（结论边界）**：34 个 `@Tag("integration")` 测试类中除本轮 6 个外的其余 28 个（含 V02 观察到的 4 个在上一轮 Surefire 报告缺失的类：`AftersalesDocumentQueryIntegrationTest`、`CrmCareAndAppointmentIntegrationTest`、`DemoDesignAlignmentIntegrationTest`、`InspectionConvergenceIntegrationTest`）与其余 Playwright spec 未在本轮独立复跑；Docker 镜像构建、外部 LLM 在线链路、Redis 真实实例压测与生产环境备份恢复演练未运行。本结论仅覆盖 Issue #50 缺陷修复受影响范围的基础验收，不等于全量回归通过。
  4. **验收环境备注**：V03 首次按原命令执行 exit 2（`docker compose` 以工作树目录推导项目名 `issue50-bugfix-accept-v03`，与共享容器固定 `container_name` 冲突，未进入测试；已清理误建的空网络/空卷）；核对共享容器 `com.docker.compose.config-hash` 与本工作树一致后，以 `COMPOSE_PROJECT_NAME=auth-redis-scheduler-http` 复用共享容器通过。属验收环境配置问题、非产品缺陷，建议后续在 `Makefile` 或文档中注明。
  5. **已由 V04 消除的 V01 观察**：V01 因工作树未安装 `node_modules` 未能独立复核 E2E 静态定位器（Element Plus `el-select` 占位符渲染等），该局限已由 V04 在真实 Demo 栈实际运行 6 spec 9 passed 覆盖。
  6. **已由 V05 修正的 V01 P3 项（仅文档与测试配置注释，未改业务代码）**：`docs/QUALITY_SCORE.md:17`（文档完整性行改为 H2 旧描述已按 DEF-07 / DEF-08 同步）、`:47`（原 V01 报告记作 `:34`，新增验证记录后行号下移；F07 记录 Commit 行改为 `ed57d79` + `984a344`）、`:4`（状态摘要区分全量 E2E 未跑与 6 个定向 spec 9 passed）、`backend/erp-bootstrap/src/test/resources/application.yml`（`cxl.ai.mcp` 配置块补充注释说明测试 classpath 遮蔽主 `application.yml` 且 `resource-metadata-url` 由 `AgentOAuthIntegrationTest` 的 `@SpringBootTest` properties 覆盖）。
