# Architecture

> 职责：记录已确认的系统结构、模块边界、依赖关系、数据归属与运行拓扑。
> 当前状态：架构与技术选型已定稿（基线日期：2026-12-17；2026-12-18 更新生产起步拓扑为双 ECS + OSS 全容器化，并同步 ADR-007 领域本体约束，见 [ADR-006](docs/design-docs/006-ecs-oss-docker-production-topology.md) 与 [ADR-007](docs/design-docs/007-domain-ontology-and-agent-readiness.md)；2026-12-20 新增第 13 个后端模块 `erp-analytics` 只读分析域与 3 张 `ana_*` 轻汇总表，见 [ADR-008](docs/design-docs/008-data-analytics-and-read-model.md)；2026-12-21 全库 94 张业务表统一增加可空预留扩展字段 `extra_json`，并定稿第 14 个后端模块 `erp-hr` 人力组织、考勤与绩效架构，见 [ADR-009](docs/design-docs/009-hr-org-attendance-and-performance.md)；2026-12-22 定稿持久层写法与 SQL 边界，见 [ADR-010](docs/design-docs/010-persistence-and-sql-boundaries.md)；2026-12-24 新增第 15 个后端模块 `erp-assistant` ERP 帮助助手与构建期帮助知识包，全库扩充至 96 张业务表，见 [ADR-011](docs/design-docs/011-ai-help-assistant-and-knowledge-bundle.md)；2026-12-25 定稿单据时间模型（全库 `DATETIME(3)` + `Asia/Shanghai`）与统一服务端分页、受控流式 CSV 导出，见 [ADR-012](docs/design-docs/012-document-time-model-and-query-standards.md) 与 [ADR-013](docs/design-docs/013-document-query-pagination-and-csv-export.md)；2026-12-26 定稿单槽 Docker 发布与 30 秒停机窗口，见 [ADR-014](docs/design-docs/014-single-slot-release-within-30s.md)；2026-12-27 新增第 16 个后端模块 `erp-agent` 外部 Agent 调用网关、官方 MCP Java SDK、OAuth 2.1 / PKCE 委托授权与 2 张 `agt_oauth_*` 表（全库 98 张业务表），见 [ADR-015](docs/design-docs/015-agent-mcp-gateway-and-oauth.md)；2026-12-27 接入通用 AI 基础库 `cxl-ai-copilot-kit`，`erp-assistant` / `erp-agent` 作为薄适配层，`erp-infra` 保持对基础库零依赖，模块数与 98 张业务表不变，见 [ADR-016](docs/design-docs/016-cxl-ai-copilot-kit-integration.md)；2026-12-30 按 [ADR-018](docs/design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md) 完成鉴权迁入 Sa-Token + Redis（双 `StpLogic`）、Redis 全仓收敛至 Redisson 单连接池、定时任务接入 ShedLock JDBC、前端 REST/CSV 收口 axios 且 SSE 保留原生 `fetch`、MCP SDK 交由 starter 传递管理、移除 H2 并切到真实 MySQL 8.0 + Redis 7 分层测试（删除 `sys_user_session` / `plt_platform_session`，新增第三方框架表 `shedlock`，全库调整为 97 张表：96 张业务表 + 1 张框架表））。

## 1. 系统上下文与定位

`ld-car-dealership-erp` 是面向汽车经销商集团的**多租户 SaaS ERP 系统**，覆盖 **4S 店新车经销 + 售后维保一体化**业务：

- **租户模型**：1 个车行集团 = 1 个租户（`tenant_id`）；集团下设大区/品牌事业部（可选）→ 4S 门店（`store_id`）→ 部门/岗位。
- **规划策略**：全模块一次规划、分批上线；一期架构完整打通**售前主线（整车采购 → 入库/调拨 → 销售订单 → 电子签章 → 收款 → 放车交车）**、**售后主线（接车环检 → 维保工单 → 配件领料 → 结算收款）**与**业务财务台账**。
- **多端协同**：PC Web（租户 ERP 后台 + 轻量 SaaS 平台运营端）与移动端 H5/小程序（库管扫码入库/盘点、售后接车拍照环检、销售移动跟进）共用同一套后端 REST API。

```mermaid
flowchart TB
    subgraph Clients["客户端"]
        AdminWeb["Vue 3 PC 后台<br/>(租户 ERP + 平台运营)"]
        MobileApp["Vue 3 移动端 H5 / 小程序<br/>(扫码入库 / 接车环检 / 销售)"]
    end

    subgraph AliyunCloud["阿里云基础设施（仅付费 ECS + OSS，配套免费 ACR 个人版）"]
        OSS["阿里云 OSS (私有桶)<br/>业务文件 STS 直传 / 备份与审计 WORM 归档"]
        ACR["ACR 个人版 (免费)<br/>VPC 内网镜像分发"]
    end

    subgraph ECSApp["ECS-App（固定 EIP + 备案域名，VPC 内网）"]
        Nginx["erp-nginx + acme.sh/Certbot<br/>HTTPS 终止 / 静态资源 / /api 反代"]
        API["REST API & Auth Gateway<br/>(限流防机器人 + AJ-Captcha + RBAC + 多租户上下文)"]
        Modules["业务域模块<br/>组织权限 | 主数据 | 整车 | 销售 | 售后配件 | 用户运营CRM | 财务 | 审批 | 平台运营"]
        Integration["外部集成适配层 + Outbox 调度"]
        Nginx --> API --> Modules --> Integration
    end

    subgraph ECSData["ECS-Data（禁开公网 IP，仅内网放行 ECS-App）"]
        MySQL[("Docker MySQL 8.0<br/>共享库共享表 tenant_id + store_id<br/>独立云盘卷 + ROW Binlog")]
        Redis[("Docker Redis 7.x<br/>会话 / 权限缓存 / 分布式锁 / Lua 限流")]
        Backup["定时备份与归档任务<br/>每日全量 + 5~15m Binlog + 月度审计归档"]
        Backup --> MySQL
    end

    subgraph External["一期外部系统"]
        WeComDing["企业微信 / 钉钉<br/>(扫码登录 + 组织同步 + 告警)"]
        ESign["电子签章<br/>(购车合同 / 维保委托书)"]
        Pay["聚合支付 / POS<br/>(收款 / 退款 / 对账)"]
        OCR["行驶证 / VIN OCR"]
        SMS["阿里云短信<br/>(CRM 关怀 / 验证码)"]
    end

    AdminWeb -->|"HTTPS (443)"| Nginx
    MobileApp -->|"HTTPS (443)"| Nginx
    AdminWeb -. "STS 直传/预览" .-> OSS
    MobileApp -. "STS 直传/预览" .-> OSS
    Modules -->|"VPC 内网 3306"| MySQL
    Modules -->|"VPC 内网 6379"| Redis
    Integration -->|"OSS 内网 Endpoint"| OSS
    Backup -->|"OSS 内网 Endpoint"| OSS
    Integration --> WeComDing
    Integration --> ESign
    Integration --> Pay
    Integration --> OCR
    Integration --> SMS
```

## 2. 技术栈总览

| 层级 | 选型 | 说明 |
| --- | --- | --- |
| 后端语言与框架 | Java 21 + Spring Boot 3.x | 虚拟线程友好、LTS 长期支持 |
| 持久层与迁移 | MyBatis-Plus + Flyway + MapStruct | MyBatis-Plus 为默认持久层并负责租户与数据权限拦截；`JdbcTemplate` 仅在白名单模块保留；`erp-assistant` 仅依赖 `erp-common` 与 `erp-infra`；Flyway 管理 SQL 版本迁移（见 [ADR-010](docs/design-docs/010-persistence-and-sql-boundaries.md)、[ADR-011](docs/design-docs/011-ai-help-assistant-and-knowledge-bundle.md)） |
| 主数据库 | MySQL 8.0（生产起步：`ECS-Data` Docker MySQL 8.0 + OSS 全量/Binlog 备份；后续可平迁 RDS） | 共享库共享表多租户，InnoDB 强事务 |
| 缓存与锁 | Redis 7.x（生产起步：`ECS-Data` Docker Redis 7.x；后续可平迁 Tair）+ Sa-Token 1.44.0 + Redisson 3.52.0 | Sa-Token 有状态会话与权限缓存；全仓经 `redisson-spring-boot-starter` 共用单连接池，`RLock` 分布式锁（防车源/配件超卖）、`RScript` 滑动窗口限流、`RBucket`/`RAtomicLong` 安全状态与分析缓存（ADR-018） |
| 定时任务与分布式锁 | Spring Scheduling + ShedLock 6.11.0（JDBC `shedlock` 表 + `usingDbTime()`） | 全部 5 个 `@Scheduled` 任务加 `@SchedulerLock` 防多实例重复执行，数据库权威时钟抗 Redis 重启丢锁（ADR-018） |
| 对象存储 | S3 兼容（本地 MinIO / 生产阿里云 OSS） | 私有桶存环检照、合同、证件（客户端 STS 直传）及数据库备份/审计 WORM 归档 |
| 异步与可靠事件 | Spring ApplicationEvent + MySQL 本地事件表（Outbox） | 一期不引入独立 MQ，降低容器与运维复杂度 |
| PC 前端 | Vue 3 + TypeScript + Vite + Pinia + Element Plus + axios | 租户/平台双 axios 实例；助手 SSE 保留原生 `fetch` 薄桥接，详见 [docs/FRONTEND.md](docs/FRONTEND.md) 与 ADR-018 |
| 移动端 | Vue 3 + TypeScript + Vant / uni-app | 覆盖 H5 与小程序，复用类型与 API 契约 |
| 容器与部署 | Docker Compose（双 ECS 生产起步：`ECS-App` + `ECS-Data`）+ 免费 ACR 个人版 + OSS | 详见 [docs/RELIABILITY.md](docs/RELIABILITY.md) 与 [ADR-006](docs/design-docs/006-ecs-oss-docker-production-topology.md) |

## 3. 应用形态与模块划分（Modular Monolith）

后端采用**模块化单体**（Maven 多模块工程），按业务域强隔离打包为单个 Spring Boot 服务运行，兼顾 ERP 重事务强一致性与 Docker 运维简洁性，同时在代码层保留未来按域拆分为独立服务的边界。

### 3.1 模块清单与职责边界

| 模块名 | 类型 | 核心职责 | 不负责 |
| --- | --- | --- | --- |
| `erp-common` | 共享内核 | 通用异常、统一响应、基础枚举、Tenant/Store 上下文、脱敏与工具类 | 任何具体业务逻辑或表实体 |
| `erp-infra` | 基础设施 | MyBatis-Plus 租户/数据权限拦截器、账期横切守卫（`@PeriodGuard` 注解/AOP 与 `PeriodPolicy` SPI）、Redis 分布式锁与防机器人滑动窗口限流/人机风控、OSS/MinIO 客户端、Outbox 调度器、审计切面 | 业务规则判断 |
| `erp-platform` | 平台运营域（Demo 已实现） | SaaS 租户开通（初始化首店、11 个内置角色与集团管理员，通过 `erp-iam` 的 `IamProvisioningFacade`）、套餐/配额、租户暂停/恢复、限时技术支持授权与只读 `IMPERSONATED` 代登、平台审计 `plt_audit_log` | 租户内部业务单据；平台端默认零业务可见 |
| `erp-iam` | 组织与权限域 | 门店主表（`sys_store`）、门店授权品牌关系（`sys_store_brand`）、系统登录账号（`sys_user`）、RBAC（菜单/按钮/API）、数据权限规则、扫码登录与离职秒级踢下线 | 业务审批单细节；人事部门树、无账号一线员工档案、考勤与绩效（归 `erp-hr`） |
| `erp-hr` | 人力组织与绩效域（Demo 已实现） | 集团/门店多级部门树（`hr_department`）、员工人事档案（`hr_employee`，可选关联 `sys_user`）、钉钉/企业微信组织与考勤日结同步、考勤人工修正防覆盖与月度锁定、混合绩效考核方案与考核单（定档复用 `erp-approval`） | 系统登录鉴权与 RBAC 角色管理（归 `erp-iam`）、复杂班次排班引擎、薪酬发薪与个税核算 |
| `erp-master` | 主数据域 | 品牌、整车 SPU/SKU、配件 SPU/SKU、仓库/库位、供应商、**集团共享客户档案与车辆档案（VIN 车籍/维保履历）**、文件对象与 `FileObjectFacade` | 库存数量变更与资金流水 |
| `erp-approval` | 审批引擎域（Demo 已实现） | 轻量可配置多级审批规则（声明式条件、按角色/门店/金额阈值，含 `SPECIAL_DELIVERY`、`AFTER_DISCOUNT`、`PERIOD_REOPEN`、`AFTER_TRANSFER`、`AFTER_STOCKTAKE`、`AFTER_REVERSAL`）、通用待办/我发起/审批中心、审批结果事件回调 | 具体业务单据的状态落库 |
| `erp-vehicle` | 整车进销存域 | 整车采购订单、入库（VIN 扫码）、在库状态机、PDI 检查、库龄统计、**跨门店调拨单** | 客户销售报价与收款 |
| `erp-sales` | 新车销售域 | 报价与新车销售订单、锁车/解车、精品/金融保险附加项、销售合同业务状态与签章业务关联、**`DeliverVehicle` 交车放行守卫**与 `SPECIAL_DELIVERY` 特批例外 | 整车底账修改（调用 `erp-vehicle` API）、线索运营、通用电子签章流程与文件归档（归 `erp-integration`） |
| `erp-crm` | 用户运营域 | 二级获客渠道与市场活动归因、轻量线索池与撞单提示、购车后全周期维保提醒/续保/年检/关怀规则引擎、双轨触达与维保预约闭环 | 销售成交单据与工单施工执行（通过领域事件订阅联动） |
| `erp-aftersales` | 售后与配件域 | 接车环检（OCR+拍照）、维保工单、工时项目、配件采购/入库/盘点/跨店调拨、工单领料/退料、完工质检 | 最终资金实收（调用 `erp-finance`） |
| `erp-finance` | 业务财务域 | 应收/应付台账、定金/尾款/退款、售后结算收款、聚合支付/POS 流水与日终对账、**会计期间管理与 `PeriodPolicy` 实现**、单车成本与双口径毛利核算、开票记录、财务导出（金蝶/用友模板） | 会计科目总账与借贷凭证 |
| `erp-analytics` | 只读数据分析域（CQRS 轻读侧，第 13 个后端模块） | 经营分析 5 个 Tab（订单/库存/客户/售后维保/CRM 获客与留存）、财务分析 4 个 Tab（双口径毛利/现金流/风控敞口/关账合规与集团合并抵消）、`ana_*` 轻汇总表定时与事件增量重算、Redis 防串权短缓存、流式 UTF-8 BOM CSV 审计导出、白名单只读查询契约 `POST /api/analytics/query`；仅依赖 `erp-common` 与 `erp-infra` | 任何业务域写操作、审批状态机、AI 自由 SQL 查询、二期预测/预算分析 |
| `erp-assistant` | ERP 帮助助手域（第 15 个后端模块，Demo 已实现，`cxl-ai-copilot-kit` 薄适配层） | L0 只读使用问答（操作指引、业务规则与口径、拦截排查）、构建期 `KnowledgeBundle` 加载与内存 BM25 检索、OpenAI 兼容 SSE + Tools 客户端、离线检索降级、本人会话历史与点踩反馈、限流与保留策略；依赖 `erp-common`、`erp-infra` 与 `cxl-ai-copilot-kit` 的助手 Starter，并宿主实现共用 SPI（`PrincipalResolver` / `AiRateLimiter` / `IdGenerator`）与既有表 Store | 实时业务数据查询、任何业务写操作或审批发起、租户自定义知识上传或自填 API Key（归 L1/L2 后续能力） |
| `erp-agent` | 外部 Agent 调用网关（第 16 个后端模块，已实现，`cxl-ai-copilot-kit` 薄适配层，见 [ADR-015](docs/design-docs/015-agent-mcp-gateway-and-oauth.md)） | 统一 `AgentToolRegistry`（对外暴露官方 MCP Java SDK 2.2.1 Streamable HTTP `/mcp` 与可选 REST Tool 端点 `/api/agent/tools`，并预留给内置 `erp-assistant` 复用；MCP SDK 由 `agent-mcp-spring-boot-starter` 传递提供，本模块不直接声明依赖）、OAuth 2.1 / PKCE 远程授权与受控 DCR（含按 IP 限流）、门店子集委托与单应用撤销、`TenantStatusPolicy` 租户状态校验、首批 4 组 8 个 L1 只读洞察工具、强制 PII 脱敏、独立限流（30/分、1000/天）与全量 `AGENT` 审计；接入 `agent-mcp-spring-boot-starter` 与 `agent-oauth-spring-boot-starter`，Agent 专属 SPI 与 `OAuthClientStore` / `OAuthGrantStore` 适配保留在本模块；单向只读编排各业务域与 `erp-analytics`，仅依赖 `erp-common`/`erp-infra`/`erp-assistant` 及只读 Facade | 任何非 `agt_*` 业务表写操作、L2/L3 写动作（留后续阶段）、L4 高危动作（永不注册）、客户明文 PII 解密、自由 SQL |
| `erp-integration` | 外部集成域（规划中，尚未建 Maven 模块） | 目标职责：统一外部适配层（企微/钉钉、通用电子签章合同 `ext_esign_contract`、聚合支付/POS、行驶证/VIN OCR）、回调验签与幂等网关、经 `FileObjectFacade` 登记/读取签章 PDF；当前 Demo 仅由 `erp-infra` 提供模拟电子签章与支付单能力 | 业务状态机决策（销售与售后各自保留业务状态机） |
| `erp-bootstrap` | 启动装配层 | Spring Boot 启动入口、全局配置、Flyway 迁移脚本聚合、OpenAPI 文档 | 业务逻辑 |

### 3.2 模块依赖规则（强约束）

```mermaid
flowchart TD
    Boot["erp-bootstrap"] --> Platform["erp-platform"]
    Platform --> IAM
    Platform --> Infra
    Boot --> IAM["erp-iam"]
    Boot --> Sales["erp-sales"]
    Boot --> CRM["erp-crm"]
    Boot --> Aftersales["erp-aftersales"]
    Boot --> Finance["erp-finance"]
    Boot --> Vehicle["erp-vehicle"]
    Boot --> Analytics["erp-analytics"]
    Boot --> HR["erp-hr"]
    Boot --> Assistant["erp-assistant"]
    Boot --> Agent["erp-agent"]
    Analytics --> Infra
    HR --> Infra
    HR --> Approval
    Assistant --> Infra
    Agent -. "只读 Facade / 端口" .-> Sales
    Agent -. "只读 Facade / 端口" .-> Vehicle
    Agent -. "只读 Facade / 端口" .-> Aftersales
    Agent -. "只读 Facade / 端口" .-> CRM
    Agent -. "只读 Facade / 端口" .-> Finance
    Agent -. "只读 Facade / 端口" .-> Master
    Agent --> Analytics
    Agent --> Assistant

    Sales --> Vehicle
    Sales --> Finance
    Sales --> Master["erp-master"]
    Sales --> Approval["erp-approval"]
    Sales -. "目标依赖（未建）" .-> Integration["erp-integration（规划）"]
    Sales --> CRM
    CRM --> Infra

    CRM --> Master

    Aftersales --> Finance
    Aftersales --> Master
    Aftersales --> Approval
    Aftersales -. "目标依赖（未建）" .-> Integration

    Vehicle --> Master
    Vehicle --> Approval
    Vehicle --> Finance
    Finance --> Master
    Finance --> Approval
    Finance -. "目标依赖（未建）" .-> Integration
    IAM -. "目标依赖（未建）" .-> Integration
    Integration -.-> Master

    Boot --> Approval["erp-approval"]
    Boot --> Master
    Boot --> Infra
    Platform --> Infra["erp-infra"]
    IAM --> Infra
    Master --> Infra
    Approval --> Infra
    Vehicle --> Infra
    Sales --> Infra
    CRM --> Infra
    Aftersales --> Infra
    Finance --> Infra
    Integration --> Infra
    Infra --> Common["erp-common"]
```

1. **禁止跨模块直连对方数据库表或 Mapper**：模块间只能通过对方暴露的 Java Service/Facade 接口或领域事件通信。
2. **禁止循环依赖**：例如 `erp-sales` 可调用 `erp-vehicle` 锁车/放车，`erp-vehicle` 不得反向依赖 `erp-sales`；状态回传通过领域事件解耦。
3. **审批与回调反向解耦**：`erp-approval` 和 `erp-integration`（支付/签章异步回调）不依赖具体业务模块，统一发布领域事件（或经 Outbox 投递）由各业务模块订阅消费。
4. **电子签章合同与文件归档边界**：`erp-integration` 可单向依赖 `erp-master`，仅通过 `FileObjectFacade` 登记/读取签章 PDF 到 `mst_file_object`；`ext_esign_contract.signed_file_id` 逻辑引用 `mst_file_object.id`，不建物理外键；`erp-master` 不得反向依赖 `erp-integration`。销售与售后各自保留业务状态机，电签状态是子状态，不替代销售订单或维保工单状态。
5. **CRM 当前实现边界**：`erp-sales` 通过 `CrmLeadFacade` 单向调用 `erp-crm` 固化成交归因；`erp-crm` 暂通过内部 `CrmMessageProvider` SPI 发送消息，不新增 `erp-integration` 模块。交车与离厂事实先写 `sys_outbox_event`，由 `erp-crm` 幂等消费；整车合格证移交通过 `CertificateHandedOverEvent` 领域事件回填 `sal_delivery_record`，`erp-vehicle` 不反向写销售表。
6. **CRM 跨模块端口**：`erp-aftersales` 不依赖 `erp-crm`，预约校验与到店回填通过 `erp-infra` 的 `AppointmentLookup` 端口，由 `erp-crm` 实现；CRM 派发/分配顾问时通过 `erp-infra` 的 `StoreStaffQuery` 端口读取 IAM 提供的门店活跃员工与门店列表；CRM 的撞单已成交判断与 ROI 成交汇总通过 `erp-infra` 的 `SalesDealQuery` 端口读取销售事实；CRM 读取整车动力类型/品牌通过 `CrmReferenceQuery` 端口由 `erp-master` 实现；定时扫描活跃租户通过 `ActiveTenantQuery` 端口由 `erp-platform` 实现。`erp-crm` 不直接查 IAM/销售/主数据/平台表，也不在 Maven 中新增对 `erp-iam`/`erp-sales`/`erp-platform` 的依赖。
7. **数据分析只读例外条款（ADR-008、ADR-010）**：`erp-analytics` 是独立的 CQRS 只读分析模块，**只依赖 `erp-common` 与 `erp-infra`**，不依赖任何业务写模块，任何业务模块也不得反向依赖 `erp-analytics`。作为显式架构例外，`erp-analytics` 的只读查询可通过 `AnalyticsQueryExecutor` / Mapper 对业务表执行只读 `SELECT` 聚合与下钻，但必须满足：① 非 `ana_*` 表禁止任何 `INSERT/UPDATE/DELETE`（架构守卫测试强制）；② 走 MyBatis Mapper 的查询由 `TenantLineInnerInterceptor` 与 `DataPermissionInterceptor` 保护，走 `AnalyticsQueryExecutor` 的 `JdbcTemplate` 只读查询由分析层显式绑定 `tenant_id` 与 `AnalyticsSupport.Scope` 范围，禁止 `@InterceptorIgnore(tenantId = true)`；③ 仅允许对自身 `ana_*` 轻汇总表写入，统一走 `AnalyticsReadModelMapper` 的幂等 `UPSERT`；④ 业务表字段变更须同步回归 `Phase3BDataAnalyticsIntegrationTest`。缓存 Key 必须包含 `ana:{tenantId}:{scopeType}:{scopeHash}:{costFlag}:{metricCode}:{queryHash}`，底价/毛利字段按 `vehicle:cost:view` 角色裁剪，销售顾问经营分析强制 `SELF`。
8. **人力组织与绩效边界（ADR-009）**：`erp-hr` 仅依赖 `erp-common`、`erp-infra` 与 `erp-approval`，禁止直连 `erp-sales`、`erp-aftersales`、`erp-crm`、`erp-iam` 数据库表或产生循环依赖。员工绩效的业务量化自动取数通过 `erp-infra` 的 `PerformanceMetricProvider` 只读 SPI 端口由各业务域各自实现；员工离职通过 `EmployeeResignedEvent` 通知 `erp-iam` 禁用关联账号并秒级踢下线，绝不覆盖本地业务角色。
9. **持久层与 SQL 边界（ADR-010）**：业务模块的实体读写统一走 MyBatis-Plus Mapper；`JdbcTemplate` 只在 `erp-analytics`（只读聚合）、`erp-platform`（平台表）与 `erp-infra`（基础设施）白名单模块保留，业务模块存量 `JdbcTemplate` 已全部清零（基线文件为空）。所有 SQL 值必须参数化，禁止拼接数值/输入与 `${}`；`erp-analytics` 的 Service 不得直接注入 `JdbcTemplate`，SQL 文本统一放在 `analytics/infrastructure` 的查询类或 Mapper，`ana_*` 写入统一走 `AnalyticsReadModelMapper`。守卫由 `ModuleBoundaryArchitectureTest` 持续检查应用层 SQL 字面量、Mapper 跨模块访问、租户谓词与 `@InterceptorIgnore`。
10. **权限与组织边界（一期口径）**：一期以内置角色模板（`sys_role` + `sys_user_role`）为主，`REGION` 大区数据范围由 `erp-iam` 的授权门店集合（`sys_user_role.scope_store_id` → `StoreAccessService.permittedStores`）核算；`hr_department` 仅归 `erp-hr` 人事组织，不参与权限核算。`sys_role_permission` 动态权限码与重型 `sys_org_unit` 组织树归入二期。
11. **帮助助手边界（ADR-011）**：`erp-assistant` 仅依赖 `erp-common` 与 `erp-infra`，不读取业务表实时数据、不执行任何业务写操作或审批；只读取构建期生成的 `KnowledgeBundle`（`docs/help/**`、产品规格、`GLOSSARY.md`、前端路由与后端守卫摘要），并通过部署级 `ERP_AI_*` 配置可选调用 OpenAI 兼容 API；无 Key 或外部模型异常时自动降级为离线检索。对话记录 `ai_assistant_session` / `ai_assistant_message` 按 `(tenant_id, user_id)` 本人隔离，任何角色不可跨用户读取；对外发送排除业务单据与客户 PII。前端仅在租户后台提供右下角抽屉，不覆盖平台运营端与移动端。
12. **外部 Agent 调用网关边界（ADR-015）**：`erp-agent` 仅依赖 `erp-common`、`erp-infra`、`erp-analytics`、`erp-assistant` 与各业务域只读 Facade/查询服务，任何业务模块不得反向依赖或导入 `erp-agent`；`erp-agent` 仅可对自身 `agt_oauth_client` / `agt_oauth_grant` 执行写操作，禁止任何非 `agt_*` 业务表 DML、禁止 `JdbcTemplate` 写入、禁止自由 SQL；`/mcp` 与 `/api/agent/tools/**` 由 `AgentTokenAuthInterceptor` 独立鉴权，不接受人工会话 Token；工具输出经 `AgentPiiSanitizer` 强制脱敏手机号与身份证号，不注册任何明文 PII 解密工具；门店范围强制取 `员工当前授权门店 ∩ grant.allowed_store_ids`，并将 `ALL_TENANT`/`REGION` 收窄为仅该交集的门店范围。守卫由 `ModuleBoundaryArchitectureTest` 与 `AgentMcpGatewayIntegrationTest`/`AgentOAuthIntegrationTest` 强制检查。
13. **通用 AI 基础库薄适配边界（ADR-016）**：`erp-assistant` 与 `erp-agent` 均作为 `cxl-ai-copilot-kit` 的薄适配层，保持 16 个后端模块结构与 `ModuleBoundaryArchitectureTest` 守卫不变；`erp-infra` 对 `cxl-ai-copilot-kit` **零依赖**，共用 SPI（`PrincipalResolver` / `AiRateLimiter` / `IdGenerator`）归属 `erp-assistant`，Agent 专属 SPI 归属 `erp-agent`；4 个 Store SPI（`AssistantSessionStore` / `AssistantMessageStore` / `OAuthClientStore` / `OAuthGrantStore`）基于既有 MyBatis-Plus Mapper 实现，不启用基础库默认 `JdbcClient` 存储、不改 `V1` 基线；对外 OAuth/MCP、`/api/assistant/*`、`/api/agent/tools`、`erp:l1:read` 与 `ERP_AI_*` / `ERP_AGENT_*` 兼容，内置助手维持 `assistant-tools: []` L0 边界。
14. **鉴权、Redis、定时任务与真实数据库测试底座（ADR-018）**：租户员工与平台运营会话分别使用 Sa-Token `StpLogic("tenant")` / `StpLogic("platform")` 双通道物理隔离，平台只读技术支持代登继续走独立 `plt_support_session`；登录态与业务锁/限流/安全状态全部存 Redis，全仓仅通过 `redisson-spring-boot-starter` 维护单一连接池，禁止重新引入 `StringRedisTemplate`、阻塞 `KEYS` 或 `erp.redis.enabled` 内存降级；全部 `@Scheduled` 任务必须加 `@SchedulerLock`（ShedLock JDBC `shedlock` 表 + `usingDbTime()`），仅实例本地知识包热重载不加锁；MCP Java SDK 完全由 `agent-mcp-spring-boot-starter` 传递提供，业务/网关模块禁止直接 import `io.modelcontextprotocol.*` 或重复声明 MCP SDK 直接依赖；已移除 H2，`make verify-backend` 只跑非 integration 单测与静态门禁，`make verify-integration` 连接真实 Docker MySQL 8.0 `erp_test` + Redis DB 1，演示/E2E 使用 `erp_demo` + Redis DB 0。

## 4. 数据归属、多租户隔离与一致性

详细决策论证见 [ADR-001](docs/design-docs/001-modular-monolith-and-multi-tenancy.md)。

### 4.1 多租户与门店数据归属矩阵

所有业务表均位于同一 MySQL 数据库（共享库共享表），按归属层级分为三类：

| 数据级别 | 必含隔离字段 | 集团内可见与操作边界 | 典型表/实体 |
| --- | --- | --- | --- |
| 平台级 | 无 `tenant_id` | 仅 `erp-platform` 管理员可访问 | 租户表、套餐表、全局字典 |
| 租户级（集团共享） | `tenant_id` | 同租户内跨门店共享读取与协作，严禁跨租户访问 | 组织架构、品牌/SPU/SKU 目录、**客户档案、车辆档案（VIN）及维保履历** |
| 门店级（独立核算） | `tenant_id` + `store_id` | 默认按门店隔离；整车/配件库存允许集团视角只读查询与跨店调拨；调拨单、集采直发采购单对协作双方门店可见（明细继承父单据）；其余销售/工单/财务单据按门店严格隔离；共享数据仅限显式白名单 | 整车库存、配件库存、调拨单、采购单、销售订单、维保工单、应收应付、收退款流水、发票记录 |

### 4.2 强隔离实现机制
- **请求上下文**：网关/拦截器从已校验的 Token 中提取 `tenant_id`、`user_id`、`current_store_id` 与数据权限范围（`ALL_TENANT` / `REGION` / `STORE` / `SELF`），写入 `TenantContext`（请求结束必须清理）。严禁信任前端请求体/URL 参数中传入的 `tenant_id`。
- **ORM 自动注入**：MyBatis-Plus `TenantLineInnerInterceptor` 对所有租户表自动拼接 `tenant_id = ?`；`DataPermissionInterceptor` 按声明式元数据生成范围过滤：`store_id IN (...)`、`owner_id = ?`，或协作单据的双门店放行条件。上述拦截器只对 MyBatis 语句生效；`JdbcTemplate` 查询不经过拦截器，按 [ADR-010](docs/design-docs/010-persistence-and-sql-boundaries.md) 仅限白名单模块并显式绑定 `tenant_id` 与数据权限范围。
- **数据权限声明式元数据（ADR-007 O-2）**：
  - 单店单据按 `store_id` 过滤；整车/配件调拨单按 `from_store_id` / `to_store_id` 放行；整车/配件采购单按 `store_id` / `target_store_id` 放行；
  - 明细表通过父单据 `EXISTS` 继承可见性：`veh_purchase_order_item.po_id` → `veh_purchase_order`、`aft_part_purchase_order_item.po_id` → `aft_part_purchase_order`、`veh_transfer_order_item.transfer_order_id` → `veh_transfer_order`；不改变明细表结构；
  - 集团共享表使用显式白名单；所有业务表必须在启动与自动化测试中校验已分类，未分类表在 fail-closed 下默认拒绝；
  - 跨店查库走显式只读 Query Facade。
- **可见与可写分离**：数据权限只决定“可见”；写动作由业务状态机前置条件 + 角色权限约束到具体一侧：调出库管只能发货、调入库管只能收货；采购由发起方审批/取消、目标门店确认收货。
- **异步与定时任务**：Outbox 消费者和定时任务执行前必须显式恢复任务载荷中的 `tenant_id` 上下文，禁止无上下文裸跑业务查询。

### 4.3 事务边界与并发控制
- **核心本地强事务**：在单体进程内使用 `@Transactional` 保证关键状态与库存/账务原子更新（如：销售订单锁车 + 整车状态改为 `LOCKED`；工单领料 + 配件库存扣减与流水写入）。
- **防超卖并发控制**：整车（按 `VIN`）和配件（按 `store_id + part_sku_id`）库存扣减/锁定采用 **Redis 分布式锁 + 数据库乐观锁（`version`）或条件更新（`WHERE stock >= qty`）** 双重防护。
- **跨外部系统一致性（Outbox）**：凡涉及外部调用（电子签章发起、企微同步、支付结果通知下游），在本地业务事务内同时写入 `sys_outbox_event` 表，由后台调度器异步投递并支持指数退避重试与死信告警，详见 [ADR-002](docs/design-docs/002-external-integrations-and-outbox.md)。
- **会计关账期守卫**：受保护写 Action 通过 `erp-infra` 的 `@PeriodGuard` 显式传入 `(storeId, accountingPeriod)`；跨店动作一次传入多组并逐店校验，任一门店账期为 `CLOSED` 或未获审批的 `REOPENED` 时整笔回滚。`erp-finance` 实现 `PeriodPolicy`：当前自然月首次写入可幂等懒创建 `OPEN`，历史/未来账期缺失、`CLOSED` 或策略缺失 fail-closed；反关账按“门店 + 账期”授权，期间每笔写入仍审计，调整完成后财务手动复关；`erp-vehicle` 不因此依赖 `erp-finance`。
- **Phase 2 模块协作边界**：`erp-vehicle` 在整车调拨收车后通过 `erp-finance` 的 `ReceivableFacade` / `PayableFacade` 生成内部应收与应付，不直写 `fin_*` 表；`erp-finance` 的退款放款发布 `RefundApprovedEvent`，由 `erp-sales` 监听后解锁 VIN 并将销售订单置 `CANCELLED`（财务不直写 `sal_order`/`veh_vehicle_unit`）；`erp-aftersales` 反结算审批通过且存在应退金额时调用 `RefundFacade` 创建统一退款单。

### 4.4 数据规模演进与分库分表预留约束
- 演进顺序：**双 ECS 自建 Docker MySQL/Redis 起步 → 迁回托管 RDS/Tair + ALB 消除单点 → RDS 读写分离与冷数据归档 → 大租户按 `tenant_id` 动态路由独立库 → 按业务域垂直分库 → 阿里云 PolarDB-X / ShardingSphere 按 `tenant_id` 水平分片**（详见 [ADR-001](docs/design-docs/001-modular-monolith-and-multi-tenancy.md) 与 [ADR-006](docs/design-docs/006-ecs-oss-docker-production-topology.md)）。
- 建表与编码必须遵守 7 条强约束：**禁用自增主键（统一 Snowflake/TSID `BIGINT`）、`tenant_id` 作为核心联合索引最左前缀、禁用数据库物理外键与跨模块 SQL JOIN、业务唯一索引包含 `tenant_id`、严禁跨租户写事务、所有表必须带中文表备注且所有字段必须带中文列注释（MySQL `COMMENT`）、所有业务表必须具备非空 `created_at`（`DEFAULT CURRENT_TIMESTAMP`）与 `updated_at`（`DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP`）且由 `SchemaInitIntegrationTest` 强制门禁**；同时全库每一张业务表必须具备可空 `extra_json JSON NULL COMMENT '预留扩展JSON（NULL表示未使用）'`（详见 [ADR-003](docs/design-docs/003-core-database-model.md) 与 [core-beliefs.md](docs/design-docs/core-beliefs.md)）。第三方框架表仅在显式白名单下豁免上述审计列/扩展列约束：`shedlock` 已在 `DataTableRegistry`、`ErpTenantLineHandler` 与 Schema 门禁登记，当前全库共 97 张表（96 张业务表 + 1 张 `shedlock` 框架表）。
- **单据时间模型与查询导出（ADR-012、ADR-013）**：96 张业务表 294 个时间列统一使用 `DATETIME(3)`（`shedlock` 的 2 个 `TIMESTAMP(3)` 列按第三方框架表豁免），统一时区 `Asia/Shanghai`；列表类单据统一服务端分页与筛选（前端 `useDocumentQuery` + `DocumentFilterBar` / `DocumentPager` / `DocumentCountHint`），受控 CSV 导出默认为 10,000 条上限，经 `DocumentExportService` 做权限校验、手机号脱敏、限流与双留痕审计。

## 5. 核心业务状态机与审批边界

以下高风险单据强制采用显式状态机管理，禁止直接任意修改状态字段：

1. **整车库存状态机**：`IN_TRANSIT（在途）` → `IN_STOCK（在库）` ⇄ `TRANSFER_LOCKED（调拨锁定）` / `SALES_LOCKED（销售锁定）` → `PDI_PASSED（PDI合格）` → `DELIVERED（已交车）`。
2. **新车销售订单状态机**：`DRAFT` → `PENDING_APPROVAL（特价/政策审批）` → `SIGNED（已签电子合同）` → `DEPOSIT_PAID（已付定金）` → `FULL_PAID（已结清）` → `DELIVERY_APPROVED（放车审批通过）` → `DELIVERED（已交车）`（任意未交车阶段可经审批流转至 `REFUNDING` → `CANCELLED`）。
3. **售后维保工单状态机**：`RECEPTION（接车环检）` → `ESTIMATED（已报价）` → `DISPATCHED（已派工/领料）` → `IN_REPAIR（施工中）` → `QC_PASSED（质检通过）` → `SETTLED（已结算收款）` → `CLOSED（已离厂）`（折让/免单需触发审批）。
4. **必须触发审批与审计的高风险动作**：销售特价/超额让利、退定/退款、整车跨店调拨、大额采购、按揭尾款未到账特批放车（`FINANCE_BALANCE`）、合格证未到先交车后补证特批（`CERT_DEFERRED`）、售后工单折让/免单、库存盘盈盘亏核销、反关账。两类放车例外统一走 `apr_rule.biz_type = SPECIAL_DELIVERY`，店长 + 财务双审批，同一审批实例可同时覆盖两类例外，无裸跳过开关；`DeliverVehicle` 为唯一服务端放行守卫。

## 6. 外部系统与集成边界

所有第三方集成统一收口在 `erp-integration`，通过接口隔离厂商差异，详见 [ADR-002](docs/design-docs/002-external-integrations-and-outbox.md)：

| 外部系统 | 一期场景 | 关键架构约束 |
| --- | --- | --- |
| 企业微信 / 钉钉 | 扫码登录（`erp-iam`）、部门/员工与每日考勤日结单向同步（`erp-hr`） | 单租户二选一（钉钉/企微/本地手工），密钥加密存储；外部组织绑定本地 `tenant_id` 与门店，保留本地账号回退能力；考勤人工修正受保护不被自动同步覆盖 |
| 电子签章 | 购车合同、补充协议、售后维保委托书在线签署与归档 | 通用电子签章合同归 `erp-integration`（`ext_esign_contract`），负责签章流程、回调与文件归档；销售/售后保留业务状态机并通过 Facade/领域事件联动；异步回调必须验签 + 幂等；签署完成的 PDF 经 `FileObjectFacade` 登记到 `mst_file_object` 并转存私有 OSS 桶归档 |
| 聚合支付 / POS | 定金、尾款、售后结算收款与原路退款、日终对账 | 统一支付单号（防重复支付）；回调验签 + 幂等锁；定时拉取对账单核对长短款 |
| 行驶证 / VIN OCR | 售后接车识别车牌/VIN/车主、整车入库扫码识别 | 客户端先直传 OSS 或通过受限代理识别；超时严格熔断，支持人工手动录入降级 |
| 阿里云 OSS（MinIO） | 环检照片、证件、合同存储 | 私有桶；前端通过后端签发的 STS / 预签名 URL 直传，不消耗 ECS 带宽 |

## 7. 仓库布局（Monorepo）

```text
ld-car-dealership-erp/
├── backend/                     # Java 21 + Spring Boot 3.x Maven 多模块后端
│   ├── pom.xml
│   ├── erp-common/
│   ├── erp-infra/
│   ├── erp-platform/
│   ├── erp-iam/
│   ├── erp-master/
│   ├── erp-approval/
│   ├── erp-vehicle/
│   ├── erp-sales/
│   ├── erp-crm/
│   ├── erp-aftersales/
│   ├── erp-finance/
│   ├── erp-analytics/           # 只读分析域：经营/财务分析、ana_* 汇总、CSV 审计导出
│   ├── erp-hr/                  # 人力组织域：hr_department 部门树、员工档案、考勤同步与绩效
│   ├── erp-assistant/           # ERP 帮助助手域：L0 只读问答、KnowledgeBundle 检索与 OpenAI 兼容 SSE
│   ├── erp-agent/               # 外部 Agent 调用网关：L1 MCP + OAuth 2.1 / PKCE、Tool Registry、门店子集委托、限流与全量审计
│   │   └── erp-bootstrap/           # 启动类、application-*.yml、db/init 基线 + db/migration (Flyway)
├── frontend-admin/              # Vue 3 + TS + Element Plus (PC 租户后台 + 平台运营端)
├── frontend-mobile/             # Vue 3 + TS + Vant / uni-app (暂缓/规划中，当前仅保留边界说明)
├── e2e/                         # Playwright 回归测试、演示脚本与演示截图/HTML
├── scripts/                     # 知识包构建、db-init / db-schema 生成与本地发布脚本
├── demo-promo/                  # 宣传视频素材、截图与渲染脚本
├── demo-video/                  # Demo 演示视频工程与字幕
├── deploy/                      # Dockerfile、docker-compose.yml、Nginx 配置、环境变量模板
├── docs/                        # 产品规格、设计决策、安全、可靠性、前端与质量文档
├── Makefile                     # demo-up / verify / build-knowledge / generate-db-* 入口
├── GLOSSARY.md                  # 业务术语与统一口径
├── ARCHITECTURE.md
└── AGENTS.md
```

## 8. 横切约束与关联文档

- **整体架构图与关键业务流程图**：[docs/diagrams/index.md](docs/diagrams/index.md)（含 6 大业务域统一离线门户 [flows-portal.html](docs/diagrams/flows-portal.html) 与架构交互总览 [architecture-overview.html](docs/diagrams/architecture-overview.html)）
- **安全、权限与敏感数据**：[docs/SECURITY.md](docs/SECURITY.md)
- **阿里云与 Docker 部署、备份与故障处理**：[docs/RELIABILITY.md](docs/RELIABILITY.md)
- **前端工程、双端架构与交互约束**：[docs/FRONTEND.md](docs/FRONTEND.md)
- **产品背景、用户角色与业务取舍**：[docs/PRODUCT_SENSE.md](docs/PRODUCT_SENSE.md)
- **数据库 Schema 自动生成契约**：[docs/generated/db-schema.md](docs/generated/db-schema.md)
- **核心架构决策（ADR）**：
  - [ADR-001: 模块化单体与多租户共享表隔离模型](docs/design-docs/001-modular-monolith-and-multi-tenancy.md)
  - [ADR-002: 外部集成适配层、OSS 直传与本地事件表（Outbox）](docs/design-docs/002-external-integrations-and-outbox.md)
  - [ADR-003: 数据库核心模型设计（ER 图与分域表清单）](docs/design-docs/003-core-database-model.md)
  - [ADR-004: 全链路操作审计与业务追溯体系](docs/design-docs/004-audit-trail-and-traceability.md)
  - [ADR-005: 用户运营体系（获客渠道归因与购车后全周期维保关怀）](docs/design-docs/005-crm-acquisition-and-lifecycle-care.md)
  - [ADR-006: 双 ECS + OSS 全容器化生产部署拓扑与演进路径](docs/design-docs/006-ecs-oss-docker-production-topology.md)
  - [ADR-007: 领域本体模型（Domain Ontology）与 AI Agent 语义层演进基线](docs/design-docs/007-domain-ontology-and-agent-readiness.md)
  - [ADR-008: 数据分析模块（`erp-analytics`）与轻读模型架构](docs/design-docs/008-data-analytics-and-read-model.md)
  - [ADR-009: 人力组织、外部考勤同步与员工绩效模块（`erp-hr`）架构](docs/design-docs/009-hr-org-attendance-and-performance.md)
  - [ADR-010: 持久层写法与 SQL 边界](docs/design-docs/010-persistence-and-sql-boundaries.md)
  - [ADR-011: ERP 帮助助手（`erp-assistant`）与构建期帮助知识包架构](docs/design-docs/011-ai-help-assistant-and-knowledge-bundle.md)
  - [ADR-012: 单据时间模型、存储类型与列表查询规范](docs/design-docs/012-document-time-model-and-query-standards.md)
  - [ADR-013: 单据统一分页查询、界面布局与受控 CSV 导出规范](docs/design-docs/013-document-query-pagination-and-csv-export.md)
  - [ADR-014: 单槽 Docker 发布与 30 秒停机窗口](docs/design-docs/014-single-slot-release-within-30s.md)
  - [ADR-015: 外部 Agent 调用网关（`erp-agent`）、官方 MCP Java SDK 与 OAuth 2.1 委托授权架构](docs/design-docs/015-agent-mcp-gateway-and-oauth.md)
  - [ADR-016: 接入通用 AI 基础库 `cxl-ai-copilot-kit`（薄适配层、SPI 归属与四块全量接入）](docs/design-docs/016-cxl-ai-copilot-kit-integration.md)
  - [ADR-018: 鉴权、Redis、定时任务、前端 HTTP、MCP 依赖与去 H2 测试底座标准化](docs/design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)

## 更新规则

- 模块职责、依赖方向、数据归属、集成方式或运行拓扑变化时，必须同步更新本文。
- 长期原则写在 [docs/design-docs/core-beliefs.md](docs/design-docs/core-beliefs.md)，具体取舍论证写在 `docs/design-docs/`，本文保留结论摘要和链接。
- 未确认的候选方案不得写成当前架构；必须明确标为“待确认”或“二期预留”。
