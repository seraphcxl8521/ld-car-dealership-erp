# 前端主题、响应式与色值收口

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-19
- 关联文档：[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[QUALITY_SCORE.md](../../QUALITY_SCORE.md)

## 目标

清理剩余业务页面硬编码色值，实现暗色模式与响应式断点，并完成可核查的浏览器对比度、溢出和键盘焦点验证。

## 结果

- 设计 token：`tokens.css` 增加明暗两套表面、文本、分隔线、状态色、阴影与焦点环；`overrides.css` 映射 Element Plus 主色/状态色、按钮、标签、提示框、表单与表格。
- 主题切换：新增 `ThemeToggle.vue`，在租户与平台布局、登录页提供切换；`theme.ts` 支持明暗模式持久化、租户主色在暗色下自动提亮，以及无租户主题时的默认暗色变量。
- 页面收口：`frontend-admin/src/views`、`layouts`、`components` 中硬编码 hex/rgb/hsl 已清零；`SalesOrderDetailView`、`WorkOrderDetailView`、`DashboardView`、平台租户详情等页面补齐响应式列宽与换行。
- 响应式：`1024px` 以下侧栏转为顶部横向导航并单列内容；`720px` 以下表单项全宽、描述表横向滚动、指标卡 2 列、步骤条保持横向。
- 无障碍修正：焦点规则拆分，修复按钮 focus 阴影被 `:focus-within` 清空的问题；输入框 focus ring 在明暗模式下可见；菜单项补齐键盘可达性；状态标签与链接文字达到对比度要求。
- 无障碍修正（axe 审计后）：门店选择器补 `aria-label`；`el-descriptions__body` 横向滚动区域通过 `focusableScroll` 指令补齐 `tabindex="0"` / `role="region"`，可键盘聚焦。
- 测试：新增 `e2e/tests/theme-responsive.spec.ts`；`theme.spec.ts` 增至 11 个用例；真实 Chrome 自动化审计覆盖桌面/平板/手机与平台页。

## 验证

- `pnpm --dir frontend-admin run typecheck && pnpm --dir frontend-admin test && pnpm --dir frontend-admin run build`：通过（11 unit tests；Vite 单 chunk 告警保留）。
- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q test`：通过。
- `pnpm --dir e2e exec playwright test --reporter=line`：6 passed（main-flow、aftersales-flow、platform-flow、tenant-branding、theme-responsive x2）。
- 真实 Chrome 文本对比度审计：39 组页面/主题/视口组合，0 失败。
- 真实 Chrome 响应式溢出审计：1440/900/390 三种宽度，登录、工作台、租户列表/详情页与平台页均无页面级横向溢出。
- 键盘焦点走查：按钮、输入框、菜单项均可见 focus ring；主按钮 rest/hover 与暗色链接计算样式已核对。
- axe-core WCAG 2.2 AA 自动化审计（真实 Chrome，覆盖登录、租户列表页、销售/售后详情页、移动端与平台页）：过渡结束后 0 violations；仍有 color-contrast 复杂背景与 `th-has-data-cells` 等 incomplete 项待人工复核。

## 未实现 / 后续

- 屏幕阅读器人工走查与 axe incomplete 项人工复核（TD-010）。
- 自研组件库不在本次范围。
- Vite 单 chunk >500 kB 告警仍为非阻塞项（TD-002）。
