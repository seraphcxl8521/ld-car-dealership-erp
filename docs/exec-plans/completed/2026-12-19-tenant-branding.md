# 租户品牌配置（名称 / 标志 / 主题色）

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-19
- 关联文档：[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[ADR-003 数据库核心模型](../../design-docs/003-core-database-model.md)、[DESIGN.md](../../DESIGN.md)、[FRONTEND.md](../../FRONTEND.md)

## 目标

按当前登录租户展示集团名称、集团标志与主题色；不同租户登录后看到自己的品牌。

## 已确认决策

- 租户级配置，直接扩展 `plt_tenant`（`logo_url`、`theme_color`）；不做编辑页面，Demo 走种子数据。
- logo 存 URL（Demo 用内置 SVG 站内路径）；主题色存 `#RRGGBB`，前端生成 Element Plus 主色及衍生变量。
- 登录后生效；登录页保持中立。通过 `/api/auth/me` 与 `/api/auth/store` 的 `SessionUser` 返回。
- 兜底：色非法/缺失用 `#1f6feb`，logo 缺失只显示名称，名称缺失回退 `LD Car Dealer`；退出登录清理主题与标题。

## 结果

- 数据层：`V4__tenant_branding.sql`（`plt_tenant` 两列）、`V5__tenant_branding_demo_seed.sql`（1001/1002 品牌）；`docs/generated/db-schema.md` 重新生成。
- 后端：`AuthService.SessionUser` 增加 `tenantName / tenantLogoUrl / tenantThemeColor`；`plt_tenant` 按当前租户 ID 显式查询，非法主题色返回 `null`。
- 前端：新增 `src/utils/theme.ts`、`public/tenant-logos/tenant-a.svg`、`tenant-b.svg`；`session store` 应用/清理主题与标题；`AdminLayout` 侧栏/页头显示集团名称与 logo；配置 vitest + jsdom。
- 测试：`TenantBrandingIntegrationTest` 3 个用例；`theme.spec.ts` 6 个用例；`e2e/tests/tenant-branding.spec.ts`。

## 验证

- 后端 `mvn -q test`：通过。
- 前端 `pnpm run typecheck`、`pnpm test`、`pnpm run build`：通过（单 chunk >500 kB 非阻塞告警）。
- `make verify-e2e`：3 passed（main-flow、aftersales-flow、tenant-branding）。
- `make generate-db-schema`：已重新生成。

## 未实现 / 后续

- 品牌配置的编辑界面、图片上传/OSS、登录页按租户展示品牌、侧栏底色随主题变化。
