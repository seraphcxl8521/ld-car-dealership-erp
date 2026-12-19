# 售后维保垂直切片（Aftersales Vertical Slice）

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-19
- 关联规格/设计：[售后维保工单与配件 FIFO 产品规格](../../product-specs/aftersales-workorder-and-parts-fifo.md)、[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[ADR-003 数据库核心模型](../../design-docs/003-core-database-model.md)

## 目标

交付可运行的售后垂直切片：

`接车环检 → 工单报价 → 模拟电子签章 → 派工 → 开工/配件 FIFO 领料 → 增项确认 → 折让审批 → 质检 → 多付费方拆单结算 → 离厂放行`

## 范围（已确认决策）

- 新增 `erp-aftersales` Maven 模块、`V2__aftersales.sql` 迁移（48 张表）与 `V3__aftersales_demo_seed.sql` 演示种子。
- 外部能力（电签、OCR、OSS、支付）为 demo 桩；单店核心，跨店调拨/采购/盘点/反结算/返修本期不实现。
- 审批重构为按 `biz_type` 分派；新增 `AFTER_DISCOUNT` 售后折让审批。
- 新增售后演示角色与账号：`SERVICE_ADVISOR`（`sa-a1`）、`TECHNICIAN`（`tech-a1`）、`QC_INSPECTOR`（`qc-a1`）、`WAREHOUSE_KEEPER`（`parts-a1`）、`AFTERSALES_MANAGER`（`aftmgr-a1`）。

## 结果

- 数据层：`mst_warehouse` + 12 张 `aft_*` 表，`mst_customer_vehicle` 增加最近维保字段，`aft_work_order.discount_approval_id`；`DataTableRegistry` 已分类；`docs/generated/db-schema.md` 重新生成。
- 后端：`erp-aftersales` 模块实现接车、工单、报价、委托书签章、派工、开工、FIFO 领料/退料、增项确认、折让审批、质检、拆单结算、离厂守卫、已结算只读 409；`ApprovalFacade` 支持 `AFTER_DISCOUNT` 并发布 `ApprovalCompletedEvent`；`ContractFacade` 支持 `AFTERSALES_AUTH` demo 签章；`ReceivableFacade` 支持 `WORK_ORDER` 应收；`PaymentService` 允许 `SERVICE_ADVISOR` 发起转账。
- 前端：新增 `/aftersales/work-orders`、`/aftersales/work-orders/:id`、`/aftersales/parts` 三页；菜单、路由、演示账号与状态标签补齐；修复 `StatusTag` 对响应式状态不更新的问题。
- 测试：`AftersalesIntegrationTest` 6 个用例覆盖 AC-1/2/3/5、负库存、折让审批与只读 409；`e2e/tests/aftersales-flow.spec.ts` 走通售后全链路。

## 验证

- `mvn -q test`（backend，Java 21）：通过。
- `pnpm run typecheck`、`pnpm run build`：通过（单 chunk >500 kB 非阻塞告警）。
- `make verify-e2e`：2 passed（销售主流程 + 售后全链路）。
- `make generate-db-schema`：已重新生成 `docs/generated/db-schema.md`。

## 未实现 / 后续

- AC-4 跨店配件调拨、配件采购与盘点、反结算红冲二级审批、质量返修关联（`orig_wo_id` 字段保留，入口未开放）。
- 真实电子签章 / OCR / OSS / 聚合支付 / POS / 现金；Redis 分布式锁（demo 用数据库行锁）；CRM 离厂回访联动。
- MySQL 8 上 V1+V2 空库验证未在本轮重跑。
