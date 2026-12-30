# Quality Score

> 职责：给出可核查的质量基线、验证证据和已知缺口，不用主观打分掩盖未验证状态。
> 当前状态：Demo 垂直切片已实现；真实 Docker MySQL 8.0 + Redis 7 核心集成已有实测证据，交车/账期/毛利/品牌授权/数据权限/Agent 审计字段已落地；首次发布前已将全部历史增量压平为单一 `V1` 基线，共 97 张表（96 张业务表 + 第三方框架表 `shedlock`）按业务域分节（含 5 张 `ana_*`、10 张 `hr_*`、2 张 `ai_*` 与 2 张 `agt_oauth_*`；已删除 `sys_user_session` / `plt_platform_session`）、0 物理外键、0 `AUTO_INCREMENT`、中文表/列注释完整，96 张业务表均统一具备非空 `created_at` 与 `updated_at`（DB 默认值 + `ON UPDATE CURRENT_TIMESTAMP(3)` + ErpMetaObjectHandler 双兜底）及可空预留扩展列 `extra_json`，`shedlock` 在 Schema 门禁显式豁免；2026-12-25 ADR-012 已将全库 `DATETIME(3)` 统一迁移（当前基线实测 294 个 `DATETIME(3)` 列、21 个 `DATE` 列，`shedlock` 另有 2 个 `TIMESTAMP(3)` 列按框架表豁免）并锁定 `Asia/Shanghai`、补齐五大业务域单据里程碑字段与统一列表时间查询；ADR-013 已落地统一 `PageResult<T>` 分页查询、`DocumentFilterBar` / `DocumentPager` / `DocumentCountHint` 通用前端底座（表格上方汇总条已移除）（列表默认 `withTotal=false` 跳过 count，点击「共 ? 条」时查总数；表格 `show-summary` + `createSummaryMethod` 当前页合计行；`.document-page` 自适应高度布局）与受控流式 CSV 导出（默认上限 10,000 条、PII 脱敏、成本裁剪、公式注入转义、`sys_audit_log` 与运行日志双留痕、30 次/小时与 100 次/天限流）；Phase 3B-1 已新增第 13 个后端模块 `erp-analytics` 与 PC 看板；Phase 3B-2 已扩展至 5 张 `ana_*` 表并补齐售后维保/配件 FIFO 分析、CRM 获客/带毛利 ROI/关怀履约/跨店与沉默车籍留存分析及 5 Tab PC 看板；`erp-hr` 人力组织、钉钉/企微考勤同步、考勤人工修正防覆盖与月度锁定、混合绩效考核与 `HR_PERFORMANCE` 定档审批已落地（10 张 `hr_*` 表、14 个后端模块）；2026-12-24 新增第 15 个后端模块 `erp-assistant`（L0 帮助助手、构建期 `KnowledgeBundle`、OpenAI 兼容 SSE 与离线降级）及 2 张 `ai_assistant_*` 表，2026-12-25 升级为单文件 gzip 知识包与按权限裁剪的可点击页面链接，并将侧栏重构为 2 个顶层入口 + 7 个业务域分组；2026-12-22 已通过 `erp.cors.allowed-origins` 将 CORS 配置化并锁定生产时区；2026-12-26 ADR-014 单槽发布在 192.168.0.200 实测切换窗口 9.20–9.24 秒（目标 30 秒内）；2026-12-27 第 16 个后端模块 `erp-agent`（外部 Agent L1 MCP + OAuth 2.1 / PKCE、受控 DCR 含按 IP 限流、门店子集委托、8 个 L1 只读工具、PII 强制脱敏、独立限流与全量 `AGENT` 审计）已落地并通过全量独立集成验收，全库新增 2 张 `agt_oauth_*` 表、`docs/help/` 增至 16 篇手册；2026-12-30 ADR-018 已完成鉴权迁入 Sa-Token + Redis（双 `StpLogic`）、Redisson 单连接池、ShedLock JDBC、`axios` 双实例与 SSE 原生 `fetch`、MCP SDK 传递管理并移除 H2，切到真实 Docker MySQL 8.0 + Redis 7 分层测试（T15 已实测 `make verify-backend`、8 个核心集成测试类 49/49 与 `make verify-frontend` 通过）；其余历史业务集成测试全量、全量 Playwright E2E、外部 LLM 在线链路和部分异常场景仍待补；2026-12-30 Issue #50 验收缺陷修复已完成基础范围定向回归与独立验收复核（6 个受影响集成测试类 35/35、6 个定向 E2E spec 9 passed，见验证记录首条；更新日期：2026-12-30）。

## 当前基线

| 维度 | 状态 | 当前证据 |
| --- | --- | --- |
| 产品验收 | Not measured | Demo 垂直切片主流程已实现；完整产品规格验收未执行 |
| 自动化测试 | Passing（基础范围） | 2026-12-30 F07 合流基础范围回归实测：`make verify-backend` exit 0（22 个测试类 / 106 项）；`pnpm test` 13 files / 57 tests；`make verify-frontend` exit 0；`make verify-integration TEST_CLASS='AftersalesPurchaseIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,AuditTrailIntegrationTest,Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,AgentOAuthIntegrationTest'` exit 0（真实 MySQL 8.0 + Redis 7，6 类 35/35）；Playwright 6 个定向 spec 9 passed (36.0s)；详见验证记录首条。2026-12-30 T15 实测：`JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend` 退出码 0（知识包构建 + 全部非 integration 单测/静态门禁通过）；`make verify-integration TEST_CLASS='SchemaInitIntegrationTest,Phase1BSecurityInfraIntegrationTest,PasswordChangeIntegrationTest,PlatformIntegrationTest,OutboxIntegrationTest,AgentOAuthIntegrationTest,AgentMcpGatewayIntegrationTest,AssistantIntegrationTest'` 退出码 0，真实 Docker MySQL 8.0（`erp_test`）+ Redis 7（DB 1）上 8 个核心集成测试类 49/49 通过（SchemaInit 7、Phase1BSecurityInfra 9、PasswordChange 2、Platform 5、Outbox 2、AgentOAuth 7、AgentMcpGateway 6、Assistant 11）；`make verify-frontend` 退出码 0（`vue-tsc --noEmit` + `vite build`）；T16 实测 `cd frontend-admin && pnpm test` 13 个测试文件 / 57 个用例通过。未跑：其余历史业务集成测试类全量（34 个 integration 类中本轮仅运行 6 个）与全量 Playwright E2E（本轮仅运行 6 个定向 spec，`make verify-e2e` 全量尚未重跑）。历史 2026-12-27 全量单测与独立验收记录（51 个测试类 / 306 项）保留在下方验证记录 |
| 构建与静态检查 | Passing | 2026-12-30：`make verify-backend` 退出码 0（含知识包构建与架构/SQL/POM 静态门禁）；`make verify-frontend` 退出码 0（`vue-tsc --noEmit` + `vite build`）；路由动态 `import()` 与手动 vendor 分包已落地，Vite >500 kB 告警已消除 |
| 数据与 schema 一致性 | Passing | 2026-12-30 T15 `SchemaInitIntegrationTest` 7/7 在真实 Docker MySQL 8.0（`erp_test`）通过：单一 `V1` 基线共 97 张表（96 张业务表 + `shedlock` 第三方框架表，按业务域分节；0 条 `ALTER TABLE`、0 物理外键、0 `AUTO_INCREMENT`；删除 `sys_user_session` / `plt_platform_session`，新增 `shedlock`）；96 张业务表 `created_at`/`updated_at` 均为 `DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)`、`updated_at` 带 `ON UPDATE CURRENT_TIMESTAMP(3)`，均含可空 `extra_json JSON` 且注释为预留扩展JSON；当前基线静态统计 294 个 `DATETIME(3)` 列（96 个 `created_at` + 96 个 `updated_at` + 102 个业务时间列）、21 个 `DATE` 列、业务表 0 个 `TIMESTAMP` 类型列，`shedlock` 含 2 个 `TIMESTAMP(3)` 列按框架表豁免；`db/migration/common/` 与 `db/migration/demo/` 仅保留 `.gitkeep`）；`make generate-db-schema` 已重生成 `docs/generated/db-schema.md`（97 张表，连续执行无 diff，源文件 sha256=9fb69c24b1d71b3ecd73200ee7b96d276111aa2d94e3d916dfe3a7fc2305c65f），`rg` 确认无 `sys_user_session` / `plt_platform_session` 且含 `shedlock` |
| 安全与隐私 | Baseline | 2026-12-30 ADR-018 起租户员工与平台运营会话已迁入 Sa-Token + Redis（双 `StpLogic`、租户 7d/2h 滑动续期与平台 12h、`kickout` 与 `sys_user.token_version` 联动，外部 Agent OAuth 校验 `token_version` 熔断），Redis 全仓收敛至 Redisson 单连接池并移除 `erp.redis.enabled` 内存降级、`StringRedisTemplate` 与 `KEYS` 路径；登录 5 次失败锁定 15 分钟、Redisson `RScript` 滑动窗口限流、PII AES-256-GCM 加密与 HMAC 盲索引、`X-Trace-Id` MDC 追踪；T15 已在真实 Redis 7（DB 1）跑通 `Phase1BSecurityInfraIntegrationTest` 9 项、`PasswordChangeIntegrationTest` 2 项、`AgentOAuthIntegrationTest` 7 项与 `AgentMcpGatewayIntegrationTest` 6 项（含 OAuth 2.1 / PKCE S256、受控 DCR 按 IP 限流、门店子集越权拒绝、跨租户隔离、`erp-agent` 仅写 `agt_*`、无明文 PII 工具、成本字段裁剪、`/oauth/consent` 不误路由）；生产 Redis 真实实例压测、AJ-Captcha、高敏配额与完整安全专项验收未完成 |
| 可靠性与运维 | Baseline | `docker-compose.demo.yml`（MySQL 8.0 + Redis 7）与演示/集成测试库物理隔离（`erp_demo`/Redis DB 0、`erp_test`/Redis DB 1）已落地；5 个 `@Scheduled` 任务接入 ShedLock JDBC（`shedlock` 表 + `usingDbTime()`），Redis 业务锁/限流与 Sa-Token 共用 Redisson 单连接池；2026-12-22 生产编排补 `TZ=Asia/Shanghai` 且 CORS 来源通过 `erp.cors.allowed-origins` / `CORS_ALLOWED_ORIGINS` 配置化；2026-12-26 ADR-014 单槽发布在 192.168.0.200 实测真实切换窗口 9.20–9.24 秒（后端优雅停机 15s、容器 `stop_grace_period: 25s`，健康检查 3 秒节奏）；备份恢复与演练未执行 |
| 体验与无障碍 | Passing | 2026-12-19 完成明暗主题、1024/720px 响应式、39 组页面/主题自动化文本对比度检查（0 失败）、键盘焦点走查与 axe-core WCAG 2.2 AA 自动化审计（过渡结束后 0 violations）；屏幕阅读器人工走查未做 |
| 文档完整性 | Baseline | README、Demo 手册、架构与数据库文档已建立；2026-12-30 同步 AGENTS.md、ARCHITECTURE.md、docs/SECURITY.md、docs/FRONTEND.md、docs/RELIABILITY.md、docs/QUALITY_SCORE.md 与 `docs/generated/db-schema.md` 记录 ADR-018 落地事实；README.md / README-DEMO.md / docs/demo-playbook.md / docs/demo-operation-manual.md / docs/mcp-integration-guide.md 与 `deploy/h2/README.md` 中的 H2 / 98 表 / `plt_platform_session` / Bearer JWT 旧描述已在 DEF-07 / DEF-08 同步（剩余命中均为明确标注已废弃或历史演进的说明）；2026-12-30 最终文档复核同步 README 状态/ADR 范围/Schema 生成方式与测试命令分层、产品规格认证会话口径、平台代登撤销 401 语义与 PLANS 归档索引，并确认顶层文档相对链接无失效 |

## 验证记录

```text
Date: 2026-12-30
Environment: local dev (Docker Colima MySQL 8.0 ld-car-dealer-erp-mysql 8.0.46 + Redis 7 ld-car-dealer-erp-redis 7.4.12; frontend-admin; Chrome headless; OpenJDK 21.0.13.1; Maven 3.10.3; Node v24.16.0; pnpm 11.22.0; Playwright 1.66.1)
Commit: 9d3e345 (Issue #50 验收缺陷修复独立集成验收 V01~V05；相对验收基线 984a344 仅多 1 个仅含验收计划/Spec 的 docs 提交，业务源码一致)
Checks:
- V01 静态与文档独立复核（只读核对 git diff 53e5750..984a344、git show、rg 与源码逐项比对，未运行 Maven/Docker/E2E）：DEF-01~DEF-12 与归档/文档 9 个核对项全部 Pass，0 Fail、无阻塞缺陷；发现 3 处 P3 文档不一致（已由 V05 修正）与 3 项观察/范围外债务（详见 /tmp/issue50-bugfix-acceptance/V01-report.md）
- V02: JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend -> exit 0（知识包构建 + 非 integration 单测/静态门禁；本次 Surefire XML 聚合 22 suites / 106 tests，0 failures / 0 errors / 0 skipped）
- V02: cd frontend-admin && pnpm test -> exit 0（Vitest 5.1.2，13 test files / 57 tests passed）
- V02: JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend -> exit 0（vue-tsc --noEmit + vite build，2431 modules transformed，built in 479ms）
- V02 静态扫描: rg -n 'new InMemory' backend --glob '**/src/main/**' -> exit 1（无匹配）；rg -n 'demo-refresh-token' frontend-admin/src -> exit 1（无匹配）；rg -n 'excludedGroups' backend/pom.xml backend/erp-bootstrap/pom.xml -> exit 0（仅父 POM backend/pom.xml:47,135 两处，erp-bootstrap/pom.xml 无重复）
- V03: COMPOSE_PROJECT_NAME=auth-redis-scheduler-http JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='AftersalesPurchaseIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,AuditTrailIntegrationTest,Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,AgentOAuthIntegrationTest' -> exit 0，真实 Docker MySQL 8.0（erp_test，Flyway 1 条迁移）+ Redis 7（DB 1）6 个集成测试类 35/35 通过（AftersalesPurchase 5、PayableAndInvoiceRegistration 3、AuditTrail 5、Phase3BDataAnalytics 10、Phase3B2AftersalesCrmAnalytics 5、AgentOAuth 7，0 failures / 0 errors / 0 skipped）；共享容器未重建未停止，erp_demo 与 Redis DB 0 未触碰
- V04: cd e2e && pnpm exec playwright test tests/main-flow.spec.ts tests/platform-flow.spec.ts tests/assistant.spec.ts tests/theme-responsive.spec.ts tests/aftersales-flow.spec.ts tests/crm-flow.spec.ts -> exit 0，默认 playwright.config.ts 自动复位 erp_demo + Redis DB 0 并启动 :8080/:5173，6 个 spec 共 9 passed / 0 failed / 0 skipped（35.4s）；运行后 :8080/:5173 无残留监听进程、无残留进程
Result: passed for listed checks — Issue #50 验收缺陷修复独立集成验收结论：通过（Pass），V01~V04 全部 Pass、无 Fail 项（V05 汇总；V03 首次按原命令执行 exit 2，因 docker compose 项目名与共享容器固定 container_name 冲突未进入测试，已清理误建空网络/空卷，核对 config-hash 后改用 COMPOSE_PROJECT_NAME=auth-redis-scheduler-http 复用共享容器通过，属环境配置问题非产品缺陷）
Unverified / failing:
- 34 个 @Tag("integration") 测试类中除本轮 6 个外的其余 28 个（含 V02 观察到的 4 个在上一轮 Surefire 报告缺失的类：AftersalesDocumentQueryIntegrationTest、CrmCareAndAppointmentIntegrationTest、DemoDesignAlignmentIntegrationTest、InspectionConvergenceIntegrationTest）与其余 Playwright spec 未在本轮独立复跑，本结论仅覆盖受影响范围的基础验收，不等于全量回归通过
- Docker 镜像构建、外部 LLM 在线链路、Redis 真实实例压测与生产环境备份恢复演练未运行
- 范围外同源缺陷：ReceivableMapper.applyPayment（backend/erp-finance/src/main/java/com/ld/cardealer/finance/infrastructure/ReceivableMapper.java:12-23）先更新 received_cents 再在 CASE 中重复累加 #{amountCents}，累计收款 50% 即可能提前置 PAID；已登记 TD-020（Open），本轮未修复
- P3 回归覆盖：PayableMapper.reduceUnpaid 无专属 50% 回归用例（依赖既有 AftersalesPurchaseIntegrationTest）；测试配置遮蔽注释已由 V05 在 backend/erp-bootstrap/src/test/resources/application.yml 的 cxl.ai.mcp 块补充（仅注释，未改业务代码）
Follow-up:
- 主任务复核后归档验收计划、提交文档并评论 Draft PR #51
- 明确是否接受 TD-020 存量缺陷或另开修复；需要时补 reduceUnpaid 专属回归用例
```

```text
Date: 2026-12-30
Environment: local dev (Docker Colima MySQL 8.0 ld-car-dealer-erp-mysql 127.0.0.1:3306 + Redis 7 ld-car-dealer-erp-redis 127.0.0.1:6379; frontend-admin; Chrome headless)
Commit: ed57d79 (F07 ErpEphemeralStateStore 构造注入修复) + 984a344 (F07 验收证据与归档文档；F01~F06 已合并到 eb1ed47)
Checks:
- F07: JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend -> exit 0（知识包构建 + 全部非 integration 单测/静态门禁；22 个测试类 / 106 项，0 failures / 0 errors / 0 skipped）
- F07: cd frontend-admin && pnpm test -> exit 0（13 test files / 57 tests passed）
- F07: JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend -> exit 0（vue-tsc --noEmit + vite build）
- F07: JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='AftersalesPurchaseIntegrationTest,PayableAndInvoiceRegistrationIntegrationTest,AuditTrailIntegrationTest,Phase3BDataAnalyticsIntegrationTest,Phase3B2AftersalesCrmAnalyticsIntegrationTest,AgentOAuthIntegrationTest' -> exit 0，真实 Docker MySQL 8.0（erp_test）+ Redis 7（DB 1）上 6 个集成测试类 35/35 通过（AftersalesPurchase 5、PayableAndInvoiceRegistration 3、AuditTrail 5、Phase3BDataAnalytics 10、Phase3B2AftersalesCrmAnalytics 5、AgentOAuth 7，0 failures / 0 errors）
- F07: cd e2e && pnpm exec playwright test tests/main-flow.spec.ts tests/platform-flow.spec.ts tests/assistant.spec.ts tests/theme-responsive.spec.ts tests/aftersales-flow.spec.ts tests/crm-flow.spec.ts -> exit 0，默认 playwright.config.ts 自动复位 erp_demo + Redis DB 0、重建最新 JAR 并启动 :8080/:5173，6 个 spec 共 9 passed (36.0s)
- F07 发现并修复合流回归：F03 为 ErpEphemeralStateStore 增加测试用 delegate 构造器后形成多构造器且未标注注入点，Spring 启动报 No default constructor found，导致集成测试上下文加载失败；为 ObjectProvider 构造器补 @Autowired 后重跑 6 个集成类与 6 个 E2E spec 全绿
Result: passed for listed checks（上述命令均为本轮真实执行）
Unverified / failing:
- 其余历史业务集成测试类与全量 Playwright E2E 未在本轮运行（本轮仅定向运行受影响的 6 个集成类与 6 个 E2E spec）
- Docker 镜像构建、外部 LLM 在线链路与生产环境备份恢复演练未运行
Follow-up:
- 需要时执行全量 make verify-integration 与 make verify-e2e 并补登结果
```

```text
Date: 2026-12-30
Environment: local dev (Docker Compose MySQL 8.0 erp_test/erp_demo + Redis 7 DB1/DB0; frontend-admin)
Commit: working tree (T15 4bcb6df 已提交，T16 配置与文档同步未提交)
Checks:
- T15: JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-backend -> exit 0（知识包构建 + 全部非 integration 单测/静态门禁）
- T15: JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-integration TEST_CLASS='SchemaInitIntegrationTest,Phase1BSecurityInfraIntegrationTest,PasswordChangeIntegrationTest,PlatformIntegrationTest,OutboxIntegrationTest,AgentOAuthIntegrationTest,AgentMcpGatewayIntegrationTest,AssistantIntegrationTest' -> exit 0，真实 Docker MySQL 8.0（erp_test）+ Redis 7（DB 1）上 8 个核心集成测试类 49/49 通过（SchemaInit 7、Phase1BSecurityInfra 9、PasswordChange 2、Platform 5、Outbox 2、AgentOAuth 7、AgentMcpGateway 6、Assistant 11）
- T15: cd frontend-admin && pnpm install --silent && JAVA_HOME=/opt/homebrew/opt/openjdk@21 make verify-frontend -> exit 0（vue-tsc --noEmit + vite build）
- T16: cd frontend-admin && pnpm test --reporter=dot -> 13 test files / 57 tests passed
- T16: make generate-db-schema 连续运行两次 -> 97 tables，src sha256=9fb69c24b1d71b3ecd73200ee7b96d276111aa2d94e3d916dfe3a7fc2305c65f，两次生成文件 diff 为空
- T16: rg "sys_user_session|plt_platform_session" docs/generated/db-schema.md -> 无输出（exit 1）；rg "shedlock" docs/generated/db-schema.md -> 命中表清单与表结构；GLOSSARY.md 未改动
- T16: e2e/playwright.config.ts 与 e2e/playwright-demo.config.ts 在启动后端前执行 make --no-print-directory demo-infra-reset（拉起/校验 MySQL 8.0 + Redis 7 并重置 erp_demo/清空 Redis DB 0）
Result: passed for listed checks（上述命令均为本轮真实执行）
Unverified / failing:
- 其余历史业务集成测试类未在本轮全量运行
- Playwright E2E 实际回归未运行（make verify-e2e 本轮仅完成配置适配）
- Docker 镜像构建、外部 LLM 在线链路与生产环境备份恢复演练未运行
Follow-up:
- 环境允许时执行全量 make verify-integration 与 make verify-e2e 并补登结果
- 同步 README.md / README-DEMO.md 中遗留的 H2 描述（不在 T16 独占改动文件范围）
```

```text
Date: 2026-12-30
Environment: local dev (frontend-admin + backend erp-bootstrap H2 demo)
Checks:
- 右上角账号下拉参考 ld-distro-dms：租户端提供修改密码、已授权 Agent 应用（/settings/agent-grants，原侧栏顶部入口已移除）、退出登录；平台端提供修改密码、退出登录；新增 ChangePasswordModal
- 后端新增 POST /api/auth/change-password 与 POST /api/platform/auth/change-password（校验原密码、新密码 8~64 位含字母数字且不得与原密码相同；改密后递增 token_version/撤销租户会话、过期平台会话并写入审计）
- frontend-admin: npm run typecheck passed; npm test 13 files / 58 tests passed; npm run build passed
- backend: mvn -pl erp-bootstrap -am -Dtest=PasswordChangeIntegrationTest,PlatformIntegrationTest,Phase1BSecurityInfraIntegrationTest,DocumentTimeQueryIntegrationTest test passed（27 tests, 0 failures）
Result: passed
```

```text
Date: 2026-12-30
Environment: local dev (frontend-admin)
Checks:
- 修复仅用于切换 Tab 的 el-tabs（tab-pane 为空、内容在 tabs 外部）占满剩余高度导致列表掉到底部的问题：SalesOrderListView / VehicleTransfersView / WorkOrderListView / ApprovalCenterView 使用 doc-tabs，全局 .document-page .el-tabs.doc-tabs { flex: none } 并隐藏空 content；HrPerformanceView 考核方案卡片补 table-card 填满高度
- 移除表格上方单数/金额汇总条：删除 DocumentSummaryBar.vue，清理 10 个页面的 summary 状态与 summaryItems；保留表格底部合计行与「共 ? 条」计数
- npm run typecheck passed; npm test 13 files / 58 tests passed; npm run build passed
Result: passed
```

```text
Date: 2026-12-30
Environment: local dev (frontend-admin + backend erp-bootstrap H2 demo)
Checks:
- 列表统一改造：.document-page 自适应高度；DocumentPager + DocumentCountHint（withTotal=false 默认，点击 ? 传 withTotal=true 查总数）；show-summary + createSummaryMethod 当前页合计行；后端 24 个单据列表接口支持 withTotal（false 跳过 count，total=0、summary.totalCount=null）
- frontend-admin: npm run typecheck passed; npm test 13 files / 58 tests passed; npm run build passed
- backend: mvn -pl erp-bootstrap -am -Dtest=DocumentTimeQueryIntegrationTest,... test passed（含 withTotal=false 跳过 count / withTotal=true 返回 total / 缺省返回 total 用例）
Result: passed
```

```text
Date: 2026-12-30
Environment: local dev (frontend-admin)
Checks:
- ThemeToggle 参考 ld-distro-dms 改为 Sunny/Moon 图标 + “浅色/暗色”文字
- AdminLayout 顶栏新增“AI助手”按钮（ChatDotRound 图标 + 文字）；HelpAssistantDrawer 改为 v-model:open 控制，移除右下角悬浮 FAB，抽屉头部新增关闭按钮
- AdminLayout 侧栏业务域分组通过 default-openeds 默认全部展开；布局固定 100vh，侧栏菜单区域独立纵向滚动（主内容区独立滚动）
- 新增依赖 @element-plus/icons-vue ^2.3.2
- npm run typecheck 通过；npm test 12 files / 55 tests 通过
Result: passed
```

```text
Date: 2026-12-30
Environment: local dev (H2 demo profile; frontend-admin vitest)
Checks:
- frontend-admin: npm run typecheck (vue-tsc --noEmit) passed; npm test 12 files / 55 tests passed (incl. 3 new sort URL/state cases)
- backend: mvn -pl erp-bootstrap -am -Dtest=ModuleBoundaryArchitectureTest,DocumentTimeQueryIntegrationTest test passed
  (listSortingHonorsWhitelistAndRejectsUnknownField: sortField=orderNo asc/desc ordering + unknown sortField 400)
- backend: DocumentTimeQueryIntegrationTest, VehicleSalesDocumentQueryIntegrationTest, AftersalesDocumentQueryIntegrationTest, FinanceDocumentQueryIntegrationTest passed
Result: passed — table-header server-side sorting whitelist works for in-module columns; cross-module enriched fields (customer/supplier/employee) are not sortable.
```

```text
Date: 2026-12-29
Environment: http://8.130.148.16:10010 (200 server, 9bb6860, prod profile; public port migrated from 1080)
Checks:
- GET / /login /oauth/consent (200)
- GET /.well-known/oauth-protected-resource / .well-known/oauth-authorization-server (resource/issuer use 10010)
- POST /api/auth/login with Demo sales-a1 and GET /api/auth/me
- GET /api/assistant/suggestions (online mode)
- GET /mcp (405 expected); old port 1080 closed
Result: passed — public entry switched to 10010 end-to-end; Demo login and assistant online mode verified; MCP OAuth discovery points to 10010.
Unverified / failing:
- Full MCP OAuth + tools/call flow was last verified on 2026-12-27 at port 1080 and was not rerun after the port-only migration.
```

```text
Date: 2026-12-27
Environment: http://8.130.148.16:1080 (200 server, 7f2992a, prod profile)
Checks:
- GET /.well-known/oauth-protected-resource / .well-known/oauth-authorization-server
- POST /mcp without token (401 + WWW-Authenticate)
- POST /oauth/register (201 DCR client; 400 invalid_redirect_uri for external host)
- OAuth 2.1 + PKCE S256: /oauth/authorize/decision -> /oauth/token -> refresh rotation
- POST /mcp initialize / notifications/initialized / tools/list / tools/call (8 tools)
- Store-subset denial, size=200 rejection, role-based cost pruning, PII masking, cross-tenant VIN denial
- Grant revoke -> 401; per-minute rate limit -> 429; GET /api/audit-logs?actorType=AGENT
Result: passed — discovery 200; unauthorized /mcp 401 with resource_metadata; DCR 201 (dcr_2137011819918868482), bad redirect 400; admin-a PKCE token issued, refresh rotated once and replay 400 invalid_grant; initialize serverInfo ld-car-dealership-erp/1.0.0 protocol 2025-03-26; initialized 202; tools/list 8 tools; all 8 tools isError=false; store 1102 denied with "Store is outside the authorized Agent store subset"; size=200 denied "size must not exceed 50"; sales-a1 trace has no costAndMargin/purchasePriceCents while gfinance-a does; customer mobiles masked (138****1003) with no 11-digit plaintext in responses; cross-tenant VIN denied; revoked token 401 "Agent grant is revoked or expired"; 31st sa-a1 tool call HTTP 429 "retry after 69 seconds"; audit query actorType=AGENT returned 51 rows covering 8 AGENT_TOOL_* actions + ANALYTICS_QUERY (46 SUCCESS / 5 FAIL), 0 rows with plaintext 11-digit mobile; docs/mcp-integration-guide.md added and README/README-DEMO/AGENTS synced
Scope:
- Validation used HTTP protocol-level scripted client (not Claude Desktop/Cursor/Dify). 200 DB was reinitialized from 98-table V1__demo_init.sql (16 demo users, 2 tenants, 6 orders, 15 vehicles, 4 customers, 1 pre-registered OAuth client); backup erp-before-reinit-20261227-101530.sql retained on 200. A DCR client and test grants for admin-a/sales-a1/gfinance-a were created during verification; admin-a demo-mcp-client grant was revoked and re-authorized with stores [1101,1102,1103].
Unverified / failing:
- Real Claude Desktop/Cursor/Dify client connection not executed
- E2E Playwright and full backend/frontend test suites not rerun after docs-only change
```

```text
Date: 2026-12-27
Commit: working tree (feat/agent-mcp-l1 independent integration acceptance)
Checks:
- make build-knowledge (run twice, identical manifest.sha256)
- shasum -a 256 backend/erp-assistant/src/main/resources/knowledge-bundle/manifest.json
- JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -f backend/pom.xml -pl erp-bootstrap -am clean test
- pnpm --dir frontend-admin run build && pnpm --dir frontend-admin run test
- diff <(sed -n '/location ^~ \/\.well-known\/oauth-/,/location \/ {/p' deploy/docker/nginx/default.conf.template) <(sed -n '/location ^~ \/\.well-known\/oauth-/,/location \/ {/p' deploy/prod/ecs-app/nginx/erp-https.conf.template)
Result: passed — KnowledgeBundle chunks=276, helpDocs=16, routes=33, glossary=62, unsupported=39, guards=164, bundleBytes=87558, payloadBytes=315285, manifest.sha256=7d4afa4aa53f351577b3e43bb4905cb89c0c15be54f83c02812e9e0af667c8c3 (twice identical); backend 51 test classes / 306 tests passed (0 failures / 0 errors / 0 skipped; erp-approval 5, erp-agent 83, erp-bootstrap 218); frontend typecheck+vite build passed (0 TS errors), Vitest 12 files / 51 tests passed; Nginx OAuth/MCP blocks identical and /oauth/consent stays on SPA fallback; `erp-agent` compiler warnings cleared; 98 tables / 303 DATETIME(3) / 0 TIMESTAMP / 98 extra_json verified on V1 baseline
Scope:
- security fixes: added per-IP sliding-window rate limit on POST /oauth/register (AgentProperties.oauth.dcr-rate-limit-per-minute default 30 / window 60s, RateLimiter, HTTP 429 + Retry-After, env configurable ERP_AGENT_DCR_RATE_LIMIT_*); added TenantStatusPolicy check in AgentTokenAuthInterceptor (503 disabled / 403 suspended or expired tenant); removed unchecked Map cast in AgentPiiSanitizer and suppressed test unchecked warnings
- tests: OAuthDiscoveryAndDcrTest 13 (incl. DCR IP rate limit 429), AgentTokenAuthInterceptorTest 13 (incl. suspended tenant 403), AgentOAuthIntegrationTest 7 (incl. HTTP DCR 429), AgentMcpGatewayIntegrationTest 6 (incl. GROUP_ADMIN narrowed store subset across inventory/VIN/sales/analytics/aftersales/CRM, all 8 L1 tools + size=200 rejected, audit center API actorType=AGENT), ProductionConfigTest 7, ModuleBoundaryArchitectureTest 10
- docs: restored and re-applied ARCHITECTURE.md and docs/product-specs/index.md from baseline 1aeb288 (ADR-012/013/014, repo layout, crm.md row preserved), added erp-agent module (implemented) & ADR-015, logged erp-agent / 16 modules / 98 tables / 16 help docs in AGENTS.md and QUALITY_SCORE.md, archived agent-mcp-l1 plan to docs/exec-plans/completed/, synced docs/PLANS.md
Unverified / failing:
- MySQL 8 98-table baseline migration and Redis 7 real-instance press test not re-run in this round
- Playwright E2E not re-run in this round (last recorded 2026-12-25: 23/23 passed)
Follow-up:
- Rerun MySQL 8 empty-db V1 migration and Redis 7 press test in test environment
- Rerun make verify-e2e when E2E environment is available
```

```text
Date: 2026-12-26
Commit: e5e6ba4 (PR #40 / ADR-014 single-slot release)
Checks:
- git log --merges --date=short --pretty='%h %ad %s' 6eecb0b..e5e6ba4
- git show --stat cd86857
- git show 87fb1ee:backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql | rg '^\s+[a-z0-9_]+\s+TIMESTAMP\b' | wc -l
- rg '^\s+[a-z0-9_]+\s+DATETIME\(3\)' backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql | wc -l
- find backend -name '*Test.java' | wc -l
- find frontend-admin -name '*.spec.ts' | wc -l
Result: passed — ADR-014 单槽发布实测真实切换窗口 9.20–9.24 秒（30 秒目标内），后端优雅停机 15s 与 3 秒健康检查配置生效；schema 基线实测 96 张表、296 个 DATETIME(3) 列、0 个 TIMESTAMP 类型列、21 个 DATE 列、96 个 extra_json；测试基线实测后端 39 个测试类、前端 10 个测试文件 / 44 个单测、E2E 11 个 spec 文件 / 23 条用例
Scope:
- deploy: scripts/release-local.sh 拆分镜像构建与容器切换，构建阶段使用不可变 Commit Tag，切换阶段执行 up -d --no-build；失败自动回滚到上一 tag
- runtime: 后端开启 server.shutdown=graceful（timeout-per-shutdown-phase 15s）与 stop_grace_period 25s，前端 Nginx SIGQUIT 与 stop_grace_period 10s，前后端 healthcheck 调整为 interval 3s / timeout 2s / start_interval 2s
- docs: 新增 ADR-014 并同步 RELIABILITY.md、deploy/README.md、AGENTS.md 与归档文档
- tests: 2026-12-26 在 docs-refresh 工作树实测后端 `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test` 通过 39 个测试类 / 203 项（0 failures / 0 errors / 0 skipped）；前端 `pnpm run typecheck && pnpm test && pnpm run build` 通过（10 个测试文件 / 44 项、Vite 构建成功）
Unverified / failing:
- MySQL 8 全量 96 表基线迁移与 Redis 7 真实实例压测仍未重跑
- Playwright E2E 未在 2026-12-26 补档中重跑；最近一次记录为 2026-12-25 的 23 条通过
Follow-up:
- 在测试环境启动 MySQL 8 + Redis 7 重跑空库 V1 迁移与健康检查
- 需要时重跑 `make verify-e2e` 验证当前 11 个 spec 文件 / 23 条用例
```

```text
Date: 2026-12-25
Commit: 9e324d1 (PR #36 / ADR-012 document time model), 1facf7c (PR #37 / ADR-013 pagination & CSV export), 47c84e4 (PR #38), 16e80c0 (PR #39)
Checks:
- git show --stat 9e324d1
- git show --stat 1facf7c
- git show --stat 47c84e4
- git show --stat 16e80c0
Result: passed — ADR-012 将 V1 基线 96 张表 245 个 TIMESTAMP 列统一为 DATETIME(3) 并锁定 Asia/Shanghai；ADR-013 落地统一分页、通用查询栏与受控 CSV 导出（默认上限 10,000 条）；PR #38 修复交车记录与绩效考核方案字段映射，PR #39 在单据终态隐藏重复交车与无效关怀任务操作
Scope:
- db: V1__init_schema.sql 与 V1__demo_init.sql 全量改为 DATETIME(3)，补齐五大业务域里程碑字段与 appointed_at / completed_at 命名统一，重生成 docs/generated/db-schema.md
- backend: 新增 DocumentTimeQuery 与统一 PageResult/PageRequest/CsvExportWriter/DocumentExportService，覆盖 CRM/审批/HR/售后/整车销售/财务查询、过滤、summary 与 /export
- frontend: 新增 useDocumentQuery、DocumentFilterBar、DocumentSummaryBar、DocumentPagination 与受控下载 API；18 个列表视图接入时间筛选与分页，PR #38/#39 修复字段映射和单据状态操作入口
- tests: 新增 DocumentTimeQueryTest、DocumentTimeQueryIntegrationTest、CsvExportWriterTest、PageRequestTest、PageResultTest、DocumentExportServiceTest、DocumentExportServiceIntegrationTest、AftersalesDocumentQueryIntegrationTest、VehicleSalesDocumentQueryIntegrationTest、FinanceDocumentQueryIntegrationTest；2026-12-25 历史记录 make verify-backend 29 个测试类 / 137 个测试通过、前端 8 个测试文件 / 37 个单测通过、E2E 23 条通过；2026-12-26 当前工作树全量实测后端 39 个测试类 / 203 项、前端 10 个测试文件 / 44 项全部通过
Unverified / failing:
- MySQL 8 全量 96 表基线与 Redis 7 真实实例路径未在本轮重跑
- 真实外部支付/签章/税控/OSS/企微/钉钉未接入
Follow-up:
- 在测试环境重跑 MySQL 8 空库迁移与全量集成测试，并记录实际通过项
```

```text
Date: 2026-12-21
Commit: working tree (erp-hr implementation and 94-table baseline)
Checks:
- make verify-backend
- make verify-frontend
- bash scripts/generate-db-schema.sh
Result: passed — backend 26 test classes / 105 tests (0 failures, 0 errors); frontend vue-tsc + vite build passed; db-schema regenerated for 94 tables; HrAttendancePerformanceIntegrationTest 6/6 passed covering AC-1~AC-5 and module dependency boundaries
Scope:
- db: added 10 hr_* tables to single V1 baseline, registered in DataTableRegistry, regenerated demo baseline and db-schema, added HR roles/users/permissions/demo data
- backend: added erp-hr module, PerformanceMetricProvider SPI, EmployeeResignedEvent, IAM resignation listener, HR roles in provisioning, HR performance approval guard/listener
- frontend: added HR org/attendance/performance pages and role-gated menu
Unverified / failing:
- Real DingTalk/WeCom HTTP calls require enterprise credentials (skeleton + Mock adapter verified)
- MySQL 8 empty-database migration for the collapsed 94-table V1 was not re-run in this pass
- Playwright browser E2E was not re-run for the new HR pages
```

```text
Date: 2026-12-21
Commit: working tree (reserved extra_json across all business tables)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- bash scripts/generate-db-init.sh
- bash scripts/generate-db-schema.sh
Result: passed — backend 25 test classes / 99 tests (0 failures, 0 errors); H2 Flyway single V1 baseline applied for both common (84 tables) and demo; SchemaInitIntegrationTest 6/6 passed including all 84 tables having nullable extra_json JSON with reserved-extension Chinese COMMENT and no default; demo baseline and db-schema regenerated with 84 extra_json columns each
Scope:
- db: added extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）' to all 84 tables in V1__init_schema.sql; regenerated V1__demo_init.sql and docs/generated/db-schema.md
- tests: SchemaInitIntegrationTest now fails if any business table lacks extra_json or has wrong type/nullability/default/comment, and checks each V1 table block has exactly one extra_json
- docs: updated ADR-003, core-beliefs, ARCHITECTURE, AGENTS and QUALITY_SCORE to make extra_json mandatory for every current and future business table
Unverified / failing:
- MySQL 8 empty-database migration for the flattened 84-table V1 baseline with extra_json not re-run in this pass
- extra_json is intentionally DB-only; no entity/Mapper/API/frontend read-write contract was added
```

```text
Date: 2026-12-21
Commit: working tree (money inputs displayed and entered in yuan, stored as integer cents)
Checks:
- make verify
- make demo-verify
- make verify-e2e
Result: passed — backend tests and frontend typecheck/build passed; frontend Vitest 21 passed; Playwright demo run reset H2 then passed 5 stories serially; 57 story screenshots and 5 offline Chinese HTML story pages regenerated under e2e/demo-screenshots/<story>/; regression Playwright E2E 22 passed (23.1s)
Scope:
- frontend: added MoneyInput.vue and money.spec.ts; migrated 13 amount inputs across purchase inbound, sales order, order detail transfer, catalog, parts purchase, aftersales reversal, CRM campaign, payables, invoices and reconciliation; analytics drilldown money columns now format cents as yuan
- e2e: scripted demo inputs and copy now use yuan values; analytics regression asserts drilldown shows formatted yuan instead of raw cents
- docs: updated DESIGN.md, FRONTEND.md, demo-operation-manual.md and demo-playbook.md with yuan input convention and refreshed verification notes
Unverified / failing:
- MySQL 8 empty-database migration for the flattened 84-table V1 baseline still not re-run
- demo-promo/scripts/capture-demo.mjs remains stale and demo-promo.mp4 was not re-rendered
- Vite client logged non-blocking ResizeObserver warnings during analytics story
```

```text
Date: 2026-12-20
Commit: working tree (demo playbook split, 5 story demo scripts and offline HTML reports; base de83cf8)
Checks:
- make verify
- make demo-verify
- make verify-e2e
Result: passed — backend tests and frontend typecheck/build passed; Playwright demo run reset H2 then passed 5 stories serially in 1.0m (core 12.0s, risk 17.0s, aftersales 9.0s, crm 8.0s, analytics 9.6s); 63 screenshots and 5 offline Chinese HTML story pages generated under e2e/demo-screenshots/<story>/; regression Playwright E2E 22 passed (22.4s)
Scope:
- docs: rewrote docs/demo-operation-manual.md; added docs/demo-playbook.md (5 stories, talk tracks, HTML index, rehearsal checklist, verification); updated README.md and README-DEMO.md stale counts/links; archived docs/exec-plans/completed/2026-12-20-demo-playbook.md
- e2e: replaced e2e/scripted-demo.spec.ts with 5 independent-context stories; added e2e/demo-report.ts to emit offline single-file Chinese HTML pages with embedded screenshots; updated e2e/playwright-demo.config.ts (workers 1, maxFailures 1); deleted debug-only e2e/detail-check.spec.ts and old root screenshots 01-17*.png
- Makefile: added demo-verify target (stop demo, clear H2, run Playwright demo config)
- docs corrections: sales-a1 cannot inbound or mark PDI; core chain uses parts-a1/sales-a1/cashier-a1/sa-a1; reverse close is PERIOD_REOPEN approval; vehicle-margin has no page entry; seed 5001 snapshot/dynamic margin is 20000/20000 CNY for 2026-12; README module/table/spec counts updated to 13/84/7 Approved + 1 Draft/ADR-008
Unverified / failing:
- MySQL 8 empty-database migration for the flattened 84-table V1 baseline still not re-run
- demo-promo/scripts/capture-demo.mjs remains stale (old sales-a1 inbound/PDI permissions and modelId payload) and demo-promo.mp4 was not re-rendered
- Vite client logged non-blocking ResizeObserver warnings during analytics story
Follow-up:
- Re-run MySQL 8 empty-database verification and update docs/QUALITY_SCORE.md
- Refresh demo-promo capture script and video in a separate task if needed
```

```text
Date: 2026-12-20
Commit: working tree (Phase 3B-2 aftersales FIFO & CRM retention analytics)
Checks:
- make generate-db-init && bash scripts/generate-db-schema.sh
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
Result: passed — backend 24 test classes / 94 tests (0 failures, 0 errors); frontend typecheck passed, 4 test files / 18 tests passed, production build passed without >500 kB warnings (ECharts split into vendor-echarts-* chunks, largest 354.62 kB); Playwright E2E 22 passed (21.7s); db-schema regenerated for 84 tables with V1__init_schema.sql applied
Scope:
- V1__init_schema.sql: adds ana_daily_aftersales_summary and ana_daily_crm_funnel_summary (84 tables); demo_seed adds cross-month aftersales/CRM summaries plus rework, 180-day slow-moving part, low safety stock, cross-store service and dormant vehicle samples
- erp-analytics: /operating/aftersales and /operating/crm, 8 drilldown types, aftersales/CRM CSV export with SENSITIVE_READ audit, whitelist metrics, daily summary recalculation for both new ana_* tables, cache key includes vehicle/part cost capability
- frontend: /analytics/operating expanded to 5 tabs (orders/inventory/customers/aftersales/CRM) with ECharts trend/funnel/pie, drilldown drawers, CSV export, sales consultant hiding, part-cost metric hiding; ECharts vendor split into <500 kB chunks
- tests: Phase3B2AftersalesCrmAnalyticsIntegrationTest 4 tests; e2e/tests/analytics.spec.ts extended for aftersales/CRM tabs, drawers and SELF isolation
```

```text
Date: 2026-12-20
Commit: working tree (Phase 3B-1 data analytics)
Checks:
- rm -rf backend/data backend/erp-bootstrap/data
- make generate-db-init && bash scripts/generate-db-schema.sh
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
Result: passed — backend 23 test classes / 90 tests (0 failures, 0 errors); frontend typecheck passed, 4 test files / 18 tests passed, production build passed without >500 kB warnings; Playwright E2E 21 passed (21.3s); db-schema regenerated for 82 tables with V1__init_schema.sql applied
Scope:
- V1__init_schema.sql: adds 3 analytics summary tables (ana_daily_sales_summary, ana_daily_inventory_snapshot, ana_monthly_finance_summary), 82 tables total; 0 ALTER TABLE, 0 FOREIGN KEY, 0 AUTO_INCREMENT, Chinese comments, NOT NULL created_at/updated_at with defaults
- erp-analytics module (13th Maven module, only erp-common + erp-infra): operating orders/inventory/customers/drilldown, finance profit/cashflow/risk/compliance/drilldown, ana_* summary refresh (scheduled/manual/event), dual Redis/in-memory cache with tenant+scope+costFlag+metricCode fingerprint, UTF-8 BOM CSV export with SENSITIVE_READ audit, whitelist-only POST /api/analytics/query
- event integration: erp-finance publishes AnalyticsRecalcRequestedEvent on vehicle cost/rebate, accounting period close/reopen, payment confirm and refund disbursement; erp-sales publishes on order creation/delivery; erp-analytics recalculates monthly summary and preserves snapshot margin while refreshing dynamic margin on cross-period rebate
- frontend: echarts added; AnalyticsChart.vue imports echarts/core + Bar/Line/Pie/Funnel + components, reads CSS tokens and observes data-theme; router converted to lazy import(); AdminLayout adds 数据分析 menu group; /analytics/operating and /analytics/finance views with filters, caliber/consolidated switches, ECharts drilldown drawers, CSV export and SELF role hiding
- tests: Phase3BDataAnalyticsIntegrationTest 9 tests (AC-1..AC-6, whitelist, cache anti-leak, architecture guards); e2e/tests/analytics.spec.ts 4 tests
Unverified / failing:
- MySQL 8 full-schema migration of the flattened 82-table V1 has not been re-run (H2 MySQL mode verified)
- Real Redis 7 instance path for AnalyticsCache/RedisAnalyticsCacheStore is configuration-verified only in demo (erp.redis.enabled=false uses in-memory store)
Follow-up:
- Run MySQL 8.0 migration and real Redis cache/eviction checks in local-docker profile
```

```text
Date: 2026-12-20
Commit: working tree (single flattened V1 baseline for 79 tables)
Checks:
- rm -rf backend/data backend/erp-bootstrap/data
- make generate-db-init && bash scripts/generate-db-schema.sh
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
Result: backend 23 classes / 86 tests passed (incl. SchemaInitIntegrationTest 6); frontend typecheck passed, 4 test files / 18 tests passed, production build passed; Playwright 17 passed (24.6s); db-schema regenerated for 79 tables with single V1__init_schema.sql applied
Scope:
- V1__init_schema.sql flattened: 79 business tables grouped by 10 domains, pure CREATE TABLE + CREATE [UNIQUE] INDEX; 0 ALTER TABLE, 0 FOREIGN KEY, 0 AUTO_INCREMENT; every table/column has Chinese COMMENT; all 79 tables carry NOT NULL created_at (DEFAULT CURRENT_TIMESTAMP) and updated_at (DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)
- Schema equivalence: pre-flatten V1~V20 snapshot vs flat V1 compared via JDBC information_schema (tables, columns, types, nullability, defaults, column_on_update, remarks, indexes, ordinal order): 1657 snapshot lines identical; docs/generated/db-schema.md table overview and table structure sections byte-identical before/after
- demo_seed.sql flattened: baseline + former V3/V5/V7/V9/V11/V14/V16/V19 seeds merged in execution order; tenant branding/quota, vehicle lock state and CRM appointment link folded into INSERT rows; pre/post demo data comparison: 41 populated tables, 0 row/value differences (3 tables with DB-default dynamic timestamps verified non-null and created_at = updated_at)
- Removed historical scripts: 11 V2..V20 files under db/migration/common and 8 V3..V19 files under db/migration/demo; .gitkeep retained
- SchemaInitIntegrationTest: demo history containsExactly V1__demo_init.sql; prod history containsExactly V1__init_schema.sql; all hard gates retained (79 tables, 0 physical FKs, Chinese remarks, 79/79 NOT NULL audit columns, ORM+DB behavior, common/demo 0 diff); added static V1 clean-baseline test (0 ALTER TABLE, 0 AUTO_INCREMENT, 0 FOREIGN KEY, 79 CREATE TABLE, per-table exact audit definitions); removed V19→V20 backfill test
- Docs: AGENTS.md, README.md, README-DEMO.md, docs/RELIABILITY.md, docs/QUALITY_SCORE.md, docs/design-docs/core-beliefs.md, docs/design-docs/003-core-database-model.md updated with migration baseline boundary principle and single V1 / 79 tables status
Unverified / failing:
- MySQL 8 full-schema migration of the flattened 79-table single V1 has not been re-run (earlier MySQL 8.0.46 evidence covered the prior 35-table V1)
- Real payment/esign/tax/Redis integrations remain demo providers; CHANNEL_ONLY long payment currently resolves the diff with audit only (no synthetic payment txn)
- Vite single-chunk >500 kB warning remains non-blocking
Follow-up:
- Run MySQL 8 full-schema migration of flattened V1 and integration checks; add live payment-channel reconciliation callback path
```

```text
Date: 2026-12-20
Commit: working tree (V20 audit timestamps for all 79 tables)
Checks:
- bash scripts/generate-db-schema.sh
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
Result: backend 23 classes / 86 tests passed (incl. SchemaInitIntegrationTest 6); frontend typecheck passed, 4 test files / 18 tests passed, production build passed; Playwright 17 passed; db-schema regenerated for 79 tables with V20__audit_timestamps_all_tables.sql applied
Scope:
- V20__audit_timestamps_all_tables.sql: 10 tables missing both audit columns add created_at/updated_at with DB defaults + ON UPDATE and backfill updated_at = created_at; 52 tables missing updated_at add it, backfill from created_at, and normalize both columns via MODIFY COLUMN; 17 existing tables with updated_at backfill NULLs via COALESCE and normalize both columns; no AUTO_INCREMENT, no physical foreign keys, Chinese COMMENT on all columns
- ORM: erp-infra ErpMetaObjectHandler fills createdAt/updatedAt on insert (without overwriting non-null values) and updatedAt on update; all 44 @TableName entities carry createdAt/updatedAt with @TableField(fill = FieldFill.INSERT / INSERT_UPDATE)
- Schema gate: SchemaInitIntegrationTest asserts all 79 business tables have NOT NULL created_at/updated_at with CURRENT_TIMESTAMP default, Chinese comments and column_on_update = CURRENT_TIMESTAMP on updated_at; adds V19→V20 legacy backfill test and Supplier insert/update behavior test (DB default, ON UPDATE, ORM fill)
- Docs: ADR-003 section 1.3 documents zero-exception global audit timestamp rule and DB + ORM dual fallback; schema snapshot and quality baseline updated
Unverified / failing:
- MySQL 8 full-schema migration V1..V20 and runtime verification remain pending
- Real payment/esign/tax/Redis integrations remain demo providers; CHANNEL_ONLY long payment currently resolves the diff with audit only (no synthetic payment txn)
- Vite single-chunk >500 kB warning remains non-blocking
Follow-up:
- Run MySQL 8 full-schema migration and integration checks; add live payment-channel reconciliation callback path
```

```text
Date: 2026-12-19
Commit: working tree (Phase 2 core closure)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
- bash scripts/generate-db-schema.sh
Result: backend 23 classes / 83 tests passed (incl. Phase2CoreClosureIntegrationTest 6); frontend typecheck passed, 4 test files / 18 tests passed, production build passed; Playwright 17 passed; db-schema regenerated for 79 tables with V18__phase2_core_closure.sql applied (0 physical foreign keys, Chinese remarks complete)
Scope:
- V18__phase2_core_closure.sql adds veh_transfer_order/_item, veh_stocktake_order/_item, fin_reconciliation_batch/_diff, mst_store_sku_price; extends fin_refund_order and sal_order (vehicle_sku_id, nullable vehicle_unit_id/vin for PRE_ORDER); V19 demo seed adds VEH_PURCHASE/VEH_TRANSFER/SALES_REFUND/VEH_STOCKTAKE rules and demo store prices
- Vehicle: multi-step vehicle purchase (DRAFT -> VEH_PURCHASE approval -> receive with payable), damage lock/repair guards (409), cross-store transfer create/approve/ship/receive with internal AR/AP via facades, blind stocktake hiding book VINs and reporting gain/loss
- Sales/finance: PRE_ORDER allocation, optional draft + /sign, cancel-request with penalty and SALES_REFUND approval, unified fin_refund_order, cashier disbursement writes OUT txn and releases VIN/order via RefundApprovedEvent; aftersales reversal approval creates unified refund order when refund > 0
- Reconciliation batches with CHANNEL_ONLY/LOCAL_ONLY/AMOUNT_MISMATCH diffs, resolve/close API, OPEN diff blocks period close with 409; KINGDEE/YONYOU voucher CSV export with SENSITIVE_READ audit
- IAM: user list, enable/disable with last active GROUP_ADMIN guard, role update with token_version kick-out, kick-out, store brand authorization; Master: catalog status guards, store SKU price CRUD
- Frontend: /vehicle/transfers, /finance/periods, /finance/refunds, /finance/reconciliation, /iam/users, /master/catalog, /master/customers; token-only styling and role menus
Unverified / failing:
- MySQL 8 empty-database migration for V1..V18 has not been re-run in this pass
- Real payment/esign/tax/Redis integrations remain demo providers; CHANNEL_ONLY long payment currently resolves the diff with audit only (no synthetic payment txn)
- Vite single-chunk >500 kB warning remains non-blocking
Follow-up:
- Run MySQL 8 full-schema migration and integration checks; add live payment-channel reconciliation callback path
```

```text
Date: 2026-12-18
Commit: working tree (demo-v1 vertical slice)
Checks:
- JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -f backend/pom.xml test
- pnpm run typecheck && pnpm run build
- npx playwright test --reporter=line --timeout=30000
Result: all passed
Unverified / failing:
- MySQL 8 migration and runtime not verified
- H2 single-chunk frontend build warning (>500 kB), non-blocking
- damage isolation and lock expiry UI not covered by E2E
Follow-up:
- Re-run Flyway and key integration tests against MySQL 8
- Add E2E cases for cross-tenant 403 and lock expiry release
Demo manual:
- docs/demo-operation-manual.md written against real page copy
- StatusTag.vue maps COMPLETED, RECEIVED, SIGNED to Chinese labels
- pnpm run typecheck passed
- backend mvn test passed (exit 0)
- Playwright main flow passed (1 passed, 8.5s; exit 0)
```

```text
Date: 2026-12-18
Commit: 07a507e (demo-v1; tree identical to main@68e21f8)
Environment: MySQL 8.0.46 Community Server (mysql:8.0), fresh schemas erp_verify_common / erp_verify_demo (utf8mb4 / utf8mb4_0900_ai_ci, +08:00)
Checks:
- Built erp-bootstrap jar with Maven (JDK 21)
- Started Spring Boot with profile prod against erp_verify_common; Flyway applied only V1__init_schema.sql (1 row, success)
- Started Spring Boot with profile local-docker against erp_verify_demo; Flyway applied only V1__demo_init.sql (1 row, success)
- GET /actuator/health and /actuator/health/readiness returned UP for both profiles
- Verified 35 business tables, 0 tables/columns missing Chinese comments, 0 physical foreign keys, no mst_vehicle_model, 15 key tables and 4 key columns present
- Verified common/demo table and column schema diff is 0; prod plt_tenant=0; demo plt_tenant=2; on 2026-12-18 seed had mst_brand=3, mst_vehicle_sku=3, veh_vehicle_unit=6, sys_user=4; sample MODEL-A / VIN-A1-001 matched (superseded by 2026-12-19 five-brand seed)
Result: all passed
Unverified / failing:
- Full Demo API/UI E2E was not re-run against MySQL 8; scope was empty-database initialization, app startup, and health/readiness
- H2 single-chunk frontend build warning (>500 kB) remains non-blocking
Follow-up:
- Run Demo API and Playwright E2E against MySQL 8 for production readiness
- Add E2E cases for cross-tenant 403 and lock expiry release
```

> 说明：上一条 2026-12-18 记录保留当时的历史结果；2026-12-19 已将 Demo seed 品牌升级为领克、极氪、吉利、宝马、奔驰（5 个），并合并 V1/V2 为单一 V1 基线。

```text
Date: 2026-12-19
Commit: working tree (demo-v1 ADR-007 guard implementation)
Checks:
- JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-bootstrap -am clean test
- pnpm run typecheck && pnpm run build
- Regenerated V1__demo_init.sql from single V1 schema + demo seed
- Regenerated docs/generated/db-schema.md from single V1 schema
Result: all passed (13 backend tests: DemoFlowIntegrationTest 2, Adr007GuardIntegrationTest 4, DataPermissionClassificationTest 1, SchemaInitIntegrationTest 3, ProductionConfigTest 3, SchemaDocGenerator 1)
Scope:
- Delivery guard requires signed MAIN + latest SUPPLEMENT contract, PDI PASSED, receivable settlement, and certificate IN_STORE/REDEEMED or SPECIAL_DELIVERY approval
- SPECIAL_DELIVERY supports FINANCE_BALANCE and CERT_DEFERRED with STORE_GM + STORE_FINANCE double approval; delivery_approval_id persisted
- Certificate deferred flow keeps PLEDGED, then REDEEMED -> HANDED_OVER with sal_delivery_record.certificate_handed_over backfill
- @PeriodGuard checks accounting period OPEN/REOPENED/CLOSED; current month lazy-created; reopen requires GROUP_FINANCE/GROUP_ADMIN
- Vehicle margin returns delivery snapshot and dynamic cumulative margin; OEM rebate in later period affects dynamic only
- Store brand authorization enforced for vehicle inbound; 5 brands seeded: 领克、极氪、吉利、宝马、奔驰
- Declarative data permission registry classifies all 35 tables; unclassified table fails closed
- sys_audit_log has actor_type and delegated_by_user_id; TenantContext supports AGENT + delegatedByUserId
- V1/V2 merged into single V1 baseline because project is not yet live
Post-merge verification (same day):
- Playwright main flow passed (1 passed, 8.5s) against freshly seeded H2 demo data
- MySQL 8.0.46 empty-database verification passed after V1/V2 merge: prod profile applied only V1__init_schema.sql; local-docker profile applied only V1__demo_init.sql; health/readiness UP; 35 tables, 0 missing table/column comments, 0 foreign keys, 5 seeded brands (领克、极氪、吉利、宝马、奔驰), all 5 new columns present; common/demo table diff 0
Unverified / failing:
- H2 single-chunk frontend build warning (>500 kB) remains non-blocking
- Cross-tenant 403 and lock expiry E2E still not covered
Follow-up:
- Add E2E cases for cross-tenant 403 and lock expiry release
```

```text
Date: 2026-12-19
Commit: working tree (demo-v2 implementation alignment)
Checks:
- JAVA_HOME=/opt/homebrew/opt/openjdk /opt/homebrew/bin/mvn -q -pl erp-bootstrap -am test
- pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin run build
- pnpm --dir e2e exec playwright test --reporter=line
Result: all passed (23 backend tests: AftersalesIntegrationTest 6, DemoDesignAlignmentIntegrationTest 4, Adr007GuardIntegrationTest 4, DemoFlowIntegrationTest 2, SchemaInitIntegrationTest 3, ProductionConfigTest 3, DataPermissionClassificationTest 1, SchemaDocGenerator 1; E2E 2 passed in 12.7s)
Scope:
- ApprovalFacade now parses apr_rule.steps_json, persists assignee_role_id, validates store-scoped roles, rejects duplicate pending/approved SPECIAL_DELIVERY requests, and emits ApprovalCompletedEvent after full approval
- SalesOrderService advances order to DELIVERY_APPROVED via ApprovalCompletedEvent, verifies vehicle lock belongs to the order, keeps paid_amount_cents as actual received total (loan balance not counted), and creates customer/vehicle archives through erp-master Facades
- PaymentService confirms PENDING_CASHIER_CONFIRM atomically and applies receivable payment with a conditional update; duplicate confirmations return 409
- VehicleLockScheduler skips locks with pending cashier payments through PendingPaymentPolicy, releases only SALES_ORDER locks, writes UNLOCK txn
- VehicleMarginFacade validates revenueCents and YYYY-MM month bounds; @PeriodGuard default targets resolve current store and period
- Frontend order detail shows all receivables, special-delivery tasks and approve/reject buttons; delivery page adapts receivables[], shows cert redeem/handover and dual margin
Unverified / failing:
- MySQL 8 migration/startup has not been re-run after V2/V3 additions
- Vite single-chunk >500 kB warning remains non-blocking
Follow-up:
- Re-run MySQL 8 empty-schema verification against V1 + V2
```

状态使用：`Not measured`、`At risk`、`Failing`、`Passing`、`N/A`。没有执行证据时不得填写通过，也不计算综合分数。

```text
Date: 2026-12-19
Commit: working tree (platform ops module)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
- make generate-db-schema
Result: all passed (10 backend classes/32 tests incl. PlatformIntegrationTest 5; frontend 7 unit tests; Playwright 4 passed incl. platform-flow; 54 tables, V6 platform migration)
Unverified / failing:
- LIMITED_WRITE support write access not implemented (read-only only)
- Tenant store/user management APIs and quota-enforcement on new store/user creation not implemented (quota validated on onboarding/update only)
- Platform account role tiers and platform admin management UI not implemented
- MySQL 8 empty-schema verification not re-run for V1/V2/V4/V6 in this pass
```

```text
Date: 2026-12-19
Commit: working tree (Apple-style design tokens + 4 sample pages)
Checks:
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify
- make verify-e2e
- Playwright real Chrome screenshot/walkthrough on 1440x900 (login, dashboard, work-orders list, work-order detail)
Result: all passed (7 frontend unit tests; backend 9 classes/27 tests; Playwright 3 passed; screenshots in e2e/demo-screenshots/apple-style)
Visual checks:
- body background #f5f5f7, text #1d1d1f, card radius 14px, token shadow, system font stack active
- button focus-visible ring rgba(0,113,227,.35) 0 0 0 3px; input focus ring visible; reduced-motion transition disabled
- contrast guard: #0071e3, #1f6feb, #0f766e on white >= 4.5:1; pale color #f2d675 auto-darkened
Unverified / failing:
- Dark mode, responsive/mobile breakpoints not implemented
- 7 non-sample pages still contain legacy hardcoded scoped colors (shared token overrides apply)
- Full WCAG AA audit, screen-reader and full keyboard walkthrough not executed
```

```text
Date: 2026-12-19
Commit: working tree (tenant branding)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
- make generate-db-schema
Result: all passed (V4__tenant_branding.sql + V5__tenant_branding_demo_seed.sql; TenantBrandingIntegrationTest 3, theme.spec.ts 6, Playwright 3 passed: main-flow + aftersales-flow + tenant-branding)
Unverified / failing:
- Tenant branding edit UI, logo upload and pre-login tenant branding are not implemented
- Vite single-chunk >500 kB warning remains non-blocking
- MySQL 8 empty-schema verification not re-run for V1..V4 in this pass
Follow-up:
- Re-run MySQL 8 empty-database validation against V1 + V2 + V4
```

```text
Date: 2026-12-19
Commit: working tree (aftersales vertical slice)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- pnpm run typecheck && pnpm run build
- make verify-e2e
- make generate-db-schema
Result: all passed (V2__aftersales.sql + V3__aftersales_demo_seed.sql; 48 tables; backend tests green including AftersalesIntegrationTest 6; Playwright 2 passed: main-flow + aftersales-flow)
Unverified / failing:
- MySQL 8 empty-schema verification not re-run for V1 + V2 in this pass
- Vite single-chunk >500 kB warning remains non-blocking
- AC-4 cross-store transfer, stocktake/purchase, reversal approval and rework linkage are not implemented
Follow-up:
- Re-run MySQL 8 empty-database validation against V1 + V2
- Add AC-4 / AC-6 reversal / rework tests when the next slice lands
```

```text
Date: 2026-12-19
Commit: working tree (frontend theme, responsive and token cleanup)
Checks:
- pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- pnpm --dir e2e exec playwright test --reporter=line
Result: all passed (frontend 11 unit tests; backend tests green; Playwright 6 passed: main-flow, aftersales-flow, platform-flow, tenant-branding, theme-responsive x2)
Visual checks (real Chrome):
- Light/dark tokens applied; theme toggle persists via localStorage and tenant accent re-applies on switch
- Automated text contrast audit: 39 page/theme/viewport combinations, 0 failures below WCAG AA thresholds
- Responsive overflow audit: desktop 1440, tablet 900, mobile 390; login, dashboard, all tenant list/detail pages and platform pages have no page-level horizontal overflow
- Keyboard focus rings verified on buttons, inputs, and menu items; hover/disabled states checked
- Hardcoded color scan: no hex/rgb/hsl literals in frontend-admin/src/views, layouts, or components
Accessibility audit:
- axe-core WCAG 2.2 AA (wcag2a, wcag2aa, wcag21a, wcag21aa, wcag22aa) run in real Chrome over login, all tenant list pages, sales order/work order details, mobile pages and platform pages
- 0 violations after Element Plus tag transition completes; fixed missing store selector aria-label and focusable descriptions scroll regions
- axe incomplete items remain manual-review candidates: color-contrast on complex/background-gradient surfaces and th-has-data-cells
Unverified / failing:
- Vite single-chunk >500 kB warning remains non-blocking
- Screen-reader manual walkthrough not executed; axe color-contrast incomplete items still require manual review
- Existing list/detail views log unhandled API errors during route transitions; unrelated to styling and not changed in this pass
```

```text
Date: 2026-12-19
Commit: working tree (approval engine + aftersales parts ops)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build
- pnpm --dir e2e exec playwright test --reporter=line
- bash scripts/generate-db-schema.sh
Result: all passed (backend 38 tests incl. ApprovalConditionEvaluatorTest 4, ApprovalEngineIntegrationTest 3, AftersalesPartsOpsIntegrationTest 2, AftersalesReversalReworkIntegrationTest 2; frontend 11 unit tests; Playwright 8 passed incl. approval-parts-ops x2; schema 56 tables)
Scope:
- erp-approval module: declarative condition matching, store/default priority, role/user steps, withdraw/cancel, todo/mine/detail API, rule CRUD, audit actions, AFTER_COMMIT ApprovalCompletedEvent
- Existing SPECIAL_DELIVERY, AFTER_DISCOUNT, PERIOD_REOPEN migrated; reopen now requires approval before REOPENED
- Aftersales: cross-store transfer with cost conservation, stocktake freeze + loss/gain adjustment, reversal (AFTERSALES_MANAGER + STORE_FINANCE) with re-settlement, rework linked to closed original work order with STORE_INTERNAL default
- Frontend: approval center, transfers page, stocktakes page, work-order rework/reversal entries
Unverified / failing:
- Real e-sign/payment/OCR/OSS/Redis/Outbox not implemented
- Parts purchase order receiving and real invoice tax red-flush not implemented
- Vite single-chunk >500 kB warning remains non-blocking
- Full axe/WCAG AA audit and screen-reader walkthrough remain open
```

## 质量维度

```text
Date: 2026-12-19
Commit: working tree (parts procurement, payables and tax invoice lifecycle)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build
- pnpm --dir e2e exec playwright test --reporter=line
- make generate-db-schema
Result: all passed (backend 48 tests incl. AftersalesPurchaseIntegrationTest 4, PayableAndInvoiceRegistrationIntegrationTest 2, TaxInvoiceIntegrationTest 3, ApprovalConditionEvaluatorTest 5; frontend 11 unit tests; Playwright 11 passed incl. parts-procurement x3; schema 62 tables)
Scope:
- erp-approval ApprovalGuard SPI; PART_PURCHASE approval rules; supplier master data
- Parts purchase order/submit/cancel, batch receipt with freight allocation, FIFO batch creation, payable creation, original-batch purchase return and unpaid payable reduction
- Payable query and bank-transfer payment registration with fin_payment_txn(OUT); input invoice registration only
- TaxInvoiceProvider + DemoTaxInvoiceProvider; output invoice issue, full red-flush, current-period void, reissue with original invoice link, archive reference
- ReversalInvoiceApprovalGuard blocks reversal approval with 409 while an ISSUED invoice exists; re-settlement required before reissue
- Frontend: /aftersales/purchase-orders, /finance/payables, /finance/invoices; parts stock purchase entry
Unverified / failing:
- MySQL 8 empty-database migration for V1 -> V14 not re-run in this pass (Docker daemon unavailable locally)
- Vite single-chunk >500 kB warning remains non-blocking
- Existing list/detail views log unhandled API errors during route transitions; unrelated to this change
Follow-up:
- Run MySQL 8 prod/local-docker empty-database migration and health checks for V1 -> V14
```

1. **需求符合度：** 已批准规格中的正常流程、异常流程、权限和数据结果。
2. **测试：** 单元、集成、端到端和回归测试的覆盖范围与结果。
3. **构建与静态检查：** 构建可复现，格式、lint、类型检查通过。
4. **数据一致性：** 迁移可执行，生成物与真实 schema 一致，约束有效。
5. **安全与隐私：** 授权、输入校验、敏感数据、审计和依赖风险。
6. **可靠性与性能：** 超时、重试、备份恢复及关键路径表现（适用时）。
7. **体验与无障碍：** 关键状态完整、键盘可用、目标标准达标。
8. **文档新鲜度：** 权威文档与实际行为一致，链接有效。

## 每次交付的最低验证门槛

- 先运行与改动最相关的窄范围检查。
- 项目工具链建立后，再运行仓库约定的完整测试、lint 和构建；没有配置时明确说明。
- 把验收项映射到实际检查或人工验证步骤，并记录命令、日期、提交和结果。
- schema 变化时重新生成 [db-schema.md](generated/db-schema.md) 并检查无差异。
- 未执行的检查、已知失败和未解决问题如实列出，并登记需要跟踪的技术债。

## 记录格式

每次重要验证追加一条记录：

```text
Date:
Commit:
Checks:
Result:
Unverified / failing:
Follow-up:
```

```text
Date: 2026-12-19
Commit: working tree (Phase 1B security baseline and infrastructure)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
- bash scripts/generate-db-schema.sh
Result: backend 21 classes / 72 tests passed (incl. Phase1BSecurityInfraIntegrationTest 8, ProductionConfigTest 5); frontend typecheck passed, 4 test files / 18 tests passed, production build passed; Playwright 14 passed (23.9s); db-schema regenerated for 72 tables with V17 applied (0 physical foreign keys, Chinese remarks complete)
Scope:
- V17__phase1b_security_infra.sql adds sys_user.token_version, sys_user_session jti/refresh token/revocation columns, mst_customer mobile/id_card_no ciphertext capacity and HMAC blind index columns
- erp-infra: HS256 JwtTokenProvider (Access 2h / Refresh 7d, jti/sub/tid/sid/tv/act), PiiCryptoService (AES-256-GCM enc:v1 + HMAC-SHA256), DistributedLock/RateLimiter/SecurityStateStore Redis (StringRedisTemplate + Lua) and in-memory implementations selected by erp.redis.enabled
- erp-iam AuthService/AuthController/AuthInterceptor: login returns token + refreshToken + expiresInSeconds; /api/auth/refresh rotates tokens; /api/auth/logout blacklists JTI and revokes session; revokeUserTokens increments token_version for immediate kick-out; login locks after 5 consecutive failures for 15 minutes and clears on success; platform IMPERSONATED read-only support sessions remain intact
- ApiRateLimitInterceptor: login/IP and API/read-write sliding windows return 429 with Retry-After; thresholds configurable via erp.security.*
- VehicleService/SalesOrderService lock and deliver plus AftersalesInventoryService issue/return and AftersalesStocktakeService create/adjust acquire DistributedLock (sorted multi-key acquisition, release after transaction)
- PII: MasterController create/update encrypt mobile and idCardNo, list masks and decrypts for display only, /pii decrypts with SENSITIVE_READ audit; CustomerFacade findByMobile matches ciphertext blind index or legacy plaintext; CRM duplicate candidates and new leads coordinate via lock and partial index
- TraceIdFilter reads/generates X-Trace-Id, propagates response header and MDC; AuthInterceptor adds tenantId/storeId/userId; application.yml/prod/local-docker log pattern includes MDC fields
- Frontend: session store persists demo-refresh-token and calls /api/auth/logout on signOut; client.ts single-flight refresh queue replays concurrent 401 requests and clears session on refresh failure; client.spec.ts covers concurrent single-flight, token rotation and refresh failure
Unverified / failing:
- Real Redis 7.x instance path (RedisDistributedLock/RedisRateLimiter/RedisSecurityStateStore) has not been exercised against a live Redis in this pass; demo/H2 uses in-memory implementations and no local Redis server/docker daemon is available
- MySQL 8 empty-database migration for V1..V17 has not been re-run in this pass
- Vite single-chunk >500 kB warning remains non-blocking
- Legacy mst_customer plaintext seed rows are decrypted on read (compatibility) but not backfilled to ciphertext; crm_lead.mobile remains plaintext
Follow-up:
- Run MySQL 8 + Redis 7 integration in a test environment and backfill legacy PII rows
- Implement AJ-Captcha and high-sensitivity hourly/daily quotas (TD-013)
```


```text
Date: 2026-12-19
Commit: working tree (Phase 1A baseline convergence)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- make verify-e2e
- bash scripts/generate-db-schema.sh
Result: backend 61 tests passed (including Phase1ABaselineConvergenceIntegrationTest 8), frontend 16 unit tests passed and build passed, Playwright 14 E2E passed (22.5s), db-schema regenerated for 72 tables
Scope:
- Cost fields nulled for unauthorized roles; PII idCardNo masking; scoped roles and SELF/REGION/ALL data scope; frontend X-Store-Id/menu/dashboard filters
- WAREHOUSE_KEEPER unified; sales consultant write permissions revoked; FINANCE downPaymentCents and deferred financeApprovalFileId; IN_STORE certificate handover via domain event
- Blind stocktake bookQty hiding, zero-diff unfreeze, ref_cost fallback, frozen stock issue 409, freight remainder allocation, reversal/transfer PeriodGuard, transfer internal AR/AP, cashier reject, period close pending cashier guard, vehicle purchase input invoice
- VehicleService no longer writes sal_delivery_record; CRM direct cross-domain SQL replaced by ports; acme.sh pinned to 3.0.7
Unverified / failing:
- MySQL 8 empty-database migration not re-run in this pass
- Vite single-chunk >500 kB warning remains non-blocking
- Real external e-sign/payment/OCR/OSS/Redis not implemented
Follow-up:
- Re-run MySQL 8 empty-database migration for V1..V16
- Split frontend bundle by route
```

```text
Date: 2026-12-21
Commit: working tree (inspection convergence wave 1)
Checks:
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-bootstrap -am test -Dtest=InspectionConvergenceIntegrationTest,ModuleBoundaryArchitectureTest -Dsurefire.failIfNoSpecifiedTests=false
Result: all passed (backend 27 test classes / 116 tests, 0 failures/errors; frontend vue-tsc passed, 5 test files / 22 tests passed, vite build passed; convergence integration tests 10 + architecture guard tests 2)
Scope:
- Operating analytics role tabs: SERVICE_ADVISOR defaults to aftersales only, AFTERSALES_MANAGER/WAREHOUSE_KEEPER get inventory/aftersales, backend allows read-only access with store scope and part/vehicle cost trimming, frontend tab routing driven by role capabilities
- Audit: AuditLogQueryService.targetTimeline fail-closed on unknown targetType, SELF ownership check for sales/after-sales targets, store mismatch returns 404; AuditAspect failure branch uses recordRequiresNew
- Vehicle lock expiry publishes VehicleLockExpiredEvent from erp-vehicle; erp-sales listener clears vehicle_unit_id and vin only for unsettled undelivered orders
- Sales price change only before delivery/settlement, rejects when received > new price with 409, synchronizes receivable via ReceivableFacade.syncOrderTotal
- Reconciliation SUPPLEMENT creates fin_payment_order(SUCCESS) + fin_payment_txn(IN) + paid supplement receivable idempotently in transaction; openDiffCount joins fin_reconciliation_batch by bill_date
- Aftersales issue/return and stocktake approval guard closed periods with 409; VoucherExportService filters by accounting_period, aligns KINGDEE/YONYOU scope, writes UTF-8 BOM
- AnalyticsExportService matches headers for all operating/finance/after-sales/CRM drilldowns; AnalyticsSummaryService refreshes original delivery-period dynamic margin on vehicleUnitId events; HrSyncService skips locked stores and logs without aborting other stores
- REGION switchToAllStores aggregates only permittedStoreIds; ApprovalFacade ensureVisible/todo support REGION authorized stores; IamManagementService.assignRoles replaces only the target scopeStoreId bindings while keeping other-store roles and last GROUP_ADMIN guard
- ModuleBoundaryArchitectureTest scans business module JdbcTemplate SQL for cross-module table prefixes (whitelist + erp-analytics read-only exception) and requires tenant_id predicates
- ADR-010 batch 1: analytics dynamic SQL parameterized (SqlCondition), `${storeIds}` removed, AnalyticsSummaryService routed through AnalyticsQueryExecutor, ana_* writes are idempotent UPSERT with stale-key cleanup, and ModuleBoundaryArchitectureTest now enforces jdbc-template-baseline.txt, analytics executor-only JdbcTemplate, no @InterceptorIgnore, and tenant_id on SQL annotations; ModuleBoundaryArchitectureTest, Phase3BDataAnalyticsIntegrationTest and Phase3B2AftersalesCrmAnalyticsIntegrationTest pass
- ADR-010 batch 2: all analytics SQL moved to infrastructure query classes; all 38 business-module JdbcTemplate files migrated to MyBatis-Plus Mappers; cross-module reads routed through erp-infra ports/Facades; jdbc-template-baseline.txt is empty; ModuleBoundaryArchitectureTest extended with application-SQL and Mapper cross-module checks; backend full `mvn -q test` passes 130 tests (0 failures, 0 errors), adding regression coverage for cross-store part return (batch/stock/txn/payable), delivery derivative tenant isolation, CRM tenant-wide campaign visibility, and IAM role-code lookup
- Docs: archived CRM and parts-procurement plans; aligned module/table counts (14 modules, 94 tables, 5 ana_*); clarified REGION vs hr_department, phase-1 built-in roles vs phase-2 dynamic permissions/sys_org_unit, phase-2 product extensions; updated TD-003/TD-015/TD-016 and added TD-017/TD-018/TD-019
Unverified / failing:
- MySQL 8 + Redis 7 real-environment full test/migration run not executed in this pass (H2 + in-memory lock/limiter only)
- Real external e-sign/payment/OCR/OSS/WeCom/DingTalk integration and frontend-mobile remain roadmap items
Follow-up:
- Run backend full suite and V1 migration against MySQL 8 + Redis 7 in test environment; configure CORS origins and JSON structured logging
```

```text
Date: 2026-12-24
Commit: working tree (ERP help assistant & build-time knowledge bundle)
Checks:
- node scripts/build-knowledge-bundle.mjs (run twice, manifest/file sha256 identical)
- make verify-backend
- make verify-frontend
- cd frontend-admin && pnpm test
Result: all passed (backend 136 tests, 0 failures/errors; frontend vue-tsc passed, 6 test files / 25 tests passed, vite build passed; knowledge bundle deterministic across two runs)
Scope:
- Added docs/help/*.md (6 frontline business manuals) and scripts/build-knowledge-bundle.mjs (zero-dependency Node ESM) producing manifest.json/chunks.json/routes.json/glossary.json/unsupported.json/guards.json under backend/erp-assistant/src/main/resources/knowledge-bundle
- Added Makefile build-knowledge target and updated deploy/docker/backend.Dockerfile to generate the bundle during Docker build
- Added ai_assistant_session/ai_assistant_message (96 tables total) with Chinese comments, extra_json and DataTableRegistry classification; regenerated V1__demo_init.sql and docs/generated/db-schema.md
- Added 15th module erp-assistant (depends only on erp-common/erp-infra): KnowledgeBundleLoader, BM25 KnowledgeSearchService, JDK HttpClient OpenAiCompatClient (SSE + tools), AssistantChatService (owner/tenant isolation, offline fallback, rate limit, retention cleanup), AssistantController SSE/REST
- Added frontend-admin assistant API + HelpAssistantDrawer mounted in AdminLayout (tenant side only), token-only styles, offline badge/retry, session history, feedback; added backend AssistantIntegrationTest and e2e/tests/assistant.spec.ts
Unverified / failing:
- Playwright E2E suite was not executed in this pass; e2e/tests/assistant.spec.ts is written but unrun
- Docker image build (`docker build`) was not executed in this pass
- External OpenAI-compatible API online path was only exercised against a local mock timeout server, not a real provider
- Real MySQL 8 / Redis 7 environment and tenant-branded HelpAssistant screenshot walkthrough remain unverified
Follow-up:
- Run `cd e2e && pnpm install && pnpm exec playwright test tests/assistant.spec.ts` against demo servers
- Run `make docker-build` to confirm the Docker build-stage knowledge generation works in CI
- Validate online LLM streaming + tool-calling against a real OpenAI-compatible endpoint with ERP_AI_API_KEY
```

```text
Date: 2026-12-24
Commit: working tree (knowledge bundle scope, Chinese-first language gate and release-time rebuild)
Checks:
- node scripts/build-knowledge-bundle.mjs (run twice, identical manifest.sha256)
- node --check scripts/build-knowledge-bundle.mjs
Result: passed — chunks=234, helpDocs=15, specDocs=10, routes=32, glossary=53, unsupported=28, guards=165
Scope:
- Added 9 module operation manuals under docs/help/: master data/customer/catalog, CRM, finance invoices/payables/refunds, operating & finance analytics, HR, approval center, audit/VIN trace, platform operations, help assistant
- Fixed scripts/build-knowledge-bundle.mjs: tenant-only route parsing (no duplicate/platform routes), explicit role checks, Approved-only specs, removed Draft and phase-2 planned content, glossary parsing, 165 guard translations, Simplified Chinese-first sanitizer
- Added build-time coverage gate (required help docs, modules, tenant routes, non-empty specs/glossary/guards) and language gate (public bundle content defaults to Simplified Chinese; only essential acronyms allowed)
- make verify/demo-up/docker-build and deploy/docker/backend.Dockerfile rebuild the knowledge bundle before compile; ADR-011 and ai-help-assistant spec updated with full coverage, language and release-sync requirements
- Extended KnowledgeSearchService module matching and AssistantChatService moduleFromPath for new modules
Unverified / failing:
- make verify-backend and make verify-frontend not yet re-run after the Java mapping change
- Docker image build not run in this pass
```

```text
Date: 2026-12-25
Commit: working tree (single-file gzip knowledge bundle, line-preserving answers, clickable page links, UI entry requirements)
Checks:
- node scripts/build-knowledge-bundle.mjs (run twice, identical manifest and gzip sha256)
- make verify-backend (29 test classes / 137 tests, 0 failures)
- make verify-frontend (vue-tsc + vite build passed)
- cd frontend-admin && pnpm test (7 files / 27 tests passed)
- make verify-e2e (23 tests passed)
Result: passed — chunks=232, helpDocs=15, specDocs=10, routes=32, glossary=53, unsupported=28, guards=165; bundleBytes=69254, payloadBytes=246508
Scope:
- Knowledge bundle is now a single gzip JSON (knowledge-bundle.json.gz, ~67 KB) plus manifest.json; removed unused keywords field and pretty-printed JSON; bundle directory is ignored by Git and regenerated by build scripts
- KnowledgeBundleLoader reads the gzip payload, validates its SHA-256 against manifest, and supports external knowledge-dir override
- Offline answers preserve newlines and step numbers; page names in answer body become clickable Markdown links rendered by HelpAssistantDrawer; route links are limited to the current user's permitted routes
- Design docs, product spec, help assistant manual and README now require each operation step to name the actual page, menu, button or form entry shown in the current UI
- Corrected help manuals against actual UI: vehicle purchase inbound, vehicle transfer/stocktake, sales order creation/payment/delivery, special approval, aftersales reception/parts purchase/transfer/stocktake, finance reconciliation/invoices/payables/refunds, IAM, platform operations, HR, audit, analytics
- make verify-backend, e2e webServer commands and Dockerfile rebuild the knowledge bundle before compile
- E2E fixed two pre-existing harness issues: exact text match for `admin-a` after HR accounts added, and `VITE_DEMO_MODE=true` for Playwright webServer so the onboarding form pre-fills the demo password
Unverified / failing:
- Docker image build not run in this pass
- External OpenAI-compatible API online path only exercised against local mock servers, not a real provider
```

```text
Date: 2026-12-25
Commit: working tree (sidebar business-domain navigation and help knowledge sync)
Checks:
- node scripts/build-knowledge-bundle.mjs
- cd frontend-admin && pnpm run typecheck && pnpm test && pnpm run build
- cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-assistant test
- make verify-e2e
Result: passed — knowledge bundle chunks=233, helpDocs=15, routes=32, glossary=53, unsupported=28, guards=165; frontend typecheck passed, Vitest 8 files / 37 tests passed, production build passed; erp-assistant tests passed; Playwright E2E 23/23 passed (28.1s)
Scope:
- AdminLayout sidebar changed to 2 top-level items + 7 collapsible business-domain groups; utils/menu.ts owns structure, role filtering, empty-group hiding and active-path mapping; menu.spec.ts covers GROUP_ADMIN, SALES_CONSULTANT, TECHNICIAN and WAREHOUSE_KEEPER
- AdminLayout listens to matchMedia('(max-width: 1024px)') to switch el-menu mode to horizontal with ellipsis disabled and horizontal scrolling; submenu popper uses theme tokens for light/dark readability; sub-menu title focus ring added
- scripts/build-knowledge-bundle.mjs parses frontend-admin/src/utils/menu.ts; docs/help/*.md menu names and sidebar structure synced; e2e/tests/analytics.spec.ts expands business-domain groups before selecting nested menu items; docs/FRONTEND.md and docs/DESIGN.md updated
Unverified / failing:
- None for this scope
```
