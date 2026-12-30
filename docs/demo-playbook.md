# Demo 演示流程

> 适用版本：Demo 垂直切片（2026-12-30，16 个后端模块 / 97 张表：96 张业务表 + 第三方框架表 `shedlock`）
> 配套文档：[Demo 操作手册](demo-operation-manual.md)（启动、账号、逐步操作、状态速查与故障排查）

本文件回答“给谁讲、讲什么、按什么顺序讲、每步看到什么”。具体点击路径与排障见操作手册；每个故事的实际运行截图与中文流程页见下方“HTML 演示页”。

## 1. 使用说明

- 5 个故事可独立演示，也可按听众拼装。默认开场是 **故事 1 核心成交（约 7 分钟）**；管理层加 **故事 5 经营与财务分析（约 4 分钟）**；财务/风控加 **故事 2 风控与例外（约 8 分钟）**；售后/库管加 **故事 3 售后与配件 FIFO（约 4 分钟）**；市场/销售管理加 **故事 4 CRM 获客与留存（约 4 分钟）**。
- `make demo-verify` 只在开始时重置一次 `erp_demo` 数据库与 Redis DB 0，5 个故事串行共用同一份数据，故事之间不会自动重置；故事 2 会消耗种子车 `VIN-BMW-325-002` 并把 A2 当前月账期关闭后反关账为 `REOPENED`，故事 3/4 会创建新工单/线索。现场每讲一个新故事前，建议先 `make demo-reset && make demo-up`。如果连续讲多个故事，后续故事的指标会包含前序故事新增的数据。
- 演示前请先看“现场排练清单”；每个故事对应一个离线 HTML 演示页，可直接打开给不在现场的人看。

### 故事总览

| 故事 | 听众 | 时长 | 账号 | HTML 演示页 |
|---|---|---|---|---|
| 1 核心成交链路 | 首次接触系统的业务/售前 | 约 7 分钟 | `parts-a1`、`sales-a1`、`cashier-a1`、`sa-a1`、`sales-b1` | [core/index.html](../e2e/demo-screenshots/core/index.html) |
| 2 风控与例外 | 店长、财务、风控 | 约 8 分钟 | `admin-a`、`gm-a1`、`gfinance-a` | [risk/index.html](../e2e/demo-screenshots/risk/index.html) |
| 3 售后与配件 FIFO | 售后经理、库管、服务顾问 | 约 4 分钟 | `sa-a1`、`tech-a1`、`parts-a1`、`qc-a1`、`cashier-a1` | [aftersales/index.html](../e2e/demo-screenshots/aftersales/index.html) |
| 4 CRM 获客与留存 | 销售经理、市场/客服 | 约 4 分钟 | `sales-a1`、`sa-a1`、`salesmgr-a1` | [crm/index.html](../e2e/demo-screenshots/crm/index.html) |
| 5 经营与财务分析 | 老板、财务、运营管理层 | 约 4 分钟 | `admin-a`、`gfinance-a`、`sales-a1` | [analytics/index.html](../e2e/demo-screenshots/analytics/index.html) |

## 2. HTML 演示页

`make demo-verify` 在重置后的 `erp_demo` 演示数据（Docker MySQL 8.0 + Redis 7）上实际运行 5 个故事，生成以下离线单文件 HTML（中文界面、内嵌本次运行截图、无需联网或启动服务即可打开）：

- 故事 1：[e2e/demo-screenshots/core/index.html](../e2e/demo-screenshots/core/index.html)
- 故事 2：[e2e/demo-screenshots/risk/index.html](../e2e/demo-screenshots/risk/index.html)
- 故事 3：[e2e/demo-screenshots/aftersales/index.html](../e2e/demo-screenshots/aftersales/index.html)
- 故事 4：[e2e/demo-screenshots/crm/index.html](../e2e/demo-screenshots/crm/index.html)
- 故事 5：[e2e/demo-screenshots/analytics/index.html](../e2e/demo-screenshots/analytics/index.html)

每个 HTML 包含：故事标题、摘要、听众、建议时长、演示账号列表、按顺序编号的步骤、每步说明与话术提示、内嵌截图与图注。截图原图在同目录的 `*.png`，可单独引用。历史验收图 `e2e/demo-screenshots/apple-style/`、`e2e/demo-screenshots/tenant-compare/` 保留。

故事 1 另提供带中文字幕的操作视频成片（1920×1080、30fps，每个动作 3–5 秒）：由 [demo-video/](../demo-video/README.md) 录制与渲染，产物为 `demo-video/out/story1-core.mp4` 与 `demo-video/story1-core.srt`。

## 3. 故事 1：核心成交链路

- **听众**：首次接触系统的业务与售前听众。
- **时长**：约 7 分钟。
- **账号与窗口**：4 个独立窗口/无痕窗口：`parts-a1`（库管）、`sales-a1`（销售）、`cashier-a1`（出纳）、`sa-a1`（服务顾问）；结尾用 `sales-b1`（租户 1002）对比。
- **前置数据**：重置后的种子数据即可，不需要额外准备。

### 流程与话术

1. **库管登录并采购入库**：`parts-a1` 登录 → 采购入库 → 填唯一 VIN（如 `VIN-DEMO-001`）、车型 SKU 保持领克 03、采购价改为 `145000` → 扫码验收入库 → 提示“已入库，销售可锁车”，采购单“已完成”。
   - 话术：这台车按 VIN 进入门店在库台账，后续销售只能基于在库 VIN 建单，避免无车销售和重复销售。
2. **销售建单并锁车**：`sales-a1` 登录 → 销售订单 → 客户周先生、现车选刚入库的 VIN、成交价 `160000` → 建单并锁车 → 订单详情：订单 `SIGNED`、车辆 `SALES_LOCKED`、PDI `PENDING`、应收 160,000 元未收款。
   - 话术：建单和锁车在同一事务完成，车辆从“在库”变“已锁车”，其他销售不能再锁这台 VIN，同时生成应收单。
3. **销售提交线下转账**：保持默认全额，点击“提交线下转账收款单” → 提示“已提交，等待出纳复核”，已收仍为 0、未收不变。
   - 话术：这是线下公户转账的关键卡控：销售只是制单，未经出纳核对到账不计实收、不推进订单、不放车。
4. **出纳复核确认到账**：`cashier-a1` 登录 → 出纳复核 → 队列出现待复核收款单（`BANK_TRANSFER`、160,000 元）→ 点击“确认到账” → 提示“已确认到账”，队列清空。
   - 话术：出纳确认后才写入不可变实收流水，应收变“已收款”，订单从 `SIGNED` 推进为 `FULL_PAID`。如果此时用销售账号尝试确认到账，后端会返回 403，说明权限边界在服务端。
5. **服务顾问标记 PDI 合格**：回销售窗口刷新，订单“已结清”；`sa-a1` 打开同一订单详情 → 点击“标记 PDI 合格” → 提示“PDI 已标记为合格”。
   - 话术：收款结清不等于可以交车，交车还要求 PDI 合格；这两个条件都由服务端再次校验，不能靠前端点亮按钮。
6. **销售确认交车**：`sales-a1` 刷新订单详情 → 进入交车确认 → 核对订单/车辆/PDI/应收 → 确认交车 → 结果页“车辆已交付”，订单/车辆“已交车”，生成客户车辆档案 ID，并显示双口径毛利。
   - 话术：交车时车辆从 `SALES_LOCKED` 转为 `DELIVERED`，同时按 VIN 创建集团共享客户车辆档案，后续售后接车可直接复用这份车籍。
7. **租户 B 数据隔离**：`sales-b1`（租户 1002）登录 → 整车库存只看到 `VIN-LYNKCO-08-001/002`，侧栏“北方汽车集团”、青绿主题。
   - 话术：租户身份来自服务端会话，不信任前端传入的 tenant_id；租户 B 看不到租户 A 的任何车辆。

### 截图（13 张）

`01-keeper-dashboard`、`02-purchase-filled`、`03-purchase-done`、`04-order-form`、`05-order-detail`、`06-transfer-submitted`、`07-cashier-queue`、`08-cashier-confirmed`、`09-order-paid`、`10-pdi-passed`、`11-delivery-check`、`12-delivery-done`、`13-tenant-b-isolation`，位于 `e2e/demo-screenshots/core/`。

### 常见问题

- `sales-a1` 看不到“采购入库”和“标记 PDI 合格”：这是当前权限设计，分别由 `parts-a1` 和 `sa-a1` 完成。
- 交车毛利为负：入库时采购价保持默认 180000 会高于成交价 160000；演示时把采购价改为 145000。
- 多个账号共用一个窗口导致登录态互相覆盖：每个账号使用独立窗口或无痕窗口。

## 4. 故事 2：风控与例外

- **听众**：店长、财务与风控关注者。
- **时长**：约 8 分钟。
- **账号与窗口**：`admin-a`、`gm-a1`、`gfinance-a`；A2 门店没有专用销售/出纳/服务顾问账号，本故事由 `admin-a` 完成建单、PDI、转账、确认到账、申请特批、交车与赎证/移交，`gm-a1`、`gfinance-a` 负责审批和账期。
- **前置数据**：重置后的种子数据；A2 种子车 `VIN-BMW-325-002`（合格证 `PLEDGED`）；A2 当前月（`YYYY-MM`）账期初始为 `OPEN`。种子只在 `2026-12` 预置账期行，跨月运行时由第 2 步 A2 出纳确认到账自动创建当前月行。

### 流程与话术

1. **基础卡控（PDI 与应收）**：`admin-a` 打开种子订单 7101 的交车页 `/delivery/7101`，点击“确认交车” → 409 `PDI must pass before delivery`；回订单详情点击“标记 PDI 合格”，再回交车页点击“确认交车” → 409 `Receivable is not fully paid`。
   - 话术：前端按钮只是引导，最终由服务端交付守卫校验；未复核不放车、PDI 未合格不交车。
2. **A2 质押车建单并触发特批拦截**：`admin-a` 切到 A2 城东店 → 销售订单 → 现车选 `VIN-BMW-325-002`、客户吴女士、成交价 `340000` → 建单并锁车 → 标记 PDI 合格 → 提交线下转账 → 出纳复核确认到账 → 直接打开交车页点击“确认交车” → 409 `SPECIAL_DELIVERY approval is required before delivery`。
   - 话术：合格证处于 `PLEDGED` / `NOT_ARRIVED` 或按揭尾款未结清时，必须走 `SPECIAL_DELIVERY` 特批；规则是店长 + 财务两级，且按门店范围约束。
3. **申请特批与两级审批**：`admin-a` 在订单详情点击“申请交车特批” → `gm-a1` 切 A2 打开订单详情点击“通过当前步骤” → `gfinance-a` 切 A2 点击“通过当前步骤” → 特批通过，订单 `DELIVERY_APPROVED`。
   - 话术：普通销售或集团管理员代批会被 403 拒绝，说明审批不是“谁都能点通过”，而是按规则角色和门店范围校验。
4. **账期守卫**：`gfinance-a` 在“账期管理”对门店 `1102`、当前月（`YYYY-MM`）账期点击“关账” → `admin-a` 重试交车 → 409 `Accounting period is closed: <当前月>` → `gfinance-a` 点击“申请反关账”并填写原因 → 在“审批中心”通过 `PERIOD_REOPEN` → 账期变为 `REOPENED`。
   - 话术：关账后写动作被 `@PeriodGuard` 拦截；反关账不是直接改状态，而是发起审批、通过后恢复。当前 `PERIOD_REOPEN` 规则是 `GROUP_FINANCE` 单步，允许申请人自审，这是演示种子规则。
5. **交车与合格证登记**：`admin-a` 重试交车成功，结果页合格证仍为 `PLEDGED`、未移交；点击“登记合格证已赎回”，再点击“登记合格证已移交车主”，合格证变为 `HANDED_OVER`。
   - 话术：特批放车时合格证仍保持 `PLEDGED`、`certificate_handed_over=false`；赎回和移交是交车后的独立动作，全程写入审计日志。
6. **双口径毛利与财务分析**：`gfinance-a` 打开“财务分析” → 盈利与毛利默认 `SNAPSHOT`，切换 `DYNAMIC` 并打开“集团合并” → 查看“现金流”“风控敞口”（含 `SPECIAL_DELIVERY` 特批放车敞口）与“关账合规”。
   - 话术：交车账期快照毛利只扣除交车账期及之前已入账成本，历史已关账月份不因后续返利漂移；动态累计毛利包含跨期返利与晚到成本，两者差额就是返利贡献额。
   - 单车毛利当前没有页面入口，用接口 `GET /api/finance/vehicle-margin/5001?revenueCents=16000000&deliveryPeriod=<当前月>` 展示：种子车 5001 在 2026-12 及之后账期查询时，快照与动态均为 ¥20,000.00；若返利晚于交车账期入账（如交车账期 2026-12、返利账期 2027-01，返利 5,000 元），快照保持 ¥20,000.00、动态变为 ¥25,000.00。

### 截图（16 张）

`01-pdi-guard`、`02-receivable-guard`、`03-a2-order`、`04-special-delivery-guard`、`05-special-requested`、`06-gm-approved`、`07-finance-approved`、`08-period-closed`、`09-period-guard`、`10-reopen-requested`、`11-period-reopened`、`12-delivered-pledged`、`13-cert-handover`、`14-finance-profit`、`15-finance-dynamic`、`16-finance-risk`，位于 `e2e/demo-screenshots/risk/`。

### 常见问题

- 门店选择器选项显示“门店 1102 / 门店 1103”而不是店名：当前 `AdminLayout.vue` 只给当前门店拼店名；按 ID 选择即可，选中后显示“A2 城东店（当前）”。
- `gfinance-a` 不能确认出纳到账：出纳复核只允许 `GROUP_ADMIN` / `STORE_FINANCE`，A2 场景由 `admin-a` 确认。
- 关账失败提示有待出纳复核或 OPEN 对账差异：先确认 A2 刚才的收款单已确认到账，且没有未处理的对账差异。

## 5. 故事 3：售后与配件 FIFO

- **听众**：售后经理、库管、服务顾问。
- **时长**：约 4 分钟。
- **账号与窗口**：`sa-a1`、`tech-a1`、`parts-a1`、`qc-a1`、`cashier-a1`。
- **前置数据**：重置后的种子数据；新接车使用唯一 VIN（如 `VIN-AFT-DEMO-001`）。

### 流程与话术

1. **接车开单与报价**：`sa-a1` 打开售后工单 → 填 VIN、客户周先生、基础保养工时、原厂机油滤清器 1 个 → 接车并开单 → 提交报价（状态“已估价”）。
2. **电子签章守卫**：未签委托书直接点击“派工（需先签章）” → 409 `Please complete the after-sales authorization e-sign first`；点击“发起主委托书” → “模拟签署主委托书” → 主委托书“已签署” → 再次点击“派工（需先签章）” → 状态“已派工”。
   - 话术：未签署委托书前禁止派工与领料，服务端硬校验。
3. **技师开工与 FIFO 发料**：`tech-a1` 点击“技师开工” → 状态“维修中”；`parts-a1` 点击“发料” → 提示“已按 FIFO 发料 1”，配件明细显示 FIFO 成本，库存流水记录批次与余额。
   - 话术：配件成本按先进先出批次计价，出库流水不可变；发料与退料都会回冲原批次。
4. **完工、质检、结算**：`tech-a1` 点击“完工”；`qc-a1` 点击“质检通过”；`sa-a1` 点击“拆单结算” → 按付费方生成应收，客户自费应收显示“未收款”。
5. **出纳复核与放行**：`sa-a1` 点击“提交客户自费线下转账” → `cashier-a1` 在出纳复核点击“确认到账” → `sa-a1` 点击“放行离厂” → 工单 `CLOSED`。
   - 话术：结算前必须质检通过、增项确认、折让审批通过；放行前客户自费应收必须结清。

### 截图（7 张）

`01-reception-form`、`02-esign-guard`、`03-esign-signed`、`04-fifo-issued`、`05-qc-passed`、`06-settled`、`07-released`，位于 `e2e/demo-screenshots/aftersales/`。

### 可加演

- 增项（≥500 元需补充委托书）、折让审批（`aftmgr-a1`）、配件调拨/盘点、配件采购审批与分批收货、销项发票红冲/重开、反结算发票卡控。

## 6. 故事 4：CRM 获客与留存

- **听众**：销售经理、市场与客服负责人。
- **时长**：约 4 分钟。
- **账号与窗口**：`sales-a1`、`sa-a1`、`salesmgr-a1`。
- **前置数据**：重置后的种子数据；线索使用唯一手机号。

### 流程与话术

1. **线索建档、脱敏、查看明文**：`sales-a1` 打开 CRM 线索 → 新建线索（姓名、11 位手机号，渠道默认懂车帝）→ 创建 → 列表手机号脱敏 → 详情点击“查看明文”显示完整号码并写敏感读审计。
   - 话术：列表默认脱敏，查看明文需要权限并写入敏感读审计；同手机号在其他门店有活跃线索或已成交客户时提示集团撞单，但不阻断建档、不自动改归属。
2. **跟进与试驾**：在详情填写跟进内容并保存 → 点击“标记已试驾” → 状态变“已试驾”。可点击“转销售订单”带入 `leadId`。
3. **关怀任务转预约**：`sa-a1` 打开 CRM 关怀任务 → 找到 `CT-8601` → 登记结果选“已预约”、填预约时间 → 保存 → 提示“已登记并创建预约”。
4. **预约与接车**：打开 CRM 预约 → 可改约、取消、标记到店，或点击“从预约接车”跳到售后工单页并自动带入预约。
5. **触达与频控**：回关怀任务，对 `CT-8601` 点击“触达”并发送：首次发送成功（`SENT`）；7 天内再次发送被频控拦截（`BLOCKED_FREQ`）。
   - 话术：免打扰（`BLOCKED_DND`）在服务端先于频控判断，但当前没有页面开关，需在数据层把客户 `do_not_disturb` 置为 TRUE。
6. **渠道 ROI**：`salesmgr-a1` 打开 CRM 渠道 ROI，查看线索数、试驾数、成交数、CPL、CAC，可新增渠道/活动。

### 截图（8 张）

`01-lead-form`、`02-lead-list`、`03-lead-detail`、`04-care-appointed`、`05-appointments`、`06-reception-from-appointment`、`07-touch-logs`、`08-roi`，位于 `e2e/demo-screenshots/crm/`。

### 可加演

- 交车/离厂事件生成 3/7 天回访、Outbox 死信查看与重投、新增渠道/活动后的 ROI 变化。

## 7. 故事 5：经营与财务分析

- **听众**：老板、财务与运营管理层。
- **时长**：约 4 分钟。
- **账号与窗口**：`admin-a`（经营分析）、`gfinance-a`（财务分析）、`sales-a1`（权限裁剪对比）。
- **前置数据**：重置后的种子数据；页面默认账期为当前月（`YYYY-MM`），种子中的历史月份数据可通过页面“账期”输入框切换查看。`make demo-verify` 的故事 5 会把账期切到种子月份 `2026-12`，保证截图与固定种子一致；现场演示可手动切换账期。

### 流程与话术

1. **经营分析·订单**：`admin-a` 打开经营分析 → 默认交车确认口径；切换“下单口径”，标题变为“月度趋势（下单口径）”；点击“查看下钻明细”打开订单抽屉。
   - 话术：交车确认口径用于业绩与财务确认对齐；下单口径只用于观察前端转化与在手订单池，两者不可混算。
2. **经营分析·库存/售后/CRM**：依次查看库存分析（库龄分桶、合格证分布、超库龄下钻）、售后维保（产值趋势、180 天呆滞件 1 个、低安全库存 1 个、售后直接毛利、工单下钻看到 `WO-DEMO-REWORK-001`）、CRM 获客与留存（线索漏斗、二级渠道带毛利 ROI、关怀履约、自售车籍留存三分法、渠道线索下钻看到 `LEAD-8301`）。
3. **财务分析·盈利与毛利**：`gfinance-a` 打开财务分析 → 默认 `SNAPSHOT`；切换 `DYNAMIC`，标题变为 `DYNAMIC`；打开“集团合并”开关出现“已抵消内部往来”；可点击“成本构成下钻”。
   - 话术：快照毛利保证已关账历史月不漂移；动态累计毛利包含跨期返利与晚到成本；集团合并口径自动过滤内部调拨应收与内部交易。
4. **财务分析·现金流/风控/关账**：依次查看现金流（支付渠道分布、待出纳复核在途）、风控敞口（应收账龄、`SPECIAL_DELIVERY` 特批放车敞口）、关账合规（门店关账矩阵、交车开票率）。
5. **权限裁剪对比**：`sales-a1` 打开经营分析，只看到个人视图，没有库存分析、售后维保、导出 CSV；直接访问财务分析显示“当前角色不可查看财务分析”，接口返回 403。
   - 话术：同一套分析接口按角色与数据范围裁剪；销售顾问只能看本人经营视图，财务分析仅对授权角色开放。

### 截图（13 张）

`01-operating-orders`、`02-operating-order-caliber`、`03-operating-drill`、`04-operating-inventory`、`05-operating-aftersales`、`06-operating-crm`、`07-finance-profit`、`08-finance-dynamic`、`09-finance-cashflow`、`10-finance-risk`、`11-finance-compliance`、`12-sales-operating`、`13-sales-finance-denied`，位于 `e2e/demo-screenshots/analytics/`。

### 可加演

- 导出 CSV（写审计）、`/api/analytics/query` 白名单查询、`gfinance-a` 反关账后经营分析重算。

## 8. 可加演与备选清单

| 主题 | 入口 | 账号 | 1 分钟看点 |
|---|---|---|---|
| 平台开通租户 | `/platform/login` → `/platform/tenants` | `platform-admin` | 开通新租户并初始化首店、11 个内置角色与集团管理员 |
| 套餐与配额 | `/platform/plans` | `platform-admin` | 新建/启停套餐，租户详情查看配额 |
| 技术支持授权 | 租户 `/support-grants` → 平台 `/platform/support-grants` | `admin-a` + `platform-admin` | 租户签发 `READ_ONLY` 授权，平台只读进入，撤销后支持会话立即失效（401） |
| 租户品牌对比 | 登录页切换租户 | `sales-a1` vs `sales-b1` | 集团名称、Logo、主色与标题随租户切换 |
| 配件采购与应付 | `/aftersales/purchase-orders`、`/finance/payables` | `parts-a2`、`aftmgr-a2`、`gfinance-a` | 采购单审批、分批收货按数量分摊运费、生成应付与付款登记 |
| 销项发票与反结算 | `/finance/invoices`、售后工单 | `gfinance-a`、`sa-a1`、`aftmgr-a1` | 开票后反结算被 409 卡控，红冲后审批通过，重开关联原票 |
| 日终对账与退款 | `/finance/reconciliation`、`/finance/refunds` | `cashier-a1`、`gfinance-a` | 生成对账批次、差异核销、凭证底稿导出、退款复核放款 |
| 审批规则查看 | `/approvals` → “审批规则” | `admin-a` | 查看 `SPECIAL_DELIVERY`、`PERIOD_REOPEN`、`PART_PURCHASE` 等规则步骤 |
| 按揭尾款特批 | 销售订单 → 付款方式选“按揭” | `sales-a1`、`admin-a`、`gm-a1`、`gfinance-a` | 生成首付 + 贷款尾款两条应收；尾款挂账需 `FINANCE_BALANCE` 特批 |
| ERP 帮助助手 | 租户后台顶栏“AI助手”按钮 | `sales-a1` / `sa-a1` | 提问交车条件、跨店调拨、财务反关账等，展示 L0 帮助问答、权限裁剪与站内跳转 |
| 移动端边界 | `frontend-mobile/README.md` | - | 说明移动端页面尚未实现 |

## 9. 现场排练清单

演示前 15 分钟：

- [ ] 确认 `make demo-status` 前后端均正常；如不确定状态，执行 `make demo-reset && make demo-up`。
- [ ] 准备 4–5 个独立浏览器窗口或无痕窗口，分别登录对应账号；不要复用同一窗口的登录态。
- [ ] 浏览器窗口宽度 ≥ 1280px，建议 1440×900；关闭无关标签页与通知。
- [ ] 打开本文件的 HTML 演示页作为备份（离线可看），或准备 `e2e/demo-screenshots/<story>/index.html`。
- [ ] 故事 2 前确认 A2 当前月账期为 `OPEN`、没有待出纳复核单；故事 2 讲完后如需再讲其他故事，先重置。
- [ ] 故事 3/4 使用唯一 VIN/手机号，避免与上一次演示冲突。
- [ ] 如现场网络受限，演示本身只依赖 localhost，不需要外网；`make demo-verify` 的 `pnpm install` 需要依赖已安装。
- [ ] 准备回退：若某一步失败，直接切到对应故事的 `index.html` 继续讲，并记录失败步骤。

## 10. 验证记录

本次验证在 2026-12-21 完成，基于金额输入改为“元”的当次工作区改动（详见 [docs/QUALITY_SCORE.md](QUALITY_SCORE.md)）：

- `make verify`：后端测试与前端 typecheck/build 通过。
- `make demo-verify`：重置 `erp_demo` 数据库与 Redis DB 0 后串行执行 5 个故事，5 passed（约 1 分钟），生成 5 个 HTML 演示页与 57 张故事截图（另有 `apple-style/` 4 张、`tenant-compare/` 2 张历史验收图，共 63 张 PNG）。
- `make verify-e2e`：22 条回归 E2E 通过（23.1s）。
- 每个 HTML 演示页包含故事摘要、听众、时长、账号、步骤说明、话术提示、内嵌截图与图注，可离线打开。
- 金额输入框统一显示“元”，采购价 `145000`、成交价 `160000`、A2 成交价 `340000` 均由前端换算为整数分提交，页面列表与下钻明细按人民币格式显示。
- 历史验收图 `apple-style/`、`tenant-compare/` 保留；旧根目录 `01-17*.png` 已删除。

> 说明：本次 `make demo-verify` 已按当前文档和日期逻辑重跑并通过；`risk` 与 `analytics` 故事运行期间 Vite 客户端有非阻塞的 `ResizeObserver loop completed with undelivered notifications` 告警，不影响通过结果。

## 11. 变更记录

- 2026-12-21：金额输入框统一改为“元”录入，新增 `MoneyInput` 组件与元/分换算单测；数据库与接口继续保存整数分；分析页下钻金额按元展示；同步演示脚本、操作手册、演示流程与 HTML 演示页。
- 2026-12-20：拆分为操作手册 + 演示流程；新增 5 个故事的 Playwright 脚本、`make demo-verify`、5 个中文离线 HTML 演示页；修正账号权限、反关账审批、毛利口径与旧演示记录。
