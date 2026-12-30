# T13：架构守卫、生产配置校验与 MySQL Schema 门禁适配

- **所属波次**：Wave 3（与 T08/T09/T11/T14 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：6 分钟
- **难度分**：3
- **委派智能体**：`claude`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T13`
- **前置依赖**：`T01`、`T02`、`T03`

## 目标

加固静态架构守卫与生产配置门禁，将 `SchemaInitIntegrationTest` 切换为真实 MySQL 8.0 `information_schema` 校验（97 表 + `shedlock` 豁免），并删除基于 H2 的旧 `SchemaDocGenerator`。

## 独占改动文件

- `backend/erp-bootstrap/src/test/java/com/ld/cardealer/bootstrap/ModuleBoundaryArchitectureTest.java`
- `backend/erp-bootstrap/src/test/java/com/ld/cardealer/bootstrap/ProductionConfigTest.java`
- `backend/erp-bootstrap/src/test/java/com/ld/cardealer/bootstrap/SchemaInitIntegrationTest.java`
- `backend/erp-bootstrap/src/test/java/com/ld/cardealer/bootstrap/SchemaDocGenerator.java`（删除）

## 实施要求

1. **`ModuleBoundaryArchitectureTest.java`**（纯静态单测，不打 `@Tag("integration")`，随 `make verify-backend` 每次运行）：
   - 更新表清单常量：移除 `plt_platform_session`、`sys_user_session`，加入 `shedlock`；
   - 新增 3 条防回退架构守卫断言：
     1. 禁止 `backend/` 下任何 Java 源码直接 `import io.modelcontextprotocol.*`，且禁止 `backend/pom.xml` 与各子模块 `pom.xml` 直接声明 `io.modelcontextprotocol.sdk`；
     2. 禁止 `backend/` 生产源码出现 `StringRedisTemplate` 或 `RedisTemplate`；
     3. 禁止 `backend/` 任何 `pom.xml` 或配置出现 `com.h2database` / `org.h2.Driver` / `jdbc:h2:`；
   - 保留既有 `erp-infra` 对 `com.cxl.ai` 零依赖守卫。
2. **`ProductionConfigTest.java`**（纯静态单测，不打 `@Tag("integration")`）：
   - 适配 `application-prod.yml` 与 `application-local-docker.yml` 新结构：移除对 `erp.redis.enabled` 和旧 `erp.jwt.secret` 的断言，改为校验 `spring.data.redis.{host,port,password}`、`erp.crypto.master-key` 与 `cxl.ai.oauth.jwt-secret`（包含 `ERP_AGENT_OAUTH_JWT_SECRET` / `APP_JWT_SECRET`）无明文默认回退。
3. **`SchemaInitIntegrationTest.java`**（标 `@Tag("integration")`）：
   - 将 H2 专用的 `table_schema = 'public'` 与 `remarks` 列，改为 MySQL 8.0 标准的 `table_schema = DATABASE()`、`table_comment` / `column_comment`；
   - 断言表数为 **97**（移除了 `sys_user_session` / `plt_platform_session`，新增 `shedlock`）；
   - 对 `shedlock` 表显式豁免 `created_at` / `updated_at` / `extra_json` 校验，但继续强制校验其中文表/列注释；
   - 删除内部起临时 H2 库对比 `V1__init_schema.sql` 与 `V1__demo_init.sql` 的方法，改为静态 SQL 解析对比或基于 MySQL 连接校验。
4. **删除 `SchemaDocGenerator.java`**（已由 `T03` 的 Node 静态脚本取代）。

## 基础验收标准

- `cd backend && mvn -q -pl erp-bootstrap -am test -Dtest=ModuleBoundaryArchitectureTest,ProductionConfigTest` 静态门禁可运行（待 `T08`/`T09`/`T11` 合流后全绿）。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
