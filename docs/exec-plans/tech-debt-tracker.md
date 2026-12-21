# Tech Debt Tracker

> 职责：记录已知但暂缓处理的技术债，避免它们只存在于口头约定中。

## 当前记录

| ID | 区域 | 问题与证据 | 影响 | 状态 | 下一步 / 关联计划 |
| --- | --- | --- | --- | --- | --- |
| TD-001 | 测试 | E2E 尚未覆盖跨租户 403、锁车超时释放与完整特批异常链路 | 回归保护不完整 | Open | 在 `e2e/` 增加对应 Playwright/API 用例 |
| TD-002 | 前端 | Phase 3B-1 已将 `frontend-admin` 业务视图全部改为动态 `import()` 路由懒加载，并按 `vendor-vue` / `vendor-element` / `vendor-echarts` 与路由 chunk 拆分；生产构建无 >500 kB 告警（2026-12-20 验证通过） | 无 | Resolved | 新增页面继续使用路由懒加载与共享图表组件，禁止引入页面级硬编码色值 |
| TD-003 | 数据权限 | 数据权限分类表已覆盖 94 张业务表（含 5 张 `ana_*` 表与 10 张 `hr_*` 表，全部登记为 `STORE_SINGLE`）；`SELF`、`REGION`、`X-Store-Id: ALL`、`WAREHOUSE_KEEPER` 与 `erp-analytics` 只读查询例外已落地并有回归测试；`ModuleBoundaryArchitectureTest` 已扫描各业务模块 `src/main/java` 的 `JdbcTemplate` SQL，校验不得新增非本模块表前缀直查（显式历史白名单与 `erp-analytics` 只读例外除外），并校验租户表查询必须带 `tenant_id`；当前登记的历史只读跨模块白名单：`MasterController`（`crm_lead`）、`MasterCatalogService`（`aft_part_stock`、`aft_work_order_part`、`aft_work_order`、`sal_order`、`veh_vehicle_unit`、`mst_warehouse`、`mst_brand`、`mst_part_spu`、`mst_store_sku_price`、`mst_vehicle_spu`、`sys_store`）、`AftersalesInventoryService`（`mst_part_sku`、`mst_part_spu`、`sys_store_brand`）、`AftersalesPayableReferenceResolver`（`mst_supplier`）、`AftersalesPurchaseService`（`mst_part_sku`、`mst_part_spu`、`mst_supplier`、`mst_warehouse`、`sys_store_brand`）、`AftersalesReversalService`（`apr_instance`、`fin_receivable`）、`AftersalesService`（`mst_customer_vehicle`、`mst_part_sku`、`mst_part_spu`、`sys_store_brand`）、`AftersalesStocktakeService`（`mst_part_sku`、`mst_warehouse`）、`AftersalesTransferService`（`mst_warehouse`）、`ApprovalFacade`/`ApprovalRuleService`（IAM 表）、`InvoiceService`（`veh_purchase_order`）、`IamManagementService`（`mst_brand`）、`EmployeeResignedListener`（`sys_audit_log`）、`AuthService`（`plt_tenant`）、`PlatformTenantService`/`SupportGrantService`（平台与 IAM 表）；`SalesOrderService` 已改为调用 `ReceivableFacade`，不再直查 `fin_receivable` | 仍有历史只读跨模块 SQL 未端口化，但已受静态守卫限制新增 | Open | 在后续阶段将剩余只读查询迁入 `erp-infra` 端口或对应 Facade，并逐步缩减白名单 |
| TD-004 | 审计 | `@AuditLog` 切面只记录动作摘要，未写入 targetId/vin/Diff；业务服务大多手工调用 `AuditService` | 审计字段覆盖不完整 | Open | 统一 Action 契约后补全 Diff 与目标标识 |
| TD-005 | 集成 | 电子签章合同目前为 Demo 模拟签约，支付/OCR/企微/钉钉/OSS 未接入 | 不能用于生产环境 | Open | 接入 `erp-integration` 与真实厂商回调验签 |
| TD-006 | 运维 | 本地 Docker Compose 与双 ECS 生产拓扑仅有模板，尚无生产环境备份恢复演练 | 生产上线前置缺失 | Open | 在测试 ECS 执行 `make local-up` 与备份恢复演练 |
| TD-007 | 售后 | 跨店调拨 AC-4、配件盘点、反结算二级审批、质量返修关联、配件采购下单/收货/退货、应付付款登记、销项发票红冲/作废/重开已实现（税控为 Demo provider）；真实厂商税控、完整退款流程与质量考核报表未实现 | 售后规格部分异常链路与真实外部集成未覆盖 | Open | 下一期接真实税控/退款流程与质量考核报表 |
| TD-008 | 售后 | 售后外部能力为 demo 桩；Phase 1B 已为配件 FIFO 发料/退料、盘点创建与审批调整接入 `DistributedLock`（Redis 模式 Lua `SET NX PX`，Demo 内存实现），与数据库 `FOR UPDATE` 形成双重防护；但尚未压测，Redis 真实实例路径仅有单元/契约级验证 | 生产 Redis 并发行为与热点配件性能未压测 | Open | 在测试环境接入真实 Redis 7.x 压测锁争用，并接真实签章/支付/OCR/OSS 与回调验签 |
| TD-009 | 前端设计 | 全部业务页已改用 token；已实现明暗主题与 1024/720px 响应式断点（2026-12-19 验证通过） | 无 | Resolved | 保持新增页面复用 token，不再引入页面级硬编码色值 |
| TD-010 | 无障碍 | 已做对比度保护、focus-visible、reduced-motion，并通过自动化文本对比度检查与键盘焦点走查；未做完整 axe/WCAG AA 审计与屏幕阅读器走查 | 无障碍等级未确认 | Open | 用 axe/Playwright 做全量审计与屏幕阅读器走查并记录到 `docs/QUALITY_SCORE.md` |
| TD-011 | 平台运营 | `LIMITED_WRITE` 支持写入未实现（仅存字段，代理会话一律只读）；租户内门店/用户管理接口与配额超限拦截未实现（仅在开通/修改配额时校验） | 平台支持无法进行受限修复；配额不是全链路强制 | Open | 下一期补 `LIMITED_WRITE` 白名单写与租户内门店/用户管理及配额拦截 |
| TD-012 | 平台运营 | 平台账号未分角色、无平台账号管理页面、无审计查询大屏；平台初始密码需人工填写且未强制首次改密 | 平台运营权限与审计可追溯性有限 | Open | 增加平台角色/账号管理与强制改密、审计查询页面 |
| TD-013 | 安全 | Phase 1B 已实现登录失败锁定与滑动窗口限流，但尚未落地 AJ-Captcha 人机挑战、高敏接口小时/日累计配额和 `RISK_BLOCK` 自动冻结告警链路；限流阈值与 Redis 实现需结合真实流量压测调优 | 高敏防拖库与机器人对抗能力不完整 | Open | 接 AJ-Captcha、高敏配额与 Outbox 告警，并在测试环境压测调优 `erp.security.*` 阈值 |
| TD-014 | 安全 | 历史 `mst_customer` 未加密 seed 行仅在读取时兼容解密，尚未批量回填为 `enc:v1:` 密文与盲索引；`crm_lead.mobile` 仍保持明文 | 历史库存在未加密 PII 残留 | Open | 上线前编写一次性回填脚本（含校验与回滚）并在非生产库演练 |
| TD-015 | 财务对账 | 日终对账支持手动传入通道账单生成批次、差异核销/关闭与按 `bill_date` 的 OPEN 差异关账卡控；长款 `CHANNEL_ONLY` 的 `SUPPLEMENT` 已改为事务内幂等补建 `fin_payment_order`/`fin_payment_txn(IN)` 并标记 `RESOLVED`（2026-12-21 验证通过）；通道拉单仍为演示模式，真实支付通道账单拉取未接入 | 真实通道自动拉单与对账仍需人工导入账单 | Open | 接入真实聚合支付/POS 通道账单拉取与回调验签，并在测试环境验证 |
| TD-016 | 测试环境 | `make verify-e2e` 使用文件型 H2（`backend/data/demo.mv.db`），多次运行会消耗演示库存；Phase 2 已在 Makefile 中于 E2E 前清理本地 demo 库文件 | 并行或重复执行需依赖清库步骤 | Open | 后续将 E2E 切到独立内存库或每轮独立数据目录 |
| TD-017 | 运维 | CORS 允许来源仍硬编码为 `http://localhost:5173` / `http://127.0.0.1:5173`（`WebConfig`），未按环境配置化；日志为带 MDC 的文本格式，尚未切换为 JSON 结构化输出 | 生产域名接入需改代码；日志采集与检索能力弱 | Open | 将 CORS 来源与日志格式配置化（`erp.cors.allowed-origins` / `logging.structured.format.console`），并在 `ProductionConfigTest` 补断言 |
| TD-018 | 前端 | 二期前端入口尚未建设：移动端 H5/小程序（`frontend-mobile` 仅边界说明）、SKU 上下架审批/套餐 BOM/整车在途验车/PDI 自动派单/意向金与附加项等二期业务页面 | 一期仅覆盖 PC 后台，二期业务无前端入口 | Open | 二期立项时按产品规格补齐移动端与二期页面，并复用现有 token 与路由懒加载 |
| TD-019 | 测试环境 | MySQL 8 与 Redis 7 真实环境尚未运行本轮全量测试（H2 内存库 + 内存锁/限流仅覆盖 Demo 路径）；`erp-integration` 与 `frontend-mobile` 仍在路线图中 | 生产级数据库/缓存行为与外部集成未实测 | Open | 在测试环境启动 MySQL 8 + Redis 7 运行后端全量测试、空库 `V1` 迁移与健康检查；按 ADR-002/ADR-006 推进 `erp-integration` 与 `frontend-mobile` |

## 记录格式

| ID | 区域 | 问题与证据 | 影响 | 状态 | 下一步 / 关联计划 |
| --- | --- | --- | --- | --- | --- |

## 状态约定

- `Open`：已确认存在，尚未安排处理。
- `Planned`：已决定处理，并关联执行计划。
- `Accepted`：明确接受暂不处理，需要写明理由和复查条件。
- `Resolved`：已修复，附验证结果和日期。

## 维护规则

- 只记录有具体证据的债务，例如重复逻辑、已知缺口、临时绕过或待补测试。
- 新条目至少写明影响、触发条件和下一步，不写“以后优化”这类无法执行的描述。
- 执行计划如果明确暂缓某项工作，应同时在这里登记；完成后更新状态并保留验证记录。
- 相关规范见 [PLANS.md](../PLANS.md)，质量影响见 [QUALITY_SCORE.md](../QUALITY_SCORE.md)。
