# LD Car Dealer ERP Demo

一个可在本机启动的 4S 店 ERP 垂直切片，跑通：

`采购入库 → VIN 在库 → 锁车建单 → 线下转账出纳复核 → PDI 合格 → 交车转档`

最新版加入 ADR-007 守卫：交车必须校验已签合同、PDI、应收与合格证；支持店长 + 财务双审批的 `SPECIAL_DELIVERY`（按揭尾款 `FINANCE_BALANCE` / 合格证延期 `CERT_DEFERRED`）、会计期间守卫、单车成本账本与双口径毛利、门店品牌授权校验、声明式数据权限，以及 Agent 委托审计字段。

## 本机环境

已使用以下版本验证：

- JDK 21.0.13.1
- Maven 3.10.3
- Node.js 24.16.0
- pnpm 11.22.0

首次使用：

```bash
brew install openjdk@21 maven
```

## 启动

```bash
make demo-up
```

打开 `http://localhost:5173`。

完整演示步骤见 [Demo 操作手册](docs/demo-operation-manual.md)。

默认演示账号：

| 账号 | 租户 | 用途 |
|---|---|---|
| `sales-a1` | 1001 | 销售顾问，建单、发起收款、交车（不可见采购底价，无入库/PDI/赎证权限） |
| `parts-a1` | 1001 | 库管，整车入库、配件采购/调拨/盘点 |
| `sa-a1` | 1001 | 服务顾问，PDI 质检与售后接车 |
| `cashier-a1` | 1001 | 门店出纳，复核线下转账 |
| `gm-a1` | 1001 | 门店总经理，交车特批第一级审批 |
| `gfinance-a` | 1001 | 集团财务主管，交车特批第二级审批 / 关账 / 反关账 |
| `admin-a` | 1001 | 集团管理员，可切换 3 个门店 |
| `sales-b1` | 1002 | 租户 B 销售，用于验证跨租户隔离 |

统一 demo 密码：`demo1234`

停止与重置：

```bash
make demo-down
make demo-reset   # 删除 H2 demo 文件，下次启动重新初始化
```

## 数据库初始化

demo 使用单一初始化基线：

```text
db/init/demo/V1__demo_init.sql      # 公共 schema + demo seed，一次 Flyway 初始化完成
db/init/common/V1__init_schema.sql  # 生产 schema-only 基线
```

`V1__demo_init.sql` 由 `db/init/common/V1__init_schema.sql` 与 `db/seed/demo/demo_seed.sql` 生成。项目尚未上线，ADR-007 所需字段与客户身份证脱敏字段已并入 `V1` 基线（包括 `sys_audit_log.actor_type/delegated_by_user_id`、`sal_order.order_mode/payment_method/finance_approval_file_id` 与 `mst_customer.id_card_no`）；后续模块表结构从 `V2` 起通过迁移脚本演进：

```bash
make generate-db-init
make generate-db-schema   # 更新 docs/generated/db-schema.md
```

后续表结构变更从 `V2` 起放入 `db/migration/common/` 或 `db/migration/mysql/`；生产 Profile 不加载 demo 数据。当前 Demo 种子品牌为领克、极氪、吉利、宝马、奔驰（共 5 个）。`V2` 已加入售后工单与配件 FIFO 表结构，`V3` 为售后 demo seed；`V4`~`V16` 依次加入租户品牌、平台运营、审批引擎、配件采购/应付/发票、CRM 与 demo seed，当前共 72 张表。

租户品牌：`V4__tenant_branding.sql` 为 `plt_tenant` 增加 `logo_url`、`theme_color`，`V5__tenant_branding_demo_seed.sql` 为两个 demo 租户配置各自的集团标志与主题色（1001 华东汽车集团 蓝色 `#1f6feb`，1002 北方汽车集团 青绿 `#0f766e`）；登录后侧栏、页头、`document.title` 与 Element Plus 主色按当前租户生效。

平台运营：`V6__platform.sql` 为 `plt_tenant` 增加联系人/套餐/配额/到期字段并新增 `plt_tenant_plan`、`plt_platform_user`、`plt_platform_session`、`plt_support_grant`、`plt_support_session`、`plt_audit_log`；`V7__platform_demo_seed.sql` 预置 3 个套餐与平台账号 `platform-admin`（统一 demo 密码）。平台入口 `/platform/login`。

CRM 用户运营：`V15__crm.sql` 新建 `crm_channel`、`crm_campaign`、`crm_lead`、`crm_lead_follow_up`、`crm_care_rule`、`crm_care_task`、`crm_touch_log`、`crm_service_appointment`、`crm_processed_event` 与 `sys_outbox_event`，并扩展 `mst_customer`、`mst_customer_vehicle`、`sal_order`（当前共 72 张表）；`V16__crm_demo_seed.sql` 预置渠道、活动、线索、5 类关怀规则、任务与预约。演示账号新增 `salesmgr-a1`（`SALES_MANAGER`，门店 1101），`sa-a1` 复用为服务顾问。

## 验证

```bash
make verify
make verify-backend
make verify-frontend
make verify-e2e
```

`make verify-e2e` 使用本机 Chrome，由 Playwright 托管前后端，覆盖：

- 库管登录并扫码入库
- 销售建单锁车
- 销售发起线下转账
- 出纳复核确认到账
- 服务顾问 PDI 合格，销售确认交车
- 交车后客户车辆档案写入
- 交车合同、PDI、应收与合格证守卫（含特批路径）

## 目录

```text
backend/             12 个 Maven 模块，只包含本切片实际使用的模块
frontend-admin/      Vue 3 + TypeScript + Element Plus
frontend-mobile/     仅保留移动端边界说明
e2e/                 Playwright 主流程测试
deploy/              本地运行说明
docs/                既有产品、架构和流程图文档
```

## 已知边界

- H2 用于本地 demo（MySQL 兼容模式）；MySQL 8.0 目标环境仍需单独执行迁移验证（本轮已在 MySQL 8.0.46 空库验证单一基线）。
- 未接真实电子签章、支付、OCR、企微/钉钉、OSS。
- 售后已提供工单、电子委托书、增项确认、FIFO 发料/退料、折让审批、跨店调拨、配件盘点、反结算、质量返修、结算与配件库存演示；独立 `erp-approval` 审批引擎与审批中心已落地。CRM 已提供线索/跟进/撞单/归因/ROI、5 类关怀任务、demo 触达与 DND/频控、维保预约与到店转接车；最小 Outbox 已落地但仅用于内部事件分发，尚未接入 Redis 或真实外部消息通道。移动端页面仍未实现。
- 字段级 PII 加密、生产级审计归档、完整 RBAC 管理界面不在本轮范围。
