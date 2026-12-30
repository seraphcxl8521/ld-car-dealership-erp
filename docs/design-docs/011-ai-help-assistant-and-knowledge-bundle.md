# ADR-011: ERP 帮助助手（`erp-assistant`）与构建期帮助知识包架构

- 状态：Accepted
- 决策日期：2026-12-24
- 关联文档：[ARCHITECTURE.md](../../ARCHITECTURE.md)、[GLOSSARY.md](../../GLOSSARY.md)、[ERP 帮助助手产品规格](../product-specs/ai-help-assistant.md)、[ADR-001 模块化单体与多租户](001-modular-monolith-and-multi-tenancy.md)、[ADR-003 数据库核心模型](003-core-database-model.md)、[ADR-006 双 ECS 容器化生产拓扑](006-ecs-oss-docker-production-topology.md)、[ADR-007 领域本体与 Agent 语义层](007-domain-ontology-and-agent-readiness.md)、[ADR-010 持久层与 SQL 边界](010-persistence-and-sql-boundaries.md)、[ADR-016 接入通用 AI 基础库 `cxl-ai-copilot-kit`](016-cxl-ai-copilot-kit-integration.md)、[SECURITY.md](../SECURITY.md)、[FRONTEND.md](../FRONTEND.md)

---

## 1. 背景与问题

`ld-car-dealership-erp` 覆盖多门店新车经销、整车采购/调拨/盘点、售后维保工单与配件 FIFO、CRM 获客与关怀、业务财务对账与关账、HR 考勤绩效与数据分析等 14 个既有后端模块与多套角色权限。4S 店一线岗位（销售顾问、库管、服务顾问、门店财务、店长等）初次上手或在遇到交车守卫拦截、特批流转、关账锁定等复杂规则时，迫切需要一个**内置在 ERP 内的问答式帮助助手**来快速了解“怎么用、入口在哪、为什么被拦截、口径是什么”。

围绕该能力的架构设计面临四个核心问题：
1. **与 ADR-007 Operational Agent 的能力边界**：一期目标只是帮助用户理解 ERP 怎么用，若过早耦合业务数据库查询或写动作，会引入权限裁剪、PII 脱敏、防误操作等重型链路。
2. **是否让 Agent 运行时直接读取源代码**：源代码是最贴合当前实现的真相源，但将 Java/Vue 源码打包进生产镜像并在运行时交由 LLM 阅读，会带来源码泄露（Prompt 注入）、Token 成本与延迟暴增、技术实现与业务操作语境错位以及镜像膨胀等严重问题。
3. **基础设施控本与检索效果**：当前生产起步拓扑为双 ECS + MySQL 8.0 + Redis 7.x（[ADR-006](006-ecs-oss-docker-production-topology.md)），一期帮助知识体量仅数十至百余篇文档及路由/规则元数据（几百 KB），直接引入独立向量数据库与 Embedding 管道会显著推高运维成本。
4. **外部 LLM 接入、多租户隔离与故障降级**：需要外接 OpenAI 兼容 API（如 DeepSeek / Qwen / OpenAI / OneAPI / 本地 vLLM），同时在无 Key（本地 Demo / E2E 测试）或外部 API 超时故障时仍保持可用，且严禁向外部模型发送业务单据或客户 PII。

---

## 2. 约束

- **L0 只读知识边界**：一期 **ERP 帮助助手 (HelpAssistant)** 仅覆盖 L0 使用引导与业务规则问答，**严禁查询业务表实时数据、严禁调用任何业务写 Action、严禁向外部 LLM 发送客户 PII 或业务单据内容**。
- **模块化单体与依赖守卫**：遵循 [ARCHITECTURE.md](../../ARCHITECTURE.md) 与 `ModuleBoundaryArchitectureTest`，新增模块不得依赖业务域写模块，任何业务模块亦不得反向依赖本模块。
- **表结构与数据隔离规范（ADR-003 / SECURITY.md）**：新增 `ai_*` 表必须满足 7 条强约束（Snowflake/TSID `BIGINT` 主键、无物理外键、`tenant_id`、非空 `created_at`/`updated_at`、可空 `extra_json`、完整中文表/列注释），并在 `DataTableRegistry` 登记分类；对话历史按 `(tenant_id, user_id)` 严格本人隔离。
- **轻运维与零重型依赖**：一期不引入独立向量数据库，不引入重型 AI 编排框架（如 Spring AI / LangChain4j），复用现有 MySQL 8.0 + Redis 7.x。
- **出站数据与密钥安全**：LLM API Key 仅配置在服务端环境变量/配置文件中，严禁落库明文或下发前端；仅在部署级统一配置，一期不开放租户自定义外部 Base URL，杜绝 SSRF 风险。

---

## 3. 决策

### 3.1 新增第 15 个后端模块 `erp-assistant`

在 `backend/` 下新增独立 Maven 模块 `erp-assistant`（与 `erp-analytics` 同级），由 `erp-bootstrap` 统一装配：

```mermaid
flowchart TD
    Web["frontend-admin<br/>(右侧抽屉 + SSE + PageContext)"] -->|"HTTPS /api/assistant/*"| Boot["erp-bootstrap"]
    Boot --> Assistant["erp-assistant (L0 帮助助手)"]
    Assistant --> Infra["erp-infra (Auth/租户/Redis限流/审计)"]
    Infra --> Common["erp-common"]
    Assistant -->|"加载只读产物"| Bundle["classpath:knowledge-bundle/<br/>(构建期编译，支持外部目录覆盖)"]
    Assistant -->|"读写本人会话与反馈"| AiTables[("ai_assistant_session<br/>ai_assistant_message")]
    Assistant -. "可选：HTTPS SSE + Tools" .-> LLM["OpenAI 兼容 API<br/>(/v1/chat/completions)"]
```

- **依赖规则**：`erp-assistant` 仅依赖 `erp-common` 与 `erp-infra`，不依赖任何业务模块（`erp-sales`、`erp-vehicle`、`erp-finance` 等），在 `ModuleBoundaryArchitectureTest` 中固化守卫。
- **持久层**：新增 2 张 MyBatis-Plus 管理表（`ai_assistant_session`、`ai_assistant_message`），不引入 `JdbcTemplate` 白名单例外；在 `DataTableRegistry` 登记并强制执行 `tenant_id` 与当前登录 `user_id` 本人隔离，任何角色均不可跨用户查阅他人对话明细。

### 3.2 拒绝运行时读源码，采用构建期「帮助知识包（KnowledgeBundle）」

不把业务源代码打包进生产镜像，也不在运行时让 LLM 扫描代码；改为在**构建期**通过确定性脚本（`scripts/build-knowledge-bundle.*`）融合文档与代码静态事实，编译出只读、脱敏的 **帮助知识包 (KnowledgeBundle)**：

| 知识源 | 抽取内容 | 清洗与脱敏规则 | 优先级 |
| --- | --- | --- | --- |
| `docs/help/*.md` | 面向 4S 店一线岗位的操作手册，**必须覆盖租户后台全部业务模块**：销售与交车、特批、整车采购/调拨/盘点、售后工单与配件、财务收付/对账/关账/发票/应付/退款、账号权限与门店切换、客户主档与目录限价、CRM 线索/关怀/预约/渠道 ROI、经营与财务分析、HR 组织/考勤/绩效、审批中心、操作审计与 VIN 追溯、平台运营（租户/套餐/技术支持授权）、帮助助手自身；**每个操作步骤必须写明实际操作涉及的页面、菜单、按钮或表单入口**，且与当前界面一致 | 保留步骤、角色前提与常见排查；正文以简体中文为主 | 最高（首选回答依据） |
| `docs/product-specs/*.md` + `GLOSSARY.md` | 仅收录 `Approved` 产品规格的业务规则、统计口径、术语定义与各模块不支持边界；剔除 `Draft` 占位与“二期规划/尚未实现”内容 | 自动剥离内部表名、SQL、字段名与内部实现细节；正文以简体中文为主 | 次高（规则与不支持项兜底） |
| `frontend-admin/src/` | 静态解析路由路径、页面标题、菜单分组与所需角色/权限码 | 生成结构化路由索引，不携带任何源码正文 | 结构化事实索引 |
| 后端守卫与错误码元数据 | 交车守卫、关账守卫、审批触发类型等关键业务阻断原因清单 | 转换为面向用户的业务原因与解决路径，不含类名/堆栈 | 排错事实索引 |

#### 3.2.1 知识源完整性与发布更新约束（强制）

**范围要求**：知识库必须完整覆盖 ERP 租户后台全部业务模块和全部已批准产品规格，不允许只覆盖少数高频场景。新增业务模块、页面路由、产品规格或关键业务拦截时，必须在同一次改动中补齐对应帮助手册或规则映射，否则不得发布。操作手册中的每个操作步骤必须写明当前界面实际存在的页面、菜单、按钮或表单入口，禁止只写抽象流程或列出界面不存在的按钮；界面改版时同步更新对应手册。

**每次发布强制重建**：

1. `make build-knowledge` 是知识包唯一生成入口；`make verify`、`make demo-up`、`make docker-build`、`deploy/docker/backend.Dockerfile` 均必须在编译前执行该脚本，禁止复用上一次构建的旧产物。
2. 构建脚本内置覆盖门禁，任一不满足即退出失败并阻断发布：
   - 必选帮助手册清单（当前 15 篇）缺一不可；
   - 每个业务模块至少有一篇帮助手册覆盖；
   - 租户后台每条静态路由必须进入知识包路由索引，且不得混入平台端路由或出现重复路径；
   - `Approved` 规格、术语表和拦截规则必须非空；
   - 每条租户路由必须显式声明可见角色，禁止用空角色表示“所有人可见”。
3. 构建脚本内置语言门禁：知识库公开内容（章节标题、正文、术语解释、不支持项、拦截说明）默认使用简体中文；仅保留业务必需的缩写与专有名称（如 PDI、VIN、FIFO、CRM、ERP、SKU、SPU、4S、ROI、HR、CSV、OSS 等），其余英文一律替换或移除，校验不通过即构建失败。
4. 每次发布后核对 `manifest.json` 的 `helpDocCount`、`specDocCount`、`routeCount`、`glossaryCount`、`unsupportedCount`、`guardCount` 与源码事实一致；连续两次构建的 `manifest.json` 与压缩知识包哈希必须一致。

- **打包与发布路径**：
  1. 构建脚本将知识内容合并为单个 gzip 压缩 JSON（`knowledge-bundle.json.gz`，包含切片、路由、术语、不支持项和拦截规则）并输出 `manifest.json` 到 `backend/erp-assistant/src/main/resources/knowledge-bundle/`；产物是构建生成物，加入 `.gitignore`，不提交 Git；
  2. `deploy/docker/backend.Dockerfile` 在构建阶段生成并复制知识包（通过 `Makefile` 统一 `build-knowledge` 目标，确保本地 `demo-up`、`verify`、E2E 与生产镜像行为一致）；
  3. 预留可选外部目录覆盖配置 `erp.ai.knowledge-dir`（默认空，使用 classpath 内置包），支持后续热更新帮助文案而无需重建镜像。

#### 3.2.2 知识存储与体积控制

- 知识包只保留检索和回答需要的字段，不再存储 `keywords` 等运行时重新计算的数据；BM25 索引在应用启动时从正文和章节标题分词生成。
- 知识内容使用单个 gzip 压缩 JSON 文件随应用打包，减少文件数量和体积；`manifest.json` 记录压缩前后大小、计数和未压缩 JSON 的 SHA-256，加载时校验。
- 当前规模（15 篇手册、10 篇 Approved 规格、232 条切片）压缩后约 69 KB；后续若知识量增长到数万切片或需要多租户知识隔离，再评估 SQLite 或数据库存储，不提前引入额外基础设施。
- 切片正文和助手回答均保留换行与步骤编号；回答提到当前用户有权限的页面名称时，渲染为可点击的站内链接，入口仅来自服务端授权路由。站内链接和路由卡片使用同一份服务端授权路由，未授权路径在流式输出和最终回答中都会被移除。

### 3.3 零向量库轻量检索 + 受控 Tool-Calling

利用一期知识包体量小、结构化程度高的特点，不引入向量数据库与 Embedding 依赖：
- 启动时加载 `KnowledgeBundle` 到内存只读索引（构建倒排/BM25 关键词索引 + 路由/术语结构化查找表）；
- 向 LLM 暴露 3 个极简只读工具（仅操作内存中的 `KnowledgeBundle`）：
  1. `search_help_docs(query, module?)`：按关键词与模块召回 Top-K 脱敏帮助切片；
  2. `get_help_section(docId, sectionId)`：按需读取完整操作步骤；
  3. `lookup_permitted_routes(keyword)`：仅在当前用户的 `PageContext` 授权路由子集内匹配可点击站内入口。
- 系统提示词强制约束：**有据可依（Grounded-only）**、**纯 4S 店业务语言（禁止输出表名/类名/内部 API 路径）**、**无权操作只讲流程与应联系岗位而不渲染无权链接**、**命中不支持清单时明确说明系统边界**。

### 3.4 极简原生 OpenAI 兼容客户端与配置归属

- **零重型 AI 框架**：在 `erp-assistant` 内基于 JDK 21 `java.net.http.HttpClient`（或 Spring `RestClient`）实现轻量 `OpenAiCompatClient`，直接对接标准 OpenAI 兼容协议 `POST {baseUrl}/v1/chat/completions`（支持 `stream: true` SSE 解析与标准 `tools` Function Calling 多轮循环，支持超时与取消）。
- **部署级统一配置**：通过 `erp.ai.*`（映射环境变量 `ERP_AI_ENABLED`、`ERP_AI_BASE_URL`、`ERP_AI_API_KEY`、`ERP_AI_MODEL`、`ERP_AI_MAX_TOKENS`、`ERP_AI_TIMEOUT_SECONDS`）统一配置，一期不开放租户自助填 Base URL（防 SSRF）。
- **成本与上下文边界**：单次调用仅携带最近 **6 轮（12 条消息）** 历史对话 + 当前 `PageContext` + 检索命中的知识切片；默认 `max_tokens = 1500`、首字超时 15s、总超时 60s；每条回复记录 `model`、`prompt_tokens`、`completion_tokens`、`latency_ms`、`fallback_mode`，历史会话默认保留 90 天并支持用户自行删除。

### 3.5 无 Key / 故障优雅降级与独立限流

- **离线知识检索降级**：当 `ERP_AI_API_KEY` 未配置（如本地 `make demo-up` 或 CI E2E）或外部 LLM 超时/返回 5xx 时，接口自动切换为离线模式，直接基于 `KnowledgeBundle` 关键词检索返回 Top 3 匹配章节摘要与当前用户有权限的站内跳转链接，并标注 `fallback_mode = OFFLINE_SEARCH / LLM_ERROR`，前端仍以统一卡片流畅呈现。
- **防滥用限流**：复用 `erp-infra` 既有 Redis/内存双模式滑动窗口限流器，为 `/api/assistant/chat` 配置独立配额（默认每用户 10 次/分钟、200 次/天，可配置），并限制单条提问长度 ≤ 1000 字。

---

## 4. 备选方案与取舍

| 方案 | 优点 | 放弃原因 |
| --- | --- | --- |
| 将源码打包进生产镜像，运行时让 Agent 查代码回答 | 无需编写抽取脚本，理论覆盖所有实现细节 | Prompt 注入极易泄露源码；代码 Token 庞大且延迟高；技术代码缺少 4S 店操作语境；镜像膨胀 |
| 引入 pgvector / Qdrant + Embedding 模型做 RAG | 语义泛化能力强，适合海量非结构化文档 | 打破现有双 ECS 极简拓扑（ADR-006），新增组件运维与外部 Embedding API 依赖，一期收益远小于复杂度 |
| 引入 Spring AI / LangChain4j 框架 | 抽象多厂商生态与内置 RAG 组件 | 当前 Spring Boot 3.5.16 生态下重型 AI 框架版本迭代快、依赖传递重，而一期仅需标准 OpenAI 兼容 `/v1/chat/completions` |
| 开放每个租户自带 API Key 与 Base URL（BYOK） | 租户自付 Token 费用 | 一期增加密钥加密管理、域名白名单防 SSRF、多租户计费排错复杂度，待商业化阶段按需扩展 |

---

## 5. 影响与验证方式

- **对现有架构的影响**：
  - `backend/pom.xml` 新增第 15 个模块 `erp-assistant`，`erp-bootstrap` 引入依赖；不修改既有业务模块代码与依赖关系。
  - 新增 2 张 `ai_*` 表（待上线前并入单一 `V1` 基线或按发布阶段走增量迁移），同步登记 `DataTableRegistry` 并重生成 `docs/generated/db-schema.md`。
  - `frontend-admin` 新增租户后台顶栏“AI助手”按钮与右侧抽屉组件、SSE 客户端，不影响 `/platform/*` 平台运营端与 `frontend-mobile`。
  - `deploy/docker/backend.Dockerfile` 与 `Makefile` 新增知识包构建步骤。
- **验证方式**：
  - **架构守卫测试**：`ModuleBoundaryArchitectureTest` 验证 `erp-assistant` 仅依赖 `erp-common` / `erp-infra`，且无任何业务模块依赖 `erp-assistant`；`DataTableRegistry` 启动校验通过。
  - **多租户与本人隔离测试**：验证租户 A 不可读写租户 B 的 `AssistantSession`；同租户内用户 A 不可读取或删除用户 B 的会话记录。
  - **知识包脱敏与构建确定性测试**：验证 `KnowledgeBundle` 构建产物不含内部 SQL/密钥/源码正文，且连续两次构建 `manifest.json` 哈希一致。
  - **知识覆盖与语言门禁**：验证 15 篇必选手册、全部业务模块、全部租户路由均有覆盖，`Draft` 规格和“二期规划”内容不进入知识包，公开内容不出现非必要英文；门禁失败时构建必须非零退出。
  - **权限裁剪与降级测试**：验证销售顾问提问财务关账/特批审批时，不会返回其无权限的路由链接；验证无 API Key 及 Mock LLM 超时时，接口稳定返回离线知识检索降级结果且 E2E 通过。
  - **限流与输入校验测试**：验证超长输入（>1000 字）返回 400、超频提问返回 429 与 `Retry-After`。

---

## 6. 演进关联（ADR-016）

本 ADR 确立的 L0 只读边界、构建期帮助知识包与 `ERP_AI_*` 配置契约保持不变。自 [ADR-016](016-cxl-ai-copilot-kit-integration.md) 起，`erp-assistant` 作为 `cxl-ai-copilot-kit` 的薄适配层运行：知识包编译改用 `@cxl-ai/knowledge-bundle-cli`，助手运行时接入 `ai-assistant-spring-boot-starter` 并由宿主实现 `PrincipalResolver` / `AiRateLimiter` / `IdGenerator` 等 SPI 与既有 MyBatis-Plus Store，前端助手 SDK 接入 `@cxl-ai/ai-assistant-core` 与 `@cxl-ai/ai-assistant-vue`；`/api/assistant/*`、`assistant-tools: []` 与离线降级行为保持兼容。具体取舍见 ADR-016。
