# T12：前端 4 处裸 `fetch` 收口、助手桥接与前端基础单测

- **所属波次**：Wave 2（与 T05/T06/T07/T10 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：5 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T12`
- **前置依赖**：`T04`

## 目标

将前端业务视图与登出中残留的 4 处裸 `fetch` 统一收口到 axios；将 `api/assistant.ts` 与 `api/agent.ts` 改为通过 `getHeaders` 桥接 `@cxl-ai/ai-assistant-core`（仅 SSE 保留原生 `fetch`）；同步移除 `session.ts` 的 `refreshToken` 状态并更新基础单测。

## 独占改动文件

- `frontend-admin/src/stores/session.ts`
- `frontend-admin/src/views/analytics/FinanceAnalyticsView.vue`
- `frontend-admin/src/views/analytics/OperatingAnalyticsView.vue`
- `frontend-admin/src/views/finance/ReconciliationView.vue`
- `frontend-admin/src/api/assistant.ts`
- `frontend-admin/src/api/agent.ts`
- `frontend-admin/src/api/client.spec.ts`
- `frontend-admin/src/api/client.download.spec.ts`
- `frontend-admin/src/api/assistant.spec.ts`
- `frontend-admin/src/api/agent.spec.ts`

## 实施要求

1. **`stores/session.ts`**：
   - 移除 `refreshToken` 字段、`demo-refresh-token` 的 `localStorage` 读写与 `setTokens`；
   - `signOut()` 改用 `tenantHttp.post('/api/auth/logout', undefined, { headers: { Authorization: 'Bearer ' + accessToken } })`（先保存 token 再清本地态，失败静默吞掉）。
2. **3 个导出视图收口至 `downloadCsv`**：
   - `FinanceAnalyticsView.vue`、`OperatingAnalyticsView.vue`、`ReconciliationView.vue` 中的导出逻辑改为复用 `client.ts` 的 `downloadCsv(url, fallbackFilename)`，删除手写 `fetch` + `new Blob` 重复代码。
3. **`api/assistant.ts` 与 `api/agent.ts`**：
   - 参考 `ld-distro-dms` 的 `frontend-admin/src/api/assistant.ts`，使用 `T04` 导出的 `getTenantAuthHeaders()` 传入 `createAssistantClient({ baseUrl: '', getHeaders: getTenantAuthHeaders })` 与 `createAgentOAuthClient({ baseUrl: '', getHeaders: getTenantAuthHeaders })`（如 kit 版本需要 `fetchImpl`，则使用薄 `fetch` 包装自动注入 `getTenantAuthHeaders()`），不再依赖已废弃的 `fetchWithAuth`；
   - 若 `T04` 曾为过渡临时保留 `fetchWithAuth`，本任务可确认全部调用方已清空。
4. **基础单测更新**（覆盖基础范围，不扩写无关页面测试）：
   - `client.spec.ts`：覆盖 axios 请求头注入（`Authorization` / `X-Store-Id` / 禁透传 `X-Tenant-Id`）、统一解包、401 清会话不发 `/api/auth/refresh`；
   - `client.download.spec.ts`：覆盖 axios `blob` 下载与 JSON 错误解析；
   - `assistant.spec.ts` / `agent.spec.ts`：适配 `getHeaders` 桥接并通过。

## 基础验收标准

- `rg "\bfetch\(" frontend-admin/src/ --glob '!**/*.spec.ts'` 仅允许命中（如有）`@cxl-ai/ai-assistant-core` 的 SSE 薄桥接，业务视图与 `stores/` 零命中；
- `cd frontend-admin && pnpm run typecheck && pnpm test && pnpm build` 全绿。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
