# 01. 整体系统架构与阿里云部署拓扑

> 对应权威文档：[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[RELIABILITY.md](../../RELIABILITY.md)、[ADR-001](../../design-docs/001-modular-monolith-and-multi-tenancy.md)、[ADR-002](../../design-docs/002-external-integrations-and-outbox.md)、[ADR-012](../../design-docs/012-document-time-model-and-query-standards.md)、[ADR-013](../../design-docs/013-document-query-pagination-and-csv-export.md)
> 最近更新：2026-12-26（同步 15 个已落地后端 Maven 模块、规划中 `erp-integration` / `frontend-mobile` 与 ADR-012 / ADR-013 底座能力）

## 1. 系统分层与阿里云生产拓扑图

```mermaid
flowchart TB
    subgraph Clients["客户端双端 (Vue 3 + TypeScript)"]
        Admin["PC 管理后台 (frontend-admin)\nElement Plus: 租户 ERP + 平台运营"]
        Mobile["移动端 H5 / 小程序 (frontend-mobile · 暂缓/规划中)\nVant / uni-app: 扫码验车 / 环检 / 盘点 / 审批"]
    end

    subgraph Edge["阿里云接入与边缘层"]
        ALB["ALB / SLB\nHTTPS 终止 + ICP 备案域名 + Readiness 探针"]
        OSS["阿里云 OSS 私有桶\nSTS 预签名直传 + 5-15min 短时预览\n+ WORM 5年审计归档"]
    end

    subgraph App["Spring Boot 3.x 模块化单体 (Java 21 · Docker / 阿里云 ECS + ACR)"]
        Guard["安全、审计与账期护栏 (Nginx + Spring Boot + Tair Redis)\nRedis+Lua 限流防机器人/人机挑战 | Token tenant_id | RBAC + DataScope | 底价裁剪/PII脱敏 | @AuditLog Diff | @PeriodGuard"]

        subgraph Biz["核心业务域"]
            CRM["erp-crm (crm_)\n渠道归因 / 线索 / 维保关怀与预约"]
            VEH["erp-vehicle (veh_)\n整车 VIN / 调拨 / 盲盘"]
            SAL["erp-sales (sal_)\n新车销售 / 合同业务关联 / DeliverVehicle 交车守卫"]
            AFT["erp-aftersales (aft_)\n维保工单 / 配件 FIFO"]
            FIN["erp-finance (fin_)\n收付 / 毛利 / 对账 / 锁账"]
        end

        subgraph Support["支撑与平台域"]
            MST["erp-master (mst_)\n品牌/SPU/SKU 目录 / 审批 / 定价 / BOM / 车籍"]
            APR["erp-approval (apr_)\n轻量多级审批引擎"]
            IAM["erp-iam (sys_)\n组织门店 / 权限 / 企微同步"]
            PLT["erp-platform (plt_)\n租户管理 / 限时支持授权"]
            HR["erp-hr (hr_)\n部门树 / 员工档案 / 考勤同步 / 绩效"]
        end

        subgraph Data["数据分析与智能帮助域"]
            ANA["erp-analytics (ana_)\n经营/财务分析 / ana_* 轻汇总 / 白名单只读查询"]
            ASST["erp-assistant (ai_)\nL0 只读问答 / KnowledgeBundle / 离线检索降级"]
        end

        subgraph Base["底座与集成装配"]
            INT["erp-integration (ext_) · 规划中\n外部 SPI / ext_esign_contract 电子签章合同 / 回调验签幂等"]
            INF["erp-infra\nMP拦截器 / Redis锁与限流防刷 / Outbox / @AuditLog / @PeriodGuard\nADR-013 受控流式 CSV 导出（默认上限 10,000 条 + 审计/限流）"]
            COM["erp-common & erp-bootstrap\nSnowflake ID / Flyway / OpenAPI\nADR-012 全库 DATETIME(3) + Asia/Shanghai；ADR-013 PageResult / CsvExportWriter"]
        end

        classDef planned stroke-dasharray: 5 5,stroke:#94a3b8,color:#94a3b8;
        class INT,Mobile planned;

        Guard --> Biz
        Biz --> Support
        Support --> Base
        Support --> Data
        Data --> Base
    end

    subgraph VPC["阿里云 VPC 内网数据层 (禁公网)"]
        RDS[("RDS MySQL 8.0 高可用\n共享库共享表 tenant_id + store_id\nSnowflake BIGINT | 金额分 | 审计按月分区")]
        Redis[("Tair Redis 主从\n双端会话 / 权限缓存 / VIN与配件分布式锁")]
    end

    subgraph Ext["一期外部集成生态 (固定 EIP 白名单)"]
        WeCom["企业微信 / 钉钉\n扫码登录 + 组织离职同步 + 客户触达"]
        ESign["第三方电子签章\n购车合同 / 补充协议 / 全量维保委托书"]
        Pay["聚合支付 / POS\n收款 / 原路退款 / T-1 对账单"]
        OCR["行驶证 / VIN OCR + 阿里云短信"]
    end

    Admin --> ALB
    Mobile --> ALB
    Admin -. "STS 直传 / 短时预览" .-> OSS
    Mobile -. "STS 直传 / 短时预览" .-> OSS
    ALB --> Guard
    Base --> RDS
    Base --> Redis
    INT -. "内网 Endpoint" .-> OSS
    INT --> WeCom
    INT --> ESign
    INT --> Pay
    INT --> OCR
```

## 2. 15 个已落地 Maven 模块 + 规划模块单向依赖关系图

> 实线为 `backend/` 中已落地模块的真实 Maven 依赖（依据各模块 `pom.xml`）；虚线为规划中的 `erp-integration` 目标依赖，该模块尚未建 Maven 模块，当前 Demo 的模拟签章与支付能力位于 `erp-infra`。

```mermaid
flowchart TD
    Boot["erp-bootstrap"] --> PLT["erp-platform"]
    Boot --> IAM["erp-iam"]
    Boot --> CRM["erp-crm"]
    Boot --> SAL["erp-sales"]
    Boot --> AFT["erp-aftersales"]
    Boot --> FIN["erp-finance"]
    Boot --> VEH["erp-vehicle"]
    Boot --> ANA["erp-analytics"]
    Boot --> HR["erp-hr"]
    Boot --> ASST["erp-assistant"]
    Boot --> MST["erp-master"]
    Boot --> APR["erp-approval"]
    Boot --> INF["erp-infra"]

    PLT --> IAM
    SAL --> VEH
    SAL --> FIN
    SAL --> MST
    SAL --> APR
    SAL --> CRM
    SAL -. "目标依赖（未建）" .-> INT["erp-integration（规划）"]

    AFT --> FIN
    AFT --> MST
    AFT --> APR
    AFT -. "目标依赖（未建）" .-> INT

    CRM --> MST

    VEH --> MST
    VEH --> APR
    VEH --> FIN
    FIN --> MST
    FIN --> APR
    FIN -. "目标依赖（未建）" .-> INT
    IAM -. "目标依赖（未建）" .-> INT
    INT -.-> MST

    PLT --> INF
    IAM --> INF
    MST --> INF
    APR --> INF
    VEH --> INF
    SAL --> INF
    CRM --> INF
    AFT --> INF
    FIN --> INF
    INT -.-> INF
    ANA --> INF
    HR --> INF
    HR --> APR
    ASST --> INF
    INF --> COM["erp-common"]

    classDef planned stroke-dasharray: 5 5,stroke:#94a3b8,color:#94a3b8;
    class INT planned;
```

- **模块基线**：`backend/` 已落地 15 个 Maven 模块（`erp-common`、`erp-infra`、`erp-approval`、`erp-iam`、`erp-master`、`erp-vehicle`、`erp-sales`、`erp-crm`、`erp-aftersales`、`erp-finance`、`erp-platform`、`erp-analytics`、`erp-hr`、`erp-assistant`、`erp-bootstrap`）；`erp-integration` 为规划中模块，尚未建立 Maven 模块；`frontend-mobile` 暂缓/规划中，当前仅保留边界说明。
- **强架构约束**：禁止跨模块直接访问对方数据库表或 Mapper；跨模块状态回传（如审批结果、交车事件、工单离厂事件、支付/签章回调）统一通过领域事件与 `sys_outbox_event` 解耦。
- **电子签章与文件归档边界**：`erp-integration` 可单向依赖 `erp-master`，仅通过 `FileObjectFacade` 登记/读取签章 PDF 到 `mst_file_object`；`erp-master` 不得反向依赖 `erp-integration`。销售与售后各自保留业务状态机，电签状态不替代业务单据状态。
- **公共/底座能力（ADR-012 / ADR-013）**：全库时间列统一 `DATETIME(3)` 且应用时区锁定 `Asia/Shanghai`（ADR-012）；列表接口统一返回 `PageResult<T>`（`items/total/page/size/summary`），CSV 导出由 `erp-common` 的 `CsvExportWriter` 流式写出、`erp-infra` 的 `DocumentExportService` 控制单次上限（`erp.export.max-rows` 默认 10,000 条）、PII 脱敏/成本裁剪、`sys_audit_log` 留痕与频次限流（ADR-013）。
