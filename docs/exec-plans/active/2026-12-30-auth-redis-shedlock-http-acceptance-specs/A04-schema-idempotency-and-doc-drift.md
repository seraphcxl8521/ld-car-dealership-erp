# 验收子任务 Spec：A04 Schema 幂等生成与文档漂移核验

- 所属计划：[Issue #50 独立集成验收计划](../2026-12-30-auth-redis-shedlock-http-acceptance.md)
- 波次 / 通道：Wave 1（并行）
- 预估时长：4 分钟
- 难度分：1
- 委派智能体：`codex`
- 工作树 / 分支：主工作树（`seraphcxl8521/auth-redis-scheduler-http`）
- 前置依赖：无
- 环境红线：严禁修改源码或文档文件，若运行脚本产生 diff 须记录后保持工作区干净；不碰 Docker/DB/Redis。

## 验收目标

验证 `V1` Schema 静态生成脚本的幂等性与 97 表口径一致性，并完整盘点全仓文档与 ADR-018 之间的残留漂移（归类为 P2 非阻断项供后续跟踪）。

## 验收清单

1. **Schema 生成幂等性**：
   - 执行 `node scripts/generate-db-schema.mjs`，核验输出表数为 **97**，且 `git diff -- docs/generated/db-schema.md` 为空；
   - 核验 `docs/generated/db-schema.md` 包含 `shedlock` 且不含 `sys_user_session` / `plt_platform_session`。
2. **权威文档一致性抽查**：
   - 抽查 `AGENTS.md`、`ARCHITECTURE.md`、`docs/SECURITY.md`、`docs/FRONTEND.md`、`docs/RELIABILITY.md`、`docs/QUALITY_SCORE.md`，确认已同步 Sa-Token / Redisson / ShedLock / axios / 97 表 / 去 H2。
3. **遗留文档漂移盘点**：
   - 检索 `README.md`、`README-DEMO.md`、`docs/demo-playbook.md`、`docs/demo-operation-manual.md` 中仍残留 H2、98 表、JWT Refresh 等旧描述的位置并形成 P2 清单。

## 交付物

输出 Schema 校验结果、权威文档核查结果与 P2 文档漂移清单（文件路径 + 行号 + 旧描述摘要）。

## 25 分钟预警 / 30 分钟熔断交接要求

若收到预警或熔断指令，输出已核查文件清单与剩余项并停止。
