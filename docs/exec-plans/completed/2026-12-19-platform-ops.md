# 平台运营模块（erp-platform）

- 状态：Completed
- 负责人：Derek Chen
- 开始日期：2026-12-19
- 关联文档：[ARCHITECTURE.md](../../../ARCHITECTURE.md)、[ADR-003 数据库核心模型](../../design-docs/003-core-database-model.md)、[IAM 规格](../../product-specs/iam-and-permissions.md)

## 目标

实现 SaaS 平台运营域：租户开通与生命周期、套餐配额、限时技术支持授权与只读代登，并保持“平台端默认零业务可见”的安全边界。

## 结果

- 数据层：`V6__platform.sql` 为 `plt_tenant` 增加联系人/套餐/配额/到期字段，新建 `plt_tenant_plan`、`plt_platform_user`、`plt_platform_session`、`plt_support_grant`、`plt_support_session`、`plt_audit_log`（54 张表）；`V7__platform_demo_seed.sql` 预置 3 个套餐、`platform-admin` 与两个租户的配额/联系人。
- 后端：新建 `erp-platform` 模块（10 个 Maven 模块）；平台账号登录/会话、租户开通（通过 `erp-iam` 的 `IamProvisioningFacade` 初始化首店 + 9 个内置角色 + `GROUP_ADMIN` 管理员）、套餐、暂停/恢复、限时支持授权与 `impersonate`、平台审计。
- 安全边界：`AuthInterceptor` 分流 `/api/platform/**`（平台 token）与 `/api/**`（租户 token / 支持会话 token）；平台 token 访问业务 API 403、租户 token 访问平台 API 403；租户暂停/到期后登录与已有 token 被拒；支持会话仅允许 `GET/HEAD`，撤销后立即 403；代登请求写租户 `sys_audit_log`（`actor_type=IMPERSONATED`、`delegated_by_user_id`）。
- 修复：租户 ID 改为字符串传递，避免 19 位雪花 ID 经 JS `Number` 丢精度导致新租户无法登录。
- 前端：`PlatformLayout` + `/platform/login`、`/platform/tenants`、`/platform/tenants/:id`、`/platform/plans`、`/platform/support-grants` 与租户端 `/support-grants`；登录页增加平台登录入口。

## 验证

- 后端 `mvn -q test`：10 个测试类 32 用例全过（新增 `PlatformIntegrationTest` 5）。
- 前端 `pnpm run typecheck`、`pnpm test`（7）、`pnpm run build`：通过。
- `make verify-e2e`：4 passed（原 3 条 + `platform-flow`：开通租户 → 新管理员登录 → 签发授权 → 平台只读进入 → POST 403 → 撤销后 403）。
- `make generate-db-schema`：已重新生成（V6、54 表）。

## 未实现 / 后续

- `LIMITED_WRITE` 支持写入（仅字段预留，代理一律只读）。
- 租户内门店/用户管理接口与配额超限拦截（当前仅在开通/修改配额时校验）。
- 平台账号角色分级、平台账号管理页、审计查询大屏。
