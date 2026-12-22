# ADR-001: 模块化单体与多租户共享表隔离模型

- 状态：Accepted
- 决策日期：2026-12-17
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[SECURITY.md](../SECURITY.md)、[RELIABILITY.md](../RELIABILITY.md)、[ADR-010 持久层写法与 SQL 边界](010-persistence-and-sql-boundaries.md)

## 背景与问题

系统定位为面向 4S 店车行集团的多租户 SaaS ERP（初期目标 10–50 个车行集团、数百家门店），需要同时覆盖整车进销存、新车销售、售后维保与配件、业务财务台账，并在阿里云 Docker 环境中部署运维。需要明确两项基础架构取舍：

1. 后端采用模块化单体还是微服务？
2. MySQL 多租户隔离采用共享库共享表、独立 Schema 还是独立数据库？

## 约束

- ERP 核心交易（锁车/放车、配件领料与库存扣减、收款结算与台账核销）要求强事务一致性。
- 初期研发与运维资源有限，需控制容器数量、发布复杂度与阿里云资源成本。
- 同一集团下多个 4S 门店既要保证财务与单据独立核算，又要支持跨门店整车/配件调拨和跨店维保履历查询。
- 必须杜绝跨租户越权读写。

## 决策

### 1. 后端采用 Maven 多模块模块化单体（Modular Monolith）

- 按业务域划分为 `erp-platform`、`erp-iam`、`erp-master`、`erp-approval`、`erp-vehicle`、`erp-sales`、`erp-aftersales`、`erp-finance`、`erp-integration` 等 Maven 子模块，通过 `erp-bootstrap` 装配为单个 Spring Boot 进程部署。
- 通过 Maven 依赖方向和包可见性约束模块边界，禁止跨模块直接访问对方的表或 Mapper。
- 跨模块写操作在单进程内共享数据库本地事务（`@Transactional`），状态联动与异步通知通过应用事件 / Outbox 解耦。

### 2. MySQL 采用共享库共享表（`tenant_id` + `store_id`）

- 所有租户级表强制包含 `tenant_id`；门店独立核算表同时包含 `tenant_id` 与 `store_id`。
- 唯一索引（如员工手机号、单据号、同租户内 VIN 等）按业务语义包含 `tenant_id`（避免租户间唯一键冲突）。
- 在 `erp-infra` 中统一配置 MyBatis-Plus `TenantLineInnerInterceptor`（强制租户过滤）与 `DataPermissionInterceptor`（按角色数据范围过滤门店/本人数据）。对协作单据与明细表采用声明式元数据：整车/配件调拨单按 `from_store_id` / `to_store_id` 放行，整车/配件采购单按 `store_id` / `target_store_id` 放行，明细表通过父单据 `EXISTS` 继承可见性；共享表使用显式白名单，未分类表 fail-closed；数据权限只控制“可见”，写动作由业务状态机与角色权限限定到具体一侧（详见 [ADR-007](007-domain-ontology-and-agent-readiness.md) O-2）。
- 明确集团内跨门店共享边界：客户档案、车辆档案（VIN 及维保履历）归属租户级共享；整车/配件库存归属门店但支持集团视角查询与跨店调拨；销售订单、维保工单、财务收付款按门店隔离。

## 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| Spring Cloud 微服务 | 独立扩缩容与独立发布 | 分布式事务（Seata/TCC）复杂度极高、排查链长、阿里云容器与运维成本成倍增加，不符合当前阶段性价比 |
| 每租户独立 Schema / 独立库 | 物理/逻辑隔离边界更强 | 数十个租户并行 Flyway DDL 迁移与连接池管理成本高，跨租户运维统计复杂；若未来出现超大集团客户，可按下方演进路线通过动态数据源路由按需迁出独立库 |

## 数据增长与分库分表演进路线

初期共享单库（阿里云 RDS MySQL 8.0）足以支撑 50 个车行集团、数百家门店前 2–3 年的业务数据量；后续按实际瓶颈分四阶段平滑演进，避免过早引入分库分表复杂度：

1. **读写分离 + 冷数据归档**：开启 RDS 只读实例承接集团汇总报表与大导出；对审计日志、Outbox 事件及 2–3 年以上的已完结工单/配件流水按时间归档至历史表或 OSS。
2. **大租户独立库（SaaS 优先演进路径）**：当头部集团数据量激增或要求物理独享时，在应用层引入按 `tenant_id` 的动态数据源路由，将该大租户整体迁至独立 RDS 实例；中小租户继续留在共享库，单租户内完全保留本地强事务与同库 JOIN。
3. **按业务域垂直分库**：依托模块化单体禁止跨模块直连对方表的约束，可将高写入/大表域（如 `erp-aftersales` 售后工单与配件、日志审计）独立拆至专用 RDS 实例。
4. **水平分库分表**：超大规模下共享库迁往阿里云 **PolarDB-X**（或应用层接入 ShardingSphere），统一以 `tenant_id` 为分片键，确保同租户数据落在同一分片内。

### 面向演进的建表与编码铁律（一期即强制执行）

1. **禁用自增主键**：所有业务表主键统一使用分布式有序 ID（Snowflake / TSID，`BIGINT`），防止大租户迁库或分片时主键冲突。
2. **`tenant_id` 为联合索引最左前缀**：所有租户业务表强制带 `tenant_id`，核心查询与联合索引以 `tenant_id` 为最左前缀（如 `(tenant_id, store_id, created_at)`），保证共享库查询性能及未来按 `tenant_id` 精准单分片路由。
3. **禁用数据库物理外键与跨模块 SQL JOIN**：引用完整性由应用层事务与唯一索引保障，避免阻塞垂直分库与迁库。
4. **唯一约束与单据号按租户隔离**：业务唯一索引必须包含 `tenant_id`（如 `uk_tenant_vin`、`uk_tenant_order_no`），确保按 `WHERE tenant_id = ?` 即可完整剥离单一租户数据。
5. **严禁跨租户写事务**：任何写事务仅作用于单个 `tenant_id`，保证将来按租户拆库或分片后仍为单库本地强事务。

## 影响与风险

- **正面影响**：开发效率高、本地强事务可靠、Flyway 迁移单一可控、阿里云 RDS/ECS 成本低。
- **主要风险**：若开发者绕过 MyBatis-Plus 拦截器（例如手写原生 SQL 忘记带 `tenant_id` 或在异步线程丢失 `TenantContext`），会导致严重跨租户泄露。
- **缓解措施**：
  1. 严格限制绕过拦截器的白名单（`erp-platform`、`erp-infra` 与 `erp-analytics` 只读例外，详见 [ADR-010](010-persistence-and-sql-boundaries.md)）。
  2. 所有异步任务与定时任务必须显式携带并恢复 `tenant_id` 上下文。
  3. 自动化集成测试必须包含跨租户与跨门店越权访问用例（见 [SECURITY.md](../SECURITY.md)）。

## 验证方式

- 模块依赖检查：Maven 编译阶段验证无循环依赖，ArchUnit（或静态规则测试）验证模块间不跨层引用对方 Mapper。
- 多租户安全测试：构造租户 A/B 与门店 1/2 测试数据，验证带租户 A Token 访问租户 B 单据 ID 时返回无权限/未找到，且所有原生 SQL 覆盖租户隔离测试。
