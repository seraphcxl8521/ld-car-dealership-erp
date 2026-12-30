# 子任务 Spec：F06 遗留文档 H2 / 98 表 / `plt_platform_session` 与 ADR-018 计数同步（`DEF-07`/`08` P2）

- 所属计划：[Issue #50 验收缺陷修复实现计划](../2026-12-30-issue50-acceptance-bugfix.md)
- 波次：Wave 1（补位并行，始终保持总并发 ≤ 5）
- 预估时长：6 分钟
- 难度分：1
- 委派智能体：`pi`
- 独立工作树 / 分支：是 / `feat/issue50-F06`
- 前置依赖：无（Wave 1 空出并发槽即派发）

## 独占文件范围

- `README.md`、`README-DEMO.md`
- `docs/demo-playbook.md`、`docs/demo-operation-manual.md`、`docs/mcp-integration-guide.md`
- `deploy/h2/README.md`、`deploy/README.md`
- `docs/design-docs/003-core-database-model.md`、`docs/design-docs/012-document-time-model-and-query-standards.md`、`docs/design-docs/016-cxl-ai-copilot-kit-integration.md`、`docs/design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md`
- `demo-video/README.md`、`docs/exec-plans/tech-debt-tracker.md`、`docs/diagrams/mermaid/06-iam-audit-and-crm.md`、`e2e/demo-report.ts`

## 修复要求

1. **修复 `DEF-07`（遗留文档口径统一）**：
   - 将上述文件中面向当前运行态的「H2 Demo / H2 文件库 / 98 张业务表 / `plt_platform_session` / Bearer JWT」统一更新为当前事实：Docker MySQL 8.0（`erp_demo`）+ Redis 7（DB 0）、97 张表（96 张业务表 + 第三方框架表 `shedlock`）、Sa-Token 有状态随机 Token；
   - 历史设计文档（如 ADR-003、ADR-012、ADR-016）中涉及历史决策上下文的段落，保留历史语义的同时明确加注“已由 ADR-018 演进为 Docker MySQL 8.0 / 97 表”，避免篡改历史记录；
   - `deploy/h2/README.md` 明确标注已废弃（ADR-018 已全面移除 H2，本地请改用 `docker-compose.demo.yml`）；
   - `e2e/demo-report.ts:172` 更新 footer 文案（不再写“在重置后的 H2 演示数据上实际运行生成”）。
2. **修复 `DEF-08`（ADR-018 集成测试计数 35→34）**：
   - 更新 `docs/design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md:17,96` 中的集成测试数量为 `34`。

## 本地基础验证

- 运行 `rg -n -i '\bh2\b|98 张|plt_platform_session|Bearer JWT' README.md README-DEMO.md docs deploy demo-video e2e/demo-report.ts`，确认剩余命中仅属于明确标注“已废弃 / 历史演变（ADR-018）”的说明，无误导性现行操作指引。

## 25 分钟预警 / 30 分钟熔断交接要求

收到预警或熔断指令时，记录已更新文件清单与剩余文件清单，保留分支现场并停止。
