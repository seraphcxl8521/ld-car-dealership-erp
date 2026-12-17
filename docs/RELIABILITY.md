# Reliability

> 职责：记录运行环境、部署拓扑、监控、备份恢复和故障处理方案。
> 当前状态：本地 Docker 与阿里云生产拓扑已定稿（基线日期：2026-12-17）；尚未搭建实际运行环境与演练恢复。

## 运行环境与部署拓扑

### 1. 本地 / 测试环境（Docker Compose）

在 `deploy/` 下维护标准 `docker-compose.yml`，一键拉起完整依赖：

- `erp-backend`：Spring Boot 3.x（Java 21）模块化单体容器
- `erp-nginx`：托管 Vue PC 后台与移动端 H5 静态资源，反向代理 `/api/**` 至后端
- `mysql`：MySQL 8.0（挂载持久化 Volume，Flyway 启动自动校验并迁移）
- `redis`：Redis 7.x
- `minio`：S3 兼容对象存储（模拟阿里云 OSS，预置私有桶）

### 2. 阿里云生产环境拓扑

初期面向 10–50 个车行集团、数百家门店，采用**托管数据层 + 容器化应用层**架构，兼顾成本与高可用：

| 层级 | 阿里云产品 | 部署与高可用约定 |
| --- | --- | --- |
| 入口与 HTTPS | ALB / SLB | 托管 SSL 证书做 HTTPS 终止，健康检查指向 `/actuator/health/readiness`，转发至 VPC 内网 ECS |
| 应用计算 | 1–2 台 ECS（Docker Compose 起步）+ ACR | 镜像统一构建并推送阿里云 ACR（带 Git Commit Tag，禁止生产拉取 `latest`）；双 ECS 时通过 ALB 负载均衡并支持滚动发布；后续可无痛平滑迁移至 **SAE** 或 **ACK** |
| 数据库 | RDS MySQL 8.0（高可用版） | 同 VPC 内网访问（禁开公网）；开启自动每日全量备份 + Binlog 实时备份（支持按时间点恢复 PITR） |
| 缓存 | 云数据库 Tair（Redis 版） | 同 VPC 内网主从版；承载会话、权限缓存与分布式锁 |
| 对象存储 | 阿里云 OSS（私有桶） | 后端走 OSS 内网 Endpoint（免流量费），前端/移动端走公网 HTTPS 签名直传与短时预览 |
| 出口与合规 | EIP / NAT + ICP 备案域名 | 微信小程序、企微/钉钉、聚合支付、电子签章回调均需**已 ICP 备案域名 + HTTPS**；外部白名单统一绑定固定出口 EIP |

## 数据库迁移与 Schema 变更

- 所有 DDL 变更通过 `backend/erp-bootstrap/src/main/resources/db/migration/` 下的 **Flyway** 版本化 SQL 管理（`V{yyyyMMdd}_{seq}__{desc}.sql`）。
- 遵循向后兼容优先原则（先加列/加表，确认新版本稳定后再清理废弃结构），避免大表锁表导致 4S 店白天高峰期业务中断。
- 每次迁移变更同步重新生成 [docs/generated/db-schema.md](generated/db-schema.md) 并在 CI 校验无漂移。

## 数据持久性与备份恢复目标（待演练验证）

- **RDS MySQL**：开启自动备份（保留 >= 30 天）与 Binlog PITR；目标 **RPO <= 5 分钟，RTO <= 30 分钟**（需在上线前通过 RDS 克隆实例完成至少一次恢复演练并记录到 [QUALITY_SCORE.md](QUALITY_SCORE.md)）。
- **阿里云 OSS**：开启版本控制（针对合同与重要单据前缀）及防误删策略；临时未关联业务的孤儿上传文件通过生命周期规则定期清理。
- **Redis**：定位于可重建缓存与短时分布式锁，不作为唯一持久化真相源；Redis 故障重启后允许短时重新登录与缓存回源。

## 可观测性

- **健康检查**：暴露 Spring Boot Actuator `/actuator/health/liveness` 与 `/actuator/health/readiness`（仅内网/ALB 可达，不暴露公网）。
- **结构化日志**：JSON 格式输出，统一注入 `trace_id`、`tenant_id`、`store_id`、`user_id`（严禁记录敏感明文）；初期走 Docker `json-file`（配置日志轮转防打满磁盘）+ ECS 云监控，后续接入阿里云 **SLS**。
- **核心告警指标**：
  - 应用 5xx 错误率、接口 P95 延迟、JVM 堆/GC 异常
  - RDS CPU / 连接数 / 慢查询 / 磁盘水位
  - Redis 内存使用率与连接数
  - Outbox 积压量与 `DEAD_LETTER`（死信）数量 > 0
  - 聚合支付日终对账长短款差异 > 0

## 外部依赖失败处理与降级

- **超时与隔离**：所有外呼（企微/钉钉、电子签章、聚合支付、OCR）显式配置连接超时（如 3s）与读取超时（如 5–10s），严禁在数据库事务内发起同步外部 HTTP 请求。
- **Outbox 异步补偿**：外部非实时副作用（合同归档、组织同步等）经 `sys_outbox_event` 指数退避重试，失败转死信并告警，支持人工修复后重放。
- **关键降级路径**：
  - OCR 不可用/超时 → 移动端自动提示并允许人工手录车牌/VIN 码继续接车或入库。
  - 企微/钉钉不可用 → 员工可通过本地账号密码登录回退。
  - 支付回调延迟 → 提供前端/财务端主动向支付通道查单补单入口 + 每日定时对账兜底。

## 发布与回滚清单

- 发布前：确认 Flyway 脚本可前向兼容、ACR 镜像 tag 明确、RDS 自动备份正常。
- 发布时：双机部署先摘除单节点 ALB 权重 → 更新容器并验证 readiness → 恢复流量再更新另一节点。
- 回滚：若应用异常，立即将容器镜像回退至上一稳定 Commit Tag；数据库变更优先通过前滚修复脚本处理，避免破坏性降级。

## 安全边界

- 环境配置与密钥通过安全方式注入容器（生产推荐 ECS 环境变量文件受限权限或阿里云 KMS），遵循 [SECURITY.md](SECURITY.md)。
- 未实际执行过的备份恢复演练或压测必须标为 `Not measured`，不得默认达标。
