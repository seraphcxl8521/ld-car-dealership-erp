# Database Schema

> 生成物：由 `db/init/common` 的实际初始化结果自动生成，禁止手工修改。

## 生成信息

- 生成时间：2026-12-19 12:23:40 +08:00
- 数据库：H2 2.3.232 (2024-08-11)（`MODE=MySQL;DATABASE_TO_LOWER=TRUE`；同一基线已在 MySQL 8.0.46 空库验证）
- 初始化来源：`backend/erp-bootstrap/src/main/resources/db/init/common/`（生产基线，不加载 `db/init/demo` 演示数据）
- 生成命令：`make generate-db-schema`（`scripts/generate-db-schema.sh`）
- 来源提交：`unknown`（工作区 unknown）
- 业务表数量：35
- 物理外键：0（按 ADR-003 约定不使用物理外键）

## 迁移记录

| 版本 | 描述 | 脚本 | 校验和 |
| --- | --- | --- | --- |
| `1` | init schema | `V1__init_schema.sql` | -1473844171 |

## 表概览

| 表名 | 中文表备注 | 字段数 | 索引数 |
| --- | --- | ---: | ---: |
| `plt_tenant` | 租户主表 | 5 | 2 |
| `sys_audit_log` | 全链路审计日志表 | 17 | 2 |
| `sys_permission` | 权限项表 | 4 | 2 |
| `sys_role` | 角色表 | 6 | 2 |
| `sys_store` | 门店主表 | 6 | 2 |
| `sys_store_brand` | 门店授权品牌关系表 | 6 | 3 |
| `sys_user` | 用户账号表 | 8 | 2 |
| `sys_user_role` | 用户角色关联表 | 5 | 2 |
| `sys_user_session` | 用户会话表 | 6 | 2 |
| `mst_brand` | 品牌主表 | 9 | 3 |
| `mst_customer` | 客户档案表 | 6 | 3 |
| `mst_customer_vehicle` | 客户车辆档案表 | 12 | 4 |
| `mst_file_object` | 文件对象表 | 11 | 3 |
| `mst_part_sku` | 配件SKU主表 | 14 | 5 |
| `mst_part_spu` | 配件SPU（商品族）主表 | 11 | 4 |
| `mst_vehicle_sku` | 整车SKU（可售车型配置）主表 | 15 | 4 |
| `mst_vehicle_spu` | 整车SPU（车系）主表 | 9 | 3 |
| `apr_instance` | 审批实例表 | 15 | 3 |
| `apr_rule` | 审批规则表 | 10 | 2 |
| `apr_task` | 审批任务表 | 11 | 3 |
| `veh_purchase_order` | 整车采购订单表 | 8 | 3 |
| `veh_purchase_order_item` | 整车采购订单明细表 | 8 | 3 |
| `veh_vehicle_txn` | 整车库存流水表 | 12 | 2 |
| `veh_vehicle_unit` | 整车在库单元表/VIN | 16 | 6 |
| `sal_delivery_record` | 整车交车记录表 | 12 | 3 |
| `sal_order` | 新车销售订单表 | 16 | 3 |
| `sal_order_item` | 销售订单明细表 | 8 | 2 |
| `fin_accounting_period` | 会计期间表 | 10 | 2 |
| `fin_invoice_record` | 发票记录表 | 17 | 4 |
| `fin_payment_order` | 支付单表 | 14 | 3 |
| `fin_payment_txn` | 实收实付流水表 | 12 | 4 |
| `fin_receivable` | 应收单表 | 12 | 3 |
| `fin_refund_order` | 退款单表 | 15 | 4 |
| `fin_vehicle_cost_item` | 单车成本明细表 | 14 | 4 |
| `ext_esign_contract` | 电子签章合同表 | 13 | 4 |

## 表结构

### `plt_tenant`

中文表备注：租户主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_code` | `VARCHAR(64)` | 否 | - | 租户编码 |
| `tenant_name` | `VARCHAR(128)` | 否 | - | 租户名称/车行集团名称 |
| `status` | `VARCHAR(16)` | 否 | - | 租户状态（ACTIVE-正常/SUSPENDED-暂停/EXPIRED-到期） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_plt_tenant_code` (`tenant_code`)

物理外键：无

### `sys_audit_log`

中文表备注：全链路审计日志表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `category` | `VARCHAR(32)` | 否 | - | 审计分类（WRITE-写操作/SENSITIVE_READ-敏感读/AUTH-认证/APPROVAL-审批） |
| `risk_level` | `VARCHAR(32)` | 否 | - | 风险级别（HIGH-高/NORMAL-普通/SENSITIVE_READ-敏感读） |
| `operator_id` | `BIGINT` | 否 | - | 操作人用户ID |
| `operator_name` | `VARCHAR(128)` | 否 | - | 操作人姓名 |
| `action` | `VARCHAR(128)` | 否 | - | 操作动作编码 |
| `target_type` | `VARCHAR(64)` | 是 | - | 审计对象类型 |
| `target_id` | `BIGINT` | 是 | - | 审计对象ID |
| `biz_no` | `VARCHAR(64)` | 是 | - | 关联业务单号 |
| `vin` | `VARCHAR(32)` | 是 | - | 车架号 |
| `summary` | `VARCHAR(512)` | 是 | - | 可读操作摘要 |
| `result` | `VARCHAR(16)` | 否 | - | 执行结果（SUCCESS-成功/FAIL-失败） |
| `actor_type` | `VARCHAR(16)` | 否 | `'HUMAN'` | 操作主体类型（HUMAN-人工/AGENT-代理） |
| `delegated_by_user_id` | `BIGINT` | 是 | - | 委托人工号（Agent 代理操作时记录） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_audit_target` (`tenant_id`, `target_type`, `target_id`, `created_at`)

物理外键：无

### `sys_permission`

中文表备注：权限项表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `perm_code` | `VARCHAR(128)` | 否 | - | 权限编码 |
| `perm_name` | `VARCHAR(128)` | 否 | - | 权限名称 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sys_permission_code` (`tenant_id`, `perm_code`)

物理外键：无

### `sys_role`

中文表备注：角色表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `role_code` | `VARCHAR(64)` | 否 | - | 角色编码 |
| `role_name` | `VARCHAR(128)` | 否 | - | 角色名称 |
| `data_scope` | `VARCHAR(16)` | 否 | - | 数据范围（ALL_TENANT-全集团/REGION-大区/STORE-门店/SELF-仅本人） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sys_role_code` (`tenant_id`, `role_code`)

物理外键：无

### `sys_store`

中文表备注：门店主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_code` | `VARCHAR(64)` | 否 | - | 门店编码 |
| `store_name` | `VARCHAR(128)` | 否 | - | 门店名称 |
| `status` | `VARCHAR(16)` | 否 | - | 门店状态（OPEN-营业/CLOSED-关闭） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sys_store_code` (`tenant_id`, `store_code`)

物理外键：无

### `sys_store_brand`

中文表备注：门店授权品牌关系表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID（逻辑关联 sys_store.id） |
| `brand_id` | `BIGINT` | 否 | - | 品牌ID（逻辑关联 mst_brand.id） |
| `status` | `VARCHAR(32)` | 否 | - | 授权状态（ACTIVE-有效/INACTIVE-停用） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sys_store_brand` (`tenant_id`, `store_id`, `brand_id`)
- INDEX `idx_sys_store_brand_status` (`tenant_id`, `brand_id`, `status`)

物理外键：无

### `sys_user`

中文表备注：用户账号表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `username` | `VARCHAR(64)` | 否 | - | 登录用户名 |
| `password_hash` | `VARCHAR(128)` | 否 | - | 密码哈希 |
| `real_name` | `VARCHAR(128)` | 否 | - | 真实姓名 |
| `primary_store_id` | `BIGINT` | 是 | - | 主门店ID |
| `status` | `VARCHAR(16)` | 否 | - | 账号状态（ACTIVE-正常/DISABLED-禁用/RESIGNED-离职） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sys_user_username` (`tenant_id`, `username`)

物理外键：无

### `sys_user_role`

中文表备注：用户角色关联表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `user_id` | `BIGINT` | 否 | - | 用户ID |
| `role_id` | `BIGINT` | 否 | - | 角色ID |
| `scope_store_id` | `BIGINT` | 否 | - | 角色生效门店ID（0表示全集团） |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sys_user_role` (`tenant_id`, `user_id`, `role_id`, `scope_store_id`)

物理外键：无

### `sys_user_session`

中文表备注：用户会话表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `token` | `VARCHAR(96)` | 否 | - | 会话令牌 |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `user_id` | `BIGINT` | 否 | - | 用户ID |
| `current_store_id` | `BIGINT` | 否 | - | 当前门店ID |
| `expires_at` | `TIMESTAMP` | 否 | - | 会话过期时间 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`token`)
- INDEX `idx_sys_user_session_user` (`tenant_id`, `user_id`)

物理外键：无

### `mst_brand`

中文表备注：品牌主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `brand_code` | `VARCHAR(64)` | 否 | - | 品牌编码（租户内唯一，创建后不可修改） |
| `brand_name` | `VARCHAR(128)` | 否 | - | 品牌名称 |
| `brand_scope` | `VARCHAR(32)` | 否 | - | 品牌适用范围（VEHICLE-整车/PART-配件/BOTH-整车与配件） |
| `logo_url` | `VARCHAR(512)` | 是 | - | 品牌Logo地址 |
| `sort_order` | `INT` | 否 | `0` | 展示排序号（越小越靠前） |
| `status` | `VARCHAR(32)` | 否 | - | 品牌状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_brand_code` (`tenant_id`, `brand_code`)
- INDEX `idx_mst_brand_status` (`tenant_id`, `status`, `sort_order`)

物理外键：无

### `mst_customer`

中文表备注：客户档案表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `customer_no` | `VARCHAR(64)` | 否 | - | 客户编号 |
| `customer_name` | `VARCHAR(128)` | 否 | - | 客户姓名/名称 |
| `mobile` | `VARCHAR(32)` | 否 | - | 手机号 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_customer_no` (`tenant_id`, `customer_no`)
- INDEX `idx_mst_customer_mobile` (`tenant_id`, `mobile`)

物理外键：无

### `mst_customer_vehicle`

中文表备注：客户车辆档案表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `customer_id` | `BIGINT` | 否 | - | 当前车主ID |
| `vehicle_sku_id` | `BIGINT` | 是 | - | 整车SKU ID（自售车交车时必填，外部收车可为空） |
| `brand_name` | `VARCHAR(128)` | 是 | - | 品牌名称快照 |
| `model_name` | `VARCHAR(160)` | 是 | - | 车型名称快照 |
| `source_type` | `VARCHAR(32)` | 否 | - | 来源（SELF_SOLD-自售/EXTERNAL-外部收车） |
| `sold_store_id` | `BIGINT` | 否 | - | 售出门店ID |
| `sold_order_id` | `BIGINT` | 是 | - | 销售订单ID |
| `delivered_at` | `TIMESTAMP` | 是 | - | 交车时间 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_customer_vehicle_vin` (`tenant_id`, `vin`)
- INDEX `idx_mst_customer_vehicle_customer` (`tenant_id`, `customer_id`)
- INDEX `idx_mst_customer_vehicle_sku` (`tenant_id`, `vehicle_sku_id`)

物理外键：无

### `mst_file_object`

中文表备注：文件对象表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 所属门店ID |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型（RECEPTION_PHOTO-接车照片/DRIVING_LICENSE-行驶证/CONTRACT_PDF-合同PDF/ID_CARD-身份证） |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `object_key` | `VARCHAR(512)` | 否 | - | OSS对象路径 |
| `file_name` | `VARCHAR(256)` | 否 | - | 文件名 |
| `mime_type` | `VARCHAR(128)` | 否 | - | MIME类型 |
| `size_bytes` | `BIGINT` | 否 | - | 文件大小（字节） |
| `is_bound` | `BOOLEAN` | 否 | `FALSE` | 是否已绑定业务（防孤儿清理） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_file_object_key` (`tenant_id`, `object_key`)
- INDEX `idx_mst_file_object_biz` (`tenant_id`, `biz_type`, `biz_id`)

物理外键：无

### `mst_part_sku`

中文表备注：配件SKU主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `spu_id` | `BIGINT` | 否 | - | 所属配件SPU ID（逻辑关联 mst_part_spu.id） |
| `sku_code` | `VARCHAR(64)` | 否 | - | 内部配件SKU编码（租户内唯一，创建后不可修改） |
| `sku_name` | `VARCHAR(160)` | 否 | - | 配件SKU名称（品牌件名与规格） |
| `oem_part_no` | `VARCHAR(64)` | 是 | - | 原厂/厂商件号（允许跨品牌重复，不设全局唯一） |
| `pack_spec` | `VARCHAR(128)` | 是 | - | 包装规格（如4L×1桶/6只装） |
| `retail_price_cents` | `BIGINT` | 否 | - | 集团建议零售价（分） |
| `min_retail_price_cents` | `BIGINT` | 否 | - | 门店零售价下限（分） |
| `max_retail_price_cents` | `BIGINT` | 否 | - | 门店零售价上限（分） |
| `ref_cost_cents` | `BIGINT` | 否 | - | 参考进价（分，盘盈等无历史批次时兜底） |
| `approval_status` | `VARCHAR(32)` | 否 | - | 目录审批状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准） |
| `status` | `VARCHAR(32)` | 否 | - | SKU状态（ACTIVE-在售/STOP_PURCHASE-停止新采购/INACTIVE-停用下架） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_part_sku_code` (`tenant_id`, `sku_code`)
- INDEX `idx_mst_part_sku_name` (`tenant_id`, `sku_name`)
- INDEX `idx_mst_part_sku_oem` (`tenant_id`, `oem_part_no`)
- INDEX `idx_mst_part_sku_spu` (`tenant_id`, `spu_id`, `status`)

物理外键：无

### `mst_part_spu`

中文表备注：配件SPU（商品族）主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `brand_id` | `BIGINT` | 否 | - | 所属品牌ID（逻辑关联 mst_brand.id） |
| `spu_code` | `VARCHAR(64)` | 否 | - | 配件SPU编码（租户内唯一，创建后不可修改） |
| `spu_name` | `VARCHAR(128)` | 否 | - | 配件通用品名（如机油滤清器/雨刮片） |
| `category_code` | `VARCHAR(64)` | 否 | - | 配件品类编码（用于跨品牌品类汇总分析） |
| `is_accessory` | `BOOLEAN` | 否 | `FALSE` | 是否精品附件（false-维修配件/true-精品附件） |
| `unit` | `VARCHAR(32)` | 否 | - | 默认计量单位（如件/个/升/套） |
| `common_spec_json` | `JSON` | 是 | - | SPU共性规格参数JSON（材质/适配说明等） |
| `status` | `VARCHAR(32)` | 否 | - | SPU状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_part_spu_code` (`tenant_id`, `spu_code`)
- INDEX `idx_mst_part_spu_brand` (`tenant_id`, `brand_id`, `status`)
- INDEX `idx_mst_part_spu_category` (`tenant_id`, `category_code`, `status`)

物理外键：无

### `mst_vehicle_sku`

中文表备注：整车SKU（可售车型配置）主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `spu_id` | `BIGINT` | 否 | - | 所属整车SPU ID（逻辑关联 mst_vehicle_spu.id） |
| `sku_code` | `VARCHAR(64)` | 否 | - | 整车SKU编码（租户内唯一，创建后不可修改） |
| `sku_name` | `VARCHAR(160)` | 否 | - | 整车SKU名称（年款与配置版型全称） |
| `model_year` | `INT` | 否 | - | 车型年款（如2026） |
| `fuel_type` | `VARCHAR(32)` | 否 | - | 动力类型（ICE-燃油/HEV-油电混动/PHEV-插电混动/EV-纯电/OTHER-其他） |
| `trim_name` | `VARCHAR(128)` | 否 | - | 配置版本名称（如2.0G豪华版） |
| `spec_json` | `JSON` | 是 | - | 扩展配置参数JSON（驱动形式/座椅数/智驾包等） |
| `msrp_cents` | `BIGINT` | 否 | - | 集团指导价（分） |
| `min_retail_price_cents` | `BIGINT` | 否 | - | 门店零售价下限（分） |
| `max_retail_price_cents` | `BIGINT` | 否 | - | 门店零售价上限（分） |
| `approval_status` | `VARCHAR(32)` | 否 | - | 目录审批状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准） |
| `status` | `VARCHAR(32)` | 否 | - | SKU状态（ACTIVE-在售/STOP_PURCHASE-停止新采购/INACTIVE-停用下架） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_vehicle_sku_code` (`tenant_id`, `sku_code`)
- INDEX `idx_mst_vehicle_sku_spu` (`tenant_id`, `spu_id`, `model_year`, `status`)
- INDEX `idx_mst_vehicle_sku_status` (`tenant_id`, `status`)

物理外键：无

### `mst_vehicle_spu`

中文表备注：整车SPU（车系）主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `brand_id` | `BIGINT` | 否 | - | 所属品牌ID（逻辑关联 mst_brand.id） |
| `spu_code` | `VARCHAR(64)` | 否 | - | 整车SPU编码（租户内唯一，创建后不可修改） |
| `spu_name` | `VARCHAR(128)` | 否 | - | 车系名称（SPU名称） |
| `body_type` | `VARCHAR(32)` | 是 | - | 车身形式（SEDAN-轿车/SUV/MPV/PICKUP-皮卡/COUPE-跑车/OTHER-其他） |
| `segment` | `VARCHAR(32)` | 是 | - | 车辆级别（如A/B/C/D级或紧凑型/中型/中大型） |
| `status` | `VARCHAR(32)` | 否 | - | SPU状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_vehicle_spu_code` (`tenant_id`, `spu_code`)
- INDEX `idx_mst_vehicle_spu_brand` (`tenant_id`, `brand_id`, `status`)

物理外键：无

### `apr_instance`

中文表备注：审批实例表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型 |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `biz_no` | `VARCHAR(64)` | 是 | - | 业务单号 |
| `rule_id` | `BIGINT` | 是 | - | 审批规则ID |
| `applicant_id` | `BIGINT` | 否 | - | 申请人ID |
| `title` | `VARCHAR(256)` | 否 | - | 审批标题 |
| `summary_json` | `JSON` | 是 | - | 审批摘要JSON（SPECIAL_DELIVERY时exception_types记录FINANCE_BALANCE/CERT_DEFERRED） |
| `current_step` | `INT` | 否 | `0` | 当前步骤 |
| `total_steps` | `INT` | 否 | `0` | 总步骤数 |
| `status` | `VARCHAR(32)` | 否 | - | 审批状态（PENDING-待审批/APPROVED-已通过/REJECTED-已驳回/CANCELLED-已取消） |
| `finished_at` | `TIMESTAMP` | 是 | - | 完成时间 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_apr_instance_biz` (`tenant_id`, `biz_type`, `biz_id`)
- INDEX `idx_apr_instance_store_status` (`tenant_id`, `store_id`, `status`, `created_at`)

物理外键：无

### `apr_rule`

中文表备注：审批规则表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID（0表示全集团默认规则） |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型（SALES_DISCOUNT/REFUND/VEHICLE_TRANSFER/PURCHASE/SPECIAL_DELIVERY/AFTER_DISCOUNT/STOCK_ADJUST/SKU_CATALOG_CHANGE） |
| `rule_name` | `VARCHAR(128)` | 否 | - | 规则名称 |
| `condition_json` | `JSON` | 是 | - | 条件JSON（如金额阈值/让利比例） |
| `steps_json` | `JSON` | 是 | - | 审批步骤JSON（按序审批角色列表） |
| `priority` | `INT` | 否 | `0` | 优先级 |
| `status` | `VARCHAR(32)` | 否 | - | 状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_apr_rule_lookup` (`tenant_id`, `biz_type`, `store_id`, `status`)

物理外键：无

### `apr_task`

中文表备注：审批任务表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `instance_id` | `BIGINT` | 否 | - | 审批实例ID |
| `step_no` | `INT` | 否 | - | 审批步骤序号 |
| `assignee_role_id` | `BIGINT` | 是 | - | 审批角色ID |
| `assignee_user_id` | `BIGINT` | 是 | - | 审批人用户ID |
| `action` | `VARCHAR(32)` | 否 | - | 审批动作（PENDING-待处理/APPROVE-同意/REJECT-驳回/TRANSFER-转交） |
| `comment` | `VARCHAR(512)` | 是 | - | 审批意见 |
| `acted_at` | `TIMESTAMP` | 是 | - | 审批操作时间 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_apr_task_assignee` (`tenant_id`, `assignee_user_id`, `action`)
- INDEX `idx_apr_task_instance` (`tenant_id`, `instance_id`, `step_no`)

物理外键：无

### `veh_purchase_order`

中文表备注：整车采购订单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 发起门店ID |
| `po_no` | `VARCHAR(64)` | 否 | - | 采购单号 |
| `supplier_name` | `VARCHAR(128)` | 否 | - | 供应商名称 |
| `total_amount_cents` | `BIGINT` | 否 | - | 采购总金额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 采购单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/PARTIAL_RECEIVED-部分收货/COMPLETED-已完成/CANCELLED-已取消） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_purchase_order_no` (`tenant_id`, `po_no`)
- INDEX `idx_veh_purchase_order_store` (`tenant_id`, `store_id`, `status`)

物理外键：无

### `veh_purchase_order_item`

中文表备注：整车采购订单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `po_id` | `BIGINT` | 否 | - | 采购单ID |
| `vehicle_sku_id` | `BIGINT` | 否 | - | 整车SKU ID（逻辑关联 mst_vehicle_sku.id） |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `unit_price_cents` | `BIGINT` | 否 | - | 采购单价（分） |
| `status` | `VARCHAR(32)` | 否 | - | 明细状态 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_purchase_item_vin` (`tenant_id`, `vin`)
- INDEX `idx_veh_purchase_item_po` (`tenant_id`, `po_id`)

物理外键：无

### `veh_vehicle_txn`

中文表备注：整车库存流水表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `vehicle_unit_id` | `BIGINT` | 否 | - | 整车在库单元ID（逻辑关联 veh_vehicle_unit.id） |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `txn_type` | `VARCHAR(32)` | 否 | - | 流水类型（INBOUND-入库/PDI-整备/LOCK-锁车/UNLOCK-解锁/TRANSFER_OUT-调出/TRANSFER_IN-调入/DELIVER-交车/STOCK_ADJUST-库存调整） |
| `from_status` | `VARCHAR(32)` | 是 | - | 变更前车辆状态 |
| `to_status` | `VARCHAR(32)` | 否 | - | 变更后车辆状态 |
| `biz_type` | `VARCHAR(32)` | 是 | - | 业务类型 |
| `biz_id` | `BIGINT` | 是 | - | 业务ID |
| `remark` | `VARCHAR(512)` | 是 | - | 备注 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_veh_txn_vehicle` (`tenant_id`, `vehicle_unit_id`, `created_at`)

物理外键：无

### `veh_vehicle_unit`

中文表备注：整车在库单元表/VIN

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 当前归属门店ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `vehicle_sku_id` | `BIGINT` | 否 | - | 整车SKU ID（逻辑关联 mst_vehicle_sku.id） |
| `purchase_price_cents` | `BIGINT` | 否 | - | 裸车采购价（分） |
| `cert_status` | `VARCHAR(32)` | 否 | `'IN_STORE'` | 合格证状态（NOT_ARRIVED-未到/IN_STORE-在店/PLEDGED-银行质押/REDEEMED-已赎回/HANDED_OVER-已交车主） |
| `status` | `VARCHAR(32)` | 否 | - | 车辆状态（IN_TRANSIT-在途/IN_STOCK-在库/TRANSFER_LOCKED-调拨锁定/SALES_LOCKED-销售锁定/PDI_PASSED-PDI合格/DELIVERED-已交车） |
| `damage_status` | `VARCHAR(32)` | 否 | - | 质损状态（NONE-无质损/DAMAGED_LOCKED-质损锁定/REPAIRED-已修复） |
| `pdi_status` | `VARCHAR(32)` | 否 | - | PDI状态（PENDING-待检/PASSED-合格/FAILED-不合格） |
| `locked_biz_type` | `VARCHAR(32)` | 是 | - | 锁车业务类型（SALES_ORDER-销售订单/TRANSFER-调拨单） |
| `locked_biz_id` | `BIGINT` | 是 | - | 锁车业务ID |
| `lock_expire_at` | `TIMESTAMP` | 是 | - | 暂锁超时时间 |
| `inbound_at` | `TIMESTAMP` | 是 | - | 入库时间（库龄起算点） |
| `delivered_at` | `TIMESTAMP` | 是 | - | 交车时间 |
| `version` | `INT` | 否 | `0` | 乐观锁版本号 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_vehicle_vin` (`tenant_id`, `vin`)
- INDEX `idx_veh_vehicle_cert_status` (`tenant_id`, `cert_status`)
- INDEX `idx_veh_vehicle_lock_expire` (`status`, `lock_expire_at`)
- INDEX `idx_veh_vehicle_sku_status` (`tenant_id`, `vehicle_sku_id`, `status`)
- INDEX `idx_veh_vehicle_store_status` (`tenant_id`, `store_id`, `status`)

物理外键：无

### `sal_delivery_record`

中文表备注：整车交车记录表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `order_id` | `BIGINT` | 否 | - | 销售订单ID |
| `vehicle_unit_id` | `BIGINT` | 否 | - | 整车在库单元ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `customer_vehicle_id` | `BIGINT` | 否 | - | 交车自动建档生成的客户车辆档案ID |
| `delivered_by` | `BIGINT` | 否 | - | 交车经办人用户ID |
| `delivered_at` | `TIMESTAMP` | 否 | - | 交车时间 |
| `delivery_approval_id` | `BIGINT` | 是 | - | 放车审批实例ID（逻辑关联 apr_instance.id，用于SPECIAL_DELIVERY例外） |
| `certificate_handed_over` | `BOOLEAN` | 否 | `FALSE` | 合格证是否已移交 |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM，交车时从当前开放账期写入） |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sal_delivery_order` (`tenant_id`, `order_id`)
- INDEX `idx_sal_delivery_period` (`tenant_id`, `store_id`, `accounting_period`)

物理外键：无

### `sal_order`

中文表备注：新车销售订单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `order_no` | `VARCHAR(64)` | 否 | - | 订单号 |
| `customer_id` | `BIGINT` | 否 | - | 客户ID |
| `sales_consultant_id` | `BIGINT` | 否 | - | 销售顾问ID |
| `vehicle_unit_id` | `BIGINT` | 否 | - | 锁定/配车后的VIN车辆单元ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `vehicle_sale_price_cents` | `BIGINT` | 否 | - | 整车成交价（分） |
| `paid_amount_cents` | `BIGINT` | 否 | - | 已收金额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 订单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/SIGNED-已签约/DEPOSIT_PAID-已付定金/FULL_PAID-已结清/DELIVERY_APPROVED-放车审批通过/DELIVERED-已交车/REFUNDING-退款中/CANCELLED-已取消） |
| `order_mode` | `VARCHAR(16)` | 否 | `'SPOT'` | 订单模式（SPOT-现车/PRE_ORDER-期货） |
| `payment_method` | `VARCHAR(16)` | 否 | `'FULL'` | 付款方式（FULL-全款/FINANCE-按揭） |
| `finance_approval_file_id` | `BIGINT` | 是 | - | 按揭批复函文件ID（逻辑关联 mst_file_object.id） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |
| `delivered_at` | `TIMESTAMP` | 是 | - | 交车时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sal_order_no` (`tenant_id`, `order_no`)
- INDEX `idx_sal_order_store_status` (`tenant_id`, `store_id`, `status`)

物理外键：无

### `sal_order_item`

中文表备注：销售订单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `order_id` | `BIGINT` | 否 | - | 销售订单ID |
| `item_type` | `VARCHAR(32)` | 否 | - | 明细类型（VEHICLE-整车/ACCESSORY-精品/FINANCE_FEE-金融服务费/INSURANCE-保险/LICENSE-上牌/OTHER-其他） |
| `item_name` | `VARCHAR(128)` | 否 | - | 明细名称 |
| `amount_cents` | `BIGINT` | 否 | - | 金额（分） |
| `is_gift` | `BOOLEAN` | 否 | - | 是否赠送 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_sal_order_item_order` (`tenant_id`, `order_id`)

物理外键：无

### `fin_accounting_period`

中文表备注：会计期间表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `period_month` | `VARCHAR(7)` | 否 | - | 会计月份（YYYY-MM） |
| `status` | `VARCHAR(32)` | 否 | - | 期间状态（OPEN-开放/CLOSED-已关账/REOPENED-已反关账） |
| `closed_by` | `BIGINT` | 是 | - | 关账人用户ID |
| `closed_at` | `TIMESTAMP` | 是 | - | 关账时间 |
| `reopen_approval_id` | `BIGINT` | 是 | - | 反关账审批实例ID |
| `reopen_reason` | `VARCHAR(512)` | 是 | - | 反关账原因 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_accounting_period` (`tenant_id`, `store_id`, `period_month`)

物理外键：无

### `fin_invoice_record`

中文表备注：发票记录表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型 |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `invoice_type` | `VARCHAR(32)` | 否 | - | 发票类型（MOTOR_VEHICLE_UNIFIED-机动车统一销售发票/VAT_SPECIAL-增值税专用发票/VAT_NORMAL-增值税普通发票） |
| `invoice_code` | `VARCHAR(32)` | 是 | - | 发票代码 |
| `invoice_no` | `VARCHAR(64)` | 否 | - | 发票号码 |
| `buyer_name` | `VARCHAR(128)` | 否 | - | 购方名称 |
| `buyer_tax_no` | `VARCHAR(64)` | 是 | - | 购方税号 |
| `amount_cents` | `BIGINT` | 否 | - | 发票金额（分） |
| `tax_cents` | `BIGINT` | 否 | `0` | 税额（分） |
| `file_id` | `BIGINT` | 是 | - | 发票文件ID（逻辑关联 mst_file_object.id） |
| `status` | `VARCHAR(32)` | 否 | - | 发票状态（ISSUED-已开具/VOIDED-已作废/RED_DASHED-已红冲） |
| `issued_at` | `TIMESTAMP` | 否 | - | 开票时间（业务发生时间） |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_fin_invoice_biz` (`tenant_id`, `store_id`, `biz_type`, `biz_id`)
- INDEX `idx_fin_invoice_no` (`tenant_id`, `invoice_no`)
- INDEX `idx_fin_invoice_period` (`tenant_id`, `store_id`, `accounting_period`)

物理外键：无

### `fin_payment_order`

中文表备注：支付单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `pay_order_no` | `VARCHAR(64)` | 否 | - | 支付商户单号 |
| `ar_id` | `BIGINT` | 否 | - | 关联应收单ID |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型 |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `pay_channel` | `VARCHAR(32)` | 否 | - | 支付渠道（AGG_WECHAT-微信聚合支付/AGG_ALIPAY-支付宝聚合支付/POS-刷卡/BANK_TRANSFER-银行转账/CASH-现金） |
| `amount_cents` | `BIGINT` | 否 | - | 支付金额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 支付状态（INIT-初始化/PAYING-支付中/PENDING_CASHIER_CONFIRM-待出纳复核/SUCCESS-成功/REJECTED-已驳回/FAILED-失败/CLOSED-已关闭） |
| `voucher_note` | `VARCHAR(512)` | 是 | - | 线下转账回单备注 |
| `confirmed_by` | `BIGINT` | 是 | - | 出纳复核人用户ID |
| `confirmed_at` | `TIMESTAMP` | 是 | - | 出纳复核时间 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_payment_order_no` (`tenant_id`, `pay_order_no`)
- INDEX `idx_fin_payment_store_status` (`tenant_id`, `store_id`, `status`)

物理外键：无

### `fin_payment_txn`

中文表备注：实收实付流水表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `txn_no` | `VARCHAR(64)` | 否 | - | 资金流水号 |
| `direction` | `VARCHAR(8)` | 否 | - | 资金方向（IN-收款/OUT-付款或退款） |
| `pay_channel` | `VARCHAR(32)` | 否 | - | 支付渠道 |
| `pay_order_id` | `BIGINT` | 否 | - | 关联支付单ID |
| `ar_id` | `BIGINT` | 否 | - | 关联应收单ID |
| `amount_cents` | `BIGINT` | 否 | - | 交易金额（分） |
| `operator_id` | `BIGINT` | 否 | - | 操作人用户ID |
| `occurred_at` | `TIMESTAMP` | 否 | - | 资金实际发生时间（业务发生时间） |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM） |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_payment_txn_no` (`tenant_id`, `txn_no`)
- INDEX `idx_fin_payment_txn_occurred` (`tenant_id`, `store_id`, `occurred_at`)
- INDEX `idx_fin_payment_txn_period` (`tenant_id`, `store_id`, `accounting_period`)

物理外键：无

### `fin_receivable`

中文表备注：应收单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `ar_no` | `VARCHAR(64)` | 否 | - | 应收单号 |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型（VEHICLE_SALES-新车销售/WORK_ORDER-维保工单/TRANSFER-跨店调拨） |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `payer_name` | `VARCHAR(128)` | 否 | - | 付款方名称 |
| `fee_category` | `VARCHAR(32)` | 否 | - | 费用类别（INTENT-意向金/DEPOSIT-定金/DOWN_PAYMENT-首付/LOAN_BALANCE-按揭尾款/BALANCE-尾款/AFTERSALES_SETTLE-售后结算） |
| `receivable_cents` | `BIGINT` | 否 | - | 应收金额（分） |
| `received_cents` | `BIGINT` | 否 | - | 已收金额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 应收状态（UNPAID-未收/PARTIAL_PAID-部分收款/PAID-已结清/REFUNDED-已退款/CLOSED-已关闭） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_receivable_no` (`tenant_id`, `ar_no`)
- INDEX `idx_fin_receivable_biz` (`tenant_id`, `biz_type`, `biz_id`)

物理外键：无

### `fin_refund_order`

中文表备注：退款单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `refund_no` | `VARCHAR(64)` | 否 | - | 退款单号 |
| `ar_id` | `BIGINT` | 否 | - | 关联应收单ID |
| `orig_pay_order_id` | `BIGINT` | 否 | - | 原支付单ID |
| `approval_instance_id` | `BIGINT` | 是 | - | 退款审批实例ID |
| `refund_cents` | `BIGINT` | 否 | - | 实退金额（分） |
| `penalty_cents` | `BIGINT` | 否 | `0` | 客户违约扣款金额（分，默认0） |
| `reason` | `VARCHAR(512)` | 是 | - | 退款原因 |
| `status` | `VARCHAR(32)` | 否 | - | 退款状态（PENDING_APPROVAL-待审批/APPROVED-已批准/PROCESSING-退款中/SUCCESS-已退款/FAILED-失败/REJECTED-已驳回） |
| `ext_refund_no` | `VARCHAR(128)` | 是 | - | 第三方退款单号 |
| `refunded_at` | `TIMESTAMP` | 是 | - | 退款完成时间 |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM，业务时间沿用申请/退款时间） |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_refund_order_no` (`tenant_id`, `refund_no`)
- INDEX `idx_fin_refund_order_pay` (`tenant_id`, `orig_pay_order_id`)
- INDEX `idx_fin_refund_order_period` (`tenant_id`, `store_id`, `accounting_period`)

物理外键：无

### `fin_vehicle_cost_item`

中文表备注：单车成本明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `vehicle_unit_id` | `BIGINT` | 否 | - | 整车在库单元ID（逻辑关联 veh_vehicle_unit.id） |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `cost_type` | `VARCHAR(32)` | 否 | - | 成本类型（PURCHASE-采购/FREIGHT-运费/PDI_PREP-PDI整备/ACCESSORY_COST-精品成本/OEM_REBATE-主机厂返利/OTHER-其他） |
| `direction` | `VARCHAR(16)` | 否 | - | 成本方向（ADD-增加成本/DEDUCT-冲减成本） |
| `amount_cents` | `BIGINT` | 否 | - | 成本金额（分） |
| `biz_occurred_at` | `TIMESTAMP` | 否 | - | 业务发生或确认时间 |
| `accounting_period` | `VARCHAR(7)` | 否 | - | 财务入账账期（YYYY-MM） |
| `biz_type` | `VARCHAR(32)` | 是 | - | 业务类型 |
| `biz_id` | `BIGINT` | 是 | - | 业务ID |
| `remark` | `VARCHAR(512)` | 是 | - | 备注 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间（仅落库时间） |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_fin_vehicle_cost_period` (`tenant_id`, `vehicle_unit_id`, `accounting_period`)
- INDEX `idx_fin_vehicle_cost_store_period` (`tenant_id`, `store_id`, `accounting_period`)
- INDEX `idx_fin_vehicle_cost_type` (`tenant_id`, `vehicle_unit_id`, `cost_type`)

物理外键：无

### `ext_esign_contract`

中文表备注：电子签章合同表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `contract_no` | `VARCHAR(64)` | 否 | - | 合同编号 |
| `contract_type` | `VARCHAR(32)` | 否 | - | 合同类型（MAIN-主合同/SUPPLEMENT-补充协议） |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型（VEHICLE_SALES-新车销售/AFTERSALES_AUTH-售后维保委托书） |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `provider` | `VARCHAR(64)` | 否 | - | 电子签章服务商 |
| `ext_flow_id` | `VARCHAR(128)` | 是 | - | 外部签章流程ID |
| `sign_status` | `VARCHAR(32)` | 否 | - | 签署状态（DRAFT-草稿/SENT-已发送/SIGNED-已签署/REJECTED-已拒签/EXPIRED-已过期/VOIDED-已作废） |
| `signed_file_id` | `BIGINT` | 是 | - | 签署完成文件ID（逻辑引用 mst_file_object.id，不建物理外键） |
| `signed_at` | `TIMESTAMP` | 是 | - | 签署完成时间 |
| `created_at` | `TIMESTAMP` | 否 | - | 创建时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_ext_esign_contract_no` (`tenant_id`, `contract_no`)
- INDEX `idx_ext_esign_contract_biz` (`tenant_id`, `biz_type`, `biz_id`)
- INDEX `idx_ext_esign_contract_flow` (`tenant_id`, `ext_flow_id`)

物理外键：无
