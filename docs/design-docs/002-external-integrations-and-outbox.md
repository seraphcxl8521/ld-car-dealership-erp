# ADR-002: 外部集成适配层、OSS 直传与本地事件表（Outbox）

- 状态：Accepted
- 决策日期：2026-12-17
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[SECURITY.md](../SECURITY.md)、[RELIABILITY.md](../RELIABILITY.md)

## 背景与问题

一期需要同时接入企业微信/钉钉（登录与组织同步）、电子签章（购车合同/维保委托书）、聚合支付/POS（收款/退款/对账）、行驶证/VIN OCR 以及阿里云 OSS（环检照片/合同/证件存储）。需要解决三个核心问题：

1. 如何在不引入独立 MQ（一期控制中间件复杂度）的前提下，保证本地业务状态与外部调用的最终一致性？
2. 如何防止移动端高频上传环检照片拖垮阿里云 ECS 带宽与 JVM 内存？
3. 如何避免第三方支付/签章回调重复投递导致重复入账或状态错乱？

## 约束

- 生产起步环境部署在阿里云双 ECS + OSS（`ECS-App` 跑 Nginx/Spring Boot，`ECS-Data` 跑 Docker MySQL 8.0 + Redis 7.x，详见 [ADR-006](006-ecs-oss-docker-production-topology.md)），本地开发使用 Docker Compose（MySQL + Redis + MinIO）。
- 一期不引入 RabbitMQ / RocketMQ，减少容器运维与排查面。
- 证件、合同、环检照片包含敏感客户信息，不可公网裸奔。

## 决策

### 1. 统一外部适配层（`erp-integration`）

- 每类外部能力定义领域中立的 SPI 接口（如 `OrgSyncProvider`、`ESignProvider`、`PaymentProvider`、`OcrProvider`、`ObjectStorageProvider`），具体厂商实现（企微/钉钉、具体支付通道、阿里云 OCR、MinIO/OSS）收口在 `erp-integration` 内。
- 电子签章合同由 `ext_esign_contract` 统一承载（新车销售合同、补充协议、售后维保委托书）；`erp-integration` 负责签章流程、回调与归档，仅单向依赖 `erp-master` 并通过 `FileObjectFacade` 将签章 PDF 登记到 `mst_file_object`，销售与售后保留各自业务状态机。
- 所有外呼强制设置连接超时、读取超时和有限重试策略，禁止在数据库事务内执行耗时的第三方 HTTP 调用。

### 2. 本地事件表（Transactional Outbox）替代一期独立 MQ

- 需要触发外部副作用或跨模块异步处理的业务动作，在本地 `@Transactional` 事务中同步插入 `sys_outbox_event`（记录 `tenant_id`、`event_type`、`biz_key`、`payload`、`status`、`retry_count`、`next_retry_at`）。
- 后台调度器（配合 Redis 分布式锁支持多实例防重）轮询待投递事件，按指数退避重试；超过最大重试次数进入 `DEAD_LETTER` 状态并触发告警，支持后台人工排查后重新投递。
- 若未来消息吞吐量大幅增长，只需将 Outbox 投递端切换为 MQ Producer，业务代码零改造。

### 3. 外部回调验签 + 幂等防重

- 所有支付与电子签章异步回调必须先通过厂商签名校验（密钥按租户/平台隔离存放在加密配置中）。
- 以 `(provider, external_event_id)` 或 `(provider, out_trade_no, event_type)` 建立数据库唯一约束 + Redis 短锁，保证重复回调安全幂等返回成功，不重复记账或重复触发状态流转。
- 电子签章完成回调触发异步拉取已签 PDF 并转存至我方私有 OSS 桶，防止第三方链接过期。

### 4. 客户端 OSS STS / 预签名 URL 直传

- 环检拍照、行驶证照片、合同扫描件等大文件不经 Spring Boot 后端中转。
- 流程：客户端请求上传凭证 → 后端校验租户/门店权限并生成受限路径（`{tenant_id}/{store_id}/{biz_type}/{yyyyMM}/{uuid}.{ext}`）的 OSS 预签名 PUT URL（或 STS 临时凭证）→ 客户端直传 OSS/MinIO → 客户端将 `object_key` 回传业务接口落库。
- 读取时由后端校验权限后签发短时效（如 5–15 分钟）私有桶访问 URL。

## 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 一期直接引入 RocketMQ / RabbitMQ | 吞吐高、天然支持广播消费 | 增加额外容器与生产云组件成本；多租户 ERP 一期并发量完全在 MySQL Outbox 轻松承载范围内 |
| 后端 Spring Boot 代理接收图片再传 OSS | 前端实现略简单 | 售后环检高峰期并发多图上传极易打满 ECS 带宽与堆内存 |

## 影响与风险

- **Outbox 延迟**：轮询间隔（如 1–3 秒）带来轻微异步延迟，对合同归档、组织同步、对账通知完全可接受；对实时强感知场景（如 OCR 识别、支付下单）仍走同步调用 + 明确超时与人工降级。
- **孤儿文件清理**：客户端直传 OSS 后若放弃提交表单，会产生未关联业务的孤儿对象，需通过定时任务（结合 OSS 生命周期规则或临时前缀转移）定期清理。

## 验证方式

- 集成测试模拟支付/签章同一回调并发发送 5 次，验证仅入账一次、状态仅流转一次。
- 集成测试模拟外部接口超时失败，验证本地事务不受影响且 Outbox 能按退避策略重试成功或进入死信表。
- 本地 Docker Compose（MinIO）与阿里云 OSS 环境下端到端验证直传、权限校验与短时预览 URL。
