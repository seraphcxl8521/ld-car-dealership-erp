# Phase 4 阶段归档：人力绩效、审计补齐、帮助助手、侧栏重构、时间模型与统一分页导出

- 状态：Completed
- 负责人：Codex / 主 Agent
- 开始日期：2026-12-21
- 完成日期：2026-12-25
- 关联规格/设计/Issue：
  - [ADR-009 人力组织、外部考勤同步与员工绩效模块](../../design-docs/009-hr-org-attendance-and-performance.md)（Accepted，2026-12-21）
  - [ADR-010 持久层写法与 SQL 边界](../../design-docs/010-persistence-and-sql-boundaries.md)（Accepted，2026-12-22）
  - [ADR-011 ERP 帮助助手与构建期帮助知识包](../../design-docs/011-ai-help-assistant-and-knowledge-bundle.md)（Accepted，2026-12-24）
  - [ADR-012 单据时间模型、存储类型与列表查询规范](../../design-docs/012-document-time-model-and-query-standards.md)（Accepted，2026-12-25）
  - [ADR-013 单据统一分页查询、界面布局与受控 CSV 导出规范](../../design-docs/013-document-query-pagination-and-csv-export.md)（Accepted，2026-12-25）
  - [ADR-014 单槽 Docker 发布与 30 秒停机窗口](../../design-docs/014-single-slot-release-within-30s.md)（Accepted，2026-12-26）
  - [QUALITY_SCORE.md](../../QUALITY_SCORE.md) / [tech-debt-tracker.md](../tech-debt-tracker.md)

## 时间线（2026-12-21 ~ 2026-12-25，PR #24 ~ #39）

| 日期 | PR / 提交 | 里程碑 | 关键改动与验证 |
| --- | --- | --- | --- |
| 2026-12-21 | PR #24 `34ead58` | 金额输入统一为元、按分存储 | 新增 `MoneyInput.vue` 与 `money.ts`，迁移 13 个金额输入；`make verify`、`make verify-e2e` 22 passed、`make demo-verify` 5 passed 已记录 |
| 2026-12-21 | PR #25 `b335f2e` | 全库业务表统一增加预留 `extra_json` | 84 表基线每表补齐可空 `extra_json JSON NULL`；`SchemaInitIntegrationTest` 增加结构、注释与单列约束；后端 25 个测试类 / 99 个测试通过 |
| 2026-12-21 | PR #26 `012ad57` | 新增 `erp-hr`（第 14 个模块）并补齐审计 | 10 张 `hr_*` 表、组织/考勤/绩效页面、`PerformanceMetricProvider` SPI 与 `HR_PERFORMANCE` 审批；后端 26 个测试类 / 105 个测试通过，`HrAttendancePerformanceIntegrationTest` 6/6 |
| 2026-12-21 | PR #27 `ba17036` | 第一波巡检收敛与架构守卫 | 修复售后/库管分析 403、审计 `SELF` 越权与未知枚举、锁车超时清 VIN、改价同步应收、对账 `SUPPLEMENT` 真补单、配件账期守卫、凭证账期过滤、CSV 列头匹配、跨期返利动态毛利、HR 单店锁跳过、`REGION` 聚合与多店兼岗；新增 `ModuleBoundaryArchitectureTest`；后端 27 个测试类 / 116 个测试通过 |
| 2026-12-22 | PR #28 `cb2129c` | MySQL 8.0 保留字兼容 | 考勤月度锁 `year_month` 更名为 `period_month`，API 字段 `yearMonth` 保持不变；真实 MySQL 8.0.46 空库复现后修复，后端 104 个测试通过 |
| 2026-12-22 | `e0d1c47` | 生产 CORS、时区与 Demo 构建开关 | CORS 改由 `erp.cors.allowed-origins` 与 `CORS_ALLOWED_ORIGINS` 配置并启用代理头识别；生产编排补 `TZ=Asia/Shanghai`；`VITE_DEMO_MODE` 默认关闭，仅 Demo 构建预填演示密码 |
| 2026-12-22 | PR #29 `c56e5db` / `d5a4b3e` | ADR-010 落地，业务模块 `JdbcTemplate` 清零 | 分析层 SQL 全部下沉至 `analytics/infrastructure` 并参数化；38 个业务模块存量 `JdbcTemplate` 文件迁移至 MyBatis-Plus Mapper；跨模块读取统一走 `erp-infra` 端口与 Facade；后端 121 个测试通过 |
| 2026-12-23 | PR #30 `246195e` | 持久层迁移后的跨店与分析遗漏修复 | 补齐跨店退货租户上下文、账期校验、分析子查询 `tenant_id`、IAM 角色查询；补充跨店退货、分析租户隔离、CRM 活动与 IAM 角色回归测试；后端 130 个测试通过 |
| 2026-12-24 | PR #31 `6dbcf96` | 新增 `erp-assistant`（第 15 个模块）与知识包 | 新增 2 张 `ai_assistant_*` 表（全库 96 表）、内存 BM25、OpenAI 兼容 SSE 客户端、离线降级、本人/租户隔离、右侧帮助抽屉与 E2E；后端 136 个测试通过，前端 6 个测试文件 / 25 个测试通过 |
| 2026-12-24 | PR #32 `f4df102` | 帮助助手基线文档与 Docker 修复 | 同步帮助助手、部署配置与模块基线文档；修复 Docker 构建缺少后端源码与帮助文档上下文的问题 |
| 2026-12-24 | PR #33 `ff11ff6` | 全模块操作手册与知识库构建门禁 | 补齐 15 篇 `docs/help/` 手册，加入路由/模块/文档覆盖与简体中文优先语言门禁；构建产物 `chunks=234`、`helpDocs=15`、`specDocs=10`、`routes=32` |
| 2026-12-25 | PR #34 `5ba20e1` / `8ea2d89` | 单文件 gzip 知识包与可点击页面链接 | 合并为 `knowledge-bundle.json.gz` + `manifest.json`，保留回答换行与步骤编号，按权限裁剪可点击页面链接；`make verify-backend` 29 个测试类 / 137 个测试通过，前端 7 个文件 / 27 个测试通过，E2E 23 条通过 |
| 2026-12-25 | PR #35 `05d349a` | 按业务域重构侧栏菜单 | `AdminLayout` 改为 2 个顶层入口 + 7 个可折叠业务域分组，`utils/menu.ts` 负责角色过滤与激活路径；`menu.spec.ts` 覆盖 4 类角色；前端 8 个文件 / 37 个测试通过，E2E 23/23 通过（28.1s） |
| 2026-12-25 | PR #36 `9e324d1` | ADR-012 单据时间模型落地 | `V1__init_schema.sql` 96 张表 245 个 `TIMESTAMP` 列全部改为 `DATETIME(3)`，锁定 `Asia/Shanghai`；补齐五大业务域里程碑字段并完成 `appt_time → appointed_at`、`finished_at → completed_at` 命名统一；新增 `DocumentTimeQuery` 与 `DocumentTimeQueryIntegrationTest` |
| 2026-12-25 | PR #37 `1facf7c` | ADR-013 统一分页与受控 CSV 导出落地 | 新增 `PageResult<T>` / `PageRequest` / `CsvExportWriter` / `DocumentExportService` 与前端 `useDocumentQuery`、`DocumentFilterBar`、`DocumentSummaryBar`、`DocumentPagination`；覆盖 CRM/审批/HR/售后/整车销售/财务全部单据台账；默认单次导出上限 10,000 条、公式注入转义、PII 脱敏、审计日志与限流；新增 5 组模块查询集成测试 |
| 2026-12-25 | PR #38 `47c84e4` | 交车记录与绩效考核方案字段映射修复 | 修复交车记录 `order_id` / `customer_name` 等下划线字段对齐，以及 `HrPerformanceView` 中方案与指标项包裹结构 `plan` / `items` 的读取 |
| 2026-12-25 | PR #39 `16e80c0` | 交车与关怀任务操作守卫 | 交车确认页与销售订单详情页在 `DELIVERED` 后隐藏重复交车操作；CRM 关怀任务对 `COMPLETED` / `CLOSED` / `SKIPPED` 状态隐藏「登记结果」入口 |

## 关键方案与非目标

### ADR-009：人力组织、考勤与绩效

- 新增独立模块 `erp-hr`，与 `erp-iam` 按「人事 vs 鉴权」解耦；员工可无 ERP 登录账号独立建档，离职事件通过 `EmployeeResignedEvent` 联动 `erp-iam` 禁用账号与递增 `token_version`。
- 部门独立建树并挂载于既有 `sys_store`，不合并或替代门店核算体系；外部考勤只同步日结结果，不重造排班与打卡引擎。
- 绩效通过 `erp-infra` 的 `PerformanceMetricProvider` SPI 拉取销售、售后、CRM 指标，考核定档复用 `erp-approval` 的 `HR_PERFORMANCE` 审批。

### ADR-010：持久层与 SQL 边界

- 默认使用 MyBatis-Plus Mapper；`erp-analytics` 保留只读聚合例外但仅允许 `AnalyticsQueryExecutor` 持有 `JdbcTemplate`，`ana_*` 写入统一走 UPSERT。
- `erp-platform` 与 `erp-infra` 保留 `JdbcTemplate` 白名单；业务模块只读跨表查询通过 `erp-infra` 端口或 Facade 收口，禁止循环依赖与跨模块直查。
- 守卫覆盖业务模块 `JdbcTemplate` 基线（已清零）、分析只读例外、注解 SQL 无 `${}`、禁用 `@InterceptorIgnore`、租户表必须带 `tenant_id`。

### ADR-011：ERP 帮助助手与构建期知识包

- 一期只做 L0 使用引导与业务规则问答，不查业务表实时数据、不执行业务写动作、不向外部 LLM 发送客户 PII。
- 构建期由 `scripts/build-knowledge-bundle.mjs` 将 15 篇操作手册、Approved 产品规格、路由与权限元数据打包为单文件 gzip JSON；运行时按需读取并校验 `manifest.json` 的 SHA-256。
- 无 API Key 或外部模型故障时返回离线检索降级结果，页面链接按当前用户权限裁剪；会话与消息按租户和本人隔离。

### ADR-012：单据时间模型

- 全库 96 表日期时间列统一为 `DATETIME(3)`，应用入口、Jackson、JDBC 与容器统一 `Asia/Shanghai`，消除 `TIMESTAMP` 2038 上限与无毫秒排序不稳定问题。
- 各业务单据核心里程碑与计划日期字段补齐，状态流转在服务端原子回填，前端请求体不可覆写；列表查询统一 `timeField` / `startDate` / `endDate` 与闭区间/次日开区间语义。
- 统计口径：改动前 `V1__init_schema.sql` 实测 245 个 `TIMESTAMP` 列、0 个 `DATETIME(3)`；改动后当前基线实测 296 个 `DATETIME(3)` 列（含 96 个 `created_at`、96 个 `updated_at`、104 个业务时间列），0 个 `TIMESTAMP` 类型列，21 个 `DATE` 列。

### ADR-013：统一分页查询与受控 CSV 导出

- 后端统一返回 `PageResult<T>`（`items` / `total` / `page` / `size` / `summary`），支持状态、关键词、逾期与时间过滤；前端统一使用 `useDocumentQuery` 与三类通用组件，筛选状态同步 URL Query，首屏新建表单收进抽屉或弹窗。
- 导出先按同一筛选条件计数：空结果与超过 `erp.export.max-rows`（默认 10,000 条）硬拦截并提示；采用 UTF-8 BOM 与分批流式写出，公式注入前缀转义，手机号/身份证号脱敏，无成本权限角色裁剪底价与成本。
- 每次导出写入 `sys_audit_log` 并打印带 MDC 的运行日志；默认限流 30 次/小时、100 次/天，超限返回 429 与 `Retry-After`。

### 2026-12-26 附注：PR #40 / ADR-014

- PR #40（`e5e6ba4`，实现提交 `cd86857`）落地 ADR-014：`scripts/release-local.sh` 将镜像构建移出停机窗口，先构建不可变 Commit Tag 再执行 `up -d --no-build`；后端开启 `server.shutdown=graceful`（单阶段 15s、容器 `stop_grace_period: 25s`），前端 Nginx 使用 `SIGQUIT`，健康检查调整为 3 秒节奏。
- 2026-12-26 在 `192.168.0.200` 实测真实切换窗口为 **9.20–9.24 秒**（0.2 秒间隔探针），在 30 秒目标内；切换前后同一登录 token 访问 `/api/auth/me` 均返回 `code=0`。

## 验证

以下为各里程碑提交记录或 `docs/QUALITY_SCORE.md` 已记录的实测结果；本次补档未重新运行这些历史测试：

- 2026-12-21：后端测试从 `extra_json`（PR #25）的 25 个测试类 / 99 个测试增长到 PR #27 的 27 个测试类 / 116 个测试，全部 0 failures / 0 errors；PR #24 的金额输入改动由 `make verify`、22 条 E2E 与 5 个演示故事验证。
- 2026-12-22：MySQL 8.0.46 空库实测暴露并修复 `year_month` 保留字问题，修复后后端 104 个测试通过；ADR-010 第 2 批完成后后端 121 个测试通过。
- 2026-12-23：PR #30 完成后后端 130 个测试通过。
- 2026-12-24：PR #31 完成后后端 136 个测试通过、前端 6 个测试文件 / 25 个测试通过；PR #33 知识包连续两次构建 `manifest` SHA-256 一致。
- 2026-12-25：PR #34 验证 `make verify-backend` 29 个测试类 / 137 个测试通过、前端 7 个文件 / 27 个测试通过、E2E 23 条通过；PR #35 验证前端 8 个文件 / 37 个测试通过、E2E 23/23 通过（28.1s）。
- 2026-12-26 当前工作树全量实测：后端 `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test` 通过 39 个测试类 / 203 个测试（0 failures / 0 errors / 0 skipped）；前端 `cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build` 通过类型检查、10 个测试文件 / 44 个单测与生产构建；E2E `e2e/tests` 当前为 11 个 spec 文件共 23 条用例（最近一次运行记录为 2026-12-25 的 23 条通过）。
- 适配器/环境未覆盖：真实钉钉/企微、真实 OpenAI 兼容服务、Docker 镜像构建、MySQL 8 全量 96 表与 Redis 7 真实实例仍在 `docs/QUALITY_SCORE.md` 的未验证项中保留，未在本次归档中宣称通过。

## 结果（完成时填写）

- 实际结果：补齐 `2026-12-21 ~ 2026-12-25` 阶段归档，按 PR #24 ~ #39 记录金额元/分统一、`extra_json`、`erp-hr`、巡检收敛、MySQL 导出修复、CORS/时区配置、ADR-010 持久层清零、`erp-assistant` 与知识包、侧栏重构、ADR-012、ADR-013 以及两轮前端修复，并在文末附注 2026-12-26 PR #40 / ADR-014 单槽发布实测。
- 验证证据：`git log --merges --date=short --pretty='%h %ad %s' 6eecb0b..e5e6ba4` 核对 PR #24 ~ #40 的真实标题与合并提交；`git show --stat` 核对每个实现提交的文件范围；ADR 文件头核对 ADR-009 ~ ADR-014 的状态与日期；schema 与测试文件通过 `find` / `rg` 实测计数。
- 与计划的偏差：PR #36 与 PR #37 的合并拓扑存在嵌套——`1facf7c`（PR #37）先合并入 PR #36 分支，`cf052ff` 再合并 PR #36，故时间线上同属 2026-12-25 的 ADR-012 与 ADR-013 按实际合并顺序记录，而非按 PR 编号排序。
- 遗留技术债：无新增阻塞项；沿用 `docs/exec-plans/tech-debt-tracker.md` 的 TD-010、TD-017 等既有状态，真实 MySQL 8 / Redis 7 / 外部集成与 `demo-promo/scripts/capture-demo.mjs` 过期问题继续单独跟踪。
