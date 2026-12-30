# 子任务 Spec：F03 MCP 绝对 URL、AI fail-fast 与父 POM Surefire 统一配置（`DEF-09`/`10`/`12` P2）

- 所属计划：[Issue #50 验收缺陷修复实现计划](../2026-12-30-issue50-acceptance-bugfix.md)
- 波次：Wave 1（并行）
- 预估时长：6 分钟
- 难度分：3
- 委派智能体：`claude`
- 独立工作树 / 分支：是 / `feat/issue50-F03`
- 前置依赖：无

## 独占文件范围

- `backend/erp-bootstrap/src/main/resources/application.yml`
- `backend/erp-bootstrap/src/test/java/com/ld/cardealer/bootstrap/AgentOAuthIntegrationTest.java`
- `backend/erp-assistant/src/main/java/com/ld/cardealer/assistant/spi/ErpAiRateLimiter.java`
- `backend/erp-assistant/src/main/java/com/ld/cardealer/assistant/config/AssistantConfig.java`（及受影响的 `erp-assistant` 单测）
- `backend/erp-agent/src/main/java/com/ld/cardealer/agent/spi/ErpEphemeralStateStore.java`（及受影响的 `erp-agent` 单测）
- `backend/pom.xml`
- `backend/erp-bootstrap/pom.xml`

## 修复要求

1. **修复 `DEF-09`（`/mcp` 401 `resource_metadata` 绝对 URL）**：
   - 在 `backend/erp-bootstrap/src/main/resources/application.yml` 中配置 `cxl.ai.mcp.resource-metadata-url` 为基于 issuer 的绝对 URL（例如 `${cxl.ai.oauth.issuer}/.well-known/oauth-protected-resource`，请核实 `cxl-ai-copilot-kit` 对应属性名与占位符解析规则），使 `POST /mcp` 与 legacy `/api/agent/tools` 均返回绝对 URL；
   - 在 `AgentOAuthIntegrationTest.java` 中收紧 `/mcp` 未鉴权 401 `WWW-Authenticate` 断言，校验 `resource_metadata` 以 `http://` 或 `https://` 开头且指向 `/.well-known/oauth-protected-resource`。
2. **修复 `DEF-10`（主装配 `RedissonClient == null` fail-fast）**：
   - 在 `ErpAiRateLimiter`、`ErpEphemeralStateStore` 与 `AssistantConfig` 中移除主代码生产路径静默 `new InMemory*` 回退，改为 `RedissonClient` 缺失时 fail-fast（`Objects.requireNonNull` / 显式抛 `IllegalStateException`）；
   - 如纯单测需要内存替身，仅保留包级/测试构造器或让单测直接传入 `InMemory*`/mock，保持 `erp-infra` 对 `cxl-ai-copilot-kit` 零依赖红线不变。
3. **修复 `DEF-12`（父 POM 统一 Surefire `excludedGroups`）**：
   - 将 `<excludedGroups>${erp.test.excludedGroups}</excludedGroups>` 上提至 `backend/pom.xml` 的 `maven-surefire-plugin` 配置中统一生效，清理 `backend/erp-bootstrap/pom.xml` 的重复声明，确保全仓 16 个模块在 `make verify-backend` 下统一排除 `integration`。

## 本地基础验证

- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`（纯单测与架构门禁全绿，且 `erp-assistant`/`erp-agent` 单测全部通过）；
- `rg -n 'new InMemory' backend --glob '**/src/main/**'` 为空。

## 25 分钟预警 / 30 分钟熔断交接要求

收到预警或熔断指令时，记录已完成的三项子修复状态与改动文件，保留分支现场并停止。
