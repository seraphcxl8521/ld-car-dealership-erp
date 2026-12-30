# T01：Maven 依赖治理与 MCP SDK 冗余清理

- **所属波次**：Wave 1（与 T02/T03/T04 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：4 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T01`
- **前置依赖**：无

## 目标

统一升级并收口后端 Maven 依赖坐标，对齐 `ld-distro-dms`，并彻底清理 H2 与冗余的 MCP SDK 直接声明。

## 独占改动文件

- `backend/pom.xml`
- `backend/erp-infra/pom.xml`
- `backend/erp-iam/pom.xml`
- `backend/erp-platform/pom.xml`
- `backend/erp-analytics/pom.xml`
- `backend/erp-assistant/pom.xml`
- `backend/erp-agent/pom.xml`
- `backend/erp-bootstrap/pom.xml`

## 实施要求

1. **`backend/pom.xml`**：
   - 新增版本属性：`<sa-token.version>1.44.0</sa-token.version>`、`<redisson.version>3.52.0</redisson.version>`、`<shedlock.version>6.11.0</shedlock.version>`；
   - 在 `<dependencyManagement>` 中登记：
     - `cn.dev33:sa-token-spring-boot3-starter:${sa-token.version}`
     - `cn.dev33:sa-token-redis-jackson:${sa-token.version}`
     - `org.redisson:redisson-spring-boot-starter:${redisson.version}`
     - `net.javacrumbs.shedlock:shedlock-spring:${shedlock.version}`
     - `net.javacrumbs.shedlock:shedlock-provider-jdbc-template:${shedlock.version}`
     - `com.cxl.ai:ai-runtime-satoken:${cxl-ai-copilot-kit.version}`
   - **删除** `<mcp-sdk.version>` 以及 `io.modelcontextprotocol.sdk:mcp`、`io.modelcontextprotocol.sdk:mcp-json-jackson2` 的 `dependencyManagement`。
2. **模块级 POM**：
   - `erp-infra/pom.xml`：用 `org.redisson:redisson-spring-boot-starter` 替换 `spring-boot-starter-data-redis`；引入 `net.javacrumbs.shedlock:shedlock-spring`（供 `@SchedulerLock` 注解与锁配置）；**严禁引入任何 `com.cxl.ai:*` 依赖**（ADR-016 红线）。
   - `erp-iam/pom.xml`、`erp-platform/pom.xml`：引入 `cn.dev33:sa-token-spring-boot3-starter`。
   - `erp-analytics/pom.xml`：依赖 `erp-infra` 传递或显式引入 `org.redisson:redisson-spring-boot-starter` / `net.javacrumbs.shedlock:shedlock-spring`（如需要）。
   - `erp-assistant/pom.xml`、`erp-agent/pom.xml`：引入 `com.cxl.ai:ai-runtime-satoken`；**从 `erp-agent/pom.xml` 删除**对 `io.modelcontextprotocol.sdk:mcp`（含 exclusions）和 `mcp-json-jackson2` 的直接依赖声明，由 `agent-mcp-spring-boot-starter` 传递提供。
   - `erp-bootstrap/pom.xml`：**删除** `com.h2database:h2`；引入 `cn.dev33:sa-token-redis-jackson`、`net.javacrumbs.shedlock:shedlock-provider-jdbc-template`；为 `maven-surefire-plugin` 配置 `<excludedGroups>${erp.test.excludedGroups}</excludedGroups>`，默认 `<erp.test.excludedGroups>integration</erp.test.excludedGroups>`。
   - 检查 `erp-vehicle`、`erp-crm`、`erp-hr` 是否能解析 `@SchedulerLock`（若通过 `erp-infra` 传递则无需重复声明）。

## 基础验收标准

- `cd backend && mvn -q help:effective-pom >/dev/null` 或 `mvn -q dependency:tree -pl erp-agent` 确认 `io.modelcontextprotocol.sdk:mcp` 仅经由 `agent-mcp-spring-boot-starter` 传递引入；
- `rg "h2database|io\.modelcontextprotocol" backend/pom.xml backend/*/pom.xml` 输出为空；
- `rg "cxl\.ai" backend/erp-infra/pom.xml` 输出为空。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
