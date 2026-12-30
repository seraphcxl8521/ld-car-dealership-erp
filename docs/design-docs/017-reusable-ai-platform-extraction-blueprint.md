# ADR-017: 跨项目可复用 AI 助手与外部 Agent 网关抽象蓝图

- 状态：Draft（规划蓝图，待独立私有包仓库立项实施）
- 决策日期：2026-12-27
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[PRODUCT_SENSE.md](../PRODUCT_SENSE.md)、[ADR-011 ERP 帮助助手与构建期帮助知识包](011-ai-help-assistant-and-knowledge-bundle.md)、[ADR-015 外部 Agent 调用网关与 OAuth 2.1](015-agent-mcp-gateway-and-oauth.md)、[ERP 帮助助手产品规格](../product-specs/ai-help-assistant.md)、[外部 Agent 接入产品规格](../product-specs/agent-mcp-integration.md)、[SECURITY.md](../SECURITY.md)

---

## 1. 背景与问题

`ld-car-dealership-erp` 在生产实践与验收中已经沉淀了两套轻运维、高安全、零重型 AI 框架的完整能力：

1. **应用内帮助助手（`erp-assistant` + `scripts/build-knowledge-bundle.mjs` + `HelpAssistantDrawer.vue`）**：构建期确定性知识包、零向量库内存 BM25、纯 JDK `HttpClient` OpenAI 兼容流式客户端、无 Key/故障自动离线降级、按角色权限裁剪并自动锚点化站内链接、POST SSE 右侧抽屉。
2. **外部 Agent 调用网关（`erp-agent`）**：官方 MCP Java SDK Streamable HTTP `/mcp` 端点、OAuth 2.1 + PKCE + 受控 DCR、资源子集委托与单应用撤销、统一 `AgentTool` SPI、强制 PII 递归脱敏、分页上限守卫、独立限流与审计。

这两套能力有大量与“4S 店车行 ERP”领域完全无关的通用工程底座，但在当前仓库中与 `TenantContext`、`storeId`、MyBatis-Plus、`erp-infra`、Vue/Element Plus 以及硬编码的业务文档清单紧密耦合，导致其他项目（含 Java、Node、Python 后端及 Vue、React、移动端前端）无法直接快速复用。

本蓝图明确需要抽离的**跨项目私有依赖包体系、共享内核边界、SPI 抽象、现有代码解耦清单与分阶段落地路线**。

---

## 2. 约束

- **多技术栈并存**：复用的目标项目包含 Java 21 / Spring Boot 3，也包含 Node / Python 后端以及 Vue / React / 移动端前端；跨语言资产（知识包编译 CLI、Schema 契约、SSE 协议、前端 Headless Core）必须保持语言/框架无关。
- **正式私有依赖包交付**：面向多项目版本化升级，最终在独立 Git 仓库发布私有 Maven Starter 族与 npm 包族，而非靠手工复制源码漂移。
- **能力层级与安全边界**：
  - 应用内助手默认保持 **L0 只读知识与导航为主**，但通过共享 Tool SPI 预留可选 L1 业务查数插件位，且所有工具输出必须经过 PII 脱敏与权限校验。
  - 外部 Agent 网关默认坚持 `fail-closed`、强制 PII 脱敏、分页上限与独立限流。
- **零重型框架与零 ORM 强绑定**：Java 后端继续保持无 Spring AI / LangChain4j 依赖，默认持久层不强绑 MyBatis-Plus（兼容 MySQL 8 / PostgreSQL 与 JPA/JDBC 宿主项目）。
- **不破坏当前仓库稳定性**：本蓝图为 `Draft` 规划文档，不改变当前 `ld-car-dealership-erp` 既有模块与运行行为；后续按阶段演进，并由当前仓库回归验证抽离后的私有包。

---

## 3. 决策

### 3.1 总体分层：3 层 8 包私有矩阵

采用“**跨语言契约与工具 + Java Spring Boot Starter 族 + 跨端 npm 包族**”三层架构，拆出共享内核 `ai-runtime-core` 统一应用内助手与外部 MCP 网关的底层原语，并将 MCP 协议网关与内嵌 OAuth 2.1 Server 解耦为两个可组合包。

```mermaid
flowchart TB
    Specs["ai-kit-specs<br/>(KnowledgeBundle Schema / SSE 协议 / 标准 DDL)"]

    subgraph NPM["npm 私有包（跨技术栈通用）"]
        KB["@org/knowledge-bundle-cli<br/>配置驱动知识包编译器 + 插件式 Extractor"]
        FECore["@org/ai-assistant-core<br/>纯 TS: POST SSE / 会话状态机 / 安全链接分段 / OAuth Helper"]
        FEVue["@org/ai-assistant-vue<br/>Vue 3 抽屉 + 授权管理适配层"]
    end

    subgraph Maven["Maven 私有包（Java 21 / Spring Boot 3）"]
        Core["ai-runtime-core<br/>Principal SPI / AiTool SPI / PII 脱敏 / OpenAI Client / 限流审计 SPI"]
        Assist["ai-assistant-spring-boot-starter<br/>知识包加载 / BM25 / SSE Chat / 会话存储 / 离线降级"]
        Mcp["agent-mcp-spring-boot-starter<br/>MCP Streamable HTTP / Tool 调度 / 分页守卫 / 认证 SPI"]
        OAuth["agent-oauth-spring-boot-starter<br/>可选内嵌 OAuth 2.1 / PKCE / 受控 DCR / 授权撤销"]
    end

    KB -.->|"遵循 Schema"| Specs
    FECore -.->|"遵循 SSE 协议"| Specs
    FEVue --> FECore
    Assist --> Core
    Mcp --> Core
    OAuth --> Core
    OAuth -.->|"实现 AgentTokenAuthenticator SPI"| Mcp
    Assist -.->|"加载产物"| KB
```

> **Node / Python 项目复用路径**：直接引入 `@org/knowledge-bundle-cli`（生成同一份 `knowledge-bundle.json.gz`）和 `@org/ai-assistant-core`（对接同一套 SSE 协议），后端在首个真实异构项目落地时按 `ai-kit-specs` 补齐薄 SDK（`ai-assistant-node` / `ai-assistant-py`），不提前空转。

---

### 3.2 模块 1：共享内核 `ai-runtime-core`（Maven）

承载应用内助手与外部 Agent MCP 网关共用的底层原语，使宿主项目**写一次业务 Tool Bean，两边可按策略复用**。

#### 核心 SPI 与组件

1. **泛化身份与数据范围 SPI（替代 `TenantContext` 与 `allowedStoreIds`）**
   - `PrincipalContext`：`tenantId`（可选，单租户项目默认 `"default"`）、`userId`、`authorities`（角色/权限码统一集合）、`resourceScopes: Map<String, Set<String>>`（如 `store -> [101, 102]`、`project -> ["alpha"]`、`dept -> ["d1"]`，无子集约束时为空）、`actorType`（`HUMAN` / `AGENT`）。
   - `PrincipalResolver`：宿主项目只需实现一个轻量 Bean，将自身的登录上下文桥接为 `PrincipalContext`。
2. **统一 Tool SPI**
   - 抽离自 `backend/erp-agent/src/main/java/com/ld/cardealer/agent/tool/AgentTool.java` 与 `AgentToolRegistry.java`。
   - 定义 `AiTool`：`name()`、`title()`、`description()`、`riskLevel()`（`L0_DOC` / `L1_READ` / `L2_WRITE`）、`channels()`（`ASSISTANT` / `MCP` 或两者皆可）、`inputSchemaJson()`、`requiredAuthorities()`、`isVisibleTo(PrincipalContext)`、`execute(AiToolContext, Map<String, Object>)`。
3. **可配置递归 PII 脱敏器**
   - 抽离自 `backend/erp-agent/src/main/java/com/ld/cardealer/agent/tool/AgentPiiSanitizer.java`。
   - 剥离硬编码的 `PiiMasking` 与 `com.ld.cardealer.` 包名前缀判断；改为可注册的字段名集合与正则脱敏规则（内置中国大陆手机号/身份证号，支持扩展邮箱、银行卡、自定义掩码），支持递归清洗 `String` / `Map` / `Iterable` / `Array` / `JsonNode` / `Record` / 通用 DTO。
4. **零框架 OpenAI 兼容流式客户端**
   - 抽离自 `backend/erp-assistant/src/main/java/com/ld/cardealer/assistant/llm/OpenAiCompatClient.java`。
   - 保持纯 JDK 21 `HttpClient` + Jackson 实现，支持 `stream: true` SSE 增量解析、`tool_calls` 增量拼装、首字超时与总超时双控制、取消传播与 `usage` 统计；配置独立为 `OpenAiCompatConfig`，不再耦合 `AssistantProperties`。
5. **限流、短期状态与审计 SPI**
   - 定义 `AiRateLimiter`、`EphemeralStateStore`（供 OAuth AuthCode 等短期状态使用）、`AiAuditSink`；Starter 内置内存（单机/测试）与 Spring Data Redis（生产）两套自动装配实现，宿主亦可注入自定义实现。

---

### 3.3 模块 2：配置驱动知识包编译器 `@org/knowledge-bundle-cli`（npm）

抽离自 `scripts/build-knowledge-bundle.mjs`（零依赖 Node ESM）。

- **保留的核心设计**：
  - 确定性构建（稳定排序、连续两次构建产出完全一致的 SHA-256）；
  - 单文件 `knowledge-bundle.json.gz` + `manifest.json`（含压缩前后体积、各分区计数与未压缩 JSON 的 SHA-256）；
  - 构建期门禁非零退出阻断 CI / Docker 发布。
- **解耦改造（从硬编码迁移到 `knowledge.config.mjs`）**：
  - **文档源**：配置 `helpDocs`、`specs`（可配置 frontmatter/状态过滤如 `Approved`）、`glossary` 路径及切块上限（如 `maxChunkChars`）。
  - **路由与拦截规则**：支持直接传入符合 Schema 的静态 JSON/YAML 清单，或按前端/后端技术栈挂载插件式 Extractor（例如 `@org/kb-extractor-vue-router`、`@org/kb-extractor-react-router`）。
  - **清洗与语言门禁**：内置通用技术词剥离（SQL、表名、`/api/*`、代码块策略），并允许项目追加自定义替换词典；“简体中文优先语言门禁”改为可配置策略（`zh-CN-strict` + 项目白名单缩写表 / `off`）。
  - **覆盖门禁**：由配置声明 `requiredDocs`、`requiredModules`、`requiredRoutes`、`requireExplicitRouteAuthorities`，缺失时阻断构建。

---

### 3.4 模块 3：应用内助手 `ai-assistant-spring-boot-starter`（Maven）

抽离自 `backend/erp-assistant/` 全模块（`KnowledgeBundleLoader`、`KnowledgeSearchService`、`AssistantChatService`、`AssistantController`、`AssistantProperties`）。

- **能力与边界**：
  - 启动时从 classpath 或外部目录（支持热覆盖配置）加载 `knowledge-bundle.json.gz` 并校验 `manifest.json` SHA-256，构建内存 BM25 索引；
  - 默认内置 3 个 L0 只读工具（`search_help_docs`、`get_help_section`、`lookup_permitted_routes`），同时自动发现 `AiToolRegistry` 中启用了 `ASSISTANT` 通道的扩展工具（默认只放行 `L0_DOC`，需显式配置允许的 `L1_READ` 工具清单，输出自动过 PII 脱敏）；
  - 保留在线 LLM + 无 Key/异常自动降级离线 BM25 双轨逻辑、6 轮历史窗口、SSE 事件流（`meta` / `delta` / `references` / `routes` / `done` / `error`）、流式与终态双阶段越权路由链接剔除、消息点赞/点踩反馈与按保留天数定时清理。
- **必须剥离的 5 处耦合**：
  1. `AssistantChatService` 中硬编码的 4S 店 System Prompt、隐私提示语、兜底话术 → 抽成 `PromptTemplateProvider` SPI + `ai.assistant.prompt.*` 配置；
  2. `AssistantSessionMapper` / `AssistantMessageMapper`（MyBatis-Plus）与 `IdWorker` → 抽成 `AssistantSessionStore` / `AssistantMessageStore` SPI + 默认 Spring `JdbcClient` 实现（零 ORM 绑定，附 MySQL/PostgreSQL DDL）+ 可配置 ID 生成器；
  3. `KnowledgeSearchService` 中的 `TenantContext.CurrentUser` 与 `hasAllTenantScope()` → 改为 `PrincipalContext` + 可配置的超管权限判断；
  4. `moduleFromPath` 与页面默认推荐问题硬编码 → 下沉到知识包路由元数据或 `SuggestionProvider` SPI；
  5. `ActiveTenantQuery` 清理回调 → 改由 `AssistantSessionStore.purgeExpired(before)` 统一在存储层按时间清理。

---

### 3.5 模块 4 & 5：外部 Agent 双包 `agent-mcp-spring-boot-starter` + `agent-oauth-spring-boot-starter`（Maven）

抽离自 `backend/erp-agent/`，按“协议网关”与“身份授权”拆成两个可组合 Starter：

1. **`agent-mcp-spring-boot-starter`（MCP 协议与执行网关）**
   - 来源：`McpStreamableHttpController`、`AgentToolExecutionService`、`AgentPaginationGuard`、`AgentGatewayExceptionHandler`。
   - 职责：暴露标准 Streamable HTTP `/mcp`（`POST` / `GET` / `DELETE`，基于官方 MCP Java SDK）、工具发现（`tools/list` 按 `PrincipalContext` 动态过滤）、工具调用（`tools/call`）、统一分页守卫（默认 20 / 上限 50）、强制 PII 脱敏、限流与 `AGENT` 审计回调。
   - 剥离耦合：`SERVER_NAME` / `SERVER_VERSION` 改为配置项 `ai.agent.mcp.server-name`；`BizException` 映射改为可插拔 `AgentExceptionTranslator` SPI；鉴权统一依赖 `AgentTokenAuthenticator` SPI。
2. **`agent-oauth-spring-boot-starter`（可选内嵌 OAuth 2.1 授权服务器）**
   - 来源：`OAuthDiscoveryController`、`OAuthAuthorizationController`、`OAuthAuthorizationService`、`OAuthDcrController`、`OAuthDcrService`、`AgentGrantController`、`AgentJwtTokenCodec`、`AgentTokenAuthInterceptor`。
   - 职责：提供 `AgentTokenAuthenticator` 默认实现，开箱即用支持 RFC 8414 / RFC 9728 Metadata 发现、Authorization Code + PKCE (`S256`)、受控 RFC 7591 DCR（含按 IP 限流与 redirect host 白名单）、Refresh Token 哈希存库与轮换、`resourceScopes` 子集委托与单应用随时撤销。
   - 剥离耦合：
     - `ALLOWED_SCOPE = "erp:l1:read"` 改为可配置 scope 白名单；
     - `AgentStoreDirectory` / `TenantBrandingQuery` / `HrIamLookup` 泛化为 `ResourceScopeCatalogProvider`（提供授权页可勾选的资源选项，如门店/项目/工作区）与 `WorkspaceMetaProvider`；
     - `AgtOauthClientMapper` / `AgtOauthGrantMapper` 抽为 `OAuthClientStore` / `OAuthGrantStore` SPI + 默认 Spring `JdbcClient` 实现（附标准 MySQL/PostgreSQL DDL）。
   - **组合灵活性**：自建账号体系的项目同时引入两个 Starter 即可完整上线；已有 Keycloak / Authing / 企微 SSO 的项目可只引入 `agent-mcp-spring-boot-starter`，提供 1 个基于 JWKS 的 `AgentTokenAuthenticator` Bean。

---

### 3.6 模块 6 & 7：前端两层包 `@org/ai-assistant-core` + `@org/ai-assistant-vue`（npm）

抽离自 `frontend-admin/src/api/assistant.ts`、`frontend-admin/src/utils/assistantContent.ts`、`frontend-admin/src/components/HelpAssistantDrawer.vue`、`frontend-admin/src/api/agent.ts`。

- **`@org/ai-assistant-core`（零框架纯 TS）**：
  - `parseSseBlock` / `createSseParser` / `streamAssistantChat`（支持自定义 `baseUrl`、`getHeaders()`、`AbortController`、429 `Retry-After` 结构化错误）；
  - `AssistantSessionController`（无框架会话状态机：会话 CRUD、流式气泡聚合、中止/重试、反馈提交、在线/离线模式状态）；
  - `splitAssistantContent`（纯正则解析 `[标题](/path)` 站内链接，禁止 `v-html` / `dangerouslySetInnerHTML`，防 XSS）；
  - `createAgentOAuthClient`（Consent 上下文、授权决策、已授权应用列表与撤销 API 封装）。
- **`@org/ai-assistant-vue`（Vue 3 适配层）**：
  - 提供 `useAssistant` Composable 与 `<AiHelpDrawer>` 组件，把当前耦合的 `useSessionStore`、`useRouter`、Element Plus 弹窗、反馈选项与文案抽成 Props / Callbacks / Slots / CSS Variables；
  - 后续 React 或移动端项目直接复用 `@org/ai-assistant-core` 编写极薄 UI 壳即可。

---

### 3.7 分阶段落地路线图

| 阶段 | 范围与交付包 | 验收里程碑 |
| --- | --- | --- |
| **Phase 1：跨栈最高复用层** | `ai-kit-specs`、`@org/knowledge-bundle-cli`、`@org/ai-assistant-core` | 用新 CLI 替换 `scripts/build-knowledge-bundle.mjs`、`frontend-admin` 切用 `@org/ai-assistant-core`，`make build-knowledge` 哈希与门禁、前端单测、E2E 全部通过 |
| **Phase 2：Java 共享内核 + 应用内助手** | `ai-runtime-core`、`ai-assistant-spring-boot-starter`、`@org/ai-assistant-vue` | `erp-assistant` 瘦身为薄适配层（仅留 `PrincipalResolver`、Prompt 配置与领域配置），原有后端集成测试与 Playwright `assistant.spec.ts` 全绿；新建最小 Demo Spring Boot 项目验证半天接入 |
| **Phase 3：外部 Agent MCP + OAuth 双包** | `agent-mcp-spring-boot-starter`、`agent-oauth-spring-boot-starter` | `erp-agent` 瘦身为薄适配层（仅保留 8 个车行 `AiTool` 实现 + 门店目录 SPI），现有 9 个 `erp-agent` 测试类全绿；验证独立关闭内嵌 OAuth 改接自定义 `AgentTokenAuthenticator` |
| **Phase 4：异构后端与前端 UI 扩展（按需触发）** | `ai-assistant-node` / `ai-assistant-py`、`@org/ai-assistant-react` | 仅在第一个真实 Node/Python/React 项目接入时按 `ai-kit-specs` 补齐，避免提前空转 |

---

## 4. 备选方案与取舍

| 备选方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 独立 Sidecar 微服务（所有语言通过 HTTP 调统一服务） | 后端只维护一套实现，多语言零重复 | 增加独立部署、鉴权转发与网络故障面；L1 业务查数工具需要跨进程回调宿主业务，开发与延迟成本显著升高 |
| 轻量源码模板拷贝（不发私有包） | 初期零发包运维成本 | 多项目落地后安全修复（如 OAuth/PKCE、越权链接过滤、SSE 边界 bug）无法版本化同步，极易分叉腐化 |
| Java Starter 继续默认绑定 MyBatis-Plus | 抽离改动最小 | 无法复用到 Spring Data JPA / 纯 JDBC / PostgreSQL 生态项目；`ai_*` 与 `agt_*` 仅 4 张简单表，用 `JdbcClient` 默认实现成本很低 |
| 将 MCP 网关与内嵌 OAuth 2.1 合并成单一 Starter | 依赖少一个 | 已有企业统一 IdP（Keycloak / Authing / SSO）的项目被迫引入多余 OAuth 表与端点；拆为两个可组合包兼顾开箱即用与外部 IdP |
| 前端使用 Web Components 统一跨框架 UI | 一行 HTML 标签即可嵌入 Vue/React | 主题定制、弹窗层级（z-index）、移动端交互与宿主路由深度集成受限；Headless Core + 框架薄 UI 层体验更可控 |

---

## 5. 影响

- **对当前仓库（`ld-car-dealership-erp`）**：
  - 本次仅新增规划蓝图文档，不修改现有源码、数据库迁移、知识包产物或构建链路。
  - 待 Phase 1~3 逐步实施并切回引用私有包后，`erp-assistant` 与 `erp-agent` 可大幅瘦身，只保留领域配置、Prompt、门店目录适配器与 8 个车行业务 `AiTool`。
- **对未来跨项目复用**：
  - 需要建设私有包发布通道（私有 Maven 仓库如 GitHub Packages / Nexus，私有 npm Registry）与独立 Monorepo 维护契约和版本。
  - 所有采用该体系的新项目将统一获得确定性知识包门禁、零向量库离线降级、安全链接过滤、递归 PII 脱敏与标准 MCP/OAuth 2.1 能力。

---

## 6. 验证方式

未来每阶段抽离落地时，必须同时满足以下验收标准：

1. **契约与确定性验证**：`@org/knowledge-bundle-cli` 连续两次构建产出 `manifest.json` 与 `knowledge-bundle.json.gz` 的 SHA-256 完全一致；门禁违规时非零退出。
2. **当前仓库零回归验证**：以 `ld-car-dealership-erp` 作为首个回归宿主，替换对应模块后 `make verify`（含 `build-knowledge`、后端全部测试、前端单测与构建）与 Playwright `assistant.spec.ts` 全量通过。
3. **跨栈/异构最小接入验证**：
   - 无 MyBatis-Plus、单租户（无 `tenantId`、无门店概念）的 Spring Boot 示例项目，仅引入 Starter + 实现 1 个 `PrincipalResolver` Bean，跑通离线/在线问答与 MCP 工具调用；
   - 关闭 `agent-oauth-spring-boot-starter` 并提供自定义 `AgentTokenAuthenticator` 时，`/mcp` 仍可独立工作；
   - 在非 Vue（纯 TS 或 React）测试环境中验证 `@org/ai-assistant-core` 的 POST SSE 流解析、429 重试提示与 XSS 链接安全分段。
