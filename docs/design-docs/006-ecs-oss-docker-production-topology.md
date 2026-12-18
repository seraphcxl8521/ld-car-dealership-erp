# ADR-006: 双 ECS + OSS 全容器化生产部署拓扑与演进路径

- 状态：Accepted
- 决策日期：2026-12-18
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[RELIABILITY.md](../RELIABILITY.md)、[SECURITY.md](../SECURITY.md)、[ADR-001](001-modular-monolith-and-multi-tenancy.md)、[ADR-002](002-external-integrations-and-outbox.md)、[ADR-004](004-audit-trail-and-traceability.md)

---

## 1. 背景与问题

原生产拓扑规划在阿里云上采购 ALB/SLB、RDS MySQL 高可用版、Tair Redis 主从版、OSS、KMS 等多项托管云服务。在项目初期上线阶段，团队希望显著控制云基础设施固定开支，**仅付费采购阿里云 ECS（2 台）与 OSS**，其余中间件与入口组件全部通过 Docker 容器部署在 ECS 上。

需要明确以下关键取舍：
1. 在取消 ALB、RDS、Tair、KMS 后，如何划定计算与数据节点边界，避免应用与数据库互相抢占资源？
2. 自建 Docker MySQL 如何替代 RDS 的自动备份与按时间点恢复（PITR），把数据丢失风险控制在可接受范围内？
3. 如何在不引入重型监控栈的前提下，补齐自建容器化数据库/缓存的监控、告警、HTTPS 证书与发布回滚能力？

---

## 2. 约束

- 阿里云付费基础设施仅采购 **2 台 ECS** + **阿里云 OSS**（免费配套使用 **ACR 个人版** 与 **ECS 基础云监控**）。
- 一期外部业务服务（企业微信/钉钉、电子签章、聚合支付/POS、行驶证/VIN OCR、阿里云短信）按业务需要正常开通接入，架构上仍统一收口在 `erp-integration`。
- 多租户共享表隔离、Outbox 本地事件表、客户端 OSS 直传及审计日志 5 年 OSS WORM 归档等核心架构约束保持不变。
- 业务代码层必须与部署形态解耦，未来租户规模增长后可无痛平迁回 RDS / Tair / ALB。

---

## 3. 决策

### 3.1 双 ECS 职责分离（同 VPC 内网）

- **`ECS-App`（应用节点，绑定固定 EIP + ICP 备案域名）**：
  - 运行 `erp-nginx`（托管 PC/H5 静态资源、`/api/**` 反代、HTTPS 443 终止，配合 `acme.sh` / `Certbot` 自动续期证书）与 `erp-backend`（Spring Boot 3.x / Java 21 模块化单体，内置 AJ-Captcha 行为滑块）。
  - 安全组公网入方向仅开放 `80`/`443`；`/actuator/**` 禁止经 Nginx 暴露公网。
  - 固定 EIP 同步作为外呼出口，满足企微/钉钉、聚合支付、电子签章白名单要求。
- **`ECS-Data`（数据节点，禁绑公网 IP）**：
  - 运行 Docker `mysql`（MySQL 8.0）与 Docker `redis`（Redis 7.x），挂载独立云盘数据卷（`/data/mysql`、`/data/redis`），与系统盘分离。
  - 安全组仅允许 `ECS-App` 的 VPC 内网 IP 访问 `3306`/`6379`；SSH 仅通过内网跳板或阿里云 Workbench 运维。
  - 备份/归档走**同地域 OSS 内网 Endpoint**（免公网流量费），镜像走**同地域 ACR 个人版内网地址**，全程无需给 `ECS-Data` 开通公网。

### 3.2 自建 Docker MySQL 备份与 PITR（替代 RDS）

- MySQL 开启 `binlog_format=ROW`、`sync_binlog=1`、`innodb_flush_log_at_trx_commit=1`。
- `ECS-Data` 上运行定时备份任务：
  - **每日凌晨全量备份**（XtraBackup 或 `mysqldump --single-transaction --source-data=2`）压缩上传至 OSS 私有备份桶。
  - **每 5–15 分钟增量同步 Binlog** 至 OSS 私有备份桶，支持按时间点恢复（PITR）。
  - **独立数据盘开启阿里云自动快照**作为第二道防线。
- 调整容灾目标：**RPO ≤ 15 分钟，RTO ≤ 1–2 小时**（单机故障需重建实例并从 OSS 全量+Binlog 恢复），上线前必须完成恢复演练。
- `sys_audit_log` 继续保留按月 RANGE 分区、应用账号仅授 `INSERT`/`SELECT`、超过 12 个月归档至 **OSS WORM 私有归档桶（5 年不可删改）**。

### 3.3 Docker Redis 约束（替代 Tair）

- 仅限 VPC 内网访问，强制配置 `requirepass` 密码认证与合理 `maxmemory` 上限。
- 为防止内存淘汰误删分布式锁或限流窗口，缓存与分布式锁隔离或采用 `volatile-lru`（仅对普通缓存设淘汰，避免 OOM 驱逐锁键）。
- Redis 仍定位为可重建状态，重启后允许短时重新登录与缓存回源。

### 3.4 镜像分发、发布窗口与密钥管理

- **镜像分发**：CI/本地构建后推送**阿里云 ACR 个人版（免费）**，强制使用 Git Commit Tag，禁用 `latest`；两台 ECS 走 VPC 内网拉取，不在生产机编译。
- **发布方式**：常规升级安排在夜间非营业窗口，在 `ECS-App` 直接更新 Tag 重启容器（短暂停机约 15–30 秒）；异常时回退上一 Commit Tag 秒级回滚。
- **密钥管理**：两台 ECS 宿主机各自维护 `chmod 600` 的受限 `.env` 文件（严禁入 Git）；用于加密库内第三方密钥的 AES-GCM 主密钥须离线加密备份（如密码管理器），防止主机故障导致无法解密。

### 3.5 极简可观测性与风控

- **人机验证**：锁定开源 **AJ-Captcha**（内嵌 `erp-backend`，状态存 Redis），零额外云服务费。
- **日志**：Docker `json-file` 严格配置轮转（如 `max-size: 50m`、`max-file: 5`）防打满磁盘。
- **监控告警**：ECS 免费基础云监控 + 宿主机 cron 巡检脚本，定时检测容器健康、磁盘水位（>80%）、MySQL 连接/慢查询、Redis 内存、**全量与 Binlog 备份成功状态**，配合应用内 Outbox 死信与对账差异监控，统一推送**企微/钉钉 Webhook**。

---

## 4. 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 单台 ECS 跑全部容器 | 成本最低 | 售后/财务高峰或定时备份时 MySQL IO 与 JVM 互相抢占，排查与扩容困难 |
| 沿用 RDS + Tair + ALB 全托管 | 无单点、免维护备份与监控 | 初期固定云资源月费较高，不符合当前预算约束 |
| 在 ECS 上自建 Prometheus + Grafana + Loki | 可视化指标与日志检索强 | 额外占用 1–2GB 以上内存与运维精力，初期极简巡检脚本 + 企微告警性价比更高 |

---

## 5. 影响、风险与平滑演进路径

- **明确接受的风险**：`ECS-App` 与 `ECS-Data` 均为单点节点，硬件故障或内核重启会导致业务中断，且无法在白天营业时段无感发布。
- **平滑演进路线（业务代码零改造）**：
  1. **消除数据单点**：将 `ECS-Data` 上的 Docker MySQL / Redis 迁回阿里云 **RDS MySQL（高可用版）** 与 **Tair（Redis 主从版）**，仅改连接串环境变量。
  2. **消除应用单点与停机发布**：在 `ECS-App` 前挂 **ALB/SLB** 并横向扩容第 2 台应用节点（或迁移至 SAE/ACK）。
  3. **大规模数据演进**：按 [ADR-001](001-modular-monolith-and-multi-tenancy.md) 执行读写分离 → 大租户独立库 → 按域垂直分库 → PolarDB-X 分片。

---

## 6. 验证方式

- 在测试/预发双 ECS 环境演练：`ECS-Data` 禁公网状态下正常完成内网拉取镜像、MySQL 全量+Binlog 同步至 OSS 内网 Endpoint、审计分区归档至 OSS WORM。
- 模拟 `ECS-Data` 宕机，在新容器按 OSS 全量备份 + Binlog 执行 PITR 恢复并校验数据一致性与耗时（目标 RTO ≤ 1–2 小时）。
- 验证安全组规则：公网无法直连 `3306`/`6379` 与 `/actuator/**`，巡检脚本异常时能准确触达企微/钉钉告警。
