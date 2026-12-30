# ADR-003: 数据库核心模型设计（Core Database Model）

- 状态：Accepted
- 决策日期：2026-12-17
- 最近更新：2026-12-30
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-001](001-modular-monolith-and-multi-tenancy.md)、[ADR-002](002-external-integrations-and-outbox.md)、[ADR-012](012-document-time-model-and-query-standards.md)、[ADR-018](018-auth-redis-shedlock-http-and-mysql-test-standardization.md)、[SECURITY.md](../SECURITY.md)
- 演进说明（2026-12-30，ADR-018）：本文保留 ADR-003 定稿时的历史设计记录；原 H2 MySQL 模式、`plt_platform_session` 与 98 张业务表已由 [ADR-018](018-auth-redis-shedlock-http-and-mysql-test-standardization.md) 演进为 Docker MySQL 8.0（`erp_demo`）+ Redis 7（DB 0）、97 张表（96 张业务表 + 第三方框架表 `shedlock`）与 Sa-Token 有状态随机 Token。当前事实以 ADR-018、ARCHITECTURE.md 与 `docs/generated/db-schema.md` 为准。
- 与生成物的关系：本文是数据库领域模型设计权威文档；Flyway SQL 迁移脚本落地后，物理表结构快照以自动生成的 [db-schema.md](../generated/db-schema.md) 为准。

---

## 1. 全局建表与命名规范

### 1.1 模块表前缀（强隔离）

每张表只归属单一 Maven 业务模块，禁止跨模块直连对方表或跨模块 SQL JOIN：

| 前缀 | 归属模块 | 说明 |
| --- | --- | --- |
| `plt_` | `erp-platform` | SaaS 平台运营（租户、套餐配额） |
| `sys_` | `erp-iam` / `erp-infra` | 组织门店、用户权限、企微/钉钉映射、Outbox、审计日志 |
| `mst_` | `erp-master` | 品牌、整车 SPU/SKU、配件 SPU/SKU、仓库、供应商、集团共享客户与车辆档案、文件对象 |
| `apr_` | `erp-approval` | 轻量可配置多级审批规则、实例与任务 |
| `veh_` | `erp-vehicle` | 整车采购、在库商品车台账（VIN）、库存流水、跨店调拨 |
| `sal_` | `erp-sales` | 新车销售订单、费用明细、交车放行 |
| `crm_` | `erp-crm` | 获客渠道/市场活动、线索池、维保提醒与关怀规则/任务、触达记录、维保预约 |
| `aft_` | `erp-aftersales` | 接车环检、维保工单（工时/配件）、配件采购/调拨/FIFO 批次库存与流水 |
| `fin_` | `erp-finance` | 应收/应付、支付单/实收流水、退款、单车成本毛利、开票、对账 |
| `ext_` | `erp-integration` | 租户级加密外部集成配置、第三方回调幂等日志、电子签章合同 |
| `ana_` | `erp-analytics` | 经营/财务/售后/CRM 轻汇总表（只读分析域） |
| `hr_` | `erp-hr` | 部门树、员工档案、考勤同步与日结、月度锁、绩效考核方案与考核单 |
| `ai_` | `erp-assistant` | ERP 帮助助手问答会话与消息（按 `tenant_id + user_id` 本人隔离） |

### 1.2 全局数据类型与演进铁律

1. **主键**：全部表统一使用分布式有序 `BIGINT UNSIGNED`（Snowflake / TSID），**严禁使用 `AUTO_INCREMENT`**。
2. **金额**：全部金额字段统一使用 `BIGINT`（单位：**分**），字段名必须以 `_cents` 结尾（如 `amount_cents`、`unit_cost_cents`），避免元/分混用与浮点误差。
3. **数量与工时**：整车数量为 `INT`；配件数量与工时支持小数（如机油升数、0.5 工时）统一使用 `DECIMAL(12, 3)`。
4. **枚举与状态**：统一使用语义化 `VARCHAR(32)`（如 `IN_STOCK`、`SALES_LOCKED`），禁止无意义魔法数字。
5. **时间**：统一使用 `DATETIME(3)`（纯业务日期使用 `DATE`），应用、Jackson、数据库会话与容器环境全局锁定 `Asia/Shanghai` 时区，禁止使用受 2038 上限与会话时区影响的 `TIMESTAMP`；详见 [ADR-012](012-document-time-model-and-query-standards.md)。
6. **索引与分库分表预留**：
   - 所有租户表强制带 `tenant_id BIGINT UNSIGNED NOT NULL`，且**所有核心联合索引以 `tenant_id` 为最左前缀**。
   - 门店独立核算表同时带 `store_id BIGINT UNSIGNED NOT NULL`。
   - **严禁定义数据库物理外键（`FOREIGN KEY`）**，引用完整性由应用层事务和唯一索引保障。
   - 字符集统一 `utf8mb4` / `utf8mb4_0900_ai_ci`，引擎统一 `InnoDB`。
7. **中文表与字段注释**：所有 MySQL 8.0 / H2 MySQL 模式 DDL 必须为每张表提供中文表备注（`COMMENT='中文表备注'`），并为每个字段提供中文列注释（`COMMENT '中文字段说明'`）；设计文档中的字段说明须与 DDL COMMENT 一致。当前初始化基线已统一补齐表/列注释，后续迁移必须保持同一约束。H2 2.3.232 MySQL 模式已验证支持表级与列级中文 COMMENT，并可在 `INFORMATION_SCHEMA` 的 REMARKS 中读取。（历史说明：ADR-018 已全面移除 H2，当前仅面向 MySQL 8.0）

### 1.3 两类通用字段模板

**统一审计时间戳硬约束（全库零例外）**：全库所有业务表（当前 96 张，ADR-018 后全库共 97 张含第三方框架表 `shedlock`；含主数据、单据、明细、关联表以及不可变流水/审计表）均必须同时具备非空 `created_at`（创建时间）与 `updated_at`（更新时间），当前 `V1__init_schema.sql` 已按 [ADR-012](012-document-time-model-and-query-standards.md) 统一为以下列定义：

- `created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间'`
- `updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间'`

数据库层通过 `DEFAULT CURRENT_TIMESTAMP` / `ON UPDATE CURRENT_TIMESTAMP` 保证直接 SQL 写入与更新时自动维护；应用层通过 MyBatis-Plus `ErpMetaObjectHandler`（`insertFill` 填充 `createdAt` 与 `updatedAt`，`updateFill` 刷新 `updatedAt`）配合实体 `@TableField(fill = FieldFill.INSERT)` / `@TableField(fill = FieldFill.INSERT_UPDATE)` 形成 ORM 兜底。不可变账本/流水/审计表在只追加、无更新时 `created_at` 与 `updated_at` 两值一致。该约束由 `SchemaInitIntegrationTest` 对全库 96 张业务表逐表门禁校验（第三方框架表 `shedlock` 在 Schema 门禁中显式豁免）。

**统一预留扩展字段硬约束（全库零例外）**：全库所有业务表（含平台表、主数据、单据、明细、关联表以及不可变流水/审计表）均必须包含可空 `extra_json`（预留扩展JSON），统一列定义如下：

- `extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）'`

该列当前仅作为数据库结构预留，**无实体、Mapper、API 或前端读写契约**；`NULL` 表示未使用，现有 `feature_flags_json`、`payload_json`、`spec_json` 等专用 JSON 列继续按原用途使用，不合并、不替换。未来启用前须先明确业务语义、校验、权限与审计；不可变账本/流水/审计表的 `extra_json` 同样不得通过 `UPDATE` 修改。该约束由 `SchemaInitIntegrationTest` 对全库业务表及新增迁移后的最终 schema 强制门禁校验；当前基线 96 张业务表均已包含该列（`shedlock` 框架表豁免），后续新建表必须遵守。

- **A. 可变业务/档案表（支持逻辑删除 + 乐观锁）**：
  - `id BIGINT UNSIGNED PRIMARY KEY`（主键ID，Snowflake/TSID）
  - `tenant_id BIGINT UNSIGNED NOT NULL`（租户ID；平台表除外）
  - `store_id BIGINT UNSIGNED NOT NULL`（门店ID；仅门店级表）
  - `version INT UNSIGNED NOT NULL DEFAULT 0`（乐观锁版本号）
  - `created_by BIGINT UNSIGNED NOT NULL`（创建人ID）/ `created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)`（创建时间）
  - `updated_by BIGINT UNSIGNED NOT NULL`（最后修改人ID）/ `updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)`（更新时间）
  - `deleted_at DATETIME(3) NULL`（逻辑删除时间，NULL 表示未删除）
  - `delete_token BIGINT UNSIGNED NOT NULL DEFAULT 0`（逻辑删除占位，未删除为 `0`，删除时原子更新为本行 `id`；**所有业务唯一索引必须写成 `UNIQUE (tenant_id, biz_key, delete_token)`**）
- **B. 不可变账本/流水/审计表（只追加、禁止 UPDATE 业务金额与 DELETE）**：
  - `id BIGINT UNSIGNED PRIMARY KEY`（主键ID）
  - `tenant_id BIGINT UNSIGNED NOT NULL`（租户ID；门店级表同时含 `store_id`，门店ID）
  - `created_by BIGINT UNSIGNED NOT NULL`（创建人ID）/ `created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)`（创建时间）
  - `updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)`（更新时间；与 `created_at` 同样为全库强制列，无更新时两值一致）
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

    sys_store ||--o{ sys_store_brand : "authorized_brands"
    mst_brand ||--o{ sys_store_brand : "authorized_to_stores"
    mst_brand ||--o{ mst_vehicle_spu : "has_vehicle_spu"
    mst_vehicle_spu ||--o{ mst_vehicle_sku : "has_vehicle_sku"
    mst_vehicle_sku ||--o{ veh_vehicle_unit : "defines_vehicle_sku"
    mst_brand ||--o{ mst_part_spu : "has_part_spu"
    mst_part_spu ||--o{ mst_part_sku : "has_part_sku"
    mst_vehicle_sku |o--o{ mst_customer_vehicle : "optional_catalog_reference"
    mst_customer ||--o{ mst_customer_vehicle : "owns"
    veh_vehicle_unit ||--o| mst_customer_vehicle : "transfers_on_delivery(vin)"

    veh_purchase_order ||--|{ veh_purchase_order_item : "has"
    veh_purchase_order ||--o{ veh_vehicle_unit : "receives"
    veh_vehicle_unit ||--o{ veh_vehicle_txn : "logs"
    veh_transfer_order ||--|{ veh_transfer_order_item : "moves"

    mst_customer ||--o{ sal_order : "places"
    mst_vehicle_sku ||--o{ sal_order : "ordered_as"
    veh_vehicle_unit ||--o{ sal_order : "locked_by"
    sal_order ||--|{ sal_order_item : "contains"
    sal_order ||--o{ ext_esign_contract : "signs_vehicle_sales"
    sal_order ||--o| sal_delivery_record : "delivers"
    aft_work_order ||--o{ ext_esign_contract : "signs_aftersales_auth"
    ext_esign_contract }o--o| mst_file_object : "archives_pdf"

    mst_customer_vehicle ||--o{ aft_reception : "inspects"
    aft_reception ||--o| aft_work_order : "opens"
    aft_work_order ||--o{ aft_work_order_labor : "has_labor"
    aft_work_order ||--o{ aft_work_order_part : "uses_parts"
    mst_part_sku ||--o{ aft_part_stock : "stocked_in"
    mst_part_sku ||--o{ mst_bundle_item : "bundled_in"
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

> 说明：以下各表均默认包含 1.3 节对应模板的通用审计/删除/乐观锁字段，表格中仅列出核心业务字段与关键索引。表名括号内为该表的中文表备注（DDL 表级 `COMMENT='...'`），字段括号内为该列的中文列注释（DDL 列级 `COMMENT '...'`）；初始化基线建表时直接声明全表备注与列注释，后续迁移同样强制补齐，且必须与本文保持一致。

### 3.1 平台运营域（`erp-platform`，平台级，无 `tenant_id`）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `plt_tenant`（租户主表） | 可变 | `tenant_code`(租户编码，全局唯一), `tenant_name`(租户名称/车行集团名称), `logo_url`(集团标志URL，站内路径或外链，可空), `theme_color`(集团主题主色，`#RRGGBB`，可空), `contact_name`(联系人姓名), `contact_mobile`(联系人手机号), `status`(租户状态：ACTIVE-正常/SUSPENDED-暂停/EXPIRED-到期), `plan_id`(套餐ID，逻辑关联 `plt_tenant_plan.id`), `max_stores`(允许开通门店数上限), `max_users`(允许开通用户数上限), `expired_at`(租户服务到期时间) | `UK(tenant_code, delete_token)` |
| `plt_tenant_plan`（租户套餐表） | 可变 | `plan_code`(套餐编码), `plan_name`(套餐名称), `default_max_stores`(默认门店数上限), `default_max_users`(默认用户数上限), `feature_flags_json`(功能开关配置JSON), `status`(套餐状态：ACTIVE-启用/INACTIVE-停用) | `UK(plan_code, delete_token)` |
| `plt_platform_user`（平台运营账号表） | 可变 | `username`(登录用户名), `password_hash`(密码哈希), `real_name`(真实姓名), `status`(账号状态：ACTIVE-正常/DISABLED-禁用), `created_at`(创建时间) | `UK(username)` |
| `plt_platform_session`（平台登录会话表，已由 ADR-018 移除） | 可变 | `token`(会话令牌), `user_id`(平台用户ID), `expires_at`(过期时间), `created_at`(创建时间) | `PK(token)`<br/>`IDX(user_id)`；ADR-018 后平台登录态改用 Sa-Token `StpLogic("platform")` + Redis |
| `plt_support_session`（平台支持会话表） | 可变 | `token`(临时支持令牌), `grant_id`(支持授权ID), `tenant_id`(目标租户ID), `platform_user_id`(平台运维用户ID), `expires_at`(过期时间), `created_at`(创建时间) | `PK(token)`<br/>`IDX(grant_id)` |
| `plt_audit_log`（平台审计日志表） | 不可变 | `actor_user_id`(操作人ID), `target_tenant_id`(目标租户ID), `action`(动作), `detail`(详情), `created_at`(创建时间) | `IDX(target_tenant_id, created_at)` |
| `plt_support_grant`（平台限时支持授权表） | 可变 | `target_tenant_id`(被授权排查的目标租户ID), `granted_by_user_id`(发起授权的租户管理员用户ID), `platform_user_id`(获授权的平台运维用户ID), `grant_scope`(授权范围：READ_ONLY-只读/LIMITED_WRITE-受限写入), `reason`(授权原因), `status`(授权状态：ACTIVE-生效/REVOKED-已撤销/EXPIRED-已过期), `expired_at`(授权到期时间), `revoked_at`(撤销时间) | `IDX(target_tenant_id, status, expired_at)` |

### 3.2 组织架构、权限与外部身份域（`erp-iam`，租户级）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `sys_org_unit`（组织单元表） | 可变 | `parent_id`(上级组织单元ID，顶级为 0), `tree_path`(组织树路径，如 `/1/12/45/`), `unit_type`(组织类型：GROUP-集团/REGION-大区/BRAND_DIV-品牌事业部/STORE-门店/DEPT-部门), `unit_code`(组织单元编码), `unit_name`(组织单元名称), `store_id`(关联门店ID，门店及下属部门填写), `sort_order`(同级展示排序号), `status`(状态：ACTIVE-启用/INACTIVE-停用), `ext_provider`(外部组织同步来源：WECOM-企业微信/DINGTALK-钉钉/NULL-未关联), `ext_dept_id`(外部平台部门ID) | `UK(tenant_id, unit_code, delete_token)`<br/>`IDX(tenant_id, tree_path)`<br/>`IDX(tenant_id, ext_provider, ext_dept_id)` |
| `sys_store`（门店主表） | 可变 | `org_unit_id`(所属组织单元ID), `store_code`(门店编码), `store_name`(门店名称), `legal_entity_name`(独立法人名称), `tax_no`(税号), `province`(省份), `city`(城市), `address`(地址), `phone`(联系电话), `status`(门店状态：OPEN-营业/CLOSED-关闭) | `UK(tenant_id, store_code, delete_token)`<br/>`UK(tenant_id, org_unit_id, delete_token)` |
| `sys_store_brand`（门店授权品牌关系表） | 可变 | `store_id`(门店ID，逻辑关联 `sys_store.id`), `brand_id`(品牌ID，逻辑关联 `mst_brand.id`), `status`(授权状态：ACTIVE-有效/INACTIVE-停用) | `UK(tenant_id, store_id, brand_id, delete_token)`<br/>`IDX(tenant_id, brand_id, status)` |
| `sys_user`（用户账号表） | 可变 | `username`(登录用户名), `mobile`(手机号), `password_hash`(密码哈希), `real_name`(真实姓名), `avatar_key`(头像对象存储Key), `primary_org_id`(主组织单元ID), `primary_store_id`(主门店ID), `status`(账号状态：ACTIVE-正常/DISABLED-禁用/RESIGNED-离职), `token_version`(令牌版本号，踢下线时递增), `last_login_at`(最后登录时间) | `UK(tenant_id, mobile, delete_token)`<br/>`UK(tenant_id, username, delete_token)` |
| `sys_user_org`（用户组织归属表） | 可变 | `user_id`(用户ID), `org_unit_id`(组织单元ID), `store_id`(门店ID), `is_primary`(是否主组织归属), `job_title`(岗位/职务名称) | `UK(tenant_id, user_id, org_unit_id, delete_token)` |
| `sys_role`（角色表） | 可变 | `role_code`(角色编码), `role_name`(角色名称), `data_scope`(数据范围：ALL_TENANT-全集团/REGION-大区/STORE-门店/SELF-仅本人), `status`(状态：ACTIVE-启用/INACTIVE-停用), `is_system`(是否系统内置角色) | `UK(tenant_id, role_code, delete_token)` |
| `sys_permission`（权限项表） | 平台/租户 | `perm_code`(权限编码，如 `sales:order:approve`), `perm_name`(权限名称), `perm_type`(权限类型：MENU-菜单/BUTTON-按钮/API-接口), `parent_id`(上级权限ID), `api_pattern`(匹配的接口路径模式), `sort_order`(展示排序号) | `UK(perm_code, delete_token)` |
| `sys_role_permission`（角色权限关联表） | 可变 | `role_id`(角色ID), `permission_id`(权限项ID) | `UK(tenant_id, role_id, permission_id, delete_token)` |
| `sys_user_session`（用户会话表，已由 ADR-018 移除） | 可变 | `token`(会话令牌), `user_id`(用户ID), `current_store_id`(当前门店ID), `expires_at`(过期时间), `created_at`(创建时间) | `PK(token)`<br/>`IDX(user_id)`；ADR-018 后租户登录态改用 Sa-Token `StpLogic("tenant")` + Redis |
| `sys_user_role`（用户角色关联表） | 可变 | `user_id`(用户ID), `role_id`(角色ID), `scope_store_id`(可选，限定角色仅在某门店生效的门店ID) | `UK(tenant_id, user_id, role_id, scope_store_id, delete_token)` |
| `sys_external_identity`（外部身份绑定表） | 可变 | `user_id`(系统用户ID), `provider`(外部身份提供方：WECOM-企业微信/DINGTALK-钉钉/WECHAT_MINI-微信小程序), `ext_corp_id`(外部企业/组织ID), `ext_user_id`(外部平台用户ID), `ext_union_id`(外部平台UnionID), `bound_at`(绑定时间) | `UK(tenant_id, provider, ext_corp_id, ext_user_id, delete_token)` |
| `sys_org_sync_log`（组织同步日志表） | 不可变 | `provider`(外部身份提供方：WECOM/DINGTALK), `sync_type`(同步类型：FULL-全量/INCREMENTAL-增量), `status`(同步状态：RUNNING-进行中/SUCCESS-成功/FAILED-失败), `added_count`(新增组织或用户数), `updated_count`(更新组织或用户数), `disabled_count`(停用或离职数), `error_msg`(失败原因), `started_at`(同步开始时间), `finished_at`(同步完成时间) | `IDX(tenant_id, created_at)` |

> `sys_store_brand` 归属 `erp-iam`，`brand_id` 只做逻辑关联（不建物理外键），彻底替代原 `sys_store.brand_codes_json`。门店新建采购/入库、销售、跨店调拨调入、售后新增领料时，必须校验 SKU 所属品牌在门店授权列表中为 `ACTIVE`；存量库存与历史单据不追溯。表级中文备注为“门店授权品牌关系表”，各列中文注释与上表一致。
>
> 组织树 `sys_org_unit` 与品牌目录解耦：不在 `sys_org_unit` 增加 `brand_id`，也不新建组织-品牌映射表；门店可经营品牌仅由 `sys_store_brand` 表达。

### 3.3 主数据域（`erp-master`，租户级集团共享）

目录主数据统一采用 `Brand -> SPU -> SKU` 单树：整车 `mst_brand -> mst_vehicle_spu -> mst_vehicle_sku`，配件 `mst_brand -> mst_part_spu -> mst_part_sku`。SPU 由集团商品管理员维护；门店新增 SKU 必须挂接已有 SPU，确需新增 SPU 时随 `SKU_CATALOG_CHANGE` 合并提报。所有新增表、字段及后续存量表均须带中文 `COMMENT`（表级 `COMMENT='...'`、列级 `COMMENT '...'`）。

#### 3.3.1 品牌与整车/配件目录表

以下表均包含 1.3 节通用字段；业务字段及 DDL 中文注释如下（表名后为表级中文备注）：

**`mst_brand`（品牌主表，表备注：`品牌主表`）**

| 字段 | 类型 | 中文注释（DDL COMMENT） |
| --- | --- | --- |
| `brand_code` | `VARCHAR(64) NOT NULL` | 品牌编码（租户内唯一，创建后不可修改） |
| `brand_name` | `VARCHAR(128) NOT NULL` | 品牌名称 |
| `brand_scope` | `VARCHAR(32) NOT NULL` | 品牌适用范围（VEHICLE-整车 / PART-配件 / BOTH-整车与配件） |
| `logo_url` | `VARCHAR(512) NULL` | 品牌 Logo 地址 |
| `sort_order` | `INT NOT NULL DEFAULT 0` | 展示排序号（越小越靠前） |
| `status` | `VARCHAR(32) NOT NULL` | 品牌状态（ACTIVE-启用 / INACTIVE-停用） |

约束与规则：`UK(tenant_id, brand_code, delete_token)`、`IDX(tenant_id, status, sort_order)`；`brand_code` 创建后不可修改；存在 ACTIVE SPU 或 ACTIVE 门店授权时禁止停用；缩窄 `brand_scope` 前需无对应域 SPU 引用。

**`mst_vehicle_spu`（整车 SPU / 车系主表，表备注：`整车SPU（车系）主表`）**

| 字段 | 类型 | 中文注释（DDL COMMENT） |
| --- | --- | --- |
| `brand_id` | `BIGINT UNSIGNED NOT NULL` | 所属品牌ID（逻辑关联 `mst_brand.id`） |
| `spu_code` | `VARCHAR(64) NOT NULL` | 整车SPU编码（租户内唯一，创建后不可修改） |
| `spu_name` | `VARCHAR(128) NOT NULL` | 车系名称（SPU 名称） |
| `body_type` | `VARCHAR(32) NULL` | 车身形式（SEDAN-轿车 / SUV / MPV / PICKUP-皮卡 / COUPE-跑车 / OTHER-其他） |
| `segment` | `VARCHAR(32) NULL` | 车辆级别（如 A/B/C/D 级或紧凑型/中型/中大型等） |
| `status` | `VARCHAR(32) NOT NULL` | SPU状态（ACTIVE-启用 / INACTIVE-停用） |

约束与规则：`UK(tenant_id, spu_code, delete_token)`、`IDX(tenant_id, brand_id, status)`；任一 SKU 被引用后禁止修改 `brand_id`；存在 ACTIVE 或有库存/在途引用的 SKU 时禁止停用。

**`mst_vehicle_sku`（整车 SKU / 可售车型配置主表，表备注：`整车SKU（可售车型配置）主表`）**

| 字段 | 类型 | 中文注释（DDL COMMENT） |
| --- | --- | --- |
| `spu_id` | `BIGINT UNSIGNED NOT NULL` | 所属整车SPU ID（逻辑关联 `mst_vehicle_spu.id`） |
| `sku_code` | `VARCHAR(64) NOT NULL` | 整车SKU编码（租户内唯一，创建后不可修改） |
| `sku_name` | `VARCHAR(160) NOT NULL` | 整车SKU名称（年款与配置版型全称） |
| `model_year` | `INT NOT NULL` | 车型年款（如 2026） |
| `fuel_type` | `VARCHAR(32) NOT NULL` | 动力类型（ICE-燃油 / HEV-油电混动 / PHEV-插电混动 / EV-纯电 / OTHER-其他） |
| `trim_name` | `VARCHAR(128) NOT NULL` | 配置版本名称（如 2.0G 豪华版） |
| `spec_json` | `JSON NULL` | 扩展配置参数（JSON：驱动形式、座椅数、智驾包等） |
| `msrp_cents` | `BIGINT NOT NULL` | 集团指导价（分） |
| `min_retail_price_cents` | `BIGINT NOT NULL` | 门店零售价下限（分） |
| `max_retail_price_cents` | `BIGINT NOT NULL` | 门店零售价上限（分） |
| `approval_status` | `VARCHAR(32) NOT NULL` | 目录审批状态（DRAFT-草稿 / PENDING_APPROVAL-待审批 / APPROVED-已批准） |
| `status` | `VARCHAR(32) NOT NULL` | SKU状态（ACTIVE-在售 / STOP_PURCHASE-停止新采购 / INACTIVE-停用下架） |

约束与规则：`UK(tenant_id, sku_code, delete_token)`、`IDX(tenant_id, spu_id, model_year, status)`、`IDX(tenant_id, status)`；上架或有引用后禁止修改 `spu_id`；颜色留在 VIN、采购和订单层，不进入 SKU。

**`mst_part_spu`（配件 SPU / 商品族主表，表备注：`配件SPU（商品族）主表`）**

| 字段 | 类型 | 中文注释（DDL COMMENT） |
| --- | --- | --- |
| `brand_id` | `BIGINT UNSIGNED NOT NULL` | 所属品牌ID（逻辑关联 `mst_brand.id`） |
| `spu_code` | `VARCHAR(64) NOT NULL` | 配件SPU编码（租户内唯一，创建后不可修改） |
| `spu_name` | `VARCHAR(128) NOT NULL` | 配件通用品名（如 机油滤清器、雨刮片） |
| `category_code` | `VARCHAR(64) NOT NULL` | 配件品类编码（用于跨品牌品类汇总分析） |
| `is_accessory` | `BOOLEAN NOT NULL DEFAULT FALSE` | 是否精品附件（false-维修配件 / true-精品附件） |
| `unit` | `VARCHAR(32) NOT NULL` | 默认计量单位（如 件/个/升/套） |
| `common_spec_json` | `JSON NULL` | SPU 共性规格参数（JSON：材质、适配说明等） |
| `status` | `VARCHAR(32) NOT NULL` | SPU状态（ACTIVE-启用 / INACTIVE-停用） |

约束与规则：`UK(tenant_id, spu_code, delete_token)`、`IDX(tenant_id, brand_id, status)`、`IDX(tenant_id, category_code, status)`；任一 SKU 被引用后禁止修改 `brand_id`；存在 ACTIVE 或有库存/在途引用的 SKU 时禁止停用。

**`mst_part_sku`（配件 SKU 主表，表备注：`配件SKU主表`）**

| 字段 | 类型 | 中文注释（DDL COMMENT） |
| --- | --- | --- |
| `spu_id` | `BIGINT UNSIGNED NOT NULL` | 所属配件SPU ID（逻辑关联 `mst_part_spu.id`） |
| `sku_code` | `VARCHAR(64) NOT NULL` | 内部配件SKU编码（租户内唯一，创建后不可修改） |
| `sku_name` | `VARCHAR(160) NOT NULL` | 配件SKU名称（品牌件名与规格） |
| `oem_part_no` | `VARCHAR(64) NULL` | 原厂/厂商件号（允许跨品牌重复，不设全局唯一） |
| `pack_spec` | `VARCHAR(128) NULL` | 包装规格（如 4L×1桶、6只装） |
| `retail_price_cents` | `BIGINT NOT NULL` | 集团建议零售价（分） |
| `min_retail_price_cents` | `BIGINT NOT NULL` | 门店零售价下限（分） |
| `max_retail_price_cents` | `BIGINT NOT NULL` | 门店零售价上限（分） |
| `ref_cost_cents` | `BIGINT NOT NULL` | 参考进价（分，盘盈等无历史批次时兜底） |
| `approval_status` | `VARCHAR(32) NOT NULL` | 目录审批状态（DRAFT / PENDING_APPROVAL / APPROVED） |
| `status` | `VARCHAR(32) NOT NULL` | SKU状态（ACTIVE-在售 / STOP_PURCHASE-停止新采购 / INACTIVE-停用下架） |

约束与规则：`UK(tenant_id, sku_code, delete_token)`、`IDX(tenant_id, spu_id, status)`、`IDX(tenant_id, oem_part_no)`、`IDX(tenant_id, sku_name)`；上架或有引用后禁止修改 `spu_id`；库存计量沿用 SPU 的 `unit`，`pack_spec` 仅描述包装差异。

#### 3.3.2 其他主数据表

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `mst_warehouse`（仓库主表） | 可变 | `store_id`(所属门店ID), `warehouse_code`(仓库编码), `warehouse_name`(仓库名称), `warehouse_type`(仓库类型：VEHICLE-整车/PART-配件), `address`(仓库地址), `status`(状态：ACTIVE/INACTIVE) | `UK(tenant_id, store_id, warehouse_code, delete_token)` |
| `mst_supplier`（供应商主表） | 可变 | `supplier_code`(供应商编码), `supplier_name`(供应商名称), `supplier_type`(供应商类型：OEM-主机厂/PART_VENDOR-配件供应商/INSURANCE-保险/FINANCE-金融/OTHER-其他), `tax_no`(税号), `contact_name`(联系人), `contact_mobile`(联系电话), `bank_account_json`(银行账户信息JSON), `status`(状态：ACTIVE/INACTIVE) | `UK(tenant_id, supplier_code, delete_token)` |
| `mst_store_sku_price`（门店SKU限价与自主定价表） | 可变(门店级) | `store_id`(门店ID), `sku_type`(SKU类型：VEHICLE_SKU-整车SKU/PART_SKU-配件SKU/BUNDLE-套餐), `sku_id`(SKU或套餐ID，按 `sku_type` 逻辑关联), `store_retail_price_cents`(门店零售价，分), `status`(状态：ACTIVE/INACTIVE), `updated_by`(最后修改人用户ID), `created_at`/`updated_at`(时间) | `UK(tenant_id, store_id, sku_type, sku_id)`<br/>`IDX(tenant_id, sku_type, sku_id, status)` |
| `mst_bundle`（组合套餐主表） | 可变 | `bundle_code`(套餐编码), `bundle_name`(套餐名称), `bundle_type`(套餐类型：VEHICLE_ACCESSORY_PACK-新车精品包/MAINTENANCE_PACK-保养套餐), `retail_price_cents`(集团建议零售价，分), `min_retail_price_cents`(门店零售价下限，分), `max_retail_price_cents`(门店零售价上限，分), `approval_status`(审批状态：DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准), `status`(状态：ACTIVE-在售/STOP_PURCHASE-停止新采购/INACTIVE-停用下架) | `UK(tenant_id, bundle_code, delete_token)` |
| `mst_bundle_item`（套餐明细表） | 可变 | `bundle_id`(套餐ID), `item_type`(明细类型：PART-配件/LABOR-工时), `ref_id`(引用ID：PART 时为 `mst_part_sku.id`，LABOR 时为工时编码), `item_name`(明细名称), `qty`(数量), `alloc_price_cents`(分摊售价，分) | `IDX(tenant_id, bundle_id)` |
| `mst_customer`（客户档案表） | 可变 | `customer_no`(客户编号), `customer_type`(客户类型：INDIVIDUAL-个人/ENTERPRISE-企业), `customer_name`(客户姓名/名称), `mobile`(手机号), `birthday`(生日), `source_store_id`(首次获客门店ID), `first_channel_id`(首次获客渠道ID), `first_campaign_id`(首次获客活动ID), `referrer_customer_id`(推荐人客户ID), `do_not_disturb`(免打扰/退订标记), `created_at`(创建时间) | `UK(tenant_id, customer_no)`<br/>`IDX(tenant_id, mobile)`<br/>`IDX(tenant_id, first_channel_id)` |
| `mst_customer_vehicle`（客户车辆档案表） | 可变 | `vin`(车架号), `customer_id`(当前车主ID), `vehicle_sku_id`(整车SKU ID，自售车交车时必填，外部收车可为空), `brand_name`(品牌名称快照), `model_name`(车型名称快照), `source_type`(来源：SELF_SOLD-自售/EXTERNAL-外部), `sold_store_id`(售出门店ID), `sold_order_id`(销售订单ID), `delivered_at`(交车时间), `created_at`(创建时间), `last_service_store_id`(最近维保门店ID，关怀归属键), `last_service_at`(最近维保时间), `last_service_mileage_km`(最近维保里程), `insurance_expire_at`(保险到期时间), `first_reg_date`(首次登记日期), `avg_daily_km`(推算日均里程) | `UK(tenant_id, vin)`<br/>`IDX(tenant_id, customer_id)`<br/>`IDX(tenant_id, vehicle_sku_id)`<br/>`IDX(tenant_id, last_service_store_id, last_service_at)` |
| `mst_file_object`（文件对象表） | 可变 | `store_id`(所属门店ID), `biz_type`(业务类型：RECEPTION_PHOTO-接车照片/DRIVING_LICENSE-行驶证/CONTRACT_PDF-合同PDF/ID_CARD-身份证), `biz_id`(业务ID), `object_key`(OSS对象路径), `file_name`(文件名), `mime_type`(MIME类型), `size_bytes`(文件大小，字节), `is_bound`(是否已绑定业务，防孤儿清理) | `UK(tenant_id, object_key, delete_token)`<br/>`IDX(tenant_id, biz_type, biz_id)` |

#### 3.3.3 目录维护规则

- **层级与编码**：`Brand -> SPU -> SKU` 单树；`spu_code`、`sku_code` 租户内唯一且创建后不可修改；`oem_part_no` 仅建普通索引。SKU 上架或产生库存/单据引用后禁止改挂 `spu_id`，SPU 被引用后禁止修改 `brand_id`。
- **审批与停用保护**：SPU 由集团商品管理员维护；门店新增 SKU 挂已有 SPU，缺 SPU 时在同一 `SKU_CATALOG_CHANGE` 提报单中申请“新增 SPU + SKU”，集团审批后一次创建。SKU 有库存或在途/未完结单据引用时禁止直接停用（只能先标记 `STOP_PURCHASE`）；SPU 存在 ACTIVE 或有库存/在途引用 SKU 时禁止停用；品牌存在 ACTIVE SPU 或门店授权时禁止停用。
- **门店品牌授权**：所有新建采购/入库、销售、调拨调入、售后新增领料均按 `sys_store_brand` 校验 SKU 所属品牌授权；库存和成本核算仍以 SKU / VIN / FIFO 批次为最小单元。
- **组合套餐边界**：`mst_bundle` 独立于 Brand/SPU 单树，可不归属品牌或 SPU，允许跨品牌组合底层 `mst_part_sku`；销售或售后选用套餐时按 BOM 展开并复用标准 FIFO 扣减。
- **三级查询与记账粒度**：查询与报表支持 Brand → SPU → SKU 三级筛选与汇总；库存与成本记账仍以 SKU / VIN / FIFO 批次为最小单元。
- **本期范围边界**：配件适配车型关系表不在一期建设；配件 SPU 的 `common_spec_json` 可记录适配说明文本，后续需要精确适配查询时再单独立项建表。
- **中文注释**：上述所有表及字段在 DDL 中均须带中文表备注与列注释；当前基线已全部补齐并由自动化测试校验。

### 3.4 轻量审批引擎域（`erp-approval`，租户级/门店级）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `apr_rule`（审批规则表） | 可变 | `store_id`(门店ID，0 表示全集团默认规则), `biz_type`(业务类型：SALES_DISCOUNT/REFUND/VEHICLE_TRANSFER/PURCHASE/SPECIAL_DELIVERY/AFTER_DISCOUNT/STOCK_ADJUST/SKU_CATALOG_CHANGE), `rule_name`(规则名称), `condition_json`(条件JSON，如金额阈值/让利比例), `steps_json`(审批步骤JSON，按序审批角色列表), `priority`(优先级), `status`(状态：ACTIVE/INACTIVE) | `IDX(tenant_id, biz_type, store_id, status)` |
| `apr_instance`（审批实例表） | 可变 | `store_id`(门店ID), `biz_type`(业务类型), `biz_id`(业务ID), `biz_no`(业务单号), `rule_id`(审批规则ID), `applicant_id`(申请人ID), `title`(审批标题), `summary_json`(审批摘要JSON；SPECIAL_DELIVERY 时 exception_types 记录 FINANCE_BALANCE-按揭尾款未到账/CERT_DEFERRED-合格证先交车后补证), `current_step`(当前步骤), `total_steps`(总步骤数), `status`(审批状态：PENDING/APPROVED/REJECTED/CANCELLED), `finished_at`(完成时间) | `IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, biz_type, biz_id)` |
| `apr_task`（审批任务表） | 可变 | `store_id`(门店ID), `instance_id`(审批实例ID), `step_no`(审批步骤序号), `assignee_role_id`(审批角色ID), `assignee_user_id`(审批人用户ID), `action`(审批动作：PENDING-待处理/APPROVE-同意/REJECT-驳回/TRANSFER-转交), `comment`(审批意见), `acted_at`(审批操作时间) | `IDX(tenant_id, instance_id, step_no)`<br/>`IDX(tenant_id, assignee_user_id, action)` |

> `SPECIAL_DELIVERY` 统一覆盖两类交车例外：`FINANCE_BALANCE`（按揭尾款未到账）与 `CERT_DEFERRED`（先交车后补证）。任一例外均需店长 + 财务双审批，同一审批实例可同时覆盖两类例外；`sal_delivery_record.delivery_approval_id` 引用该审批实例，无裸跳过开关。

### 3.5 整车进销存与跨店调拨域（`erp-vehicle`，门店级）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `veh_purchase_order`（整车采购订单表） | 可变 | `store_id`(发起门店ID，集团集采为集团总部门店ID), `purchase_scope`(采购模式：STORE-门店自采/GROUP_CENTRAL-集团集采), `target_store_id`(集团集采直发目标门店ID), `po_no`(采购单号), `supplier_id`(供应商ID，逻辑关联 `mst_supplier.id`), `total_qty`(采购总数量), `total_amount_cents`(采购总金额，分), `freight_cents`(运费，分), `status`(采购单状态：DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/PARTIAL_RECEIVED-部分收货/COMPLETED-已完成/CANCELLED-已取消), `expected_arrival_date`(预计到货日期), `remark`(备注) | `UK(tenant_id, po_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `veh_purchase_order_item`（整车采购订单明细表） | 可变 | `store_id`(门店ID), `po_id`(采购单ID), `vehicle_sku_id`(整车SKU ID，逻辑关联 `mst_vehicle_sku.id`), `exterior_color`(外观颜色), `interior_color`(内饰颜色), `qty`(采购数量), `received_qty`(已收数量), `unit_price_cents`(采购单价，分) | `IDX(tenant_id, po_id)` |
| `veh_vehicle_unit`（整车在库单元表/VIN） | 可变 | `store_id`(当前归属门店ID), `warehouse_id`(仓库ID), `location_code`(库位编码), `vin`(车架号), `engine_no`(发动机号), `certificate_no`(合格证号), `cert_status`(合格证状态：NOT_ARRIVED/IN_STORE/PLEDGED/REDEEMED/HANDED_OVER), `pledge_bank`(质押金融机构), `pledge_due_date`(质押到期日), `vehicle_sku_id`(整车SKU ID，逻辑关联 `mst_vehicle_sku.id`), `exterior_color`(外观颜色), `interior_color`(内饰颜色), `po_id`(采购单ID), `purchase_price_cents`(裸车采购价，分), `status`(车辆状态：IN_TRANSIT/IN_STOCK/TRANSFER_LOCKED/SALES_LOCKED/PDI_PASSED/DELIVERED), `damage_status`(质损状态：NONE/DAMAGED_LOCKED/REPAIRED), `pdi_status`(PDI状态：PENDING/PASSED/FAILED), `locked_biz_type`(锁车业务类型：SALES_ORDER/TRANSFER), `locked_biz_id`(锁车业务ID), `lock_expire_at`(暂锁超时时间，实收定金后清空), `inbound_photo_ids_json`(入库照片ID列表JSON), `inbound_at`(入库时间，算库龄起点), `delivered_at`(交车时间) | `UK(tenant_id, vin, delete_token)`<br/>`IDX(tenant_id, store_id, status)`<br/>`IDX(tenant_id, vehicle_sku_id, status)`（集团查库用）<br/>`IDX(status, lock_expire_at)`（超时释放扫描）<br/>`IDX(tenant_id, cert_status, pledge_due_date)`（赎证预警） |
| `veh_vehicle_txn`（整车库存流水表） | 不可变 | `store_id`(门店ID), `vehicle_unit_id`(整车在库单元ID，逻辑关联 `veh_vehicle_unit.id`), `vin`(车架号), `txn_type`(流水类型：INBOUND-入库/PDI-整备/LOCK-锁车/UNLOCK-解锁/TRANSFER_OUT-调出/TRANSFER_IN-调入/DELIVER-交车/STOCK_ADJUST-库存调整), `from_status`(变更前车辆状态), `to_status`(变更后车辆状态), `biz_type`(业务类型), `biz_id`(业务ID), `biz_no`(业务单号), `remark`(备注) | `IDX(tenant_id, vehicle_unit_id, created_at)`<br/>`IDX(tenant_id, store_id, created_at)` |
| `veh_transfer_order`（整车跨店调拨单表） | 可变 | `store_id`(发起的调出门店ID), `transfer_no`(调拨单号), `from_store_id`(调出门店ID), `to_store_id`(调入门店ID), `approval_instance_id`(调拨审批实例ID), `total_cost_cents`(调拨成本总额，分), `status`(调拨单状态：DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/SHIPPED-已发车/RECEIVED-已收车/CANCELLED-已取消), `shipped_at`/`received_at`(发车/收车时间), `created_by`(创建人用户ID), `created_at`/`updated_at`(时间) | `UK(tenant_id, transfer_no)`<br/>`IDX(tenant_id, from_store_id, status)`<br/>`IDX(tenant_id, to_store_id, status)` |
| `veh_transfer_order_item`（整车跨店调拨单明细表） | 可变 | `store_id`(调出门店ID), `transfer_order_id`(调拨单ID), `vehicle_unit_id`(整车在库单元ID), `vin`(车架号), `vehicle_sku_id`(整车SKU ID), `cost_cents`(调拨成本，分), `status`(明细状态：DRAFT/SHIPPED/RECEIVED/CANCELLED), `created_at`(创建时间) | `UK(tenant_id, vin)`<br/>`IDX(tenant_id, transfer_order_id)` |
| `veh_stocktake_order`（整车库存盲盘单表） | 可变 | `store_id`(盘点门店ID), `stocktake_no`(盲盘单号), `is_blind`(是否盲盘，默认 true), `book_count`(账面车辆数量), `counted_count`(实盘车辆数量), `gain_count`(盘盈数量), `loss_count`(盘亏数量), `status`(盘点状态：IN_PROGRESS/COMPLETED/CANCELLED), `created_by`/`completed_by`(创建/完成人), `completed_at`/`created_at`/`updated_at`(时间) | `UK(tenant_id, stocktake_no)`<br/>`IDX(tenant_id, store_id, status)` |
| `veh_stocktake_order_item`（整车库存盲盘明细表） | 可变 | `store_id`(盘点门店ID), `stocktake_id`(盲盘单ID), `vehicle_unit_id`(车辆单元ID), `vin`(车架号), `book_present`(是否账面车辆), `counted_present`(是否实盘车辆), `diff_type`(差异类型：MATCH/LOSS/GAIN), `remark`(备注), `created_at`(创建时间) | `IDX(tenant_id, stocktake_id)`<br/>`IDX(tenant_id, vin)` |

### 3.6 新车销售域（`erp-sales`，门店级）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `sal_order`（新车销售订单表） | 可变 | `store_id`(门店ID), `order_no`(订单号), `order_mode`(订单模式：SPOT-现车/PRE_ORDER-期货), `customer_id`(客户ID), `lead_id`/`source_channel_id`/`source_campaign_id`/`referrer_customer_id`(成交归因), `sales_consultant_id`(销售顾问ID), `vehicle_unit_id`(锁定/配车后的VIN车辆单元ID，期货未配车为空), `vehicle_sku_id`(整车SKU ID，期货下单必填), `vin`(车架号，期货未配车为空), `vehicle_sale_price_cents`(整车成交价，分), `paid_amount_cents`(已收金额，分), `payment_method`(FULL/FINANCE), `finance_approval_file_id`(按揭批复函文件ID), `status`(DRAFT/PENDING_APPROVAL/SIGNED/DEPOSIT_PAID/FULL_PAID/DELIVERY_APPROVED/DELIVERED/REFUNDING/CANCELLED), `created_at`/`delivered_at`(时间) | `UK(tenant_id, order_no)`<br/>`IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, vehicle_sku_id, status)`<br/>`IDX(tenant_id, customer_id)`<br/>`IDX(tenant_id, vehicle_unit_id)`<br/>`IDX(tenant_id, source_channel_id, created_at)` |
| `sal_order_item`（销售订单明细表） | 可变 | `store_id`(门店ID), `order_id`(订单ID), `item_type`(明细类型：VEHICLE/ACCESSORY/FINANCE_FEE/INSURANCE/LICENSE/OTHER), `ref_id`(引用对象ID：ACCESSORY 时为 `mst_part_sku.id`，其他类型按业务约定), `item_name`(明细名称), `qty`(数量), `sale_price_cents`(销售单价，分), `est_cost_cents`(预估成本，分), `amount_cents`(金额，分), `is_gift`(是否赠送) | `IDX(tenant_id, order_id, item_type)` |
| `sal_delivery_record`（整车交车记录表） | 可变 | `store_id`(门店ID), `order_id`(销售订单ID), `vehicle_unit_id`(整车在库单元ID), `vin`(车架号), `customer_vehicle_id`(交车自动建档生成的客户车辆档案ID), `delivery_approval_id`(放车审批实例ID，引用 SPECIAL_DELIVERY 审批实例), `pdi_checked`(PDI 检查是否完成), `certificate_handed_over`(合格证是否已移交), `invoice_handed_over`(发票是否已移交), `handover_photo_ids_json`(交车照片文件ID列表JSON), `delivered_by`(交车经办人用户ID), `delivered_at`(交车时间), `accounting_period`(财务入账账期，交车时从当前开放账期写入，格式 YYYY-MM) | `UK(tenant_id, order_id, delete_token)`<br/>`IDX(tenant_id, store_id, accounting_period)` |

### 3.7 售后维保工单与配件 FIFO 域（`erp-aftersales`，门店级）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `aft_reception`（售后接车环检表） | 可变 | `store_id`(门店ID), `reception_no`(接车环检单号), `customer_id`(客户ID), `customer_vehicle_id`(客户车辆档案ID), `vin`(车架号), `plate_no`(车牌号), `service_advisor_id`(服务顾问用户ID), `mileage_km`(进厂里程，公里), `fuel_level_pct`(进厂油量百分比), `ocr_raw_json`(行驶证/VIN OCR 原始识别结果JSON), `inspection_photo_ids_json`(环检照片文件ID列表JSON), `damage_marks_json`(车身损伤标记JSON), `customer_complaint`(客户故障/需求描述), `status`(接车单状态：DRAFT-草稿/CONVERTED-已转工单/CANCELLED-已取消) | `UK(tenant_id, reception_no, delete_token)`<br/>`IDX(tenant_id, store_id, created_at)`<br/>`IDX(tenant_id, vin)` |
| `aft_work_order`（售后维保工单表） | 可变 | `store_id`(门店ID), `wo_no`(工单号), `reception_id`(来源接车环检单ID), `orig_wo_id`(返修工单关联的原工单ID), `customer_id`(客户ID), `customer_vehicle_id`(客户车辆档案ID), `vin`(车架号), `plate_no`(车牌号), `service_advisor_id`(服务顾问用户ID), `repair_type`(维修类型：MAINTENANCE-保养/REPAIR-维修/ACCIDENT-事故/WARRANTY-索赔/PDI_INSTALL-PDI装潢/REWORK-返修), `is_waiting_parts`(是否缺件等件), `has_pending_addendum`(是否有待客户确认的增项), `claim_doc_file_id`(保险定损单/厂家索赔单文件ID), `labor_total_cents`(工时费合计，分), `part_total_cents`(配件费合计，分), `discount_cents`(优惠金额，分), `discount_approval_id`(折让审批实例ID，逻辑关联 `apr_instance.id`), `receivable_total_cents`(应收总额，分), `paid_total_cents`(已收总额，分), `status`(工单状态：RECEPTION-接车/ESTIMATED-已估价/DISPATCHED-已派工/IN_REPAIR-维修中/QC_PASSED-质检通过/SETTLED-已结算/CLOSED-已关闭/CANCELLED-已取消), `qc_by`(质检人用户ID), `qc_at`(质检时间), `settled_at`(结算完成时间), `closed_at`(工单关闭时间) | `UK(tenant_id, wo_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, customer_vehicle_id, created_at)`（跨店查维保履历）<br/>`IDX(tenant_id, orig_wo_id)` |
| `aft_work_order_labor`（工单工时明细表） | 可变 | `store_id`(门店ID), `wo_id`(工单ID), `labor_code`(工时项目编码), `labor_name`(工时项目名称), `std_hours`(标准工时数), `hour_price_cents`(工时单价，分), `discount_cents`(折扣金额，分), `amount_cents`(金额，分), `payer_type`(付费方类型：CUSTOMER-客户/INSURANCE-保险/OEM_WARRANTY-主机厂索赔/STORE_INTERNAL-店内承担), `payer_id`(付费方ID，保险公司或客户ID), `is_addendum`(是否增项), `addendum_confirmed`(增项是否已确认), `technician_id`(施工技师用户ID), `status`(工时明细状态) | `IDX(tenant_id, wo_id, payer_type)` |
| `aft_work_order_part`（工单配件明细表） | 可变 | `store_id`(门店ID), `wo_id`(工单ID), `part_sku_id`(配件SKU ID，逻辑关联 `mst_part_sku.id`), `part_code`(配件件号快照), `part_name`(配件名称快照), `req_qty`(申请数), `issued_qty`(已领数), `returned_qty`(已退数), `sale_price_cents`(销售单价，分), `fifo_cost_total_cents`(领料时按 FIFO 批次累计成本，分), `discount_cents`(折扣，分), `amount_cents`(金额，分), `payer_type`(付费方：CUSTOMER/INSURANCE/OEM_WARRANTY/STORE_INTERNAL), `payer_id`(付费方ID), `is_addendum`(是否增项), `addendum_confirmed`(增项是否已确认) | `IDX(tenant_id, wo_id, payer_type)` |
| `aft_part_purchase_order`（配件采购订单表） | 可变 | `store_id`(发起门店ID/集团总部门店ID), `purchase_scope`(采购模式：STORE-门店自采/GROUP_CENTRAL-集团集采), `target_store_id`(集团集采直发目标门店ID), `source_wo_id`(售后缺件急采关联工单ID，可选), `po_no`(采购单号), `supplier_id`(供应商ID，逻辑关联 `mst_supplier.id`), `warehouse_id`(入库仓库ID), `tax_included_total_cents`(含税总金额，分), `freight_cents`(运费，分), `status`(采购单状态：DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/PARTIAL_RECEIVED-部分收货/COMPLETED-已完成/CANCELLED-已取消), `settlement_owner`(应付归属：GROUP-集团/TARGET_STORE-目标门店), `approval_instance_id`(采购审批实例ID), `created_by`(创建人用户ID), `freight_allocated_cents`(已分摊运费，分) | `UK(tenant_id, po_no)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `aft_part_purchase_order_item`（配件采购单明细表） | 可变 | `store_id`(门店ID), `po_id`(采购单ID), `part_sku_id`(配件SKU ID，逻辑关联 `mst_part_sku.id`), `qty`(采购数量), `received_qty`(已收数量), `tax_rate`(税率，如 0.13), `tax_included_price_cents`(含税单价，分), `tax_excluded_price_cents`(不含税单价，分) | `IDX(tenant_id, po_id)` |
| `aft_part_purchase_receipt`（配件采购收货单表） | 可变 | `store_id`(收货门店ID), `po_id`(采购单ID), `receipt_no`(收货单号), `goods_tax_included_cents`(含税货款，分), `freight_allocated_cents`(本次分摊运费，分), `payable_cents`(应付金额，分), `received_by`(收货人用户ID), `received_at`(收货时间), `created_at`(创建时间) | `UK(tenant_id, receipt_no)`<br/>`IDX(tenant_id, po_id)` |
| `aft_part_purchase_receipt_item`（配件采购收货明细表） | 可变 | `store_id`(门店ID), `receipt_id`(收货单ID), `po_item_id`(采购明细ID), `part_sku_id`(配件SKU ID), `qty`(收货数量), `freight_allocated_cents`(分摊运费，分), `unit_cost_cents`(单位成本，分), `batch_id`(入库批次ID), `created_at`(创建时间) | `IDX(tenant_id, receipt_id)` |
| `aft_part_purchase_return`（配件采购退货单表） | 可变 | `store_id`(退货门店ID), `po_id`(采购单ID), `receipt_id`(来源收货单ID), `supplier_id`(供应商ID), `return_no`(退货单号), `reason`(退货原因), `total_payable_reduction_cents`(应付冲减总额，分), `created_by`(创建人ID), `created_at`(创建时间) | `UK(tenant_id, return_no)`<br/>`IDX(tenant_id, po_id)` |
| `aft_part_purchase_return_item`（配件采购退货明细表） | 可变 | `store_id`(门店ID), `return_id`(退货单ID), `receipt_item_id`(收货明细ID), `po_item_id`(采购明细ID), `batch_id`(原入库批次ID), `part_sku_id`(配件SKU ID), `qty`(退货数量), `freight_per_unit_cents`(单位分摊运费，分), `payable_reduction_cents`(应付冲减额，分), `created_at`(创建时间) | `IDX(tenant_id, return_id)` |
| `aft_part_transfer_order_item`（配件调拨明细表） | 可变 | `store_id`(发起门店ID), `transfer_order_id`(调拨单ID), `part_sku_id`(配件SKU ID), `qty`(调拨数量), `shipped_qty`(已发数量), `received_qty`(已收数量), `unit_cost_cents`(调拨单位成本，分), `total_cost_cents`(调拨总成本，分), `from_batch_id`(调出批次ID), `created_at`(创建时间) | `IDX(tenant_id, transfer_order_id)` |
| `aft_work_order_reversal`（售后工单反结算单表） | 可变 | `store_id`(门店ID), `wo_id`(工单ID), `approval_instance_id`(审批实例ID), `reason`(反结算原因), `status`(状态：PENDING-待审批/COMPLETED-已完成/REJECTED-已驳回), `original_receivable_cents`(原应收，分), `new_receivable_cents`(新应收，分), `refund_cents`(应退金额，分), `supplement_cents`(应补金额，分), `invoice_red_flush_note`(发票红冲说明), `created_at`(创建时间), `completed_at`(完成时间) | `IDX(tenant_id, wo_id, status)` |
| `aft_part_stock`（配件库存汇总表） | 可变 | `store_id`(门店ID), `warehouse_id`(仓库ID), `part_sku_id`(配件SKU ID，逻辑关联 `mst_part_sku.id`), `on_hand_qty`(在库总量), `reserved_qty`(已预占数量), `available_qty`(可用数量), `total_cost_cents`(当前 FIFO 批次总成本缓存，分), `min_safety_qty`(安全库存下限), `max_safety_qty`(安全库存上限), `last_outbound_at`(最近出库时间，呆滞件判定键), `is_frozen`(是否盘点冻结) | `UK(tenant_id, store_id, warehouse_id, part_sku_id, delete_token)`<br/>`IDX(tenant_id, part_sku_id, available_qty)`（集团查配件库存）<br/>`IDX(tenant_id, store_id, last_outbound_at)`（呆滞件扫描） |
| `aft_part_stock_batch`（配件FIFO批次表） | 可变 | `store_id`(门店ID), `warehouse_id`(仓库ID), `part_sku_id`(配件SKU ID), `batch_no`(批次号), `source_type`(来源类型：PURCHASE_IN/TRANSFER_IN/RETURN_IN/ADJUST_IN), `source_biz_id`(来源业务ID), `initial_qty`(初始数量), `remaining_qty`(剩余数量), `unit_cost_cents`(不含税入库单价含运费分摊，分), `received_at`(入库时间，FIFO 排序键) | `UK(tenant_id, store_id, batch_no, delete_token)`<br/>`IDX(tenant_id, store_id, warehouse_id, part_sku_id, remaining_qty, received_at)`（FIFO 扣减核心索引） |
| `aft_part_stock_txn`（配件库存流水表） | 不可变 | `store_id`(门店ID), `warehouse_id`(仓库ID), `part_sku_id`(配件SKU ID), `batch_id`(FIFO批次ID), `txn_type`(流水类型：PURCHASE_IN/PURCHASE_RETURN/WO_ISSUE/WO_RETURN/TRANSFER_OUT/TRANSFER_IN/STOCK_ADJUST), `direction`(出入方向：IN/OUT), `qty`(数量), `unit_cost_cents`(单位成本，分), `total_cost_cents`(总成本，分), `balance_after_qty`(变动后余额数量), `biz_type`(业务类型), `biz_id`(业务ID), `biz_no`(业务单号) | `IDX(tenant_id, store_id, part_sku_id, created_at)`<br/>`IDX(tenant_id, biz_type, biz_id)` |
| `aft_part_transfer_order`（配件调拨单表） | 可变 | `store_id`(发起/调出门店ID), `transfer_no`(调拨单号), `from_store_id`(调出门店ID), `from_warehouse_id`(调出仓库ID), `to_store_id`(调入门店ID), `to_warehouse_id`(调入仓库ID), `status`(调拨单状态：DRAFT-草稿/APPROVED-已批准/SHIPPED-已发出/RECEIVED-已收货/CANCELLED-已取消), `total_cost_cents`(调拨总成本，分；调出按 FIFO 扣减，调入按调出成本建新批次) | `UK(tenant_id, transfer_no, delete_token)` |
| `aft_part_stocktake_order`（配件盘点单表） | 可变 | `store_id`(门店ID), `stocktake_no`(盘点单号), `warehouse_id`(仓库ID), `scope_type`(盘点范围：FULL-全盘/CATEGORY-按品类/SPOT-抽盘), `is_blind`(是否盲盘，默认 true), `total_diff_cost_cents`(盘盈盘亏差异总成本，分), `approval_instance_id`(盘点差异审批实例ID), `status`(盘点单状态：IN_PROGRESS-盘点中/PENDING_APPROVAL-待审批/COMPLETED-已完成/CANCELLED-已取消), `stocktake_date`(盘点基准日期), `completed_at`(盘点完成时间), `approved_at`(盈亏审批通过时间), `cancelled_at`(取消时间) | `UK(tenant_id, stocktake_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `aft_part_stocktake_item`（配件盘点明细表） | 可变 | `store_id`(门店ID), `stocktake_id`(盘点单ID), `part_sku_id`(配件SKU ID，逻辑关联 `mst_part_sku.id`), `book_qty`(账面数量), `counted_qty`(实盘数量), `diff_qty`(差异数量), `diff_cost_cents`(FIFO 核销差异成本，分), `remark`(备注) | `UK(tenant_id, stocktake_id, part_sku_id, delete_token)` |

### 3.8 业务财务、单车毛利与支付对账域（`erp-finance`，门店级）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `fin_receivable`（应收单表） | 可变 | `store_id`(门店ID), `ar_no`(应收单号), `biz_type`(业务类型：VEHICLE_SALES-新车销售/WORK_ORDER-维保工单/TRANSFER-跨店调拨), `biz_id`(业务ID), `biz_no`(业务单号), `payer_type`(付款方类型：CUSTOMER-客户/INSURANCE-保险/OEM_WARRANTY-主机厂索赔/INTERNAL_STORE-内部门店), `payer_id`(付款方ID), `payer_name`(付款方名称), `fee_category`(费用类别：INTENT-意向金/DEPOSIT-定金/DOWN_PAYMENT-首付/LOAN_BALANCE-按揭尾款/BALANCE-尾款/AFTERSALES_SETTLE-售后结算), `receivable_cents`(应收金额，分), `received_cents`(已收金额，分), `refunded_cents`(已退金额，分), `status`(应收状态：UNPAID-未收/PARTIAL_PAID-部分收款/PAID-已结清/REFUNDED-已退款/CLOSED-已关闭), `due_date`(应收到期日期) | `UK(tenant_id, ar_no, delete_token)`<br/>`IDX(tenant_id, store_id, status, created_at)`<br/>`IDX(tenant_id, biz_type, biz_id)` |
| `fin_payable`（应付单表） | 可变 | `store_id`(应付归属门店ID), `payable_no`(应付单号), `supplier_id`(供应商ID), `biz_type`(业务类型：PART_PURCHASE_RECEIPT-配件采购收货), `biz_id`(业务ID), `original_amount_cents`(原始应付金额，分), `adjusted_amount_cents`(退货冲减后应付金额，分), `paid_amount_cents`(已付金额，分), `status`(应付状态：UNPAID-未付/PARTIAL_PAID-部分付款/PAID-已付清/CLOSED-已关闭) | `UK(tenant_id, payable_no)`<br/>`UK(tenant_id, biz_type, biz_id)`<br/>`IDX(tenant_id, store_id, status, created_at)` |
| `fin_payment_order`（支付单表） | 可变 | `store_id`(门店ID), `pay_order_no`(支付商户单号，发给支付通道), `ar_id`(关联应收单ID), `biz_type`(业务类型), `biz_id`(业务ID), `pay_channel`(支付渠道：AGG_WECHAT-微信聚合支付/AGG_ALIPAY-支付宝聚合支付/POS-刷卡/BANK_TRANSFER-银行转账/CASH-现金), `amount_cents`(支付金额，分), `status`(支付状态：INIT-初始化/PAYING-支付中/PENDING_CASHIER_CONFIRM-待出纳复核/SUCCESS-成功/REJECTED-已驳回/FAILED-失败/CLOSED-已关闭), `ext_trade_no`(第三方支付交易号), `voucher_file_id`(线下转账回单文件ID), `confirmed_by`(出纳复核人用户ID), `confirmed_at`(出纳复核时间), `paid_at`(支付完成时间), `expire_at`(支付单过期时间) | `UK(tenant_id, pay_order_no, delete_token)`<br/>`IDX(tenant_id, ext_trade_no)`<br/>`IDX(tenant_id, ar_id)`<br/>`IDX(tenant_id, store_id, status)`（出纳待复核队列） |
| `fin_payment_txn`（实收实付流水表） | 不可变 | `store_id`(门店ID), `txn_no`(资金流水号), `direction`(资金方向：IN-收款/OUT-付款或退款), `pay_channel`(支付渠道), `pay_order_id`(关联支付单ID), `refund_order_id`(关联退款单ID), `ar_id`(关联应收单ID), `ap_id`(关联应付单ID), `amount_cents`(交易金额，分), `ext_trade_no`(第三方支付交易号), `occurred_at`(资金实际发生时间，业务发生时间), `accounting_period`(财务入账账期，格式 YYYY-MM), `operator_id`(操作人用户ID) | `UK(tenant_id, txn_no)`<br/>`IDX(tenant_id, store_id, occurred_at)`<br/>`IDX(tenant_id, store_id, accounting_period)` |
| `fin_refund_order`（统一退款单表） | 可变 | `store_id`(门店ID), `refund_no`(退款单号), `biz_type`(业务类型：VEHICLE_SALES-新车退订/WORK_ORDER-售后反结算), `biz_id`(业务单据ID), `ar_id`(关联应收单ID), `orig_pay_order_id`(原支付单ID), `approval_instance_id`(退款审批实例ID), `refund_cents`(实退金额，分), `penalty_cents`(违约金，分), `reason`(退款原因), `pay_channel`(退款支付渠道), `status`(PENDING_APPROVAL/APPROVED/PROCESSING/SUCCESS/FAILED/REJECTED), `ext_refund_no`/`refunded_at`(外部退款号/完成时间), `created_by`(发起人), `accounting_period`(入账账期 YYYY-MM), `created_at`/`updated_at`(时间) | `UK(tenant_id, refund_no)`<br/>`IDX(tenant_id, orig_pay_order_id)`<br/>`IDX(tenant_id, biz_type, biz_id)`<br/>`IDX(tenant_id, store_id, accounting_period)` |
| `fin_vehicle_cost_item`（单车成本明细表） | 不可变 | `store_id`(门店ID), `vehicle_unit_id`(整车在库单元ID), `vin`(车架号), `cost_type`(成本类型：PURCHASE-采购/FREIGHT-运费/PDI_PREP-PDI整备/ACCESSORY_COST-精品成本/OEM_REBATE-主机厂返利/OTHER-其他), `direction`(成本方向：ADD-增加成本/DEDUCT-冲减成本), `amount_cents`(成本金额，分), `biz_occurred_at`(业务发生或确认时间), `accounting_period`(财务入账账期，格式 YYYY-MM), `biz_type`(业务类型), `biz_id`(业务ID), `remark`(备注) | `IDX(tenant_id, vehicle_unit_id, cost_type)`<br/>`IDX(tenant_id, vehicle_unit_id, accounting_period)`<br/>`IDX(tenant_id, store_id, accounting_period)` |
| `fin_invoice_record`（发票记录表） | 可变 | `store_id`(门店ID), `biz_type`(业务类型), `biz_id`(业务ID), `invoice_type`(发票类型), `invoice_code`(发票代码), `invoice_no`(发票号码), `buyer_name`(购方名称), `buyer_tax_no`(购方税号), `amount_cents`(不含税金额，分), `tax_cents`(税额，分), `file_id`(发票文件ID), `status`(发票状态：ISSUED-已开具/RED_DASHED-已红冲/VOIDED-已作废/REGISTERED-进项已登记), `issued_at`(开票时间), `accounting_period`(原票入账账期), `invoice_direction`(OUTPUT-销项/INPUT-进项), `original_invoice_id`(重开原票ID), `provider`(税控服务商), `external_invoice_no`(外部税控发票号), `archive_ref`(票面归档引用), `red_flush_reason`(红冲原因), `action_reason`(作废/重开原因), `action_period`(动作账期), `external_action_no`(外部红字/作废凭证号) | `IDX(tenant_id, store_id, biz_type, biz_id)`<br/>`IDX(tenant_id, invoice_no)`<br/>`UK(tenant_id, external_invoice_no)`<br/>`IDX(tenant_id, biz_type, biz_id, status)`<br/>`IDX(tenant_id, original_invoice_id)` |
| `fin_reconciliation_batch`（日终对账批次表） | 可变 | `store_id`(门店ID), `batch_no`(批次号), `pay_channel`(支付渠道), `bill_date`(对账账单日期), `channel_count`/`channel_amount_cents`(通道笔数/金额), `local_count`/`local_amount_cents`(本地笔数/金额), `diff_count`(差异笔数), `status`(MATCHED/HAS_DIFF/RESOLVED), `created_by`/`created_at`/`updated_at`(创建人与时间) | `UK(tenant_id, batch_no)`<br/>`UK(tenant_id, store_id, pay_channel, bill_date)`<br/>`IDX(tenant_id, store_id, bill_date, status)` |
| `fin_reconciliation_diff`（日终对账差异明细表） | 可变 | `store_id`(门店ID), `batch_id`(对账批次ID), `diff_type`(CHANNEL_ONLY/LOCAL_ONLY/AMOUNT_MISMATCH), `pay_order_no`(支付商户单号), `ext_trade_no`(第三方交易号), `channel_amount_cents`/`local_amount_cents`(通道/本地金额), `handle_status`(OPEN/RESOLVED/CLOSED), `handle_action`(SUPPLEMENT/ADJUST/RESOLVE/CLOSE), `handle_remark`/`handled_by`/`handled_at`(处理信息), `created_at`(创建时间) | `IDX(tenant_id, batch_id, handle_status)`<br/>`IDX(tenant_id, store_id, handle_status)` |
| `fin_accounting_period`（会计期间表） | 可变 | `store_id`(门店ID), `period_month`(会计月份，如 `2026-12`), `status`(期间状态：OPEN-开放/CLOSED-已关账/REOPENED-已反关账), `closed_by`(关账人用户ID), `closed_at`(关账时间), `reopen_approval_id`(反关账审批实例ID), `reopen_reason`(反关账原因) | `UK(tenant_id, store_id, period_month, delete_token)` |

> 会计期间守卫：`erp-infra` 定义 `@PeriodGuard` 注解、AOP 拦截器与 `PeriodPolicy` SPI，`erp-finance` 基于 `fin_accounting_period` 实现账期查询及 `REOPENED` 审批校验。当前自然月首次写入可幂等懒创建 `OPEN` 账期；历史/未来账期缺失、`CLOSED` 账期或查不到策略时 fail-closed。反关账审批按“门店 + 账期”授权，不细化到具体单据；`REOPENED` 期间每笔写入仍写 `sys_audit_log`，调整完成后由财务重新关账，不自动关账。

### 3.9 外部集成与基础设施底座域（`erp-integration` & `erp-infra`）

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `ext_tenant_config`（租户集成配置表） | 可变 | `store_id`(门店ID，0 表示租户级通用配置), `provider_type`(集成提供方类型：WECOM-企业微信/DINGTALK-钉钉/ESIGN-电子签章/PAYMENT-支付/OCR-识别/OSS-对象存储), `provider_code`(提供方编码), `config_cipher`(AES-GCM 加密配置JSON，存 AppSecret/商户私钥等敏感信息), `public_config_json`(非敏感配置JSON，如 CorpId/AppId), `status`(配置状态：ACTIVE-启用/INACTIVE-停用) | `UK(tenant_id, store_id, provider_type, provider_code, delete_token)` |
| `ext_callback_log`（外部回调幂等日志表） | 不可变 | `provider`(回调提供方), `event_type`(回调事件类型), `external_event_id`(外部事件ID，用于幂等防重), `biz_no`(关联业务单号), `signature_verified`(回调验签是否通过), `raw_body_hash`(原始回调报文哈希), `process_status`(处理状态：RECEIVED-已接收/PROCESSED-已处理/IGNORED-已忽略/FAILED-处理失败), `error_msg`(失败原因) | `UK(provider, external_event_id)`（全局回调幂等防重）<br/>`IDX(tenant_id, biz_no)` |
| `ext_esign_contract`（电子签章合同表） | 可变 | `store_id`(门店ID), `contract_no`(合同编号), `contract_type`(合同类型：MAIN-主合同/SUPPLEMENT-补充协议), `biz_type`(业务类型：VEHICLE_SALES-新车销售/AFTERSALES_AUTH-售后维保委托书), `biz_id`(业务ID), `provider`(电子签章服务商，如 ESIGN_VENDOR), `ext_flow_id`(外部签章流程ID), `sign_status`(签署状态：DRAFT-草稿/SENT-已发送/SIGNED-已签署/REJECTED-已拒签/EXPIRED-已过期/VOIDED-已作废), `signed_file_id`(签署完成文件ID，逻辑引用 `mst_file_object.id`，不建物理外键), `sent_at`(发起签署时间), `signed_at`(签署完成时间), `expires_at`(签署截止时间), `voided_at`(作废时间) | `UK(tenant_id, contract_no, delete_token)`<br/>`IDX(tenant_id, biz_type, biz_id)`<br/>`IDX(tenant_id, ext_flow_id)`<br/>`IDX(tenant_id, store_id, signed_at)` |
| `sys_outbox_event`（事务消息发件箱表） | 可变(仅状态) | `store_id`(门店ID), `event_type`(领域事件类型), `biz_key`(业务幂等键), `payload_json`(事件载荷JSON), `status`(发送状态：PENDING-待发送/PROCESSING-发送中/SENT-已发送/DEAD_LETTER-死信), `retry_count`(已重试次数), `max_retries`(最大重试次数), `next_retry_at`(下次重试时间), `last_error`(最近一次失败原因), `created_at`(创建时间), `updated_at`(更新时间) | `IDX(status, next_retry_at)`（调度器轮询索引）<br/>`IDX(tenant_id, biz_key)` |
| `sys_audit_log`（全链路审计日志表） | 不可变(按月分区) | `store_id`(门店ID), `category`(审计分类：WRITE-写操作/SENSITIVE_READ-敏感读/AUTH-认证/APPROVAL-审批), `risk_level`(风险级别：HIGH-高/NORMAL-普通/SENSITIVE_READ-敏感读), `operator_id`(操作人用户ID), `operator_name`(操作人姓名), `operator_role_snapshot`(操作时角色快照), `client_type`(客户端类型：PC-管理后台/MINI_APP-小程序/H5-移动端网页/SYSTEM-系统任务), `client_ip`(客户端IP), `user_agent`(客户端User-Agent), `trace_id`(链路追踪ID), `action`(操作动作编码，如 `SALES_ORDER_UPDATE_PRICE`), `target_type`(审计对象类型), `target_id`(审计对象ID), `biz_no`(关联业务单号), `vin`(车架号，可选，支持整车全生命周期追溯), `summary`(可读操作摘要), `changed_fields_json`(字段变更前后Diff JSON), `before_json`(变更前脱敏快照JSON), `after_json`(变更后脱敏快照JSON), `result`(执行结果：SUCCESS-成功/FAIL-失败), `fail_reason`(失败原因), `duration_ms`(操作耗时，毫秒), `actor_type`(操作主体类型：HUMAN-人工/AGENT-代理), `delegated_by_user_id`(委托人工号，Agent 代理操作时记录) | 按 `created_at` 按月 RANGE 分区（复合主键 `(id, created_at)`）<br/>`IDX(tenant_id, target_type, target_id, created_at)`（单据时间轴）<br/>`IDX(tenant_id, vin, created_at)`（VIN 全生命周期追溯）<br/>`IDX(tenant_id, store_id, operator_id, created_at)`<br/>`IDX(tenant_id, category, result, created_at)`（风控筛选）<br/>详见 [ADR-004](004-audit-trail-and-traceability.md) |

> `ext_esign_contract` 归属 `erp-integration`，统一承载新车销售合同与售后维保委托书；销售与售后各自保留业务状态机，通过 Facade / 领域事件联动。`erp-integration` 单向依赖 `erp-master`，仅通过 `FileObjectFacade` 登记/读取签章 PDF 到 `mst_file_object`；`signed_file_id` 仅作逻辑引用，不建物理外键。当前基线统一使用 `ext_esign_contract`，不使用设计中的 `sal_contract`。

### 3.10 用户运营与客户生命周期域（`erp-crm`，租户级配置 + 门店级跟进任务）

详见 [ADR-005](005-crm-acquisition-and-lifecycle-care.md)。

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `crm_channel`（获客渠道表） | 可变(租户级) | `parent_id`(上级渠道ID，0 为一级渠道), `channel_level`(渠道层级：1-一级渠道/2-二级渠道), `channel_code`(渠道编码), `channel_name`(渠道名称，如懂车帝/抖音/自然进店/老客转介绍), `channel_type`(渠道类型：ONLINE_MEDIA-线上垂媒/SHORT_VIDEO-短视频/WALK_IN-自然进店/REFERRAL-老客转介绍/OFFLINE_EVENT-线下活动/OEM_ASSIGN-厂家下发), `status`(状态：ACTIVE-启用/INACTIVE-停用), `created_at`(创建时间) | `UK(tenant_id, channel_code)` |
| `crm_campaign`（市场活动表） | 可变(租户/门店) | `store_id`(门店ID，0 表示全集团活动), `campaign_code`(活动编码), `campaign_name`(活动名称), `channel_id`(关联渠道ID), `start_at`(活动开始时间), `end_at`(活动结束时间), `budget_cents`(活动预算，分), `actual_cost_cents`(实际花费，分), `status`(活动状态：ACTIVE-启用/INACTIVE-停用), `created_at`(创建时间) | `UK(tenant_id, campaign_code)`<br/>`IDX(tenant_id, channel_id, start_at)` |
| `crm_lead`（销售线索表） | 可变(门店级) | `store_id`(归属门店ID), `lead_no`(线索编号), `customer_id`(关联客户ID，可空), `customer_name`(客户姓名), `mobile`(客户手机号), `channel_id`(首次获客渠道ID), `campaign_id`(首次获客活动ID), `referrer_customer_id`(转介绍客户ID), `intention_vehicle_sku_id`(意向整车SKU ID，逻辑关联 `mst_vehicle_sku.id`), `intention_level`(意向级别：H/A/B/C/O/F), `owner_user_id`(跟进顾问用户ID), `status`(线索状态：NEW-新建/FOLLOWING-跟进中/TEST_DRIVEN-已试驾/ORDERED-已成交/LOST-已战败), `is_group_duplicate`(集团撞单标记), `next_follow_at`(下次跟进时间), `converted_order_id`(转成交的销售订单ID), `lost_reason`(战败原因), `created_at`(创建时间), `updated_at`(更新时间) | `UK(tenant_id, lead_no)`<br/>`IDX(tenant_id, store_id, status, next_follow_at)`<br/>`IDX(tenant_id, mobile)`（撞单检索）<br/>`IDX(tenant_id, channel_id, created_at)` |
| `crm_lead_follow_up`（线索跟进记录表） | 不可变(门店级) | `store_id`(门店ID), `lead_id`(线索ID), `operator_id`(跟进人用户ID), `follow_type`(跟进方式：PHONE-电话/WECOM-企业微信/VISIT-到店/TEST_DRIVE-试驾), `content`(跟进内容), `next_follow_at`(下次跟进时间), `created_at`(创建时间) | `IDX(tenant_id, lead_id, created_at)` |
| `crm_care_rule`（关怀规则表） | 可变(租户/门店级) | `store_id`(适用门店ID，0 表示租户级默认), `brand_id`(适用品牌ID，逻辑关联 `mst_brand.id`；NULL 表示通用规则), `fuel_type`(动力类型：ICE/EV/PHEV/ALL), `care_type`(关怀类型：FIRST_MAINTENANCE/REGULAR_MAINTENANCE/INSURANCE_RENEWAL/ANNUAL_INSPECTION/DELIVERY_FOLLOW_UP/SERVICE_FOLLOW_UP/BIRTHDAY_CARE/ANNIVERSARY_CARE/CHURN_WINBACK), `trigger_months`(触发月数), `trigger_km`(触发里程), `advance_days`(提前天数), `auto_touch_channels_json`(自动触达渠道JSON：SMS/WECOM), `msg_template_code`(消息模板编码), `freq_limit_days`(频控天数), `status`(状态：ACTIVE/INACTIVE), `created_at`(创建时间), `updated_at`(更新时间) | `IDX(tenant_id, store_id, care_type, status)` |
| `crm_care_task`（关怀任务表） | 可变(门店级) | `store_id`(归属门店ID，取最近服务门店或购车门店), `task_no`(关怀任务编号), `rule_id`(关怀规则ID), `care_type`(关怀类型), `cycle_key`(周期防重键), `customer_id`(客户ID), `customer_vehicle_id`(客户车辆档案ID), `vin`(车架号), `due_date`(任务到期日期), `assignee_user_id`(跟进负责人用户ID), `status`(任务状态：PENDING-待联系/CONTACTED-已联系/APPOINTED-已预约/COMPLETED-已完成/CLOSED-已关闭/SKIPPED-已跳过), `follow_result`(跟进结果), `appointment_id`(生成的维保预约单ID), `completed_at`(任务完成时间), `created_at`(创建时间), `updated_at`(更新时间) | `UK(tenant_id, customer_vehicle_id, care_type, cycle_key)`（集团级周期防重）<br/>`IDX(tenant_id, store_id, status, due_date)`<br/>`IDX(tenant_id, assignee_user_id, status)` |
| `crm_touch_log`（客户触达记录表） | 不可变(门店级) | `store_id`(门店ID), `care_task_id`(关联关怀任务ID), `customer_id`(客户ID), `customer_vehicle_id`(客户车辆档案ID), `channel`(触达渠道：SMS-短信/WECOM_EXTERNAL-企业微信外部联系人/WECHAT_TEMPLATE-微信模板消息), `template_code`(消息模板编码), `content_summary`(发送内容摘要), `send_status`(发送状态：QUEUED-排队中/SENT-已发送/DELIVERED-已送达/FAILED-发送失败/BLOCKED_DND-命中免打扰拦截/BLOCKED_FREQ-命中频控拦截), `ext_msg_id`(第三方消息ID), `fail_reason`(失败原因), `sent_at`(发送时间), `created_at`(创建时间) | `IDX(tenant_id, customer_id, sent_at)`（频控校验核心索引）<br/>`IDX(tenant_id, care_task_id)` |
| `crm_service_appointment`（维保预约表） | 可变(门店级) | `store_id`(门店ID), `appt_no`(预约单号), `care_task_id`(来源关怀任务ID), `customer_id`(客户ID), `customer_vehicle_id`(客户车辆档案ID), `vin`(车架号), `plate_no`(车牌号), `service_advisor_id`(服务顾问用户ID), `appointed_at`(预约到店时间), `service_type`(预约服务类型：MAINTENANCE-保养/REPAIR-维修/INSURANCE-保险), `remark`(备注), `status`(预约状态：CONFIRMED-已确认/ARRIVED-已到店/CANCELLED-已取消/NO_SHOW-未到店), `reception_id`(到店后转接车环检单ID), `arrived_at`(实际到店核销时间), `cancelled_at`(取消时间), `created_at`(创建时间), `updated_at`(更新时间) | `UK(tenant_id, appt_no)`<br/>`IDX(tenant_id, store_id, appointed_at, status)` |
| `crm_processed_event`（CRM 已处理事件表） | 不可变(租户共享) | `store_id`(门店ID), `event_type`(领域事件类型), `biz_key`(业务幂等键), `processed_at`(处理完成时间) | `UK(tenant_id, biz_key)` |

### 3.11 数据分析域（`erp-analytics`，门店级轻汇总表）

详见 [ADR-008](008-data-analytics-and-read-model.md) 与 [data-analytics.md](../product-specs/data-analytics.md)。5 张 `ana_*` 表均为门店级（`tenant_id + store_id`）轻汇总表，登记为 `STORE_SINGLE`，由 `erp-analytics` 定时任务与事件增量幂等重算写入；其他模块和 `erp-analytics` 查询侧只能只读消费。

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `ana_daily_sales_summary`（每日销售经营汇总表） | 可变(门店级) | `stat_date`(统计日期), `brand_id`(品牌ID，0 表示未分品牌), `spu_id`(整车SPU ID，0 表示未分车系), `new_order_count`(当日新增订单台数), `new_order_amount_cents`(当日新增订单金额，分), `signed_contract_count`(当日电子签约合同数), `delivery_count`(当日交车台数), `delivery_revenue_cents`(当日交车成交总额，分), `vehicle_revenue_cents`(当日整车收入，分), `derivative_revenue_cents`(当日衍生品收入，分), `finance_count`(当日按揭交车台数), `delivery_cycle_days_sum`(交车周期合计天数), `delivery_cycle_count`(交车周期统计台数), `refund_order_count`(当日退订订单数) | `UK(tenant_id, store_id, stat_date, brand_id, spu_id)`<br/>`IDX(tenant_id, store_id, stat_date)` |
| `ana_daily_inventory_snapshot`（每日整车库存快照表） | 可变(门店级) | `snapshot_date`(快照日期), `brand_id`(品牌ID，0 表示未分品牌), `spu_id`(整车SPU ID，0 表示未分车系), `in_transit_count`(在途台数), `in_stock_count`(可售现车台数), `sales_locked_count`(销售锁定台数), `transfer_locked_count`(调拨锁定台数), `pdi_passed_count`(待交车台数), `damaged_locked_count`(质损隔离台数), `age_0_30_count`(库龄0-30天台数), `age_31_60_count`(库龄31-60天台数), `age_61_90_count`(库龄61-90天台数), `age_90_plus_count`(库龄90天以上台数), `cert_pledged_count`(合格证质押台数), `stock_purchase_cost_cents`(在库采购成本占用总额，分) | `UK(tenant_id, store_id, snapshot_date, brand_id, spu_id)`<br/>`IDX(tenant_id, store_id, snapshot_date)` |
| `ana_monthly_finance_summary`（月度业务财务汇总表） | 可变(门店级) | `accounting_period`(会计账期 YYYY-MM), `brand_id`(品牌ID，0 表示未分品牌), `is_internal_transfer`(是否内部调拨往来), `delivery_count`(交车台数), `delivery_revenue_cents`(交车收入，分), `snapshot_cost_cents`(快照成本，分), `snapshot_gross_margin_cents`(交车账期快照毛利，分，历史关账后不改写), `dynamic_cost_cents`(动态累计成本，分), `dynamic_gross_margin_cents`(动态累计毛利，分), `rebate_deduction_cents`(主机厂返利冲减额，分), `negative_margin_count`(负毛利台数), `internal_transfer_count`(内部调拨往来笔数), `internal_transfer_amount_cents`(内部调拨往来金额，分), `received_cents`(实收总额，分), `paid_cents`(实付总额，分), `refund_cents`(退款总额，分), `penalty_retained_cents`(违约金留存，分), `invoice_count`(开票台数), `invoice_amount_cents`(开票金额，分) | `UK(tenant_id, store_id, accounting_period, brand_id, is_internal_transfer)`<br/>`IDX(tenant_id, store_id, accounting_period)` |

### 3.12 ERP 帮助助手域（`erp-assistant`，租户级本人隔离）

详见 [ADR-011](011-ai-help-assistant-and-knowledge-bundle.md) 与 [ai-help-assistant.md](../product-specs/ai-help-assistant.md)。2 张 `ai_*` 表登记为 `TENANT_SHARED`，但业务查询强制按 `(tenant_id, user_id)` 本人隔离，任何角色不可查看或删除他人对话。

| 表名（中文表备注） | 类型 | 核心字段（中文列注释） | 关键索引与约束 |
| --- | --- | --- | --- |
| `ai_assistant_session`（ERP帮助助手问答会话表） | 可变(租户级，本人隔离) | `tenant_id`(租户ID), `user_id`(所属用户ID), `title`(会话标题), `last_page_path`(最近提问页面路径), `message_count`(消息条数), `deleted`(是否逻辑删除) | `IDX(tenant_id, user_id, deleted, updated_at)` |
| `ai_assistant_message`（ERP帮助助手问答消息表） | 可变(租户级，本人隔离) | `tenant_id`(租户ID), `session_id`(会话ID，逻辑关联会话表), `user_id`(所属用户ID), `role`(消息角色 USER/ASSISTANT), `content`(消息内容), `page_path`(提问页面路径), `references_json`(参考章节JSON), `routes_json`(授权站内路由JSON), `model`(模型名称), `prompt_tokens`/`completion_tokens`(Token 数), `latency_ms`(响应耗时毫秒), `fallback_mode`(回答模式 LLM/OFFLINE_SEARCH/LLM_ERROR), `feedback`(点赞/点踩), `feedback_reason`(反馈原因) | `IDX(tenant_id, session_id, user_id, created_at)`<br/>`IDX(tenant_id, user_id, created_at)` |

---

## 4. 关键事务与复杂逻辑落库约定

### 4.1 配件批次 FIFO 扣减与退料回冲
1. **领料出库（`WO_ISSUE`）**：
   - 先获取 Redis 分布式锁 `lock:part:{tenant_id}:{store_id}:{warehouse_id}:{part_sku_id}`。
   - 在 `@Transactional` 内：先校验 `aft_part_stock.available_qty >= req_qty`；再按 `SELECT ... FROM aft_part_stock_batch WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ? AND remaining_qty > 0 ORDER BY received_at ASC, id ASC FOR UPDATE` 顺序扣减各批次 `remaining_qty`。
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

### 4.3 整车锁车、交车守卫与自动转档
- **锁车**：Redis 锁 `lock:vin:{tenant_id}:{vin}` + 条件更新 `UPDATE veh_vehicle_unit SET status='SALES_LOCKED', locked_biz_type='SALES_ORDER', locked_biz_id=?, version=version+1 WHERE tenant_id=? AND id=? AND status='IN_STOCK' AND version=?`，防同一台车被两个销售顾问同时锁单。
- **交车放行守卫（`DeliverVehicle`）**：`DeliverVehicle` 是唯一服务端前置守卫，执行交车前必须同时满足：
  1. 已绑定 VIN 且 `veh_vehicle_unit.pdi_status = PASSED`；
  2. 主合同及最新补充协议均为 `SIGNED`（`ext_esign_contract`，由 `erp-integration` 提供状态查询/领域事件）；
  3. 全款：订单下全部 `fin_receivable` 为 `PAID`；按揭：客户首付及杂费为 `PAID` + 已上传银行/厂家金融批复函 + 特批放车，贷款尾款保持 `UNPAID` 应收挂账；
  4. 合格证 `veh_vehicle_unit.cert_status IN (IN_STORE, REDEEMED)`，否则仅允许“店长 + 财务”特批“先交车后补证”。
- **统一特批实例**：按揭尾款例外（`FINANCE_BALANCE`）与合格证延期例外（`CERT_DEFERRED`）均走 `apr_rule.biz_type = SPECIAL_DELIVERY`，`apr_instance.summary_json.exception_types` 记录例外类型；两类例外均可由同一审批实例覆盖，须店长 + 财务双审批，`sal_delivery_record.delivery_approval_id` 引用该实例，无裸跳过开关。
- **先交车后补证**：交车时保持真实 `veh_vehicle_unit.cert_status`（`PLEDGED` / `NOT_ARRIVED`），`sal_delivery_record.certificate_handed_over = false`；后续完成补证/赎证后先将 `cert_status` 更新为 `REDEEMED`，实际移交合格证后更新为 `HANDED_OVER` 并回填 `certificate_handed_over = true`；全程写 `sys_audit_log`，不新增字段。
- **交车自动建档与账期写入**：`sal_delivery_record` 提交时在同一事务内：① 写入 `accounting_period = 当前开放账期`（`delivered_at` 保留实际交车时间）；② 更新 `veh_vehicle_unit.status = 'DELIVERED'` 并写 `veh_vehicle_txn`；③ 按 `vin` 在 `mst_customer_vehicle` 中插入或更新（`source_type = 'SELF_SOLD'`）并绑定车主与 `sold_order_id`，此后集团内任意 4S 店售后均可直接查到该车档案。

### 4.4 单车综合毛利双口径核算公式
单车综合毛利由实时账本汇总计算（不靠人工填报），不新增快照表；报表同时提供两个口径：
- **交车账期快照毛利** = 交车收入 − `accounting_period <= 交车账期` 的已入账成本（`fin_vehicle_cost_item` 中 `ADD` 项减去 `DEDUCT` 项）。
- **动态累计毛利** = 当前收入 − 全部已入账成本（含跨季主机厂返利）。

其中：
- **单车收入** = `sal_order_item` 中该订单所有非赠品项 `amount_cents` 之和（裸车 + 精品 + 金融服务费 + 保险佣金/代办 + 上牌费）；交车后不直接修改原订单收入明细，后续调整通过新账期的红字/退款/补充单据体现。
- **单车成本** = `fin_vehicle_cost_item` 中该 `vehicle_unit_id` 所有 `ADD` 项（裸车采购价 + 运费 + PDI/整备 + 精品领料 FIFO 成本）减去 `DEDUCT` 项（主机厂返利冲减）。
- **跨期时间字段**：`fin_vehicle_cost_item` 同时记录 `biz_occurred_at`（业务发生/确认时间）与 `accounting_period`（财务入账账期，`YYYY-MM`），`created_at` 仅作为落库时间；主机厂返利与晚到成本的 `biz_occurred_at` 取实际确认/发生时间，`accounting_period` 取入账月，不追溯原销售月。`fin_payment_txn`、`fin_refund_order`、`fin_invoice_record`、`sal_delivery_record` 同步增加 `accounting_period`；应收/应付表仍以单据生命周期为准，不绑定单一账期。

### 4.5 跨店数据权限与写边界（O-2）
- **语义统一**：`store_id` 统一表示“发起/核算门店”，不重命名，也不新增通用关系表。
- **声明式元数据**：`DataPermissionInterceptor` 按表元数据生成过滤条件：
  - 整车/配件调拨单按 `from_store_id`、`to_store_id` 放行；
  - 整车/配件采购单按 `store_id`、`target_store_id` 放行；
  - 明细表通过父单据 `EXISTS` 继承可见性：`veh_purchase_order_item.po_id` → `veh_purchase_order`、`aft_part_purchase_order_item.po_id` → `aft_part_purchase_order`、`veh_transfer_order_item.transfer_order_id` → `veh_transfer_order`；配件调拨单当前无独立明细表，后续若拆分明细按同一规则继承，不改变现有明细表结构；
  - 其余单店单据按 `store_id` 过滤；跨店查库走显式只读 Query Facade。
- **白名单与 fail-closed**：集团共享表使用显式白名单；所有业务表必须在应用启动与自动化测试中校验已分类，未分类表默认拒绝访问。CRM 新增表的分类：`crm_channel`、`crm_processed_event` 为 `TENANT_SHARED`；`crm_campaign`、`crm_care_rule` 为 `STORE_COLLABORATIVE`（`store_id = 0` 表示集团/租户默认，全部门店可见；非 0 仅归属门店可见）；`crm_lead`、`crm_lead_follow_up`、`crm_care_task`、`crm_touch_log`、`crm_service_appointment` 为 `STORE_SINGLE`；`sys_outbox_event` 为 `TENANT_SHARED`。
- **可见与可写分离**：数据权限只决定“可见”；写动作由业务状态机前置条件 + 角色权限约束到具体一侧：调出库管只能发货、调入库管只能收货；采购由发起方审批/取消、目标门店确认收货。

### 4.6 会计期间全局守卫（O-5）
- `erp-infra` 提供 `@PeriodGuard` 注解、AOP 拦截器与 `PeriodPolicy` SPI；`erp-finance` 基于 `fin_accounting_period` 实现账期查询与 `REOPENED` 审批校验。Phase 2 起 `erp-vehicle` 通过 `erp-finance` 暴露的 `ReceivableFacade`/`PayableFacade` 生成跨店内部往来，不直写 `fin_*` 表。
- 受保护写 Action 显式传入 `storeId + accountingPeriod`（`YYYY-MM`）；支持一次传入多组 `(storeId, accountingPeriod)`，跨店动作逐店校验，任一门店账期不是 `OPEN` 或已审批 `REOPENED`，整笔事务回滚。拆分动作（如调出确认、调入确认）各自守卫本店账期。
- 当前自然月首次写入可幂等懒创建 `OPEN` 账期；历史/未来账期缺失、`CLOSED` 账期及查不到策略时 fail-closed。
- 反关账审批按“门店 + 账期”授权，不细化到具体单据；`REOPENED` 期间每笔写入仍写 `sys_audit_log`；调整完成后由财务重新关账，不自动关账。

---

## 5. 后续落地与验证方式

1. **Flyway 初始化基线与迁移基线分界原则**：
   - **首次生产发布前可将迁移压平回单一 `V1` 基线；一旦发布生产环境，严禁修改既有 `V1` 及任何已发布迁移脚本，所有变更必须通过追加 `V2+` 增量迁移完成**。压平只允许发生在未发布阶段，且必须验证压平前后全库表/列/索引结构 100% 等价、demo 种子数据逐行一致。
   - 当前尚无已部署的 MySQL 存量库，最终模型已压平为单一初始化脚本：生产基线为 `backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql`（96 张业务表 + 第三方框架表 `shedlock`，共 97 张表按业务域分节，一步到位 `CREATE TABLE` + `CREATE [UNIQUE] INDEX`，0 条 `ALTER TABLE`、0 条物理外键、0 条 `AUTO_INCREMENT`，96 张业务表均含 `created_at`/`updated_at`、可空 `extra_json` 及中文表/列注释，`shedlock` 在 Schema 门禁中显式豁免）；demo/local-docker 使用由公共基线与 `db/seed/demo/demo_seed.sql` 生成的单文件 `db/init/demo/V1__demo_init.sql`（`make generate-db-init`），生产 Profile 不加载 demo 初始化。
   - 此前 V2~V20 的售后、租户品牌、平台运营、审批引擎、配件运营/采购/应付/发票、CRM、Phase 1B 安全基线、Phase 2 核心闭环与审计时间戳统一迁移已全部压平并入 `V1`，`db/migration/common/` 与 `db/migration/demo/` 当前仅保留 `.gitkeep`。首次生产发布后的结构变更从 `V2` 起放入 `db/migration/common/` 与 `db/migration/mysql/`，绝不再修改已发布的 `V1`。
2. **ADR-007 决策落地（当前基线）**：不保留 V1→V2 升级链，直接固化 O-1 ~ O-6 的最终结构：
   - 目录与品牌：建立 `mst_brand` → `mst_vehicle_spu` → `mst_vehicle_sku` 与 `mst_part_spu` → `mst_part_sku` 单树，并保留 `sys_store_brand` 门店授权关系；旧 `mst_vehicle_model` / `model_id` 不再存在；
   - 电子合同：`ext_esign_contract` 取代设计中的 `sal_contract`，`signed_file_id` 逻辑引用 `mst_file_object.id`，不建物理外键；
   - 跨期字段与索引：`sal_delivery_record`、`fin_payment_txn`、`fin_refund_order`、`fin_invoice_record` 包含 `accounting_period`；`fin_vehicle_cost_item` 包含 `biz_occurred_at`、`accounting_period` 及账期查询索引；
   - 中文注释：当前 96 张业务表及所有字段均带中文表备注与列注释（第三方框架表 `shedlock` 亦带完整中文表/列注释），由自动化测试校验无缺失；
   - 分析轻汇总表：`ana_daily_sales_summary`、`ana_daily_inventory_snapshot`、`ana_monthly_finance_summary`、`ana_daily_aftersales_summary`（按门店/统计日/维修类型汇总进厂台次、净产值、工时/配件收入、FIFO 成本、直接毛利、返修、反结算与配件出库成本）与 `ana_daily_crm_funnel_summary`（按门店/统计日/二级渠道/活动汇总线索漏斗、投放花费、归因成交收入与交车快照毛利、关怀任务履约与预约到店）均为 `STORE_SINGLE`，仅 `erp-analytics` 读写；
   - 历史兼容：当前无 MySQL 存量数据，已压平为单一 `V1` 基线，不提供任何历史版本升级链或数据回填；本地 Demo 通过 `make demo-reset` 重置 Docker MySQL `erp_demo` 与 Redis DB 0 后重新初始化（ADR-018 已移除 H2）。
3. **生成物校验**：通过 `make generate-db-schema` 从 `db/init/common` 的实际初始化结果生成 [docs/generated/db-schema.md](../generated/db-schema.md)；同一基线已在 MySQL 8.0.46 空库执行并确认无漂移（见 [QUALITY_SCORE.md](../QUALITY_SCORE.md)）。
4. **关键测试覆盖**：
   - 多租户隔离测试：租户 A 与租户 B 交叉查询、原生 SQL 扫描。
   - 逻辑删除唯一键测试：删除同 VIN / 同手机号记录后重新创建成功，再次删除仍不冲突。
   - 并发测试：同 VIN 并发锁车仅 1 次成功；多批次配件并发领料 FIFO 扣减精确无负库存；同支付单号并发 5 次回调仅入账 1 次。
   - 目录与品牌测试：`spu_code` / `sku_code` 租户内唯一；有引用的 SKU/SPU 禁止改挂；门店未授权品牌在采购、销售、调拨调入、售后领料时被拦截；MySQL 8.0 初始化后表级/列级中文 `COMMENT` 可从 `INFORMATION_SCHEMA` 读取。
   - 数据权限测试：调拨单/集采采购单对协作双方门店可见，明细表通过父单据 `EXISTS` 继承可见性，第三家门店不可见；未分类表 fail-closed；写入按角色与状态机限定到具体一侧（调出/调入、采购发起方/目标门店）。
   - 交车守卫与特批测试：覆盖 VIN/PDI、合同及补充协议、全款/按揭资金条件、合格证状态四项守卫；验证 `SPECIAL_DELIVERY` 的 `FINANCE_BALANCE` / `CERT_DEFERRED` 双审批与合并审批实例；验证先交车后补证真实状态保留及 `REDEEMED → HANDED_OVER` 回填审计。
   - 账期与毛利测试：验证 `@PeriodGuard` 对缺失、`CLOSED`、策略缺失 fail-closed，当前自然月懒创建 `OPEN`，跨店多组账期任一不满足整笔回滚，`REOPENED` 按门店 + 账期授权并逐笔审计、调整后手动复关；验证跨期返利不追溯原销售月、交车账期快照与动态累计双口径及原订单收入不可直接修改。
