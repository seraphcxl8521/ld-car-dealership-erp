# T02：`V1` Schema 压平（98→97 表）与表分类注册

- **所属波次**：Wave 1（与 T01/T03/T04 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：5 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T02`
- **前置依赖**：无

## 目标

按首次生产发布前单一 `V1` 基线规则，移除废弃的 `sys_user_session`、`plt_platform_session` 两张会话表，新增 ShedLock 第三方框架表 `shedlock`，同步更新表分类与多租户白名单。

## 独占改动文件

- `backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql`
- `backend/erp-bootstrap/src/main/resources/db/init/demo/V1__demo_init.sql`
- `backend/erp-bootstrap/src/main/resources/db/seed/demo/demo_seed.sql`（若存在对被删表的 seed 语句则清理）
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/tenant/DataTableRegistry.java`
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/tenant/ErpTenantLineHandler.java`

## 实施要求

1. **删除废弃表**：
   - 在 `V1__init_schema.sql` 和 `V1__demo_init.sql` 中删除 `plt_platform_session` 和 `sys_user_session` 的建表及索引语句；
   - 保留 `plt_support_session`（技术支持只读代登继续使用）；
   - 检查 `demo_seed.sql` 及 `V1__demo_init.sql` 尾部数据初始化脚本，清理任何向这两张表插入数据的语句（如有）；
   - 更新文件顶部注释中的总表数说明（`98` → `97`）。
2. **新增 `shedlock` 表**（放在基础设施/平台节，完全对齐 `ld-distro-dms`）：
   ```sql
   CREATE TABLE shedlock (
       name VARCHAR(64) NOT NULL COMMENT '定时任务锁名称',
       lock_until TIMESTAMP(3) NOT NULL COMMENT '锁定截止时间',
       locked_at TIMESTAMP(3) NOT NULL COMMENT '加锁时间',
       locked_by VARCHAR(255) NOT NULL COMMENT '加锁实例标识',
       PRIMARY KEY (name)
   ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ShedLock 分布式定时任务锁表（第三方框架表，豁免时间戳与扩展列约束）';
   ```
3. **更新表分类与租户拦截器白名单**：
   - 在 `DataTableRegistry.java` 中移除 `plt_platform_session`、`sys_user_session`，登记 `shedlock`（按系统/平台非租户基础设施表分类）；
   - 在 `ErpTenantLineHandler.java` 中移除 `plt_platform_session`、`sys_user_session`（若有），将 `shedlock` 加入忽略租户隔离白名单。

## 基础验收标准

- `rg -c "CREATE TABLE " backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql` 结果为 `97`；
- `rg -c "CREATE TABLE " backend/erp-bootstrap/src/main/resources/db/init/demo/V1__demo_init.sql` 结果为 `97`；
- `rg "sys_user_session|plt_platform_session" backend/erp-bootstrap/src/main/resources/db/ backend/erp-infra/src/main/java/` 输出为空；
- `rg "shedlock" backend/erp-infra/src/main/java/` 命中 `DataTableRegistry` 与 `ErpTenantLineHandler`。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
