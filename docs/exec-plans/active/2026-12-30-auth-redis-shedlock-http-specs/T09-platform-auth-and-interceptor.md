# T09：平台运营鉴权迁入 Sa-Token 与 `AuthInterceptor` 桥接

- **所属波次**：Wave 3（与 T08/T11/T13/T14 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：6 分钟
- **难度分**：3
- **委派智能体**：`claude`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T09`
- **前置依赖**：`T07`

## 目标

将平台运营管理员登录会话从 `plt_platform_session` 迁移至 `ErpStpKit.PLATFORM`（Sa-Token 多账号隔离通道），并重构 `AuthInterceptor` 去除 `JwtTokenProvider` 依赖，保留全部双通道防串权、`IMPERSONATED` 只读拦截、`X-Store-Id` 门店切换与 401/403 失败审计行为。

## 独占改动文件

- `backend/erp-platform/src/main/java/com/ld/cardealer/platform/application/PlatformAuthService.java`
- `backend/erp-iam/src/main/java/com/ld/cardealer/iam/api/AuthInterceptor.java`
- `backend/erp-bootstrap/src/main/java/com/ld/cardealer/bootstrap/config/WebConfig.java`

## 实施要求

1. **`PlatformAuthService` 迁入 `ErpStpKit.PLATFORM`**：
   - `login()`：校验 `plt_platform_user` 状态与 BCrypt 密码后，调用 `ErpStpKit.PLATFORM.login(user.id())` 获取 `token = ErpStpKit.PLATFORM.getTokenValue()`，不再写入 `plt_platform_session`；保留 `plt_audit_log` 登录成功/失败审计；
   - `resolve(String token)`：调用 `ErpStpKit.PLATFORM.getLoginIdByToken(token)` 解析 `platformUserId`，查询 `plt_platform_user` 确认 `ACTIVE` 并返回 `PlatformContext.PlatformUser`；无效或未激活返回 `null`；
   - `changePassword()`：更新密码后调用 `ErpStpKit.PLATFORM.kickout(user.id())` 秒级踢下线，不再更新 `plt_platform_session`；保留审计。
2. **`AuthInterceptor` 重构**：
   - 移除构造参数 `JwtTokenProvider`；
   - 失败审计提取 `tenantId` 改调 `authService.extractTenantIdFromToken(token)`（按 `T08` 约定签名）；
   - 保留既有安全链不变：
     - `OPTIONS` 放行；
     - 缺 `Bearer ` 返回 401 并记审计；
     - `/api/platform/**` 仅接受 `platformSessionResolver.resolve(token)`，拒绝租户 Token；
     - 非 `/api/platform/**` 若命中平台 Token 返回 403（防串权）；
     - 租户/技术支持代登走 `authService.authenticate(token)`；命中 `supportSessionResolver.resolve(token)` 时强制只读（仅允许 `GET`/`HEAD`）并记 `SUPPORT_ACCESS` 敏感读审计；
     - 保留 `X-Store-Id`（`ALL` / 指定门店切换与 `authService.updateSessionStore`）及 MDC 写入与 `afterCompletion` 清理。
3. **`WebConfig`**：从 `excludePathPatterns` 中移除已下线的 `/api/auth/refresh`，其余白名单路径（`/api/auth/login`、`/api/platform/auth/login`、OAuth/MCP 端点）不变。

## 基础验收标准

- `rg "plt_platform_session" backend/erp-platform/src/main/java/` 输出为空；
- `rg "JwtTokenProvider" backend/erp-iam/src/main/java/com/ld/cardealer/iam/api/AuthInterceptor.java` 输出为空；
- `rg "/api/auth/refresh" backend/erp-bootstrap/src/main/java/` 输出为空。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
