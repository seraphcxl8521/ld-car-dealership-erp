# Security

> 职责：记录安全、隐私、权限和数据保护约束。
> 当前状态：架构级安全基线已定稿（基线日期：2026-12-17）。截至 2026-12-30，租户员工与平台运营会话已迁入 Sa-Token + Redis（双 `StpLogic`、滑动续期、`kickout` 与 `sys_user.token_version` 联动），Redis 全仓收敛至 Redisson 单连接池并移除 `erp.redis.enabled` 内存降级；登录连续 5 次失败锁定 15 分钟、客户手机号/身份证 AES-256-GCM 加密与 HMAC 盲索引、`X-Trace-Id` MDC 追踪已落地；生产强制读取 `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` / `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` / `APP_CRYPTO_MASTER_KEY`，外部 Agent OAuth JWT 使用 `${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}` 回退。2026-12-24 新增 ERP 帮助助手 L0 边界（构建期脱敏 `KnowledgeBundle`、部署级 `ERP_AI_*` 密钥、不向外部模型发送业务单据/PII、会话按 `(tenant_id, user_id)` 本人隔离与独立限流）。完整 RBAC 管理界面、AJ-Captcha 人机挑战、高敏接口小时/日累计配额与专项安全验收仍在目标范围。

## 仓库级安全底线

- 不提交密码、token、私钥、数据库连接串、OSS 密钥、企微/钉钉 Secret、支付商户密钥或 `.env` 真实值；示例和日志同样不得泄露敏感信息。
- 认证与授权默认拒绝、最小权限；所有权限与数据范围校验必须在服务端执行，前端隐藏菜单/按钮不算授权。
- 输入严格校验，数据库查询全部参数化（禁止拼接不受信任 SQL），输出按上下文编码。
- 敏感数据分级管理，高风险操作保留不可抵赖审计日志。

## 多租户与门店数据隔离（核心安全边界）

本项目采用 MySQL 共享库共享表多租户架构（见 [ADR-001](design-docs/001-modular-monolith-and-multi-tenancy.md)），防越权是最高优先级安全要求：

1. **租户身份唯一来源**：`tenant_id` 只能从服务端校验通过的 Token / 会话中解析并写入 `TenantContext`，**严禁信任前端请求参数、Header 或 Body 中传入的 `tenant_id`**（仅平台运营端指定管理接口允许显式操作租户）。
2. **ORM 强制拦截**：MyBatis-Plus `TenantLineInnerInterceptor` 默认对所有租户业务表强制注入 `tenant_id = ?`。任何手写原生 SQL 或自定义查询必须显式带 `tenant_id` 并通过代码审查与越权测试。
3. **门店数据权限**：`X-Store-Id` 仅作为用户当前视图切换提示，服务端必须校验目标门店属于当前租户且在当前用户授权的数据范围（`ALL_TENANT` / `REGION` / `STORE` / `SELF`）内。
4. **异步与定时任务隔离**：Outbox 消费者、定时任务与事件监听器必须在执行前显式加载载荷中的 `tenant_id`，执行结束后在 `finally` 中清理 `ThreadLocal`。
5. **平台端零业务可见与限时支持授权**：SaaS 平台运营端默认无法读取任何租户业务数据，排查问题须凭租户管理员主动签发的限时授权单（`plt_support_grant`），且全程标记 `IMPERSONATED` 记入租户审计日志；详细角色权限矩阵、字段裁剪与企微同步边界见 [iam-and-permissions.md](product-specs/iam-and-permissions.md)。

## 认证与账号安全

- **登录方式**：支持自建员工账号（手机号 + 强密码哈希 `BCrypt`/`Argon2`）与**企业微信 / 钉钉扫码登录**；无公开自注册，员工账号由租户管理员创建或经组织同步生成。
- **会话管理**：租户员工与平台运营分别使用 Sa-Token `StpLogic("tenant")` 与 `StpLogic("platform")` 两套物理隔离的 `StpLogic`。租户通道采用有状态随机 Token + Redis 滑动续期：总有效期 `timeout=604800`（7 天）、无操作 `active-timeout=7200`（2 小时自动过期，活跃请求续期）、`is-concurrent=true`（支持 PC/移动端多端并存并按 `device` 独立踢下线）；平台通道 `timeout=43200`（12 小时）。双通道均仅读取 `Authorization: Bearer <token>` 请求头、禁读 Cookie 防 CSRF。`tenantId` / `currentStoreId` 存于 Token-Session，支持 `X-Store-Id` 与 `PUT /api/auth/store` 实时切换；`POST /api/auth/logout` 调用 Sa-Token `logoutByTokenValue`；改密、停用、离职与角色/权限变更调用 `StpLogic.kickout(userId)` 并递增 `sys_user.token_version`，人工会话立即失效，`token_version` 同时作为外部 Agent OAuth Token 的秒级熔断依据（Agent 调用校验 Token `tv` 与当前 `sys_user.token_version` 一致）。平台只读技术支持代登继续使用独立 `plt_support_session` + `plt_support_grant`，不与双通道混用。
- **单一 Redis 状态存储（Redisson 单连接池）**：全仓仅通过 `redisson-spring-boot-starter` 维护一条 Redis 连接池，`sa-token-redis-jackson` 复用 `RedissonConnectionFactory`；`DistributedLock` 使用 Redisson `RLock`，`RateLimiter` 使用 `RScript` 原子滑动窗口，`SecurityStateStore` 使用 `RAtomicLong` / `RBucket.getAndDelete()`，分析缓存使用 `RBucket` 与 `RKeys.deleteByPattern`（底层 SCAN 非阻塞）。已移除 `erp.redis.enabled=false` 内存降级、`StringRedisTemplate` 与阻塞 `KEYS` 路径。生产 `application-prod.yml` 必须提供 `${DB_URL}`、`${DB_USERNAME}`、`${DB_PASSWORD}`、`${REDIS_HOST}`、`${REDIS_PORT}`、`${REDIS_PASSWORD}`、`${APP_CRYPTO_MASTER_KEY}`，外部 Agent OAuth 签名密钥为 `${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}`，无其他默认回退。
- **登录防爆破与限流**：`AuthService.login()` 按 `tenant_id + username` 统计连续密码失败，达到 5 次后锁定 15 分钟（窗口内失败会续期），登录成功清零；`ApiRateLimitInterceptor` 对登录入口按 IP 做滑动窗口限流、对普通 API 按令牌摘要做读写分档滑动窗口限流，超限返回 `429 Too Many Requests` 与 `Retry-After`，阈值可通过 `erp.security.*` 配置覆盖。
- **多端与双通道隔离**：租户通道基于 Sa-Token `device` 支持 PC/移动端多端并存并可按端踢下线；平台通道与租户通道物理隔离，平台 Token 不能访问租户业务 API，租户 Token 也不能调用平台接口。
- **接口限流、防机器人与防拖库防护（纯应用层：Nginx + Spring Boot `erp-infra` + Docker Redis）**：
  1. **防误杀门店共享出口 IP**：Nginx 仅做连接数与恶意扫描兜底；业务限流在 Spring Boot 过滤层通过 **Redisson `RScript` Lua 滑动窗口**按 `tenant_id + user_id + endpoint` 精细计数，避免 4S 店全店员工共用同一宽带公网 IP 被误伤（未来若遇公网大流量 DDoS 可按需引入 ALB + WAF）。
  2. **三级接口限流与高敏防拖库配额**：
     - **公开/认证入口**（登录、短信验证码、C 端外链）：IP + 账号双维度限流，连续失败或高频触发行为滑块验证码（一期锁定开源 **AJ-Captcha**，内嵌于 `erp-backend`）。
     - **高敏/高成本接口**（查看客户明文 PII、Excel 导出、行驶证/VIN OCR、电子签章/支付下单）：除 QPS 限流外叠加**小时/日累计配额**（如单人查明文 ≤30 次/h、≤100 次/天），防止离职前脚本低频缓慢拖库。
     - **普通业务接口**：Phase 1B Demo 默认按令牌摘要限流（读 600 次/10s、写 200 次/10s，可经 `erp.security.api-read-limit` / `api-write-limit` / `api-rate-window-seconds` 覆盖）；生产目标为按 `user_id` 滑动窗口限流并叠加关键写接口防重放幂等键，阈值待真实流量压测调优。
  3. **三级阶梯处置与实时告警**：
     - **轻度偶发超频** → 返回 `429 Too Many Requests`（带 `Retry-After`）。
     - **持续高频 / 命中高敏阈值** → 返回人机挑战码，前端弹出行为滑块验证码，校验通过放行。
     - **恶意狂刷 / 疑似拖库**（短时多次触发风控或验证连续失败）→ 自动临时冻结账号 30 分钟并递增 `token_version` 秒级踢下线，写入 `sys_audit_log(RISK_BLOCK)` 并经 Outbox 实时企微/钉钉告警租户管理员。

## 数据分类与敏感信息保护

| 数据级别 | 典型字段/文件 | 保护要求 |
| --- | --- | --- |
| 高敏凭证 | 用户密码、第三方 AppSecret、支付私钥、OSS AK/SK | 密码单向强哈希；租户级外部集成密钥在库中采用 AES-GCM 加密存储（主密钥由宿主机 `chmod 600` 受限 `.env` 注入并离线加密备份，未来可迁入 KMS），严禁明文入库或打日志 |
| 客户个人敏感数据（PII） | 身份证号、手机号、行驶证/驾驶证照片、购车合同 | 界面默认脱敏展示（查看完整信息需权限并记审计日志）；文件存阿里云 OSS **私有桶**，仅签发短时效（5–15 分钟）预览 URL；日志禁止打印原始手机号/身份证号 |
| 商业与财务敏感数据 | 整车采购底价、单车毛利、收退款流水、审批意见 | 按角色字段级/接口级权限隔离（如普通销售不可见采购底价）；导出操作强制记录导出人、时间、筛选条件与行数 |

## 外部集成与文件上传安全

- **回调验签与防重放**：聚合支付、电子签章、企微/钉钉回调端点必须先验证厂商签名与时间戳，再做业务幂等处理。
- **OSS 直传约束**：后端签发预签名 PUT URL / STS 临时凭证时，必须限制上传目录前缀（`{tenant_id}/{store_id}/...`）、允许的 MIME 类型与单文件大小上限，防止恶意文件覆盖或跨租户路径穿越。
- **阿里云网络隔离**：生产环境数据节点 `ECS-Data`（Docker MySQL 与 Redis）**禁止绑定公网 IP**，安全组仅放行 `ECS-App` 同 VPC 内网访问 `3306`/`6379` 且 Redis 必须启用密码认证；`ECS-App` 公网仅放行 `80`/`443`（禁止暴露 `/actuator/**`）；后端与备份任务访问 OSS 走内网 Endpoint。

## 高风险操作审计与二次确认

完整的全链路操作审计体系（分层采集边界、业务字段级 Diff、分级写入可靠性、Append-only 防篡改与 MySQL/OSS WORM 5 年留存）见 [ADR-004](design-docs/004-audit-trail-and-traceability.md)。以下高风险动作必须走同步同事务强审计：

- 角色/权限变更、员工停用、企微/钉钉组织同步覆盖
- 销售特价审批、退定/退款、未全额到账放车审批
- 整车跨店调拨、盘盈盘亏核销、配件成本调整
- 售后工单折让/免单、财务对账手工调账、敏感数据批量导出

## ERP 帮助助手（L0）安全边界（2026-12-24）

- **能力边界**：帮助助手仅回答“怎么用、入口在哪、规则口径、为什么被拦截”，不查询实时业务数据、不发起任何写操作或审批；未来 L1+ Operational Agent 另立规格与权限模型。
- **知识来源**：只读取构建期生成的 `KnowledgeBundle`（来自 `docs/help/`、产品规格、`GLOSSARY.md`、前端路由与后端守卫摘要），不把业务源码或运行库数据交给外部模型。
- **密钥与出站**：`ERP_AI_API_KEY` 等仅通过部署级 `.env` 注入，严禁入库明文或下发前端；一期不开放租户自填 Base URL；调用外部 LLM 前只携带最近 6 轮对话、当前 `PageContext` 与检索命中的脱敏知识切片，不包含客户 PII 或业务单据。
- **会话隔离**：`ai_assistant_session` / `ai_assistant_message` 按 `(tenant_id, user_id)` 严格本人隔离，任何角色（含集团管理员）不可查阅或删除他人会话。
- **限流与降级**：单用户默认 10 次/分钟、200 次/天（超出返回 429 与 `Retry-After`）；输入上限 1000 字；未配置 Key 或外部模型超时/5xx 时自动降级为离线检索，`fallback_mode` 留痕。

## 外部 Agent 调用（L1 MCP + OAuth 2.1）安全边界（2026-12-26）

详细设计与产品规则见 [ADR-015](design-docs/015-agent-mcp-gateway-and-oauth.md) 与 [agent-mcp-integration.md](product-specs/agent-mcp-integration.md)，以下为强制安全基线：

- **能力边界**：一期仅开放 L1 只读洞察工具，禁止任何非 `agt_*` 业务表写操作与自由 SQL；L4 高危动作物理级永不注册。
- **OAuth 2.1 / PKCE 与受控 DCR**：强制 PKCE `S256`；短时 `auth_code`（60s）单次消费即删；受控 DCR 仅允许 `localhost`/`127.0.0.1` 或管理员白名单 HTTPS 域名回调。
- **委托与门店子集裁剪**：Token 解析后强制写入 `TenantContext(actorType="AGENT", delegatedByUserId=userId)`；门店范围受 `员工当前授权门店 ∩ grant.allowed_store_ids` 双重约束，不信任请求参数中的 `tenant_id`；复用 `sys_user.token_version` 实现离职/改密秒级熔断，并支持单应用一键撤销。
- **PII 硬红线与字段裁剪**：Agent 通道强制脱敏客户手机号与身份证号，物理级不注册明文 PII 解密工具；底价/配件成本等商业敏感字段严格复用 RBAC 裁剪。
- **独立限流、分页上限与全量审计**：按 `(tenant_id, user_id, client_id)` 独立限流（默认 30 次/分钟、1000 次/天，超限返回 429）；列表工具强制分页上限（默认 20 / 最大 50）；每次 `tools/call` 全量落 `sys_audit_log(actor_type=AGENT)`。

## Phase 1B 落地说明（2026-12-19）

- **PII 库内加密**：`erp-infra` 的 `PiiCryptoService` 使用 AES-256-GCM（12 字节随机 IV、128-bit TAG）与 `enc:v1:` 前缀；密钥由 `erp.crypto.master-key` 经 HMAC-SHA256 按用途派生，不使用固定 IV。`mst_customer.mobile` / `id_card_no` 写入时加密并保存 `mobile_hash` / `id_card_hash`（HMAC-SHA256 盲索引）供精确查重；列表与 CRM 线索展示脱敏值，`GET /api/master/customers/{id}/pii` 解密返回明文并记 `SENSITIVE_READ` 审计。读取兼容历史未加密 seed 数据。
- **请求追踪**：`TraceIdFilter` 读取合法 `X-Trace-Id` 或生成 32 位十六进制 traceId，写入 MDC 的 `traceId` 并回传响应头；`AuthInterceptor` 认证后写入 `tenantId`/`storeId`/`userId`，请求结束清理 MDC。`application.yml` 与 `application-prod.yml` 的日志格式输出上述 MDC 字段。
- **关键库存路径**：整车建单锁车/交车、配件 FIFO 发料/退料/盘点创建与审批调整均接入 `DistributedLock`（Redisson `RLock tryLock(0, ttl)`，释放前校验 `isHeldByCurrentThread()`，保留 `erp:lock:` 前缀；内存降级已移除），并与既有数据库 `FOR UPDATE`/乐观锁共同防超卖。锁为短事务锁（15s TTL），获取失败返回 409。

## 待确认项

- 是否强制要求集团管理员/财务角色开启 MFA（短信/TOTP 二次验证）。
- 客户个人数据与合同/环检照片的法定保留期与注销脱敏策略。
- 生产环境正式漏洞响应联系人与 SLA。

## 验证要求

- 每次涉及权限、多租户、支付、签章、上传或导出的改动，必须补充自动化越权/验签/幂等测试（租户 A 不可读写租户 B，门店 1 不可越权操作门店 2）。
- CI 阶段执行密钥泄露扫描与 Maven/pnpm 依赖漏洞扫描。
- 验证结果按 [QUALITY_SCORE.md](QUALITY_SCORE.md) 格式登记。
