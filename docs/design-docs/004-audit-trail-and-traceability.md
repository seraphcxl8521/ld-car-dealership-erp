# ADR-004: 全链路操作审计与业务追溯体系

- 状态：Accepted（2026-12-21 对齐一期落库字段与查询查看能力）
- 决策日期：2026-12-17（修订：2026-12-21）
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[全链路操作审计与追溯产品规格](../product-specs/audit-and-traceability.md)、[ADR-003](003-core-database-model.md)、[SECURITY.md](../SECURITY.md)、[RELIABILITY.md](../RELIABILITY.md)

---

## 1. 背景与目标

4S 店集团 ERP 涉及高价值整车资产、高频配件领料、多方资金结算、特价让利、客户隐私资料及跨门店调拨，一旦发生账实不符、私自改价、违规放车或客户资料泄露，必须能快速回答五个问题：**谁（Who）、在什么时候（When）、从哪个终端/IP（Where）、对哪张单据或哪台车做了什么（What & Diff）、为什么改/谁批的（Why）**。

同时，审计体系必须满足两个工程约束：
1. 不得因记录无关紧要的普通分页查询而撑爆阿里云 RDS 业务库。
2. 审计记录本身不得泄露明文密码/密钥/原始证件号，且不得被内部人员篡改或删除。

---

## 2. 分层采集边界

| 层级 | 覆盖操作范围 | 存储去向 | 目的 |
| --- | --- | --- | --- |
| **结构化审计日志（`sys_audit_log`）** | 1. **全部写操作**：增、删、改、审批、状态流转、登录/登出/踢下线、权限与角色变更、企微/钉钉组织同步<br/>2. **高敏读操作**：Excel/CSV 导出、单据打印、点击查看客户明文手机号/身份证、查看整车采购底价与单车毛利 | MySQL `sys_audit_log`（热 12 个月）→ 阿里云 OSS WORM（冷存 5 年） | 业务追溯、单据时间轴、财务与风控审计 |
| **访问与运行日志** | 普通列表分页查询、常规详情浏览、心跳健康检查、静态资源请求 | 容器结构化 JSON 日志（Docker `json-file` 轮转，后续可接 SLS） | 性能排查、流量分析与异常告警，不占用业务库存储 |

---

## 3. 业务语义级 Diff 与采集实现（`erp-infra`）

### 3.1 采集机制
在 `erp-infra` 中提供统一的 `@AuditLog` 注解 + Spring AOP 切面 + `AuditDiffRecorder` 上下文工具：

1. **注解声明元数据**：在 Controller / Application Service 写入口标注模块、动作码（如 `SALES_ORDER_UPDATE_PRICE`）、目标类型（`SALES_ORDER`）、目标 ID/单据号/VIN 的 SpEL 表达式、风险等级（`HIGH` / `NORMAL` / `SENSITIVE_READ`）。
2. **字段级前后对比与请求上下文（一期实用平衡落库）**：
   - 在 `sys_audit_log` 中新增 `client_ip`、`trace_id`、`changed_fields_json` 三列：`client_ip` 与 `trace_id` 由请求拦截器自动注入上下文并由 `AuditService` 自动填充，无需各业务方法手传；
   - 对高风险变更（改价、特批、调岗、考勤修正、角色/权限变更、绩效校准等）记录结构化 `changed_fields_json`：`[{"field":"...","label":"...","before":"...","after":"..."}]`，其余普通写操作保留可读 `summary`；一期不落库整表 `before_json` / `after_json` 以避免日志表膨胀。
   - 修复 `risk_level` 判定逻辑：支持显式区分 `HIGH` / `NORMAL` / `SENSITIVE_READ`，不再误判为全部 `NORMAL`。
3. **敏感字段自动脱敏与防底价旁路**：`AuditService` 写入 `changed_fields_json` 与 `summary` 前统一执行脱敏兜底，强制掩码或剔除 `password`、`secret`、`token`、`idNo`、`bankAccount` 与完整手机号；单据时间轴接口（`GET /api/audit-logs/target`）按调用方权限裁剪成本/底价类条目，禁止通过日志旁路反推商业底价。
4. **独立事务失败审计**：`AuditService` 提供 `recordRequiresNew(...)`（`PROPAGATION_REQUIRES_NEW`），由 `AuthInterceptor`（401/403）与 `GlobalExceptionHandler`（403 越权及被拒绝的写操作）统一落库 `result = FAIL`，确保主业务事务回滚不丢失安全审计证据。

### 3.2 四维追溯视角
1. **单据内嵌时间轴**：在销售订单、维保工单、整车调拨单、采购单、退款单详情页直接按 `(tenant_id, target_type, target_id)` 倒序展示可读操作历史与变更 Diff。
2. **VIN 整车全生命周期追溯**：所有涉及具体车辆的操作统一冗余写入 `vin` 字段，集团/门店管理者输入车架号即可一键拉出该车从**采购入库 → PDI → 跨店调拨 → 锁车改价 → 电子签章 → 收款放车 → 历次售后维保**的完整时间轴。
3. **操作人/门店行为审计**：按 `operator_id` 或 `store_id` 排查某员工在特定时间段内的全部操作与导出记录。
4. **风控与全链路追踪**：按 `result = FAIL`（越权拦截/非法状态流转）、`risk_level = HIGH`、`SENSITIVE_READ` 及 `trace_id` 关联排查异常行为。

---

## 4. 分级可靠性写入策略

| 操作类型 | 写入方式 | 事务行为 |
| --- | --- | --- |
| **高风险与核心写操作**（资金、库存、锁车/放车、审批、权限变更、单据状态流转） | **同步同事务落库**（`PROPAGATION_REQUIRED`） | 与业务数据同提交同回滚，保证业务成功则审计记录**零丢失** |
| **失败/越权拦截操作**（权限拒绝、状态校验失败、审批驳回异常） | **独立新事务写入**（`PROPAGATION_REQUIRES_NEW`）或异步落库 | 业务事务回滚不影响失败审计记录保留，完整留存风控证据 |
| **普通非核心操作与高敏读操作**（Excel 导出、打印、看明文、登录） | **有界异步线程池批量写入**（优雅停机前刷盘） | 不增加主接口延迟，降低高峰期 RDS 写锁竞争 |

---

## 5. 防篡改、按月分区与 5 年冷归档（MySQL + OSS）

### 5.1 防篡改约束（Append-only）
- 应用层严禁暴露任何针对 `sys_audit_log` 的 `UPDATE` 或 `DELETE` 接口与 Mapper 方法。
- 生产环境 MySQL（起步为 `ECS-Data` Docker MySQL，未来迁回 RDS 同理）为应用使用的数据库账号对 `sys_audit_log` **仅授予 `INSERT`、`SELECT` 权限**（DDL 分区维护由独立运维账号执行）。

### 5.2 热冷分层留存策略
- **热数据（最近 12 个月）**：存于 MySQL `sys_audit_log`，按 `created_at` 做**按月 RANGE 分区**（例如 `p202612`、`p202701`），在线支持毫秒/百毫秒级追溯检索。
- **冷数据归档（超过 12 个月 → 保存满 5 年）**：
  1. 每月初定时归档任务将 12 个月前的完整月度分区数据导出为压缩 Parquet / JSONL.gz 文件（附 SHA-256 校验清单）。
  2. 经同地域 OSS 内网 Endpoint 上传至阿里云 OSS 私有归档桶（路径 `audit-archive/{yyyy}/{yyyy-MM}/...`，存储类型设为低频/归档存储，并开启 **OSS WORM 合规保留策略 5 年不可删改**）。
  3. 校验 OSS 文件完整性与行数一致后，运维脚本执行 `ALTER TABLE sys_audit_log DROP PARTITION pYYYYMM` 秒级释放数据库磁盘空间（不产生大事务锁表或碎片）。

---

## 6. 验证方式

- **集成测试**：覆盖更新单据自动产出 `changed_fields_json`、敏感字段（密码/身份证/手机号）在审计快照中已脱敏、越权请求失败仍成功写入 `result = FAIL` 审计记录。
- **权限校验**：验证生产/测试数据库应用账号对 `sys_audit_log` 执行 `UPDATE` / `DELETE` 被 MySQL 拒绝。
- **归档演练**：上线前在测试环境演练单月分区导出至 MinIO/OSS、校验哈希及 `DROP PARTITION` 流程，并记录到 [QUALITY_SCORE.md](../QUALITY_SCORE.md)。
- **Agent 委托追溯**：`sys_audit_log` 已预留 `actor_type`（`HUMAN`/`AGENT`）与 `delegated_by_user_id`；Demo 2026-12-19 已用集成测试验证 `AGENT` 与委托人工号可落库。L4 动作不可调用、L1–L3 权限裁剪将在接入 Agent Tool 时验证。
