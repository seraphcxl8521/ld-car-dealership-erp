# Plans

> 职责：定义执行计划的写法、状态流转和归档规则。

## 目录与职责

| 路径 | 用途 |
| --- | --- |
| `docs/exec-plans/active/` | 正在执行或暂时阻塞的计划 |
| `docs/exec-plans/completed/` | 已完成并验证过的计划，保留结果与证据 |
| `docs/exec-plans/tech-debt-tracker.md` | 已知但暂缓处理的技术债 |

当前无进行中的执行计划（`active/` 仅保留 `.gitkeep` 与基线已有的 `docs-refresh/` 说明目录）。`completed/` 已归档：

- `2026-12-18-demo-v1-vertical-slice.md`
- `2026-12-19-aftersales-vertical-slice.md`
- `2026-12-19-apple-design-system.md`
- `2026-12-19-approval-engine-and-aftersales-parts-ops.md`
- `2026-12-19-baseline-convergence-1a.md`
- `2026-12-19-crm.md`（已补齐结果、偏差与遗留项）
- `2026-12-19-frontend-theme-responsive.md`
- `2026-12-19-parts-procurement-and-tax-invoice.md`（已补齐结果、偏差与遗留项）
- `2026-12-19-phase-1b-security-infra.md`
- `2026-12-19-phase-2-core-closure.md`
- `2026-12-19-platform-ops.md`
- `2026-12-19-tenant-branding.md`
- `2026-12-20-demo-playbook.md`
- `2026-12-20-phase-3b-data-analytics.md`
- `2026-12-20-phase-3b2-aftersales-crm-analytics.md`
- `2026-12-25-phase-4-hr-assistant-time-pagination-summary.md`
- `2026-12-26-agent-mcp-l1-gateway.md`（外部 Agent 调用网关 `erp-agent` · L1 MCP + OAuth 2.1，已补齐结果、偏差与遗留项）
- `2026-12-30-auth-redis-shedlock-http-standardization.md`（ADR-018 基础设施标准化，已补齐结果与验证证据）
- `2026-12-30-auth-redis-shedlock-http-acceptance.md`（独立集成验收，结论打回修复）
- `2026-12-30-issue50-acceptance-bugfix.md`（DEF-01~DEF-12 缺陷修复，已补齐结果与遗留项）
- `2026-12-30-issue50-bugfix-acceptance.md`（缺陷修复独立集成验收 V01~V05，结论 Pass）

各计划的子任务 Spec 目录保存在同名 `*-specs/` 子目录中（如 `2026-12-30-issue50-acceptance-bugfix-specs/`）。

## 命名与流转

- 文件名：`YYYY-MM-DD-<short-slug>.md`，例如 `2026-12-17-onboarding-scaffold.md`。
- 新计划放入 `active/`，状态使用 `Active` 或 `Blocked`。
- 完成前必须执行验证并补充结果、证据和遗留项；完成后移动到 `completed/`，不删除历史。
- 被替代的计划移动到 `completed/` 并在文件顶部标明 `Superseded`，链接替代计划。
- 暂缓事项写入 `tech-debt-tracker.md`，不要只在计划里口头提到。

## 计划模板

```markdown
# <Title>

- 状态：Active | Blocked | Completed | Superseded
- 负责人：待指定
- 开始日期：YYYY-MM-DD
- 关联规格/设计/Issue：

## 目标

## 背景与约束

## 范围与非目标

## 步骤

- [ ] 步骤一
- [ ] 步骤二

## 验证

- 命令或检查：
- 预期结果：

## 风险与回退

## 结果（完成时填写）

- 实际结果：
- 验证证据：
- 与计划的偏差：
- 遗留技术债：
```

## 规则

- 计划必须链接到对应的产品规格、设计文档或缺陷说明，不替代它们。
- 每完成一个步骤就更新状态；范围变化时同步修改“范围与非目标”并说明原因。
- 只有实际执行过的验证才能写成通过，失败和未验证项必须保留。
- 架构、安全、质量或可靠性影响按对应文档更新，见 [AGENTS.md](../AGENTS.md)。
