# T14：测试配置去 H2、`@Tag("integration")` 标注与基础编译适配

- **所属波次**：Wave 3（与 T08/T09/T11/T13 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：6 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T14`
- **前置依赖**：`T01`、`T03`

## 目标

移除测试配置中的 H2 内存库与 Redis 排除项，指向本地 Docker MySQL `erp_test` + Redis DB 1；为全部 `@SpringBootTest` 集成测试统一标注 `@Tag("integration")`，并清理测试代码中因下线 `JwtTokenProvider`、`/api/auth/refresh`、`sys_user_session`、`InMemory*` 导致的编译错误。

## 独占改动文件

- `backend/erp-bootstrap/src/test/resources/application.yml`
- `backend/erp-bootstrap/src/test/resources/application-demo.yml`（按需清理或对齐 `erp_test`）
- `backend/erp-bootstrap/src/test/java/com/ld/cardealer/bootstrap/*IntegrationTest.java`（除 `SchemaInitIntegrationTest.java` 由 `T13` 负责外，以及 `DataPermissionClassificationTest.java`）

## 实施要求

1. **测试配置文件去 H2**：
   - `backend/erp-bootstrap/src/test/resources/application.yml`（与 `application-demo.yml`）移除 `RedisAutoConfiguration` 排除项与 `jdbc:h2:mem:demo`；
   - 配置连接 `jdbc:mysql://${TEST_DB_HOST:127.0.0.1}:${TEST_DB_PORT:3306}/${TEST_DB_NAME:erp_test}?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai`，Redis 配置 `database: ${TEST_REDIS_DATABASE:1}`、host/port/password 对应 `docker-compose.demo.yml`；
   - 配置 `cxl.ai.oauth.jwt-secret: test-only-oauth-jwt-secret-at-least-32-bytes` 与 `erp.crypto.master-key` 测试占位值。
2. **批量打 `@Tag("integration")`**：
   - 为 `erp-bootstrap/src/test/java` 下所有带 `@SpringBootTest` 的测试类（不含 `T13` 负责的 `SchemaInitIntegrationTest`）统一加上 `@Tag("integration")`；
   - 确保纯单元测试（`CsvExportWriterTest`、`DocumentTimeQueryTest`、`PageRequestTest`、`PageResultTest`、`DocumentExportServiceTest`、`AgentToolSpiTest`、`ModuleBoundaryArchitectureTest`、`ProductionConfigTest`）**不打** `@Tag("integration")`，保持 `make verify-backend` 免 DB/Redis 秒级跑。
3. **清理测试编译引用**：
   - 扫描 `backend/erp-bootstrap/src/test/java` 中对 `JwtTokenProvider`、`refreshToken`、`/api/auth/refresh`、`sys_user_session`、`plt_platform_session`、`InMemory*`、`blacklistToken` 的引用，将过时的旧 JWT/Refresh 用例改为适配 Sa-Token 登录/登出/踢下线语义，确保全套测试类 `test-compile` 零报错。

## 基础验收标准

- `rg "jdbc:h2|org\.h2\.Driver|RedisAutoConfiguration" backend/erp-bootstrap/src/test/resources/` 输出为空；
- `rg "JwtTokenProvider|InMemoryDistributedLock|InMemoryRateLimiter|InMemorySecurityStateStore" backend/erp-bootstrap/src/test/java/` 输出为空；
- `cd backend && mvn -q test-compile` 全部编译通过（Wave 3 合流后复核）。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
