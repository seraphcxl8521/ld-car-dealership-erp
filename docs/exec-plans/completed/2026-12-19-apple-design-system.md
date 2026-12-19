# Apple 风格设计 token 与样本页（frontend-admin）

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-19
- 关联文档：[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)、[design-system-reference-llms.txt](../../references/design-system-reference-llms.txt)

## 目标

以 Apple Human Interface Guidelines 的 Light / 桌面 / macOS 风格优先原则，为 `frontend-admin` 建立设计 token 与全局覆盖，并改造 4 个样本页；保留 Element Plus 与现有业务逻辑。

## 已确认决策

- 保留 Element Plus，仅做 token 层 + 全局 CSS 覆盖；不引入新依赖、不改 DOM 语义与文案。
- 样本页：`AdminLayout`、`LoginView`、`DashboardView`、`WorkOrderDetailView`；其余 7 页仅共享全局覆盖。
- 浅色半透明侧栏 + 薄半透明顶栏；控件用 macOS 尺度（8–10px 圆角、34/36px 高）；默认强调色 `#0071e3`，租户色覆盖并带对比度保护。
- 只做 Light；暗色、响应式与其余页面推广留后续。

## 结果

- 新增 `frontend-admin/src/styles/tokens.css`、`overrides.css`，并在 `main.ts` 中按 Element Plus → tokens → overrides 顺序引入。
- `src/utils/theme.ts`：默认色改为 `#0071e3`；新增 `contrastRatio`、`ensureAccessibleOnWhite`（对比度不足 4.5:1 时向黑混合调深）；`theme.spec.ts` 增至 7 个用例。
- 4 个样本页去除硬编码色值，改用 token；保留 `.brand-name` / `.brand-logo` / `.tenant` 与全部 E2E 依赖的文案/角色/类名。
- 视觉验收截图保存于 `e2e/demo-screenshots/apple-style/`（01-login、02-dashboard、03-workorders-list、04-workorder-detail）。
- 文档：`DESIGN.md` 写入 token 表与样本页说明；`FRONTEND.md`、`design-system-reference-llms.txt` 同步。

## 验证

- `pnpm run typecheck`、`pnpm test`（7 passed）、`pnpm run build`：通过（单 chunk >500 kB 非阻塞告警）。
- `make verify`：通过（后端 9 个测试类 27 用例；前端 typecheck+build）。
- `make verify-e2e`：3 passed（tenant-branding、main-flow、aftersales-flow）。
- 真实 Chrome 走查（1440×900）：
  - 计算样式：租户 1001 的 `--el-color-primary` 为 `#1f6feb`、`body` 背景 `rgb(245,245,247)`、文字 `rgb(29,29,31)`、卡片圆角 `14px`、卡片阴影匹配 token、系统字体栈生效。
  - 键盘焦点：登录按钮 `focus-visible` 为 `rgba(0,113,227,0.35) 0 0 0 3px`；输入框 wrapper 为主色内描边 + 3px 光环。
  - `prefers-reduced-motion: reduce`：按钮过渡时长 `1e-05s`（已禁用）。
  - 对比度：`#0071e3`、`#1f6feb`、`#0f766e` 与 `#ffffff` 对比度均 ≥ 4.5:1；极浅色 `#f2d675` 被自动调深至 ≥ 4.5:1。

## 未实现 / 后续

- 暗色模式、响应式/移动端断点。
- 其余 7 个页面逐页去掉硬编码色（见技术债 TD-009）。
- 完整 WCAG AA 审计、屏幕阅读器与键盘全流程走查（TD-010）。
