# LD Car Dealer ERP Demo

一个可在本机启动的 4S 店 ERP 垂直切片，跑通：

`采购入库 → VIN 在库 → 锁车建单 → 线下转账出纳复核 → PDI 合格 → 交车转档`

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
| `sales-a1` | 1001 | 销售顾问，采购入库、建单、PDI、交车 |
| `cashier-a1` | 1001 | 门店出纳，复核线下转账 |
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

`V1__demo_init.sql` 由 `db/init/common/V1__init_schema.sql` 与 `db/seed/demo/demo_seed.sql` 生成：

```bash
make generate-db-init
make generate-db-schema   # 更新 docs/generated/db-schema.md
```

后续表结构变更从 `V2` 起放入 `db/migration/common/` 或 `db/migration/mysql/`；生产 Profile 不加载 demo 数据。

## 验证

```bash
make verify
make verify-backend
make verify-frontend
make verify-e2e
```

`make verify-e2e` 使用本机 Chrome，由 Playwright 托管前后端，覆盖：

- 销售登录并扫码入库
- 建单锁车
- 销售发起线下转账
- 出纳复核确认到账
- 销售 PDI 合格并交车
- 交车后客户车辆档案写入

## 目录

```text
backend/             8 个 Maven 模块，只包含本切片实际使用的模块
frontend-admin/      Vue 3 + TypeScript + Element Plus
frontend-mobile/     仅保留移动端边界说明
e2e/                 Playwright 主流程测试
deploy/              本地运行说明
docs/                既有产品、架构和流程图文档
```

## 已知边界

- H2 用于本地 demo（MySQL 兼容模式）；MySQL 8.0 目标环境仍需单独执行迁移验证。
- 未接真实电子签章、支付、OCR、企微/钉钉、OSS。
- 未实现售后、CRM、审批引擎、移动端页面；本地 Docker 仿真与双 ECS 生产部署模板已提供，但业务代码尚未接入 Redis / Outbox。
- 字段级 PII 加密、生产级审计归档、完整 RBAC 管理界面不在本轮范围。
