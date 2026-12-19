# ADR-005: 用户运营体系（获客渠道归因与购车后全周期维保关怀）

- 状态：Accepted
- 决策日期：2026-12-17
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-002](002-external-integrations-and-outbox.md)、[ADR-003](003-core-database-model.md)、[PRODUCT_SENSE.md](../PRODUCT_SENSE.md)

---

## 1. 背景与目标

4S 店集团的核心增长依赖两端：
1. **前端获客可归因**：清楚每位线索与购车客户来自哪个渠道（懂车帝、汽车之家、抖音、小红书、自然进店、老客转介绍、车展活动等），打通“渠道/活动 → 线索跟进 → 到店试驾 → 新车成交 → 单车毛利”的全链路 ROI 核算。
2. **后端基盘可留存**：车主购车后，系统能自动围绕车辆生命周期（首保、定期保养、保险续保、年检、交车/维保满意度回访、生日/周年关怀、超期未进厂流失预警）触发精准提醒与跟进，提升回厂率与续保率，同时避免集团内多门店重复骚扰。

---

## 2. 模块边界与事件驱动解耦（`erp-crm`）

新增独立业务域 Maven 模块 `erp-crm`（数据库表前缀 `crm_`），遵循模块化单体单向依赖约束：
- `erp-crm` 依赖 `erp-master`（读写客户/车籍基础信息）与 `erp-infra`；外部消息通过 `erp-crm` 内的 `CrmMessageProvider` SPI 发送，首期提供 demo 实现，后续由 `erp-integration` 替换，不反向依赖销售或售后。
- `erp-sales` 可单向依赖 `erp-crm` 的 `CrmLeadFacade` 做成交归因；`erp-aftersales` 只通过事件与 CRM 联动，不反向依赖 CRM。
- **可靠事件通道**：在 `erp-infra` 落地最小 Outbox（`sys_outbox_event`，事务内写入、轮询分发、重试与消费幂等）。`erp-sales` 交车完成时写 `VehicleDeliveredEvent`，`erp-aftersales` 离厂时写 `WorkOrderClosedEvent`，由 `erp-crm` 幂等消费；原 `AftersalesService.close` 直接回写 `mst_customer_vehicle` 的逻辑迁入 CRM 的离厂事件处理。`erp-sales`、`erp-aftersales` 写事件时通过 `erp-infra` 的 `OutboxWriter`，不直接写表。
- `erp-crm` 中客服/顾问创建的维保预约单 `crm_service_appointment`，在客户到店时由 `erp-aftersales` 引用转开接车环检单 `aft_reception`。
- **依赖落地**：`erp-crm` 依赖 `erp-infra`、`erp-master`，不依赖销售/售后；`erp-sales` 单向依赖 `erp-crm` 的 `CrmLeadFacade`。`sys_outbox_event` 归为 `TENANT_SHARED`，调度器按事件行的 `tenant_id/store_id` 显式构造 `TenantContext` 后分发，业务模块不直接写表。
- **投递语义**：`OutboxWriter` 与业务同事务写入；`OutboxDispatcher` 轮询 `PENDING` 或到期重试行，先用条件更新抢占为 `PROCESSING`，再在事务模板内分发；成功置 `SENT`，失败指数退避，默认 `max_retries = 5`，超过后置 `DEAD_LETTER`。首期提供死信查询与人工重新投递接口（写审计），不自动重放、不做独立死信管理页面。
- **投递触发与配置**：默认 `demo.outbox.scan-delay-ms = 1000` 轮询；`OutboxDispatcher.drain()` 供集成测试与补偿重投显式调用；死信重投后重置 `retry_count` 与 `next_retry_at` 再进入 `PENDING`，事件载荷不修改。
- **测试确定性**：Outbox 在测试中通过显式 `drain()` 触发；E2E 等待任务或事件完成后断言，不依赖固定 sleep。
- **预约回填依赖**：`erp-aftersales` 不直接依赖 `erp-crm`，改为依赖 `erp-infra` 中的 `AppointmentLookup` 端口（`lookup` 只读校验、`markArrived` 回填 `reception_id` 与 `ARRIVED`），由 `erp-crm` 实现；`erp-aftersales` 不反向依赖 CRM，`erp-crm` 也不依赖售后。端口不存在时（如独立模块测试）接车仍可成功，但 `appointmentId` 回填直接失败并明确报错，避免静默跳过。
- **顾问名单**：CRM 不直接查询 IAM 的 `sys_user_role`/`sys_user` 表；轮询派发通过 `erp-infra` 的 `StoreStaffQuery` 端口获取门店 `ACTIVE` 且具有指定角色码的用户，由 `erp-iam` 提供实现。`erp-crm` 只依赖端口，不新增对 `erp-iam` 的 Maven 依赖；端口缺失时 `assignee_user_id` 置空并保持 `PENDING`。
- **销售事实读取**：CRM 不直接查询 `sal_order`；撞单的“已成交”判断与 ROI 的成交订单汇总通过 `erp-infra` 的 `SalesDealQuery` 端口读取，由 `erp-sales` 实现。`erp-crm` 只依赖端口，不新增对 `erp-sales` 的 Maven 依赖。

---

## 3. 获客渠道归因与轻量线索池

### 3.1 二级渠道 + 市场活动归因模型
- **渠道层级（`crm_channel`）**：一级渠道（如 `ONLINE_MEDIA` 线上垂媒、`SHORT_VIDEO` 短视频、`WALK_IN` 自然进店、`REFERRAL` 老客转介绍、`OFFLINE_EVENT` 线下活动、`OEM_ASSIGN` 厂家下发）→ 二级子渠道（如懂车帝、汽车之家、抖音、小红书、某商场巡展）。
- **市场活动（`crm_campaign`）**：关联二级渠道、活动时间、投放门店范围与投放预算（`budget_cents`），用于计算单条线索成本（CPL）与单车获客成本（CAC）。
- **双维度归因固化**：
  - **首次获客归因**固化在 `mst_customer`（`first_channel_id`、`first_campaign_id`、`referrer_customer_id`），记录客户最初如何进入集团。
  - **成交归因**固化在 `sal_order`（`lead_id`、`source_channel_id`、`source_campaign_id`、`referrer_customer_id`），记录本次购车订单由哪条线索和渠道促成。
- **首期最小字段补齐**：`mst_customer` 增加 `customer_type`、`birthday`、`source_store_id`、`first_channel_id`、`first_campaign_id`、`referrer_customer_id`、`do_not_disturb`；`mst_customer_vehicle` 增加 `insurance_expire_at`、`first_reg_date`、`avg_daily_km`；`sal_order` 增加 `lead_id`、`source_channel_id`、`source_campaign_id`、`referrer_customer_id`。保留现有 `customer_name` 列名，以实际 schema 为准修正 ADR-003 中的 `name`。
- **客户建档与归因补齐**：线索首次创建时按 `tenant_id + mobile` 查 `mst_customer`；存在则关联并只补齐为空的首次获客字段，不存在则创建客户主档（`customer_no = CUS-{id}`、`customer_type = INDIVIDUAL`、`customer_name` 取线索姓名）并回填 `customer_id`；后续线索改手机号不自动合并客户，只做撞单提示。
- **编码与唯一约束**：`lead_no = LEAD-{id}`；`channel_code`、`campaign_code` 由调用方传入且租户内唯一；`crm_channel` 建 `UK(tenant_id, channel_code)`，`crm_campaign` 建 `UK(tenant_id, campaign_code)` 与 `IDX(tenant_id, channel_id, start_at)`，`crm_lead` 建 `UK(tenant_id, lead_no)`、`IDX(tenant_id, mobile)`、`IDX(tenant_id, store_id, status, next_follow_at)`、`IDX(tenant_id, channel_id, created_at)`。首期不设 `delete_token` 软删列，统一用 `status = INACTIVE` 停用。

### 3.2 集团多门店防撞单规则
- 客户主档 `mst_customer` 在集团内共享，但购车线索 `crm_lead` 按门店（`store_id`）独立建档跟进。
- 录入线索手机号时，系统实时校验同租户下是否存在其他门店的活跃线索或已成交记录，并在界面**高亮提示撞单信息**（不阻断合法建档，由集团管理层按既定归属规则裁决），避免销售盲目重复联系。
- 首期撞单只提示、不拦截：返回候选门店、负责人、状态与脱敏手机号，写入 `is_group_duplicate` 与审计；不做归属裁决或改派审批。
- **撞单口径**：其他门店活跃线索（`crm_lead.status IN (NEW, FOLLOWING, TEST_DRIVEN)`）或 `SalesDealQuery.hasDeliveredDeal` 返回的已交车订单；候选始终不返回明文手机号。

### 3.3 线索状态机、归属与转化
- **状态机**：`NEW → FOLLOWING → TEST_DRIVEN → ORDERED`；任一活跃态可转 `LOST` 并必填 `lost_reason`。不设手工“重开”，同一客户可新建线索。
- **分配边界**：销售顾问可自建线索，负责人默认为本人；`SALES_MANAGER`、`STORE_GM`、`GROUP_ADMIN` 可指派或改派负责人并写审计。线索归属门店为创建时的当前门店，跨店不可见、不可改；集团管理员可按租户汇总查看。
- **转化边界**：建单时带 `leadId` 调用 `CrmLeadFacade` 校验，**创建销售订单即标记 `ORDERED`** 并回填 `converted_order_id`；线索保持 `ORDERED`，不随订单取消回退，同一线索只能转化一次。
- **首期 ROI 口径**：渠道为租户级两级树；活动关联渠道、门店与预算。提供按渠道/活动的线索数、试驾数、成交订单数、成交率、`CPL = 活动实际花费 / 活动线索数`、`CAC = 活动实际花费 / 成交订单数`；成交归因由 `SalesDealQuery` 按订单的 `source_channel_id`、`source_campaign_id` 汇总。单车毛利不并入首期 CRM ROI，留给 `erp-analytics`。

---

## 4. 购车后全周期维保提醒与关怀规则引擎

### 4.1 可配置规则（`crm_care_rule`）
支持租户级默认配置及按**门店 / 品牌 / 动力类型（燃油/混动/纯电）**覆盖配置；`store_id = 0` 表示租户级默认，非 0 表示门店覆盖。`GROUP_ADMIN` 管理租户级规则，`SALES_MANAGER`、`STORE_GM` 管理本门店规则。

| 提醒/关怀类型 | 首期 | 触发计算逻辑 |
| --- | --- | --- |
| `FIRST_MAINTENANCE`（首保） | 是 | 距交车日期满 N 个月（如 3/6 个月），或按日均里程推算接近首保公里数（如 3000/5000km），提前 15 天生成提醒 |
| `REGULAR_MAINTENANCE`（定保） | 是 | 距上次保养满 N 个月（燃油常为 6 个月、纯电常为 12 个月）或推算里程接近定保间隔（先到为准），提前 15 天触发 |
| `INSURANCE_RENEWAL`（续保） | 否，保留枚举 | 距 `mst_customer_vehicle.insurance_expire_at` 前 60 / 30 / 15 天阶梯生成 |
| `ANNUAL_INSPECTION`（年检） | 否，保留枚举 | 根据 `first_reg_date` 按国家机动车检验周期（第 2/4/6/8/10 年及 10 年以上每年）提前 30 天触发 |
| `DELIVERY_FOLLOW_UP`（交车回访） | 是 | 交车后第 3 天 / 第 7 天触发 |
| `SERVICE_FOLLOW_UP`（维保回访） | 是 | 维保工单离厂后第 3 天触发满意度回访 |
| `BIRTHDAY_CARE` / `ANNIVERSARY_CARE` | 生日是；周年否 | 车主生日当天、交车周年纪念日触发祝福 |
| `CHURN_WINBACK`（流失预警） | 否，保留枚举 | 超过 N 个月（如 12/18 个月）无任何进厂维保记录触发唤回任务 |

首期规则按租户配置，支持按品牌和动力类型覆盖；未启用类型只保留枚举和规则配置入口，不自动生成任务。

### 4.2 日均里程推算方法
- 当车辆有 >= 2 次历史进厂记录（或交车 + 至少 1 次进厂记录）时，按最近两次有效里程差除以天数计算 `avg_daily_km`，截断到 `[5, 200]` km/天并推算当前预估里程；不足两次记录时不推算里程，只按时间维度触发。

### 4.3 集团单一归属防骚扰规则
- 任务归属门店严格取该车辆的 `last_service_store_id`（最近一次进厂维保门店）；若从未进厂维保，则取 `sold_store_id`（购车门店）。离厂事件把 `last_service_store_id` 切到离厂门店；已生成任务的归属门店不因后续换店自动迁移，只有新周期的新任务按最新归属生成。
- 同一车辆、同一规则类型在同一周期内通过唯一业务周期键 `UK(tenant_id, customer_vehicle_id, care_type, cycle_key)` 幂等防重，**杜绝集团内多家门店同时联系同一车主**。

### 4.4 任务生成时机与派发
- **两段式生成**：交车/离厂事件消费时立即更新车籍服务信息并生成对应回访任务（3/7 天）；首保、定保、生日由每日定时任务扫描已到期或进入提前期的车辆生成。
- **成交事实**：首期不新增客户成交状态字段；成交事实由 `sal_order.status = DELIVERED` 与线索 `ORDERED` 体现，交车事件只更新车籍/生成回访任务。
- **派发**：首期按门店内 `SERVICE_ADVISOR` 活跃用户轮询；若无人可派则 `assignee_user_id` 为空并保持 `PENDING`，由门店经理手动指派。
- **状态机**：`PENDING → CONTACTED → APPOINTED → COMPLETED`，另有 `SKIPPED`、`CLOSED`；登记联系结果写 `follow_result`，选择“已预约”时创建 `crm_service_appointment`（`CONFIRMED`）并回填 `appointment_id`，任务转 `APPOINTED`。
- **周期键**：回访用 `DELIVERY_3D`/`DELIVERY_7D`/`SERVICE_3D`，周期提醒用 `YYYY-MM`，生日用 `YYYY`；`crm_care_task` 建 `UK(tenant_id, customer_vehicle_id, care_type, cycle_key)`。

---

## 5. 双轨触达、频控与预约闭环

1. **内部人工跟进闭环**：
   - 顾问登记联系结果（已预约 / 暂不需要 / 无人接听 / 战败流失）；若客户同意进厂，**一键生成维保预约单 `crm_service_appointment`**。
   - 预约可改约、取消、标记到店或未到店；到店后由 `erp-aftersales` 接车接口引用 `appointmentId` 转开 `aft_reception`，回填 `reception_id` 并把预约转 `ARRIVED`。一个任务最多生成一张有效预约，取消后可重新建。
2. **自动消息触达（经 Outbox 异步发送）**：
   - 首期提供 `CrmMessageProvider` SPI 和 demo 实现，支持 `SMS` 与 `WECOM_EXTERNAL` 两种渠道，以模拟回执落库 `crm_touch_log`；后续替换为真实阿里云短信/企微实现，不改业务代码。
3. **防骚扰频控与免打扰合规**：
   - 发送前强制校验：`mst_customer.do_not_disturb = true` 拦截为 `BLOCKED_DND`；同一客户 7 天内已有 `SENT`/`DELIVERED` 触达则拦截为 `BLOCKED_FREQ`。命中后仍写 `crm_touch_log` 并记录原因。
   - 租户级频控天数从规则读取，默认 7 天。
4. **PII 展示与明文查看**：
   - 列表与详情默认脱敏手机号；负责人本人、`GROUP_ADMIN`、`STORE_GM` 可调用单独明文接口，每次写入 `SENSITIVE_READ` 审计；撞单候选始终只返回脱敏手机号。
   - 现有 `/api/master/customers` 同步改为默认脱敏；本轮不做手机号加密存储迁移。

### 5.4 首期接口、页面与角色

- **后端 API**：`/api/crm/channels`、`/api/crm/campaigns`（含 ROI 汇总）、`/api/crm/leads`（含跟进、撞单、转化校验、明文）、`/api/crm/care-rules`、`/api/crm/care-tasks`（含登记结果与建预约）、`/api/crm/appointments`、`/api/crm/touch-logs`；同时调整 `/api/master/customers` 脱敏与 `/api/aftersales/receptions` 接收 `appointmentId`。
- **前端页面**：新增 `/crm/leads`、`/crm/care-tasks`、`/crm/appointments`、`/crm/roi` 四个页面；`AdminLayout` 增加“CRM 客户运营”菜单组；`SalesOrderListView` 增加可选线索选择；`WorkOrderListView` 增加“从预约接车”入口。
- **角色权限**：不启用 `sys_permission` 细粒度校验，沿用现有角色码：`SALES_CONSULTANT` 管理本人线索和任务；`SALES_MANAGER`、`STORE_GM` 管理本门店线索改派、规则和预约；`GROUP_ADMIN` 管理渠道、活动、租户级规则和集团汇总；`SERVICE_ADVISOR` 管理本门店关怀任务和预约。租户 1001 现有种子已含 `SERVICE_ADVISOR`（`sa-a1`，门店 1101），`SALES_MANAGER` 仅在租户开通模板中存在、demo 种子尚未实例化；`V16__crm_demo_seed.sql` 仅补 `SALES_MANAGER` 角色行（租户 1001）与账号 `salesmgr-a1`（门店 1101），不新增其他角色模板。
- **事件迁移**：从 `AftersalesService.close` 删除直接回写 `mst_customer_vehicle` 的 SQL，改为同事务写 `WorkOrderClosedEvent`；`SalesOrderService.deliver` 写 `VehicleDeliveredEvent`。CRM 消费事件时通过 `CustomerVehicleFacade` 更新最近服务信息并生成回访任务；保留现有交车守卫、离厂校验与审计。
- **迁移与交付**：新增 `V15__crm.sql`（9 张 `crm_*` 表，其中 8 张业务表 + `crm_processed_event`，另加 `sys_outbox_event`，并补齐主数据/订单字段）与 `V16__crm_demo_seed.sql`；同步 `DataTableRegistry`、`SchemaInitIntegrationTest`（表数 62 → 72）、重新生成 `docs/generated/db-schema.md`，更新 ADR-003、README、QUALITY_SCORE 与 Demo 手册。H2 迁移、后端测试、前端检查与 E2E 已执行；MySQL 8 空库迁移验证按既定安排后续补做，本轮不宣称已通过。

### 5.5 事件载荷与消费幂等

- `VehicleDeliveredEvent` 载荷：`tenantId`、`storeId`、`orderId`、`deliveryRecordId`、`customerId`、`customerVehicleId`、`vin`、`vehicleSkuId`、`brandName`、`modelName`、`deliveredAt`；`biz_key = VEHICLE_DELIVERED:{deliveryRecordId}`。
- `WorkOrderClosedEvent` 载荷：`tenantId`、`storeId`、`woId`、`customerId`、`customerVehicleId`、`vin`、`repairType`、`mileageKm`、`closedAt`；`biz_key = WORK_ORDER_CLOSED:{woId}`。
- 新增 `crm_processed_event`（`tenant_id`、`store_id`、`event_type`、`biz_key`、`processed_at`，`UK(tenant_id, biz_key)`）记录消费成功；CRM 消费与写幂等记录同事务，任务唯一键兜底。最终表数为 72（9 张 `crm_*` 表 + `sys_outbox_event`）。
- 预约到店回填：`erp-aftersales.createReception` 接收 `appointmentId`，校验属于当前门店且状态为 `CONFIRMED`；接车成功后同事务调用 `AppointmentLookup.markArrived` 回填 `reception_id` 并转 `ARRIVED`。
- 迁移清单补充：`mst_customer`、`mst_customer_vehicle`、`sal_order` 的字段扩展；`DataTableRegistry` 中 `crm_channel`、`crm_processed_event` 归 `TENANT_SHARED`，`crm_campaign` 与 `crm_care_rule` 归 `STORE_COLLABORATIVE`（`store_id = 0` 表示集团/租户默认，对全部门店可见；非 0 仅归属门店可见），`crm_lead`、`crm_lead_follow_up`、`crm_care_task`、`crm_touch_log`、`crm_service_appointment` 归 `STORE_SINGLE`，`sys_outbox_event` 归 `TENANT_SHARED`。

---

## 6. 验证方式

- **渠道归因测试**：验证从 `crm_channel` → `crm_campaign` → `crm_lead` → `sal_order` 成交后，客户首次渠道与订单成交渠道完整保留，ROI 聚合查询准确。
- **规则与幂等测试**：构造交车事件与工单完工事件，验证定时任务重复执行两次时 `crm_care_task` 仅生成 1 条，且跨店维保后下次提醒自动切换归属至“最近服务门店”。
- **免打扰与频控测试**：标记 `do_not_disturb = true` 或命中 7 天频控的客户，自动外发短信/企微消息被拦截并在 `crm_touch_log` 记录拦截原因。
- **线索与预约测试**：验证线索转化后回填订单归因、同一线索不可重复转化、撞单只提示不阻断；预约到店转接车后回填 `reception_id` 与 `ARRIVED`。
- **模块与表分类测试**：验证 `erp-aftersales` 不依赖 `erp-crm`、`erp-crm` 不依赖 `erp-sales`/`erp-aftersales`；`DataTableRegistry` 覆盖全部 72 张表，未分类表 fail-closed；跨店/跨租户 CRM 数据不可见。
