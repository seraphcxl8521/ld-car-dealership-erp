# ADR-003: 数据库核心模型设计（Core Database Model）

- 状态：Accepted
- 决策日期：2026-12-17
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-001](001-modular-monolith-and-multi-tenancy.md)、[ADR-002](002-external-integrations-and-outbox.md)、[SECURITY.md](../SECURITY.md)
- 与生成物的关系：本文是数据库领域模型设计权威文档；Flyway SQL 迁移脚本落地后，物理表结构快照以自动生成的 [db-schema.md](../generated/db-schema.md) 为准。

---

## 1. 全局建表与命名规范

### 1.1 模块表前缀（强隔离）

每张表只归属单一 Maven 业务模块，禁止跨模块直连对方表或跨模块 SQL JOIN：

| 前缀 | 归属模块 | 说明 |
| --- | --- | --- |
| `plt_` | `erp-platform` | SaaS 平台运营（租户、套餐配额） |
| `sys_` | `erp-iam` / `erp-infra` | 组织门店、用户权限、企微/钉钉映射、Outbox、审计日志 |
| `mst_` | `erp-master` | 车型、仓库、供应商、配件目录、集团共享客户与车辆档案、文件对象 |
| `apr_` | `erp-approval` | 轻量可配置多级审批规则、实例与任务 |
| `veh_` | `erp-vehicle` | 整车采购、在库商品车台账（VIN）、库存流水、跨店调拨 |
| `sal_` | `erp-sales` | 新车销售订单、费用明细、电子合同、交车放行 |
| `crm_` | `erp-crm` | 获客渠道/市场活动、线索池、维保提醒与关怀规则/任务、触达记录、维保预约 |
| `aft_` | `erp-aftersales` | 接车环检、维保工单（工时/配件）、配件采购/调拨/FIFO 批次库存与流水 |
| `fin_` | `erp-finance` | 应收/应付、支付单/实收流水、退款、单车成本毛利、开票、对账 |
| `ext_` | `erp-integration` | 租户级加密外部集成配置、第三方回调幂等日志 |

### 1.2 全局数据类型与演进铁律

1. **主键**：全部表统一使用分布式有序 `BIGINT UNSIGNED`（Snowflake / TSID），**严禁使用 `AUTO_INCREMENT`**。
2. **金额**：全部金额字段统一使用 `BIGINT`（单位：**分**），字段名必须以 `_cents` 结尾（如 `amount_cents`、`unit_cost_cents`），避免元/分混用与浮点误差。
3. **数量与工时**：整车数量为 `INT`；配件数量与工时支持小数（如机油升数、0.5 工时）统一使用 `DECIMAL(12, 3)`。
4. **枚举与状态**：统一使用语义化 `VARCHAR(32)`（如 `IN_STOCK`、`SALES_LOCKED`），禁止无意义魔法数字。
5. **时间**：统一使用 `DATETIME(3)`，应用与数据库会话统一采用 UTC+8（`Asia/Shanghai`）或全局统一 UTC（在 `erp-bootstrap` 初始化时固定，禁止混用）。
6. **索引与分库分表预留**：
   - 所有租户表强制带 `tenant_id BIGINT UNSIGNED NOT NULL`，且**所有核心联合索引以 `tenant_id` 为最左前缀**。
   - 门店独立核算表同时带 `store_id BIGINT UNSIGNED NOT NULL`。
   - **严禁定义数据库物理外键（`FOREIGN KEY`）**，引用完整性由应用层事务和唯一索引保障。
   - 字符集统一 `utf8mb4` / `utf8mb4_0900_ai_ci`，引擎统一 `InnoDB`。

### 1.3 两类通用字段模板

- **A. 可变业务/档案表（支持逻辑删除 + 乐观锁）**：
  - `id BIGINT UNSIGNED PRIMARY KEY`
  - `tenant_id BIGINT UNSIGNED NOT NULL`（平台表除外）
  - `store_id BIGINT UNSIGNED NOT NULL`（仅门店级表）
  - `version INT UNSIGNED NOT NULL DEFAULT 0`（乐观锁版本号）
  - `created_by BIGINT UNSIGNED NOT NULL` / `created_at DATETIME(3) NOT NULL`
  - `updated_by BIGINT UNSIGNED NOT NULL` / `updated_at DATETIME(3) NOT NULL`
  - `deleted_at DATETIME(3) NULL`
  - `delete_token BIGINT UNSIGNED NOT NULL DEFAULT 0`（未删除为 `0`，逻辑删除时原子更新为本行 `id`；**所有业务唯一索引必须写成 `UNIQUE (tenant_id, biz_key, delete_token)`**）
- **B. 不可变账本/流水/审计表（只追加、禁止 UPDATE 业务金额与 DELETE）**：
  - `id BIGINT UNSIGNED PRIMARY KEY`
  - `tenant_id BIGINT UNSIGNED NOT NULL`（及 `store_id`）
  - `created_by BIGINT UNSIGNED NOT NULL` / `created_at DATETIME(3) NOT NULL`
  - 不设 `deleted_at` / `delete_token`，冲红通过新增红字/反向冲销记录实现。

---

## 2. 跨域核心实体关系图（ER）

```mermaid
erDiagram
    plt_tenant ||--o{ sys_org_unit : "owns"
    plt_tenant ||--o{ sys_store : "owns"
    sys_org_unit ||--o| sys_store : "binds_store"
    sys_store ||--o{ veh_vehicle_unit : "holds_stock"
    sys_store ||--o{ sal_order : "sells"
    sys_store ||--o{ aft_work_order : "repairs"
    sys_store ||--o{ aft_part_stock : "holds_parts"

    mst_vehicle_model ||--o{ veh_vehicle_unit : "defines_model"
    mst_customer ||--o{ mst_customer_vehicle : "owns"
    veh_vehicle_unit ||--o| mst_customer_vehicle : "transfers_on_delivery(vin)"

    veh_purchase_order ||--|{ veh_purchase_order_item : "has"
    veh_purchase_order ||--o{ veh_vehicle_unit : "receives"
    veh_vehicle_unit ||--o{ veh_vehicle_txn : "logs"
    veh_transfer_order ||--|{ veh_transfer_order_item : "moves"

    mst_customer ||--o{ sal_order : "places"
    veh_vehicle_unit ||--o{ sal_order : "locked_by"
    sal_order ||--|{ sal_order_item : "contains"
    sal_order ||--o{ sal_contract : "signs"
    sal_order ||--o| sal_delivery_record : "delivers"

    mst_customer_vehicle ||--o{ aft_reception : "inspects"
    aft_reception ||--o| aft_work_order : "opens"
    aft_work_order ||--o{ aft_work_order_labor : "has_labor"
    aft_work_order ||--o{ aft_work_order_part : "uses_parts"
    mst_part ||--o{ aft_part_stock : "stocked_in"
    aft_part_stock ||--o{ aft_part_stock_batch : "fifo_batches"
    aft_part_stock_batch ||--o{ aft_part_stock_txn : "batch_txns"

    sal_order ||--o{ fin_receivable : "generates"
    aft_work_order ||--o{ fin_receivable : "splits_by_payer"
    fin_receivable ||--o{ fin_payment_order : "paid_by"
    fin_payment_order ||--o{ fin_payment_txn : "records"
    veh_vehicle_unit ||--o{ fin_vehicle_cost_item : "accumulates_cost"
```

---

## 3. 分模块核心表结构设计

> 说明：以下各表均默认包含 1.3 节对应模板的通用审计/删除/乐观锁字段，表格中仅列出核心业务字段与关键索引。

### 3.1 平台运营域（`erp-platform`，平台级，无 `tenant_id`）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `plt_tenant` | 可变 | `tenant_code`, `tenant_name`, `contact_name`, `contact_mobile`, `status`(ACTIVE/SUSPENDED/EXPIRED), `plan_id`, `max_stores`, `max_users`, `expired_at` | `UK(tenant_code, delete_token)` |
| `plt_tenant_plan` | 可变 | `plan_code`, `plan_name`, `default_max_stores`, `default_max_users`, `feature_flags_json`, `status` | `UK(plan_code, delete_token)` |
| `plt_support_grant` | 可变 | `target_tenant_id`, `granted_by_user_id`, `platform_user_id`, `grant_scope`(READ_ONLY/LIMITED_WRITE), `reason`, `status`(ACTIVE/REVOKED/EXPIRED), `expired_at`, `revoked_at` | `IDX(target_tenant_id, status, expired_at)` |

### 3.2 组织架构、权限与外部身份域（`erp-iam`，租户级）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `sys_org_unit` | 可变 | `parent_id`, `tree_path`(如 `/1/12/45/`), `unit_type`(GROUP/REGION/BRAND_DIV/STORE/DEPT), `unit_code`, `unit_name`, `store_id`(门店及下属部门关联), `sort_order`, `status`, `ext_provider`(WECOM/DINGTALK/NULL), `ext_dept_id` | `UK(tenant_id, unit_code, delete_token)`<br/>`IDX(tenant_id, tree_path)`<br/>`IDX(tenant_id, ext_provider, ext_dept_id)` |
| `sys_store` | 可变 | `org_unit_id`, `store_code`, `store_name`, `legal_entity_name`, `tax_no`, `brand_codes_json`, `province`, `city`, `address`, `phone`, `status`(OPEN/CLOSED) | `UK(tenant_id, store_code, delete_token)`<br/>`UK(tenant_id, org_unit_id, delete_token)` |
| `sys_user` | 可变 | `username`, `mobile`, `password_hash`, `real_name`, `avatar_key`, `primary_org_id`, `primary_store_id`, `status`(ACTIVE/DISABLED/RESIGNED), `token_version`(踢下线递增), `last_login_at` | `UK(tenant_id, mobile, delete_token)`<br/>`UK(tenant_id, username, delete_token)` |
| `sys_user_org` | 可变 | `user_id`, `org_unit_id`, `store_id`, `is_primary`, `job_title` | `UK(tenant_id, user_id, org_unit_id, delete_token)` |
| `sys_role` | 可变 | `role_code`, `role_name`, `data_scope`(ALL_TENANT/REGION/STORE/SELF), `status`, `is_system` | `UK(tenant_id, role_code, delete_token)` |
| `sys_permission` | 平台/租户 | `perm_code`(如 `sales:order:approve`), `perm_name`, `perm_type`(MENU/BUTTON/API), `parent_id`, `api_pattern`, `sort_order` | `UK(perm_code, delete_token)` |
| `sys_role_permission` | 可变 | `role_id`, `permission_id` | `UK(tenant_id, role_id, permission_id, delete_token)` |
| `sys_user_role` | 可变 | `user_id`, `role_id`, `scope_store_id`(可选，限定角色仅在某门店生效) | `UK(tenant_id, user_id, role_id, scope_store_id, delete_token)` |
| `sys_external_identity` | 可变 | `user_id`, `provider`(WECOM/DINGTALK/WECHAT_MINI), `ext_corp_id`, `ext_user_id`, `ext_union_id`, `bound_at` | `UK(tenant_id, provider, ext_corp_id, ext_user_id, delete_token)` |
| `sys_org_sync_log` | 不可变 | `provider`, `sync_type`(FULL/INCREMENTAL), `status`, `added_count`, `updated_count`, `disabled_count`, `error_msg`, `started_at`, `finished_at` | `IDX(tenant_id, created_at)` |

### 3.3 主数据域（`erp-master`，租户级集团共享）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `mst_vehicle_model` | 可变 | `brand_code`, `brand_name`, `series_name`, `model_code`, `model_name`, `model_year`, `msrp_cents`(指导价), `min_retail_price_cents`(门店定价下限), `max_retail_price_cents`(门店定价上限), `fuel_type`, `spec_json`, `approval_status`(DRAFT/PENDING_APPROVAL/APPROVED), `status`(ACTIVE/STOP_PURCHASE/INACTIVE) | `UK(tenant_id, model_code, delete_token)` |
| `mst_warehouse` | 可变 | `store_id`, `warehouse_code`, `warehouse_name`, `warehouse_type`(VEHICLE/PART), `address`, `status` | `UK(tenant_id, store_id, warehouse_code, delete_token)` |
| `mst_supplier` | 可变 | `supplier_code`, `supplier_name`, `supplier_type`(OEM/PART_VENDOR/INSURANCE/FINANCE/OTHER), `tax_no`, `contact_name`, `contact_mobile`, `bank_account_json`, `status` | `UK(tenant_id, supplier_code, delete_token)` |
| `mst_part` | 可变 | `part_code`(原厂件号/SKU), `part_name`, `brand_code`, `category_code`, `unit`(件/升/套), `retail_price_cents`(集团建议零售价), `min_retail_price_cents`, `max_retail_price_cents`, `ref_cost_cents`(参考进价), `is_accessory`(是否精品), `approval_status`(DRAFT/PENDING_APPROVAL/APPROVED), `status`(ACTIVE/STOP_PURCHASE/INACTIVE) | `UK(tenant_id, part_code, delete_token)`<br/>`IDX(tenant_id, part_name)` |
| `mst_store_sku_price` | 可变(门店级) | `store_id`, `sku_type`(VEHICLE_MODEL/PART/BUNDLE), `sku_id`, `store_retail_price_cents`(门店在集团限价区间内配置的零售价), `effective_at`, `status` | `UK(tenant_id, store_id, sku_type, sku_id, delete_token)` |
| `mst_bundle` | 可变 | `bundle_code`, `bundle_name`, `bundle_type`(VEHICLE_ACCESSORY_PACK/MAINTENANCE_PACK), `retail_price_cents`, `min_retail_price_cents`, `max_retail_price_cents`, `approval_status`, `status` | `UK(tenant_id, bundle_code, delete_token)` |
| `mst_bundle_item` | 可变 | `bundle_id`, `item_type`(PART/LABOR), `ref_id`(`part_id` 或工时编码), `item_name`, `qty`, `alloc_price_cents`(分摊售价) | `IDX(tenant_id, bundle_id)` |
| `mst_customer` | 可变 | `customer_no`, `customer_type`(INDIVIDUAL/ENTERPRISE), `name`, `mobile`, `birthday`, `id_no_cipher`(加密存储), `id_no_hash`(用于精确检索), `address`, `source_store_id`, `first_channel_id`(首次获客渠道), `first_campaign_id`, `referrer_customer_id`(推荐人), `do_not_disturb`(免打扰/退订标记), `tags_json` | `UK(tenant_id, customer_no, delete_token)`<br/>`IDX(tenant_id, mobile)`<br/>`IDX(tenant_id, id_no_hash)`<br/>`IDX(tenant_id, first_channel_id)` |
| `mst_customer_vehicle` | 可变 | `vin`, `plate_no`, `customer_id`(当前车主), `model_id`, `brand_name`, `model_name`, `fuel_type`, `exterior_color`, `engine_no`, `first_reg_date`, `mileage_km`, `avg_daily_km`(推算日均里程), `source_type`(SELF_SOLD/EXTERNAL), `sold_store_id`, `sold_order_id`, `delivered_at`, `last_service_store_id`(最近维保门店，关怀归属键), `last_service_at`, `last_service_mileage_km`, `insurance_expire_at`, `next_inspection_date` | `UK(tenant_id, vin, delete_token)`<br/>`IDX(tenant_id, plate_no)`<br/>`IDX(tenant_id, customer_id)`<br/>`IDX(tenant_id, last_service_store_id, last_service_at)` |
| `mst_file_object` | 可变 | `store_id`, `biz_type`(RECEPTION_PHOTO/DRIVING_LICENSE/CONTRACT_PDF/ID_CARD), `biz_id`, `object_key`(OSS 路径), `file_name`, `mime_type`, `size_bytes`, `is_bound`(防孤儿清理) | `UK(tenant_id, object_key, delete_token)`<br/>`IDX(tenant_id, biz_type, biz_id)` |

### 3.4 轻量审批引擎域（`erp-approval`，租户级/门店级）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `apr_rule` | 可变 | `store_id`(0 表示全集团默认规则), `biz_type`(SALES_DISCOUNT/REFUND/VEHICLE_TRANSFER/PURCHASE/SPECIAL_DELIVERY/AFTER_DISCOUNT/STOCK_ADJUST), `rule_name`, `condition_json`(如金额阈值/让利比例), `steps_json`(按序审批角色列表), `priority`, `status` | `IDX(tenant_id, biz_type, store_id, status)` |
| `apr_instance` | 可变 | `store_id`, `biz_type`, `biz_id`, `biz_no`, `rule_id`, `applicant_id`, `title`, `summary_json`, `current_step`, `total_steps`, `status`(PENDING/APPROVED/REJECTED/CANCELLED), `finished_at` | `IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, biz_type, biz_id)` |
| `apr_task` | 可变 | `store_id`, `instance_id`, `step_no`, `assignee_role_id`, `assignee_user_id`, `action`(PENDING/APPROVE/REJECT/TRANSFER), `comment`, `acted_at` | `IDX(tenant_id, instance_id, step_no)`<br/>`IDX(tenant_id, assignee_user_id, action)` |

### 3.5 整车进销存与跨店调拨域（`erp-vehicle`，门店级）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `veh_purchase_order` | 可变 | `store_id`(发起门店/集团总部), `purchase_scope`(STORE自采/GROUP_CENTRAL集采), `target_store_id`(集采直发目标门店), `po_no`, `supplier_id`, `total_qty`, `total_amount_cents`, `freight_cents`, `status`(DRAFT/PENDING_APPROVAL/APPROVED/PARTIAL_RECEIVED/COMPLETED/CANCELLED), `expected_arrival_date`, `remark` | `UK(tenant_id, po_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `veh_purchase_order_item` | 可变 | `store_id`, `po_id`, `model_id`, `exterior_color`, `interior_color`, `qty`, `received_qty`, `unit_price_cents` | `IDX(tenant_id, po_id)` |
| `veh_vehicle_unit` | 可变 | `store_id`(当前归属门店), `warehouse_id`, `location_code`(库位), `vin`, `engine_no`, `certificate_no`(合格证号), `cert_status`(NOT_ARRIVED/IN_STORE/PLEDGED/REDEEMED/HANDED_OVER), `pledge_bank`, `pledge_due_date`, `model_id`, `exterior_color`, `interior_color`, `po_id`, `purchase_price_cents`(裸车采购价), `status`(IN_TRANSIT/IN_STOCK/TRANSFER_LOCKED/SALES_LOCKED/PDI_PASSED/DELIVERED), `damage_status`(NONE/DAMAGED_LOCKED/REPAIRED), `pdi_status`(PENDING/PASSED/FAILED), `locked_biz_type`(SALES_ORDER/TRANSFER), `locked_biz_id`, `lock_expire_at`(现车暂锁超时自动释放时间，实收定金后清空), `inbound_photo_ids_json`, `inbound_at`(算库龄), `delivered_at` | `UK(tenant_id, vin, delete_token)`<br/>`IDX(tenant_id, store_id, status)`<br/>`IDX(tenant_id, model_id, status)`（集团查库用）<br/>`IDX(status, lock_expire_at)`（超时释放扫描）<br/>`IDX(tenant_id, cert_status, pledge_due_date)`（赎证预警） |
| `veh_vehicle_txn` | 不可变 | `store_id`, `vehicle_unit_id`, `vin`, `txn_type`(INBOUND/PDI/LOCK/UNLOCK/TRANSFER_OUT/TRANSFER_IN/DELIVER/STOCK_ADJUST), `from_status`, `to_status`, `biz_type`, `biz_id`, `biz_no`, `remark` | `IDX(tenant_id, vehicle_unit_id, created_at)`<br/>`IDX(tenant_id, store_id, created_at)` |
| `veh_transfer_order` | 可变 | `store_id`(发起/调出门店), `transfer_no`, `from_store_id`, `to_store_id`, `to_warehouse_id`, `transfer_type`(INTERNAL_ALLOCATION/BUYOUT), `settlement_amount_cents`, `status`(DRAFT/PENDING_APPROVAL/APPROVED/IN_TRANSIT/RECEIVED/CANCELLED), `shipped_at`, `received_at` | `UK(tenant_id, transfer_no, delete_token)`<br/>`IDX(tenant_id, from_store_id, status)`<br/>`IDX(tenant_id, to_store_id, status)` |
| `veh_transfer_order_item` | 可变 | `store_id`, `transfer_order_id`, `vehicle_unit_id`, `vin`, `transfer_price_cents` | `UK(tenant_id, transfer_order_id, vehicle_unit_id, delete_token)` |
| `veh_stocktake_order` | 可变 | `store_id`, `stocktake_no`, `warehouse_id`, `is_blind`(默认 true 盲盘), `book_qty`, `counted_qty`, `diff_qty`, `approval_instance_id`, `status`(IN_PROGRESS/PENDING_APPROVAL/COMPLETED/CANCELLED), `finished_at` | `UK(tenant_id, stocktake_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `veh_stocktake_item` | 可变 | `store_id`, `stocktake_id`, `vehicle_unit_id`, `vin`, `book_location`, `counted_location`, `diff_type`(MATCHED/LOCATION_MISMATCH/SURPLUS/LOSS), `remark` | `IDX(tenant_id, stocktake_id, diff_type)` |

### 3.6 新车销售与电子签章域（`erp-sales`，门店级）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `sal_order` | 可变 | `store_id`, `order_no`, `order_mode`(SPOT现车/PRE_ORDER期货), `customer_id`, `lead_id`(关联线索), `source_channel_id`(成交归因渠道), `source_campaign_id`, `referrer_customer_id`, `sales_consultant_id`, `model_id`, `vehicle_unit_id`(锁车/配车后回填), `vin`, `msrp_cents`, `vehicle_sale_price_cents`, `total_amount_cents`(订单应收总额), `intent_amount_cents`(已收意向金), `deposit_required_cents`, `paid_amount_cents`, `discount_cents`, `payment_method`(FULL/FINANCE), `finance_approval_file_id`(按揭批复函 OSS 文件), `status`(DRAFT/PENDING_APPROVAL/SIGNED/DEPOSIT_PAID/FULL_PAID/DELIVERY_APPROVED/DELIVERED/REFUNDING/CANCELLED), `signed_at`, `delivered_at` | `UK(tenant_id, order_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, customer_id)`<br/>`IDX(tenant_id, vehicle_unit_id)`<br/>`IDX(tenant_id, source_channel_id, created_at)` |
| `sal_order_item` | 可变 | `store_id`, `order_id`, `item_type`(VEHICLE/ACCESSORY/FINANCE_FEE/INSURANCE/LICENSE/OTHER), `ref_id`(如 `part_id` 或保险公司 ID), `item_name`, `qty`, `sale_price_cents`, `est_cost_cents`, `amount_cents`, `is_gift` | `IDX(tenant_id, order_id, item_type)` |
| `sal_contract` | 可变 | `store_id`, `contract_no`, `contract_type`(MAIN主合同/SUPPLEMENT补充协议), `biz_type`(VEHICLE_SALES/AFTERSALES_AUTH), `biz_id`, `provider`(ESIGN_VENDOR), `ext_flow_id`, `sign_status`(DRAFT/SENT/SIGNED/REJECTED/EXPIRED/VOIDED), `signed_file_id`(转存私有 OSS 的 `mst_file_object.id`), `signed_at` | `UK(tenant_id, contract_no, delete_token)`<br/>`IDX(tenant_id, biz_type, biz_id)`<br/>`IDX(tenant_id, ext_flow_id)` |
| `sal_delivery_record` | 可变 | `store_id`, `order_id`, `vehicle_unit_id`, `vin`, `customer_vehicle_id`(交车自动建档回填), `delivery_approval_id`, `pdi_checked`, `certificate_handed_over`, `invoice_handed_over`, `handover_photo_ids_json`, `delivered_by`, `delivered_at` | `UK(tenant_id, order_id, delete_token)` |

### 3.7 售后维保工单与配件 FIFO 域（`erp-aftersales`，门店级）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `aft_reception` | 可变 | `store_id`, `reception_no`, `customer_id`, `customer_vehicle_id`, `vin`, `plate_no`, `service_advisor_id`, `mileage_km`, `fuel_level_pct`, `ocr_raw_json`, `inspection_photo_ids_json`, `damage_marks_json`, `customer_complaint`, `status`(DRAFT/CONVERTED/CANCELLED) | `UK(tenant_id, reception_no, delete_token)`<br/>`IDX(tenant_id, store_id, created_at)`<br/>`IDX(tenant_id, vin)` |
| `aft_work_order` | 可变 | `store_id`, `wo_no`, `reception_id`, `orig_wo_id`(返修工单关联原工单 ID), `customer_id`, `customer_vehicle_id`, `vin`, `plate_no`, `service_advisor_id`, `repair_type`(MAINTENANCE/REPAIR/ACCIDENT/WARRANTY/PDI_INSTALL/REWORK), `is_waiting_parts`(缺件等件标记), `has_pending_addendum`(待客户确认增项标记), `claim_doc_file_id`(保险定损单/厂家索赔单 OSS 文件), `labor_total_cents`, `part_total_cents`, `discount_cents`, `receivable_total_cents`, `paid_total_cents`, `status`(RECEPTION/ESTIMATED/DISPATCHED/IN_REPAIR/QC_PASSED/SETTLED/CLOSED/CANCELLED), `qc_by`, `qc_at`, `settled_at`, `closed_at` | `UK(tenant_id, wo_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, customer_vehicle_id, created_at)`（跨店查维保履历）<br/>`IDX(tenant_id, orig_wo_id)` |
| `aft_work_order_labor` | 可变 | `store_id`, `wo_id`, `labor_code`, `labor_name`, `std_hours`, `hour_price_cents`, `discount_cents`, `amount_cents`, `payer_type`(CUSTOMER/INSURANCE/OEM_WARRANTY/STORE_INTERNAL), `payer_id`(保险公司/客户 ID), `is_addendum`, `addendum_confirmed`, `technician_id`, `status` | `IDX(tenant_id, wo_id, payer_type)` |
| `aft_work_order_part` | 可变 | `store_id`, `wo_id`, `part_id`, `part_code`, `part_name`, `req_qty`(申请数), `issued_qty`(已领数), `returned_qty`(已退数), `sale_price_cents`, `fifo_cost_total_cents`(领料时按 FIFO 批次累计成本), `discount_cents`, `amount_cents`, `payer_type`(CUSTOMER/INSURANCE/OEM_WARRANTY/STORE_INTERNAL), `payer_id`, `is_addendum`, `addendum_confirmed` | `IDX(tenant_id, wo_id, payer_type)` |
| `aft_part_purchase_order` | 可变 | `store_id`, `purchase_scope`(STORE/GROUP_CENTRAL), `target_store_id`, `source_wo_id`(售后缺件急采关联工单，可选), `po_no`, `supplier_id`, `warehouse_id`, `tax_included_total_cents`, `freight_cents`, `status`(DRAFT/PENDING_APPROVAL/APPROVED/PARTIAL_RECEIVED/COMPLETED/CANCELLED) | `UK(tenant_id, po_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `aft_part_purchase_order_item` | 可变 | `store_id`, `po_id`, `part_id`, `qty`, `received_qty`, `tax_rate`(如 0.13), `tax_included_price_cents`, `tax_excluded_price_cents` | `IDX(tenant_id, po_id)` |
| `aft_part_stock` | 可变 | `store_id`, `warehouse_id`, `part_id`, `on_hand_qty`(在库总量), `reserved_qty`(已预占), `available_qty`(可用量), `total_cost_cents`(当前 FIFO 批次总成本缓存), `min_safety_qty`(安全库存下限), `max_safety_qty`(安全库存上限), `last_outbound_at`(呆滞件判定键), `is_frozen`(盘点冻结标记) | `UK(tenant_id, store_id, warehouse_id, part_id, delete_token)`<br/>`IDX(tenant_id, part_id, available_qty)`（集团查配件库存）<br/>`IDX(tenant_id, store_id, last_outbound_at)`（呆滞件扫描） |
| `aft_part_stock_batch` | 可变 | `store_id`, `warehouse_id`, `part_id`, `batch_no`, `source_type`(PURCHASE_IN/TRANSFER_IN/RETURN_IN/ADJUST_IN), `source_biz_id`, `initial_qty`, `remaining_qty`, `unit_cost_cents`(批次不含税入库单价含运费分摊，分), `received_at`(FIFO 排序键) | `UK(tenant_id, store_id, batch_no, delete_token)`<br/>`IDX(tenant_id, store_id, warehouse_id, part_id, remaining_qty, received_at)`（FIFO 扣减核心索引） |
| `aft_part_stock_txn` | 不可变 | `store_id`, `warehouse_id`, `part_id`, `batch_id`, `txn_type`(PURCHASE_IN/PURCHASE_RETURN/WO_ISSUE/WO_RETURN/TRANSFER_OUT/TRANSFER_IN/STOCK_ADJUST), `direction`(IN/OUT), `qty`, `unit_cost_cents`, `total_cost_cents`, `balance_after_qty`, `biz_type`, `biz_id`, `biz_no` | `IDX(tenant_id, store_id, part_id, created_at)`<br/>`IDX(tenant_id, biz_type, biz_id)` |
| `aft_part_transfer_order` | 可变 | `store_id`, `transfer_no`, `from_store_id`, `from_warehouse_id`, `to_store_id`, `to_warehouse_id`, `status`(DRAFT/APPROVED/SHIPPED/RECEIVED/CANCELLED), `total_cost_cents`（调出按 FIFO 扣减，调入按调出成本建新批次） | `UK(tenant_id, transfer_no, delete_token)` |
| `aft_part_stocktake_order` | 可变 | `store_id`, `stocktake_no`, `warehouse_id`, `scope_type`(FULL/CATEGORY/SPOT), `is_blind`(默认 true 盲盘), `total_diff_cost_cents`, `approval_instance_id`, `status`(IN_PROGRESS/PENDING_APPROVAL/COMPLETED/CANCELLED), `finished_at` | `UK(tenant_id, stocktake_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `aft_part_stocktake_item` | 可变 | `store_id`, `stocktake_id`, `part_id`, `book_qty`, `counted_qty`, `diff_qty`, `diff_cost_cents`(FIFO 核销差异成本), `remark` | `UK(tenant_id, stocktake_id, part_id, delete_token)` |

### 3.8 业务财务、单车毛利与支付对账域（`erp-finance`，门店级）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `fin_receivable` | 可变 | `store_id`, `ar_no`, `biz_type`(VEHICLE_SALES/WORK_ORDER/TRANSFER), `biz_id`, `biz_no`, `payer_type`(CUSTOMER/INSURANCE/OEM_WARRANTY/INTERNAL_STORE), `payer_id`, `payer_name`, `fee_category`(INTENT/DEPOSIT/DOWN_PAYMENT/LOAN_BALANCE/BALANCE/AFTERSALES_SETTLE), `receivable_cents`, `received_cents`, `refunded_cents`, `status`(UNPAID/PARTIAL_PAID/PAID/REFUNDED/CLOSED), `due_date` | `UK(tenant_id, ar_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, biz_type, biz_id)` |
| `fin_payable` | 可变 | `store_id`, `ap_no`, `biz_type`(VEHICLE_PO/PART_PO/TRANSFER/REBATE), `biz_id`, `supplier_id`, `payable_cents`, `paid_cents`, `status`(UNPAID/PARTIAL_PAID/PAID/CLOSED), `due_date` | `UK(tenant_id, ap_no, delete_token)`<br/>`IDX(tenant_id, store_id, supplier_id, status)` |
| `fin_payment_order` | 可变 | `store_id`, `pay_order_no`(发给支付通道的商户单号), `ar_id`, `biz_type`, `biz_id`, `pay_channel`(AGG_WECHAT/AGG_ALIPAY/POS/BANK_TRANSFER/CASH), `amount_cents`, `status`(INIT/PAYING/PENDING_CASHIER_CONFIRM/SUCCESS/REJECTED/FAILED/CLOSED), `ext_trade_no`, `voucher_file_id`(线下转账回单 OSS 文件), `confirmed_by`(出纳复核人), `confirmed_at`, `paid_at`, `expire_at` | `UK(tenant_id, pay_order_no, delete_token)`<br/>`IDX(tenant_id, ext_trade_no)`<br/>`IDX(tenant_id, ar_id)`<br/>`IDX(tenant_id, store_id, status)`（出纳待复核队列） |
| `fin_payment_txn` | 不可变 | `store_id`, `txn_no`, `direction`(IN/OUT), `pay_channel`, `pay_order_id`, `refund_order_id`, `ar_id`, `ap_id`, `amount_cents`, `ext_trade_no`, `occurred_at`, `operator_id` | `UK(tenant_id, txn_no)`<br/>`IDX(tenant_id, store_id, occurred_at)` |
| `fin_refund_order` | 可变 | `store_id`, `refund_no`, `ar_id`, `orig_pay_order_id`, `approval_instance_id`, `refund_cents`(实退金额), `penalty_cents`(客户违约扣款金额，默认 0), `reason`, `status`(PENDING_APPROVAL/APPROVED/PROCESSING/SUCCESS/FAILED/REJECTED), `ext_refund_no`, `refunded_at` | `UK(tenant_id, refund_no, delete_token)`<br/>`IDX(tenant_id, orig_pay_order_id)` |
| `fin_vehicle_cost_item` | 不可变 | `store_id`, `vehicle_unit_id`, `vin`, `cost_type`(PURCHASE/FREIGHT/PDI_PREP/ACCESSORY_COST/OEM_REBATE/OTHER), `direction`(ADD/DEDUCT), `amount_cents`, `biz_type`, `biz_id`, `remark` | `IDX(tenant_id, vehicle_unit_id, cost_type)`<br/>`IDX(tenant_id, store_id, created_at)` |
| `fin_invoice_record` | 可变 | `store_id`, `biz_type`, `biz_id`, `invoice_type`(MOTOR_VEHICLE_UNIFIED/VAT_SPECIAL/VAT_NORMAL), `invoice_code`, `invoice_no`, `buyer_name`, `buyer_tax_no`, `amount_cents`, `tax_cents`, `file_id`, `status`(ISSUED/VOIDED/RED_DASHED), `issued_at` | `IDX(tenant_id, store_id, biz_type, biz_id)`<br/>`IDX(tenant_id, invoice_no)` |
| `fin_reconciliation_batch` | 不可变 | `store_id`, `pay_channel`, `bill_date`, `channel_count`, `channel_amount_cents`, `local_count`, `local_amount_cents`, `diff_count`, `status`(MATCHED/HAS_DIFF/RESOLVED) | `UK(tenant_id, store_id, pay_channel, bill_date)` |
| `fin_reconciliation_diff` | 可变 | `store_id`, `batch_id`, `diff_type`(CHANNEL_ONLY/LOCAL_ONLY/AMOUNT_MISMATCH), `pay_order_no`, `ext_trade_no`, `channel_amount_cents`, `local_amount_cents`, `handle_status`(OPEN/RESOLVED), `handle_remark`, `handled_by` | `IDX(tenant_id, batch_id, handle_status)` |
| `fin_accounting_period` | 可变 | `store_id`, `period_month`(如 `2026-12`), `status`(OPEN/CLOSED/REOPENED), `closed_by`, `closed_at`, `reopen_approval_id`, `reopen_reason` | `UK(tenant_id, store_id, period_month, delete_token)` |

### 3.9 外部集成与基础设施底座域（`erp-integration` & `erp-infra`）

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `ext_tenant_config` | 可变 | `store_id`(0 表示租户级通用配置), `provider_type`(WECOM/DINGTALK/ESIGN/PAYMENT/OCR/OSS), `provider_code`, `config_cipher`(AES-GCM 加密 JSON，存 AppSecret/商户私钥), `public_config_json`(非敏参数如 CorpId/AppId), `status` | `UK(tenant_id, store_id, provider_type, provider_code, delete_token)` |
| `ext_callback_log` | 不可变 | `provider`, `event_type`, `external_event_id`, `biz_no`, `signature_verified`, `raw_body_hash`, `process_status`(RECEIVED/PROCESSED/IGNORED/FAILED), `error_msg` | `UK(provider, external_event_id)`（全局回调幂等防重）<br/>`IDX(tenant_id, biz_no)` |
| `sys_outbox_event` | 可变(仅状态) | `store_id`, `event_type`, `biz_key`, `payload_json`, `status`(PENDING/PROCESSING/SENT/DEAD_LETTER), `retry_count`, `max_retries`, `next_retry_at`, `last_error` | `IDX(status, next_retry_at)`（调度器轮询索引）<br/>`IDX(tenant_id, biz_key)` |
| `sys_audit_log` | 不可变(按月分区) | `store_id`, `category`(WRITE/SENSITIVE_READ/AUTH/APPROVAL), `risk_level`(HIGH/NORMAL/SENSITIVE_READ), `operator_id`, `operator_name`, `operator_role_snapshot`, `client_type`(PC/MINI_APP/H5/SYSTEM), `client_ip`, `user_agent`, `trace_id`, `action`(如 `SALES_ORDER_UPDATE_PRICE`), `target_type`, `target_id`, `biz_no`, `vin`(可选，支持整车全生命周期追溯), `summary`(可读摘要), `changed_fields_json`(字段前后 Diff), `before_json`(脱敏快照), `after_json`(脱敏快照), `result`(SUCCESS/FAIL), `fail_reason`, `duration_ms` | 按 `created_at` 按月 RANGE 分区（复合主键 `(id, created_at)`）<br/>`IDX(tenant_id, target_type, target_id, created_at)`（单据时间轴）<br/>`IDX(tenant_id, vin, created_at)`（VIN 全生命周期追溯）<br/>`IDX(tenant_id, store_id, operator_id, created_at)`<br/>`IDX(tenant_id, category, result, created_at)`（风控筛选）<br/>详见 [ADR-004](004-audit-trail-and-traceability.md) |

### 3.10 用户运营与客户生命周期域（`erp-crm`，租户级配置 + 门店级跟进任务）

详见 [ADR-005](005-crm-acquisition-and-lifecycle-care.md)。

| 表名 | 类型 | 核心字段 | 关键索引与约束 |
| --- | --- | --- | --- |
| `crm_channel` | 可变(租户级) | `parent_id`(0 为一级渠道), `channel_level`(1/2), `channel_code`, `channel_name`(如懂车帝/抖音/自然进店/老客转介绍), `channel_type`(ONLINE_MEDIA/SHORT_VIDEO/WALK_IN/REFERRAL/OFFLINE_EVENT/OEM_ASSIGN), `status` | `UK(tenant_id, channel_code, delete_token)` |
| `crm_campaign` | 可变(租户/门店) | `store_id`(0 表示全集团活动), `campaign_code`, `campaign_name`, `channel_id`, `start_at`, `end_at`, `budget_cents`, `actual_cost_cents`, `status` | `UK(tenant_id, campaign_code, delete_token)`<br/>`IDX(tenant_id, channel_id, start_at)` |
| `crm_lead` | 可变(门店级) | `store_id`, `lead_no`, `customer_id`, `customer_name`, `mobile`, `channel_id`, `campaign_id`, `referrer_customer_id`, `intention_model_id`, `intention_level`(H/A/B/C/O/F), `owner_user_id`, `status`(NEW/FOLLOWING/TEST_DRIVEN/ORDERED/LOST), `is_group_duplicate`(集团撞单标记), `next_follow_at`, `converted_order_id`, `lost_reason` | `UK(tenant_id, lead_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, next_follow_at)`<br/>`IDX(tenant_id, mobile)`（撞单检索）<br/>`IDX(tenant_id, channel_id, created_at)` |
| `crm_lead_follow_up` | 不可变(门店级) | `store_id`, `lead_id`, `operator_id`, `follow_type`(PHONE/WECOM/VISIT/TEST_DRIVE), `content`, `next_follow_at` | `IDX(tenant_id, lead_id, created_at)` |
| `crm_care_rule` | 可变(租户级) | `brand_code`(空表示通用), `fuel_type`(ICE/EV/PHEV/ALL), `care_type`(FIRST_MAINTENANCE/REGULAR_MAINTENANCE/INSURANCE_RENEWAL/ANNUAL_INSPECTION/DELIVERY_FOLLOW_UP/SERVICE_FOLLOW_UP/BIRTHDAY_CARE/ANNIVERSARY_CARE/CHURN_WINBACK), `trigger_months`, `trigger_km`, `advance_days`, `auto_touch_channels_json`(SMS/WECOM), `msg_template_code`, `freq_limit_days`, `status` | `IDX(tenant_id, care_type, status)` |
| `crm_care_task` | 可变(门店级) | `store_id`(归属最近服务门店或购车门店), `task_no`, `rule_id`, `care_type`, `cycle_key`(如 `2026-M12` 或 `MAINT_2`, 周期防重键), `customer_id`, `customer_vehicle_id`, `vin`, `due_date`, `assignee_user_id`, `status`(PENDING/CONTACTED/APPOINTED/COMPLETED/CLOSED/SKIPPED), `follow_result`, `appointment_id`, `completed_at` | `UK(tenant_id, customer_vehicle_id, care_type, cycle_key, delete_token)`（集团级周期防重）<br/>`IDX(tenant_id, store_id, status, due_date)`<br/>`IDX(tenant_id, assignee_user_id, status)` |
| `crm_touch_log` | 不可变(门店级) | `store_id`, `care_task_id`, `customer_id`, `customer_vehicle_id`, `channel`(SMS/WECOM_EXTERNAL/WECHAT_TEMPLATE), `template_code`, `content_summary`, `send_status`(QUEUED/SENT/DELIVERED/FAILED/BLOCKED_DND/BLOCKED_FREQ), `ext_msg_id`, `fail_reason`, `sent_at` | `IDX(tenant_id, customer_id, sent_at)`（频控校验核心索引）<br/>`IDX(tenant_id, care_task_id)` |
| `crm_service_appointment` | 可变(门店级) | `store_id`, `appt_no`, `care_task_id`, `customer_id`, `customer_vehicle_id`, `vin`, `plate_no`, `service_advisor_id`, `appt_time`, `service_type`(MAINTENANCE/REPAIR/INSURANCE), `remark`, `status`(CONFIRMED/ARRIVED/CANCELLED/NO_SHOW), `reception_id`(到店转环检回填) | `UK(tenant_id, appt_no, delete_token)`<br/>`IDX(tenant_id, store_id, appt_time, status)` |

---

## 4. 关键事务与复杂逻辑落库约定

### 4.1 配件批次 FIFO 扣减与退料回冲
1. **领料出库（`WO_ISSUE`）**：
   - 先获取 Redis 分布式锁 `lock:part:{tenant_id}:{store_id}:{warehouse_id}:{part_id}`。
   - 在 `@Transactional` 内：先校验 `aft_part_stock.available_qty >= req_qty`；再按 `SELECT ... FROM aft_part_stock_batch WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_id = ? AND remaining_qty > 0 ORDER BY received_at ASC, id ASC FOR UPDATE` 顺序扣减各批次 `remaining_qty`。
   - 每扣减一个批次，写入一条不可变 `aft_part_stock_txn`（记录 `batch_id` 与该批次 `unit_cost_cents`），汇总真实批次成本回填至 `aft_work_order_part.fifo_cost_total_cents`，并原子更新 `aft_part_stock`（校验 `version`）。
2. **工单退料（`WO_RETURN`）**：
   - 按原领料流水 `aft_part_stock_txn` 的 `batch_id` 倒序（后领先退或按原批次单价）回冲对应批次 `remaining_qty`（或生成带原批次成本的 `RETURN_IN` 批次），并同步冲减 `aft_work_order_part.fifo_cost_total_cents`。
3. **跨门店配件调拨**：
   - 调出门店按 FIFO 扣减批次库存并汇总调出成本；调入门店收货确认时，以该调出批次成本创建新入库批次（`source_type = TRANSFER_IN`），确保全集团库存总成本守恒。

### 4.2 售后工单多付费方拆单结算
- 工单质检通过进入结算时，按 `aft_work_order_labor` 与 `aft_work_order_part` 的 `(payer_type, payer_id)` 分组汇总金额：
  - `CUSTOMER` → 生成客户自费应收单 `fin_receivable`（支持现场扫码/POS 实时收款）。
  - `INSURANCE` → 生成保险公司应收单 `fin_receivable`（支持挂账月结与保险回款核销）。
  - `OEM_WARRANTY` → 生成主机厂索赔应收单 `fin_receivable`。
  - `STORE_INTERNAL` → 计入店内成本/赠送，不向外部催收。
- 所有 `CUSTOMER` 应收结清（或特批挂账）后，工单状态流转至 `SETTLED` / `CLOSED`。

### 4.3 整车锁车、放车与交车自动转档
- **锁车**：Redis 锁 `lock:vin:{tenant_id}:{vin}` + 条件更新 `UPDATE veh_vehicle_unit SET status='SALES_LOCKED', locked_biz_type='SALES_ORDER', locked_biz_id=?, version=version+1 WHERE tenant_id=? AND id=? AND status='IN_STOCK' AND version=?`，防同一台车被两个销售顾问同时锁单。
- **交车自动建档**：`sal_delivery_record` 提交时在同一事务内：① 更新 `veh_vehicle_unit.status = 'DELIVERED'` 并写 `veh_vehicle_txn`；② 按 `vin` 在 `mst_customer_vehicle` 中插入或更新（`source_type = 'SELF_SOLD'`）并绑定车主与 `sold_order_id`，此后集团内任意 4S 店售后均可直接查到该车档案。

### 4.4 单车综合毛利核算公式
单车综合毛利由实时账本汇总计算（不靠人工填报）：
- **单车收入** = `sal_order_item` 中该订单所有非赠品项 `amount_cents` 之和（裸车 + 精品 + 金融服务费 + 保险佣金/代办 + 上牌费）。
- **单车成本** = `fin_vehicle_cost_item` 中该 `vehicle_unit_id` 所有 `ADD` 项（裸车采购价 + 运费 + PDI/整备 + 精品领料 FIFO 成本）减去 `DEDUCT` 项（主机厂返利冲减）。

---

## 5. 后续落地与验证方式

1. **Flyway 迁移脚本拆分**：在 `backend/erp-bootstrap/src/main/resources/db/migration/` 下按域拆分初始化脚本（`V20261217_01__platform_and_iam.sql`、`V20261217_02__master_and_approval.sql`、`V20261217_03__vehicle_and_sales.sql`、`V20261217_04__aftersales_and_parts.sql`、`V20261217_05__finance_and_integration.sql`）。
2. **生成物校验**：基于 MySQL 8.0 容器执行 Flyway 迁移后，通过自动化脚本导出生成 [docs/generated/db-schema.md](../generated/db-schema.md)，并在 CI 校验无漂移。
3. **关键测试覆盖**：
   - 多租户隔离测试：租户 A 与租户 B 交叉查询、原生 SQL 扫描。
   - 逻辑删除唯一键测试：删除同 VIN / 同手机号记录后重新创建成功，再次删除仍不冲突。
   - 并发测试：同 VIN 并发锁车仅 1 次成功；多批次配件并发领料 FIFO 扣减精确无负库存；同支付单号并发 5 次回调仅入账 1 次。
