# ADR-016: 接入通用 AI 基础库 `cxl-ai-copilot-kit`（薄适配层、SPI 归属与四块全量接入）

- 状态：Accepted
- 决策日期：2026-12-27
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[ADR-001 模块化单体与多租户](001-modular-monolith-and-multi-tenancy.md)、[ADR-003 数据库核心模型](003-core-database-model.md)、[ADR-006 双 ECS 容器化生产拓扑](006-ecs-oss-docker-production-topology.md)、[ADR-010 持久层与 SQL 边界](010-persistence-and-sql-boundaries.md)、[ADR-011 ERP 帮助助手与构建期帮助知识包](011-ai-help-assistant-and-knowledge-bundle.md)、[ADR-014 单槽 Docker 发布](014-single-slot-release-within-30s.md)、[ADR-015 外部 Agent 调用网关与 OAuth 2.1](015-agent-mcp-gateway-and-oauth.md)、[ADR-018](018-auth-redis-shedlock-http-and-mysql-test-standardization.md)、[SECURITY.md](../SECURITY.md)
- 演进说明（2026-12-30，ADR-018）：本文保留 ADR-016 定稿时的历史记录；文中“数据库 98 张表”与 `V1__init_schema.sql` 不变的描述已由 [ADR-018](018-auth-redis-shedlock-http-and-mysql-test-standardization.md) 演进为 Docker MySQL 8.0（`erp_demo`）+ Redis 7（DB 0）与 97 张表（96 张业务表 + 第三方框架表 `shedlock`），16 个后端模块不变。

---

## 1. 背景与问题

[ADR-011](011-ai-help-assistant-and-knowledge-bundle.md) 与 [ADR-015](015-agent-mcp-gateway-and-oauth.md) 建立的内置帮助助手（`erp-assistant`）与外部 Agent 调用网关（`erp-agent`）已在 ERP 内稳定运行；其中知识包编译、BM25 检索、OpenAI 兼容 SSE + Tools 客户端、离线降级、MCP Streamable HTTP 网关、OAuth 2.1 / PKCE 与受控 DCR 等能力具备跨项目复用价值，现沉淀为通用基础库 `cxl-ai-copilot-kit`。本次接入需要回答四个问题：

1. **接入范围**：一次性接入全部基础库能力，还是只迁移部分能力、保留旧实现并行？
2. **模块边界与 SPI 归属**：如何在不破坏 16 个后端 Maven 模块结构与 `ModuleBoundaryArchitectureTest` 守卫的前提下接入外部库（尤其是 `erp-infra` 的依赖定位）？
3. **存储与 Schema 兼容**：基础库默认使用 Spring `JdbcClient` 与自带标准 DDL；ERP 既有 `V1__init_schema.sql` 采用 `BIGINT` 租户/用户模型与 MyBatis-Plus，如何避免双套表结构或重写基线？
4. **对外契约与构建发布**：如何保证外部 OAuth/MCP 客户端、内置助手接口、前端调用与部署配置零破坏；本地阶段 1 免远程发包与 Docker 单槽发布如何做到可重复且不污染仓库？

---

## 2. 约束

- **架构守卫不变**：保持现有 16 个后端 Maven 模块与依赖方向，不新增模块、不修改 [ADR-011](011-ai-help-assistant-and-knowledge-bundle.md) / [ADR-015](015-agent-mcp-gateway-and-oauth.md) 确立的 L0 / L1 安全边界，`ModuleBoundaryArchitectureTest` 继续强制守卫。
- **基础设施零外部依赖**：`erp-infra` 对 `cxl-ai-copilot-kit` 保持**零依赖**，不把通用基础库引入基础设施层，避免所有业务模块被动传递 AI 相关依赖。
- **数据库基线不动**：保留 `V1__init_schema.sql` 既有 `ai_assistant_session`、`ai_assistant_message`、`agt_oauth_client`、`agt_oauth_grant` 表结构（`BIGINT` 租户/用户 ID）与现有 MyBatis-Plus Mapper；不新增表、不改基线、不启用基础库默认 `JdbcClient` 存储。
- **对外契约 100% 兼容**：OAuth/MCP 协议端点与响应、`/api/assistant/*`、`/api/agent/tools` 薄 REST 入口、`erp:l1:read` Scope、部署环境变量 `ERP_AI_*` 与 `ERP_AGENT_*` 全部保持与接入前一致；内置助手维持 `assistant-tools: []` 的 L0 只读边界。
- **零密钥与零二进制缓存污染**：严禁在仓库、镜像层或文档中写入真实密钥/token；不得把本地构建的 JAR、npm 包或 `~/.m2` 产物缓存提交进仓库。

---

## 3. 决策

### 3.1 一次性全量接入 4 块能力并保留薄适配层

按“全量接入、薄适配、不并行双实现”的原则，一次性接入 `cxl-ai-copilot-kit` 四个能力块：

| 能力块 | 基础库产物 | ERP 宿主落点 | 保留的薄适配职责 |
| --- | --- | --- | --- |
| 知识包编译 | `@cxl-ai/knowledge-bundle-cli` | 知识包构建脚本（`scripts/build-knowledge-bundle.mjs`）与 `Makefile` / Docker 构建阶段 | 仅保留 ERP 文档来源、路由/规则抽取配置与构建门禁接入，编译、确定性打包与 manifest 校验由基础库 CLI 完成 |
| 帮助助手后端 | `ai-assistant-spring-boot-starter` | `erp-assistant` | 配置映射（`ERP_AI_*`）、ERP `PrincipalContext` 适配、MyBatis-Plus 存储实现、ERP 页面链接与路由白名单适配 |
| 外部 Agent 网关与授权 | `agent-mcp-spring-boot-starter` + `agent-oauth-spring-boot-starter` | `erp-agent` | 8 个 L1 只读 `AiTool` 实现、ERP 权限/门店交集适配、OAuth 内部管理接口适配、审计与限流桥接 |
| 前端助手 SDK | `@cxl-ai/ai-assistant-core` + `@cxl-ai/ai-assistant-vue` | `frontend-admin` | ERP API 客户端注入、Element Plus 抽屉 UI 与授权页/已授权应用视图适配 |

- `erp-assistant` 与 `erp-agent` 均保留为**薄适配层（thin adapter）**，不搬移业务逻辑，也不让业务模块直接依赖基础库。
- 保持 16 个后端 Maven 模块结构与 `ModuleBoundaryArchitectureTest` 守卫不变；`erp-bootstrap` 仍为唯一装配入口。

### 3.2 模块边界与 SPI 归属

```mermaid
flowchart TD
    Boot["erp-bootstrap"] --> Assistant["erp-assistant (薄适配层)"]
    Boot --> Agent["erp-agent (薄适配层)"]
    Assistant --> KitA["ai-assistant-spring-boot-starter"]
    Agent --> KitM["agent-mcp-spring-boot-starter"]
    Agent --> KitO["agent-oauth-spring-boot-starter"]
    KitA --> KitCore["ai-runtime-core (com.cxl.ai.copilot.core.*)"]
    KitM --> KitCore
    KitO --> KitCore
    Assistant --> Infra["erp-infra"]
    Agent --> Infra
    Infra --> Common["erp-common"]
```

- **`erp-infra` 零依赖**：`erp-infra` 不引入任何 `cxl-ai-copilot-kit` 依赖，也不承载其 SPI；基础设施能力仍通过既有 Facade/SPI 暴露。
- **共用 SPI 放在 `erp-assistant`**：`PrincipalResolver`、`AiRateLimiter`、`IdGenerator` 三个宿主共用 SPI 的实现归属 `erp-assistant`，复用 ERP 现有登录上下文、Redis/内存双模式滑动窗口限流器与 `BIGINT` 主键生成策略；`erp-agent` 通过既有模块依赖单向复用，不反向要求 `erp-assistant` 依赖 `erp-agent`。
- **Agent 专属 SPI 放在 `erp-agent`**：Agent 专属鉴权/授权与工具执行适配（如 `AgentTokenAuthenticator`、`ResourceScopeCatalogProvider`、`WorkspaceMetaProvider`、`AgentGrantActivityRecorder` 及 OAuth 客户端/授权存储 SPI）全部落在 `erp-agent`，不污染 `erp-assistant` 与业务模块。
- 依赖规则继续保持 [ADR-015](015-agent-mcp-gateway-and-oauth.md)：`erp-assistant` 仅依赖 `erp-common`、`erp-infra` 与基础库；`erp-agent` 仅单向依赖 `erp-common`、`erp-infra`、`erp-analytics`、`erp-assistant`（共用 SPI）与各业务域只读 Facade；任何业务模块不得反向依赖两者。

### 3.3 存储适配：实现 4 个 Store SPI，停用默认 `JdbcClient` 存储

- 以现有 MyBatis-Plus Mapper 实现基础库 4 个 Store SPI：
  - `AssistantSessionStore` → `ai_assistant_session`
  - `AssistantMessageStore` → `ai_assistant_message`
  - `OAuthClientStore` → `agt_oauth_client`
  - `OAuthGrantStore` → `agt_oauth_grant`
- 保留 `V1__init_schema.sql` 中 `BIGINT` 租户/用户列、中文注释与 `extra_json` 等既有结构；不引入基础库标准 DDL，不启用其默认 `JdbcClient` 存储自动配置（通过宿主 Store Bean 覆盖/关闭默认配置）。
- 继续落实既有隔离与审计约束：助手会话按 `(tenant_id, user_id)` 本人隔离；OAuth 授权继续受 `tenant_id`、`user_id`、`token_version` 与门店子集交集约束；`agt_oauth_client` / `agt_oauth_grant` 仍为 `erp-agent` 唯一允许写入的表。

### 3.4 对外契约 100% 兼容与前端内部 DTO 对齐

**保持不变的外部契约**：

- OAuth 2.1 / PKCE 发现端点、授权码与令牌端点、受控 DCR、撤销行为，以及 MCP Streamable HTTP `/mcp` 的 `initialize` / `tools/list` / `tools/call` / `ping` 语义与错误格式；
- 内置助手 `/api/assistant/*` 接口路径、SSE 事件协议与离线降级行为；
- 薄 REST 工具入口 `/api/agent/tools`（`GET /api/agent/tools`、`POST /api/agent/tools/{name}`）继续保留；
- OAuth Scope 仍为 `erp:l1:read`；部署环境变量继续使用 `ERP_AI_*`（映射至 `cxl.ai.assistant.*`）与 `ERP_AGENT_*`；
- 内置助手维持 `assistant-tools: []`，不注册任何业务查询工具，保持 L0 只读边界。

**仅 `frontend-admin` 使用的 3 个 OAuth 内部接口对齐基础库 `resourceScopes` 模型**：

- `/api/agent/oauth/consent-context`、`/api/agent/grants`、`/api/agent/grants/{id}/revoke` 三个内部接口的前端 DTO 与基础库通用 `resourceScopes` 模型对齐（门店子集在内部统一表达为资源范围），接口路径与外部 OAuth 协议端点不变；
- 同步更新 `frontend-admin` 对应 TypeScript 类型与授权页/已授权应用视图映射，不改变用户可见语义。

### 3.5 构建与发布：本地阶段 1 与 BuildKit 上下文

- **阶段 1（本地联调，免远程发包）**：Java 依赖读取本机 `~/.m2` 中 `make install-local` 安装的 `com.cxl.ai:*` 快照；前端通过本地 `file:` / `link:` 引用 `packages/*`。本地路径与构建产物不提交 Git。
- **Docker 与单槽发布**：`deploy/docker/backend.Dockerfile` 与 `scripts/release-local.sh` 使用 BuildKit `additional_contexts` 引入基础库源码目录：

  ```text
  cxl_kit: ${CXL_AI_COPILOT_KIT_DIR:-../cxl-ai-copilot-kit}
  ```

  在容器构建阶段内编译安装基础库（Java 安装到构建容器本地 Maven 仓库，前端在构建容器内构建），不把任何预编译 JAR/npm 包缓存进仓库，保证镜像可重复构建且仓库零二进制污染。
- **后续演进**：待基础库发布私服后，可将依赖解析从“构建上下文内编译安装”平滑切换为私服坐标/制品源，宿主代码与薄适配层不变。

---

## 4. 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 保持 `erp-assistant` / `erp-agent` 全自研，不接入通用基础库 | 零迁移成本，现有实现稳定 | 知识包编译、SSE/Tools、MCP 与 OAuth 逻辑在跨项目重复维护，后续能力升级需逐仓库同步 |
| 仅接入部分块（如只接帮助助手、不接 MCP/OAuth） | 单次改动更小 | 两套运行时与契约长期并存，Agent 侧仍需维护重复实现；本次一次性全量接入代价可控且边界清晰 |
| 启用基础库默认 `JdbcClient` 存储与标准 DDL | 宿主 Store 代码最少 | 与既有 `V1` 基线 `BIGINT` 租户/用户模型和 MyBatis-Plus 持久层边界冲突（[ADR-010](010-persistence-and-sql-boundaries.md)），会产生双套表结构或被迫改基线 |
| 将共用 SPI 下放到 `erp-infra` | 看似更“基础设施化” | 会让 `erp-infra` 产生对所有模块可见的 AI 基础库依赖，违反零依赖原则；且这些 SPI 的使用方仅限 AI 模块 |
| 将本地编译的 JAR/npm 包直接提交仓库或打入镜像缓存 | 构建无需额外上下文 | 二进制缓存污染仓库且难以审计；改用 BuildKit `additional_contexts` 容器内编译更干净、可重复 |
| 阶段 1 先发布私服再接入 | 依赖管理规范 | 阻塞本地联调与验证节奏；先用 `~/.m2` / 本地包与容器内编译，后续切私服成本很低 |

---

## 5. 影响与验证方式

- **对现有架构的影响**：
  - 后端 16 个模块与数据库表均不新增、不删除（ADR-016 定稿时为 98 张业务表；已由 ADR-018 演进为 Docker MySQL 8.0 / 97 表：96 张业务表 + 第三方框架表 `shedlock`）；`V1__init_schema.sql` 与 `docs/generated/db-schema.md` 的变更仅来自 ADR-018 的会话表移除与 `shedlock` 新增；
  - `erp-assistant`、`erp-agent` 变为 `cxl-ai-copilot-kit` 薄适配层；`erp-infra` 保持零依赖；
  - `frontend-admin` 改为引用 `@cxl-ai/ai-assistant-core` / `@cxl-ai/ai-assistant-vue` 本地包，3 个 OAuth 内部接口 DTO 对齐 `resourceScopes`；
  - `deploy/docker/backend.Dockerfile` 与 `scripts/release-local.sh` 增加 BuildKit `cxl_kit` 上下文，Docker 构建需能访问基础库源码目录（可用 `CXL_AI_COPILOT_KIT_DIR` 覆盖默认相对路径）。
- **验证方式**：
  - **架构守卫**：`ModuleBoundaryArchitectureTest` 通过，确认 `erp-infra` 零 `cxl-ai-copilot-kit` 依赖、模块数与依赖方向不变、`erp-agent` 写 SQL 与非 `agt_*` 表限制不变。
  - **存储与 Schema**：`DataTableRegistry` / `SchemaInitIntegrationTest` 通过，`docs/generated/db-schema.md` 无差异，确认 4 个 Store SPI 走既有 MyBatis-Plus 表且默认 `JdbcClient` 存储未启用。
  - **契约回归**：现有 `AgentMcpGatewayIntegrationTest`、`AgentOAuthIntegrationTest`、助手后端集成测试与前端单测/E2E 全部通过；`/api/assistant/*`、`/mcp`、`/api/agent/tools`、`erp:l1:read`、`ERP_AI_*` / `ERP_AGENT_*` 行为不变，`assistant-tools: []` 仍生效。
  - **构建验证**：`make build-knowledge` 产物仍满足既有 manifest 与门禁；`make verify` 通过；带 `CXL_AI_COPILOT_KIT_DIR` 的 Docker 镜像构建成功且仓库 `git status` 无二进制缓存产物。
