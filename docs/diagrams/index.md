# Architecture & Flow Diagrams

> 职责：集中维护系统整体架构图与 6 大核心业务/治理流程图，提供离线交互式 HTML 汇报演示页与 GitHub/IDE 原生渲染的 Mermaid 源码。
> 最近更新：2026-12-26（系统架构图与离线 HTML 同步至 15 个已落地后端 Maven 模块 + 1 个规划中 `erp-integration`、`frontend-mobile` 暂缓/规划中状态，以及 ADR-012 `DATETIME(3)` 与 ADR-013 统一分页/受控 CSV 导出底座能力）

## 目录结构

```text
docs/diagrams/
├── index.md                             # 本索引文档
├── architecture-overview.html           # 系统架构与模块全景总览（架构入口）
├── flows-portal.html                    # 6 大业务泳道图统一离线门户（业务入口）
├── interactive/                         # 6 大核心域单页交互式 HTML（零依赖，双击即开）
│   ├── 01-sales-flow.html               # 新车销售全流程 7 泳道图
│   ├── 02-aftersales-flow.html          # 售后维保与配件 FIFO 7 泳道图
│   ├── 03-procurement-flow.html         # 采购与验收入库 7 泳道图
│   ├── 04-finance-flow.html             # 业务财务与对账月结 7 泳道图
│   ├── 05-catalog-inventory-flow.html   # 商品目录与盘点预警 7 泳道图
│   └── 06-iam-crm-flow.html             # IAM 安全与 CRM 运营 7 泳道图
└── mermaid/                             # GitHub / IDE 原生渲染 Mermaid 源码
    ├── 01-system-architecture.md
    ├── 02-procurement-and-inbound.md
    ├── 03-vehicle-sales-flow.md
    ├── 04-aftersales-and-parts-fifo.md
    ├── 05-finance-and-reconciliation.md
    └── 06-iam-audit-and-crm.md
```

## 1. 离线总览门户与单域交互式泳道图

- **[flows-portal.html](flows-portal.html)**（业务总入口）：6 大核心业务域 7 泳道交互式流程图统一离线门户导航页，支持顶部标签与快捷键 `1`–`6` 秒切全部 6 张业务泳道图（保留每张图缩放与高亮状态），并可一键跳转系统架构总览或新窗口独立演示。
- **[architecture-overview.html](architecture-overview.html)**（架构总入口）：系统分层架构、15 个已落地后端 Maven 模块与 1 个规划中 `erp-integration`（及暂缓/规划中的 `frontend-mobile`）、数据表归属与 ADR-012/ADR-013 底座能力离线交互总览页。

| 编号 | 单域交互页（`interactive/`） | 内容与汇报亮点 | 对应权威文档 |
| --- | --- | --- | --- |
| 01 | [interactive/01-sales-flow.html](interactive/01-sales-flow.html) | 新车销售全流程 7 泳道图（全览 / 现车全款 / 期货按揭 / 变更退订） | [vehicle-sales-flow.md](../product-specs/vehicle-sales-flow.md) |
| 02 | [interactive/02-aftersales-flow.html](interactive/02-aftersales-flow.html) | 售后维保工单与配件 FIFO 7 泳道图（常规维保 / 事故增项调拨挂账 / 退料反结算返修） | [aftersales-workorder-and-parts-fifo.md](../product-specs/aftersales-workorder-and-parts-fifo.md) |
| 03 | [interactive/03-procurement-flow.html](interactive/03-procurement-flow.html) | 采购与验收入库 7 泳道图（整车采购与合格证赎回 / 配件不含税 FIFO / 质损拒收退货） | [procurement-and-inbound.md](../product-specs/procurement-and-inbound.md) |
| 04 | [interactive/04-finance-flow.html](interactive/04-finance-flow.html) | 业务财务、对账与月结 7 泳道图（公户双步防骗 / 内部抵消 / T-1 对账锁账导出 / 退款反关账） | [finance-and-reconciliation.md](../product-specs/finance-and-reconciliation.md) |
| 05 | [interactive/05-catalog-inventory-flow.html](interactive/05-catalog-inventory-flow.html) | 商品目录治理、扫码盲盘与预警 7 泳道图（Brand→SPU→SKU 与门店品牌授权 / SKU 审批限价 / BOM 展开 / 盲盘 FIFO / 三类预警） | [catalog-and-inventory.md](../product-specs/catalog-and-inventory.md) |
| 06 | [interactive/06-iam-crm-flow.html](interactive/06-iam-crm-flow.html) | IAM 权限安全、审计与 CRM 运营 7 泳道图（五重防护 / 限时授权与热冷审计 / 事件驱动双轨关怀） | [iam-and-permissions.md](../product-specs/iam-and-permissions.md)、[ADR-004](../design-docs/004-audit-trail-and-traceability.md)、[ADR-005](../design-docs/005-crm-acquisition-and-lifecycle-care.md) |

## 2. Mermaid 源码文档（`mermaid/`）

| 编号 | 文档 | 内容范围 | 对应权威文档 |
| --- | --- | --- | --- |
| 01 | [mermaid/01-system-architecture.md](mermaid/01-system-architecture.md) | 整体系统分层架构、15 个已落地 Maven 模块 + 规划模块依赖与阿里云生产部署拓扑；含 ADR-012/ADR-013 底座能力 | [ARCHITECTURE.md](../../ARCHITECTURE.md)、[RELIABILITY.md](../RELIABILITY.md)、[ADR-012](../design-docs/012-document-time-model-and-query-standards.md)、[ADR-013](../design-docs/013-document-query-pagination-and-csv-export.md) |
| 02 | [mermaid/02-procurement-and-inbound.md](mermaid/02-procurement-and-inbound.md) | 整车自采/集采、在途验车、质损隔离、合格证质押与配件不含税 FIFO 分批入库/退货 | [procurement-and-inbound.md](../product-specs/procurement-and-inbound.md) |
| 03 | [mermaid/03-vehicle-sales-flow.md](mermaid/03-vehicle-sales-flow.md) | 新车销售全流程时序与异常分支图 | [vehicle-sales-flow.md](../product-specs/vehicle-sales-flow.md) |
| 04 | [mermaid/04-aftersales-and-parts-fifo.md](mermaid/04-aftersales-and-parts-fifo.md) | 售后维保工单与配件 FIFO 流程图 | [aftersales-workorder-and-parts-fifo.md](../product-specs/aftersales-workorder-and-parts-fifo.md) |
| 05 | [mermaid/05-finance-and-reconciliation.md](mermaid/05-finance-and-reconciliation.md) | 业务财务、支付对账与月结锁账流程图 | [finance-and-reconciliation.md](../product-specs/finance-and-reconciliation.md) |
| 06 | [mermaid/06-iam-audit-and-crm.md](mermaid/06-iam-audit-and-crm.md) | 五重权限隔离、全链路审计、防机器人限流与 CRM 运营闭环图 | [iam-and-permissions.md](../product-specs/iam-and-permissions.md)、[ADR-004](../design-docs/004-audit-trail-and-traceability.md)、[ADR-005](../design-docs/005-crm-acquisition-and-lifecycle-care.md) |

## 维护规则

- 架构、核心状态机或跨模块流程发生变更时，同步更新 `mermaid/` 源码文档与 `interactive/` 交互演示页。
- 本目录图表是权威规格与架构文档的可视化表达；如与权威文档冲突，以 `ARCHITECTURE.md`、`docs/design-docs/` 与 `Approved` 状态的 `docs/product-specs/` 为准。
