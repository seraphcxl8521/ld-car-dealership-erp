# ADR-010: 持久层写法与 SQL 边界

- 状态：Accepted
- 决策日期：2026-12-22
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[SECURITY.md](../SECURITY.md)、[ADR-001 模块化单体与多租户](001-modular-monolith-and-multi-tenancy.md)、[ADR-003 数据库核心模型](003-core-database-model.md)、[ADR-008 数据分析模块](008-data-analytics-and-read-model.md)、[tech-debt-tracker.md](../exec-plans/tech-debt-tracker.md)

---

## 1. 背景与问题

后端使用 MyBatis-Plus 作为主持久层，同时通过 `TenantLineInnerInterceptor` 与 `DataPermissionInterceptor` 在 MyBatis 语句上自动注入租户与数据权限范围。但现有代码里三种写法并存：

- MyBatis-Plus `BaseMapper` 承担了大部分实体的常规读写；
- 52 个主代码文件直接使用 `JdbcTemplate`（约 329 处调用），分布在业务模块、`erp-analytics`、`erp-platform` 与 `erp-infra`；
- 6 个 Mapper 接口内还混有 `@Select/@Update/@Insert/@Delete` 注解 SQL。

这带来四个实际问题：

1. **拦截器覆盖不一致**：`JdbcTemplate` 不经过 MyBatis-Plus 拦截器，租户与门店范围完全依赖手写 `tenant_id` 与范围谓词，和 `ADR-008` 原先“所有分析查询挂接两个拦截器”的表述冲突。
2. **SQL 文本散落在 Service 层**：`erp-analytics` 的 `OperatingAnalyticsService`、`FinanceAnalyticsService`、`AnalyticsSummaryService` 直接持有大段 SQL 文本块并拼接范围条件，业务编排与 SQL 拼装混在一起。
3. **动态 SQL 依赖字符串拼接**：`AnalyticsSupport.storePredicate` 返回 `" store_id IN (1,2)"`，`OperatingAnalyticsService.filterSql` 直接拼接数值，`AnalyticsReadModelMapper` 的 4 个 `@Select` 使用 `${storeIds}` 文本插值。
4. **现有守卫覆盖不全**：`ModuleBoundaryArchitectureTest` 只扫描 9 个业务模块的 `JdbcTemplate` 字面量，不检查 `erp-analytics`、注解 SQL、Mapper XML、`${}` 与 Service 层 SQL 字符串；`TD-003` 仍保留 40 余条历史跨模块直查白名单。

---

## 2. 约束

- **多租户与数据权限强隔离**：任何 SQL 都不能绕过租户隔离；允许使用原生 SQL 的模块必须显式带 `tenant_id` 并绑定数据权限范围，禁止 `@InterceptorIgnore(tenantLine = "true")`。
- **模块边界不可破**：业务模块之间禁止直连对方表或 Mapper；跨模块只读取数必须走 Facade / `erp-infra` 端口，或属于 `erp-analytics` 的显式只读例外。
- **写边界清晰**：`erp-analytics` 只允许写自己的 `ana_*` 汇总表；业务模块写操作默认走 MyBatis-Plus Mapper，以复用乐观锁、自动填充与拦截器。
- **迁移必须可控**：存量 `JdbcTemplate`（约 329 处）不可能一次清完，规则必须支持“先冻结增量、再分批清零”，不能让守卫上线即全红。
- **不作为本轮代码改动**：本次只固化决策与文档，实际重构、守卫实现和存量迁移另行排期。

---

## 3. 决策

### 3.1 分层收口：默认走 MyBatis-Plus Mapper，`JdbcTemplate` 只在白名单模块保留

- **业务模块（`erp-iam`、`erp-master`、`erp-approval`、`erp-vehicle`、`erp-sales`、`erp-crm`、`erp-aftersales`、`erp-finance`、`erp-hr`）**：新代码的实体读写统一使用 MyBatis-Plus Mapper；`JdbcTemplate` 不再作为默认持久层。复杂跨表只读查询优先放在本模块 Mapper（注解或 XML）；确需保留原生 SQL 时，只能使用 Mapper，或经 ADR 例外批准后保留在对应模块。
- **`erp-analytics`**：复杂跨表只读聚合与下钻保留“只读聚合架构例外”，允许通过分析查询层直接读取业务表，但只允许 `SELECT`；`ana_*` 汇总表的写入统一走 `AnalyticsReadModelMapper`（注解或 XML）。
- **`erp-platform` 与 `erp-infra`**：`erp-platform` 的平台表（`plt_*`）与 `erp-infra` 的审计、Outbox、可观测等基础设施查询继续允许 `JdbcTemplate`，作为白名单模块管理。
- **业务模块的写操作（`update/execute`）优先迁移**：绕过 MyBatis-Plus 的写 SQL 不享受乐观锁与自动填充，风险高于只读，存量治理时先处理。

### 3.2 分析查询的运行机制：保留只读例外，但修正文档表述与执行边界

- **修正 ADR-008 的表述**：分析查询当前主要走 `JdbcTemplate`，不经过 MyBatis-Plus 的两个拦截器；“所有分析查询必须挂接两个拦截器”与事实不符。正确边界是：
  - 走 MyBatis Mapper 的分析查询继续受 `TenantLineInnerInterceptor` 与 `DataPermissionInterceptor` 保护；
  - 走 `AnalyticsQueryExecutor` 的只读查询不经过拦截器，必须由分析层显式绑定 `tenant_id` 与 `AnalyticsSupport.Scope` 生成的门店/本人范围。
- **`AnalyticsQueryExecutor` 保留为分析读路径的唯一出口**：禁止 `erp-analytics` 的 Service 直接注入 `JdbcTemplate`；执行器只暴露只读方法，不提供 DML 能力。SQL 文本统一放在 `analytics/infrastructure` 下的查询类或 Mapper，Service 不再持有 SQL 字符串。
- **`ana_*` 写入统一走 `AnalyticsReadModelMapper`**：将现有 `DELETE + INSERT` 升级为基于业务唯一键的幂等 `UPSERT`，写入仍显式带 `tenant_id` 与 `store_id`，不依赖拦截器。
- **业务表只读聚合仍可跨模块读取**：按 `ADR-008` 的只读例外，`erp-analytics` 可读取业务表执行聚合与下钻，但不得对非 `ana_*` 表执行任何写语句。

### 3.3 动态 SQL 与参数绑定规则

- **所有值参数化**：SQL 中的值一律通过 `?` 参数数组或 `#{...}` 绑定；禁止把外部输入、数值或枚举直接拼进 SQL 文本。
- **动态片段只拼常量**：允许按条件拼接 SQL 常量片段（如 `AND b.id = ?`），但片段本身不能包含用户输入；拼接后的最终 SQL 只能包含占位符，不能包含数据值。
- **`IN` 列表参数化**：`JdbcTemplate` 侧使用 `NamedParameterJdbcTemplate` 展开参数；MyBatis 侧使用 `<foreach>`；不再拼接 `"1,2,3"` 字符串，也不使用 `${storeIds}` 文本插值。
- **`${}` 仅限极少数例外**：原则上禁止 `${}`；确需动态表名/排序字段时，必须来自代码内白名单枚举并集中审计，不能接收请求参数。
- **分析层范围谓词统一构造**：`AnalyticsSupport.Scope` 继续负责解析范围，但输出应改为参数化的条件对象（条件片段 + 参数列表），由查询层统一拼装，不再返回纯字符串。

### 3.4 测试期守卫：先冻结增量，再按风险清零

- **不引入 ArchUnit 或外部 SQL 扫描工具**：扩展现有 `ModuleBoundaryArchitectureTest`（JUnit 源码扫描），覆盖：
  - 白名单模块之外的 `src/main` 禁止出现 `JdbcTemplate`；
  - 业务模块 Service 不得持有 SQL 字面量；
  - 所有 SQL 禁止字符串拼接值、禁止 `${}`（除集中登记的例外）；
  - `@Select/@Update/@Insert/@Delete` 与 Mapper XML 必须显式带 `tenant_id`（平台表除外）；
  - `erp-analytics` 的 Service 不得直接注入 `JdbcTemplate`，只能通过 `AnalyticsQueryExecutor`；
  - `erp-analytics` 继续禁止对非 `ana_*` 表执行 DML。
- **第一阶段用基线快照冻结增量**：为现有违规生成静态基线文件，守卫只对新增违规报错，保证 CI 可绿；随后按模块、按风险逐步降低基线，直至清零。
- **目标状态**：白名单模块之外不再出现 `JdbcTemplate`；所有 SQL 参数化；业务模块写操作全部走 MyBatis-Plus Mapper；`TD-003` 白名单只减不增。

### 3.5 存量治理顺序

1. **先修分析层动态拼接**：移除 `OperatingAnalyticsService.filterSql` 的数值拼接、`AnalyticsSupport.storePredicate` 的字符串返回、`AnalyticsReadModelMapper` 的 `${storeIds}`，改为参数化条件对象。
2. **再迁业务模块写操作**：优先迁移通过 `jdbcTemplate.update/execute` 执行的写 SQL（`erp-aftersales` 约 39 处、`erp-iam` 约 22 处、`erp-approval` 约 8 处等），让写路径回到 Mapper 的乐观锁与自动填充。
3. **最后迁业务模块只读查询**：按模块清零 `JdbcTemplate` 只读查询；跨模块只读的 `TD-003` 白名单逐条端口化或迁入本模块 Mapper，只减不增。
4. **模块顺序按风险与改动量决定**：不要求一次性完成全部 329 处；每个模块的迁移以现有集成测试回归通过为准。

---

## 4. 备选方案与取舍理由

| 决策维度 | 备选方案 | 放弃原因 |
| --- | --- | --- |
| 持久层策略 | 全部统一为 MyBatis-Plus，业务与分析模块都禁用 `JdbcTemplate` | 分析模块存在大量跨表聚合、动态范围与复杂 SQL，强行迁回 MyBatis 会增加语句拆分、权限语义变化与回归风险，短期收益不足 |
| 持久层策略 | 维持 `JdbcTemplate`、MyBatis 与注解 SQL 三种写法并存，不规定默认路径 | 规范会继续漂移，新代码缺少默认选择，拦截器覆盖范围持续不一致 |
| 分析查询权限 | 要求所有分析查询改走 MyBatis 拦截器 | 当前分析查询依赖显式 `tenant_id` 与 `Scope` 构造，迁移面大；先接受只读例外并修正文档表述与执行出口更可控 |
| 动态 SQL | 允许受控字符串拼接，只要值经过 `Long.parseLong` 或白名单校验 | 每新增一个查询都要重新证明安全，审计成本高；参数化更简单且可静态验证 |
| 守卫机制 | 引入 ArchUnit 或外部 SQL 检查工具 | ArchUnit 管不到 SQL 内容与 `${}`；外部工具引入额外依赖与配置；现有 JUnit 源码扫描已覆盖同类规则，扩展成本最低 |
| 存量治理 | 一次性把 329 处 `JdbcTemplate` 全部迁完 | 改动面过大、风险集中，容易在迁移中改变权限语义；先冻结增量、再按风险分批迁移更可控 |

---

## 5. 影响与验证方式

- **影响范围**：
  - `ARCHITECTURE.md` 的持久层说明、模块边界条款与 ADR 列表；
  - `ADR-008` 中关于分析查询拦截器与只读例外的表述；
  - `ModuleBoundaryArchitectureTest` 的扫描范围与基线机制；
  - `TD-003` 白名单的冻结与逐条销号。
- **实施记录（2026-12-22，第 1 批）**：
  - 分析层动态 SQL 已参数化：`AnalyticsSupport.storeCondition/selfCondition/userCondition` 输出 `SqlCondition`（常量片段 + 参数），`OperatingAnalyticsService`、`FinanceAnalyticsService` 不再拼接数值/ID；`AnalyticsReadModelMapper` 的 4 个 `${storeIds}` 改为 MyBatis `<script>` + `<foreach>`。
  - `erp-analytics` 只有 `AnalyticsQueryExecutor` 持有 `JdbcTemplate`；`AnalyticsSummaryService` 改注入 `AnalyticsQueryExecutor`；`ana_*` 写入改为 `ON DUPLICATE KEY UPDATE`（含 `id = VALUES(id)`），并按业务键清理本次重算未产出的旧行。
  - 架构守卫已扩展：`ModuleBoundaryArchitectureTest` 新增业务模块 `JdbcTemplate` 基线冻结（`jdbc-template-baseline.txt`，38 个存量文件）、`erp-analytics` 仅执行器可持有 `JdbcTemplate`、禁止 `@InterceptorIgnore`、注解 SQL 禁止 `${}` 且租户表须带 `tenant_id`。
  - **后续批次（2026-12-22，第 2 批）**：
    - 分析层 SQL 已全部迁入 `OperatingAnalyticsQueries`、`FinanceAnalyticsQueries`、`AnalyticsSummaryQueries`、`AnalyticsStoreQueries`（`analytics/infrastructure/query`），`SqlCondition` 下沉到 infrastructure；`AnalyticsSupport` 不再持有 SQL，`AnalyticsQueryService` 移除未使用的 `AnalyticsQueryExecutor` 注入。
    - 业务模块 38 个存量 `JdbcTemplate` 文件全部迁移到 MyBatis-Plus Mapper；业务模块 `src/main` 已无 `JdbcTemplate`，`erp-analytics` 仍仅 `AnalyticsQueryExecutor` 持有只读 `JdbcTemplate`，`erp-platform`/`erp-infra` 保留白名单。
    - 跨模块只读通过 `erp-infra` 端口或业务 Facade 收口：`IamApprovalReferenceQuery`、`IamRoleLookupQuery`、`CrmLeadOwnershipQuery`、`VehiclePurchaseQuery`、`CatalogDeactivationCheck`/`VehicleCatalogReferenceQuery`/`SalesCatalogReferenceQuery`/`AftersalesCatalogReferenceQuery`、`PartCatalogQuery`、`MasterBrandQuery`、`ApprovalSummaryQuery`、`TenantBrandingQuery`；`TD-003` 白名单已清零。
    - 跨店协作按原语义显式切换同租户 `ALL_TENANT` 上下文后再做业务校验（车辆/配件调拨、CRM 跨店查重、HR 越权审计）；`VehicleLockScheduler` 改为按活跃租户循环执行。
    - 守卫扩展：`ModuleBoundaryArchitectureTest` 新增 application 层 SQL 字面量检查、Mapper 注解跨模块检查、`${}`/`@InterceptorIgnore` 检查，并将 `jdbc-template-baseline.txt` 清零（0 个存量文件）。
    - 验证：`mvn -q test` 全量通过（130 tests，0 failures，0 errors）；补充跨店采购退货、交付衍生收入租户隔离、CRM 集团活动可见性与 IAM 角色编码查找回归测试。
- **后续实现验证**：
  1. 新增/扩展的守卫测试能对注入的违规样例失败、对合规代码通过（已随第 1 批落地，基线文件为 `backend/erp-bootstrap/src/test/resources/persistence/jdbc-template-baseline.txt`）；
  2. 首个迁移批次完成后，定向运行 `Phase3BDataAnalyticsIntegrationTest`、`Phase3B2AftersalesCrmAnalyticsIntegrationTest`、`DemoFlowIntegrationTest` 与对应模块的集成测试；
  3. 存量治理阶段每个模块清零后运行后端全量 `mvn test`，并核对 `ModuleBoundaryArchitectureTest` 基线只降不升；
  4. 所有 SQL 变更须确认参数化、`tenant_id` 显式约束与权限范围一致。

---

## 6. 关联需求与后续动作

- 关联：`ADR-001`（多租户与模块边界）、`ADR-003`（数据库规范）、`ADR-008`（分析只读例外）、`TD-003`（历史跨模块直查白名单）。
- 后续动作：
  1. 另开任务实现守卫基线与扫描扩展；
  2. 先完成分析层动态拼接治理与 `${storeIds}` 移除；
  3. 按模块迁移业务模块 `JdbcTemplate` 写操作与只读查询；
  4. 每完成一批更新 `TD-003` 白名单与 `docs/QUALITY_SCORE.md` 验证记录。
