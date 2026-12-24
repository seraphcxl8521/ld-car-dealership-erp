# ADR-009: 人力组织、外部考勤同步与员工绩效模块（`erp-hr`）架构

- 状态：Accepted
- 决策日期：2026-12-21
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[员工部门、考勤与绩效产品规格](../product-specs/hr-attendance-and-performance.md)、[组织架构与权限产品规格](../product-specs/iam-and-permissions.md)、[ADR-001 模块化单体与多租户](001-modular-monolith-and-multi-tenancy.md)、[ADR-002 外部集成与 Outbox](002-external-integrations-and-outbox.md)、[ADR-003 数据库核心模型](003-core-database-model.md)、[ADR-004 操作审计追溯](004-audit-trail-and-traceability.md)、[SECURITY.md](../SECURITY.md)

---

## 1. 背景与问题

在车行集团多门店经营中，除登录鉴权与业务单据外，管理层与人事团队还需要一套覆盖**部门组织、员工人事档案、钉钉/企业微信考勤同步与员工绩效考核**的统一能力（见 [hr-attendance-and-performance.md](../product-specs/hr-attendance-and-performance.md)）。

在现有模块化单体架构下，引入该能力面临四个核心架构取舍：
1. **人事组织与登录鉴权的边界冲突**：早期文档将部门组织树、企微/钉钉组织同步暂划在 `erp-iam`，但实际代码库中 `erp-iam` 仅管理门店（`sys_store`）、系统登录账号（`sys_user`）与 RBAC 权限。4S 店车间技师、洗车工、保洁等大量一线员工并无 ERP 登录账号，但仍需纳入部门、考勤与绩效管理；若将人事考勤绩效全部塞入 `erp-iam`，会导致安全鉴权模块膨胀并混杂 HR 业务规则。
2. **部门树与独立核算门店的关系**：全库数据权限与财务核算均以 `sys_store`（`store_id`）为核心隔离键；同时集团存在总部职能部门（如集团人事部、集团财务部）与门店内设部门（如展厅销售部、售后车间）。需要避免重写既有门店体系。
3. **外部考勤平台（钉钉/企微）的职责边界与覆盖冲突**：不同车行集团使用钉钉或企业微信，若在 ERP 内自建班次排班与考勤计算引擎，研发与维护成本极高；而若直接覆盖同步外部考勤，HR 人工改判的异常考勤会被次日定时任务冲掉。
4. **绩效自动取数与模块强隔离的矛盾**：员工绩效需要融合销售交车、售后产值/返修率、CRM 关怀履约等业务量化数据以及考勤数据，但 [ARCHITECTURE.md](../../ARCHITECTURE.md) 严禁业务写模块间直连对方表或产生循环依赖。

---

## 2. 约束

- **多租户与五重权限防护**：所有 `hr_*` 表必须包含 `tenant_id`，并按表级分类注册至 `DataTableRegistry` 接受 `TenantLineInnerInterceptor` 与 `DataPermissionInterceptor` 强校验（fail-closed）；普通员工默认 `SELF`，主管看本部门/门店，店长看本店，集团管理/集团人事看全集团。
- **表结构规范（ADR-003）**：所有 `hr_*` 表严格遵守 7 条建表强约束（Snowflake/TSID `BIGINT` 主键、禁用物理外键、`tenant_id` 作为联合索引最左前缀、中文表/列 `COMMENT`、非空 `created_at`/`updated_at` 且带默认与自动更新时间戳、可空 `extra_json`）。
- **外部凭证安全（SECURITY.md）**：钉钉/企微 `appSecret` 等密钥必须加密存储，任何查询接口与审计日志严禁回显明文。
- **模块零循环依赖**：`erp-hr` 不得直连 `erp-sales`、`erp-aftersales`、`erp-crm`、`erp-iam` 的数据库表或 Mapper，也不得引入循环 Maven 依赖。

---

## 3. 决策

### 3.1 新增独立业务模块 `erp-hr`，与 `erp-iam` 按「人事 vs 鉴权」解耦

在 `backend/` 下新增独立 Maven 模块 `erp-hr`（第 14 个后端模块；后续 `erp-assistant` 为第 15 个），并明确双域职责：

- **`erp-hr`（人力组织、考勤与绩效域）**：拥有**部门（`hr_department`）**、**员工档案（`hr_employee`）**、**钉钉/企微同步配置与日志（`hr_ext_sync_config`、`hr_ext_sync_log`）**、**考勤日结与月度锁（`hr_attendance_daily`、`hr_attendance_period_lock`）**、**考核方案与绩效考核单（`hr_perf_plan`、`hr_perf_plan_item`、`hr_perf_review`、`hr_perf_review_item`）**。
- **`erp-iam`（身份与权限域）**：专注**门店（`sys_store`）**、**系统账号（`sys_user`）**、RBAC 角色权限（`sys_role`/`sys_user_role`）与会话安全。
- **员工与系统账号解耦关联**：`hr_employee.user_id` 为**可空**逻辑关联（无物理外键），支持无 ERP 登录账号的一线员工独立建档、同步考勤与参加绩效考核。
- **离职事件联动**：当 `erp-hr` 同步或手工操作将**员工**置为离职（`RESIGNED`）且存在关联 `user_id` 时，在本地事务中发布 `EmployeeResignedEvent`（经事件/Outbox 投递），由 `erp-iam` 订阅执行 `sys_user` 禁用、递增 `token_version` 并清理会话，实现秒级踢下线；同步过程**绝不覆盖**员工在 `erp-iam` 中已配置的本地业务角色。

### 3.2 部门独立建树并挂载于现有门店体系

- 保持 `sys_store` 作为独立核算与数据权限主体的地位不变，不将门店与部门合并为单一泛化组织表。
- `hr_department` 归属于租户，通过 `store_id` 区分归属：`store_id = 0` 表示集团直属职能部门，`store_id > 0` 表示归属某具体门店的部门；部门内部通过 `parent_id` 与 `tree_path` 支持多级树形层级。
- 每位**员工**有且仅有**一个主部门**（`department_id`）及对应的主门店（`store_id`，与主部门一致），考勤与绩效单均归属其主部门/主门店；跨店兼岗业务权限继续通过 `erp-iam` 的 `sys_user_role.scope_store_id` 解决。
- 员工调岗或跨店调动时，已生成的历史**考勤日结**与**绩效考核单**保留当时的 `store_id` 与 `department_id` 快照，不回溯改写。

### 3.3 外部考勤同步策略：单租户单源 + 日结同步 + 人工修正防覆盖 + 月度锁定

- **单租户单一数据源**：租户级配置 `hr_ext_sync_config` 支持 `DINGTALK`（钉钉）、`WECOM`（企业微信）或 `MANUAL`（本地手工/导入）三选一。
- **标准 SPI + 模拟适配器**：在 `erp-hr` 内定义外部适配 SPI（`ExternalHrProvider`），提供钉钉与企微真实 HTTP 客户端骨架及 Demo 模拟适配器（`Mock`），确保无真实企业凭证时仍可完整联调与测试；待后续独立 `erp-integration` 模块落地时可平滑下沉 HTTP 传输层。
- **不重造排班考勤引擎**：直接同步钉钉/企微已计算完成的每日考勤结果（出勤、迟到、早退、缺卡、请假、加班）落入 `hr_attendance_daily`，支持定时增量拉取与后台手动指定日期补拉，单条失败不阻断整批并写入 `hr_ext_sync_log`。
- **人工修正防覆盖与月度锁**：HR 对**考勤日结**执行人工修正时，保留原始外部结果快照、记录修正原因与审计，并将记录标记为 `MANUALLY_ADJUSTED`，后续自动同步默认跳过覆盖；同时引入按 `(store_id, period_month)` 的**考勤月度锁定**（`OPEN` / `LOCKED`），锁定后禁止自动同步或直接修改（需授权解锁并留审计）。

### 3.4 绩效自动取数通过 `erp-infra` SPI 解耦，定档审批复用 `erp-approval`

```mermaid
flowchart TD
    Boot["erp-bootstrap"] --> HR["erp-hr"]
    HR --> Infra["erp-infra (SPI: PerformanceMetricProvider)"]
    HR --> Approval["erp-approval (HR_PERFORMANCE)"]
    Sales["erp-sales"] -. "实现销售指标 Provider" .-> Infra
    Aftersales["erp-aftersales"] -. "实现售后指标 Provider" .-> Infra
    CRM["erp-crm"] -. "实现CRM指标 Provider" .-> Infra
    HR -. "发布 EmployeeResignedEvent" .-> IAM["erp-iam"]
```

- **零跨模块直连表**：沿用 `erp-crm` 的成熟端口模式，在 `erp-infra` 定义只读端口 `PerformanceMetricProvider`（按 `tenantId`、`employeeId`/`userId`、起止日期/考核周期与指标码返回标准化数值）。由 `erp-sales`、`erp-aftersales`、`erp-crm` 各自实现所属领域的量化指标查询，`erp-hr` 仅依赖 `erp-infra` 聚合拉取并结合自身考勤指标完成计分。
- **审批复用与快照固化**：绩效考核单走 `DRAFT → [SELF_EVAL 可选] → MANAGER_EVAL → PENDING_APPROVAL → CONFIRMED` 状态机；定档审批复用 `erp-approval`（新增 `biz_type = HR_PERFORMANCE`），驳回退回 `MANAGER_EVAL`；考核单一旦提交审批，所有自动拉取的业务与考勤指标即固化为快照，不再漂移。

---

## 4. 备选方案与取舍理由

| 决策维度 | 备选方案 | 放弃原因 |
| --- | --- | --- |
| 模块归属 | 将部门/员工/考勤/绩效全部放进 `erp-iam` | `erp-iam` 是安全鉴权底座，混入考勤同步、绩效考核和无账号员工会导致职责失焦、安全回归面扩大 |
| 组织结构 | 建大统一 `sys_org_unit` 替代 `sys_store` | 现有表结构与声明式数据权限深度依赖 `store_id`，推翻重写迁移成本极高且收益低 |
| 考勤计算 | 在 ERP 内自建班次、排班、打卡规则引擎 | 钉钉与企微已具备成熟排班与审批能力，重复建设投入产出比低，且难以与一线员工日常打卡工具同步 |
| 绩效取数 | 给 `erp-hr` 开放类似 `erp-analytics` 的直查业务表例外 | `erp-analytics` 是纯只读 CQRS 读模型；`erp-hr` 是有写事务和审批状态的业务域，应坚守不直连他域表的铁律，且通过各域实现 Provider 能直接复用各域既有权威口径（如交车确认口径、返修率口径） |

---

## 5. 影响与验证方式

- **影响范围**：
  - `backend/` 新增 `erp-hr` 模块并在 `erp-bootstrap` 装配；
  - `erp-infra` 新增 `PerformanceMetricProvider` SPI 与 `EmployeeResignedEvent` 事件契约；
  - `erp-iam` 订阅 `EmployeeResignedEvent` 并在内置角色初始化中新增 `HR_ADMIN`、`STORE_HR`；
  - `erp-approval` 新增 `HR_PERFORMANCE` 业务类型支持；
  - `V1__init_schema.sql`（首次生产发布前压平基线）新增 `hr_*` 表并同步 `DataTableRegistry` 与 `docs/generated/db-schema.md`。
- **验证方式**：
  - 模块依赖编译检查（确认无循环依赖、无跨模块 Mapper 引用）；
  - `SchemaInitIntegrationTest` 校验全部 `hr_*` 表满足 7 条建表强约束与 `DataTableRegistry` 分类覆盖；
  - 集成测试覆盖：无账号员工建档、模拟钉钉/企微同步、人工修正防覆盖、考勤月度锁定拦截、离职事件触发 `erp-iam` 秒级踢下线、跨模块 SPI 自动拉数与审批定档、五重权限隔离（普通员工不可看他人绩效）。
