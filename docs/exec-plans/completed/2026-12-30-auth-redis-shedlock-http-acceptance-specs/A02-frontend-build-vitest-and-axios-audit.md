# 验收子任务 Spec：A02 前端构建、Vitest 与 axios/SSE 边界核验

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 1（并行）
- 预估时长：4 分钟
- 难度分：2
- 委派智能体：`devin`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：无
- 环境红线：仅在 `frontend-admin/` 下执行只读核验、Vitest、typecheck 与 build；严禁触碰 `backend/`、Docker、MySQL、Redis 或 5173/8080 服务进程。

## 验收目标

独立验证前端 REST 与 CSV 导出全面收口至 axios 双实例、Refresh 逻辑彻底移除、助手 SSE 保持原生 `fetch` 薄桥接，以及全量单测与构建通过。

## 验收清单

1. **静态边界核验**：
   - `frontend-admin/src/` 下核查 `fetch(` 调用：仅允许存在于助手 SSE 流桥接层（通过 `getTenantAuthHeaders` / `getHeaders` 注入鉴权头），业务接口与 CSV 下载不得残留裸 `fetch`；
   - 核查无 `refreshToken`、`/api/auth/refresh`、401 刷新重试队列残留；
   - 核查 `tenantHttp` 与 `platformHttp` 双 axios 实例封装及 `api<T>`/`platformApi<T>`/`downloadCsv` 签名完整。
2. **自动化验证执行**：
   - `cd frontend-admin && pnpm test`（核验 13 个 spec 文件全部通过）；
   - `cd frontend-admin && pnpm run typecheck`；
   - `cd frontend-admin && pnpm run build`。

## 交付物

输出每条命令的真实退出码、用例数/耗时摘要、静态 `rg` 结果及发现的任何警告或缺陷。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，立即记录已执行命令与输出、未执行步骤并停止。
