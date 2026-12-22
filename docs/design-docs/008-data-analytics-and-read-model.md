# ADR-008: 数据分析模块（`erp-analytics`）与轻读模型架构

- 状态：Accepted
- 决策日期：2026-12-20
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[数据分析产品规格](../product-specs/data-analytics.md)、[ADR-001 模块化单体与多租户](001-modular-monolith-and-multi-tenancy.md)、[ADR-002 外部集成与 Outbox](002-external-integrations-and-outbox.md)、[ADR-003 数据库核心模型](003-core-database-model.md)、[ADR-004 操作审计追溯](004-audit-trail-and-traceability.md)、[ADR-006 双 ECS 容器化生产拓扑](006-ecs-oss-docker-production-topology.md)、[ADR-007 领域本体与 Agent 语义层](007-domain-ontology-and-agent-readiness.md)、[SECURITY.md](../SECURITY.md)

---

## 1. 背景与问题

随着新车销售、整车库存、客户车籍与业务财务台账逐步成型，集团管理层、门店总经理、财务人员与销售顾问需要统一的**经营分析（订单、库存、客户）**与**财务分析（双口径毛利、现金流、应收与特批风控、关账合规）**能力（见 [data-analytics.md](../product-specs/data-analytics.md)）。

在现有模块化单体 + 双 ECS（Docker MySQL 8.0 + Redis 7.x）架构下，引入数据分析面临四个核心架构矛盾：
1. **模块隔离与跨域关联的矛盾**：[ARCHITECTURE.md](../../ARCHITECTURE.md) 规定业务模块间禁止直连对方表或 Mapper；但典型分析指标（如「按品牌统计交车快照毛利率」）天然需要跨 `sal_delivery_record`、`sal_order`、`veh_vehicle_unit`、`mst_vehicle_sku`、`mst_brand`、`fin_vehicle_cost_item` 联合聚合，若靠 Java 内存循环调各模块 Facade，会产生严重 N+1 查询与分页/排序失真。
2. **实时性与 OLTP 主库负载的矛盾**：实时经营状态（当日交车、待复核线下转账、特批敞口）需要秒级/准实时可见；但跨月趋势、同比环比、历史库存周转天数（DIO，需历史日均在库快照）直接全表扫描明细表会拖慢核心交易库。
3. **运维复杂度与演进弹性的矛盾**：起步阶段采用双 ECS + OSS 轻运维拓扑（[ADR-006](006-ecs-oss-docker-production-topology.md)），过早引入 ClickHouse / Doris / Flink 等独立 OLAP 引擎会显著拉高基础设施与运维成本。
4. **多租户、角色分级与缓存防串权**：同一套分析接口需要同时服务集团合并（抵消内部往来）、单店管理、财务与销售顾问 `SELF` 视角，且必须严防缓存击穿或低权限角色命中高权限（含采购底价/毛利）缓存。

---

## 2. 约束

- **多租户与数据权限强隔离**：走 MyBatis 的分析查询必须经过 `TenantLineInnerInterceptor` 与声明式 `DataPermissionInterceptor`（未分类表 fail-closed）；走 `AnalyticsQueryExecutor` 的只读查询不经过拦截器，必须显式绑定 `tenant_id` 与 `AnalyticsSupport.Scope` 生成的范围。严禁信任前端传入的 `tenant_id` 或越权 `store_id`。
- **写边界绝对隔离**：数据分析模块只负责读模型与分析汇总，**严禁对任何业务域表执行 `INSERT / UPDATE / DELETE`**。
- **表结构规范（ADR-003）**：新增轻汇总表必须统一 `ana_` 前缀、使用 Snowflake/TSID `BIGINT` 主键、禁止物理外键、`tenant_id` 作为核心联合索引最左前缀、所有表和列必须带中文 `COMMENT`，并在声明式数据权限元数据表中完成分类。
- **金额精度与账期口径**：全链路按分（`BIGINT`）汇总，展示与导出阶段精确转元保留两位小数；月度快照毛利与动态累计毛利口径必须与 [finance-and-reconciliation.md](../product-specs/finance-and-reconciliation.md) 100% 一致。
- **轻运维起步**：一期不新增独立数据库或 OLAP 组件，复用现有 MySQL 8.0 + Redis 7.x。

---

## 3. 决策

### 3.1 新增独立只读模块 `erp-analytics` 与「只读聚合架构例外」

在 `backend/` 下新增独立 Maven 模块 `erp-analytics`（CQRS 轻读侧），定位于消费层：

```mermaid
flowchart TD
    Boot["erp-bootstrap"] --> Analytics["erp-analytics (只读分析域)"]
    Analytics --> Infra["erp-infra (租户/数据权限/Redis/审计)"]
    Infra --> Common["erp-common"]
    Analytics -. "只读 SQL 聚合 (ADR-008 显式例外)" .-> BizTables[("业务域表<br/>sal_* / veh_* / mst_* / fin_* / apr_*")]
    Analytics -->|"读写自身轻汇总表"| AnaTables[("分析轻汇总表<br/>ana_*")]
    Analytics -->|"短缓存 (带权限维度 Key)"| Redis[("Redis 7.x")]
```

- **模块依赖边界**：`erp-analytics` 仅依赖 `erp-infra` 与 `erp-common`，**不依赖**业务写模块（`erp-sales`、`erp-vehicle`、`erp-finance` 等），任何业务模块也不得反向依赖 `erp-analytics`，彻底避免循环依赖。
- **显式架构例外条款**：授权 `erp-analytics` 的只读查询通过 `AnalyticsQueryExecutor` / Mapper 直接对业务表执行只读 `SELECT` 聚合与下钻查询，前提是满足以下硬守卫（详见 [ADR-010](010-persistence-and-sql-boundaries.md)）：
  1. 仅允许对业务表执行 `SELECT`，禁止出现针对非 `ana_*` 表的写语句；
  2. 走 MyBatis Mapper 的分析查询受 `TenantLineInnerInterceptor` 与 `DataPermissionInterceptor` 保护；走 `AnalyticsQueryExecutor` 的 `JdbcTemplate` 只读查询不经过拦截器，必须由分析层显式绑定 `tenant_id` 与 `AnalyticsSupport.Scope` 生成的范围，禁止 `@InterceptorIgnore(tenantLine = "true")`；
  3. 仅允许对自身归属的 `ana_*` 表执行写操作（用于定时汇总与增量重算），写入统一走 `AnalyticsReadModelMapper` 的幂等 `UPSERT`；
  4. 业务表字段变更时，须在集成测试中同步验证 `erp-analytics` 查询回归。

### 3.2 混合计算策略（实时直查 + Redis 短缓存 + MySQL `ana_*` 轻汇总表）

按指标的时效需求与历史追溯属性分为两类计算路径：

| 指标类型 | 典型场景 | 计算路径 | 一致性与失效策略 |
| --- | --- | --- | --- |
| **实时/当日状态与细粒度下钻** | 当日在库台数与库龄分布、销售顾问 `SELF` 个人订单/客户、线下转账待出纳复核在途额、`SPECIAL_DELIVERY` 特批未结敞口、各门店当月关账状态、图表点击下钻明细 | 直接查询 OLTP 业务表覆盖索引 + Redis 短缓存（TTL 30–60 秒） | 下钻明细不缓存或极短缓存；关键写事件可按需触发门店维度缓存失效 |
| **跨月趋势、历史快照与月度财务汇总** | 跨月销量/成交额趋势、同比环比、整车库存周转天数（DIO 需每日在库快照）、月度双口径毛利汇总、集团合并财务月报 | 读取 MySQL 轻汇总表 `ana_*`（按日/按月定时聚合 + 事件驱动增量重算） | 保证历史趋势秒级响应，且历史库龄/在库快照可回溯 |

### 3.3 轻汇总表设计（`ana_*`，一期规划）

> 所有 `ana_*` 表均按门店级（含 `tenant_id` + `store_id`）建表，严格遵守 7 条建表强约束（含非空 `created_at`/`updated_at`、`DEFAULT CURRENT_TIMESTAMP` / `ON UPDATE CURRENT_TIMESTAMP`、中文表/列注释、0 物理外键、0 自增），并注册至 `DataTableRegistry` 为 `STORE_SINGLE`。未发布生产前直接并入单一 `V1__init_schema.sql`。

1. **`ana_daily_sales_summary`（每日销售经营汇总表）**
   - 粒度：`(tenant_id, store_id, stat_date, brand_id, spu_id)`
   - 核心指标：当日新增订单数/金额（下单口径）、当日签单数、当日交车台数/交车成交总额/整车收入/衍生收入（交车口径）、按揭台数、平均交车周期汇总分子分母、退订台数。
   - 用途：支撑跨月/跨季销售趋势、品牌/车系动销排行、门店 PK 与同比环比。

2. **`ana_daily_inventory_snapshot`（每日整车库存快照表）**
   - 粒度：`(tenant_id, store_id, snapshot_date, brand_id, spu_id)`
   - 核心指标：在途/可售/销售锁定/调拨锁定/PDI 合格/质损隔离台数；库龄分桶台数（`0-30 / 31-60 / 61-90 / 90+`）；合格证质押台数；在库采购成本占用总额（分）。
   - 用途：弥补 OLTP 只有当前状态无历史状态的问题，精准计算周期日均在库台数与库存周转天数（DIO），并支持历史库龄趋势回溯。

3. **`ana_monthly_finance_summary`（月度业务财务汇总表）**
   - 粒度：`(tenant_id, store_id, accounting_period, brand_id, is_internal_transfer)`
   - 核心指标：当期交车台数、当期交车收入、**交车账期快照成本与快照毛利**、**动态累计成本与动态毛利**、主机厂返利冲减额、负毛利台数、当期实收/实付/退款总额、违约金留存、开票台数与金额。
   - 用途：支撑月度财务分析、双口径毛利对比与集团合并报表（集团合并视角直接过滤 `is_internal_transfer = 0`）。

4. **Phase 3B-2 扩展轻汇总表（并入单一 `V1` 基线）**：
   - **`ana_daily_aftersales_summary`（每日售后维保与配件经营汇总表）**：粒度 `(tenant_id, store_id, stat_date, repair_type)`，汇总进厂台次、工单净产值、工时/配件收入、配件 FIFO 成本与售后直接毛利、返修台次、反结算次数与退补金额、当日配件出库 FIFO 成本。
   - **`ana_daily_crm_funnel_summary`（每日 CRM 获客与留存漏斗汇总表）**：粒度 `(tenant_id, store_id, stat_date, channel_id, campaign_id)`，汇总新增线索、到店/成交线索、投放花费、成交收入与交车快照毛利、关怀任务到期/履约/预约到店数。

### 3.4 汇总调度与事件驱动增量重算

- **定时汇总任务**：
  - 每日凌晨（如 `01:30`）按活跃租户清单循环，**显式初始化并清理 `TenantContext`**，生成前一日 `ana_daily_sales_summary`、`ana_daily_inventory_snapshot` 并刷新当月 `ana_monthly_finance_summary`。
  - 全部写入采用幂等 `UPSERT`（基于业务唯一键），支持任意日期/账期手工触发重跑。
- **跨期返利与反关账增量重算**：
  - 当 `fin_vehicle_cost_item` 新增/变更（例如跨季录入 `OEM_REBATE`）或 `fin_accounting_period` 发生 `REOPENED` 后调整时，通过领域事件 / Outbox 投递 `AnalyticsRecalcRequestedEvent(tenantId, storeId, accountingPeriod, vehicleUnitId)`；
  - `erp-analytics` 消费者按 `(tenantId, storeId, accountingPeriod)` 幂等重算受影响月份的 `ana_monthly_finance_summary`（跨期返利同步刷新原交车账期的动态毛利列，**严禁改写其快照毛利列**）。

### 3.5 权限隔离、字段裁剪与缓存安全

1. **三层防线**：
   - **接口层**：`@RequirePermission` 严格区分 `analytics:operating:view`、`analytics:inventory:view`、`analytics:finance:view`、`analytics:export`。销售顾问仅拥有 `analytics:operating:view`，请求库存或财务分析接口直接返回 `403`。
   - **数据层**：`STORE` / `REGION` / `ALL_TENANT` 角色走声明式数据权限；销售顾问 `SELF` 视角在经营分析订单/客户查询中强制注入 `sales_consultant_id = TenantContext.userId()`，走 OLTP 索引实时聚合（不查门店级预汇总表，避免维度膨胀）。
   - **字段裁剪层**：涉及采购价、库存资金占用额、成本总额、单车毛利与毛利率的响应字段，服务端统一校验 `vehicle:cost:view`；无权限时字段置空或裁剪。
2. **缓存 Key 防串权规范**：
   - Redis Key 必须完整包含权限维度：`ana:{tenantId}:{scopeType}:{scopeHash}:{costFlag}:{metricCode}:{queryHash}`（其中 `costFlag` 区分是否具备 `vehicle:cost:view`），杜绝跨租户、跨门店或低权限命中含毛利/底价缓存的风险。
3. **导出流式处理与审计**：
   - 导出采用流式分页查询写入 CSV/Excel（避免全量加载 OOM），单次上限 50,000 行；
   - 导出完成（或失败）前强制通过 `AuditService` 写入 `sys_audit_log(category = SENSITIVE_READ)`，记录操作人、租户、门店范围、报表编码、筛选条件摘要与行数。

### 3.6 AI Agent 只读语义层契约（ADR-007 对齐）

为支撑后续 Operational Agent 问答（如“对比本月各门店极氪车型的交车毛利率和 60 天以上库龄”），`erp-analytics` 内部沉淀统一的只读查询契约：
- 统一请求结构：`AnalyticsQuerySpec(domain, metricCodes, timeCaliber, marginCaliber, groupBy, filters, mergeInternalTransfer)`；
- 所有外部/Agent 调用只能选择白名单注册的 `metricCode` 与 `groupBy` 维度，严禁透传任意 SQL 片段；
- Agent 调用复用 `TenantContext`（`actor_type = AGENT`, `delegated_by_user_id`），执行与委托人完全一致的权限、字段裁剪与审计留痕。

---

## 4. 备选方案与取舍

| 备选方案 | 优点 | 缺点 / 未采用原因 |
| --- | --- | --- |
| **A. 纯 Facade 内存聚合**（`erp-analytics` 逐个调用 sales/vehicle/master/finance Facade） | 形式上完全不触碰他域表 | 跨 4–6 表做按品牌/门店/账期多维分组、分页、同比环比时产生大量 N+1 查询与大内存拼装，无法承载百万级流水 |
| **B. 不建新模块，分析接口散落各业务域** | 无需新增 Maven 模块 | 跨域口径（如订单+库存+毛利联动）难以统一，前端被迫多次请求拼装，权限与审计策略容易在各模块漂移 |
| **C. 起步即引入 ClickHouse / Doris + CDC** | 超大规模 OLAP 查询极快 | 与 [ADR-006](006-ecs-oss-docker-production-topology.md) 双 ECS 轻运维约束冲突，大幅增加容器内存占用、同步链路故障点与运维成本；在初期 10–50 集团规模下属过度设计 |

---

## 5. 演进路径与系统影响

### 演进路径（对外 API 与指标口径零破坏）
1. **阶段 1（起步期）**：双 ECS + MySQL 8.0 + Redis 7.x，采用本 ADR 混合模式（OLTP 覆盖索引 + `ana_*` 轻汇总表）。
2. **阶段 2（增长期）**：迁入托管 RDS 后，将 `erp-analytics` 只读查询通过数据源路由指向 **MySQL 只读从库**，彻底隔离分析查询与核心交易库 I/O。
3. **阶段 3（规模期）**：单租户千万级流水或复杂自助多维分析需求出现时，将 `ana_*` 与核心账本经 Binlog/CDC 同步至独立 OLAP 引擎（ClickHouse / Doris），`erp-analytics` 仅替换底层查询仓储实现，上层 REST API、权限裁剪与 AI 语义契约保持不变。

### 对现有系统的影响
- **架构文档**：本 ADR 转为 `Accepted` 后，需同步更新 [ARCHITECTURE.md](../../ARCHITECTURE.md) 模块清单与依赖图（新增 `erp-analytics` 并注明只读例外条款）。
- **数据库基线**：落地实现阶段新增 `ana_*` 表需走 Flyway 迁移（`V2__...` 起），同步注册到 `DataPermissionTableRegistry` 并重新生成 [db-schema.md](../generated/db-schema.md)。
- **索引补齐**：实施时需复核 `sal_order(tenant_id, store_id, created_at)`、`sal_order(tenant_id, sales_consultant_id, created_at)`、`veh_vehicle_unit(tenant_id, store_id, inbound_at)`、`fin_receivable(tenant_id, store_id, status, created_at)` 等覆盖索引，防止实时查询回表扫描。

---

## 6. 验证方式（进入实现阶段后的必检项）

1. **架构守卫测试**：自动化校验 `erp-analytics` 不依赖业务写模块、Mapper 不包含针对非 `ana_*` 表的写操作，且所有 `ana_*` 表已在声明式数据权限元数据中注册（未分类 fail-closed）。
2. **口径核对集成测试**：构造跨月下单/交车、跨期主机厂返利、反关账重算、跨店内部调拨四类场景，断言 `ana_*` 汇总值与明细账本逐分一致。
3. **权限与缓存防串权测试**：验证销售顾问直调库存/财务分析返回 `403`、仅见本人 `SELF` 订单与客户；验证管理员先查毛利写入缓存后，低权限角色查询不会命中并泄露底价/毛利字段；验证跨租户请求返回 `403`/空集。
4. **导出审计测试**：验证 CSV/Excel 导出金额精度与 `sys_audit_log(category = SENSITIVE_READ)` 落库字段完整性。
