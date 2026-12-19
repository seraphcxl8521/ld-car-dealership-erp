# Demo v1 垂直切片

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-18
- 关联规格/设计：[新车销售全流程](../../product-specs/vehicle-sales-flow.md)、[采购与验收入库](../../product-specs/procurement-and-inbound.md)、[ARCHITECTURE.md](../../../ARCHITECTURE.md)

## 目标

交付一个可在本机启动、可在浏览器中操作的 4S 店 ERP 技术 demo，跑通：

`整车采购入库 → VIN 在库 → 锁车建单 → 线下转账出纳复核 → PDI 合格 → 交车转档`

同时验证模块化单体边界、租户/门店隔离、显式状态机和 H2 + Flyway 启动链路。

## 背景与约束

- 项目已从仅有文档演进为可运行 Demo 垂直切片；当前后端 8 个 Maven 模块，前端 `frontend-admin` 使用 Vue 3 + Element Plus，本机 H2 文件库 + Flyway。
- 本机已具备 JDK 21 + Maven、Node.js + pnpm、Docker CLI/Colima 与 MySQL 8.0.46 验证能力。
- H2 只用于本地 demo，不能替代正式 MySQL 8 验证。
- 不接真实电子签章、支付、OCR、企微/钉钉、OSS。
- 不引入售后、CRM、完整审批引擎、平台运营端、移动端页面、Redis、Outbox。

## 范围

- 后端 8 个 Maven 模块：`erp-common`、`erp-infra`、`erp-iam`、`erp-master`、`erp-vehicle`、`erp-sales`、`erp-finance`、`erp-bootstrap`。
- 前端 `frontend-admin`：登录、工作台、整车库存、采购入库、销售订单、订单详情、出纳复核、交车结果。
- Flyway 初始化表与 demo seed。
- 启动、重置、验证脚本与最小测试。

## 非目标

- 不建 13 个后端模块的空壳。
- 不做完整 RBAC 管理界面、MFA、字段级 PII 加密和附件上传。
- 不做真实支付、签章、OCR、组织同步。
- 不做生产级备份、监控、审计归档和性能压测。
- 不把 H2 迁移结果声称为 MySQL 已验证。

## 步骤

- [x] 环境与骨架：JDK 21、Maven 多模块、Vue/Vite、H2 + Flyway、`make demo-up` 可启动
- [x] 登录与租户/门店：种子租户、门店、用户、角色；登录、`X-Store-Id` 校验、跨租户拒绝
- [x] 整车与采购：采购单、VIN 入库、在库列表、锁车/解锁与过期扫描
- [x] 销售与收款：建单、锁车关联、应收生成、线下转账制单、出纳复核、状态推进
- [x] 交车闭环：PDI 合格校验、交车确认、VIN 转客户车辆档案、交车记录、剩余应收
- [x] 验证与演示材料：后端测试、前端类型检查/构建、Playwright 主流程、README-DEMO

## 验证

- `make demo-up`：后端 `8080`、前端 `5173` 启动并能打开登录页。
- `curl http://localhost:8080/actuator/health`：返回 `UP`。
- `make verify-backend`：后端测试通过。
- `make verify-frontend`：前端类型检查和生产构建通过。
- `make verify-e2e`：Playwright 使用本机 Chrome 跑通主流程。

## 风险与回退

- H2 与 MySQL 方言存在差异：在 README-DEMO 中标明，正式验收必须在 MySQL 8 上重跑迁移。
- 锁车过期扫描需要演示时长可配置；种子和 demo profile 使用短时长，不等待真实 24 小时。
- 若 Playwright 下载浏览器失败，使用本机 Chrome channel，不阻塞后端和前端验证。

## 结果（完成时填写）

- 实际结果：8 个后端 Maven 模块 + Vue PC 管理端 + H2/Flyway + Playwright E2E 已落地；主链路可真实操作。
- 验证证据：
  - `JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-bootstrap -am clean test`：通过（13 个测试，覆盖初始化基线、交车守卫、交车特批、账期守卫、双口径毛利、品牌授权、数据权限分类与 Agent 审计）。
  - `pnpm run typecheck && pnpm run build`：通过；构建有单 chunk > 500 kB 提示，非阻塞。
  - `npx playwright test --reporter=line --timeout=30000`：1 passed，覆盖入库、锁车、PDI、线下转账、出纳复核、交车。
  - 直接启动 jar 验证：`GET /api/vehicles` 返回 `id: "5001"` 等字符串 ID，避免 JavaScript 精度丢失。
  - MySQL 8.0.46 空库验证：`prod` 只执行 `V1__init_schema.sql`、`local-docker` 只执行 `V1__demo_init.sql`，35 表、中文注释齐全、0 外键、5 品牌、新字段存在，两库启动健康。
- 与计划的偏差：
  - 未实现质损隔离演示字段的完整 UI；实体已保留 `damageStatus`，入库固定为 `NONE`。
  - demo Profile 使用 `db/init/demo/V1__demo_init.sql` 单文件初始化（由 `db/init/common/V1__init_schema.sql` 与 `db/seed/demo/demo_seed.sql` 生成），生产 Profile 不加载 demo 数据。
  - `make demo-up` 在 Codex 命令会话结束后，后台进程可能被外层回收；`make verify-e2e` 改用 Playwright 自托管前后端，验证更稳定。
  - `SPECIAL_DELIVERY` 已落地 店长 + 财务双审批与合格证延期/按揭尾款例外；完整审批中心 UI 不在本轮范围。
- 遗留技术债：
  - E2E 尚未覆盖跨租户 403、锁车超时释放和完整特批异常链路。
  - `@AuditLog` 切面只记录动作，未写入 targetId/vin/Diff；业务服务内另写了显式审计记录。
  - 登录会话只支持密码登录，无 Refresh Token、无企微/钉钉。
  - 详情页 `vehicleStatus` 在车辆已交付后会从当前门店列表消失，页面显示 `UNKNOWN`；这是演示数据范围问题。
