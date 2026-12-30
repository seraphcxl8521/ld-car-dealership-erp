# 全链路操作审计与追溯产品规格（Audit Trail & Traceability）

- 状态：Approved
- 最近更新：2026-12-30
- 关联文档：[产品规格索引](index.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[ADR-004 全链路操作审计](../design-docs/004-audit-trail-and-traceability.md)、[ADR-018 基础设施标准化](../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)、[组织架构与权限规格](iam-and-permissions.md)、[SECURITY.md](../SECURITY.md)

---

## 1. 背景、问题与目标用户

全仓已完成核心业务写操作的审计埋点，并已完成第一轮加固；以下为最初排查出的四类缺口与一处能力空白（均已落地，见“当前落地状态”）：
1. **16 个写接口漏记审计**：涵盖 `erp-iam` 认证链路（登录/登出/切换门店；原刷新接口已按 ADR-018 下线）、`erp-crm`（更新线索、更新关怀规则、维保预约 5 个动作）、`erp-aftersales`（创建合同、实盘录入）、`erp-hr`（组织同步）、`erp-analytics`（手动重算）及 `erp-platform`（平台登录）。
2. **失败审计几乎空白**：`AuthInterceptor` 与 `GlobalExceptionHandler` 对 401/403 及写操作拒绝未统一落库 `result = FAIL`，且缺少独立事务（`REQUIRES_NEW`）防回滚丢失。
3. **风险等级与上下文字段缺失**：`AuditService` 误判导致 `risk_level` 全为 `NORMAL`，且缺少来源 IP（`client_ip`）、链路号（`trace_id`）及高危变更的字段级对比（`changed_fields_json`）。
4. **缺少查看入口**：租户侧无通用操作审计查询接口与 PC 管理页面，也无 VIN 整车追溯与单据内嵌操作时间轴。

**目标用户**：集团管理员（`GROUP_ADMIN`）、集团财务主管（`GROUP_FINANCE`）、大区经理（`REGION_MANAGER`）、门店总经理（`STORE_GM`）、门店财务（`STORE_FINANCE`），以及在单据详情页查阅本人可见单据非敏感时间轴的业务人员。

### 当前落地状态（2026-12-21）

- **核心能力已落地**：`sys_audit_log` 已补齐 16 个写接口埋点、`client_ip`/`trace_id`/`changed_fields_json`、风险分级、独立事务失败审计、全局分页查询、VIN 时间轴、单据内嵌时间轴及 PC 操作审计日志页；`AuditLogQueryService` 已按 `ALL_TENANT`/`REGION`/`STORE` 过滤并对成本动作裁剪。
- **本次加固项**：`AuditLogQueryService.targetTimeline()` 对未知 `targetType` fail-closed（返回 400），对 `SELF` 数据范围强制校验目标单据归属人（如 `sal_order.sales_consultant_id`、`aft_work_order.service_advisor_id`）等于当前 `userId`，他人单据返回 403；`AuditAspect` 异常分支改为 `auditService.recordRequiresNew(...)`，确保主事务回滚时失败审计仍落库；`ModuleBoundaryArchitectureTest` 静态约束后续新增的 `JdbcTemplate` 查询必须带 `tenant_id` 且不得跨模块直查。
- **仍待后续**：普通 `GET` 访问日志、ELK/SLS/OSS WORM 归档、`@AuditLog` 全量目标标识与 Diff 统一契约仍按非目标/技术债推进。

---

## 2. 目标与非目标

### Goals
1. **全量写操作零漏记**：补齐全部 16 个漏记写接口（租户侧入 `sys_audit_log`，平台登录入 `plt_audit_log`）。
2. **统一失败审计与风险分级**：通过 `AuditService.recordRequiresNew(...)` 在 401/403 越权拦截及写操作异常拒绝时可靠落库 `result = FAIL`；修复 `risk_level` 正确区分 `HIGH` / `NORMAL` / `SENSITIVE_READ`。
3. **自动采集上下文与高危 Diff**：`sys_audit_log` 增加 `client_ip`、`trace_id`、`changed_fields_json` 三列；Filter/Interceptor 自动采集来源 IP 与链路追踪号；对高风险变更（改价、特批、角色/权限变更、员工调岗/离职、考勤修正/解锁、绩效校准）写入脱敏后的结构化 `changed_fields_json`。
4. **提供多维查看与追溯入口**：新增只读查询 API（全局分页筛选、VIN 全生命周期时间轴、单据内嵌时间轴），PC 端新增「系统管理 → 操作审计日志」页面并在销售订单详情与维保工单详情嵌入「操作时间轴」。
5. **权限隔离与防底价旁路**：新增权限码 `audit:log:view`，按数据范围分层可见；写入侧统一脱敏，单据时间轴对无成本权限的角色过滤底价/成本条目；严格 Append-only。

### Non-goals（一期不做）
- 不对普通列表/看板 `GET` 查询（含按权限裁剪后的底价/毛利页面浏览）写入 `SENSITIVE_READ`，防止撑爆数据库；仅保留看明文 PII、CSV/凭证导出与白名单查询记 `SENSITIVE_READ`。
- 不落库整表 `before_json` / `after_json` 全量快照。
- 不在本期引入独立 ELK/SLS 外部日志平台或 OSS WORM 定时归档任务（归档仍按 [ADR-004](../design-docs/004-audit-trail-and-traceability.md) 运维规划推进）。

---

## 3. 核心业务规则

### 3.1 采集补齐清单（16 处写接口）
- **`erp-iam`（3 项 + 后续新增）**：`POST /api/auth/login`（成功/失败均记 `AUTH`）、`POST /api/auth/logout`、`PUT /api/auth/store`（切换门店）；原 `POST /api/auth/refresh` 已按 ADR-018 下线，`POST /api/auth/change-password` 已补记 `AUTH` 审计。
- **`erp-crm`（7）**：`PUT /api/crm/leads/{id}`、`PUT /api/crm/care-rules/{id}`、以及维保预约 `POST /api/crm/appointments`、`PUT .../reschedule`、`POST .../cancel`、`POST .../arrive`、`POST .../no-show`。
- **`erp-aftersales`（2）**：`POST /api/aftersales/work-orders/{woId}/contracts`、`POST /api/aftersales/stocktakes/{id}/count`。
- **`erp-hr`（1）**：`POST /api/hr/sync/organization`（与考勤同步对齐，除 `hr_ext_sync_log` 外同步写 `sys_audit_log`）。
- **`erp-analytics`（1）**：`POST /api/analytics/recalc`（手动触发汇总重算）。
- **`erp-platform`（1）**：`POST /api/platform/auth/login`（记入 `plt_audit_log`，成功/失败均留痕）。

### 3.2 `AuditService` 增强、风险分级与独立事务失败审计
1. **自动上下文采集**：通过请求 Filter/Interceptor 提取客户端 IP（优先可信 `X-Forwarded-For` 首段或 `remoteAddr`）与 `trace_id`（优先请求头 `X-Trace-Id`，缺省自动生成并回写响应头 `X-Trace-Id`），存入上下文并在请求结束清理；`AuditService` 写入时自动填充 `client_ip` 与 `trace_id`。
2. **`risk_level` 正确判定**：
   - `SENSITIVE_READ` 分类默认 `risk_level = SENSITIVE_READ`；
   - 高风险动作（权限/角色变更、强制踢下线、特批放车、改价、退款、反结算、关账/反关账、盘点核销、考勤解锁、绩效校准、越权失败 `FAIL`）标记 `risk_level = HIGH`；
   - 其余常规写操作标记 `NORMAL`。
3. **独立事务失败审计（`REQUIRES_NEW`）**：
   - `AuditService.recordRequiresNew(...)` 使用独立事务提交，主事务回滚不影响失败审计落库；
   - `AuthInterceptor` 在 401/403 拦截时（含租户已识别的越权、代运营写拦截）写入 `result = FAIL`、`risk_level = HIGH`；
   - `GlobalExceptionHandler` 在处理 `403 Forbidden` 及写请求（`POST`/`PUT`/`PATCH`/`DELETE`）的业务拒绝/状态冲突异常时，若当前存在租户上下文且本次请求尚未写过失败审计，自动补录一条 `result = FAIL` 审计（防重复写入）。
4. **脱敏兜底与结构化 Diff**：
   - `changed_fields_json` 格式：`[{"field":"...","label":"...","before":"...","after":"..."}]`；
   - 写入前自动对敏感字段（`password`、`secret`、`token`、`idNo`、`bankAccount`、完整 11 位手机号）脱敏掩码。

### 3.3 多维只读查询接口与 PC 页面
1. **后端只读接口（严格 Append-only，无写接口）**：
   - `GET /api/audit-logs`：分页查询（`page`/`size`），支持按 `startTime`/`endTime`、`storeId`、`operatorName`、`category`、`riskLevel`、`result`、`action`、`bizNo`、`vin`、`actorType`、`keyword` 筛选；需具备 `audit:log:view` 权限，并按角色数据范围（`ALL_TENANT` / `REGION` / `STORE`）自动隔离。
   - `GET /api/audit-logs/vin/{vin}`：返回指定车架号的整车全生命周期操作时间轴（倒序，按租户与数据范围过滤，无 `vehicle:cost:view` 角色过滤成本项）。
   - `GET /api/audit-logs/target?targetType=...&targetId=...`：供单据详情页调用，校验调用方对目标单据所属门店的可见性，并对无成本查看权限的角色过滤底价/成本变更条目。
2. **PC 前端界面（`frontend-admin`）**：
   - 导航栏「系统管理」下新增 **操作审计日志**（`/system/audit-logs`，按 `audit:log:view` 控制显隐）：
     - Tab 1「操作审计列表」：多维筛选 + 快捷预设（全部 / 异常失败 `FAIL` / 高危操作 `HIGH` / 敏感读 `SENSITIVE_READ` / 平台代登 `IMPERSONATED`），表格展示时间、操作人、来源 IP、门店、分类/风险标签、动作、单据号/VIN、摘要、结果，支持点击「详情 / Diff」抽屉查看 `trace_id` 与字段级前后对比表格；
     - Tab 2「VIN 整车追溯」：输入 VIN 一键展示该车全生命周期时间轴。
   - 核心单据详情页（`SalesOrderDetailView.vue`、`WorkOrderDetailView.vue`）新增「操作时间轴」区块，直接调用 `GET /api/audit-logs/target` 展示可读历史与变更摘要。

### 3.4 权限矩阵

| 角色 | `audit:log:view` | 全局审计页可见范围 | 单据内嵌时间轴 |
| --- | --- | --- | --- |
| `GROUP_ADMIN`、`GROUP_FINANCE` | 有 | 全租户（含 `store_id = 0`） | 完整可见 |
| `REGION_MANAGER` | 有 | 辖区门店 | 完整可见 |
| `STORE_GM`、`STORE_FINANCE` | 有 | 本门店 | 完整可见 |
| 其他一线角色（销售/售后/库管/门店 HR 等） | 无（全局页 403） | 无权访问 | 仅在有权查看的单据内可见非成本/非敏感摘要 |

---

## 4. 验收标准（Given / When / Then）

### AC-1：漏记写接口与认证链路全覆盖
- **Given** 租户管理员登录系统、切换门店、更新线索、新建并取消维保预约、触发 HR 组织同步与分析手动重算，并登出；平台管理员登录平台端。
- **When** 查询 `sys_audit_log` 与 `plt_audit_log`。
- **Then** 上述全部操作均有对应审计记录，且每条记录均自动填充非空的 `client_ip` 与 `trace_id`。

### AC-2：失败审计独立事务落库与 `risk_level` 正确分级
- **Given** 销售顾问尝试调用无权限的管理员接口或越权访问他店接口触发 `403`；财务执行敏感导出。
- **When** 校验 `sys_audit_log`。
- **Then** 403 越权请求在事务回滚后仍可靠留存一条 `result = FAIL`、`risk_level = HIGH` 的审计记录；敏感导出记录的 `risk_level = SENSITIVE_READ`（不再误为 `NORMAL`）。

### AC-3：高风险变更记录脱敏后的结构化 `changed_fields_json`
- **Given** 执行员工调岗、考勤人工修正、角色变更或销售改价等高危变更。
- **When** 调用 `GET /api/audit-logs` 查看对应条目。
- **Then** 返回结构化 `changed_fields_json` 前后值对比，且任何敏感凭据/手机号均已脱敏，无明文泄露。

### AC-4：审计查询权限隔离与 VIN 追溯
- **Given** 门店 1 存在操作日志，门店 2 存在操作日志，同一 VIN 历经采购入库、销售锁车与售后维保。
- **When** `STORE_GM`（门店 1）、`GROUP_ADMIN` 与 `SALES_CONSULTANT` 分别调用 `GET /api/audit-logs`；`GROUP_ADMIN` 调用 `GET /api/audit-logs/vin/{vin}`。
- **Then** `STORE_GM` 仅见门店 1 日志；`GROUP_ADMIN` 见全租户日志及完整 VIN 时间轴；`SALES_CONSULTANT` 访问全局审计接口返回 `403`。

### AC-5：单据内嵌时间轴防底价旁路
- **Given** 某销售订单存在常规改价/交车日志，同时关联或存在涉及底价/成本敏感动作的审计记录。
- **When** `SALES_CONSULTANT`（无 `vehicle:cost:view`）与 `STORE_GM` 分别调用 `GET /api/audit-logs/target` 查看该单据时间轴。
- **Then** `SALES_CONSULTANT` 仅见常规业务时间轴，成本/底价敏感条目被服务端过滤；`STORE_GM` 可见完整时间轴。
