# Design Docs

> 职责：登记项目级设计原则和设计决策，帮助后续维护者理解“为什么这样设计”。

## 文档列表

| 文档 | 状态 | 范围 | 最近更新 |
| --- | --- | --- | --- |
| [core-beliefs.md](core-beliefs.md) | Baseline | 长期设计信念与工作原则 | 2026-12-17 |
| [001-modular-monolith-and-multi-tenancy.md](001-modular-monolith-and-multi-tenancy.md) | Accepted | 模块化单体架构与 MySQL 多租户共享表隔离模型 | 2026-12-17 |
| [002-external-integrations-and-outbox.md](002-external-integrations-and-outbox.md) | Accepted | 外部集成适配层、OSS 直传与本地事件表（Outbox） | 2026-12-17 |
| [003-core-database-model.md](003-core-database-model.md) | Accepted | 数据库核心模型设计（全局规范、Brand→SPU→SKU 目录、中文表/字段注释、ER 图与核心表结构） | 2026-12-25 |
| [004-audit-trail-and-traceability.md](004-audit-trail-and-traceability.md) | Accepted | 全链路操作审计、字段级 Diff 追溯与热冷分层归档 | 2026-12-17 |
| [005-crm-acquisition-and-lifecycle-care.md](005-crm-acquisition-and-lifecycle-care.md) | Accepted | 用户运营体系（获客渠道归因、全周期维保提醒与关怀闭环） | 2026-12-19 |
| [006-ecs-oss-docker-production-topology.md](006-ecs-oss-docker-production-topology.md) | Accepted | 双 ECS + OSS 全容器化生产部署拓扑与平滑演进路径 | 2026-12-18 |
| [007-domain-ontology-and-agent-readiness.md](007-domain-ontology-and-agent-readiness.md) | Accepted | 领域本体模型（含商品目录与品牌六类对象）、模型体检约束与 Agent 语义层基线 | 2026-12-19 |
| [008-data-analytics-and-read-model.md](008-data-analytics-and-read-model.md) | Accepted | 数据分析模块（`erp-analytics`）只读聚合例外、混合计算与 `ana_*` 轻读模型架构 | 2026-12-20 |
| [009-hr-org-attendance-and-performance.md](009-hr-org-attendance-and-performance.md) | Accepted | 人力组织、外部考勤同步与员工绩效模块（`erp-hr`）架构与跨模块边界 | 2026-12-21 |
| [010-persistence-and-sql-boundaries.md](010-persistence-and-sql-boundaries.md) | Accepted | 持久层写法与 SQL 边界：MyBatis-Plus 默认路径、`JdbcTemplate` 白名单、参数化与测试守卫 | 2026-12-22 |
| [011-ai-help-assistant-and-knowledge-bundle.md](011-ai-help-assistant-and-knowledge-bundle.md) | Accepted | ERP 帮助助手（`erp-assistant`）L0 问答架构、构建期帮助知识包（`KnowledgeBundle`）与 OpenAI 兼容 API 接入 | 2026-12-24 |
| [012-document-time-model-and-query-standards.md](012-document-time-model-and-query-standards.md) | Accepted | 单据时间模型、全库 `DATETIME(3)` 与 `Asia/Shanghai` 规范、缺失里程碑时间补齐矩阵与列表时间查询契约 | 2026-12-25 |
| [013-document-query-pagination-and-csv-export.md](013-document-query-pagination-and-csv-export.md) | Accepted | 单据统一服务端分页、缺失台账补齐、前端通用查询栏布局与 10,000 条受控 CSV 流式导出规范 | 2026-12-25 |
| [014-single-slot-release-within-30s.md](014-single-slot-release-within-30s.md) | Accepted | 单槽 Docker 发布：构建与切换分离、优雅停机与 30 秒停机窗口 | 2026-12-26 |
| [015-agent-mcp-gateway-and-oauth.md](015-agent-mcp-gateway-and-oauth.md) | Accepted | 外部 Agent 调用网关（`erp-agent`）、官方 MCP Java SDK（Streamable HTTP）与 OAuth 2.1 / PKCE 委托授权架构 | 2026-12-26 |
| [016-cxl-ai-copilot-kit-integration.md](016-cxl-ai-copilot-kit-integration.md) | Accepted | 接入通用 AI 基础库 `cxl-ai-copilot-kit`：四块能力全量接入、薄适配层与 SPI 归属、既有存储兼容与 BuildKit 构建发布 | 2026-12-27 |
| [017-reusable-ai-platform-extraction-blueprint.md](017-reusable-ai-platform-extraction-blueprint.md) | Draft | 跨项目可复用 AI 助手与外部 Agent 网关抽象蓝图（私有包矩阵、SPI 边界、耦合剥离清单与分阶段落地路线） | 2026-12-27 |
| [018-auth-redis-shedlock-http-and-mysql-test-standardization.md](018-auth-redis-shedlock-http-and-mysql-test-standardization.md) | Accepted | 鉴权（Sa-Token + Redis）、Redis（Redisson 收敛）、定时任务（ShedLock JDBC）、前端 HTTP（axios）、MCP SDK 依赖收口与去 H2 真实 MySQL/Redis 测试底座标准化 | 2026-12-30 |

## 状态约定

- `Draft`：正在讨论，尚未生效。
- `Accepted`：已确认，可作为实现和评审依据。
- `Superseded`：已被新决策替代；保留原文并链接替代文档。

## 新增设计文档的要求

1. 每份文档聚焦一个有边界的决策，文件名使用小写 kebab-case（例如 `003-inventory-boundaries.md`）。
2. 至少包含：背景与问题、约束、决策、备选方案、影响、验证方式、状态和关联需求。
3. 创建后在本文表格中登记，并链接到 [ARCHITECTURE.md](../../ARCHITECTURE.md)、[PRODUCT_SENSE.md](../PRODUCT_SENSE.md) 或对应产品规格。
4. 决策被替代时不要删除历史记录，更新状态并指向替代文档。

## 与产品规格的分工

- 产品规格回答“用户需要什么、什么算完成”。
- 设计文档回答“为什么采用这种结构或取舍、代价是什么”。
