# 用户运营、线索跟进与购车后关怀产品规格（CRM）

- 状态：Approved
- 最近更新：2026-12-26
- 关联文档：[产品规格索引](index.md)、[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[ADR-005 用户运营体系](../design-docs/005-crm-acquisition-and-lifecycle-care.md)、[ADR-012 单据时间模型](../design-docs/012-document-time-model-and-query-standards.md)、[ADR-013 统一分页与导出](../design-docs/013-document-query-pagination-and-csv-export.md)、[SECURITY.md](../SECURITY.md)、[CRM 操作手册](../help/crm-leads-care-and-roi.md)

---

## 1. 背景、问题与目标用户

4S 店集团的客户经营横跨售前与售后两端，日常存在三类痛点：
1. **获客归因割裂**：线上垂媒、短视频、自然进店、老客转介绍、线下活动和厂家下发等渠道缺少统一的两级渠道与市场活动台账，无法核算单条线索成本（`CPL`）与单客获取成本（`CAC`）。
2. **多门店重复跟进**：客户主档在集团内共享，但销售线索按门店独立建档；缺少同手机号跨店撞单提示时，容易多头联系同一客户。
3. **购车后关怀断档**：交车、维保离厂后缺少按车辆与周期自动生成的提醒和回访任务，容易漏掉首保、定保、回访与生日关怀，也可能因多门店重复触达引起骚扰。

**目标用户**：销售顾问（`SALES_CONSULTANT`）、展厅经理（`SALES_MANAGER`）、服务顾问（`SERVICE_ADVISOR`）、售后经理（`AFTERSALES_MANAGER`）、门店总经理（`STORE_GM`）与集团管理员（`GROUP_ADMIN`）。

---

## 2. 目标与非目标

### 目标
1. **二级渠道与活动归因**：维护租户级两级获客渠道与市场活动预算、实际花费，记录线索、试驾与成交订单归因，汇总渠道与活动的线索数、试驾数、成交数、成交率、`CPL` 与 `CAC`。
2. **轻量线索池与撞单提示**：支持线索建档、跟进记录、状态推进、负责人分配与战败归档；录入手机号时提示同租户其他门店的活跃线索或已成交客户，只提示不阻断建档，也不自动改归属。
3. **全周期关怀任务**：支持租户级默认规则与门店、品牌、动力类型覆盖；交车与离厂事件消费后生成回访任务，并按每日定时扫描生成首保、定保与生日关怀任务。
4. **关怀任务闭环与防骚扰**：支持登记联系结果、一键生成维保预约、手工指派与模拟触达；触达前强制校验客户免打扰与频控窗口，命中拦截并保留记录。
5. **维保预约与接车联动**：支持预约新建、改约、取消、标记到店、标记未到店；客户到店后可由售后接车接口引用预约转开接车环检单，并回填接车单号与到店状态。
6. **权限、隐私与统一查询导出**：线索、任务、预约列表统一服务端分页、时间维度筛选与受控 CSV 导出；列表返回脱敏字段、CSV 导出手机号脱敏，查看明文必须单独授权并记 `SENSITIVE_READ` 审计（内嵌线索实体的原始手机号序列化待单独收口）。

### 非目标（一期不做）
- 不做真实短信或企业微信网关直连：首期通过 `CrmMessageProvider` 端口与演示实现记录模拟回执，真实网关留待后续集成模块替换。
- 不做集团撞单的自动归属裁决或改派审批：撞单只提示候选门店、负责人、状态与脱敏手机号，由集团管理层线下按既定归属规则裁决。
- 不做 `crm_lead.mobile` 的加密存储迁移：客户主档手机号已使用 `PiiCryptoService` 加密存储，线索表仍明文保存，接口另返 `maskedMobile` 但内嵌线索实体仍保留原始字段，后续再评估统一加密与序列化收口。
- 不做真实消息模板管理与自动批量派发：规则上的 `autoTouchChannelsJson` 与 `msgTemplateCode` 仅保存配置，当前触达由人工在任务上手触发。
- 不在 CRM 内做带单车毛利的经营分析：CRM 的 `GET /api/crm/roi` 只统计线索、试驾、成交、`CPL` 与 `CAC`；带毛利 ROI、关怀履约率与车籍留存归 `erp-analytics` 的 `/api/analytics/operating/crm`。
- 不自动生成 `INSURANCE_RENEWAL`、`ANNUAL_INSPECTION`、`ANNIVERSARY_CARE`、`CHURN_WINBACK` 四类关怀任务：这四类仅保留枚举与规则配置入口，启用规则时服务端拒绝，不生成任务。

---

## 3. 前置条件与数据范围

- 租户与门店已初始化，渠道、活动、规则、线索、任务与预约均按 `tenant_id` 隔离。
- 销售订单与售后工单分别通过 Outbox 发布 `VehicleDeliveredEvent`（`biz_key = VEHICLE_DELIVERED:{deliveryRecordId}`）与 `WorkOrderClosedEvent`（`biz_key = WORK_ORDER_CLOSED:{woId}`），由 `CrmEventConsumer` 幂等消费。
- 车辆、整车 SKU、门店在职员工与成交订单事实分别通过 `erp-master`、`erp-infra` 端口读取，`erp-crm` 不依赖 `erp-sales` 或 `erp-aftersales`。
- 数据表分类：`crm_channel`、`crm_processed_event` 归 `TENANT_SHARED`；`crm_campaign`、`crm_care_rule` 归 `STORE_COLLABORATIVE`（`store_id = 0` 为租户默认，全部门店可见，非 0 仅归属门店可见）；`crm_lead`、`crm_lead_follow_up`、`crm_care_task`、`crm_touch_log`、`crm_service_appointment` 归 `STORE_SINGLE`。
- 关联联动字段：客户主档 `mst_customer` 具备 `first_channel_id`、`first_campaign_id`、`referrer_customer_id`、`source_store_id`、`do_not_disturb`；车籍 `mst_customer_vehicle` 具备 `last_service_store_id`、`last_service_at`、`last_service_mileage_km`、`avg_daily_km`；销售订单 `sal_order` 具备 `lead_id`、`source_channel_id`、`source_campaign_id`、`referrer_customer_id`。

---

## 4. 核心业务规则与状态机

### 4.1 二级渠道与市场活动
1. **获客渠道（`crm_channel`）**：
   - 支持两级渠道：`channel_level = 1` 为一级渠道（`parent_id = 0`），`channel_level = 2` 为二级渠道且必须挂在同租户一级渠道下。
   - 渠道类型白名单：`ONLINE_MEDIA`、`SHORT_VIDEO`、`WALK_IN`、`REFERRAL`、`OFFLINE_EVENT`、`OEM_ASSIGN`；状态 `ACTIVE` 或 `INACTIVE`；`channel_code` 租户内唯一。
   - 仅 `GROUP_ADMIN` 可新建与修改渠道；其他角色可读取列表。
2. **市场活动（`crm_campaign`）**：
   - 关联渠道，含活动起止时间、预算（`budget_cents`）与实际花费（`actual_cost_cents`），金额单位分且不得为负；`campaign_code` 租户内唯一；`store_id = 0` 表示全集团活动。
   - `GROUP_ADMIN`、`SALES_MANAGER`、`STORE_GM` 可新建活动；非 `GROUP_ADMIN` 只能创建本门店活动，不能创建集团活动；修改活动仅 `GROUP_ADMIN` 或本门店的 `SALES_MANAGER`、`STORE_GM`。
   - 活动列表按数据范围过滤：大区角色可见授权门店与 `store_id = 0` 的集团活动，门店角色可见本门店与集团活动。

### 4.2 线索全生命周期与防撞单
1. **线索建档（`crm_lead`）**：
   - 必填手机号与渠道；可选活动、转介绍客户、意向车型 SKU、意向级别（如 `H`/`A`/`B`/`C`）与下次跟进时间；生成租户内唯一线索号 `lead_no = LEAD-{id}`。
   - 可建档角色：`SALES_CONSULTANT`、`SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN`。普通销售顾问负责人默认本人；仅 `SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN` 可把负责人指定为他人。
   - 建档时按 `(tenant_id, mobile)` 查找或创建客户主档：已存在则只补齐为空的首次获客字段（`source_store_id`、`first_channel_id`、`first_campaign_id`、`referrer_customer_id`），不覆盖既有首次归因；不存在则新建客户主档。
   - 同一租户同手机号建档使用分布式锁串行化；并发冲突返回 `409`。
   - 线索归属门店固定为创建时当前门店，后续不可跨店迁移。
2. **集团撞单提示**：
   - 建档与详情时实时检查同租户其他门店中 `status IN (NEW, FOLLOWING, TEST_DRIVEN)` 的同手机号线索，以及 `SalesDealQuery.hasDeliveredDeal` 返回的其他门店已交车订单。
   - 命中时返回候选门店、负责人、状态、脱敏手机号与类型（`LEAD` 或 `DELIVERED_DEAL`），写入 `is_group_duplicate = true`；**不阻断建档**，不自动改归属，候选始终只返回脱敏手机号。
3. **线索状态机**：
   - 状态流转：`NEW → FOLLOWING → TEST_DRIVEN → ORDERED`；任一活跃态（`NEW`、`FOLLOWING`、`TEST_DRIVEN`）可转 `LOST` 并必填 `lost_reason`。
   - 状态推进接口不允许直接置 `ORDERED`（必须由销售订单转化）或直接置 `LOST`（必须走战败接口并填原因）；不允许回退或同态推进。
   - 登记跟进时：`follow_type` 白名单 `PHONE`、`WECOM`、`VISIT`、`TEST_DRIVE`，内容必填；`NEW` 状态下任意跟进推进到 `FOLLOWING`，`TEST_DRIVE` 跟进推进到 `TEST_DRIVEN`；同时回填 `first_followed_at`、`last_followed_at` 与可选的 `next_follow_at`。
   - `ORDERED` 与 `LOST` 不可再编辑、不可追加跟进。
4. **转化与归因**：
   - `erp-sales` 建销售订单时调用 `CrmLeadFacade.resolveForOrder` 校验线索属于当前门店且处于活跃态；创建订单即写入订单的 `lead_id`、`source_channel_id`、`source_campaign_id`、`referrer_customer_id`，并调用 `markConverted` 把线索置为 `ORDERED`、回填 `converted_order_id` 与 `converted_at`。
   - 同一线索只能转化一次；`ORDERED` 不随订单取消回退。
5. **负责人分配与权限**：
   - 仅 `SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN` 可改派负责人，被指派人必须是目标门店在职员工；写审计。
   - 销售顾问默认仅可见本人名下线索，且不可查看他人线索；`SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN` 及大区角色按数据范围可见。
6. **手机号明文查看与审计**：
   - 列表视图与撞单候选展示脱敏手机号；明文接口仅允许负责人本人、`STORE_GM`、`GROUP_ADMIN` 调用（`SALES_MANAGER` 非负责人且非 `STORE_GM`/`GROUP_ADMIN` 时不可调用），每次成功写入 `SENSITIVE_READ`、`CRM_LEAD_PII_REVEALED` 审计。
   - 当前 `LeadView` 在返回 `maskedMobile` 的同时仍序列化内嵌 `lead` 实体的原始 `mobile` 字段；该序列化收口需后续单独处理，本文档不将其视为已脱敏。
7. **查询、分页与导出**：
   - 线索列表为服务端分页 `PageResult`，默认每页 20、最大 100；支持 `status`、`ownerUserId`、`channelId`、`campaignId`、`keyword`（姓名、手机号、线索编号）过滤。
   - 时间查询默认按 `createdAt`，支持 `nextFollowAt`、`lastFollowedAt`、`convertedAt` 切换；日期范围按 `startDate` 含当天零点、`endDate` 取次日开区间处理。
   - 导出 `GET /api/crm/leads/export` 复用列表筛选与权限，CSV 手机号脱敏，受 `erp.export.max-rows`（默认 10,000 条）、频次配额、流式分批写入与 `EXPORT` 强审计约束。

### 4.3 渠道与活动 ROI 汇总
1. `GET /api/crm/roi` 返回渠道维度与活动维度两类汇总行，支持 `channelId`、`campaignId`、`from`、`to` 过滤。
2. 线索数按 `crm_lead.created_at` 落入 `[from, to]` 统计；试驾数来自 `follow_type = TEST_DRIVE` 的跟进记录或线索当前为 `TEST_DRIVEN`。
3. 成交订单数通过 `SalesDealQuery.listDeliveredAttributions` 读取已交车订单的成交归因，按 `source_channel_id`、`source_campaign_id` 汇总。
4. 成交率 = 成交订单数 / 线索数（保留 4 位小数）；`CPL = 活动实际花费 / 活动线索数`；`CAC = 活动实际花费 / 成交订单数`；分母为 0 时对应指标返回空值，前端展示为 `-`。单车毛利与带毛利 ROI 不在此接口，归 `erp-analytics`。

### 4.4 关怀规则（`crm_care_rule`）
1. 支持租户级默认规则（`store_id = 0`）与门店规则；另可按 `brand_id`、`fuel_type`（`ICE`、`EV`、`PHEV`、`ALL`）覆盖；可配置 `trigger_months`、`trigger_km`、`advance_days`、`freq_limit_days`（默认 7 天）、模板编码与自动触达渠道 JSON。
2. 关怀类型共 9 个枚举值，当前自动生成范围限定为 5 类：
   - 已启用：`FIRST_MAINTENANCE`（首保）、`REGULAR_MAINTENANCE`（定保）、`DELIVERY_FOLLOW_UP`（交车回访）、`SERVICE_FOLLOW_UP`（维保回访）、`BIRTHDAY_CARE`（生日关怀）。
   - 仅保留枚举、开启 `ACTIVE` 规则时服务端拒绝且不生成任务：`INSURANCE_RENEWAL`、`ANNUAL_INSPECTION`、`ANNIVERSARY_CARE`、`CHURN_WINBACK`。
3. 权限边界：`GROUP_ADMIN` 管理租户级规则；`SALES_MANAGER`、`STORE_GM` 管理本门店规则；其他角色只读。新建或修改写审计并记录关键字段变更。

### 4.5 关怀任务生成、状态机与派发
1. **任务生成（`crm_care_task`）**：
   - 交车事件消费立即生成交车回访任务（3 天与 7 天后）；离厂事件消费更新车籍最近服务门店、时间、里程与推算日均里程，并生成 3 天后维保回访任务。
   - `CrmCareTaskScheduler` 每日按租户全量扫描有效规则与车籍，生成首保、定保与生日关怀任务；同类同车辆同周期通过唯一键 `(tenant_id, customer_vehicle_id, care_type, cycle_key)` 幂等防重。
   - 车籍日均里程仅在有两次有效里程时按里程差 / 天数推算，截断到 `[5, 200]` 公里/天；数据不足时只按时间维度触发。
   - 单一归属：任务所属门店取车籍的 `last_service_store_id`；从未进厂则取 `sold_store_id`；已生成任务的归属门店不因后续换店自动迁移。
2. **自动派发与手工指派**：
   - 新任务优先按门店内 `SERVICE_ADVISOR` 活跃用户轮询派发；无人可派时 `assignee_user_id` 为空且状态保持 `PENDING`。
   - 仅 `SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN` 可手工指派负责人，且被指派人必须是目标门店在职员工。
3. **任务状态机**：
   - 枚举状态：`PENDING`、`CONTACTED`、`APPOINTED`、`COMPLETED`、`CLOSED`、`SKIPPED`；当前端到端流程可经登记结果到达 `APPOINTED`、`COMPLETED`、`CLOSED`、`SKIPPED`，`CONTACTED` 仅保留为历史数据与状态标签。
   - 登记结果（`followResult`）白名单及流转：
     - `APPOINTED`：必填预约时间，自动生成维保预约并回填 `appointment_id`，任务转 `APPOINTED`。
     - `NOT_NEEDED`：任务转 `COMPLETED` 并写 `completed_at`。
     - `NO_ANSWER`：任务转 `SKIPPED` 并写 `completed_at`。
     - `LOST`：任务转 `CLOSED`，写 `completed_at` 与 `closed_at`。
   - 已关闭任务（`COMPLETED`、`CLOSED`、`SKIPPED`）不可重复登记结果。
4. **任务查询、分页与导出**：
   - 支持 `status`、`storeId`、`assigneeUserId`、`keyword`（任务编号、VIN、车牌、客户姓名/手机号）过滤；默认按 `dueDate` 筛选，可切换 `createdAt`、`completedAt`。
   - 销售顾问与服务顾问仅可见本人负责的任务及未指派待联系任务；管理者按门店/大区/租户范围可见。
   - 导出 `GET /api/crm/care-tasks/export` 复用筛选与权限，手机号脱敏，受限流与 `EXPORT` 审计约束。

### 4.6 触达记录与防骚扰
1. 触达渠道白名单 `SMS`、`WECOM_EXTERNAL`；任务操作人需为负责人，或 `SERVICE_ADVISOR`/`SALES_CONSULTANT` 对未指派任务可操作，管理者全量可操作。
2. 发送前依次校验并落库 `crm_touch_log`：
   - 客户 `do_not_disturb = true` 直接拦截，`send_status = BLOCKED_DND`。
   - 按适用规则的 `freq_limit_days`（默认 7 天）检查同客户近期是否存在 `SENT` 或 `DELIVERED` 记录，命中则拦截为 `BLOCKED_FREQ`。
   - 未命中则调用 `CrmMessageProvider`；首期演示实现返回 `SENT` 并生成模拟消息号 `DEMO-{channel}-{touchLogId}`，写 `sent_at`。
3. 每次触达成功或拦截均写 `sys_audit_log`（`CRM_TOUCH_SENT` 或 `CRM_TOUCH_BLOCKED`）；触达记录可按 `customerId`、`careTaskId`、`channel`、`sendStatus` 查询。

### 4.7 维保预约与接车联动
1. **预约来源（`crm_service_appointment`）**：
   - 来源一：关怀任务登记结果 `APPOINTED` 时自动生成，必填未来预约时间，同一任务若已有 `CONFIRMED` 或 `ARRIVED` 预约则拒绝重复创建。
   - 来源二：直接新建预约，需提供客户、车籍与 VIN 且三者匹配；可建角色为 `SERVICE_ADVISOR`、`SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN`、`SALES_CONSULTANT`。
   - 预约号 `appt_no = APPT-{id}`；服务类型 `MAINTENANCE`、`REPAIR`、`INSURANCE`；初始状态 `CONFIRMED`；预约时间不得早于当前时间。
2. **预约状态机**：
   - `CONFIRMED` 可执行改约、取消、标记到店、标记未到店与售后接车转接车单；`ARRIVED`、`CANCELLED`、`NO_SHOW` 不可再改约、取消或标记到店。
   - 操作权限：`SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN`、`SERVICE_ADVISOR` 或该预约的 `service_advisor_id`。
3. **售后接车联动**：
   - 售后 `POST /api/aftersales/receptions` 接收可选 `appointmentId`，校验预约属于当前门店且状态为 `CONFIRMED`；接车成功后同事务调用 `AppointmentLookup.markArrived` 回填 `reception_id` 并转 `ARRIVED`。
   - 未配置预约查询端口时，带 `appointmentId` 的接车请求返回冲突错误，不静默跳过。
4. **预约查询、分页与导出**：
   - 支持 `status`、`keyword`（预约号、VIN、车牌、客户）、`timeField`（默认 `appointedAt`，可切 `createdAt`）。
   - 销售顾问仅可见本人服务顾问名下的预约；服务顾问与管理者按门店/大区/租户范围可见。
   - 导出 `GET /api/crm/appointments/export` 复用筛选与权限，手机号脱敏，受限流与 `EXPORT` 审计约束。

### 4.8 事件幂等与跨模块端口
1. `CrmEventConsumer` 消费 `VehicleDeliveredEvent` 与 `WorkOrderClosedEvent` 前先查 `crm_processed_event` 的 `(tenant_id, biz_key)`；已处理则直接跳过；同一事务内写幂等记录与任务。
2. `CrmLeadFacade` 由 `erp-sales` 单向依赖，提供 `resolveForOrder` 与 `markConverted`；`erp-crm` 反向通过 `SalesDealQuery` 读取已交车订单归因与撞单事实，通过 `StoreStaffQuery` 读取门店在职员工与轮询候选人。
3. `CrmAppointmentLookup` 实现 `erp-infra` 的 `AppointmentLookup` 端口，供 `erp-aftersales` 只读校验预约与回填到店；`CrmPerformanceMetricProvider` 向 `erp-hr` 提供 `CRM_LEAD_CONVERSION_RATE`（线索成交转化率）与 `CRM_CARE_ON_TIME_RATE`（关怀任务按期完成率）两项指标，无系统账号员工返回 0 并标记原因。
4. `CrmLeadOwnershipQueryAdapter` 向 `erp-master` 提供“客户是否由某销售顾问名下线索关联”的校验，用于客户明文查看权限判断。

### 4.9 权限与角色边界总览

| 角色 | 渠道与活动 | 线索 | 关怀规则 | 关怀任务 | 维保预约 |
| --- | --- | --- | --- | --- | --- |
| `GROUP_ADMIN` | 全集团维护 | 全集团可见、改派、看明文 | 维护租户级与门店级规则 | 全集团可见、指派、操作 | 全集团可见、操作 |
| `STORE_GM` / `SALES_MANAGER` | 本门店活动维护 | 本门店可见、改派；`STORE_GM` 可看明文 | 维护本门店规则 | 本门店可见、指派、操作 | 本门店可见、操作 |
| `SALES_CONSULTANT` | 只读 | 仅本人名下线索与明文 | 只读 | 仅本人及未指派任务，可操作 | 仅本人服务顾问名下预约，可新建 |
| `SERVICE_ADVISOR` | 只读 | 按门店范围只读 | 只读 | 本门店可见；仅本人负责或未指派任务可操作 | 本门店可见；可新建与操作预约 |
| `AFTERSALES_MANAGER` | 按门店只读 | 按门店只读 | 只读 | 菜单可见，后端写操作未对该角色放行 | 菜单可见，后端写操作未对该角色放行 |

---

## 5. 接口能力清单（`/api/crm`）

`CrmController` 共暴露 37 个接口，全部受租户隔离、角色鉴权与数据范围过滤约束：

1. **渠道（3）**：`GET /api/crm/channels`、`POST /api/crm/channels`、`PUT /api/crm/channels/{id}`。
2. **活动（3）**：`GET /api/crm/campaigns`、`POST /api/crm/campaigns`、`PUT /api/crm/campaigns/{id}`。
3. **线索（12）**：`GET /api/crm/leads`、`GET /api/crm/leads/export`、`GET /api/crm/leads/{id}`、`POST /api/crm/leads`、`PUT /api/crm/leads/{id}`、`POST /api/crm/leads/{id}/status`、`POST /api/crm/leads/{id}/lose`、`POST /api/crm/leads/{id}/assign`、`GET /api/crm/leads/{id}/follow-ups`、`POST /api/crm/leads/{id}/follow-ups`、`GET /api/crm/leads/duplicate-candidates`、`GET /api/crm/leads/{id}/pii`。
4. **渠道 ROI（1）**：`GET /api/crm/roi`。
5. **关怀规则（3）**：`GET /api/crm/care-rules`、`POST /api/crm/care-rules`、`PUT /api/crm/care-rules/{id}`。
6. **关怀任务（6）**：`GET /api/crm/care-tasks`、`GET /api/crm/care-tasks/export`、`GET /api/crm/care-tasks/{id}`、`POST /api/crm/care-tasks/{id}/result`、`POST /api/crm/care-tasks/{id}/assign`、`POST /api/crm/care-tasks/{id}/touch`。
7. **触达记录（1）**：`GET /api/crm/touch-logs`。
8. **维保预约（8）**：`GET /api/crm/appointments`、`GET /api/crm/appointments/export`、`GET /api/crm/appointments/{id}`、`POST /api/crm/appointments`、`PUT /api/crm/appointments/{id}/reschedule`、`POST /api/crm/appointments/{id}/cancel`、`POST /api/crm/appointments/{id}/arrive`、`POST /api/crm/appointments/{id}/no-show`。

---

## 6. 前端视图与操作入口

共 4 个 CRM 视图，路由与菜单位于“客户运营（CRM）”分组：

1. `frontend-admin/src/views/crm/CrmLeadsView.vue`（`/crm/leads`，线索管理）：右上角“新建线索”抽屉、通用查询栏（状态、渠道、活动、负责人、关键词、时间维度与日期范围）、“查看明文”与撞单候选展示、详情抽屉内推进状态/登记跟进/转销售订单/标记战败、分页与 CSV 导出。
2. `frontend-admin/src/views/crm/CrmCareTasksView.vue`（`/crm/care-tasks`，关怀任务）：任务列表筛选（状态、门店、负责人、关键词、到期日/创建/完成时间）、登记结果弹窗（已预约时联动预约时间与服务类型）、触达弹窗、触达记录表、分页与 CSV 导出。
3. `frontend-admin/src/views/crm/CrmAppointmentsView.vue`（`/crm/appointments`，维保预约）：预约列表筛选与分页、已确认预约的改约/标记到店/未到店/取消/从预约接车入口（跳转售后工单页并带入 `appointmentId`）与 CSV 导出。
4. `frontend-admin/src/views/crm/CrmRoiView.vue`（`/crm/roi`，渠道 ROI）：新增渠道与新增活动弹窗、按渠道/活动筛选的 ROI 汇总表（线索数、试驾数、成交数、成交率、实际花费、`CPL`、`CAC`）。

---

## 7. 异常场景与边界处理

- **跨店越权访问**：线索、任务、预约按数据范围校验，越权读取返回 `404`，越权操作返回 `403` 或 `404`；跨租户不可见。
- **并发建档撞单**：同租户同手机号并发建档通过分布式锁互斥，未抢到锁返回 `409` 并提示稍后重试。
- **重复事件消费**：相同 `biz_key` 的 `VehicleDeliveredEvent` 或 `WorkOrderClosedEvent` 重复投递时直接跳过，不重复生成任务；唯一键兜底。
- **无服务顾问可派**：门店没有活跃 `SERVICE_ADVISOR` 时任务保持 `PENDING` 且负责人为空，由门店经理手工指派。
- **触达拦截**：命中免打扰优先返回 `BLOCKED_DND`；否则命中频控返回 `BLOCKED_FREQ`；两者均落库记录并写审计，不调用消息端口。
- **预约无效操作**：非 `CONFIRMED` 预约改约、到店、未到店或取消一律返回 `409`；预约时间早于当前时间返回 `400`；同一任务已有有效预约再次创建返回 `409`；预约到店转接车时预约不属于当前门店或非 `CONFIRMED` 返回 `403` 或 `409`。
- **仅枚举关怀类型**：对 `INSURANCE_RENEWAL`、`ANNUAL_INSPECTION`、`ANNIVERSARY_CARE`、`CHURN_WINBACK` 创建 `ACTIVE` 规则返回 `400`；历史非启用规则不参与扫描生成。
- **导出拦截**：空结果返回 `400`，超过 `erp.export.max-rows` 返回 `400` 并提示实际条数与上限，频次超限返回 `429` 并带 `Retry-After`；均写 `EXPORT` 审计。

---

## 8. 验收标准（Given / When / Then）

### AC-1：多门店撞单提示不阻断建档且首次归因不覆盖
- **Given** 租户 A 门店 2 已用手机号 `138xxxx0001` 建档线索，客户首次获客渠道与活动已固化。
- **When** 门店 1 销售顾问使用同一手机号新建线索并指定不同活动。
- **Then** 门店 1 线索创建成功且 `is_group_duplicate = true`，返回门店 2 的候选门店、负责人、状态与脱敏手机号；客户主档的首次渠道、首次活动与来源门店保持门店 2 的值不变。

### AC-2：线索状态机与转销售订单归因
- **Given** 门店 1 有一条 `NEW` 线索，客户与渠道、活动已关联。
- **When** 销售顾问登记一次 `PHONE` 跟进、一次 `TEST_DRIVE` 跟进，随后销售创建带 `leadId` 的销售订单；再次用同一 `leadId` 创建第二张订单。
- **Then** 两次跟进后线索状态依次变为 `FOLLOWING`、`TEST_DRIVEN` 并回填首次与最近跟进时间；首张订单写入 `lead_id`、`source_channel_id`、`source_campaign_id`，线索变为 `ORDERED` 并回填 `converted_order_id`；第二张订单被拒绝并返回 `409`。

### AC-3：线索手机号脱敏、明文审计与 CSV 导出
- **Given** 门店 1 存在一条线索，销售顾问尝试导出当前筛选结果并查看明文。
- **When** 调用 `GET /api/crm/leads/export` 与 `GET /api/crm/leads/{id}/pii`，随后由非负责人且非管理者的用户调用明文接口。
- **Then** 导出 CSV 带 UTF-8 BOM 与中文表头，手机号为脱敏值且不含完整号码；负责人调用明文接口返回完整手机号并写入 `SENSITIVE_READ`、`CRM_LEAD_PII_REVEALED` 审计；非负责人且非 `STORE_GM`/`GROUP_ADMIN` 的用户（含普通 `SALES_MANAGER`）调用返回 `403`。

### AC-4：渠道与活动 `CPL` / `CAC` 与毛利 ROI 边界
- **Given** 活动实际花费 10,000 分，命中该活动的线索 5 条、已交车订单 2 张。
- **When** 调用 `GET /api/crm/roi?campaignId={id}`。
- **Then** 返回该活动行：线索数 5、成交数 2、成交率 `0.4000`、`CPL` 2000 分、`CAC` 5000 分；接口不返回单车毛利字段，带毛利 ROI 通过 `erp-analytics` 的 `/api/analytics/operating/crm` 查询。

### AC-5：关怀任务生成、派发与周期幂等
- **Given** 租户 A 门店 1 配置有效首保定保规则与门店活跃服务顾问，车籍已关联客户。
- **When** 消费一次 `VehicleDeliveredEvent` 并重复投递同一 `biz_key`，再执行一次每日扫描。
- **Then** 仅生成 2 条交车回访任务（3 天、7 天），`crm_processed_event` 仅 1 条；任务自动派发给服务顾问；重复扫描或重复事件不新增同车辆同类型同周期任务。

### AC-6：关怀任务登记结果、自动预约与重复预约拦截
- **Given** 门店 1 有一条 `PENDING` 关怀任务，尚无有效预约。
- **When** 负责人登记结果 `APPOINTED` 并填写未来预约时间与服务类型；随后尝试对同一任务再次登记 `APPOINTED`。
- **Then** 首次生成状态为 `CONFIRMED` 的维保预约并回填 `appointment_id`，任务转为 `APPOINTED`；第二次返回 `409` 且不产生新预约。

### AC-7：触达免打扰优先与频控拦截
- **Given** 客户 1 未开启免打扰，7 天内无已发送或已送达触达；客户 2 已开启免打扰。
- **When** 对客户 1 连续发送两次模拟短信，再对客户 2 发送一次企业微信触达。
- **Then** 客户 1 首次返回 `SENT` 且生成 `DEMO-SMS-{touchLogId}` 消息号，第二次返回 `BLOCKED_FREQ`；客户 2 返回 `BLOCKED_DND`；三次均落库触达记录并写对应审计。

### AC-8：预约到店转接车回填
- **Given** 门店 1 有一张 `CONFIRMED` 维保预约。
- **When** 售后顾问调用 `POST /api/aftersales/receptions` 并传入 `appointmentId`。
- **Then** 接车环检单创建成功，预约状态转为 `ARRIVED` 并回填 `reception_id`；对已到店或已取消预约再次接车返回 `409`。

### AC-9：统一分页、时间筛选与导出限制
- **Given** 门店 1 存在多条线索、关怀任务与预约，其中一条线索的 `created_at` 为 `2026-12-25 23:59:59.999`。
- **When** 以 `startDate=2026-12-25&endDate=2026-12-25` 查询列表，并请求超过 `erp.export.max-rows` 的导出。
- **Then** 查询命中该边界记录且不包含 `2026-12-26 00:00:00.000` 的记录；超限导出返回 `400` 并提示实际条数与上限，同时写 `EXPORT` 审计。

---

## 9. 依赖、风险与后续规划

### 依赖与风险
- **跨模块端口稳定性**：`SalesDealQuery`、`StoreStaffQuery`、`CrmReferenceQuery`、`AppointmentLookup`、`PerformanceMetricProvider` 任一缺失都会影响撞单、ROI、派发、接车回填或绩效取数；需保持端口契约与集成测试。
- **线索手机号明文存储**：`crm_lead.mobile` 当前未做加密存储，存在库内明文风险，接口层与导出已脱敏；后续迁移加密时需同步盲索引与查重逻辑。
- **触达为演示实现**：当前 `DemoCrmMessageProvider` 返回模拟回执，不具备真实送达与失败重试能力；接入真实网关时需补充回执状态回写与失败重试。
- **无自动归属裁决**：撞单仅提示，依赖集团线下归属规则；多门店仍可能同时跟进同一客户。
- **`CONTACTED` 状态未闭环**：当前只有历史种子数据与标签使用，没有接口把任务推进到 `CONTACTED`。

### 后续规划
- 对接真实短信与企业微信网关，替换演示消息实现并补齐送达回执、失败重试与模板管理。
- 评估 `crm_lead.mobile` 加密迁移与手机号盲索引查重。
- 评估集团撞单归属裁决与改派审批流。
- 逐步启用 `INSURANCE_RENEWAL`、`ANNUAL_INSPECTION`、`ANNIVERSARY_CARE`、`CHURN_WINBACK` 四类关怀任务生成。
