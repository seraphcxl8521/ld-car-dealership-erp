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
- `erp-crm` 依赖 `erp-master`（读写客户/车籍基础信息）、`erp-integration`（短信/企微外部消息发送）与 `erp-infra`。
- **与 `erp-sales`、`erp-aftersales` 零循环依赖**：
  - `erp-sales` 交车完成时发布领域事件 `VehicleDeliveredEvent` → `erp-crm` 订阅后自动更新客户成交状态、计算首保/年检/交车周年日期，并生成“交车 3/7 天回访”与首保提醒计划。
  - `erp-aftersales` 维保工单完工离厂时发布 `WorkOrderClosedEvent` → `erp-crm` 订阅后更新该车的 `last_service_store_id`（最近服务门店）、`last_service_at`、`last_service_mileage_km` 与日均行驶里程估算，并自动生成“完工 3 天满意度回访”及重算下次保养提醒日期。
  - `erp-crm` 中客服/顾问创建的维保预约单 `crm_service_appointment`，在客户到店时由 `erp-aftersales` 引用转开接车环检单 `aft_reception`。

---

## 3. 获客渠道归因与轻量线索池

### 3.1 二级渠道 + 市场活动归因模型
- **渠道层级（`crm_channel`）**：一级渠道（如 `ONLINE_MEDIA` 线上垂媒、`SHORT_VIDEO` 短视频、`WALK_IN` 自然进店、`REFERRAL` 老客转介绍、`OFFLINE_EVENT` 线下活动、`OEM_ASSIGN` 厂家下发）→ 二级子渠道（如懂车帝、汽车之家、抖音、小红书、某商场巡展）。
- **市场活动（`crm_campaign`）**：关联二级渠道、活动时间、投放门店范围与投放预算（`budget_cents`），用于计算单条线索成本（CPL）与单车获客成本（CAC）。
- **双维度归因固化**：
  - **首次获客归因**固化在 `mst_customer`（`first_channel_id`、`first_campaign_id`、`referrer_customer_id`），记录客户最初如何进入集团。
  - **成交归因**固化在 `sal_order`（`lead_id`、`source_channel_id`、`source_campaign_id`、`referrer_customer_id`），记录本次购车订单由哪条线索和渠道促成。

### 3.2 集团多门店防撞单规则
- 客户主档 `mst_customer` 在集团内共享，但购车线索 `crm_lead` 按门店（`store_id`）独立建档跟进。
- 录入线索手机号时，系统实时校验同租户下是否存在其他门店的活跃线索或已成交记录，并在界面**高亮提示撞单信息**（不阻断合法建档，由集团管理层按既定归属规则裁决），避免销售盲目重复联系。

---

## 4. 购车后全周期维保提醒与关怀规则引擎

### 4.1 可配置规则（`crm_care_rule`）
支持租户级默认配置及按**品牌 / 车型 / 动力类型（燃油/混动/纯电）**覆盖配置：

| 提醒/关怀类型 | 触发计算逻辑 |
| --- | --- |
| `FIRST_MAINTENANCE`（首保） | 距交车日期满 N 个月（如 3/6 个月），或按日均里程推算接近首保公里数（如 3000/5000km），提前 15 天生成提醒 |
| `REGULAR_MAINTENANCE`（定保） | 距上次保养满 N 个月（燃油常为 6 个月、纯电常为 12 个月）或推算里程接近定保间隔（先到为准），提前 15 天触发 |
| `INSURANCE_RENEWAL`（续保） | 距 `mst_customer_vehicle.insurance_expire_at` 前 60 / 30 / 15 天阶梯生成 |
| `ANNUAL_INSPECTION`（年检） | 根据 `first_reg_date` 按国家机动车检验周期（第 2/4/6/8/10 年及 10 年以上每年）提前 30 天触发 |
| `DELIVERY_FOLLOW_UP`（交车回访） | 交车后第 3 天 / 第 7 天触发 |
| `SERVICE_FOLLOW_UP`（维保回访） | 维保工单离厂后第 3 天触发满意度回访 |
| `BIRTHDAY_CARE` / `ANNIVERSARY_CARE` | 车主生日当天、交车周年纪念日触发祝福 |
| `CHURN_WINBACK`（流失预警） | 超过 N 个月（如 12/18 个月）无任何进厂维保记录触发唤回任务 |

### 4.2 日均里程推算方法
- 当车辆有 >= 2 次历史进厂记录（或交车 + 至少 1 次进厂记录）时，按最近两次有效里程差除以天数计算 `avg_daily_km`（做合理上下限截断，如 `[5, 200]` km/天），推算当前预估里程；无历史进厂记录时按租户默认日均里程（如 30 km/天）或仅按时间维度触发。

### 4.3 集团单一归属防骚扰规则
- 每日定时任务扫描生成 `crm_care_task` 时，**归属门店严格取该车辆的 `last_service_store_id`（最近一次进厂维保门店）；若从未进厂维保，则取 `sold_store_id`（购车门店）**。
- 同一车辆、同一规则类型在同一周期内通过唯一业务周期键 `UK(tenant_id, customer_vehicle_id, care_type, cycle_key)` 幂等防重，**杜绝集团内多家门店同时联系同一车主**。

---

## 5. 双轨触达、频控与预约闭环

1. **内部人工跟进闭环**：
   - 自动派发 `crm_care_task` 给归属门店的对应服务顾问或客服专员（支持按门店客服组轮询分配）。
   - 顾问在 PC 或移动端登记联系结果（已预约 / 暂不需要 / 无人接听 / 战败流失），若客户同意进厂，**一键生成维保预约单 `crm_service_appointment`**，到店扫码直接带入 `aft_reception` 接车环检。
2. **自动消息触达（经 Outbox 异步发送）**：
   - 支持按规则配置自动或一键发送**阿里云短信** / **企业微信外部联系人消息**，发送记录与通道回执落库 `crm_touch_log`。
3. **防骚扰频控与免打扰合规**：
   - `mst_customer` 维护 `do_not_disturb`（全局免打扰/退订标记）及分通道开关。
   - 非紧急关怀/营销类自动消息受租户级频控保护（如同一客户 7 天内最多触达 1 次，同一天最多 1 条），避免短信轰炸引发客诉。

---

## 6. 验证方式

- **渠道归因测试**：验证从 `crm_channel` → `crm_campaign` → `crm_lead` → `sal_order` 成交后，客户首次渠道与订单成交渠道完整保留，ROI 聚合查询准确。
- **规则与幂等测试**：构造交车事件与工单完工事件，验证定时任务重复执行两次时 `crm_care_task` 仅生成 1 条，且跨店维保后下次提醒自动切换归属至“最近服务门店”。
- **免打扰与频控测试**：标记 `do_not_disturb = true` 或命中 7 天频控的客户，自动外发短信/企微消息被拦截并在 `crm_touch_log` 记录拦截原因。
