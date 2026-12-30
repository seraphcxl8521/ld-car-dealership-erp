# Design

> 职责：记录项目级视觉、交互和内容设计规范。
> 当前状态：Demo 管理端已完成 Apple 风格设计 token、全部页面 token 化、暗色模式、响应式断点与 ADR-013 统一列表页布局（基线日期：2026-12-17，最近更新：2026-12-26）；axe-core WCAG 2.2 AA 自动化审计已通过（0 violations），仅屏幕阅读器与 axe incomplete 项人工复核待后续。

## 当前状态

当前 `frontend-admin` 使用 Vue 3 + Element Plus 实现 Demo 页面（登录、工作台、采购入库、整车库存、销售订单、订单详情、出纳复核、交车、售后工单/详情/配件库存、CRM、数据分析、HR、技术支持授权与平台运营端），并在租户后台顶栏提供“AI助手”按钮与右侧帮助助手抽屉。设计语言对齐 Apple Human Interface Guidelines 的原则（Clarity / Deference / Depth）；保留 Element Plus，仅通过 `src/styles/tokens.css` 与 `src/styles/overrides.css` 覆盖 token 与组件皮肤，不改业务逻辑与 DOM 语义。全部业务页面已改用 token，不再保留页面级硬编码色值。

### 设计 token（`frontend-admin/src/styles/tokens.css`）

| 类别 | Token 与取值 |
| --- | --- |
| 字体 | `--font-sans`: `-apple-system, BlinkMacSystemFont, "SF Pro Text", "Helvetica Neue", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif`；`--font-mono`: `ui-monospace, "SF Mono", SFMono-Regular, Menlo, monospace`；不引入 web font / 外链 |
| 字号 / 行高 | `12 / 13 / 15 / 17 / 22 / 28 / 34px`（正文 15px）；行高 1.2 / 1.47 / 1.6；字重 400 / 500 / 600 |
| 间距 | 4px 网格：4 / 8 / 12 / 16 / 24 / 32 / 48 |
| Surface | Light：页面 `#f5f5f7`、卡片 `#ffffff`、次级填充 `#f2f2f7`、侧栏 `rgba(255,255,255,.72)` + blur、顶栏 `rgba(255,255,255,.78)` + blur；Dark：页面 `#111113`、卡片 `#1c1c1e`、次级填充 `#2c2c2e`、侧栏/顶栏 `rgba(28,28,30,.72/.78)` + blur |
| 文本 | Light：主 `#1d1d1f`、次 `#515154`、三级 `#6e6e73`、占位 `#747479`、主色上的文字 `#ffffff`；Dark：主 `#f5f5f7`、次 `#b8b8bf`、三级 `#a1a1a6`、占位 `#98989f`、主色上的文字 `#0b0b0d` |
| 分隔线 | Light：`rgba(60,60,67,.12)`、强 `rgba(60,60,67,.22)`；Dark：`rgba(255,255,255,.14)`、强 `rgba(255,255,255,.24)` |
| 强调色 | 默认 Light `#0071e3`、Dark `#0a84ff`；租户主题色覆盖 `--el-color-primary`，浅色下确保白字对比度 ≥ 4.5:1，暗色下自动提亮并确保在深色卡片/按钮文字上均 ≥ 4.5:1 |
| 状态色 | Light：success `#1f7a3a`、warning `#b25000`、danger `#c7001b`、info `#6e6e73`；Dark：success `#4cd964`、warning `#ffb340`、danger `#ff6961`、info `#b8b8bf`；均按 WCAG AA 4.5:1 选取 |
| 圆角 | 小控件 8px、中 10px、卡片 14px、大容器 18px、胶囊 999px |
| 阴影 | 卡片 `0 1px 2px rgba(0,0,0,.04), 0 1px 1px rgba(0,0,0,.02)`；浮层 `0 8px 24px rgba(0,0,0,.08)` |
| 动效 | 快 180ms / 基础 240ms，`cubic-bezier(0.25,0.1,0.25,1)`；`prefers-reduced-motion: reduce` 时禁用过渡 |
| 焦点 | Light `--focus-ring: 0 0 0 3px rgba(0,113,227,.35)`；Dark `rgba(10,132,255,.45)`；按钮、输入框、菜单项键盘焦点可见 |
| 布局 | 侧栏 220px、顶栏 52px、内容 padding 24px；控件高度：按钮 34px（小 28px）、输入 36px、登录主按钮 40px；平板断点 1024px、手机断点 720px |

### 页面覆盖（2026-12-19）

- `AdminLayout.vue`：浅色半透明侧栏（blur + hairline）+ 透明背景菜单；顶部常驻“工作台”“审批中心”，其余入口按 7 个可折叠业务域（客户运营（CRM）、整车业务、售后与配件、财务管理、经营与分析、人力与绩效、系统管理）组织，0 个可见子项的空组自动隐藏；选中项主色浅填充 + 圆角；`.el-sub-menu__title` 与菜单项保持 hover、圆角、高度及 `:focus-visible` 焦点环；薄半透明顶栏；保留 `.brand-name` / `.brand-logo` / `.tenant` 与全部文案；侧栏业务域分组默认全部展开，菜单超出视口高度时在侧栏内独立纵向滚动；顶栏右侧挂载“AI助手”按钮（图标 + 文字）与右侧抽屉（`HelpAssistantDrawer.vue`）、明暗切换按钮与账号下拉菜单（修改密码、已授权 Agent 应用、退出登录）；平台布局右上角为账号下拉（修改密码、退出登录）。
- `LoginView.vue`：浅色页面底 + 轻光晕背景；白卡 18px 圆角、浮层阴影；标题 28px/600、正文 15px。
- `DashboardView.vue`：标题 28px/600；4 张指标卡 34px/600 等宽数字；流程卡与最近订单表共享全局样式。
- 单据列表页统一采用 `.document-page` 自适应高度布局（页面占满可视区域、筛选栏固定、表格区域 `flex:1` 内部滚动、分页栏固定在底部）；表格底部左侧显示「共 ? 条」计数（点击查询总数），右侧为上一页 / 第 X 页 / 下一页 / 每页条数 / 跳页分页器；表格使用 `show-summary` 合计行，第一列显示「合计」，仅汇总当前页配置的金额列与数量列。
- `WorkOrderDetailView.vue`：高密度业务页，卡片、描述表、按钮栈、应收面板统一外观。
- 其余业务页（车辆、采购、销售列表/详情、交车、出纳、售后工单列表/详情、配件库存/调拨/盘点/采购、应付/发票、CRM 线索/关怀/预约/ROI、审批中心与平台运营页）已全部改用 token；`rg` 检查业务视图、布局与组件中无硬编码色值。

### 列表页布局规范（ADR-013，2026-12-25）

- 统一首屏结构：**标题与右上角主操作按钮（新建）→ 通用查询栏（`DocumentFilterBar.vue`）→ 数据表格（`show-summary` 合计行，仅当前页）→ 底部计数（`DocumentCountHint.vue`，「共 ? 条」点击查总数）与分页器（`DocumentPager.vue`）**；表格上方不再展示单数/金额汇总条；列表页使用 `.document-page` 自适应高度布局，筛选区固定、表格区域内部滚动、分页栏固定在底部。
- 新建/编辑等大表单不再堆在列表正上方，统一收进右上角「新建」按钮触发的 `el-drawer` 或 `el-dialog`，首屏优先展示查询列表。
- 查询栏包含关键词、状态、单据专属维度、时间维度与日期范围（快捷预设：今日 / 近 7 天 / 本月 / 上月）、查询、重置与导出 CSV；筛选条件、页码与每页条数同步到路由 URL Query，刷新或从详情页返回时自动恢复。
- 列表页金额与数量按人民币元与等宽数字展示；导出入口沿用同一查询栏，超限（默认单次 10,000 条）、空结果与无权限提示由服务端返回并在界面上以可读弹窗/提示呈现，前端不做数据范围或脱敏决策。

### 暗色模式（2026-12-19）

- 通过 `document.documentElement.dataset.theme = 'light' | 'dark'` 切换；用户选择持久化到 `localStorage['ld-erp-theme']`，首次访问默认 Light。
- 登录页、平台登录页、租户布局与平台布局页头均提供切换按钮（`Sunny` / `Moon` 图标 + “浅色” / “暗色”文字）；切换后保留当前租户主题色并重新生成明暗两套 Element Plus 变量。
- 暗色使用 `color-scheme: dark`，页面、卡片、侧栏、顶栏、输入框、下拉弹层、表格、标签、提示框与按钮文字均使用主题 token；平台端无租户主题时使用默认深色主色变量。

### 响应式断点（2026-12-19）

- 桌面优先；`1024px` 以下通过 `matchMedia('(max-width: 1024px)')` 将侧栏 `el-menu` 切换为 `horizontal` 模式（`:ellipsis="false"`），转为顶部横向可滚动导航，业务域子菜单弹层在明暗主题下均使用主题 token 保持可读，内容区改为单列；`720px` 以下表单项占满行、按钮/表单控件自适应宽度、详情页描述表可横向滚动。
- 工作台指标卡在手机端为 2 列；流程步骤保留横向并收紧字号；移动端页面级无横向溢出。

### 租户级品牌（已实现）

- 登录后按当前租户应用 **集团名称、集团标志 URL、主题主色**（`plt_tenant.tenant_name / logo_url / theme_color`，通过 `/api/auth/me` 下发的 `SessionUser` 返回）。登录页保持中立，不展示租户品牌；品牌编辑界面暂未实现，Demo 通过种子数据区分租户。
- 主题主色要求 `#RRGGBB`；前端以其生成 Element Plus 的 `--el-color-primary` 及 `light-3/5/7/8/9`、`dark-2` 衍生变量并写在 `document.documentElement`。
- 主题色经 `ensureAccessibleOnWhite`（浅色）与 `ensureAccessibleOnDark`（暗色）保护：浅色对比度不足 4.5:1 时向黑色混合调深；暗色对比度不足时向白色混合提亮；默认浅色 `#0071e3`、默认暗色 `#0a84ff`。
- 兜底：主题色缺失或非法时使用默认色 `#0071e3`；logo 缺失时只显示集团名称文字；集团名称缺失时回退 `LD Car Dealer`；退出登录时清理主题变量并恢复默认 `document.title`。

### 后续（未做）

- 自研组件库。
- 无障碍：已通过自动化文本对比度检查（39 个页面/主题组合）、键盘焦点走查与 axe-core WCAG 2.2 AA 自动化审计（真实 Chrome 覆盖登录、租户列表页、销售/售后详情页、移动端与平台页，过渡结束后 0 violations）；仅屏幕阅读器人工走查与 axe incomplete 项（`color-contrast` 复杂背景、`th-has-data-cells`）人工复核待办。

## 需要先确定的设计基线

1. **主要任务与页面范围：** 来自产品规格，不在本文重复定义需求。
2. **视觉语言：** 品牌基调、颜色、字体、字号、间距、圆角、阴影和动效。
3. **组件与状态：** 组件清单，以及 default、hover、focus、disabled、loading、empty、error、success 等状态。
4. **交互规则：** 表单校验、错误恢复、危险操作确认、导航和反馈方式。
5. **内容表达：** 标签、提示、报错、空状态和确认文案的写法。
6. **数据展示：** 日期、时间、时区、金额、数量、单位和长文本的显示规则（适用时）。
7. **响应式与设备：** 支持的最小视口、目标浏览器和关键断点。
8. **无障碍：** 目标标准、键盘操作、焦点顺序、对比度、语义标签和屏幕阅读器要求。

### 金额显示与输入约定

- 数据库和 API 统一以“分”存储与传输（字段名 `*Cents` / `*_cents`），用户界面统一以“元”展示和录入。
- 金额输入框使用 `MoneyInput`，标签不重复写“（元）”，输入框右侧显示单位“元”；最多两位小数，禁止负数。
- 金额展示使用 `MoneyText` / `formatCents`，按人民币格式显示两位小数；下钻明细和导出中的金额列同样以“元”呈现。

## 与其他文档的关系

- 外部设计系统或通用参考放在 `docs/references/design-system-reference-llms.txt`。
- 本文记录本项目实际采用的规则和取舍；与通用参考冲突时，以本文为准并写明原因。
- 前端如何实现这些规则记录在 [FRONTEND.md](FRONTEND.md)。
- 具体产品流程和业务规则以 `docs/product-specs/` 为准。

## 设计变更规则

- 新增或调整核心组件、颜色/字体 token、导航模式或无障碍要求时，更新本文。
- 影响架构或跨模块边界的重大设计取舍，登记到 `docs/design-docs/`。
- 交付前检查加载、空、错误、无权限和危险操作状态，并在 [QUALITY_SCORE.md](QUALITY_SCORE.md) 记录已验证范围。
