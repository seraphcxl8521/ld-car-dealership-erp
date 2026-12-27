# Product Specs

> 职责：登记产品需求、范围和验收标准，供设计、实现和测试共同引用。

## 当前状态

产品基线与系统架构已定稿（见 [PRODUCT_SENSE.md](../PRODUCT_SENSE.md) 与 [ARCHITECTURE.md](../../ARCHITECTURE.md)）；当前 12 份产品规格为 `Approved`，另有 1 份 `new-user-onboarding.md` 处于「暂缓/规划中（Draft）」状态；CRM 规格已按已落地代码反向补齐，销售、采购与整车、售后与配件、财务、权限、主数据、CRM、分析、HR、审计、帮助助手、外部 Agent 接入各业务域均已落地并经 Demo 与自动化测试验证。

## 文档列表

| 文档 | 状态 | 范围 | 最近更新 |
| --- | --- | --- | --- |
| [vehicle-sales-flow.md](vehicle-sales-flow.md) | Approved | 新车销售全流程（现车/期货、意向金、PDI联动、`DeliverVehicle` 交车守卫与 `SPECIAL_DELIVERY` 特批、变更与退订） | 2026-12-18 |
| [aftersales-workorder-and-parts-fifo.md](aftersales-workorder-and-parts-fifo.md) | Approved | 售后维保工单与配件 FIFO 流程（OCR接车、全量电子签章、增项确认、多付费方结算、反结算与返修） | 2026-12-18 |
| [procurement-and-inbound.md](procurement-and-inbound.md) | Approved | 整车与配件采购入库流程（门店自采/集团集采、在途验车与质损隔离、合格证质押与延期补证特批、配件分批不含税 FIFO 入库与退货） | 2026-12-18 |
| [finance-and-reconciliation.md](finance-and-reconciliation.md) | Approved | 业务财务、支付对账与月结锁账（线下转账双步确认、跨店内部抵消、日终长短款闭环、`@PeriodGuard` 账期守卫、双口径单车毛利与金蝶/用友导出） | 2026-12-18 |
| [iam-and-permissions.md](iam-and-permissions.md) | Approved | 组织架构、多租户与权限体系（五重防护、声明式数据权限与协作单据继承、门店品牌授权与组织树解耦、字段级底价/PII裁剪、跨店兼岗、企微同步与SaaS限时支持授权） | 2026-12-18 |
| [catalog-and-inventory.md](catalog-and-inventory.md) | Approved | 商品目录与库存管理（Brand→SPU→SKU 三级目录与门店品牌授权、SKU 上下架集团审批、门店限价定价、套餐BOM展开、扫码盲盘核销与库龄/安全库存/呆滞预警） | 2026-12-18 |
| [data-analytics.md](data-analytics.md) | Approved | 数据分析（经营分析：订单/库存/客户；财务分析：双口径毛利、现金流、应收账龄与特批风控、关账合规；下钻、导出审计与二期售后/CRM 扩展槽位） | 2026-12-20 |
| [hr-attendance-and-performance.md](hr-attendance-and-performance.md) | Approved | 员工部门、考勤同步与绩效考核（门店/集团部门树、员工与系统账号解耦、钉钉/企微考勤日结同步与人工修正防覆盖、考勤月度锁定、混合绩效考核与审批定档） | 2026-12-21 |
| [audit-and-traceability.md](audit-and-traceability.md) | Approved | 全链路操作审计与追溯（16 处写接口与认证链路补齐、`REQUIRES_NEW` 失败审计、`risk_level` 修复、`client_ip`/`trace_id`/`changed_fields_json`、全局审计中心、VIN 追溯与单据内嵌时间轴） | 2026-12-21 |
| [ai-help-assistant.md](ai-help-assistant.md) | Approved | ERP 帮助助手（L0 使用引导与业务规则问答、构建期帮助知识包、权限感知站内跳转、会话本人隔离、离线检索降级与限流护栏） | 2026-12-24 |
| [agent-mcp-integration.md](agent-mcp-integration.md) | Approved | 外部 Agent 调用与 MCP 接入（L1 只读洞察、统一 Tool Registry、Streamable HTTP MCP、OAuth 2.1 / PKCE 与门店子集授权、强制 PII 脱敏、独立限流与全量 AGENT 审计） | 2026-12-26 |
| [crm.md](crm.md) | Approved | 用户运营（二级渠道与活动预算、线索全生命周期与撞单提示、PII 明文审计与脱敏导出、渠道活动 ROI、关怀规则与任务、DND 与 7 天频控、触达记录、维保预约） | 2026-12-26 |
| [new-user-onboarding.md](new-user-onboarding.md) | 暂缓/规划中（Draft，未排期） | 新用户首次进入与引导流程（当前仅保留规划框架） | 2026-12-17 |

## 状态约定

- `Draft`：草稿或占位，不能作为开发承诺。
- `Approved`：已由产品负责人确认，可作为设计、实现和验收依据。
- `Implemented`：已实现并通过验收；需求变化时回到 `Draft` 或新增修订。
- `Superseded`：已被新规格替代，保留记录并链接替代文档。

## 每份规格至少包含

1. 背景、问题和目标用户。
2. 目标与非目标。
3. 前置条件、主流程、业务规则和异常场景。
4. 可验证的验收标准，明确角色、输入和预期结果。
5. 成功指标、埋点或人工衡量方式（如适用）。
6. 依赖、风险和开放问题。

## 维护规则

- 新规格使用小写 kebab-case 文件名，并在本表登记。
- 行为变化先更新规格和状态，再进入实现；已完成功能若与规格不一致，要明确记录差异。
- 视觉与交互约束见 [DESIGN.md](../DESIGN.md)，产品判断依据见 [PRODUCT_SENSE.md](../PRODUCT_SENSE.md)。
