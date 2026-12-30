# T04：前端 axios 双实例核心封装与 Refresh 逻辑移除

- **所属波次**：Wave 1（与 T01/T02/T03 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：6 分钟
- **难度分**：3
- **委派智能体**：`claude`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T04`
- **前置依赖**：无

## 目标

引入 `axios`，参照 `ld-distro-dms` 的 `frontend-admin/src/api/http.ts` 实现 `tenantHttp` / `platformHttp` 双实例核心封装，移除旧的 Refresh Token 刷新队列，同时保持 `api<T>` / `platformApi<T>` / `downloadCsv` 对外签名兼容。

## 独占改动文件

- `frontend-admin/package.json`
- `frontend-admin/pnpm-lock.yaml`
- `frontend-admin/src/api/http.ts`（新增）
- `frontend-admin/src/api/client.ts`
- `frontend-admin/src/api/platformClient.ts`

## 实施要求

1. **安装 `axios`**：在 `frontend-admin` 引入 `axios`（与 `ld-distro-dms` 主版本一致，如 `^1.13.x` / `^1.9.x`）。
2. **新建 `frontend-admin/src/api/http.ts`**：
   - 建立 `tenantHttp`、`platformHttp` 两个 `AxiosInstance`（`timeout: 15_000`、`validateStatus: () => true`）；
   - 请求拦截器：
     - 严禁透传 `X-Tenant-Id`（强制删除）；
     - 租户通道自动读取 `useSessionStore().token`（或 `localStorage` `demo-token`）写入 `Authorization: Bearer <token>`，若有 `session.user?.storeId` 自动写入 `X-Store-Id`；
     - 平台通道自动读取 `localStorage.getItem('platform-token')` 写入 `Authorization: Bearer <token>`；
   - 响应解包与 401 处理：
     - 统一解包 `ApiEnvelope<T>`（`code === 0` 返回 `data`，否则抛 `ApiError(status, code, message)`）；
     - 收到 401 时：清空对应通道会话（租户清 session 并防抖提示跳 `/login?redirect=...`，平台清 `platform-token` 并跳 `/platform/login`，测试环境 `import.meta.env.MODE === 'test'` 不做 `window.location.assign`）；
     - **彻底移除** `/api/auth/refresh` 自动刷新队列与重试逻辑；
   - 提供 `downloadCsv(path, fallbackFilename)`（基于 `tenantHttp`，`responseType: 'blob'`，兼容 `Content-Disposition` 文件名解析与 JSON 错误体解析）。
3. **平滑兼容现有导出**：
   - `client.ts` 继续导出 `ApiEnvelope`、`ApiError`、`api<T>(path, options?: RequestInit)`、`downloadCsv` 以及 `tenantHttp`（内部把 `RequestInit` 的 `method` / `body` / `headers` 桥接到 `tenantHttp.request`），避免改动 40+ 业务页面；
   - `platformClient.ts` 继续导出 `PlatformEnvelope`、`platformApi<T>(path, options?: RequestInit)` 以及 `platformHttp`。
   - **跨任务接口约定（供 T12 消费）**：`client.ts` 导出 `getTenantAuthHeaders(): Record<string, string>`（返回 `Authorization` 与 `X-Store-Id`），供 `T12` 改造 `api/assistant.ts` 和 `api/agent.ts` 桥接 `@cxl-ai/ai-assistant-core`。

## 基础验收标准

- `cd frontend-admin && pnpm run typecheck` 通过（若因 `T12` 尚未更新的 `*.spec.ts` 中 `fetchWithAuth` 报错，可临时保留薄导出或记录在交接中，确保 `src/api/http.ts`、`client.ts`、`platformClient.ts` 自身零类型错误）；
- `client.ts` 与 `platformClient.ts` 中不再包含 `fetch(` 或 `/api/auth/refresh`。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
