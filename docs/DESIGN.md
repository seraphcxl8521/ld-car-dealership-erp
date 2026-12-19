# Design

> 职责：记录项目级视觉、交互和内容设计规范。
> 当前状态：Demo 管理端已完成首版 Apple 风格设计 token 与 4 个样本页（基线日期：2026-12-17，最近更新：2026-12-19）；暗色模式、响应式与其余页面逐页推广待后续。

## 当前状态

当前 `frontend-admin` 使用 Vue 3 + Element Plus 实现 Demo 页面（登录、工作台、采购入库、整车库存、销售订单、订单详情、出纳复核、售后工单/详情/配件库存）。设计语言对齐 Apple Human Interface Guidelines 的原则（Clarity / Deference / Depth），以 Light、桌面 Web、macOS 风格优先；保留 Element Plus，仅通过 `src/styles/tokens.css` 与 `src/styles/overrides.css` 覆盖 token 与组件皮肤，不改业务逻辑与 DOM 语义。

### 设计 token（`frontend-admin/src/styles/tokens.css`）

| 类别 | Token 与取值 |
| --- | --- |
| 字体 | `--font-sans`: `-apple-system, BlinkMacSystemFont, "SF Pro Text", "Helvetica Neue", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif`；`--font-mono`: `ui-monospace, "SF Mono", SFMono-Regular, Menlo, monospace`；不引入 web font / 外链 |
| 字号 / 行高 | `12 / 13 / 15 / 17 / 22 / 28 / 34px`（正文 15px）；行高 1.2 / 1.47 / 1.6；字重 400 / 500 / 600 |
| 间距 | 4px 网格：4 / 8 / 12 / 16 / 24 / 32 / 48 |
| Surface | 页面 `#f5f5f7`、卡片 `#ffffff`、次级填充 `#f2f2f7`、侧栏 `rgba(255,255,255,.72)` + blur、顶栏 `rgba(255,255,255,.78)` + blur |
| 文本 | 主 `#1d1d1f`、次 `#6e6e73`、三级 `#86868b`、主色上的文字 `#ffffff` |
| 分隔线 | `rgba(60,60,67,.12)`、强 `rgba(60,60,67,.22)` |
| 强调色 | 默认 `#0071e3`（hover `#0077ed`）；租户主题色覆盖 `--el-color-primary`，并通过对比度保护确保白字对比度 ≥ 4.5:1 |
| 状态色 | success `#34c759`、warning `#ff9f0a`、danger `#ff3b30`、info `#8e8e93` |
| 圆角 | 小控件 8px、中 10px、卡片 14px、大容器 18px、胶囊 999px |
| 阴影 | 卡片 `0 1px 2px rgba(0,0,0,.04), 0 1px 1px rgba(0,0,0,.02)`；浮层 `0 8px 24px rgba(0,0,0,.08)` |
| 动效 | 快 180ms / 基础 240ms，`cubic-bezier(0.25,0.1,0.25,1)`；`prefers-reduced-motion: reduce` 时禁用过渡 |
| 焦点 | `--focus-ring: 0 0 0 3px rgba(0,113,227,.35)`；按钮/输入框/菜单项 `focus-visible` 可见 |
| 布局 | 侧栏 220px、顶栏 52px、内容 padding 24px；控件高度：按钮 34px（小 28px）、输入 36px、登录主按钮 40px |

### 已改造样本页（2026-12-19）

- `AdminLayout.vue`：浅色半透明侧栏（blur + hairline）+ 透明背景菜单（选中项主色浅填充 + 圆角）；薄半透明顶栏；保留 `.brand-name` / `.brand-logo` / `.tenant` 与全部文案。
- `LoginView.vue`：浅色页面底 + 轻光晕背景；白卡 18px 圆角、浮层阴影；标题 28px/600、正文 15px。
- `DashboardView.vue`：标题 28px/600；4 张指标卡 34px/600 等宽数字；流程卡与最近订单表共享全局样式。
- `WorkOrderDetailView.vue`：高密度业务页，硬编码色值全部替换为 token；卡片、描述表、按钮栈、应收面板统一外观。

其余 7 个页面仅通过全局 `overrides.css` 共享组件外观，其 scoped 硬编码色值留待后续逐页推广（见 `docs/exec-plans/tech-debt-tracker.md`）。

### 租户级品牌（已实现）

- 登录后按当前租户应用 **集团名称、集团标志 URL、主题主色**（`plt_tenant.tenant_name / logo_url / theme_color`，通过 `/api/auth/me` 下发的 `SessionUser` 返回）。登录页保持中立，不展示租户品牌；品牌编辑界面暂未实现，Demo 通过种子数据区分租户。
- 主题主色要求 `#RRGGBB`；前端以其生成 Element Plus 的 `--el-color-primary` 及 `light-3/5/7/8/9`、`dark-2` 衍生变量并写在 `document.documentElement`；侧栏底色与菜单文字色本期不随主题变化。
- 主题色经 `ensureAccessibleOnWhite` 保护：与白色对比度不足 4.5:1 时自动向黑色混合调深；默认强调色 `#0071e3`。
- 兜底：主题色缺失或非法时使用默认色 `#0071e3`；logo 缺失时只显示集团名称文字；集团名称缺失时回退 `LD Car Dealer`；退出登录时清理主题变量并恢复默认 `document.title`。

### 后续（未做）

- 暗色模式（Dark）、响应式/移动端断点、其余 7 个页面逐页改造、自研组件库。
- 无障碍：当前覆盖对比度保护、键盘 focus 可见、`prefers-reduced-motion`；未做完整键盘走查、屏幕阅读器与 WCAG AA 全量审计。

## 需要先确定的设计基线

1. **主要任务与页面范围：** 来自产品规格，不在本文重复定义需求。
2. **视觉语言：** 品牌基调、颜色、字体、字号、间距、圆角、阴影和动效。
3. **组件与状态：** 组件清单，以及 default、hover、focus、disabled、loading、empty、error、success 等状态。
4. **交互规则：** 表单校验、错误恢复、危险操作确认、导航和反馈方式。
5. **内容表达：** 标签、提示、报错、空状态和确认文案的写法。
6. **数据展示：** 日期、时间、时区、金额、数量、单位和长文本的显示规则（适用时）。
7. **响应式与设备：** 支持的最小视口、目标浏览器和关键断点。
8. **无障碍：** 目标标准、键盘操作、焦点顺序、对比度、语义标签和屏幕阅读器要求。

## 与其他文档的关系

- 外部设计系统或通用参考放在 `docs/references/design-system-reference-llms.txt`。
- 本文记录本项目实际采用的规则和取舍；与通用参考冲突时，以本文为准并写明原因。
- 前端如何实现这些规则记录在 [FRONTEND.md](FRONTEND.md)。
- 具体产品流程和业务规则以 `docs/product-specs/` 为准。

## 设计变更规则

- 新增或调整核心组件、颜色/字体 token、导航模式或无障碍要求时，更新本文。
- 影响架构或跨模块边界的重大设计取舍，登记到 `docs/design-docs/`。
- 交付前检查加载、空、错误、无权限和危险操作状态，并在 [QUALITY_SCORE.md](QUALITY_SCORE.md) 记录已验证范围。
