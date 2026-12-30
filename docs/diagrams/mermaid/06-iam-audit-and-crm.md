# 06. 权限隔离、全链路审计与 CRM 用户运营闭环图

> 对应权威文档：[iam-and-permissions.md](../../product-specs/iam-and-permissions.md)、[ADR-004](../../design-docs/004-audit-trail-and-traceability.md)、[ADR-005](../../design-docs/005-crm-acquisition-and-lifecycle-care.md)

## 1. 五重权限防护、企微同步与 SaaS 限时支持授权流程

```mermaid
flowchart TD
    Req(["API 请求\nAuthorization: Bearer 随机 Token + X-Store-Id"]) --> L1["第1层 租户隔离\n从服务端 Sa-Token 会话解析唯一 tenant_id\n严禁信任前端入参 tenant_id"]
    L1 --> L2["第2层 会话与离职熔断\n校验 Redis 会话态与 sys_user.token_version\n(企微/钉钉离职同步递增版本秒级踢下线)"]
    L2 --> L3["第3层 动态门店角色合并\n校验 X-Store-Id 归属与授权\n合并: 全集团角色 + 当前门店 scope_store_id 角色"]
    L3 --> L4["第4层 RBAC + 声明式 DataPermission\n校验接口权限码 + DataPermissionInterceptor\n注入 ALL_TENANT / REGION(tree_path) / STORE / SELF\n协作单据双店放行 + 明细父单据 EXISTS + 未分类 fail-closed\n数据权限只控可见，写动作由状态机 + 角色限定到具体一侧"]
    L4 --> L5["第5层 字段级敏感裁剪与脱敏\n1. 无底价权限 -> 采购价/FIFO成本/毛利直接返回 null\n2. 客户手机号/身份证默认掩码; 点查看明文记 SENSITIVE_READ 审计"]

    PltAdmin(["SaaS 平台运营人员"]) --> PltCheck{"访问租户\n业务数据?"}
    PltCheck -- "默认无授权" --> Deny["403 拒绝 (平台默认零业务可见)"]
    PltCheck -- "租户管理员主动开启\nplt_support_grant (默认2h)" --> Impersonate["签发限时受限支持 Token\n全程标记 IMPERSONATED 写入租户审计日志\n租户可随时一键撤销"]
```

## 2. 全链路审计追溯与热冷分层归档架构

```mermaid
flowchart LR
    Action["业务操作"] --> Type{"操作分层"}
    Type -- "高风险核心写\n(资金/库存/审批/权限)" --> SyncTx["@AuditLog + AuditDiffRecorder\n同事务同步落库 (零丢失)\n记录 changed_fields + 脱敏快照 + VIN"]
    Type -- "失败/越权拦截" --> NewTx["独立事务写入 result = FAIL\n留存风控证据"]
    Type -- "导出 / 打印 / 看明文 / 登录" --> AsyncBatch["有界异步批量写入\nSENSITIVE_READ"]
    Type -- "普通列表分页查询" --> SLS["容器 JSON 日志 / 阿里云 SLS\n不进 RDS 业务库"]

    SyncTx --> HotDB[("MySQL sys_audit_log\nAppend-only 禁删改\n按月 RANGE 分区热存 12 个月")]
    NewTx --> HotDB
    AsyncBatch --> HotDB
    HotDB --> Trace["四维在线追溯:\n单据时间轴 | VIN 全生命周期\n操作人/门店 | 风控与 TraceId"]
    HotDB -- "每月归档超 12 个月分区" --> ColdOSS[("阿里云 OSS 私有归档桶\n压缩 + SHA-256 校验\nWORM 合规留存 5 年")]
```

## 3. 用户运营 CRM：获客归因与购车后全周期维保关怀闭环

```mermaid
flowchart TD
    Ch["二级渠道 & 市场活动\ncrm_channel / crm_campaign"] --> Lead["线索建档 crm_lead\n(集团手机号撞单高亮提示)"]
    Lead --> Deal["新车成交 sal_order\n固化首次获客渠道 + 成交归因渠道 -> ROI 核算"]
    Deal -- "VehicleDeliveredEvent" --> CareEngine["可配置全周期关怀规则引擎 crm_care_rule\n首保/定保(时间+日均里程) | 续保(60/30/15天)\n年检 | 交车/完工3天回访 | 生日/周年 | 流失预警"]
    WOClose["售后工单离厂\nWorkOrderClosedEvent"] -- "更新最近服务门店 & 日均里程" --> CareEngine

    CareEngine --> OwnerRule["集团单一归属防重:\n归属 last_service_store_id (无维保则购车店)\nUK(tenant, vehicle, care_type, cycle_key)"]
    OwnerRule --> DualTrack{"双轨触达闭环"}
    DualTrack -- "轨1: 内部跟进" --> Task["派发 crm_care_task 给顾问/客服\n回访登记 -> 一键建预约 crm_service_appointment\n到店直转 aft_reception 环检"]
    DualTrack -- "轨2: 自动消息" --> FreqCheck{"校验免打扰 DND\n与 7天频控?"}
    FreqCheck -- "拦截" --> BlockLog["crm_touch_log 记录 BLOCKED"]
    FreqCheck -- "通过" --> OutboxSend["经 Outbox 异步发短信 / 企微外部消息\n回执落库 crm_touch_log"]
```

## 4. 接口限流、防机器人与三阶风控处置流程

```mermaid
flowchart TD
    In(["客户端请求\nNginx 扫描/连接兜底 -> Spring Boot erp-infra"]) --> Classify{"接口风险分级\n(Redis + Lua 按 tenant+user+endpoint)"}
    Classify -- "公开/登录/短信/C端外链" --> PubLim["IP + 账号双维度限流\n失败/高频触发滑块验证码"]
    Classify -- "高敏/高成本\n(看明文PII/导出/OCR/签章)" --> HighLim["QPS 限流 + 小时/日配额\n(如查明文 <=30/h, <=100/天)\n防低频脚本拖库"]
    Classify -- "普通业务读写" --> NormLim["按 user_id 滑动窗口限流\n(读60/10s, 写20/10s)\n+ 关键写防重放幂等键"]

    PubLim --> Judge{"风控命中等级"}
    HighLim --> Judge
    NormLim --> Judge

    Judge -- "正常" --> Pass["放行进入业务模块"]
    Judge -- "1. 轻度偶发超频" --> R429["返回 429 Too Many Requests\n(携带 Retry-After)"]
    Judge -- "2. 持续高频 / 命中高敏阈值" --> Captcha["返回人机挑战码\n前端弹行为滑块验证码\n(阿里云验证码2.0 / AJ-Captcha)"]
    Captcha -- "验证通过" --> Pass
    Captcha -- "连续失败" --> Freeze
    Judge -- "3. 恶意狂刷 / 疑似脚本拖库" --> Freeze["自动临时冻结账号 30min\n+ 递增 token_version 秒级踢下线\n+ 写 sys_audit_log(RISK_BLOCK)\n+ 企微/钉钉实时告警租户管理员"]
```
