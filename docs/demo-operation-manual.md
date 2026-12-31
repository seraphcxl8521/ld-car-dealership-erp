# Demo 操作手册

> 适用版本：Demo 垂直切片（2026-12-30，16 个后端模块 / 97 张表：96 张业务表 + 第三方框架表 `shedlock`）
> 配套文档：[Demo 演示流程](demo-playbook.md)（5 个演示故事、话术、排练清单与 HTML 演示页入口）

本手册回答“怎么启动、怎么点、看到什么、出错怎么办”。演示时讲什么、按什么顺序讲，见 [Demo 演示流程](demo-playbook.md)。

## 1. 演示前检查

在仓库根目录先探测服务状态：

```bash
make demo-status
```

未启动时它会打印 `backend down` 和 `frontend down`（这是探测结果，不是命令报错）；启动后后端应返回 `{"status":"UP"}`，前端应打印 `frontend up on 5173`。任一项未启动，执行：

```bash
make demo-up
```

`make demo-up` 会先校验/构建知识包，通过 `docker-compose.demo.yml`（复用 `deploy/compose/base.yml`）拉起 Docker MySQL 8.0 与 Redis 7（等待健康检查），再执行 `pnpm --dir frontend-admin install --silent` 并启动后端 `8080` 与前端 `5173`；本机需要 Docker，离线环境需要 `frontend-admin/node_modules` 已安装，否则先联网安装依赖或配置可用镜像。启动成功后终端会打印：

```text
Demo ready: http://localhost:5173
Login: tenant 1001 / sales-a1 / demo1234
```

浏览器打开 `http://localhost:5173`。建议使用 Chrome，窗口宽度不小于 1280px。

如果启动日志出现 `Migration checksum mismatch for migration version 1`（通常是本地 `erp_demo` 中残留旧版 Flyway 迁移记录），先从固定种子重置再启动：

```bash
make demo-reset
make demo-up
```

`make demo-reset` 会停止本地 Demo 前后端，并重置 Docker MySQL 中的 `erp_demo` 数据库、清空 Redis DB 0（见 `docker-compose.demo.yml`），不会动仓库里的其他文件；下次启动时 Flyway 重新执行 `V1__demo_init.sql` 种子。详细排障见第 6 节。

需要一次性验证 5 个演示故事并刷新截图与 HTML 演示页时：

```bash
make demo-verify
```

`make demo-verify` 会先停止已有服务、重置 `erp_demo` 数据库并清空 Redis DB 0，再由 Playwright 启动全新前后端串行跑 5 个故事，结束后服务自动退出；随后需要现场演示时再执行 `make demo-up`。该命令要求本机有 Docker、JDK 21、Maven、pnpm 和 Chrome，且能访问本地端口 8080/5173。演示脚本按运行时的当前月和未来预约时间执行，不依赖固定账期。

## 2. 演示账号

统一密码：`demo1234`

租户 A（1001，华东汽车集团）与租户 B（1002，北方汽车集团）共用同一密码。下表列出全部内置演示账号；登录页“演示账号”区域有 9 个快捷按钮（销售、出纳、集团管理员、租户 B 销售、服务顾问、技师、质检员、库管、售后经理），点击只填租户 ID 和账号，不填密码；其余账号需手填。

| 账号 | 租户 ID | 门店范围 | 角色 | 能做什么 / 不能做什么 |
|---|---|---|---|---|
| `sales-a1` | 1001 | A1 旗舰店 | 销售顾问 | 建单、提交线下转账、交车；**不能**采购入库、PDI、出纳复核、看采购底价、看财务分析 |
| `cashier-a1` | 1001 | A1 旗舰店 | 门店财务/出纳 | 出纳复核、关账、日终对账、退款复核、应付/发票、查看财务分析；**不能**建单，也**不能**发起反关账（反关账需 `gfinance-a` 或 `admin-a`） |
| `gm-a1` | 1001 | A1 + A2（可切） | 门店总经理 | 交车特批第一级审批、PDI、赎证/移交；前端可见“采购入库”但后端只允许 `GROUP_ADMIN`/`WAREHOUSE_KEEPER`，实际入库会 403；A2 订单需切到 A2 |
| `gfinance-a` | 1001 | A1/A2/A3（可切） | 集团财务主管 | 交车特批第二级审批、关账/反关账、财务分析；**不能**复核出纳到账 |
| `admin-a` | 1001 | A1/A2/A3（可切） | 集团管理员 | 跨门店切换；采购入库、PDI、建单、提交转账、确认到账、交车、赎证/移交、特批申请 |
| `sales-b1` | 1002 | B1 北方店 | 销售顾问 | 演示租户 B 品牌与数据隔离 |
| `sa-a1` | 1001 | A1 旗舰店 | 服务顾问 | 售后接车、报价、签章、派工、结算、放行；PDI 合格；CRM 关怀任务与预约；经营分析售后视图（成本字段隐藏） |
| `tech-a1` | 1001 | A1 旗舰店 | 维修技师 | 售后开工、完工 |
| `qc-a1` | 1001 | A1 旗舰店 | 质检员 | 售后质检通过；PDI 合格 |
| `parts-a1` | 1001 | A1 旗舰店 | 库管（`WAREHOUSE_KEEPER`） | 整车采购入库、售后 FIFO 发料/退料、配件调拨/盘点/采购；看配件成本；**不能**标记 PDI |
| `aftmgr-a1` | 1001 | A1 旗舰店 | 售后经理 | 售后折让审批、反结算审批、配件调拨/盘点/采购审批 |
| `salesmgr-a1` | 1001 | A1 旗舰店 | 展厅经理（`SALES_MANAGER`） | CRM 线索/渠道 ROI、建单、看采购底价；**不能**标记 PDI |
| `parts-a2` | 1001 | A2 城东店 | A2 库管 | 配件采购、收货、调拨、盘点、赎证 |
| `aftmgr-a2` | 1001 | A2 城东店 | A2 售后经理 | A2 配件采购/调拨/盘点/售后审批 |
| `platform-admin` | 平台账号 | 平台运营端 | 平台管理员 | 平台入口 `/platform/login`：租户开通、套餐、暂停/恢复、技术支持授权 |
| `admin-b1` / `gm-b1` / `gfinance-b` | 1002 | B1/B2（可切） | 集团管理员 / 门店总经理 / 集团财务主管 | 租户 B 管理端全流程与跨店调拨/审批演示 |
| `cashier-b1` / `parts-b1` / `parts-b2` / `aftmgr-b1` | 1002 | B1 / B2 | 门店财务 / 库管 / 售后经理 | 租户 B 收款复核、配件采购/调拨/盘点、售后审批 |
| `sa-b1` / `tech-b1` / `qc-b1` | 1002 | B1 北方店 | 服务顾问 / 技师 / 质检员 | 租户 B 售后接车、施工、质检 |
| `salesmgr-b1` / `hradmin-b` / `storehr-b1` | 1002 | B1 北方店 | 展厅经理 / 人事主管 / 门店人事 | 租户 B CRM 与 HR 演示 |
| `parts-a3` / `sa-a3` / `cashier-a3` | 1001 | A3 城西店 | 库管 / 服务顾问 / 出纳 | A3 门店配件、售后与出纳演示 |
| `sales-a2` | 1001 | A2 城东店 | 销售顾问 | A2 销售订单演示 |
| `disabled-a` / `resigned-a` | 1001 | A1 旗舰店 | 停用/离职账号 | 账号状态演示（不可登录） |

### 2.1 角色与菜单可见性要点

- “采购入库”前端菜单对 `GROUP_ADMIN`、`WAREHOUSE_KEEPER`、`STORE_GM` 显示，但后端入库接口只允许 `GROUP_ADMIN`、`WAREHOUSE_KEEPER`；`gm-a1`（`STORE_GM`）能看到菜单，实际提交会 403，演示入库请用 `parts-a1` 或 `admin-a`。
- “标记 PDI 合格”前端和后端都只允许 `GROUP_ADMIN`、`AFTERSALES_MANAGER`、`QC_INSPECTOR`、`STORE_GM`、`SERVICE_ADVISOR`；`sales-a1`、`parts-a1`、`salesmgr-a1` 看不到入口，也不能通过接口完成 PDI。
- “财务分析”只对 `GROUP_ADMIN`、`GROUP_FINANCE`、`REGION_MANAGER`、`STORE_GM`、`STORE_FINANCE` 显示；`sales-a1` 访问会被拒绝。
- 门店选择器始终显示；`sales-a1`、`cashier-a1`、`sa-a1`、`parts-a1` 只有本店选项，`admin-a`、`gm-a1`、`gfinance-a` 可切换门店。
- 出纳确认到账只允许 `GROUP_ADMIN` 或 `STORE_FINANCE`；`gfinance-a` 虽是 `GROUP_FINANCE`，也不能复核出纳到账。
- 关账允许 `GROUP_ADMIN`、`GROUP_FINANCE`、`STORE_FINANCE`；发起反关账只允许 `GROUP_ADMIN`、`GROUP_FINANCE`，`cashier-a1` 不能发起。

### 2.2 租户品牌演示

- 登录 `sales-a1`（租户 1001）：侧栏显示“华东汽车集团”与蓝色标志，页头显示集团名称，主色 `#1f6feb`。
- 登录 `sales-b1`（租户 1002）：侧栏显示“北方汽车集团”与青绿色标志，主色 `#0f766e`。
- 退出登录后主题色清理、标题恢复为 `LD Car Dealer ERP Demo`。

### 2.3 ERP 帮助助手演示

- 任一租户账号登录后，点击页面顶栏“AI助手”按钮打开右侧抽屉。
- 默认未配置外部模型时走离线知识检索；配置 `ERP_AI_*` 后显示“AI 在线回答”，并在回答中给出当前角色有权限打开的站内跳转卡片。
- 可切换/新建/删除自己的历史会话，并对回答点赞或点踩；无权访问的页面入口不会出现在回答中。

### 2.4 平台运营演示

- 平台入口：`http://localhost:5173/platform/login`，账号 `platform-admin`（密码同统一 demo 密码）。
- 租户管理：`/platform/tenants` 可开通新租户（同时初始化首店、11 个内置角色与集团管理员）、暂停/恢复租户、查看租户详情（配额、授权、平台审计）。
- 套餐管理：`/platform/plans` 新建/启停套餐。
- 技术支持授权：租户管理员（如 `admin-a`，租户 1001）在 `/support-grants` 签发 `READ_ONLY` 授权；平台在 `/platform/support-grants` 点击“只读进入”后以 `IMPERSONATED` 身份只读访问该租户，所有操作写入租户审计；租户撤销后支持会话立即失效（下一次请求返回 401）。

## 3. 核心成交链路操作步骤

对应演示流程的“故事 1”。需要 4 个独立浏览器窗口或无痕窗口：库管、销售、出纳、服务顾问。**不要让多个账号共用一个窗口的 localStorage**，否则登录态会互相覆盖。

### 步骤 1：库管登录并采购入库

1. 打开 `http://localhost:5173`，点击“库管 · A1 店”快捷按钮（或手填租户 `1001`、账号 `parts-a1`、密码 `demo1234``），点击“登录”。
2. 左侧点击“采购入库”。
3. 在“验收入库”区域填写：
   - VIN：使用唯一值，例如 `VIN-DEMO-001`。重复 VIN 会被后端拒绝。
   - 车型 SKU：保持“领克 03 2026 2.0TD 劲Pro / LYNKCO-03-2026”。
   - 采购价：把默认的 `180000` 改为 `145000`（输入框右侧单位为元，即 145,000.00 元），这样后续交车毛利为正。
4. 点击“扫码验收入库”，看到提示：`VIN VIN-DEMO-001 已入库，销售可锁车`。
5. 下方“本店采购单”出现一条状态为“已完成”的采购单。

### 步骤 2：销售建单并锁车

1. 在销售窗口登录 `sales-a1`（租户 1001，A1 旗舰店）。
2. 左侧点击“销售订单”。
3. 在“新建现车订单”区域：
   - 客户：选择“周先生 / 13800001001”。
   - 现车：选择刚入库的 `VIN-DEMO-001`。
   - 成交价：填写 `160000`（输入框右侧单位为元，即 160,000.00 元）。
   - 付款方式：保持“全款”（按揭可作为可加演项）。
4. 点击“建单并锁车”，页面跳转到“订单详情”，提示订单已创建并锁车。
5. 确认“订单与车辆”：订单状态 `SIGNED`（已签约）、车辆状态 `SALES_LOCKED`（已锁车）、PDI `PENDING`（待处理）。
6. 确认“应收与收款”：应收 `¥160,000.00`、已收 `¥0.00`、状态 `UNPAID`（未收款）、未收 `¥160,000.00`。

### 步骤 3：销售提交线下转账

1. 仍在订单详情页，“本次转账金额”默认等于未收金额 `160000` 元。
2. “回单说明”保持默认或改成现场可解释的说明。
3. 点击“提交线下转账收款单”，看到提示：`收款单 ... 已提交，等待出纳复核`。
4. 确认右侧“已收”仍是 `¥0.00`，“未收”仍是 `¥160,000.00`。

### 步骤 4：出纳复核确认到账

1. 在出纳窗口登录 `cashier-a1`（租户 1001，A1 旗舰店）。
2. 左侧点击“出纳复核”，队列中出现刚才的收款单：渠道 `BANK_TRANSFER`、金额 `¥160,000.00`、状态 `PENDING_CASHIER_CONFIRM`（待出纳复核）。
3. 点击“确认到账”，看到提示：`已确认到账，销售订单将推进为已结清`。
4. 收款单从待复核队列消失。

### 步骤 5：服务顾问标记 PDI 合格

1. 回销售窗口刷新“订单详情”，确认订单状态为 `FULL_PAID`（已结清）、应收状态为 `PAID`（已收款）。
2. 在服务顾问窗口登录 `sa-a1`（租户 1001，A1 旗舰店），打开同一订单详情 URL。
3. 点击“标记 PDI 合格”，看到提示：`PDI 已标记为合格`，PDI 状态变为 `PASSED`（已合格）。

### 步骤 6：销售确认交车

1. 回销售窗口刷新订单详情，点击“进入交车确认”。
2. 交车前检查显示：订单状态“已结清”、车辆状态“已锁车”、PDI“已合格”、应收“已收款”、合格证“合格证在店”。
3. 点击“确认交车”，看到“车辆已交付”。
4. 结果页显示：订单状态“已交车”、车辆状态“已交车”、应收“已收款”、合格证“已交证”、客户车辆档案 ID、双口径毛利（快照 / 动态）。
5. 返回销售订单列表，确认该订单状态为“已交车”。

### 步骤 7：租户 B 数据隔离（可选结尾）

1. 在租户 B 窗口登录 `sales-b1`（租户 1002，B1 北方店）。
2. 打开“整车库存”，只能看到 `VIN-LYNKCO-08-001`、`VIN-LYNKCO-08-002`；侧栏为“北方汽车集团”、主题色为青绿。
3. 看不到租户 A 的 `VIN-LYNKCO-03-*`、`VIN-ZEEKR-*`、`VIN-BMW-*`、`VIN-BENZ-*`。

## 4. 专题操作步骤

对应演示流程的故事 2–5。每个专题的完整故事线、话术和截图见 [Demo 演示流程](demo-playbook.md)。

### 4.1 风控与例外（故事 2）

账号：`admin-a`、`gm-a1`、`gfinance-a`，三者都切到 A2 城东店（`admin-a` 切到 A2 后菜单会多出采购入库等全部入口；`gm-a1`、`gfinance-a` 切到 A2 后门店选择器显示“A2 城东店（当前）”）。

1. **基础卡控**：`admin-a` 打开种子订单 `SO-DEMO-SIGNED-001`（订单 ID 7101）的交车页 `/delivery/7101`，点击“确认交车”，被 409 拦截：`PDI must pass before delivery`。回订单详情 `/sales-orders/7101` 点击“标记 PDI 合格”，再回交车页点击“确认交车”，被 409 拦截：`Receivable is not fully paid`。
2. **A2 质押车建单**：`admin-a` 切到 A2 城东店 → 销售订单 → 现车选 `VIN-BMW-325-002`（合格证 `PLEDGED`）、客户吴女士、成交价 `340000` → 建单并锁车 → 订单详情点击“标记 PDI 合格” → 提交线下转账 → 到“出纳复核”确认到账。
3. **特批拦截**：直接打开该订单的交车页，点击“确认交车”，被 409 拦截：`SPECIAL_DELIVERY approval is required before delivery`。
4. **申请特批**：回订单详情，点击“申请交车特批”，提示“特批申请已提交，等待店长与财务审批”，页面出现“交车特批”与两步任务。
5. **第一级审批**：`gm-a1` 切到 A2 城东店，打开同一订单详情，点击“通过当前步骤”，提示“特批已通过当前步骤”。
6. **第二级审批**：`gfinance-a` 切到 A2 城东店，打开同一订单详情，点击“通过当前步骤”，提示“特批已通过当前步骤”，订单状态变为 `DELIVERY_APPROVED`（放车审批通过）。
7. **账期守卫**：`gfinance-a` 打开“账期管理”，找到门店 `1102`、当前月账期（`YYYY-MM`，可用 `date +%Y-%m` 查看）这一行，点击“关账”；`admin-a` 回交车页点击“确认交车”，被 409 拦截：`Accounting period is closed: <当前月>`。若列表尚未出现当前月行，先完成第 2 步 A2 出纳确认到账，系统会自动创建该行。
8. **反关账审批**：`gfinance-a` 在账期管理点击该行“申请反关账”，输入原因（如“演示反关账”），提示“反关账审批已提交”；打开“审批中心”，在“我的待办”找到 `PERIOD_REOPEN` 点击“通过”；回账期管理确认该行状态变为“已反关账”（`REOPENED`）。
9. **交车与合格证登记**：`admin-a` 回交车页点击“确认交车”，交车成功，结果页合格证仍为 `PLEDGED`、未移交；点击“登记合格证已赎回”，再点击“登记合格证已移交车主”，合格证变为 `HANDED_OVER`（已交证）。
10. **双口径毛利**：`gfinance-a` 打开“财务分析”，在“盈利与毛利”切换“交车账期快照毛利 / 动态累计毛利”，打开“集团合并”开关，再依次查看“现金流”“风控敞口”“关账合规”。
11. **单车毛利接口**（页面无入口，可用终端或浏览器开发者工具）：

```bash
CURRENT_PERIOD=$(date +%Y-%m)
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"tenantId":"1001","username":"gfinance-a","password":"demo1234`"}' | jq -r '.data.token')
curl -s "http://localhost:8080/api/finance/vehicle-margin/5001?revenueCents=16000000&deliveryPeriod=${CURRENT_PERIOD}" \
  -H "Authorization: Bearer $TOKEN" | jq '.data'
```

预期：种子车 `5001`（`VIN-LYNKCO-03-001`，采购成本 145,000 元、返利 5,000 元）按当前月查询时返回 `snapshotGrossMarginCents=2000000`（¥20,000.00）、`dynamicGrossMarginCents=2000000`（¥20,000.00）。若交车账期早于成本/返利入账账期，快照只计入已入账部分；若返利晚于交车账期入账 5,000 元，则快照保持 ¥20,000.00、动态变为 ¥25,000.00。不要在日志中保留真实 token。

### 4.2 售后与配件 FIFO（故事 3）

账号：`sa-a1`（接车/报价/签章/派工/结算/放行）、`tech-a1`（开工/完工）、`parts-a1`（FIFO 发料）、`qc-a1`（质检）、`cashier-a1`（确认到账）。

1. `sa-a1` 打开“售后工单”，在“新建接车 / 开单”填写 VIN（如 `VIN-AFT-DEMO-001`）、客户周先生、基础保养工时、原厂机油滤清器 1 个，点击“接车并开单”，进入工单详情。
2. 点击“提交报价”，状态变“已估价”；未签委托书直接点击“派工（需先签章）”，被 409 拦截：`Please complete the after-sales authorization e-sign first`。
3. 点击“发起主委托书”，再点击“模拟签署主委托书”，标签变为“主委托书：已签署”；再点击“派工（需先签章）”，状态变“已派工”。
4. `tech-a1` 打开同一工单详情，点击“技师开工”，状态变“维修中”。
5. `parts-a1` 打开同一工单详情，在配件明细点击“发料”，提示“已按 FIFO 发料 1”；配件明细显示 FIFO 成本，库存流水显示批次与余额。
6. `tech-a1` 在工时明细点击“完工”，提示“工时已完工”。
7. `qc-a1` 打开同一工单详情，点击“质检通过”，状态变“质检通过”。
8. `sa-a1` 点击“拆单结算”，提示“已拆单结算”，应收与收款区域生成客户自费应收（未收款）；点击“提交客户自费线下转账”，提示“已提交，请出纳复核”。
9. `cashier-a1` 在“出纳复核”点击“确认到账”。
10. `sa-a1` 回工单详情，点击“放行离厂”，状态变为 `CLOSED`（已关账）。

### 4.3 CRM 获客与留存（故事 4）

账号：`sales-a1`、`sa-a1`、`salesmgr-a1`。

1. `sales-a1` 打开“CRM 线索”，在“新建线索”填写姓名、11 位手机号，渠道默认“懂车帝”，点击“创建线索”；列表显示新线索，手机号脱敏。若同手机号在其他门店有活跃线索或已成交客户，会提示集团撞单但不阻断建档。
2. 点击该线索“详情”，手机号默认脱敏；点击“查看明文”显示完整号码并写入敏感读审计。
3. 在详情抽屉填写跟进内容，点击“保存跟进”；点击“标记已试驾”，线索状态变为“已试驾”。可继续点击“转销售订单”带入 `leadId`。
4. `sa-a1` 打开“CRM 关怀任务”，找到 `CT-8601`，点击“登记结果”，结果选“已预约”，填写当前时间之后的预约时间（如次日 `10:00:00`；后端会拒绝过去时间），点击“保存”，提示“已登记并创建预约”。
5. 打开“CRM 预约”，可看到新生成的预约；可改约、取消、标记到店，或点击“从预约接车”跳到售后工单页并自动带入预约。
6. 回“CRM 关怀任务”，对 `CT-8601` 点击“触达”并发送：首次短信发送成功（`SENT`）；7 天内再次发送被频控拦截（`BLOCKED_FREQ`）。触达记录表显示状态与拦截原因。
7. `salesmgr-a1` 打开“CRM 渠道 ROI”，查看按渠道/活动的线索数、试驾数、成交数、CPL、CAC；可点击“新增渠道”“新增活动”。

### 4.4 经营与财务分析（故事 5）

账号：`admin-a`、`gfinance-a`、`sales-a1`。

1. `admin-a` 打开“经营分析”：
   - “订单分析”：默认“交车确认口径”；把“统计口径”切为“下单口径”，标题变为“月度趋势（下单口径）”；点击“查看下钻明细”打开订单明细抽屉。
   - “库存分析”：查看库龄分桶与预警（60 / 90 天）、合格证状态分布、超库龄下钻。
   - “售后维保”：查看产值趋势、180 天呆滞件（1 个）、低安全库存预警（1 个）、售后直接毛利；点击“工单下钻”可看到 `WO-DEMO-REWORK-001`。
   - “CRM 获客与留存”：查看线索漏斗、二级渠道带毛利 ROI 排行、关怀任务履约、自售车籍留存三分法；点击“渠道线索下钻”可看到 `LEAD-8301`。
2. `gfinance-a` 打开“财务分析”：
   - “盈利与毛利”：默认 `SNAPSHOT`（交车账期快照毛利）；切换“毛利口径”为“动态累计毛利”，标题变为 `DYNAMIC`；打开“集团合并”开关，出现“已抵消内部往来”提示；可点击“成本构成下钻”。
   - “现金流”：支付渠道分布、待出纳复核在途。
   - “风控敞口”：应收账龄分布、`SPECIAL_DELIVERY` 特批放车敞口。
   - “关账合规”：门店关账矩阵、交车开票率。
3. `sales-a1` 打开“经营分析”：只看到个人视图，没有“库存分析”“售后维保”“导出 CSV”等入口；直接访问 `/analytics/finance` 显示“当前角色不可查看财务分析”，接口返回 403。

## 5. 页面与状态速查

| 页面 | 路由 | 正常操作 | 关键结果 |
|---|---|---|---|
| 工作台 | `/dashboard` | 登录后自动进入 | 显示当前门店、角色与指标卡 |
| 采购入库 | `/purchases` | 录入唯一 VIN、选车型 SKU、填采购价 | 在库台账新增车辆、采购单完成 |
| 整车库存 | `/vehicles` | 查看本店车辆、标记 PDI | PDI 从待处理变已合格/不合格 |
| 整车调拨 | `/vehicle/transfers` | 创建调拨、质损隔离、整车盲盘 | 跨店调拨与盘点流程 |
| 销售订单 | `/sales-orders` | 选客户、现车、填成交价、付款方式 | 建单成功、自动锁车、生成应收 |
| 订单详情 | `/sales-orders/:id` | 标记 PDI、提交转账、申请特批、进入交车 | 应收、订单、车辆状态同步推进 |
| 出纳复核 | `/finance/cashier` | 确认待复核收款单 | 写入实收、应收已收款、订单已结清 |
| 交车确认 | `/delivery/:orderId` | 确认交车、登记合格证赎回/移交 | 车辆已交车、客户车辆档案创建、合格证状态推进 |
| 售后工单 | `/aftersales/work-orders` | 接车开单、报价、签章、派工、发料、增项、折让、质检、结算、放行 | 工单全流程与配件 FIFO 成本 |
| 配件库存/调拨/盘点/采购 | `/aftersales/parts` 等 | 批次、流水、调拨、盘点、采购 | 配件现有量与 FIFO 批次 |
| 应付/发票/账期/退款/对账 | `/finance/payables` 等 | 付款登记、发票红冲/重开、关账/反关账、退款复核、日终对账 | 财务闭环与账期守卫 |
| 审批中心 | `/approvals` | 处理待办、查看我发起的、查看规则（管理员） | 特批、反关账、折让、采购等审批 |
| CRM 线索/关怀/预约/ROI | `/crm/*` | 线索跟进、关怀任务、预约接车、渠道 ROI | 获客与留存闭环 |
| 经营分析/财务分析 | `/analytics/operating`、`/analytics/finance` | 口径切换、下钻、导出 CSV | 经营与财务指标、权限裁剪 |
| 平台运营 | `/platform/tenants`、`/platform/plans`、`/platform/support-grants` | 租户开通、套餐、只读支持授权 | 平台运营闭环 |

常见状态映射（与页面标签一致）：

| 英文状态 | 页面显示 |
|---|---|
| `IN_STOCK` | 在库 |
| `SALES_LOCKED` | 已锁车 |
| `DELIVERED` | 已交车 |
| `SIGNED` | 已签约 |
| `FULL_PAID` | 已结清 |
| `DEPOSIT_PAID` | 已付定金 |
| `DELIVERY_APPROVED` | 放车审批通过 |
| `PENDING` / `PASSED` / `FAILED` | 待处理 / 已合格 / 不合格 |
| `PLEDGED` / `IN_STORE` / `REDEEMED` / `HANDED_OVER` / `NOT_ARRIVED` | 合格证质押 / 合格证在店 / 已赎证 / 已交证 / 合格证未到 |
| `OPEN` / `CLOSED` / `REOPENED` | 开放 / 已关账 / 已反关账 |
| `PENDING_CASHIER_CONFIRM` / `SUCCESS` / `REJECTED` | 待出纳复核 / 已入账 / 已驳回 |
| `UNPAID` / `PAID` | 未收款 / 已收款 |
| `RECEPTION` / `ESTIMATED` / `DISPATCHED` / `IN_REPAIR` / `QC_PASSED` / `SETTLED` / `CLOSED` | 已接车 / 已估价 / 已派工 / 维修中 / 质检通过 / 已结算 / 已关账 |
| `NEW` / `FOLLOWING` / `TEST_DRIVEN` / `ORDERED` / `LOST` | 新建 / 跟进中 / 已试驾 / 已成交 / 已战败 |
| `CONFIRMED` / `ARRIVED` / `NO_SHOW` / `CANCELLED` | 已确认 / 已到店 / 未到店 / 已取消 |
| `SENT` / `BLOCKED_FREQ` / `BLOCKED_DND` | 已发送 / 频控拦截 / 免打扰拦截 |
| `ACTIVE` / `SUSPENDED` / `EXPIRED` | 正常 / 已暂停 / 已到期 |

## 6. 故障排查

### 打不开页面

```bash
make demo-status
```

前端应显示 `frontend up on 5173`，后端应返回 `{"status":"UP"}`。任一项失败：

```bash
tail -n 40 .run/backend.log
tail -n 40 .run/frontend.log
```

### 端口被占用

```bash
lsof -nP -iTCP:8080 -iTCP:5173 -sTCP:LISTEN
```

先执行 `make demo-down`。仍占用时，确认对应进程是否属于本 demo 后再处理，避免误杀其他项目。

### 登录 403 或 401

检查是否使用了对应租户：`sales-a1`、`cashier-a1`、`admin-a`、`sa-a1`、`parts-a1` 等必须用租户 `1001`；`sales-b1` 必须用租户 `1002`。

### 403 `Current role cannot ...`

当前账号没有该动作权限。常见对应：

- 采购入库需要 `GROUP_ADMIN`、`WAREHOUSE_KEEPER`（`sales-a1` 不行；`gm-a1` 菜单可见但后端 403）。
- PDI 需要 `GROUP_ADMIN`、`AFTERSALES_MANAGER`、`QC_INSPECTOR`、`STORE_GM`、`SERVICE_ADVISOR`（`sales-a1`、`parts-a1`、`salesmgr-a1` 不行）。
- 出纳确认到账需要 `GROUP_ADMIN`、`STORE_FINANCE`（`gfinance-a` 不行）。
- 交车需要 `GROUP_ADMIN`、`STORE_FINANCE`、`SALES_CONSULTANT`。
- 特批当前步骤需要对应角色（第一级 `STORE_GM`，第二级 `STORE_FINANCE` 或 `GROUP_FINANCE`），且门店范围匹配；普通销售或集团管理员代批会 403 `Current step requires ...`。

### 403 `Store is outside the current user's data scope`

当前账号没有目标门店范围。`sales-a1`、`cashier-a1`、`sa-a1` 只能在本店；A2/A3 操作使用 `admin-a`、`gm-a1`、`gfinance-a` 并先在右上角门店选择器切换。

### 建单提示 “Vehicle is not available for sale”

该 VIN 已被锁车或已交车。换一台“在库”车辆，或先执行 `make demo-reset` 重置。

### 提示 “Vehicle is not in the current store”

订单/车辆属于其他门店。确认右上角门店选择器与 VIN 归属门店一致。

### 提交转账提示金额超过应收

“本次转账金额”超过了未收金额。刷新订单详情，系统会按未收金额重新初始化。

### 确认到账提示 “Payment order is not waiting for cashier confirmation”

该收款单已被确认或已失败，不能重复确认。刷新出纳队列后重新选择一条“待出纳复核”单。

### 交车提示 “PDI must pass before delivery”

先在“订单详情”或“整车库存”把该车 PDI 标记为合格（使用有 PDI 权限的账号，如 `sa-a1`、`admin-a`、`gm-a1`）。

### 交车提示 “Receivable is not fully paid”

出纳尚未确认到账，或转账金额不足。先完成出纳复核。

### 交车返回 409 `SPECIAL_DELIVERY approval is required`

合格证处于 `PLEDGED` / `NOT_ARRIVED` 或按揭尾款未结清时必须走特批。先在订单详情发起特批；A2 门店订单要先把 `gm-a1`、`gfinance-a` 右上角门店切到 A2，再依次点击“通过当前步骤”；审批通过后重试交车。

### 交车返回 409 `Accounting period is closed: <当前月>`

当前账期已关闭。由 `gfinance-a` 在“账期管理”对对应门店发起“申请反关账”，在“审批中心”通过 `PERIOD_REOPEN` 后重试；反关账后状态为 `REOPENED`。

### 交车返回 409 `Main contract and latest supplement must be signed`

订单缺少已签主合同或最新补充协议。检查 `ext_esign_contract` 对应订单记录。

### 数据库迁移校验失败

本地 `erp_demo` 数据库保存了旧迁移校验和。执行：

```bash
make demo-reset
make demo-up
```

不要手工修改数据库或跳过 Flyway 校验。

### `make demo-up` 或 `make demo-verify` 提示 `pnpm install` 失败（ENOTFOUND / fetch failed）

当前环境无法访问 npm 镜像。先在可联网环境执行 `cd e2e && pnpm install` 与 `cd frontend-admin && pnpm install`，或配置可用镜像后重跑；不要删除 `pnpm-lock.yaml`。

### `make demo-verify` 结束后页面打不开

这是预期行为：`demo-verify` 由 Playwright 托管前后端，跑完即退出。现场演示前执行 `make demo-up`。

## 7. 最近一次验证记录

2026-12-21 在金额输入改为“元”的当次工作区改动上完成：`make verify` 通过；`make demo-verify` 重置 `erp_demo` 数据库与 Redis DB 0 后串行跑通 5 个故事（5 passed，约 1 分钟），生成 5 个离线 HTML 演示页与 57 张故事截图（另有 `apple-style/` 4 张、`tenant-compare/` 2 张历史验收图，共 63 张 PNG）；`make verify-e2e` 22 条回归测试通过（23.1s）。详见 [Demo 演示流程 · 验证记录](demo-playbook.md#10-验证记录) 与 [QUALITY_SCORE.md](QUALITY_SCORE.md)。

> 说明：本次 `make demo-verify` 已按当前文档和日期逻辑重跑并通过；`risk` 与 `analytics` 故事运行期间 Vite 客户端有非阻塞的 `ResizeObserver loop completed with undelivered notifications` 告警，不影响通过结果。

## 8. 演示边界

以下内容不在本轮 demo 中：

- 真实电子签章、支付、OCR、企微/钉钉、OSS、真实短信；当前均为 Demo 桩或模拟签章/支付/税控 provider。
- 移动端页面；`frontend-mobile/` 只有边界说明。
- Outbox 外部通道；当前最小 Outbox 仅用于内部事件分发（Redis 7 已用于 Sa-Token 会话、锁、限流与缓存，见 ADR-018）。
- 完整 RBAC 管理界面、字段级 PII 加密回填、生产级审计归档；`crm_lead.mobile` 仍为明文。
- 完整 MySQL 业务 E2E 尚未全量重跑；当前 97 张表（96 张业务表 + 第三方框架表 `shedlock`）单一 `V1` 基线已由真实 Docker MySQL 8.0（`erp_test`）集成测试校验（见 `docs/QUALITY_SCORE.md`）。
- 平台运营的 `LIMITED_WRITE` 支持写入、平台账号分角色/管理页面、配额全链路拦截（见 `docs/exec-plans/tech-debt-tracker.md` TD-011、TD-012）。
- `demo-promo/scripts/capture-demo.mjs` 仍按旧权限（`sales-a1` 入库/PDI）与旧入库字段 `modelId` 编写，当前无法直接重跑；`demo-promo/out/demo-promo.mp4` 为既有宣传片产物，本次未重渲染。
