# Frontend

> 职责：记录前端技术选型、目录边界、实现约定和验证方式。
> 当前状态：技术栈与工程边界已定稿（基线日期：2026-12-17，最近更新：2026-12-30）；`frontend-admin` Demo 已包含租户端与平台运营端页面、明暗主题与响应式断点、ADR-012/013 单据查询底座（统一查询栏、分页器、当前页合计行与受控 CSV 导出）、ERP 帮助助手抽屉（SSE 流式、站内跳转与点踩反馈），以及 ADR-018 落地的 `axios` 双实例 HTTP 层（SSE 保留原生 `fetch`）；`frontend-mobile` 为暂缓/规划中（当前仅保留边界说明，未启动移动端开发）。

## 技术栈与终端划分

本项目在 Monorepo 下维护两个独立前端工程，共享后端同一套 REST API 契约：

| 工程目录 | 目标终端与用户 | 技术栈 |
| --- | --- | --- |
| `frontend-admin/` | PC Web（租户 ERP 后台 + 轻量 SaaS 平台运营端） | Vue 3 + TypeScript + Vite + Pinia + Vue Router + Element Plus + axios |
| `frontend-mobile/` | 移动端 H5 / 小程序（库管扫码、售后接车环检拍照、销售移动跟进）；暂缓/规划中，当前仅保留边界说明，未启动开发 | Vue 3 + TypeScript + Vite + Pinia + Vant（H5）或 uni-app（同时覆盖 H5 与微信小程序，初始化脚手架时二选一并锁定） |

- **包管理器与锁文件**：推荐 `pnpm`（锁定 `pnpm-lock.yaml`），Node.js 使用 LTS 版本（20+）。
- **构建与类型检查命令（当前 Demo）**：`pnpm run typecheck`、`pnpm test`、`pnpm run build`、`pnpm dev`；E2E 使用 `e2e/` 下的 `pnpm exec playwright test`。
- **Phase 2 新增页面（2026-12-19）**：`/vehicle/transfers`、`/finance/periods`、`/finance/refunds`、`/finance/reconciliation`、`/iam/users`、`/master/catalog`、`/master/customers`，均由 `AdminLayout.vue` 按角色控制菜单可见性，样式只使用 `tokens.css` 变量。
- **前端单元测试（2026-12-30 更新）**：`frontend-admin` 已配置 `vitest`（`vite.config.ts` 的 `test.environment = 'jsdom'`），`pnpm test` 运行 `src/**/*.spec.ts`；2026-12-30 实测 13 个测试文件 / 57 个用例通过，覆盖侧栏菜单结构、角色过滤与空组隐藏、主题工具、权限与 CRM 辅助函数、金额换算、axios API 客户端与受控 CSV 下载（`api/client.spec.ts` / `api/client.download.spec.ts`）、单据查询组合式函数（`composables/useDocumentQuery.spec.ts`）、帮助助手内容与 SSE 客户端。
- **样式入口与设计 token**：`src/main.ts` 按 `element-plus/dist/index.css` → `src/styles/tokens.css` → `src/styles/overrides.css` 顺序引入；组件样式只通过全局覆盖与 scoped 样式使用 token，禁止新增硬编码色值；业务视图、布局与组件中已无硬编码色值。

## 目录与模块边界

```text
frontend-admin/src/
├── api/            # 按后端模块对齐的 REST API 客户端与请求封装（含统一拦截器与 downloadCsv 受控导出下载）
├── components/     # 跨业务通用组件（DocumentFilterBar、DocumentPager、DocumentCountHint、HelpAssistantDrawer、MoneyInput、MoneyText、StatusTag、ThemeToggle、AnalyticsChart）
├── composables/    # 单据查询状态与 URL Query 同步（useDocumentQuery.ts）
├── directives/     # 通用指令（focusableScroll.ts，横向滚动区域键盘聚焦）
├── stores/         # Pinia 状态（会话、当前租户/门店上下文、权限菜单、平台会话）
├── router/         # 路由表、动态权限路由与租户/平台视角守卫
├── layouts/        # 租户 ERP 布局、平台运营布局
├── styles/         # 设计 token（tokens.css）与全局覆盖（overrides.css）
├── views/          # 按业务域分目录（iam / master / vehicle / sales / aftersales / finance / approval / crm / analytics / hr / system / platform）及 DashboardView.vue
└── utils/          # 格式化（金额/主题/菜单/权限/CRM/帮助助手内容）与通用工具
```

- **依赖方向**：`views` → `components` / `stores` / `api` → `utils`；禁止 `api` 层反向依赖 `views` 或 UI 组件。
- **双端契约对齐**：前后端接口类型以 `erp-bootstrap` 暴露的 OpenAPI 文档为准，避免前后端手工维护不一致的枚举和状态码。

## 数据、认证与状态约定

- **多端认证与租户/门店上下文**：
  - 支持账号密码登录及**企业微信 / 钉钉扫码登录**（移动端支持免登/授权跳转）。
  - 请求头统一携带 `Authorization: Bearer <token>` 与当前操作门店上下文（如 `X-Store-Id`，后端必须校验该用户是否拥有该门店权限）；前端严禁透传 `X-Tenant-Id`。
  - 会话由后端 Sa-Token 有状态 Token + Redis 滑动续期管理（ADR-018）：登录调用 `POST /api/auth/login` 获取 `token` 与 `expiresInSeconds`，不再维护 Refresh Token、401 自动刷新队列或 `POST /api/auth/refresh`；登出调用 `POST /api/auth/logout` 由服务端撤销会话。
  - **HTTP 封装边界（ADR-018）**：`api/http.ts` 建立 `tenantHttp` 与 `platformHttp` 双 `AxiosInstance`（`validateStatus: () => true`，响应层解包 `ApiEnvelope` 并抛 `ApiError`）；请求拦截器自动注入 `Authorization` 与 `X-Store-Id` 并移除 `X-Tenant-Id`；401 清除当前通道会话、防抖提示并跳转对应登录页。`api/client.ts` / `api/platformClient.ts` 保留 `api<T>` / `platformApi<T>` 签名，`downloadCsv` 基于 axios `responseType: 'blob'` 实现。`api/assistant.ts` / `api/agent.ts` 通过 `getHeaders: getTenantAuthHeaders` 桥接 `@cxl-ai/ai-assistant-core`，助手 SSE 流式响应与 Agent OAuth 客户端继续使用原生 `fetch`（`ReadableStream`），不经过 axios。
- **权限边界**：前端基于后端下发的权限码控制路由和按钮显隐；这仅用于界面展示，最终权限与数据范围拦截一律在服务端执行，见 [SECURITY.md](SECURITY.md)。
- **租户品牌与主题**：`SessionUser` 携带 `tenantName`、`tenantLogoUrl`、`tenantThemeColor`；`stores/session.ts` 在 `loadMe` / `switchStore` 后调用 `utils/theme.ts` 应用主题与标题，`logout` 时清理。`AdminLayout.vue` 的侧栏品牌区显示 logo 与集团名称，页头显示集团名称。
- **账号菜单与修改密码**：`AdminLayout.vue` 顶栏右侧账号下拉菜单展示当前用户名，提供「修改密码」「已授权 Agent 应用」（跳转 `/settings/agent-grants`，原侧栏顶部入口已移入此菜单）与「退出登录」；`PlatformLayout.vue` 平台账号下拉提供「修改密码」与「退出登录」；`components/ChangePasswordModal.vue` 对接 `POST /api/auth/change-password`（租户）与 `POST /api/platform/auth/change-password`（平台），新密码要求 8~64 位且同时包含字母和数字，改密成功后撤销该账号全部会话并跳回对应登录页。
- **租户侧栏导航**：菜单结构与角色过滤集中在 `utils/menu.ts`（`buildMenuConfig` / `visibleMenu` / `resolveActiveMenuPath`）；顶部常驻“工作台”“审批中心”，其余入口按 7 个可折叠业务域分组：客户运营（CRM）、整车业务、售后与配件、财务管理、经营与分析、人力与绩效、系统管理。当前角色下没有可见子项的业务域自动隐藏，详情页与经营分析 `tab` 查询参数映射回对应菜单高亮。
- **主题色对比度保护**：`utils/theme.ts` 的 `ensureAccessibleOnWhite` / `ensureAccessibleOnDark` 会计算 WCAG 对比度，浅色不足 4.5:1 时向黑色混合调深，暗色不足时向白色混合提亮后再生成 Element Plus 衍生变量；默认浅色 `#0071e3`、默认暗色 `#0a84ff`。
- **明暗主题**：`initThemeMode()` 在 `main.ts` 启动时读取 `localStorage['ld-erp-theme']` 并设置 `data-theme`；`ThemeToggle.vue` 调用 `toggleThemeMode()` 切换并持久化，切换时重新应用当前租户主题色。`overrides.css` 提供无租户主题时的明暗默认主色衍生变量。
- **侧栏菜单**：桌面端业务域分组通过 `default-openeds` 默认全部展开；布局固定视口高度，侧栏菜单区域（`el-menu`）独立纵向滚动，主内容区（`el-main`）独立滚动，品牌区固定不滚动。
- **响应式**：`AdminLayout.vue` 使用 `window.matchMedia('(max-width: 1024px)')` 监听断点，`<= 1024px` 时 `el-menu` 切换为 `horizontal` 模式并禁用省略号、保持横向滚动，业务域子菜单以主题化弹层展开；主内容单列；`720px` 以下表单项占满行、描述表支持横向滚动、指标卡 2 列；移动端页面级无横向溢出。
- **平台运营端**：独立路由前缀 `/platform/*` 与 `PlatformLayout.vue`（侧栏：租户管理、套餐管理、技术支持授权），独立会话 `stores/platformSession.ts`（`platform-token`）与 `api/platformClient.ts`；页面含平台登录、租户列表/开通、租户详情、套餐、平台授权列表与“只读进入”；租户端 `/support-grants` 由 `GROUP_ADMIN` 管理本租户授权与 `IMPERSONATED` 审计。租户 ID 在前端按字符串传递（19 位雪花 ID 不可经 JS Number）。
- **ERP 帮助助手（租户端）**：`components/HelpAssistantDrawer.vue` 由 `AdminLayout.vue` 顶栏“AI助手”按钮（`ChatDotRound` 图标 + 文字）控制打开右侧抽屉，抽屉头部提供新建/历史/关闭操作；`api/assistant.ts` 封装 `/api/assistant/*` 的 SSE 流式问答、会话列表/新建/删除与反馈提交；仅展示当前用户有权限打开的站内路由卡片，支持离线检索提示与“重试 AI 回答”。平台运营端与移动端不挂载该抽屉。
- **表单与并发提交**：单据创建、锁车、领料、退款、审批按钮必须带防重提交（loading 禁用 + 幂等请求键），金额字段使用精确字符串/分位格式化展示，严禁前端浮点数直接累加做最终结算依据。
- **金额输入与存储**：所有金额输入框统一使用 `components/MoneyInput.vue`，界面按“元”显示并允许最多两位小数；组件的 `modelValue`、`min`、`max`、`step` 均以“分”为单位传入，内部通过 `utils/money.ts` 的 `yuanToCents` / `centsToYuanInput` 在元与整数分之间换算；接口与数据库仍只传递和保存整数分，禁止把元值直接提交给后端。
- **单据查询与受控导出（ADR-012 / ADR-013）**：`composables/useDocumentQuery.ts` 统一管理 `page`/`size`/`keyword`/`status`/`timeField`/`startDate`/`endDate` 与业务自定义筛选，并与路由 URL Query 双向同步（`DOCUMENT_PAGE_SIZES = [10, 20, 50, 100]`）；`components/DocumentFilterBar.vue` 提供关键词、状态、时间维度、日期范围（今日 / 昨日 / 近 7 天 / 近 30 天 / 本月 / 上月快捷预设）、查询、重置与导出按钮；表格上方不展示单数/金额汇总条；`components/DocumentPager.vue` 提供服务端分页（上一页 / 第 X 页 / 下一页 / 每页条数 / 跳页），`components/DocumentCountHint.vue` 显示「共 ? 条」并在点击后复用列表接口传 `withTotal=true` 查询总数；列表请求默认传 `withTotal=false` 跳过 count，下一页可用性按当前页条数是否达到每页条数判断；表格统一使用 `show-summary` + `utils/tableSummary.ts` 的 `createSummaryMethod` 汇总当前页金额列与数量列（第一列显示「合计」）；列表页统一使用 `.document-page` 自适应高度布局（页面占满视口、筛选栏固定、表格内部滚动、分页固定在底部）。当前 18 个列表视图接入上述查询底座，新建单据表单统一收进右上角 `el-drawer`/`el-dialog`，首屏聚焦查询列表。
- **受控 CSV 导出**：`api/http.ts` 的 `downloadCsv`（经 `api/client.ts` 导出）通过 `tenantHttp` 携带认证头请求 `/export` 接口，按 `Content-Disposition` 解析文件名并触发浏览器下载；空结果、超过单次导出上限（默认 10,000 条）等业务错误由前端解析为可读提示，不在前端做数据裁剪或权限判断。

## OSS 直传与移动端专项约定

- **移动端范围（暂缓/规划中）**：`frontend-mobile/` 当前仅保留边界说明，未启动脚手架与页面开发；以下扫码、拍照、OCR 约定为后续规划，Demo 中由 PC 页面模拟。
- **文件直传（环检拍照/证件/合同）**：前端封装统一上传组件——先请求后端获取 OSS 预签名 PUT URL（或 STS 临时凭证），再直接上传至阿里云 OSS / 本地 MinIO，成功后仅将 `object_key` 提交业务接口；**禁止将大图直传后端 Spring Boot 接口**。
- **敏感图片预览**：通过后端接口换取短时效签名 URL，不缓存永久链接。
- **移动端降级**：行驶证/VIN OCR 识别超时或识别不准时，必须允许服务顾问/库管直接手动编辑修正，不阻塞接车或入库流程。

## 环境变量约定

- 仅通过 `VITE_*` 前缀暴露非敏感运行配置（如 `VITE_API_BASE_URL`、`VITE_APP_TITLE`、`VITE_WECOM_CORP_ID` 等公开标识）。
- 任何第三方 AppSecret、OSS AccessKeySecret、支付私钥严禁出现在前端代码或环境变量中。

## 验证

- 前端脚手架建立后，至少覆盖：TypeScript 类型检查、ESLint、生产构建、核心状态机与金额格式化单元测试，以及关键主流程（登录/切门店/建单/审批）端到端测试。
- 实际验证结果记录到 [QUALITY_SCORE.md](QUALITY_SCORE.md)。

## 维护规则

- 视觉 token、交互与无障碍基线见 [DESIGN.md](DESIGN.md)。
- 不在前端复制与服务端冲突的业务状态机或权限规则；发现差异先同步对应规格与架构文档。
