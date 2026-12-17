# Architecture & Flow Diagrams

> 职责：集中维护系统整体架构图与 5 大核心业务/治理流程图，提供 GitHub/IDE 原生渲染的 Mermaid 源码与离线交互式 HTML 汇总演示页。
> 最近更新：2026-12-17

## 离线交互演示页

- **[architecture-overview.html](architecture-overview.html)**：单文件离线交互式汇总页，直接用浏览器打开即可切换查看全部 6 张核心架构与业务流程图，并支持点击模块查看表归属与核心约束。

## 图表清单（Mermaid 源码）

| 编号 | 文档 | 内容范围 | 对应权威文档 |
| --- | --- | --- | --- |
| 01 | [01-system-architecture.md](01-system-architecture.md) | 整体系统分层架构、13 个 Maven 模块依赖与阿里云生产部署拓扑 | [ARCHITECTURE.md](../../ARCHITECTURE.md)、[RELIABILITY.md](../RELIABILITY.md) |
| 02 | [02-procurement-and-inbound.md](02-procurement-and-inbound.md) | 整车自采/集采、在途验车、质损隔离、合格证质押与配件不含税 FIFO 分批入库/退货 | [procurement-and-inbound.md](../product-specs/procurement-and-inbound.md) |
| 03 | [03-vehicle-sales-flow.md](03-vehicle-sales-flow.md) | 新车销售全流程泳道图（现车 24h 暂锁/期货、意向金、电子签章、PDI 联动、按揭特批放车与退订） | [vehicle-sales-flow.md](../product-specs/vehicle-sales-flow.md) |
| 04 | [04-aftersales-and-parts-fifo.md](04-aftersales-and-parts-fifo.md) | 售后维保工单与配件 FIFO 流程（OCR 接车、全量电子签章、增项确认、严格 FIFO 领退料、多付费方结算与反结算） | [aftersales-workorder-and-parts-fifo.md](../product-specs/aftersales-workorder-and-parts-fifo.md) |
| 05 | [05-finance-and-reconciliation.md](05-finance-and-reconciliation.md) | 业务财务闭环（线上回调/线下转账出纳复核、跨店内部往来抵消、T-1 长短款对账、月结锁账与金蝶/用友导出） | [finance-and-reconciliation.md](../product-specs/finance-and-reconciliation.md) |
| 06 | [06-iam-audit-and-crm.md](06-iam-audit-and-crm.md) | 五重权限隔离、企微同步与平台限时支持授权、全链路字段级 Diff 审计与 CRM 获客归因/维保关怀闭环 | [iam-and-permissions.md](../product-specs/iam-and-permissions.md)、[ADR-004](../design-docs/004-audit-trail-and-traceability.md)、[ADR-005](../design-docs/005-crm-acquisition-and-lifecycle-care.md) |

## 维护规则

- 架构、核心状态机或跨模块流程发生变更时，同步更新对应 Mermaid 源码文档与 [architecture-overview.html](architecture-overview.html)。
- 本目录图表是权威规格与架构文档的可视化表达；如与权威文档冲突，以 `ARCHITECTURE.md`、`docs/design-docs/` 与 `Approved` 状态的 `docs/product-specs/` 为准。
