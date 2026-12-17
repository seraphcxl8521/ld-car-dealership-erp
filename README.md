# ld-car-dealership-erp

面向多门店 4S 店车行集团的**多租户 SaaS ERP 系统**，覆盖 **整车进销存 → 新车销售 → 售后维保与配件 FIFO → 业务财务与月结锁账 → 用户运营 CRM → 全链路审计与权限风控** 一体化管理。

> **当前状态（2026-12-17）**：已完成 v1 系统架构定稿、5 篇核心 ADR、6 份 `Approved` 产品规格，以及全套离线交互式架构总览与 6 大核心业务域 7 泳道流程图（含统一门户）；下一步进入 Monorepo 工程脚手架、Docker Compose 与 Flyway 初始化 SQL 落地阶段。

## 技术栈与部署

| 层级 | 选型 |
| --- | --- |
| 后端 | Java 21 + Spring Boot 3.x（Maven 13 模块模块化单体）+ MyBatis-Plus + Flyway + MapStruct |
| 前端双端 | Vue 3 + TypeScript + Vite + Pinia + Element Plus（PC 管理后台）+ Vant / uni-app（移动端 H5/小程序） |
| 数据与中间件 | MySQL 8.0（阿里云 RDS）+ Redis（阿里云 Tair）+ S3 兼容对象存储（本地 MinIO / 生产阿里云 OSS 私有桶） |
| 异步与可靠性 | Spring ApplicationEvent + MySQL 本地事件表（Transactional Outbox），一期免独立 MQ |
| 一期外部集成 | 企业微信 / 钉钉（登录与组织同步）、第三方电子签章、聚合支付 / POS（对账）、行驶证 / VIN OCR、阿里云短信 |
| 容器与云拓扑 | Docker Compose（本地开发/测试/生产起步）+ 阿里云 ALB / ECS / ACR / RDS / Tair / OSS（VPC 内网隔离） |

## 核心架构特性

- **多租户与跨门店协同**：MySQL 共享库共享表（`tenant_id` + `store_id`），ORM 层拦截器强制注入防越权；财务与单据按门店独立核算，客户与车辆档案集团共享，整车与配件支持跨店调拨与集团合并内部抵消；已预留 5 条分库分表与大租户独立库演进约束。
- **双主线重资产精细管控**：
  - **整车（VIN 序列化）**：门店自采/集团集采、在途发运、移动端验车质损强制隔离、合格证银行质押追踪、现车 24h 暂锁/期货配车、PDI 内部工单联动、单车综合毛利核算。
  - **售后与配件（严格 FIFO）**：移动端 OCR 接车环检、全量强制电子签章《维保委托书》、施工增项线上确认、零负库存 FIFO 批次领退料、多付费方（客户/保险/厂家/店内）拆单结算、二级审批反结算与质量返修追踪。
- **业务财务与用户运营**：线上回调幂等入账 + 线下公户转账出纳双步复核、T-1 自动对账与长短款闭环、按门店按月关账、金蝶/用友标准凭证底稿导出；二级获客渠道归因 ROI 与全周期维保/续保/年检/关怀规则引擎。
- **纵深安全与全链路追溯**：五重权限防护（含商业底价服务端裁剪 `null`、客户 PII 受控明文查看、企微离职秒级踢下线、SaaS 平台默认零可见 + 租户限时支持授权）、纯应用层 Redis+Lua 三级防机器人限流与高敏防拖库配额、`@AuditLog` 字段级 Diff 审计（MySQL 按月分区热存 12 个月 + 阿里云 OSS WORM 归档 5 年）。

## 规划仓库结构（Monorepo）

```text
ld-car-dealership-erp/
├── backend/              # Java 21 + Spring Boot 3.x（13 个 Maven 领域与底座模块）
├── frontend-admin/       # Vue 3 + TypeScript + Element Plus（PC 租户后台 + SaaS 平台端）
├── frontend-mobile/      # Vue 3 + TypeScript + Vant / uni-app（移动端 H5 / 小程序）
├── deploy/               # Dockerfile、docker-compose.yml、Nginx 配置与环境变量模板
├── docs/                 # 产品规格、设计决策（ADR）、架构与业务流程图、安全与可靠性文档
├── ARCHITECTURE.md       # 系统整体架构权威文档
└── AGENTS.md             # 仓库知识地图与协作约定
```

## 离线交互式流程图（零依赖，双击即看）

仓库内置纯前端离线交互式图表（位于 `docs/diagrams/`），无需启动服务，直接用浏览器打开即可用于评审与汇报：

- **业务流程统一门户**：[docs/diagrams/flows-portal.html](docs/diagrams/flows-portal.html)（支持顶部标签与快捷键 `1`–`6` 秒切 6 大业务域 7 泳道图、场景路径高亮及点击节点查看风控与系统联动详情）
- **系统架构全景总览**：[docs/diagrams/architecture-overview.html](docs/diagrams/architecture-overview.html)（分层架构、13 个 Maven 模块依赖与数据表归属交互视图）
- **单域业务泳道图（`docs/diagrams/interactive/`）**：
  - [01 新车销售全流程](docs/diagrams/interactive/01-sales-flow.html) · [02 售后维保与配件 FIFO](docs/diagrams/interactive/02-aftersales-flow.html) · [03 采购与验收入库](docs/diagrams/interactive/03-procurement-flow.html)
  - [04 业务财务与对账月结](docs/diagrams/interactive/04-finance-flow.html) · [05 商品目录与盘点预警](docs/diagrams/interactive/05-catalog-inventory-flow.html) · [06 IAM 安全与 CRM 运营](docs/diagrams/interactive/06-iam-crm-flow.html)
- **Mermaid 源码文档**：[docs/diagrams/mermaid/](docs/diagrams/index.md#2-mermaid-源码文档mermaid)（支持 GitHub / IDE 原生渲染）

## 文档导航

| 主题 | 文档入口 |
| --- | --- |
| 系统整体架构与模块边界 | [ARCHITECTURE.md](ARCHITECTURE.md) |
| 整体架构图与 6 大业务流程图 | [docs/diagrams/index.md](docs/diagrams/index.md)（含离线门户 [flows-portal.html](docs/diagrams/flows-portal.html) 与架构总览 [architecture-overview.html](docs/diagrams/architecture-overview.html)） |
| 架构决策记录（ADR-001 ~ 005） | [docs/design-docs/index.md](docs/design-docs/index.md) |
| 已批准产品规格（6 大核心域） | [docs/product-specs/index.md](docs/product-specs/index.md) |
| 产品背景与角色定义 | [docs/PRODUCT_SENSE.md](docs/PRODUCT_SENSE.md) |
| 前端工程与双端实现约定 | [docs/FRONTEND.md](docs/FRONTEND.md) |
| 安全、权限与防机器人限流基线 | [docs/SECURITY.md](docs/SECURITY.md) |
| 阿里云与 Docker 部署、备份与运维 | [docs/RELIABILITY.md](docs/RELIABILITY.md) |
| 数据库 Schema 生成快照契约 | [docs/generated/db-schema.md](docs/generated/db-schema.md) |

## License

本项目基于 [Apache-2.0](LICENSE) 协议开源。
