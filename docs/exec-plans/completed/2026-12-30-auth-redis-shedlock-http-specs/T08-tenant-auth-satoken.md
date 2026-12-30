# T08：租户员工鉴权迁入 Sa-Token（`AuthService` / `AuthController`）

- **所属波次**：Wave 3（与 T09/T11/T13/T14 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：7 分钟
- **难度分**：3
- **委派智能体**：`claude`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T08`
- **前置依赖**：`T05`、`T07`

## 目标

将租户员工登录、鉴权、门店切换、改密、登出与秒级踢下线全部迁移至 `ErpStpKit.TENANT`（Sa-Token + Redis），彻底删除 `JwtTokenProvider`、`IamSessionMapper` 与 `POST /api/auth/refresh`。

## 独占改动文件

- `backend/erp-iam/src/main/java/com/ld/cardealer/iam/application/AuthService.java`
- `backend/erp-iam/src/main/java/com/ld/cardealer/iam/api/AuthController.java`
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/JwtTokenProvider.java`（删除）
- `backend/erp-iam/src/main/java/com/ld/cardealer/iam/infrastructure/IamSessionMapper.java`（删除）

## 跨任务接口契约（供 T09 `AuthInterceptor` 调用，严禁擅自改名）

- `TenantContext.CurrentUser authenticate(String token)`：
  1. 先查 `supportSessionResolver.resolve(token)`，命中则走 `authenticateSupportSession(support)`；
  2. 否则用 `ErpStpKit.TENANT.getLoginIdByToken(token)` 校验 Token 有效性（含过期/活跃续期校验），未命中抛 `BizException.unauthorized("Session expired or invalid")`；
  3. 从 `ErpStpKit.getTenantId(token)` 与 `ErpStpKit.getCurrentStoreId(token)` 取租户和当前门店；校验用户 `ACTIVE`、租户 `tenantStatusPolicy.isUsable(tenantId)`，并构造 `TenantContext.CurrentUser` 返回；
  4. 活跃续期调用 `ErpStpKit.TENANT.updateLastActiveToNow()`（按 token 刷新活跃时间）。
- `Long extractTenantIdFromToken(String token)`：安全读取 `ErpStpKit.getTenantId(token)`（供 `AuthInterceptor` 失败审计提取租户 ID，异常返回 `null`）。
- `void updateSessionStore(String token, long storeId)`：调用 `ErpStpKit.updateCurrentStoreId(token, storeId)`，Token 无效则抛 `BizException.forbidden("Session is invalid")`。
- `TenantContext.CurrentUser switchStore(TenantContext.CurrentUser current, long storeId)` 与 `switchToAllStores(TenantContext.CurrentUser current)` 保持既有签名不变。

## 实施要求

1. **`LoginResponse` 与登录**：
   - `LoginResponse(String token, int expiresInSeconds)`（移除 `refreshToken` 字段；`expiresInSeconds` 返回活跃窗口秒数 `7200`）；
   - `login()` 保留原登录失败计数/15 分钟锁定期（走 `T05` Redisson `SecurityStateStore`）、租户可用性校验与密码 BCrypt 校验；
   - 校验通过后执行 `ErpStpKit.TENANT.login(user.id(), device)`（支持可选 `device`，默认 `"PC"`），获取 `token = ErpStpKit.TENANT.getTokenValue()`，写入 Token-Session 的 `tenantId` 和 `currentStoreId`，并写入 `AUTH_LOGIN_SUCCESS` 审计。
2. **下线 Refresh**：删除 `AuthService.refresh(...)`、`RefreshRequest` 与 `AuthController.refresh(...)`。
3. **登出 / 改密 / 离职秒级踢下线**：
   - `logout(String token)`：调用 `ErpStpKit.TENANT.logoutByTokenValue(token)`；
   - `changePassword(...)`：更新密码 + `userMapper.incrementTokenVersion(tenantId, userId)` + `ErpStpKit.TENANT.kickout(userId)` + 审计；
   - `revokeUserTokens(long tenantId, long userId)`：递增 `sys_user.token_version` + `ErpStpKit.TENANT.kickout(userId)`（确保同时熔断人工会话与外部 Agent OAuth Token）。

## 基础验收标准

- `rg "JwtTokenProvider|IamSessionMapper|/refresh" backend/erp-iam/src/main/java/` 输出为空；
- `cd backend && mvn -q -pl erp-iam -am compile`（注意 `AuthInterceptor` 在 `T09` 更新前若引用了 `JwtTokenProvider`，可在 `T08` 完成后与 `T09` 合并验证，确保 `AuthService`/`AuthController` 自身无语法错误）。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
