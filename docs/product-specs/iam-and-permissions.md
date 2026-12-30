# 组织架构、多租户与权限体系产品规格（IAM & Permissions）

- 状态：Approved
- 最近更新：2026-12-30
- 关联文档：[产品规格索引](index.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[SECURITY.md](../SECURITY.md)、[ADR-001 多租户隔离](../design-docs/001-modular-monolith-and-multi-tenancy.md)、[ADR-003 数据库模型](../design-docs/003-core-database-model.md)、[ADR-004 审计追溯](../design-docs/004-audit-trail-and-traceability.md)、[ADR-018 基础设施标准化](../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)

---

## 1. 背景、问题与目标用户

多租户 4S 店集团 ERP 的权限体系既要防止不同车行集团（租户）之间的数据泄露，又要兼顾同一集团内部“多品牌、多门店独立核算、跨店兼岗、底价保密、客户隐私保护、企微/钉钉同步及 SaaS 售后排查信任”的复杂现实。

**目标用户**：SaaS 平台运营管理员、车行集团管理员、大区/门店总经理、各业务岗位员工（销售、售后、库管、财务、客服）。

---

## 2. 目标与非目标

### Goals
1. 建立“租户隔离 → 身份认证与会话 → RBAC 功能权限 → 组织/门店数据权限 → 字段级敏感裁剪与脱敏”五重防护。
2. 明确全集团通用角色与按门店限定角色（`scope_store_id`）的合并鉴权规则。
3. 规范企微/钉钉组织同步不覆盖本地业务角色、离职秒级踢下线机制。
4. 建立 SaaS 平台端默认零业务可见 + 租户主动限时授权技术支持代登的可信安全边界。

### Non-goals（一期不做）
- 租户自定义任意表任意列的动态 ABAC 规则引擎（一期通过标准化权限码实现商业底价与客户 PII 的精准字段控制）。
- 面向外部 C 端车主的独立账号登录体系（C 端签章/增项确认通过短时效免登签名链接或微信授权实现）。

---

## 3. 核心业务规则

### 3.1 五重权限防护模型
1. **租户强隔离**：`tenant_id` 仅从服务端验签通过的 Token/会话解析注入 `TenantContext`，严禁信任前端请求参数；MyBatis-Plus 拦截器对所有租户表强制注入 `tenant_id = ?`。
2. **双通道认证与多端独立会话**：
   - 支持手机号+密码（强哈希）与企业微信/钉钉扫码登录；无公开自注册。
   - PC 端与移动端分别签发独立 Sa-Token 有状态 Token（Redis 存会话态，滑动续期，支持多端并发）；`sys_user.token_version` 变更（离职/禁用/强制下线）立即调用 `StpLogic.kickout` 使旧 Token 失效（ADR-018 已下线 Access/Refresh JWT 与刷新接口）。
3. **RBAC 功能权限（默认拒绝）**：
   - 一期以内置角色模板（`sys_role` + `sys_user_role`）为主，后端按角色码与数据范围校验；前端仅作视图显隐。
   - `sys_role_permission` 动态权限码（覆盖 `MENU` / `BUTTON` / `API` 的细粒度授权）与重型 `sys_org_unit` 组织树归入二期；当前不使用 `sys_role_permission` 做细粒度接口鉴权。
4. **组织与门店数据权限（Data Scope）**：
   - 一期由 `DataPermissionInterceptor` 按 `sys_user_role.scope_store_id` 核算的授权门店集合注入范围过滤：`ALL_TENANT`（全集团） / `REGION`（授权门店集合） / `STORE`（所属门店） / `SELF`（仅本人负责单据/线索）；不依赖 `sys_org_unit` 组织树，也不使用 `hr_department` 人事部门树。
   - **声明式数据权限元数据**：`DataPermissionInterceptor` 按表级元数据生成过滤条件：
     - 单店单据按 `store_id` 过滤；
     - 整车/配件调拨单按 `from_store_id` / `to_store_id` 放行；
     - 整车/配件采购单按 `store_id` / `target_store_id` 放行；
     - 明细表通过父单据 `EXISTS` 继承可见性（`veh_purchase_order_item.po_id` → `veh_purchase_order`、`aft_part_purchase_order_item.po_id` → `aft_part_purchase_order`、`veh_transfer_order_item.transfer_order_id` → `veh_transfer_order`），不改变明细表结构；
     - 跨店查库场景走显式只读 Query Facade，不允许业务代码临时拼接任意跨店范围。
   - **显式白名单与 fail-closed**：集团共享表使用显式白名单；所有业务表必须在应用启动与自动化测试中校验已分类，未分类表默认拒绝访问（fail-closed）。
   - **可见与可写分离**：数据权限只决定“可见”；写动作由业务状态机前置条件 + 角色权限限定到具体一侧——调出库管只能发货，调入库管只能收货；采购由发起方审批/取消，目标门店确认收货。
   - **集团共享例外**：`mst_customer` 与 `mst_customer_vehicle`（及跨店维保履历只读摘要）在同租户内集团共享；单据、库存写操作与财务台账严格受门店数据权限与上述写边界约束。
5. **字段级敏感裁剪与受控“查看明文”**：
   - **商业底价/成本字段**（`veh_vehicle_unit.purchase_price_cents`、`aft_part_stock_batch.unit_cost_cents`、`aft_work_order_part.fifo_cost_total_cents`、`fin_vehicle_cost_item`、单车毛利）：服务端响应序列化阶段按权限码（如 `vehicle:cost:view`、`part:cost:view`）裁剪，无权限角色接口**直接返回 `null` 绝不下发**。
   - **客户 PII 字段**（手机号、身份证号）：常规列表与详情接口默认掩码脱敏（如 `138****1234`、`3301**********1234`）；拥有 `customer:pii:view` 权限的角色点击“查看明文”时单独调用解密接口，实时写入 `sys_audit_log(category = SENSITIVE_READ)`。

### 3.2 内置初始角色模板（开通租户时自动初始化）

| 角色代码 | 角色名称 | 默认数据范围 | 商业底价/毛利 | 客户明文 PII | 典型核心权限 |
| --- | --- | --- | --- | --- | --- |
| `GROUP_ADMIN` | 集团管理员 | `ALL_TENANT` | 可见 | 可查看(记审计) | 组织/门店/角色管理、审批规则、企微/钉钉配置、开启技术支持授权 |
| `GROUP_FINANCE` | 集团财务主管 | `ALL_TENANT` | 可见 | 可查看(记审计) | 全集团合并报表、跨店内部往来抵消、反关账审批、导出凭证底稿 |
| `REGION_MANAGER` | 大区/品牌经理 | `REGION` | 可见 | 脱敏 | 辖区门店汇总看板、跨店调拨/大额特价审批 |
| `STORE_GM` | 门店总经理 | `STORE` | 可见 | 可查看(记审计) | 本店全业务只读、特价/特批放车/退款/反结算/盘点核销审批 |
| `SALES_MANAGER` | 展厅经理 | `STORE` | 仅看政策底价(可配) | 可查看(记审计) | 本店线索分配、销售订单审核、换车/改价审批 |
| `SALES_CONSULTANT` | 销售顾问 | `SELF` | **不可见(null)** | 仅本人客户可看明文 | 线索跟进、报价建单、发起签章、收款制单、查本店/集团可用现车 |
| `SERVICE_ADVISOR` | 服务顾问（SA） | `STORE` / `SELF` | **不可见(null)** | 仅经手客户可看明文 | 移动端 OCR 接车环检、开维保工单、发起增项确认、维保预约 |
| `WAREHOUSE_KEEPER` | 整车/配件库管 | `STORE` | 配件入库成本(可配) | **不可见** | 整车扫码验车入库/质损登记、配件分批验收、FIFO 领退料、跨店调拨 |
| `STORE_FINANCE` | 门店财务/出纳 | `STORE` | 可见 | 可查看(记审计) | 线下转账复核到账、收付款核销、日终对账与补单、开票、月结关账 |
| `HR_ADMIN` | 集团人事主管 | `ALL_TENANT` | **不可见(null)** | 脱敏（本人/员工档案受控查看） | 全集团部门/员工档案、钉钉/企微同步配置、考勤修正与解锁、考核方案与定档校准（详见 [hr-attendance-and-performance.md](hr-attendance-and-performance.md)） |
| `STORE_HR` | 门店人事专员 | `STORE` | **不可见(null)** | 脱敏 | 本店部门/员工维护、本店考勤核对/修正/月度锁定、本店考核单发起与进度跟踪 |

### 3.3 跨门店兼岗与门店视角动态切换
- 员工可在 `sys_user_role` 中同时拥有**全集团角色**（`scope_store_id = 0`）与**指定门店专属角色**（`scope_store_id = store_id`）。
- 前端请求头携带当前视图门店 `X-Store-Id`：
  1. 服务端首先校验目标 `store_id` 属于当前 `tenant_id` 且在用户被授权的门店集合内（否则返回 `403 Forbidden` 并写失败审计）；
  2. 服务端动态合并该用户的**全集团角色 + 当前 `store_id` 专属角色**计算本次请求的生效权限码与数据范围；
3. 具备 `ALL_TENANT` 或 `REGION` 权限的角色在集团报表/跨店查库场景可传 `X-Store-Id: ALL` 进入多门店聚合只读视图；`REGION` 仅聚合其 `allowedStoreIds` 授权门店集合，不可越权到未授权门店。
4. 多店兼岗的 `assignRoles(userId, roleIds, scopeStoreId)` 仅替换传入 `scopeStoreId` 下的角色绑定，保留该用户在其他门店的兼岗角色；最后一个活跃 `GROUP_ADMIN` 的保护逻辑继续生效。
5. `hr_department` 仅归 `erp-hr` 人事组织，不参与 IAM 权限核算；部门与员工关联通过 `hr_employee.user_id` 逻辑关联 `sys_user`。

### 3.4 企微 / 钉钉组织同步与离职秒级踢下线
- **职责分离（与 [ADR-009](../design-docs/009-hr-org-attendance-and-performance.md) 对齐）**：部门树（`hr_department`）、员工人事档案（`hr_employee`）、考勤日结及企微/钉钉单向组织同步归属 `erp-hr`；ERP 系统登录账号（`sys_user`）、业务角色（`sys_user_role`）与门店数据权限在 `erp-iam` 本地自治维护，两者通过可空 `hr_employee.user_id` 逻辑关联。
- **同步不覆盖原则**：定时增量/全量同步或外部回调触发时，**严禁覆盖或清空老员工在 ERP 中已配置的业务角色**；仅对首次开通账号的新员工按默认最小角色赋权。
- **离职立即熔断**：`erp-hr` 同步或手工检测到员工离职时，发布 `EmployeeResignedEvent`；`erp-iam` 订阅后将关联 `sys_user.status` 置为 `RESIGNED`、递增 `token_version` 并调用 `StpLogic.kickout(userId)` 撤销其在 Redis 中的所有 PC/移动端会话，实现**秒级强制下线**，同时记录 `sys_audit_log`。

### 3.5 SaaS 平台端严格隔离与限时技术支持授权
- **默认零可见**：`erp-platform` 平台运营账号无权访问任何业务域 API，也无法直接构造租户 Token 查看车行数据。
- **租户主动限时授权（`plt_support_grant`）**：
  1. 当车行需要 SaaS 技术支持协助排查问题时，由该车行的 `GROUP_ADMIN` 在后台主动发起“开启技术支持授权”，指定授权范围（默认 `READ_ONLY` 只读，特殊修复可选 `LIMITED_WRITE`）、原因与有效时长（默认 2 小时，最长 24 小时）。
  2. 平台支持工程师凭有效授权单获取受限临时支持 Token（携带 `impersonator_id` 与 `grant_id`），仅能访问该单一租户的数据。
  3. 临时支持会话期间的**全部操作（含所有敏感查看）强制标记 `IMPERSONATED` 与平台人员工号，写入该车行租户自己的 `sys_audit_log`**，车行管理员随时可查阅或一键提前撤销授权（立即踢下线）。

### 3.6 门店品牌授权与组织树解耦
- 组织树 `sys_org_unit` 只表达集团/大区/品牌事业部/门店/部门层级，**不增加 `brand_id`，也不建立组织-品牌映射表**；门店可经营品牌由 `erp-iam` 的 `sys_store_brand`（`store_id`、`brand_id`、`status`）独立维护，彻底替代原 `sys_store.brand_codes_json`。
- 门店新建采购/入库、销售（含期货单）、跨店调拨调入、售后新增领料时，业务模块按 `sys_store_brand` 校验对应 SKU 所属品牌授权为 `ACTIVE`；未授权直接拒绝，特殊跨品牌调拨走显式审批豁免，存量库存与历史单据不追溯。

---

## 4. 异常场景与边界处理

- **前端篡改 `X-Store-Id` 或路径中的单据 ID 跨店/跨租户访问**：服务端拦截返回 `403/404`（不泄露跨租户单据是否存在），并异步写入 `sys_audit_log(result = FAIL)` 触发风控告警。
- **角色权限实时变更**：管理员修改某角色权限码或撤销某员工角色时，立即失效 Redis 中对应用户的权限缓存并按需递增 `token_version`，最迟在下一次请求生效。
- **禁止自锁最后一个集团管理员**：系统拦截停用或移除租户内最后一个有效 `GROUP_ADMIN` 的操作。

---

## 5. 验收标准（Given / When / Then）

### AC-1：跨租户与跨门店越权拦截
- **Given** 租户 A 门店 1 的销售顾问持有有效 Token；租户 B 存在销售订单 ID-999；租户 A 门店 2 存在销售订单 ID-200。
- **When** 该顾问尝试通过 API 直接查询或修改 ID-999 或 ID-200，或篡改请求头 `X-Store-Id` 为门店 2。
- **Then** 所有越权请求均被服务端拒绝（`403` / `404`），无任何数据泄露，且 `sys_audit_log` 留存失败风控记录。

### AC-2：采购底价服务端裁剪与客户 PII 受控看明文
- **Given** 销售顾问与门店财务分别查询同一台在库车辆与客户详情。
- **When** 调用同一详情接口，且门店财务随后点击“查看客户明文手机号”。
- **Then** 销售顾问响应 JSON 中 `purchasePriceCents` 为 `null`、客户手机号为 `138****1234`；财务点击查看明文后返回完整手机号，同时 `sys_audit_log` 新增一条 `SENSITIVE_READ` 审计记录。

### AC-3：一员兼多店动态权限合并
- **Given** 员工张三在门店 A 拥有 `SALES_MANAGER` 角色，在门店 B 仅拥有只读顾问角色。
- **When** 张三在 `X-Store-Id = 门店 A` 与 `X-Store-Id = 门店 B` 下分别调用订单特价审批接口。
- **Then** 在门店 A 下审批成功；切换到门店 B 后调用审批接口被服务端拒绝（`403`）。

### AC-4：企微同步不覆盖本地角色且离职秒级踢下线
- **Given** 员工李四已在 ERP 配置为 `STORE_FINANCE` 且当前 PC 与移动端均在线。
- **When** 场景 A：企微同步李四部门名称变更；场景 B：企微同步李四离职。
- **Then** 场景 A 中李四的 `STORE_FINANCE` 角色完好无损；场景 B 中李四账号立即变为 `RESIGNED`、`token_version` 递增，PC 与移动端下一次请求立即返回 `401` 被强制踢下线。

### AC-5：SaaS 平台端默认隔离与租户限时支持授权
- **Given** SaaS 平台运营管理员账号未获租户 A 授权。
- **When** 尝试查询租户 A 的销售订单；随后租户 A 的 `GROUP_ADMIN` 开启 2 小时只读技术支持授权，平台工程师进入排查后租户管理员点击“撤销授权”。
- **Then** 未授权时直接返回 `403`；授权期间只读操作成功且在租户 A 的 `sys_audit_log` 中清晰标记 `IMPERSONATED` 与工程师工号，写操作被拦截；撤销授权后工程师会话立即失效（下一次请求返回 `401`）。

### AC-6：协作单据明细继承可见性与跨店写边界
- **Given** 门店 A 发起整车调拨单 TR-1 调往门店 B（含 1 条明细），集团总部门店 A 发起集采采购单 PO-1 直发目标门店 B；门店 C 与两单无关。
- **When** 门店 B 用户查询 TR-1、PO-1 及明细，并尝试发货 TR-1 或取消 PO-1；门店 A 用户尝试替门店 B 确认 TR-1/PO-1 收货；门店 C 用户查询 TR-1 及明细。
- **Then** 门店 B 可见 TR-1、PO-1 及各自明细（明细通过父单据 `EXISTS` 继承），但只能执行收货确认、不能发货 TR-1 或取消 PO-1；门店 A 可发货 TR-1 并审批/取消 PO-1、不能替门店 B 确认收货；门店 C 查询 TR-1 及明细均被拒绝；未分类表的访问被 fail-closed 拦截。
