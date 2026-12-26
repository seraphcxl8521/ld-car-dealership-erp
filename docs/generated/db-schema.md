# Database Schema

> 生成物：由 `db/init/common` 的实际初始化结果自动生成，禁止手工修改。

## 生成信息

- 生成时间：2026-12-26 21:06:37 +08:00
- 数据库：H2 2.3.232 (2024-08-11)（`MODE=MySQL;DATABASE_TO_LOWER=TRUE`；同一基线已在 MySQL 8.0.46 空库验证）
- 初始化来源：`backend/erp-bootstrap/src/main/resources/db/init/common/` + `db/migration/common/`（生产基线，不加载 `db/init/demo` 与 `db/migration/demo` 演示数据）
- 生成命令：`make generate-db-schema`（`scripts/generate-db-schema.sh`）
- 来源提交：`1294034`（工作区 dirty）
- 业务表数量：98
- 物理外键：0（按 ADR-003 约定不使用物理外键）

## 迁移记录

| 版本 | 描述 | 脚本 | 校验和 |
| --- | --- | --- | --- |
| `1` | init schema | `V1__init_schema.sql` | -113113748 |

## 表概览

| 表名 | 中文表备注 | 字段数 | 索引数 |
| --- | --- | ---: | ---: |
| `plt_audit_log` | 平台运营审计日志表 | 12 | 3 |
| `plt_platform_session` | 平台运营会话表 | 6 | 2 |
| `plt_platform_user` | 平台运营账号表 | 8 | 2 |
| `plt_support_grant` | 平台限时技术支持授权表 | 12 | 2 |
| `plt_support_session` | 平台技术支持临时会话表 | 8 | 2 |
| `plt_tenant` | 租户主表 | 15 | 2 |
| `plt_tenant_plan` | 租户套餐表 | 10 | 2 |
| `sys_audit_log` | 全链路审计日志表 | 22 | 5 |
| `sys_outbox_event` | 事务消息发件箱表 | 14 | 3 |
| `sys_permission` | 权限项表 | 7 | 2 |
| `sys_role` | 角色表 | 8 | 2 |
| `sys_store` | 门店主表 | 8 | 2 |
| `sys_store_brand` | 门店授权品牌关系表 | 8 | 3 |
| `sys_user` | 用户账号表 | 11 | 2 |
| `sys_user_role` | 用户角色关联表 | 8 | 2 |
| `sys_user_session` | 用户会话表 | 14 | 4 |
| `mst_brand` | 品牌主表 | 11 | 3 |
| `mst_customer` | 客户档案表 | 18 | 6 |
| `mst_customer_vehicle` | 客户车辆档案表 | 20 | 4 |
| `mst_file_object` | 文件对象表 | 13 | 3 |
| `mst_part_sku` | 配件SKU主表 | 16 | 5 |
| `mst_part_spu` | 配件SPU（商品族）主表 | 13 | 4 |
| `mst_store_sku_price` | 门店SKU限价与自主定价表 | 11 | 3 |
| `mst_supplier` | 供应商主表 | 8 | 3 |
| `mst_vehicle_sku` | 整车SKU（可售车型配置）主表 | 17 | 4 |
| `mst_vehicle_spu` | 整车SPU（车系）主表 | 11 | 3 |
| `mst_warehouse` | 仓库主表 | 11 | 3 |
| `apr_instance` | 审批实例表 | 19 | 3 |
| `apr_rule` | 审批规则表 | 12 | 2 |
| `apr_task` | 审批任务表 | 13 | 3 |
| `veh_purchase_order` | 整车采购订单表 | 14 | 6 |
| `veh_purchase_order_item` | 整车采购订单明细表 | 11 | 3 |
| `veh_stocktake_order` | 整车库存盲盘单表 | 18 | 5 |
| `veh_stocktake_order_item` | 整车库存盲盘明细表 | 13 | 3 |
| `veh_transfer_order` | 整车跨店调拨单表 | 17 | 7 |
| `veh_transfer_order_item` | 整车跨店调拨单明细表 | 12 | 3 |
| `veh_vehicle_txn` | 整车库存流水表 | 14 | 2 |
| `veh_vehicle_unit` | 整车在库单元表/VIN | 19 | 6 |
| `sal_delivery_record` | 整车交车记录表 | 15 | 4 |
| `sal_order` | 新车销售订单表 | 29 | 9 |
| `sal_order_item` | 销售订单明细表 | 11 | 2 |
| `crm_campaign` | 市场活动表 | 14 | 3 |
| `crm_care_rule` | 关怀规则表 | 16 | 2 |
| `crm_care_task` | 关怀任务表 | 20 | 5 |
| `crm_channel` | 获客渠道表 | 11 | 3 |
| `crm_lead` | 销售线索表 | 25 | 8 |
| `crm_lead_follow_up` | 线索跟进记录表 | 11 | 2 |
| `crm_processed_event` | CRM已处理事件表 | 9 | 2 |
| `crm_service_appointment` | 维保预约表 | 20 | 4 |
| `crm_touch_log` | 客户触达记录表 | 16 | 3 |
| `fin_accounting_period` | 会计期间表 | 13 | 2 |
| `fin_invoice_record` | 发票记录表 | 30 | 8 |
| `fin_payable` | 应付单表 | 17 | 6 |
| `fin_payment_order` | 支付单表 | 20 | 5 |
| `fin_payment_txn` | 实收实付流水表 | 16 | 5 |
| `fin_receivable` | 应收单表 | 17 | 5 |
| `fin_reconciliation_batch` | 日终对账批次表 | 17 | 5 |
| `fin_reconciliation_diff` | 日终对账差异明细表 | 17 | 3 |
| `fin_refund_order` | 退款单表 | 22 | 6 |
| `fin_vehicle_cost_item` | 单车成本明细表 | 16 | 4 |
| `ext_esign_contract` | 电子签章合同表 | 18 | 5 |
| `aft_part_purchase_order` | 配件采购订单表 | 23 | 6 |
| `aft_part_purchase_order_item` | 配件采购单明细表 | 13 | 2 |
| `aft_part_purchase_receipt` | 配件采购收货单表 | 13 | 4 |
| `aft_part_purchase_receipt_item` | 配件采购收货单明细表 | 13 | 3 |
| `aft_part_purchase_return` | 配件采购退货单表 | 14 | 4 |
| `aft_part_purchase_return_item` | 配件采购退货单明细表 | 14 | 2 |
| `aft_part_stock` | 配件库存汇总表 | 17 | 4 |
| `aft_part_stock_batch` | 配件FIFO批次表 | 15 | 3 |
| `aft_part_stock_txn` | 配件库存流水表 | 20 | 3 |
| `aft_part_stocktake_item` | 配件盘点明细表 | 13 | 2 |
| `aft_part_stocktake_order` | 配件盘点单表 | 17 | 5 |
| `aft_part_transfer_order` | 配件调拨单表 | 17 | 5 |
| `aft_part_transfer_order_item` | 配件调拨单明细表 | 14 | 2 |
| `aft_reception` | 售后接车环检表 | 22 | 5 |
| `aft_work_order` | 售后维保工单表 | 33 | 8 |
| `aft_work_order_labor` | 工单工时明细表 | 19 | 2 |
| `aft_work_order_part` | 工单配件明细表 | 21 | 2 |
| `aft_work_order_reversal` | 售后工单反结算记录表 | 18 | 3 |
| `ana_daily_aftersales_summary` | 每日售后维保与配件经营汇总表 | 19 | 3 |
| `ana_daily_crm_funnel_summary` | 每日CRM获客与留存漏斗汇总表 | 22 | 3 |
| `ana_daily_inventory_snapshot` | 每日整车库存快照表 | 21 | 3 |
| `ana_daily_sales_summary` | 每日销售经营汇总表 | 20 | 3 |
| `ana_monthly_finance_summary` | 月度业务财务汇总表 | 25 | 3 |
| `hr_attendance_daily` | HR考勤日结表 | 22 | 4 |
| `hr_attendance_period_lock` | HR考勤月度锁定表 | 13 | 2 |
| `hr_department` | HR部门组织表 | 14 | 5 |
| `hr_employee` | HR员工档案表 | 17 | 6 |
| `hr_ext_sync_config` | HR外部同步配置表 | 12 | 2 |
| `hr_ext_sync_log` | HR外部同步批次日志表 | 20 | 2 |
| `hr_perf_plan` | HR绩效考核方案表 | 15 | 3 |
| `hr_perf_plan_item` | HR绩效考核方案指标项表 | 17 | 2 |
| `hr_perf_review` | HR绩效考核单表 | 23 | 5 |
| `hr_perf_review_item` | HR绩效考核单明细表 | 23 | 2 |
| `agt_oauth_client` | 外部Agent OAuth客户端表 | 11 | 3 |
| `agt_oauth_grant` | 员工Agent OAuth授权记录表 | 14 | 4 |
| `ai_assistant_message` | ERP帮助助手问答消息表 | 19 | 3 |
| `ai_assistant_session` | ERP帮助助手问答会话表 | 10 | 2 |

## 表结构

### `plt_audit_log`

中文表备注：平台运营审计日志表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `platform_user_id` | `BIGINT` | 是 | - | 平台账号ID（租户端发起撤销时可为空） |
| `platform_user_name` | `VARCHAR(128)` | 否 | - | 平台账号名称或租户端操作人标识 |
| `action` | `VARCHAR(128)` | 否 | - | 操作动作编码 |
| `target_tenant_id` | `BIGINT` | 是 | - | 目标租户ID |
| `target_type` | `VARCHAR(64)` | 是 | - | 操作对象类型 |
| `target_id` | `BIGINT` | 是 | - | 操作对象ID |
| `summary` | `VARCHAR(512)` | 是 | - | 可读操作摘要 |
| `result` | `VARCHAR(16)` | 否 | - | 执行结果（SUCCESS-成功/FAIL-失败） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_plt_audit_tenant` (`target_tenant_id`, `created_at`)
- INDEX `idx_plt_audit_user` (`platform_user_id`, `created_at`)

物理外键：无

### `plt_platform_session`

中文表备注：平台运营会话表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `token` | `VARCHAR(96)` | 否 | - | 平台会话令牌 |
| `platform_user_id` | `BIGINT` | 否 | - | 平台账号ID |
| `expires_at` | `DATETIME(3)` | 否 | - | 过期时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`token`)
- INDEX `idx_plt_platform_session_user` (`platform_user_id`)

物理外键：无

### `plt_platform_user`

中文表备注：平台运营账号表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `username` | `VARCHAR(64)` | 否 | - | 平台账号登录名 |
| `password_hash` | `VARCHAR(128)` | 否 | - | 平台账号密码哈希 |
| `real_name` | `VARCHAR(128)` | 否 | - | 平台账号姓名 |
| `status` | `VARCHAR(16)` | 否 | - | 平台账号状态（ACTIVE-正常/DISABLED-禁用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_plt_platform_user_username` (`username`)

物理外键：无

### `plt_support_grant`

中文表备注：平台限时技术支持授权表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `target_tenant_id` | `BIGINT` | 否 | - | 被授权排查的目标租户ID |
| `granted_by_user_id` | `BIGINT` | 否 | - | 发起授权的租户管理员用户ID |
| `platform_user_id` | `BIGINT` | 是 | - | 获授权的平台运维用户ID（授权使用时回填） |
| `grant_scope` | `VARCHAR(32)` | 否 | - | 授权范围（READ_ONLY-只读/LIMITED_WRITE-受限写入） |
| `reason` | `VARCHAR(512)` | 否 | - | 授权原因 |
| `status` | `VARCHAR(16)` | 否 | - | 授权状态（ACTIVE-生效/REVOKED-已撤销/EXPIRED-已过期） |
| `expires_at` | `DATETIME(3)` | 否 | - | 授权到期时间 |
| `revoked_at` | `DATETIME(3)` | 是 | - | 撤销时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_plt_support_grant_tenant` (`target_tenant_id`, `status`, `expires_at`)

物理外键：无

### `plt_support_session`

中文表备注：平台技术支持临时会话表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `token` | `VARCHAR(96)` | 否 | - | 支持会话令牌 |
| `platform_user_id` | `BIGINT` | 否 | - | 平台运维用户ID |
| `grant_id` | `BIGINT` | 否 | - | 授权单ID |
| `target_tenant_id` | `BIGINT` | 否 | - | 目标租户ID |
| `expires_at` | `DATETIME(3)` | 否 | - | 过期时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`token`)
- INDEX `idx_plt_support_session_grant` (`grant_id`)

物理外键：无

### `plt_tenant`

中文表备注：租户主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_code` | `VARCHAR(64)` | 否 | - | 租户编码 |
| `tenant_name` | `VARCHAR(128)` | 否 | - | 租户名称/车行集团名称 |
| `status` | `VARCHAR(16)` | 否 | - | 租户状态（ACTIVE-正常/SUSPENDED-暂停/EXPIRED-到期） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `logo_url` | `VARCHAR(512)` | 是 | - | 集团标志URL（站内路径或外链，可空） |
| `theme_color` | `VARCHAR(16)` | 是 | - | 集团主题主色（#RRGGBB，可空） |
| `contact_name` | `VARCHAR(64)` | 是 | - | 联系人姓名 |
| `contact_mobile` | `VARCHAR(32)` | 是 | - | 联系人手机号 |
| `plan_id` | `BIGINT` | 是 | - | 套餐ID（逻辑关联 plt_tenant_plan.id） |
| `max_stores` | `INT` | 是 | - | 允许开通门店数上限 |
| `max_users` | `INT` | 是 | - | 允许开通用户数上限 |
| `expired_at` | `DATETIME(3)` | 是 | - | 租户服务到期时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_plt_tenant_code` (`tenant_code`)

物理外键：无

### `plt_tenant_plan`

中文表备注：租户套餐表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `plan_code` | `VARCHAR(64)` | 否 | - | 套餐编码 |
| `plan_name` | `VARCHAR(128)` | 否 | - | 套餐名称 |
| `default_max_stores` | `INT` | 否 | - | 默认门店数上限 |
| `default_max_users` | `INT` | 否 | - | 默认用户数上限 |
| `feature_flags_json` | `JSON` | 是 | - | 功能开关配置JSON |
| `status` | `VARCHAR(16)` | 否 | - | 套餐状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_plt_tenant_plan_code` (`plan_code`)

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
| `client_ip` | `VARCHAR(64)` | 是 | - | 来源客户端IP |
| `trace_id` | `VARCHAR(64)` | 是 | - | 链路追踪ID |
| `changed_fields_json` | `JSON` | 是 | - | 高危变更字段前后对比JSON |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_audit_store_created` (`tenant_id`, `store_id`, `created_at`)
- INDEX `idx_audit_target` (`tenant_id`, `target_type`, `target_id`, `created_at`)
- INDEX `idx_audit_tenant_created` (`tenant_id`, `created_at`)
- INDEX `idx_audit_vin` (`tenant_id`, `vin`, `created_at`)

物理外键：无

### `sys_outbox_event`

中文表备注：事务消息发件箱表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `event_type` | `VARCHAR(64)` | 否 | - | 领域事件类型 |
| `biz_key` | `VARCHAR(128)` | 否 | - | 业务幂等键 |
| `payload_json` | `JSON` | 否 | - | 事件载荷JSON |
| `status` | `VARCHAR(16)` | 否 | - | 发送状态（PENDING-待发送/PROCESSING-发送中/SENT-已发送/DEAD_LETTER-死信） |
| `retry_count` | `INT` | 否 | `0` | 已重试次数 |
| `max_retries` | `INT` | 否 | `5` | 最大重试次数 |
| `next_retry_at` | `DATETIME(3)` | 是 | - | 下次重试时间 |
| `last_error` | `VARCHAR(512)` | 是 | - | 最近一次失败原因 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_sys_outbox_biz` (`tenant_id`, `biz_key`)
- INDEX `idx_sys_outbox_status` (`status`, `next_retry_at`)

物理外键：无

### `sys_permission`

中文表备注：权限项表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `perm_code` | `VARCHAR(128)` | 否 | - | 权限编码 |
| `perm_name` | `VARCHAR(128)` | 否 | - | 权限名称 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `token_version` | `INT` | 否 | `1` | 令牌版本号（递增后旧令牌立即失效） |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `expires_at` | `DATETIME(3)` | 否 | - | 会话过期时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `jti` | `VARCHAR(64)` | 是 | - | 最新 Access Token 的 JTI |
| `refresh_jti` | `VARCHAR(64)` | 是 | - | Refresh Token 的 JTI |
| `refresh_token_hash` | `VARCHAR(128)` | 是 | - | Refresh Token 的 SHA-256 哈希 |
| `refresh_expires_at` | `DATETIME(3)` | 是 | - | Refresh Token 过期时间 |
| `revoked_at` | `DATETIME(3)` | 是 | - | 会话撤销时间（登出或强制踢下线） |
| `last_used_at` | `DATETIME(3)` | 是 | - | 会话最近使用时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`token`)
- INDEX `idx_sys_user_session_active` (`tenant_id`, `user_id`, `revoked_at`)
- INDEX `idx_sys_user_session_refresh` (`tenant_id`, `refresh_jti`)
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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `mobile` | `VARCHAR(256)` | 否 | - | 手机号（AES-256-GCM 密文，兼容历史明文） |
| `id_card_no` | `VARCHAR(256)` | 是 | - | 身份证号（AES-256-GCM 密文，兼容历史明文） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `customer_type` | `VARCHAR(32)` | 否 | `'INDIVIDUAL'` | 客户类型（INDIVIDUAL-个人/ENTERPRISE-企业） |
| `birthday` | `DATE` | 是 | - | 客户生日 |
| `source_store_id` | `BIGINT` | 是 | - | 首次获客门店ID |
| `first_channel_id` | `BIGINT` | 是 | - | 首次获客渠道ID |
| `first_campaign_id` | `BIGINT` | 是 | - | 首次获客活动ID |
| `referrer_customer_id` | `BIGINT` | 是 | - | 转介绍客户ID |
| `do_not_disturb` | `BOOLEAN` | 否 | `FALSE` | 免打扰或退订标记 |
| `mobile_hash` | `VARCHAR(128)` | 是 | - | 手机号 HMAC-SHA256 盲索引（精确查重） |
| `id_card_hash` | `VARCHAR(128)` | 是 | - | 身份证号 HMAC-SHA256 盲索引（精确查重） |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_customer_no` (`tenant_id`, `customer_no`)
- INDEX `idx_mst_customer_first_channel` (`tenant_id`, `first_channel_id`)
- INDEX `idx_mst_customer_id_card_hash` (`tenant_id`, `id_card_hash`)
- INDEX `idx_mst_customer_mobile` (`tenant_id`, `mobile`)
- INDEX `idx_mst_customer_mobile_hash` (`tenant_id`, `mobile_hash`)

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
| `delivered_at` | `DATETIME(3)` | 是 | - | 交车时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `last_service_store_id` | `BIGINT` | 是 | - | 最近一次维保门店ID |
| `last_service_at` | `DATETIME(3)` | 是 | - | 最近一次维保时间 |
| `last_service_mileage_km` | `BIGINT` | 是 | - | 最近一次维保进厂里程（公里） |
| `insurance_expire_at` | `DATE` | 是 | - | 保险到期日期 |
| `first_reg_date` | `DATE` | 是 | - | 首次登记日期 |
| `avg_daily_km` | `DECIMAL(8, 2)` | 是 | - | 推算日均里程（公里） |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_part_spu_code` (`tenant_id`, `spu_code`)
- INDEX `idx_mst_part_spu_brand` (`tenant_id`, `brand_id`, `status`)
- INDEX `idx_mst_part_spu_category` (`tenant_id`, `category_code`, `status`)

物理外键：无

### `mst_store_sku_price`

中文表备注：门店SKU限价与自主定价表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `sku_type` | `VARCHAR(32)` | 否 | - | SKU类型（VEHICLE_SKU-整车SKU/PART_SKU-配件SKU/BUNDLE-组合套餐） |
| `sku_id` | `BIGINT` | 否 | - | SKU主键ID |
| `store_retail_price_cents` | `BIGINT` | 否 | - | 门店零售价（分） |
| `status` | `VARCHAR(32)` | 否 | - | 状态（ACTIVE-生效/INACTIVE-停用） |
| `updated_by` | `BIGINT` | 否 | - | 最后修改人用户ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_store_sku_price_key` (`tenant_id`, `store_id`, `sku_type`, `sku_id`)
- INDEX `idx_mst_store_sku_price_sku` (`tenant_id`, `sku_type`, `sku_id`, `status`)

物理外键：无

### `mst_supplier`

中文表备注：供应商主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `supplier_code` | `VARCHAR(64)` | 否 | - | 供应商编码（租户内唯一） |
| `supplier_name` | `VARCHAR(128)` | 否 | - | 供应商名称 |
| `status` | `VARCHAR(16)` | 否 | - | 供应商状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_supplier_code` (`tenant_id`, `supplier_code`)
- INDEX `idx_mst_supplier_status` (`tenant_id`, `status`)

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_vehicle_spu_code` (`tenant_id`, `spu_code`)
- INDEX `idx_mst_vehicle_spu_brand` (`tenant_id`, `brand_id`, `status`)

物理外键：无

### `mst_warehouse`

中文表备注：仓库主表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 所属门店ID |
| `warehouse_code` | `VARCHAR(64)` | 否 | - | 仓库编码 |
| `warehouse_name` | `VARCHAR(128)` | 否 | - | 仓库名称 |
| `warehouse_type` | `VARCHAR(32)` | 否 | - | 仓库类型（VEHICLE-整车/PART-配件） |
| `address` | `VARCHAR(256)` | 是 | - | 仓库地址 |
| `status` | `VARCHAR(32)` | 否 | - | 状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_mst_warehouse_code` (`tenant_id`, `store_id`, `warehouse_code`)
- INDEX `idx_mst_warehouse_store` (`tenant_id`, `store_id`, `warehouse_type`, `status`)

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
| `finished_at` | `DATETIME(3)` | 是 | - | 完成时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |
| `cancel_reason` | `VARCHAR(512)` | 是 | - | 撤回/取消/驳回原因 |
| `cancelled_by` | `BIGINT` | 是 | - | 撤回/取消/驳回操作人ID |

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
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型（SALES_DISCOUNT/REFUND/VEHICLE_TRANSFER/PURCHASE/SPECIAL_DELIVERY/AFTER_DISCOUNT/STOCK_ADJUST/SKU_CATALOG_CHANGE/HR_PERFORMANCE） |
| `rule_name` | `VARCHAR(128)` | 否 | - | 规则名称 |
| `condition_json` | `JSON` | 是 | - | 条件JSON（如金额阈值/让利比例） |
| `steps_json` | `JSON` | 是 | - | 审批步骤JSON（按序审批角色列表） |
| `priority` | `INT` | 否 | `0` | 优先级 |
| `status` | `VARCHAR(32)` | 否 | - | 状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `acted_at` | `DATETIME(3)` | 是 | - | 审批操作时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `approved_at` | `DATETIME(3)` | 是 | - | 审批通过时间 |
| `expected_arrival_date` | `DATE` | 是 | - | 预计到车日期（在途逾期预警） |
| `completed_at` | `DATETIME(3)` | 是 | - | 全部入库完成时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_purchase_order_no` (`tenant_id`, `po_no`)
- INDEX `idx_veh_purchase_order_approved` (`tenant_id`, `store_id`, `approved_at`)
- INDEX `idx_veh_purchase_order_completed` (`tenant_id`, `store_id`, `completed_at`)
- INDEX `idx_veh_purchase_order_expected_arrival` (`tenant_id`, `store_id`, `expected_arrival_date`)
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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_purchase_item_vin` (`tenant_id`, `vin`)
- INDEX `idx_veh_purchase_item_po` (`tenant_id`, `po_id`)

物理外键：无

### `veh_stocktake_order`

中文表备注：整车库存盲盘单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 盘点门店ID |
| `stocktake_no` | `VARCHAR(64)` | 否 | - | 盲盘单号 |
| `is_blind` | `BOOLEAN` | 否 | `TRUE` | 是否盲盘（隐蔽账面VIN与数量） |
| `book_count` | `INT` | 否 | `0` | 账面车辆数量（盘完前不向盘点人返回） |
| `counted_count` | `INT` | 否 | `0` | 实盘车辆数量 |
| `gain_count` | `INT` | 否 | `0` | 盘盈数量 |
| `loss_count` | `INT` | 否 | `0` | 盘亏数量 |
| `status` | `VARCHAR(32)` | 否 | - | 盘点状态（IN_PROGRESS-盘点中/COMPLETED-已完成/CANCELLED-已取消） |
| `stocktake_date` | `DATE` | 否 | - | 盘点基准日期 |
| `created_by` | `BIGINT` | 否 | - | 创建人用户ID |
| `completed_by` | `BIGINT` | 是 | - | 完成人用户ID |
| `completed_at` | `DATETIME(3)` | 是 | - | 完成时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_stocktake_order_no` (`tenant_id`, `stocktake_no`)
- INDEX `idx_veh_stocktake_order_completed` (`tenant_id`, `store_id`, `completed_at`)
- INDEX `idx_veh_stocktake_order_date` (`tenant_id`, `store_id`, `stocktake_date`)
- INDEX `idx_veh_stocktake_order_store` (`tenant_id`, `store_id`, `status`)

物理外键：无

### `veh_stocktake_order_item`

中文表备注：整车库存盲盘明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 盘点门店ID |
| `stocktake_id` | `BIGINT` | 否 | - | 盲盘单ID |
| `vehicle_unit_id` | `BIGINT` | 是 | - | 账面或实盘对应的车辆单元ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `book_present` | `BOOLEAN` | 否 | - | 是否账面车辆 |
| `counted_present` | `BOOLEAN` | 否 | - | 是否实盘车辆 |
| `diff_type` | `VARCHAR(32)` | 否 | - | 差异类型（MATCH-一致/LOSS-盘亏/GAIN-盘盈） |
| `remark` | `VARCHAR(512)` | 是 | - | 备注 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_veh_stocktake_item_order` (`tenant_id`, `stocktake_id`)
- INDEX `idx_veh_stocktake_item_vin` (`tenant_id`, `vin`)

物理外键：无

### `veh_transfer_order`

中文表备注：整车跨店调拨单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 发起的调出门店ID |
| `transfer_no` | `VARCHAR(64)` | 否 | - | 调拨单号 |
| `from_store_id` | `BIGINT` | 否 | - | 调出门店ID |
| `to_store_id` | `BIGINT` | 否 | - | 调入门店ID |
| `approval_instance_id` | `BIGINT` | 是 | - | 调拨审批实例ID |
| `total_cost_cents` | `BIGINT` | 否 | `0` | 调拨成本总额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 调拨单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/SHIPPED-已发车/RECEIVED-已收车/CANCELLED-已取消） |
| `approved_at` | `DATETIME(3)` | 是 | - | 审批通过时间 |
| `shipped_at` | `DATETIME(3)` | 是 | - | 调出方发车时间 |
| `received_at` | `DATETIME(3)` | 是 | - | 调入方收车时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `created_by` | `BIGINT` | 否 | - | 创建人用户ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_transfer_order_no` (`tenant_id`, `transfer_no`)
- INDEX `idx_veh_transfer_order_approved` (`tenant_id`, `store_id`, `approved_at`)
- INDEX `idx_veh_transfer_order_from` (`tenant_id`, `from_store_id`, `status`)
- INDEX `idx_veh_transfer_order_received` (`tenant_id`, `store_id`, `received_at`)
- INDEX `idx_veh_transfer_order_shipped` (`tenant_id`, `store_id`, `shipped_at`)
- INDEX `idx_veh_transfer_order_to` (`tenant_id`, `to_store_id`, `status`)

物理外键：无

### `veh_transfer_order_item`

中文表备注：整车跨店调拨单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 调出门店ID |
| `transfer_order_id` | `BIGINT` | 否 | - | 调拨单ID |
| `vehicle_unit_id` | `BIGINT` | 否 | - | 整车在库单元ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `vehicle_sku_id` | `BIGINT` | 否 | - | 整车SKU ID |
| `cost_cents` | `BIGINT` | 否 | `0` | 调拨成本（分） |
| `status` | `VARCHAR(32)` | 否 | - | 明细状态（DRAFT-草稿/SHIPPED-已发车/RECEIVED-已收车/CANCELLED-已取消） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_veh_transfer_item_vehicle` (`tenant_id`, `transfer_order_id`, `vin`)
- INDEX `idx_veh_transfer_item_order` (`tenant_id`, `transfer_order_id`)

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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `lock_expire_at` | `DATETIME(3)` | 是 | - | 暂锁超时时间 |
| `inbound_at` | `DATETIME(3)` | 是 | - | 入库时间（库龄起算点） |
| `delivered_at` | `DATETIME(3)` | 是 | - | 交车时间 |
| `version` | `INT` | 否 | `0` | 乐观锁版本号 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `delivered_at` | `DATETIME(3)` | 否 | - | 交车时间 |
| `delivery_approval_id` | `BIGINT` | 是 | - | 放车审批实例ID（逻辑关联 apr_instance.id，用于SPECIAL_DELIVERY例外） |
| `certificate_handed_over` | `BOOLEAN` | 否 | `FALSE` | 合格证是否已移交 |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM，交车时从当前开放账期写入） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sal_delivery_order` (`tenant_id`, `order_id`)
- INDEX `idx_sal_delivery_at` (`tenant_id`, `store_id`, `delivered_at`)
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
| `vehicle_unit_id` | `BIGINT` | 是 | - | 锁定/配车后的VIN车辆单元ID（期货未配车时为空） |
| `vin` | `VARCHAR(32)` | 是 | - | 车架号（期货未配车时为空） |
| `vehicle_sale_price_cents` | `BIGINT` | 否 | - | 整车成交价（分） |
| `paid_amount_cents` | `BIGINT` | 否 | - | 已收金额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 订单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/SIGNED-已签约/DEPOSIT_PAID-已付定金/FULL_PAID-已结清/DELIVERY_APPROVED-放车审批通过/DELIVERED-已交车/REFUNDING-退款中/CANCELLED-已取消） |
| `order_mode` | `VARCHAR(16)` | 否 | `'SPOT'` | 订单模式（SPOT-现车/PRE_ORDER-期货） |
| `payment_method` | `VARCHAR(16)` | 否 | `'FULL'` | 付款方式（FULL-全款/FINANCE-按揭） |
| `finance_approval_file_id` | `BIGINT` | 是 | - | 按揭批复函文件ID（逻辑关联 mst_file_object.id） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `signed_at` | `DATETIME(3)` | 是 | - | 订单签约时间（下单口径） |
| `deposit_paid_at` | `DATETIME(3)` | 是 | - | 定金到账时间 |
| `full_paid_at` | `DATETIME(3)` | 是 | - | 车款结清时间 |
| `delivery_approved_at` | `DATETIME(3)` | 是 | - | 放车审批通过时间 |
| `expected_delivery_date` | `DATE` | 是 | - | 约定交车日期（期货配车/逾期跟进） |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消/退订完成时间 |
| `delivered_at` | `DATETIME(3)` | 是 | - | 交车时间 |
| `lead_id` | `BIGINT` | 是 | - | 关联线索ID |
| `source_channel_id` | `BIGINT` | 是 | - | 成交归因渠道ID |
| `source_campaign_id` | `BIGINT` | 是 | - | 成交归因活动ID |
| `referrer_customer_id` | `BIGINT` | 是 | - | 转介绍客户ID |
| `vehicle_sku_id` | `BIGINT` | 是 | - | 整车SKU ID（期货下单时必填，配车后仍保留） |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_sal_order_no` (`tenant_id`, `order_no`)
- INDEX `idx_sal_order_delivered` (`tenant_id`, `store_id`, `delivered_at`)
- INDEX `idx_sal_order_expected_delivery` (`tenant_id`, `store_id`, `expected_delivery_date`)
- INDEX `idx_sal_order_lead` (`tenant_id`, `lead_id`)
- INDEX `idx_sal_order_signed` (`tenant_id`, `store_id`, `signed_at`)
- INDEX `idx_sal_order_sku` (`tenant_id`, `vehicle_sku_id`, `status`)
- INDEX `idx_sal_order_source_channel` (`tenant_id`, `source_channel_id`, `created_at`)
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
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_sal_order_item_order` (`tenant_id`, `order_id`)

物理外键：无

### `crm_campaign`

中文表备注：市场活动表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID（0表示全集团活动） |
| `campaign_code` | `VARCHAR(64)` | 否 | - | 活动编码（租户内唯一） |
| `campaign_name` | `VARCHAR(128)` | 否 | - | 活动名称 |
| `channel_id` | `BIGINT` | 否 | - | 关联渠道ID |
| `start_at` | `DATETIME(3)` | 是 | - | 活动开始时间 |
| `end_at` | `DATETIME(3)` | 是 | - | 活动结束时间 |
| `budget_cents` | `BIGINT` | 否 | `0` | 活动预算（分） |
| `actual_cost_cents` | `BIGINT` | 否 | `0` | 实际花费（分） |
| `status` | `VARCHAR(16)` | 否 | - | 活动状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_crm_campaign_code` (`tenant_id`, `campaign_code`)
- INDEX `idx_crm_campaign_channel` (`tenant_id`, `channel_id`, `start_at`)

物理外键：无

### `crm_care_rule`

中文表备注：关怀规则表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | `0` | 适用门店ID（0表示租户级默认） |
| `brand_id` | `BIGINT` | 是 | - | 适用品牌ID（NULL表示通用规则） |
| `fuel_type` | `VARCHAR(16)` | 否 | `'ALL'` | 动力类型（ICE/EV/PHEV/ALL） |
| `care_type` | `VARCHAR(32)` | 否 | - | 关怀类型 |
| `trigger_months` | `INT` | 是 | - | 触发月数 |
| `trigger_km` | `INT` | 是 | - | 触发里程（公里） |
| `advance_days` | `INT` | 否 | `0` | 提前天数 |
| `auto_touch_channels_json` | `JSON` | 是 | - | 自动触达渠道JSON（SMS/WECOM_EXTERNAL） |
| `msg_template_code` | `VARCHAR(64)` | 是 | - | 消息模板编码 |
| `freq_limit_days` | `INT` | 否 | `7` | 频控天数 |
| `status` | `VARCHAR(16)` | 否 | - | 规则状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_crm_care_rule_lookup` (`tenant_id`, `store_id`, `care_type`, `status`)

物理外键：无

### `crm_care_task`

中文表备注：关怀任务表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 归属门店ID |
| `task_no` | `VARCHAR(64)` | 否 | - | 关怀任务编号 |
| `rule_id` | `BIGINT` | 是 | - | 关怀规则ID |
| `care_type` | `VARCHAR(32)` | 否 | - | 关怀类型 |
| `cycle_key` | `VARCHAR(64)` | 否 | - | 周期防重键 |
| `customer_id` | `BIGINT` | 否 | - | 客户ID |
| `customer_vehicle_id` | `BIGINT` | 否 | - | 客户车辆档案ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `due_date` | `DATE` | 否 | - | 任务到期日期 |
| `assignee_user_id` | `BIGINT` | 是 | - | 跟进负责人用户ID（可空） |
| `status` | `VARCHAR(32)` | 否 | - | 任务状态（PENDING-待联系/CONTACTED-已联系/APPOINTED-已预约/COMPLETED-已完成/CLOSED-已关闭/SKIPPED-已跳过） |
| `follow_result` | `VARCHAR(512)` | 是 | - | 跟进结果 |
| `appointment_id` | `BIGINT` | 是 | - | 生成的维保预约单ID |
| `completed_at` | `DATETIME(3)` | 是 | - | 任务完成时间 |
| `closed_at` | `DATETIME(3)` | 是 | - | 关闭时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_crm_care_task_cycle` (`tenant_id`, `customer_vehicle_id`, `care_type`, `cycle_key`)
- INDEX `idx_crm_care_task_assignee` (`tenant_id`, `assignee_user_id`, `status`)
- INDEX `idx_crm_care_task_completed` (`tenant_id`, `store_id`, `completed_at`)
- INDEX `idx_crm_care_task_store` (`tenant_id`, `store_id`, `status`, `due_date`)

物理外键：无

### `crm_channel`

中文表备注：获客渠道表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `parent_id` | `BIGINT` | 否 | `0` | 上级渠道ID（0为一级渠道） |
| `channel_level` | `INT` | 否 | - | 渠道层级（1-一级渠道/2-二级渠道） |
| `channel_code` | `VARCHAR(64)` | 否 | - | 渠道编码（租户内唯一） |
| `channel_name` | `VARCHAR(128)` | 否 | - | 渠道名称 |
| `channel_type` | `VARCHAR(32)` | 否 | - | 渠道类型（ONLINE_MEDIA-线上垂媒/SHORT_VIDEO-短视频/WALK_IN-自然进店/REFERRAL-老客转介绍/OFFLINE_EVENT-线下活动/OEM_ASSIGN-厂家下发） |
| `status` | `VARCHAR(16)` | 否 | - | 渠道状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_crm_channel_code` (`tenant_id`, `channel_code`)
- INDEX `idx_crm_channel_parent` (`tenant_id`, `parent_id`, `status`)

物理外键：无

### `crm_lead`

中文表备注：销售线索表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 归属门店ID |
| `lead_no` | `VARCHAR(64)` | 否 | - | 线索编号（租户内唯一） |
| `customer_id` | `BIGINT` | 是 | - | 关联客户ID（可空） |
| `customer_name` | `VARCHAR(128)` | 否 | - | 客户姓名 |
| `mobile` | `VARCHAR(32)` | 否 | - | 客户手机号 |
| `channel_id` | `BIGINT` | 否 | - | 获客渠道ID |
| `campaign_id` | `BIGINT` | 是 | - | 获客活动ID |
| `referrer_customer_id` | `BIGINT` | 是 | - | 转介绍客户ID |
| `intention_vehicle_sku_id` | `BIGINT` | 是 | - | 意向整车SKU ID |
| `intention_level` | `VARCHAR(16)` | 是 | - | 意向级别（H/A/B/C/O/F） |
| `owner_user_id` | `BIGINT` | 否 | - | 跟进顾问用户ID |
| `status` | `VARCHAR(32)` | 否 | - | 线索状态（NEW-新建/FOLLOWING-跟进中/TEST_DRIVEN-已试驾/ORDERED-已成交/LOST-已战败） |
| `is_group_duplicate` | `BOOLEAN` | 否 | `FALSE` | 是否集团撞单 |
| `next_follow_at` | `DATETIME(3)` | 是 | - | 下次跟进时间 |
| `first_followed_at` | `DATETIME(3)` | 是 | - | 首次跟进时间（线索响应 SLA） |
| `last_followed_at` | `DATETIME(3)` | 是 | - | 最近跟进时间（超期未跟进提醒） |
| `converted_at` | `DATETIME(3)` | 是 | - | 成交转化时间 |
| `lost_at` | `DATETIME(3)` | 是 | - | 战败归档时间 |
| `converted_order_id` | `BIGINT` | 是 | - | 转成交的销售订单ID |
| `lost_reason` | `VARCHAR(512)` | 是 | - | 战败原因 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_crm_lead_no` (`tenant_id`, `lead_no`)
- INDEX `idx_crm_lead_channel` (`tenant_id`, `channel_id`, `created_at`)
- INDEX `idx_crm_lead_converted` (`tenant_id`, `store_id`, `converted_at`)
- INDEX `idx_crm_lead_last_followed` (`tenant_id`, `store_id`, `last_followed_at`)
- INDEX `idx_crm_lead_mobile` (`tenant_id`, `mobile`)
- INDEX `idx_crm_lead_next_follow` (`tenant_id`, `store_id`, `next_follow_at`)
- INDEX `idx_crm_lead_store_status` (`tenant_id`, `store_id`, `status`, `next_follow_at`)

物理外键：无

### `crm_lead_follow_up`

中文表备注：线索跟进记录表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `lead_id` | `BIGINT` | 否 | - | 线索ID |
| `operator_id` | `BIGINT` | 否 | - | 跟进人用户ID |
| `follow_type` | `VARCHAR(32)` | 否 | - | 跟进方式（PHONE-电话/WECOM-企业微信/VISIT-到店/TEST_DRIVE-试驾） |
| `content` | `VARCHAR(1024)` | 否 | - | 跟进内容 |
| `next_follow_at` | `DATETIME(3)` | 是 | - | 下次跟进时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_crm_lead_followup_lead` (`tenant_id`, `lead_id`, `created_at`)

物理外键：无

### `crm_processed_event`

中文表备注：CRM已处理事件表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `event_type` | `VARCHAR(64)` | 否 | - | 领域事件类型 |
| `biz_key` | `VARCHAR(128)` | 否 | - | 业务幂等键 |
| `processed_at` | `DATETIME(3)` | 否 | - | 处理完成时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_crm_processed_event_biz` (`tenant_id`, `biz_key`)

物理外键：无

### `crm_service_appointment`

中文表备注：维保预约表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `appt_no` | `VARCHAR(64)` | 否 | - | 预约单号 |
| `care_task_id` | `BIGINT` | 是 | - | 来源关怀任务ID |
| `customer_id` | `BIGINT` | 否 | - | 客户ID |
| `customer_vehicle_id` | `BIGINT` | 否 | - | 客户车辆档案ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `plate_no` | `VARCHAR(32)` | 是 | - | 车牌号 |
| `service_advisor_id` | `BIGINT` | 是 | - | 服务顾问用户ID |
| `appointed_at` | `DATETIME(3)` | 否 | - | 预约到店时间（命名对齐 *_at） |
| `service_type` | `VARCHAR(32)` | 否 | - | 预约服务类型（MAINTENANCE-保养/REPAIR-维修/INSURANCE-保险） |
| `remark` | `VARCHAR(512)` | 是 | - | 备注 |
| `status` | `VARCHAR(32)` | 否 | - | 预约状态（CONFIRMED-已确认/ARRIVED-已到店/CANCELLED-已取消/NO_SHOW-未到店） |
| `reception_id` | `BIGINT` | 是 | - | 到店后转接车环检单ID |
| `arrived_at` | `DATETIME(3)` | 是 | - | 实际到店核销时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_crm_appt_no` (`tenant_id`, `appt_no`)
- INDEX `idx_crm_appt_arrived` (`tenant_id`, `store_id`, `arrived_at`)
- INDEX `idx_crm_appt_store_time` (`tenant_id`, `store_id`, `appointed_at`, `status`)

物理外键：无

### `crm_touch_log`

中文表备注：客户触达记录表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `care_task_id` | `BIGINT` | 是 | - | 关联关怀任务ID |
| `customer_id` | `BIGINT` | 否 | - | 客户ID |
| `customer_vehicle_id` | `BIGINT` | 是 | - | 客户车辆档案ID |
| `channel` | `VARCHAR(32)` | 否 | - | 触达渠道（SMS/WECOM_EXTERNAL/WECHAT_TEMPLATE） |
| `template_code` | `VARCHAR(64)` | 是 | - | 消息模板编码 |
| `content_summary` | `VARCHAR(512)` | 是 | - | 发送内容摘要 |
| `send_status` | `VARCHAR(32)` | 否 | - | 发送状态（QUEUED-排队中/SENT-已发送/DELIVERED-已送达/FAILED-发送失败/BLOCKED_DND-命中免打扰拦截/BLOCKED_FREQ-命中频控拦截） |
| `ext_msg_id` | `VARCHAR(128)` | 是 | - | 第三方消息ID |
| `fail_reason` | `VARCHAR(512)` | 是 | - | 失败或拦截原因 |
| `sent_at` | `DATETIME(3)` | 是 | - | 发送时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_crm_touch_customer` (`tenant_id`, `customer_id`, `sent_at`)
- INDEX `idx_crm_touch_task` (`tenant_id`, `care_task_id`)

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
| `closed_at` | `DATETIME(3)` | 是 | - | 关账时间 |
| `reopened_at` | `DATETIME(3)` | 是 | - | 最近一次反关账时间 |
| `reopen_approval_id` | `BIGINT` | 是 | - | 反关账审批实例ID |
| `reopen_reason` | `VARCHAR(512)` | 是 | - | 反关账原因 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `issued_at` | `DATETIME(3)` | 否 | - | 开票时间（业务发生时间） |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `voided_at` | `DATETIME(3)` | 是 | - | 作废时间 |
| `red_dashed_at` | `DATETIME(3)` | 是 | - | 红冲时间 |
| `invoice_direction` | `VARCHAR(16)` | 否 | `'OUTPUT'` | 发票方向（OUTPUT-销项/INPUT-进项） |
| `original_invoice_id` | `BIGINT` | 是 | - | 原发票记录ID（重开时关联） |
| `provider` | `VARCHAR(64)` | 是 | - | 税控服务商编码 |
| `external_invoice_no` | `VARCHAR(128)` | 是 | - | 外部税控发票号 |
| `archive_ref` | `VARCHAR(512)` | 是 | - | 票面归档引用 |
| `red_flush_reason` | `VARCHAR(512)` | 是 | - | 红冲原因 |
| `action_reason` | `VARCHAR(512)` | 是 | - | 作废或重开原因 |
| `action_period` | `VARCHAR(7)` | 是 | - | 红冲或作废动作账期（YYYY-MM） |
| `external_action_no` | `VARCHAR(128)` | 是 | - | 外部红字或作废凭证号 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_invoice_external_no` (`tenant_id`, `external_invoice_no`)
- INDEX `idx_fin_invoice_biz` (`tenant_id`, `store_id`, `biz_type`, `biz_id`)
- INDEX `idx_fin_invoice_biz_status` (`tenant_id`, `biz_type`, `biz_id`, `status`)
- INDEX `idx_fin_invoice_issued` (`tenant_id`, `store_id`, `issued_at`)
- INDEX `idx_fin_invoice_no` (`tenant_id`, `invoice_no`)
- INDEX `idx_fin_invoice_original` (`tenant_id`, `original_invoice_id`)
- INDEX `idx_fin_invoice_period` (`tenant_id`, `store_id`, `accounting_period`)

物理外键：无

### `fin_payable`

中文表备注：应付单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 应付归属门店ID |
| `payable_no` | `VARCHAR(64)` | 否 | - | 应付单号 |
| `supplier_id` | `BIGINT` | 否 | - | 供应商ID |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型（PART_PURCHASE_RECEIPT-配件采购收货） |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `original_amount_cents` | `BIGINT` | 否 | - | 原始应付金额（分） |
| `adjusted_amount_cents` | `BIGINT` | 否 | - | 退货冲减后应付金额（分） |
| `paid_amount_cents` | `BIGINT` | 否 | `0` | 已付款金额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 应付状态（UNPAID-未付/PARTIAL_PAID-部分付款/PAID-已付清/CLOSED-已关闭） |
| `due_date` | `DATE` | 是 | - | 应付账期到期日（供应商账期预警） |
| `paid_at` | `DATETIME(3)` | 是 | - | 付清时间 |
| `closed_at` | `DATETIME(3)` | 是 | - | 关闭时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_payable_biz` (`tenant_id`, `biz_type`, `biz_id`)
- UNIQUE INDEX `uk_fin_payable_no` (`tenant_id`, `payable_no`)
- INDEX `idx_fin_payable_due` (`tenant_id`, `store_id`, `due_date`)
- INDEX `idx_fin_payable_paid` (`tenant_id`, `store_id`, `paid_at`)
- INDEX `idx_fin_payable_store_status` (`tenant_id`, `store_id`, `status`, `created_at`)

物理外键：无

### `fin_payment_order`

中文表备注：支付单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `pay_order_no` | `VARCHAR(64)` | 否 | - | 支付商户单号 |
| `ar_id` | `BIGINT` | 是 | - | 关联应收单ID（收款时必填） |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型 |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `pay_channel` | `VARCHAR(32)` | 否 | - | 支付渠道（AGG_WECHAT-微信聚合支付/AGG_ALIPAY-支付宝聚合支付/POS-刷卡/BANK_TRANSFER-银行转账/CASH-现金） |
| `amount_cents` | `BIGINT` | 否 | - | 支付金额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 支付状态（INIT-初始化/PAYING-支付中/PENDING_CASHIER_CONFIRM-待出纳复核/SUCCESS-成功/REJECTED-已驳回/FAILED-失败/CLOSED-已关闭） |
| `voucher_note` | `VARCHAR(512)` | 是 | - | 线下转账回单备注 |
| `confirmed_by` | `BIGINT` | 是 | - | 出纳复核人用户ID |
| `confirmed_at` | `DATETIME(3)` | 是 | - | 出纳复核时间 |
| `paid_at` | `DATETIME(3)` | 是 | - | 支付成功时间（区分出纳复核） |
| `expires_at` | `DATETIME(3)` | 是 | - | 支付单超时关闭时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `payable_id` | `BIGINT` | 是 | - | 关联应付单ID |
| `voucher_file_id` | `BIGINT` | 是 | - | 线下回单文件ID |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_payment_order_no` (`tenant_id`, `pay_order_no`)
- INDEX `idx_fin_payment_order_paid` (`tenant_id`, `store_id`, `paid_at`)
- INDEX `idx_fin_payment_order_payable` (`tenant_id`, `payable_id`)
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
| `ar_id` | `BIGINT` | 是 | - | 关联应收单ID（收款时必填） |
| `amount_cents` | `BIGINT` | 否 | - | 交易金额（分） |
| `operator_id` | `BIGINT` | 否 | - | 操作人用户ID |
| `occurred_at` | `DATETIME(3)` | 否 | - | 资金实际发生时间（业务发生时间） |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM） |
| `payable_id` | `BIGINT` | 是 | - | 关联应付单ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_payment_txn_no` (`tenant_id`, `txn_no`)
- INDEX `idx_fin_payment_txn_occurred` (`tenant_id`, `store_id`, `occurred_at`)
- INDEX `idx_fin_payment_txn_payable` (`tenant_id`, `payable_id`)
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
| `due_date` | `DATE` | 是 | - | 应收账期到期日（账龄/逾期统计） |
| `paid_at` | `DATETIME(3)` | 是 | - | 结清时间 |
| `closed_at` | `DATETIME(3)` | 是 | - | 关闭时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_receivable_no` (`tenant_id`, `ar_no`)
- INDEX `idx_fin_receivable_biz` (`tenant_id`, `biz_type`, `biz_id`)
- INDEX `idx_fin_receivable_due` (`tenant_id`, `store_id`, `due_date`)
- INDEX `idx_fin_receivable_paid` (`tenant_id`, `store_id`, `paid_at`)

物理外键：无

### `fin_reconciliation_batch`

中文表备注：日终对账批次表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 对账门店ID |
| `batch_no` | `VARCHAR(64)` | 否 | - | 对账批次号 |
| `pay_channel` | `VARCHAR(32)` | 否 | - | 支付渠道 |
| `bill_date` | `DATE` | 否 | - | 对账账单日期 |
| `channel_count` | `INT` | 否 | `0` | 支付通道账单笔数 |
| `channel_amount_cents` | `BIGINT` | 否 | `0` | 支付通道账单金额（分） |
| `local_count` | `INT` | 否 | `0` | 本地系统账务笔数 |
| `local_amount_cents` | `BIGINT` | 否 | `0` | 本地系统账务金额（分） |
| `diff_count` | `INT` | 否 | `0` | 差异笔数 |
| `status` | `VARCHAR(32)` | 否 | - | 对账状态（MATCHED-一致/HAS_DIFF-有差异/RESOLVED-差异已处理） |
| `resolved_at` | `DATETIME(3)` | 是 | - | 差异全部处理完成时间 |
| `created_by` | `BIGINT` | 否 | - | 生成人用户ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_recon_batch_key` (`tenant_id`, `store_id`, `pay_channel`, `bill_date`)
- UNIQUE INDEX `uk_fin_recon_batch_no` (`tenant_id`, `batch_no`)
- INDEX `idx_fin_recon_batch_resolved` (`tenant_id`, `store_id`, `resolved_at`)
- INDEX `idx_fin_recon_batch_store` (`tenant_id`, `store_id`, `bill_date`, `status`)

物理外键：无

### `fin_reconciliation_diff`

中文表备注：日终对账差异明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 对账门店ID |
| `batch_id` | `BIGINT` | 否 | - | 对账批次ID |
| `diff_type` | `VARCHAR(32)` | 否 | - | 差异类型（CHANNEL_ONLY-仅通道有/LOCAL_ONLY-仅本地有/AMOUNT_MISMATCH-金额不一致） |
| `pay_order_no` | `VARCHAR(64)` | 否 | - | 支付商户单号 |
| `ext_trade_no` | `VARCHAR(128)` | 是 | - | 第三方支付交易号 |
| `channel_amount_cents` | `BIGINT` | 否 | `0` | 通道金额（分） |
| `local_amount_cents` | `BIGINT` | 否 | `0` | 本地金额（分） |
| `handle_status` | `VARCHAR(32)` | 否 | - | 处理状态（OPEN-待处理/RESOLVED-已处理/CLOSED-已关闭） |
| `handle_action` | `VARCHAR(32)` | 是 | - | 处理动作（SUPPLEMENT-长款补单/ADJUST-调账/RESOLVE-核销/CLOSE-关闭） |
| `handle_remark` | `VARCHAR(512)` | 是 | - | 处理备注 |
| `handled_by` | `BIGINT` | 是 | - | 处理人用户ID |
| `handled_at` | `DATETIME(3)` | 是 | - | 处理时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_fin_recon_diff_batch` (`tenant_id`, `batch_id`, `handle_status`)
- INDEX `idx_fin_recon_diff_store` (`tenant_id`, `store_id`, `handle_status`)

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
| `approved_at` | `DATETIME(3)` | 是 | - | 退款审批通过时间 |
| `refunded_at` | `DATETIME(3)` | 是 | - | 退款完成时间 |
| `accounting_period` | `VARCHAR(7)` | 是 | - | 财务入账账期（YYYY-MM，业务时间沿用申请/退款时间） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `biz_type` | `VARCHAR(32)` | 否 | `'VEHICLE_SALES'` | 退款业务类型（VEHICLE_SALES-新车退订/WORK_ORDER-售后反结算） |
| `biz_id` | `BIGINT` | 否 | `0` | 退款业务单据ID |
| `pay_channel` | `VARCHAR(32)` | 否 | `'BANK_TRANSFER'` | 退款支付渠道 |
| `created_by` | `BIGINT` | 否 | `0` | 发起退款申请的用户ID |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_fin_refund_order_no` (`tenant_id`, `refund_no`)
- INDEX `idx_fin_refund_order_biz` (`tenant_id`, `biz_type`, `biz_id`)
- INDEX `idx_fin_refund_order_pay` (`tenant_id`, `orig_pay_order_id`)
- INDEX `idx_fin_refund_order_period` (`tenant_id`, `store_id`, `accounting_period`)
- INDEX `idx_fin_refund_order_refunded` (`tenant_id`, `store_id`, `refunded_at`)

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
| `biz_occurred_at` | `DATETIME(3)` | 否 | - | 业务发生或确认时间 |
| `accounting_period` | `VARCHAR(7)` | 否 | - | 财务入账账期（YYYY-MM） |
| `biz_type` | `VARCHAR(32)` | 是 | - | 业务类型 |
| `biz_id` | `BIGINT` | 是 | - | 业务ID |
| `remark` | `VARCHAR(512)` | 是 | - | 备注 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间（仅落库时间） |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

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
| `signed_at` | `DATETIME(3)` | 是 | - | 签署完成时间 |
| `sent_at` | `DATETIME(3)` | 是 | - | 发起签署时间 |
| `expires_at` | `DATETIME(3)` | 是 | - | 签署截止时间（对应 EXPIRED 状态） |
| `voided_at` | `DATETIME(3)` | 是 | - | 作废时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_ext_esign_contract_no` (`tenant_id`, `contract_no`)
- INDEX `idx_ext_esign_contract_biz` (`tenant_id`, `biz_type`, `biz_id`)
- INDEX `idx_ext_esign_contract_flow` (`tenant_id`, `ext_flow_id`)
- INDEX `idx_ext_esign_contract_signed` (`tenant_id`, `store_id`, `signed_at`)

物理外键：无

### `aft_part_purchase_order`

中文表备注：配件采购订单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 发起门店ID/集团总部门店ID |
| `purchase_scope` | `VARCHAR(32)` | 否 | - | 采购模式（STORE-门店自采/GROUP_CENTRAL-集团集采） |
| `target_store_id` | `BIGINT` | 是 | - | 集团集采直发目标门店ID |
| `source_wo_id` | `BIGINT` | 是 | - | 售后缺件急采关联工单ID |
| `po_no` | `VARCHAR(64)` | 否 | - | 采购单号 |
| `supplier_id` | `BIGINT` | 是 | - | 供应商ID（逻辑关联 mst_supplier.id） |
| `warehouse_id` | `BIGINT` | 否 | - | 入库仓库ID |
| `tax_included_total_cents` | `BIGINT` | 否 | `0` | 含税总金额（分） |
| `freight_cents` | `BIGINT` | 否 | `0` | 运费（分） |
| `status` | `VARCHAR(32)` | 否 | - | 采购单状态（DRAFT-草稿/PENDING_APPROVAL-待审批/APPROVED-已批准/PARTIAL_RECEIVED-部分收货/COMPLETED-已完成/CANCELLED-已取消） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `approved_at` | `DATETIME(3)` | 是 | - | 审批通过时间 |
| `expected_arrival_date` | `DATE` | 是 | - | 预计到货日期 |
| `completed_at` | `DATETIME(3)` | 是 | - | 全部收货完成时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `settlement_owner` | `VARCHAR(32)` | 否 | `'TARGET_STORE'` | 应付归属（GROUP-集团/TARGET_STORE-目标门店） |
| `approval_instance_id` | `BIGINT` | 是 | - | 采购审批实例ID |
| `created_by` | `BIGINT` | 是 | - | 创建人用户ID |
| `freight_allocated_cents` | `BIGINT` | 否 | `0` | 已分摊运费（分） |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_part_po_no` (`tenant_id`, `po_no`)
- INDEX `idx_aft_part_po_approved` (`tenant_id`, `store_id`, `approved_at`)
- INDEX `idx_aft_part_po_completed` (`tenant_id`, `store_id`, `completed_at`)
- INDEX `idx_aft_part_po_expected_arrival` (`tenant_id`, `store_id`, `expected_arrival_date`)
- INDEX `idx_aft_part_po_store` (`tenant_id`, `store_id`, `status`, `created_at`)

物理外键：无

### `aft_part_purchase_order_item`

中文表备注：配件采购单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `po_id` | `BIGINT` | 否 | - | 采购单ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `qty` | `INT` | 否 | - | 采购数量 |
| `received_qty` | `INT` | 否 | `0` | 已收数量 |
| `tax_rate` | `DECIMAL(6, 4)` | 否 | - | 税率 |
| `tax_included_price_cents` | `BIGINT` | 否 | - | 含税单价（分） |
| `tax_excluded_price_cents` | `BIGINT` | 否 | - | 不含税单价（分） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_part_po_item_po` (`tenant_id`, `po_id`)

物理外键：无

### `aft_part_purchase_receipt`

中文表备注：配件采购收货单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 收货门店ID |
| `po_id` | `BIGINT` | 否 | - | 采购单ID |
| `receipt_no` | `VARCHAR(64)` | 否 | - | 收货单号 |
| `goods_tax_included_cents` | `BIGINT` | 否 | - | 实收含税货款（分） |
| `freight_allocated_cents` | `BIGINT` | 否 | `0` | 本次分摊运费（分） |
| `payable_cents` | `BIGINT` | 否 | - | 本次应付金额（分） |
| `received_by` | `BIGINT` | 否 | - | 收货人用户ID |
| `received_at` | `DATETIME(3)` | 否 | - | 收货时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_part_receipt_no` (`tenant_id`, `receipt_no`)
- INDEX `idx_aft_part_receipt_po` (`tenant_id`, `po_id`, `received_at`)
- INDEX `idx_aft_part_receipt_store_received` (`tenant_id`, `store_id`, `received_at`)

物理外键：无

### `aft_part_purchase_receipt_item`

中文表备注：配件采购收货单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 收货门店ID |
| `receipt_id` | `BIGINT` | 否 | - | 收货单ID |
| `po_item_id` | `BIGINT` | 否 | - | 采购单明细ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `qty` | `INT` | 否 | - | 实收数量 |
| `freight_allocated_cents` | `BIGINT` | 否 | `0` | 本行分摊运费（分） |
| `unit_cost_cents` | `BIGINT` | 否 | - | 不含税入库单价含运费分摊（分） |
| `batch_id` | `BIGINT` | 否 | - | 生成FIFO批次ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_part_receipt_item_po_item` (`tenant_id`, `po_item_id`)
- INDEX `idx_aft_part_receipt_item_receipt` (`tenant_id`, `receipt_id`)

物理外键：无

### `aft_part_purchase_return`

中文表备注：配件采购退货单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 发起退货门店ID |
| `po_id` | `BIGINT` | 否 | - | 采购单ID |
| `receipt_id` | `BIGINT` | 否 | - | 来源收货单ID |
| `supplier_id` | `BIGINT` | 否 | - | 供应商ID |
| `return_no` | `VARCHAR(64)` | 否 | - | 采购退货单号 |
| `reason` | `VARCHAR(512)` | 否 | - | 退货原因 |
| `total_payable_reduction_cents` | `BIGINT` | 否 | `0` | 冲减应付金额（分） |
| `returned_at` | `DATETIME(3)` | 否 | - | 退货出库时间（与收货单对称） |
| `created_by` | `BIGINT` | 否 | - | 操作人用户ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_part_return_no` (`tenant_id`, `return_no`)
- INDEX `idx_aft_part_return_po` (`tenant_id`, `po_id`, `created_at`)
- INDEX `idx_aft_part_return_store_returned` (`tenant_id`, `store_id`, `returned_at`)

物理外键：无

### `aft_part_purchase_return_item`

中文表备注：配件采购退货单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 发起退货门店ID |
| `return_id` | `BIGINT` | 否 | - | 退货单ID |
| `receipt_item_id` | `BIGINT` | 否 | - | 原收货明细ID |
| `po_item_id` | `BIGINT` | 否 | - | 采购单明细ID |
| `batch_id` | `BIGINT` | 否 | - | 原入库批次ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `qty` | `INT` | 否 | - | 退货数量 |
| `freight_per_unit_cents` | `BIGINT` | 否 | `0` | 每单位运费分摊（分） |
| `payable_reduction_cents` | `BIGINT` | 否 | - | 本行冲减应付金额（分） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_part_return_item_return` (`tenant_id`, `return_id`)

物理外键：无

### `aft_part_stock`

中文表备注：配件库存汇总表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `warehouse_id` | `BIGINT` | 否 | - | 仓库ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `on_hand_qty` | `INT` | 否 | `0` | 在库总量 |
| `reserved_qty` | `INT` | 否 | `0` | 已预占数量 |
| `available_qty` | `INT` | 否 | `0` | 可用数量 |
| `total_cost_cents` | `BIGINT` | 否 | `0` | 当前 FIFO 批次总成本缓存（分） |
| `min_safety_qty` | `INT` | 否 | `0` | 安全库存下限 |
| `max_safety_qty` | `INT` | 否 | `0` | 安全库存上限 |
| `last_outbound_at` | `DATETIME(3)` | 是 | - | 最近出库时间（呆滞件判定键） |
| `is_frozen` | `BOOLEAN` | 否 | `FALSE` | 是否盘点冻结 |
| `version` | `INT` | 否 | `0` | 乐观锁版本号 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_part_stock` (`tenant_id`, `store_id`, `warehouse_id`, `part_sku_id`)
- INDEX `idx_aft_part_stock_lookup` (`tenant_id`, `part_sku_id`, `available_qty`)
- INDEX `idx_aft_part_stock_outbound` (`tenant_id`, `store_id`, `last_outbound_at`)

物理外键：无

### `aft_part_stock_batch`

中文表备注：配件FIFO批次表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `warehouse_id` | `BIGINT` | 否 | - | 仓库ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `batch_no` | `VARCHAR(64)` | 否 | - | 批次号 |
| `source_type` | `VARCHAR(32)` | 否 | - | 来源类型（PURCHASE_IN/TRANSFER_IN/RETURN_IN/ADJUST_IN） |
| `source_biz_id` | `BIGINT` | 是 | - | 来源业务ID |
| `initial_qty` | `INT` | 否 | - | 初始数量 |
| `remaining_qty` | `INT` | 否 | - | 剩余数量 |
| `unit_cost_cents` | `BIGINT` | 否 | - | 不含税入库单价含运费分摊（分） |
| `received_at` | `DATETIME(3)` | 否 | - | 入库时间（FIFO 排序键） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_part_batch_no` (`tenant_id`, `store_id`, `batch_no`)
- INDEX `idx_aft_part_batch_fifo` (`tenant_id`, `store_id`, `warehouse_id`, `part_sku_id`, `remaining_qty`, `received_at`)

物理外键：无

### `aft_part_stock_txn`

中文表备注：配件库存流水表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `warehouse_id` | `BIGINT` | 否 | - | 仓库ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `batch_id` | `BIGINT` | 否 | - | FIFO批次ID |
| `txn_type` | `VARCHAR(32)` | 否 | - | 流水类型（PURCHASE_IN/PURCHASE_RETURN/WO_ISSUE/WO_RETURN/TRANSFER_OUT/TRANSFER_IN/STOCK_ADJUST） |
| `direction` | `VARCHAR(8)` | 否 | - | 出入方向（IN/OUT） |
| `qty` | `INT` | 否 | - | 数量 |
| `unit_cost_cents` | `BIGINT` | 否 | - | 单位成本（分） |
| `total_cost_cents` | `BIGINT` | 否 | - | 总成本（分） |
| `balance_after_qty` | `INT` | 否 | - | 变动后批次余额数量 |
| `biz_type` | `VARCHAR(32)` | 否 | - | 业务类型 |
| `biz_id` | `BIGINT` | 否 | - | 业务ID |
| `biz_line_id` | `BIGINT` | 是 | - | 业务明细行ID（领退料时关联工单配件明细） |
| `ref_txn_id` | `BIGINT` | 是 | - | 关联原流水ID（退料回冲原领料流水） |
| `biz_no` | `VARCHAR(64)` | 是 | - | 业务单号 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_part_txn_biz` (`tenant_id`, `biz_type`, `biz_id`)
- INDEX `idx_aft_part_txn_sku` (`tenant_id`, `store_id`, `part_sku_id`, `created_at`)

物理外键：无

### `aft_part_stocktake_item`

中文表备注：配件盘点明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `stocktake_id` | `BIGINT` | 否 | - | 盘点单ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `book_qty` | `INT` | 否 | - | 账面数量 |
| `counted_qty` | `INT` | 是 | - | 实盘数量 |
| `diff_qty` | `INT` | 是 | - | 差异数量 |
| `diff_cost_cents` | `BIGINT` | 是 | - | FIFO 核销差异成本（分） |
| `remark` | `VARCHAR(512)` | 是 | - | 备注 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_part_stocktake_item` (`tenant_id`, `stocktake_id`, `part_sku_id`)

物理外键：无

### `aft_part_stocktake_order`

中文表备注：配件盘点单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `stocktake_no` | `VARCHAR(64)` | 否 | - | 盘点单号 |
| `warehouse_id` | `BIGINT` | 否 | - | 仓库ID |
| `scope_type` | `VARCHAR(32)` | 否 | - | 盘点范围（FULL-全盘/CATEGORY-按品类/SPOT-抽盘） |
| `is_blind` | `BOOLEAN` | 否 | `TRUE` | 是否盲盘 |
| `total_diff_cost_cents` | `BIGINT` | 否 | `0` | 盘盈盘亏差异总成本（分） |
| `approval_instance_id` | `BIGINT` | 是 | - | 盘点差异审批实例ID |
| `status` | `VARCHAR(32)` | 否 | - | 盘点单状态（IN_PROGRESS-盘点中/PENDING_APPROVAL-待审批/COMPLETED-已完成/CANCELLED-已取消） |
| `stocktake_date` | `DATE` | 否 | - | 盘点基准日期 |
| `completed_at` | `DATETIME(3)` | 是 | - | 盘点完成时间（与整车盘点命名一致） |
| `approved_at` | `DATETIME(3)` | 是 | - | 盈亏审批通过时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_part_stocktake_no` (`tenant_id`, `stocktake_no`)
- INDEX `idx_aft_part_stocktake_completed` (`tenant_id`, `store_id`, `completed_at`)
- INDEX `idx_aft_part_stocktake_date` (`tenant_id`, `store_id`, `stocktake_date`)
- INDEX `idx_aft_part_stocktake_store` (`tenant_id`, `store_id`, `status`, `created_at`)

物理外键：无

### `aft_part_transfer_order`

中文表备注：配件调拨单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 发起/调出门店ID |
| `transfer_no` | `VARCHAR(64)` | 否 | - | 调拨单号 |
| `from_store_id` | `BIGINT` | 否 | - | 调出门店ID |
| `from_warehouse_id` | `BIGINT` | 否 | - | 调出仓库ID |
| `to_store_id` | `BIGINT` | 否 | - | 调入门店ID |
| `to_warehouse_id` | `BIGINT` | 否 | - | 调入仓库ID |
| `status` | `VARCHAR(32)` | 否 | - | 调拨单状态（DRAFT-草稿/APPROVED-已批准/SHIPPED-已发出/RECEIVED-已收货/CANCELLED-已取消） |
| `total_cost_cents` | `BIGINT` | 否 | `0` | 调拨总成本（分） |
| `approved_at` | `DATETIME(3)` | 是 | - | 审批通过时间 |
| `shipped_at` | `DATETIME(3)` | 是 | - | 调出方发货时间（与整车调拨对称） |
| `received_at` | `DATETIME(3)` | 是 | - | 调入方收货时间（与整车调拨对称） |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_part_transfer_no` (`tenant_id`, `transfer_no`)
- INDEX `idx_aft_part_transfer_received` (`tenant_id`, `store_id`, `received_at`)
- INDEX `idx_aft_part_transfer_shipped` (`tenant_id`, `store_id`, `shipped_at`)
- INDEX `idx_aft_part_transfer_store` (`tenant_id`, `to_store_id`, `status`)

物理外键：无

### `aft_part_transfer_order_item`

中文表备注：配件调拨单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 发起门店ID |
| `transfer_order_id` | `BIGINT` | 否 | - | 调拨单ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID |
| `qty` | `INT` | 否 | - | 申请调拨数量 |
| `shipped_qty` | `INT` | 否 | `0` | 已发货数量 |
| `received_qty` | `INT` | 否 | `0` | 已收货数量 |
| `unit_cost_cents` | `BIGINT` | 否 | `0` | 调出批次单位成本（分） |
| `total_cost_cents` | `BIGINT` | 否 | `0` | 调拨总成本（分） |
| `from_batch_id` | `BIGINT` | 是 | - | 调出源批次ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_part_transfer_item_order` (`tenant_id`, `transfer_order_id`)

物理外键：无

### `aft_reception`

中文表备注：售后接车环检表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `reception_no` | `VARCHAR(64)` | 否 | - | 接车环检单号 |
| `customer_id` | `BIGINT` | 否 | - | 客户ID |
| `customer_vehicle_id` | `BIGINT` | 否 | - | 客户车辆档案ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `plate_no` | `VARCHAR(32)` | 是 | - | 车牌号 |
| `service_advisor_id` | `BIGINT` | 否 | - | 服务顾问用户ID |
| `mileage_km` | `INT` | 是 | - | 进厂里程（公里） |
| `fuel_level_pct` | `INT` | 是 | - | 进厂油量百分比 |
| `ocr_raw_json` | `JSON` | 是 | - | 行驶证/VIN OCR 原始识别结果JSON |
| `inspection_photo_ids_json` | `JSON` | 是 | - | 环检照片文件ID列表JSON |
| `damage_marks_json` | `JSON` | 是 | - | 车身损伤标记JSON |
| `customer_complaint` | `VARCHAR(512)` | 是 | - | 客户故障/需求描述 |
| `status` | `VARCHAR(32)` | 否 | - | 接车单状态（DRAFT-草稿/CONVERTED-已转工单/CANCELLED-已取消） |
| `arrived_at` | `DATETIME(3)` | 否 | - | 客户实际到店时间（默认同创建时间） |
| `converted_at` | `DATETIME(3)` | 是 | - | 转维保工单时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_reception_no` (`tenant_id`, `reception_no`)
- INDEX `idx_aft_reception_arrived` (`tenant_id`, `store_id`, `arrived_at`)
- INDEX `idx_aft_reception_store` (`tenant_id`, `store_id`, `created_at`)
- INDEX `idx_aft_reception_vin` (`tenant_id`, `vin`)

物理外键：无

### `aft_work_order`

中文表备注：售后维保工单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `wo_no` | `VARCHAR(64)` | 否 | - | 工单号 |
| `reception_id` | `BIGINT` | 是 | - | 来源接车环检单ID |
| `orig_wo_id` | `BIGINT` | 是 | - | 返修工单关联的原工单ID |
| `customer_id` | `BIGINT` | 否 | - | 客户ID |
| `customer_vehicle_id` | `BIGINT` | 否 | - | 客户车辆档案ID |
| `vin` | `VARCHAR(32)` | 否 | - | 车架号 |
| `plate_no` | `VARCHAR(32)` | 是 | - | 车牌号 |
| `service_advisor_id` | `BIGINT` | 否 | - | 服务顾问用户ID |
| `repair_type` | `VARCHAR(32)` | 否 | - | 维修类型（MAINTENANCE-保养/REPAIR-维修/ACCIDENT-事故/WARRANTY-索赔/PDI_INSTALL-PDI装潢/REWORK-返修） |
| `is_waiting_parts` | `BOOLEAN` | 否 | `FALSE` | 是否缺件等件 |
| `has_pending_addendum` | `BOOLEAN` | 否 | `FALSE` | 是否有待客户确认的增项 |
| `claim_doc_file_id` | `BIGINT` | 是 | - | 保险定损单/厂家索赔单文件ID |
| `labor_total_cents` | `BIGINT` | 否 | `0` | 工时费合计（分） |
| `part_total_cents` | `BIGINT` | 否 | `0` | 配件费合计（分） |
| `discount_cents` | `BIGINT` | 否 | `0` | 优惠金额（分） |
| `discount_approval_id` | `BIGINT` | 是 | - | 折让审批实例ID（逻辑关联 apr_instance.id） |
| `receivable_total_cents` | `BIGINT` | 否 | `0` | 应收总额（分） |
| `paid_total_cents` | `BIGINT` | 否 | `0` | 已收总额（分） |
| `status` | `VARCHAR(32)` | 否 | - | 工单状态（RECEPTION-接车/ESTIMATED-已估价/DISPATCHED-已派工/IN_REPAIR-维修中/QC_PASSED-质检通过/SETTLED-已结算/CLOSED-已关闭/CANCELLED-已取消） |
| `dispatched_at` | `DATETIME(3)` | 是 | - | 派工时间 |
| `repair_started_at` | `DATETIME(3)` | 是 | - | 开工时间（车间施工工效） |
| `promised_finish_at` | `DATETIME(3)` | 是 | - | 承诺交车时间（客户 SLA） |
| `qc_by` | `BIGINT` | 是 | - | 质检人用户ID |
| `qc_at` | `DATETIME(3)` | 是 | - | 质检时间 |
| `settled_at` | `DATETIME(3)` | 是 | - | 结算完成时间 |
| `closed_at` | `DATETIME(3)` | 是 | - | 工单关闭时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消/作废时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_aft_work_order_no` (`tenant_id`, `wo_no`)
- INDEX `idx_aft_work_order_closed` (`tenant_id`, `store_id`, `closed_at`)
- INDEX `idx_aft_work_order_orig` (`tenant_id`, `orig_wo_id`)
- INDEX `idx_aft_work_order_promised` (`tenant_id`, `store_id`, `promised_finish_at`)
- INDEX `idx_aft_work_order_settled` (`tenant_id`, `store_id`, `settled_at`)
- INDEX `idx_aft_work_order_store_status` (`tenant_id`, `store_id`, `status`, `created_at`)
- INDEX `idx_aft_work_order_vehicle` (`tenant_id`, `customer_vehicle_id`, `created_at`)

物理外键：无

### `aft_work_order_labor`

中文表备注：工单工时明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `wo_id` | `BIGINT` | 否 | - | 工单ID |
| `labor_code` | `VARCHAR(64)` | 否 | - | 工时项目编码 |
| `labor_name` | `VARCHAR(128)` | 否 | - | 工时项目名称 |
| `std_hours` | `DECIMAL(6, 2)` | 否 | - | 标准工时数 |
| `hour_price_cents` | `BIGINT` | 否 | - | 工时单价（分） |
| `discount_cents` | `BIGINT` | 否 | `0` | 折扣金额（分） |
| `amount_cents` | `BIGINT` | 否 | - | 金额（分） |
| `payer_type` | `VARCHAR(32)` | 否 | - | 付费方类型（CUSTOMER-客户/INSURANCE-保险/OEM_WARRANTY-主机厂索赔/STORE_INTERNAL-店内承担） |
| `payer_id` | `BIGINT` | 是 | - | 付费方ID（保险公司或客户ID） |
| `is_addendum` | `BOOLEAN` | 否 | `FALSE` | 是否增项 |
| `addendum_confirmed` | `BOOLEAN` | 否 | `TRUE` | 增项是否已确认 |
| `technician_id` | `BIGINT` | 是 | - | 施工技师用户ID |
| `status` | `VARCHAR(32)` | 否 | `'PENDING'` | 工时明细状态（PENDING-待施工/COMPLETED-已完工） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_wo_labor_wo` (`tenant_id`, `wo_id`, `payer_type`)

物理外键：无

### `aft_work_order_part`

中文表备注：工单配件明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `wo_id` | `BIGINT` | 否 | - | 工单ID |
| `part_sku_id` | `BIGINT` | 否 | - | 配件SKU ID（逻辑关联 mst_part_sku.id） |
| `part_code` | `VARCHAR(64)` | 否 | - | 配件件号快照 |
| `part_name` | `VARCHAR(160)` | 否 | - | 配件名称快照 |
| `req_qty` | `INT` | 否 | - | 申请数 |
| `issued_qty` | `INT` | 否 | `0` | 已领数 |
| `returned_qty` | `INT` | 否 | `0` | 已退数 |
| `sale_price_cents` | `BIGINT` | 否 | - | 销售单价（分） |
| `fifo_cost_total_cents` | `BIGINT` | 否 | `0` | 领料时按 FIFO 批次累计成本（分） |
| `discount_cents` | `BIGINT` | 否 | `0` | 折扣（分） |
| `amount_cents` | `BIGINT` | 否 | - | 金额（分） |
| `payer_type` | `VARCHAR(32)` | 否 | - | 付费方（CUSTOMER/INSURANCE/OEM_WARRANTY/STORE_INTERNAL） |
| `payer_id` | `BIGINT` | 是 | - | 付费方ID |
| `is_addendum` | `BOOLEAN` | 否 | `FALSE` | 是否增项 |
| `addendum_confirmed` | `BOOLEAN` | 否 | `TRUE` | 增项是否已确认 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_wo_part_wo` (`tenant_id`, `wo_id`, `payer_type`)

物理外键：无

### `aft_work_order_reversal`

中文表备注：售后工单反结算记录表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `wo_id` | `BIGINT` | 否 | - | 工单ID |
| `approval_instance_id` | `BIGINT` | 是 | - | 反结算审批实例ID |
| `reason` | `VARCHAR(512)` | 是 | - | 反结算原因 |
| `status` | `VARCHAR(32)` | 否 | - | 反结算状态（PENDING-待审批/APPROVED-已批准/REJECTED-已驳回/CANCELLED-已取消/COMPLETED-已完成） |
| `original_receivable_cents` | `BIGINT` | 否 | `0` | 原应收总额（分） |
| `new_receivable_cents` | `BIGINT` | 否 | `0` | 重结后应收总额（分） |
| `refund_cents` | `BIGINT` | 否 | `0` | 应退客户金额（分） |
| `supplement_cents` | `BIGINT` | 否 | `0` | 应补收金额（分） |
| `invoice_red_flush_note` | `VARCHAR(512)` | 是 | - | 发票红冲/作废凭证说明 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `approved_at` | `DATETIME(3)` | 是 | - | 审批通过时间 |
| `completed_at` | `DATETIME(3)` | 是 | - | 完成时间 |
| `cancelled_at` | `DATETIME(3)` | 是 | - | 取消/驳回时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_aft_wo_reversal_completed` (`tenant_id`, `store_id`, `completed_at`)
- INDEX `idx_aft_wo_reversal_wo` (`tenant_id`, `wo_id`, `created_at`)

物理外键：无

### `ana_daily_aftersales_summary`

中文表备注：每日售后维保与配件经营汇总表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `stat_date` | `DATE` | 否 | - | 统计日期（结算或离厂确认日期） |
| `repair_type` | `VARCHAR(32)` | 否 | - | 维修类型（MAINTENANCE/REPAIR/ACCIDENT/WARRANTY/PDI_INSTALL/REWORK） |
| `visit_count` | `INT` | 否 | `0` | 进厂台次（已结算/关闭工单数） |
| `net_revenue_cents` | `BIGINT` | 否 | `0` | 工单净产值（分） |
| `labor_revenue_cents` | `BIGINT` | 否 | `0` | 工时收入（分） |
| `part_revenue_cents` | `BIGINT` | 否 | `0` | 配件收入（分） |
| `fifo_cost_cents` | `BIGINT` | 否 | `0` | 工单配件FIFO出库成本（分） |
| `direct_margin_cents` | `BIGINT` | 否 | `0` | 售后直接毛利（分） |
| `rework_count` | `INT` | 否 | `0` | 返修工单台次（关联原工单） |
| `reversal_count` | `INT` | 否 | `0` | 已完成反结算次数 |
| `reversal_refund_cents` | `BIGINT` | 否 | `0` | 反结算退款金额（分） |
| `reversal_supplement_cents` | `BIGINT` | 否 | `0` | 反结算补收金额（分） |
| `part_outbound_cost_cents` | `BIGINT` | 否 | `0` | 当日配件出库FIFO成本（分） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_ana_daily_aftersales_grain` (`tenant_id`, `store_id`, `stat_date`, `repair_type`)
- INDEX `idx_ana_daily_aftersales_store_date` (`tenant_id`, `store_id`, `stat_date`)

物理外键：无

### `ana_daily_crm_funnel_summary`

中文表备注：每日CRM获客与留存漏斗汇总表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `stat_date` | `DATE` | 否 | - | 统计日期 |
| `channel_id` | `BIGINT` | 否 | `0` | 二级渠道ID（0表示未分渠道） |
| `campaign_id` | `BIGINT` | 否 | `0` | 市场活动ID（0表示无活动） |
| `new_lead_count` | `INT` | 否 | `0` | 当日新增线索数 |
| `following_lead_count` | `INT` | 否 | `0` | 当日处于跟进中或已试驾的线索数 |
| `visited_lead_count` | `INT` | 否 | `0` | 当日到店试驾线索数 |
| `ordered_lead_count` | `INT` | 否 | `0` | 当日成交线索数 |
| `lost_lead_count` | `INT` | 否 | `0` | 当日战败线索数 |
| `ad_spend_cents` | `BIGINT` | 否 | `0` | 当日渠道活动投放花费（分） |
| `deal_revenue_cents` | `BIGINT` | 否 | `0` | 当日归因成交收入（分） |
| `deal_gross_margin_cents` | `BIGINT` | 否 | `0` | 当日归因交车快照毛利（分） |
| `care_due_count` | `INT` | 否 | `0` | 当日到期关怀任务数 |
| `care_completed_count` | `INT` | 否 | `0` | 当日到期已履约关怀任务数 |
| `care_overdue_count` | `INT` | 否 | `0` | 当日到期未履约逾期任务数 |
| `care_appointed_count` | `INT` | 否 | `0` | 当日到期转预约任务数 |
| `care_appointed_arrived_count` | `INT` | 否 | `0` | 当日到期预约且已到店任务数 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_ana_daily_crm_funnel_grain` (`tenant_id`, `store_id`, `stat_date`, `channel_id`, `campaign_id`)
- INDEX `idx_ana_daily_crm_funnel_store_date` (`tenant_id`, `store_id`, `stat_date`)

物理外键：无

### `ana_daily_inventory_snapshot`

中文表备注：每日整车库存快照表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `snapshot_date` | `DATE` | 否 | - | 快照日期 |
| `brand_id` | `BIGINT` | 否 | `0` | 品牌ID（0表示未分品牌汇总） |
| `spu_id` | `BIGINT` | 否 | `0` | 整车SPU ID（0表示未分车系汇总） |
| `in_transit_count` | `INT` | 否 | `0` | 在途台数 |
| `in_stock_count` | `INT` | 否 | `0` | 可售现车台数 |
| `sales_locked_count` | `INT` | 否 | `0` | 销售锁定台数 |
| `transfer_locked_count` | `INT` | 否 | `0` | 调拨锁定台数 |
| `pdi_passed_count` | `INT` | 否 | `0` | 待交车（PDI合格）台数 |
| `damaged_locked_count` | `INT` | 否 | `0` | 质损隔离台数 |
| `age_0_30_count` | `INT` | 否 | `0` | 库龄0-30天台数 |
| `age_31_60_count` | `INT` | 否 | `0` | 库龄31-60天台数 |
| `age_61_90_count` | `INT` | 否 | `0` | 库龄61-90天台数 |
| `age_90_plus_count` | `INT` | 否 | `0` | 库龄90天以上台数 |
| `cert_pledged_count` | `INT` | 否 | `0` | 合格证质押台数 |
| `stock_purchase_cost_cents` | `BIGINT` | 否 | `0` | 在库采购成本占用总额（分） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_ana_daily_inventory_grain` (`tenant_id`, `store_id`, `snapshot_date`, `brand_id`, `spu_id`)
- INDEX `idx_ana_daily_inventory_store_date` (`tenant_id`, `store_id`, `snapshot_date`)

物理外键：无

### `ana_daily_sales_summary`

中文表备注：每日销售经营汇总表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `stat_date` | `DATE` | 否 | - | 统计日期 |
| `brand_id` | `BIGINT` | 否 | `0` | 品牌ID（0表示未分品牌汇总） |
| `spu_id` | `BIGINT` | 否 | `0` | 整车SPU ID（0表示未分车系汇总） |
| `new_order_count` | `INT` | 否 | `0` | 当日新增订单台数（下单口径，不含草稿） |
| `new_order_amount_cents` | `BIGINT` | 否 | `0` | 当日新增订单金额（分） |
| `signed_contract_count` | `INT` | 否 | `0` | 当日电子签约合同数 |
| `delivery_count` | `INT` | 否 | `0` | 当日交车台数 |
| `delivery_revenue_cents` | `BIGINT` | 否 | `0` | 当日交车成交总额（分） |
| `vehicle_revenue_cents` | `BIGINT` | 否 | `0` | 当日整车收入（分） |
| `derivative_revenue_cents` | `BIGINT` | 否 | `0` | 当日衍生品收入（分，非赠送） |
| `finance_count` | `INT` | 否 | `0` | 当日按揭交车台数 |
| `delivery_cycle_days_sum` | `BIGINT` | 否 | `0` | 当日交车周期合计天数（分子） |
| `delivery_cycle_count` | `INT` | 否 | `0` | 当日交车周期统计台数（分母） |
| `refund_order_count` | `INT` | 否 | `0` | 当日退订订单数 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_ana_daily_sales_grain` (`tenant_id`, `store_id`, `stat_date`, `brand_id`, `spu_id`)
- INDEX `idx_ana_daily_sales_store_date` (`tenant_id`, `store_id`, `stat_date`)

物理外键：无

### `ana_monthly_finance_summary`

中文表备注：月度业务财务汇总表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `accounting_period` | `VARCHAR(7)` | 否 | - | 会计账期（YYYY-MM） |
| `brand_id` | `BIGINT` | 否 | `0` | 品牌ID（0表示未分品牌汇总） |
| `is_internal_transfer` | `BOOLEAN` | 否 | `FALSE` | 是否内部调拨往来（集团合并口径抵消标识） |
| `delivery_count` | `INT` | 否 | `0` | 当期交车台数 |
| `delivery_revenue_cents` | `BIGINT` | 否 | `0` | 当期交车收入（分） |
| `snapshot_cost_cents` | `BIGINT` | 否 | `0` | 交车账期快照成本（分） |
| `snapshot_gross_margin_cents` | `BIGINT` | 否 | `0` | 交车账期快照毛利（分，历史关账后锁定） |
| `dynamic_cost_cents` | `BIGINT` | 否 | `0` | 动态累计成本（分，含跨期返利） |
| `dynamic_gross_margin_cents` | `BIGINT` | 否 | `0` | 动态累计毛利（分） |
| `rebate_deduction_cents` | `BIGINT` | 否 | `0` | 主机厂返利冲减额（分） |
| `negative_margin_count` | `INT` | 否 | `0` | 负毛利台数 |
| `internal_transfer_count` | `INT` | 否 | `0` | 内部调拨往来笔数 |
| `internal_transfer_amount_cents` | `BIGINT` | 否 | `0` | 内部调拨往来金额（分，集团合并口径抵消） |
| `received_cents` | `BIGINT` | 否 | `0` | 当期实收总额（分） |
| `paid_cents` | `BIGINT` | 否 | `0` | 当期实付总额（分） |
| `refund_cents` | `BIGINT` | 否 | `0` | 当期退款总额（分） |
| `penalty_retained_cents` | `BIGINT` | 否 | `0` | 违约金留存（分） |
| `invoice_count` | `INT` | 否 | `0` | 当期开票台数 |
| `invoice_amount_cents` | `BIGINT` | 否 | `0` | 当期开票金额（分） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_ana_monthly_finance_grain` (`tenant_id`, `store_id`, `accounting_period`, `brand_id`, `is_internal_transfer`)
- INDEX `idx_ana_monthly_finance_store_period` (`tenant_id`, `store_id`, `accounting_period`)

物理外键：无

### `hr_attendance_daily`

中文表备注：HR考勤日结表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 归属门店ID快照 |
| `department_id` | `BIGINT` | 否 | - | 归属部门ID快照 |
| `employee_id` | `BIGINT` | 否 | - | 员工ID |
| `work_date` | `DATE` | 否 | - | 考勤日期 |
| `attendance_status` | `VARCHAR(32)` | 否 | - | 考勤状态（NORMAL-正常/LATE-迟到/EARLY_LEAVE-早退/MISSING_CARD-缺卡/ABSENT-旷工/LEAVE-请假/BUSINESS_TRIP-出差/REST-休息） |
| `late_minutes` | `INT` | 否 | `0` | 迟到分钟数 |
| `early_leave_minutes` | `INT` | 否 | `0` | 早退分钟数 |
| `leave_type` | `VARCHAR(32)` | 是 | - | 请假类型（SICK-病假/PERSONAL-事假/ANNUAL-年假/OTHER-其他） |
| `leave_hours` | `DECIMAL(6, 2)` | 否 | `0` | 请假小时数 |
| `overtime_hours` | `DECIMAL(6, 2)` | 否 | `0` | 加班小时数 |
| `work_day_value` | `DECIMAL(4, 2)` | 否 | `1.00` | 出勤折算天数 |
| `source_type` | `VARCHAR(16)` | 否 | - | 来源类型（DINGTALK/WECOM/MANUAL/IMPORT） |
| `raw_snapshot_json` | `JSON` | 是 | - | 外部原始考勤快照JSON |
| `adjust_status` | `VARCHAR(32)` | 否 | `'ORIGINAL'` | 调整状态（ORIGINAL-原始/MANUALLY_ADJUSTED-人工修正） |
| `adjust_reason` | `VARCHAR(512)` | 是 | - | 人工修正原因 |
| `adjusted_by` | `BIGINT` | 是 | - | 修正人用户ID |
| `adjusted_at` | `DATETIME(3)` | 是 | - | 修正时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_hr_attendance_daily_key` (`tenant_id`, `employee_id`, `work_date`)
- INDEX `idx_hr_attendance_daily_dept` (`tenant_id`, `department_id`, `work_date`)
- INDEX `idx_hr_attendance_daily_store` (`tenant_id`, `store_id`, `work_date`)

物理外键：无

### `hr_attendance_period_lock`

中文表备注：HR考勤月度锁定表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 门店ID |
| `period_month` | `VARCHAR(7)` | 否 | - | 考勤月份（YYYY-MM） |
| `lock_status` | `VARCHAR(16)` | 否 | `'OPEN'` | 锁定状态（OPEN-开放/LOCKED-已锁定） |
| `locked_by` | `BIGINT` | 是 | - | 锁定人用户ID |
| `locked_at` | `DATETIME(3)` | 是 | - | 锁定时间 |
| `unlock_reason` | `VARCHAR(512)` | 是 | - | 解锁原因 |
| `unlocked_by` | `BIGINT` | 是 | - | 解锁人用户ID |
| `unlocked_at` | `DATETIME(3)` | 是 | - | 解锁时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_hr_attendance_lock_key` (`tenant_id`, `store_id`, `period_month`)

物理外键：无

### `hr_department`

中文表备注：HR部门组织表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | `0` | 归属门店ID（0表示集团直属部门） |
| `parent_id` | `BIGINT` | 否 | `0` | 父部门ID（0表示顶级部门） |
| `tree_path` | `VARCHAR(512)` | 否 | - | 部门树路径（以/分隔的祖先ID路径） |
| `dept_code` | `VARCHAR(64)` | 否 | - | 部门编码 |
| `dept_name` | `VARCHAR(128)` | 否 | - | 部门名称 |
| `manager_employee_id` | `BIGINT` | 是 | - | 部门负责人员工ID（逻辑关联hr_employee.id） |
| `ext_dept_id` | `VARCHAR(128)` | 是 | - | 外部平台部门ID（钉钉/企微） |
| `sort_order` | `INT` | 否 | `0` | 同级排序号 |
| `status` | `VARCHAR(16)` | 否 | `'ACTIVE'` | 部门状态（ACTIVE-启用/INACTIVE-停用） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_hr_department_code` (`tenant_id`, `dept_code`)
- INDEX `idx_hr_department_ext` (`tenant_id`, `ext_dept_id`)
- INDEX `idx_hr_department_parent` (`tenant_id`, `parent_id`)
- INDEX `idx_hr_department_store` (`tenant_id`, `store_id`, `status`)

物理外键：无

### `hr_employee`

中文表备注：HR员工档案表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 主门店ID |
| `department_id` | `BIGINT` | 否 | - | 主部门ID |
| `user_id` | `BIGINT` | 是 | - | 关联系统账号ID（可空，无登录需求员工为空） |
| `employee_no` | `VARCHAR(64)` | 否 | - | 员工工号（租户内唯一） |
| `employee_name` | `VARCHAR(128)` | 否 | - | 员工姓名 |
| `mobile_masked` | `VARCHAR(32)` | 是 | - | 脱敏手机号 |
| `mobile_encrypted` | `VARCHAR(512)` | 是 | - | 手机号密文（AES-GCM加密） |
| `job_title` | `VARCHAR(128)` | 是 | - | 岗位/职级 |
| `employment_status` | `VARCHAR(16)` | 否 | - | 在职状态（ACTIVE-在职/PROBATION-试用/RESIGNED-离职） |
| `hire_date` | `DATE` | 是 | - | 入职日期 |
| `resign_date` | `DATE` | 是 | - | 离职日期 |
| `ext_user_id` | `VARCHAR(128)` | 是 | - | 外部平台员工ID（钉钉/企微） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_hr_employee_no` (`tenant_id`, `employee_no`)
- INDEX `idx_hr_employee_dept` (`tenant_id`, `department_id`, `employment_status`)
- INDEX `idx_hr_employee_ext` (`tenant_id`, `ext_user_id`)
- INDEX `idx_hr_employee_store` (`tenant_id`, `store_id`, `employment_status`)
- INDEX `idx_hr_employee_user` (`tenant_id`, `user_id`)

物理外键：无

### `hr_ext_sync_config`

中文表备注：HR外部同步配置表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `provider_type` | `VARCHAR(16)` | 否 | - | 外部同步供应商类型（DINGTALK-钉钉/WECOM-企业微信/MANUAL-本地手工） |
| `corp_id` | `VARCHAR(128)` | 是 | - | 企业ID/CorpId |
| `app_key` | `VARCHAR(128)` | 是 | - | 应用Key/AgentId |
| `app_secret_encrypted` | `VARCHAR(1024)` | 是 | - | 应用Secret密文（严禁回显明文） |
| `sync_enabled` | `BOOLEAN` | 否 | `FALSE` | 是否启用自动同步 |
| `auto_sync_cron` | `VARCHAR(64)` | 是 | - | 自动同步Cron表达式 |
| `last_sync_at` | `DATETIME(3)` | 是 | - | 最近一次同步时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_hr_ext_sync_config_tenant` (`tenant_id`)

物理外键：无

### `hr_ext_sync_log`

中文表备注：HR外部同步批次日志表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | `0` | 门店ID（0表示全集团） |
| `provider_type` | `VARCHAR(16)` | 否 | - | 外部同步供应商类型（DINGTALK/WECOM/MANUAL） |
| `sync_type` | `VARCHAR(16)` | 否 | - | 同步类型（ORG-组织员工/ATTENDANCE-考勤） |
| `start_date` | `DATE` | 是 | - | 同步开始日期 |
| `end_date` | `DATE` | 是 | - | 同步结束日期 |
| `status` | `VARCHAR(16)` | 否 | - | 同步状态（RUNNING-执行中/SUCCESS-成功/PARTIAL_SUCCESS-部分成功/FAILED-失败） |
| `total_count` | `INT` | 否 | `0` | 总记录数 |
| `success_count` | `INT` | 否 | `0` | 成功数 |
| `failed_count` | `INT` | 否 | `0` | 失败数 |
| `skipped_adjusted_count` | `INT` | 否 | `0` | 跳过人工修正记录数 |
| `error_summary` | `VARCHAR(1024)` | 是 | - | 错误摘要 |
| `triggered_by` | `VARCHAR(128)` | 否 | - | 触发人/触发方式 |
| `triggered_by_user_id` | `BIGINT` | 是 | - | 触发人用户ID（定时任务为空） |
| `started_at` | `DATETIME(3)` | 否 | - | 开始时间 |
| `finished_at` | `DATETIME(3)` | 是 | - | 结束时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_hr_ext_sync_log_lookup` (`tenant_id`, `provider_type`, `sync_type`, `started_at`)

物理外键：无

### `hr_perf_plan`

中文表备注：HR绩效考核方案表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | `0` | 适用门店ID（0表示集团通用） |
| `department_id` | `BIGINT` | 是 | - | 适用部门ID（NULL表示不限） |
| `job_title` | `VARCHAR(128)` | 是 | - | 适用岗位（NULL表示不限） |
| `plan_code` | `VARCHAR(64)` | 否 | - | 考核方案编码 |
| `plan_name` | `VARCHAR(128)` | 否 | - | 考核方案名称 |
| `period_type` | `VARCHAR(16)` | 否 | - | 考核周期类型（MONTHLY-月度/QUARTERLY-季度） |
| `enable_self_eval` | `BOOLEAN` | 否 | `FALSE` | 是否开启员工自评 |
| `grade_rules_json` | `JSON` | 否 | - | 定档区间JSON（如[{"grade":"S","min":95},...]） |
| `status` | `VARCHAR(16)` | 否 | `'ACTIVE'` | 方案状态（ACTIVE-启用/INACTIVE-停用） |
| `created_by` | `BIGINT` | 是 | - | 创建人用户ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_hr_perf_plan_code` (`tenant_id`, `plan_code`)
- INDEX `idx_hr_perf_plan_scope` (`tenant_id`, `store_id`, `status`)

物理外键：无

### `hr_perf_plan_item`

中文表备注：HR绩效考核方案指标项表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | `0` | 适用门店ID（0表示集团通用） |
| `plan_id` | `BIGINT` | 否 | - | 考核方案ID |
| `item_code` | `VARCHAR(64)` | 否 | - | 指标编码 |
| `item_name` | `VARCHAR(128)` | 否 | - | 指标名称 |
| `source_type` | `VARCHAR(32)` | 否 | - | 指标来源（BIZ_AUTO-业务自动/ATTENDANCE_AUTO-考勤自动/MANUAL-人工打分） |
| `scoring_mode` | `VARCHAR(16)` | 否 | `'WEIGHTED'` | 计分模式（WEIGHTED-加权得分/DEDUCTION-扣分项） |
| `direction` | `VARCHAR(16)` | 否 | `'POSITIVE'` | 指标方向（POSITIVE-正向/NEGATIVE-反向） |
| `weight` | `DECIMAL(6, 2)` | 否 | `0` | 权重百分比（0-100） |
| `default_target` | `DECIMAL(12, 4)` | 是 | - | 默认目标值 |
| `cap_score` | `DECIMAL(8, 2)` | 否 | `120.00` | 封顶分 |
| `deduction_rule_json` | `JSON` | 是 | - | 扣分规则JSON（如{"per_unit":2,"cap":20}） |
| `sort_order` | `INT` | 否 | `0` | 排序号 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_hr_perf_plan_item_plan` (`tenant_id`, `plan_id`)

物理外键：无

### `hr_perf_review`

中文表备注：HR绩效考核单表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 归属门店ID快照 |
| `department_id` | `BIGINT` | 否 | - | 归属部门ID快照 |
| `plan_id` | `BIGINT` | 否 | - | 考核方案ID |
| `period_type` | `VARCHAR(16)` | 否 | - | 考核周期类型（MONTHLY/QUARTERLY） |
| `period_key` | `VARCHAR(16)` | 否 | - | 考核周期键（YYYY-MM或YYYY-Qn） |
| `employee_id` | `BIGINT` | 否 | - | 员工ID |
| `review_no` | `VARCHAR(64)` | 否 | - | 考核单号 |
| `status` | `VARCHAR(32)` | 否 | `'DRAFT'` | 考核单状态（DRAFT-草稿/SELF_EVAL-待自评/MANAGER_EVAL-主管评分/PENDING_APPROVAL-待审批/CONFIRMED-已确认） |
| `approval_instance_id` | `BIGINT` | 是 | - | 定档审批实例ID（逻辑关联apr_instance.id） |
| `self_eval_score` | `DECIMAL(8, 2)` | 是 | - | 员工自评分数 |
| `self_eval_comment` | `VARCHAR(1024)` | 是 | - | 员工自评说明 |
| `system_total_score` | `DECIMAL(8, 2)` | 否 | `0` | 系统计算总分 |
| `system_grade` | `VARCHAR(8)` | 是 | - | 系统定档等级 |
| `final_grade` | `VARCHAR(8)` | 是 | - | 最终定档等级 |
| `calibration_reason` | `VARCHAR(512)` | 是 | - | 校准调整理由 |
| `snapshot_frozen` | `BOOLEAN` | 否 | `FALSE` | 是否已固化快照 |
| `confirmed_at` | `DATETIME(3)` | 是 | - | 定档确认时间 |
| `confirmed_by` | `BIGINT` | 是 | - | 定档确认人用户ID |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_hr_perf_review_key` (`tenant_id`, `employee_id`, `plan_id`, `period_key`)
- UNIQUE INDEX `uk_hr_perf_review_no` (`tenant_id`, `review_no`)
- INDEX `idx_hr_perf_review_employee` (`tenant_id`, `employee_id`, `period_key`)
- INDEX `idx_hr_perf_review_store` (`tenant_id`, `store_id`, `period_key`, `status`)

物理外键：无

### `hr_perf_review_item`

中文表备注：HR绩效考核单明细表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `store_id` | `BIGINT` | 否 | - | 归属门店ID快照 |
| `review_id` | `BIGINT` | 否 | - | 考核单ID |
| `plan_item_id` | `BIGINT` | 否 | - | 考核方案指标项ID |
| `item_code` | `VARCHAR(64)` | 否 | - | 指标编码快照 |
| `item_name` | `VARCHAR(128)` | 否 | - | 指标名称快照 |
| `source_type` | `VARCHAR(32)` | 否 | - | 指标来源（BIZ_AUTO/ATTENDANCE_AUTO/MANUAL） |
| `scoring_mode` | `VARCHAR(16)` | 否 | - | 计分模式（WEIGHTED/DEDUCTION） |
| `direction` | `VARCHAR(16)` | 否 | - | 指标方向（POSITIVE/NEGATIVE） |
| `weight` | `DECIMAL(6, 2)` | 否 | `0` | 权重百分比 |
| `target_value` | `DECIMAL(12, 4)` | 是 | - | 目标值（可在考核单覆写） |
| `actual_value` | `DECIMAL(12, 4)` | 是 | - | 实际值 |
| `score` | `DECIMAL(8, 2)` | 否 | `0` | 指标得分 |
| `cap_score` | `DECIMAL(8, 2)` | 否 | `120.00` | 封顶分 |
| `weighted_score` | `DECIMAL(8, 2)` | 否 | `0` | 加权得分 |
| `deduction_score` | `DECIMAL(8, 2)` | 否 | `0` | 扣分分值 |
| `manual_comment` | `VARCHAR(1024)` | 是 | - | 主管评价/说明 |
| `snapshot_flag` | `BOOLEAN` | 否 | `FALSE` | 是否已固化为快照 |
| `snapshot_value_json` | `JSON` | 是 | - | 快照原始数据JSON |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_hr_perf_review_item_review` (`tenant_id`, `review_id`)

物理外键：无

### `agt_oauth_client`

中文表备注：外部Agent OAuth客户端表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 是 | - | 租户ID（NULL表示全局预注册客户端） |
| `client_id` | `VARCHAR(128)` | 否 | - | OAuth客户端标识（全局唯一） |
| `client_name` | `VARCHAR(128)` | 否 | - | OAuth客户端名称 |
| `client_type` | `VARCHAR(32)` | 否 | - | 客户端类型（PRE_REGISTERED-预注册/DCR-动态注册） |
| `redirect_uris_json` | `JSON` | 否 | - | 允许的回调地址JSON数组 |
| `allowed_scopes` | `VARCHAR(512)` | 否 | - | 允许申请的权限范围（空格分隔） |
| `status` | `VARCHAR(32)` | 否 | - | 客户端状态（ACTIVE-启用/INACTIVE-停用/REVOKED-已撤销） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_agt_oauth_client_client_id` (`client_id`)
- INDEX `idx_agt_oauth_client_tenant` (`tenant_id`, `status`)

物理外键：无

### `agt_oauth_grant`

中文表备注：员工Agent OAuth授权记录表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `user_id` | `BIGINT` | 否 | - | 被委托员工用户ID |
| `client_id` | `VARCHAR(128)` | 否 | - | OAuth客户端标识（逻辑关联agt_oauth_client.client_id） |
| `scopes` | `VARCHAR(512)` | 否 | - | 本次授权权限范围（空格分隔） |
| `allowed_store_ids_json` | `JSON` | 否 | - | 授权门店子集JSON数组 |
| `refresh_token_hash` | `VARCHAR(128)` | 是 | - | Refresh Token哈希（轮换后更新） |
| `status` | `VARCHAR(32)` | 否 | - | 授权状态（ACTIVE-生效/REVOKED-已撤销） |
| `last_used_at` | `DATETIME(3)` | 是 | - | 最近调用时间 |
| `revoked_at` | `DATETIME(3)` | 是 | - | 撤销时间 |
| `expires_at` | `DATETIME(3)` | 是 | - | 授权到期时间 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- UNIQUE INDEX `uk_agt_oauth_grant_refresh` (`refresh_token_hash`)
- INDEX `idx_agt_oauth_grant_client` (`tenant_id`, `client_id`, `status`)
- INDEX `idx_agt_oauth_grant_owner` (`tenant_id`, `user_id`, `status`)

物理外键：无

### `ai_assistant_message`

中文表备注：ERP帮助助手问答消息表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `session_id` | `BIGINT` | 否 | - | 会话ID（逻辑关联ai_assistant_session.id） |
| `user_id` | `BIGINT` | 否 | - | 所属用户ID |
| `role` | `VARCHAR(16)` | 否 | - | 消息角色（USER-用户/ASSISTANT-助手） |
| `content` | `VARCHAR(1000000000)` | 否 | - | 消息内容 |
| `page_path` | `VARCHAR(256)` | 是 | - | 提问页面路径 |
| `references_json` | `JSON` | 是 | - | 参考章节JSON |
| `routes_json` | `JSON` | 是 | - | 授权站内路由JSON |
| `model` | `VARCHAR(128)` | 是 | - | 模型名称 |
| `prompt_tokens` | `INT` | 否 | `0` | 提示Token数 |
| `completion_tokens` | `INT` | 否 | `0` | 生成Token数 |
| `latency_ms` | `INT` | 否 | `0` | 响应耗时（毫秒） |
| `fallback_mode` | `VARCHAR(32)` | 否 | `'LLM'` | 回答模式（LLM-模型/ OFFLINE_SEARCH-离线检索/LLM_ERROR-模型降级） |
| `feedback` | `VARCHAR(16)` | 是 | - | 反馈类型（UP-点赞/DOWN-点踩） |
| `feedback_reason` | `VARCHAR(256)` | 是 | - | 反馈原因 |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_ai_assistant_message_owner` (`tenant_id`, `user_id`, `created_at`)
- INDEX `idx_ai_assistant_message_session` (`tenant_id`, `session_id`, `user_id`, `created_at`)

物理外键：无

### `ai_assistant_session`

中文表备注：ERP帮助助手问答会话表

| 字段 | 类型 | 可空 | 默认值 | 中文注释 |
| --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | - | 主键ID |
| `tenant_id` | `BIGINT` | 否 | - | 租户ID |
| `user_id` | `BIGINT` | 否 | - | 所属用户ID |
| `title` | `VARCHAR(128)` | 否 | - | 会话标题 |
| `last_page_path` | `VARCHAR(256)` | 是 | - | 最近提问页面路径 |
| `message_count` | `INT` | 否 | `0` | 消息条数 |
| `deleted` | `BOOLEAN` | 否 | `FALSE` | 是否逻辑删除（FALSE-未删除/TRUE-已删除） |
| `created_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 创建时间 |
| `extra_json` | `JSON` | 是 | - | 预留扩展JSON（NULL表示未使用） |
| `updated_at` | `DATETIME(3)` | 否 | `CURRENT_TIMESTAMP(3)` | 更新时间 |

索引与约束：

- PRIMARY KEY (`id`)
- INDEX `idx_ai_assistant_session_owner` (`tenant_id`, `user_id`, `deleted`, `updated_at`)

物理外键：无
