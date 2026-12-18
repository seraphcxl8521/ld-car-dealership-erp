# Quality Score

> 职责：给出可核查的质量基线、验证证据和已知缺口，不用主观打分掩盖未验证状态。
> 当前状态：尚无应用实现，无法评估工程与运行质量（基线日期：2026-12-17）。

## 当前基线

| 维度 | 状态 | 当前证据 |
| --- | --- | --- |
| 产品验收 | Not measured | 没有已批准规格或应用代码 |
| 自动化测试 | Not measured | 仓库没有测试配置或用例 |
| 构建与静态检查 | Not measured | 没有构建、lint 或类型检查配置 |
| 数据与 schema 一致性 | Not measured | 没有 schema 或生成命令 |
| 安全与隐私 | Not measured | 没有威胁模型或已实现控制 |
| 可靠性与运维 | Not measured | 没有部署、监控或恢复方案 |
| 体验与无障碍 | Not measured | 没有界面或设计基线 |
| 文档完整性 | Baseline | 资料骨架已建立；尚无功能变更需要验证 |

## 验证记录

```text
Date: 2026-12-18
Commit: working tree (demo-v1 vertical slice)
Checks:
- JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -f backend/pom.xml test
- pnpm run typecheck && pnpm run build
- npx playwright test --reporter=line --timeout=30000
Result: all passed
Unverified / failing:
- MySQL 8 migration and runtime not verified
- H2 single-chunk frontend build warning (>500 kB), non-blocking
- damage isolation and lock expiry UI not covered by E2E
Follow-up:
- Re-run Flyway and key integration tests against MySQL 8
- Add E2E cases for cross-tenant 403 and lock expiry release
Demo manual:
- docs/demo-operation-manual.md written against real page copy
- StatusTag.vue maps COMPLETED, RECEIVED, SIGNED to Chinese labels
- pnpm run typecheck passed
- backend mvn test passed (exit 0)
- Playwright main flow passed (1 passed, 8.5s; exit 0)
```

状态使用：`Not measured`、`At risk`、`Failing`、`Passing`、`N/A`。没有执行证据时不得填写通过，也不计算综合分数。

## 质量维度

1. **需求符合度：** 已批准规格中的正常流程、异常流程、权限和数据结果。
2. **测试：** 单元、集成、端到端和回归测试的覆盖范围与结果。
3. **构建与静态检查：** 构建可复现，格式、lint、类型检查通过。
4. **数据一致性：** 迁移可执行，生成物与真实 schema 一致，约束有效。
5. **安全与隐私：** 授权、输入校验、敏感数据、审计和依赖风险。
6. **可靠性与性能：** 超时、重试、备份恢复及关键路径表现（适用时）。
7. **体验与无障碍：** 关键状态完整、键盘可用、目标标准达标。
8. **文档新鲜度：** 权威文档与实际行为一致，链接有效。

## 每次交付的最低验证门槛

- 先运行与改动最相关的窄范围检查。
- 项目工具链建立后，再运行仓库约定的完整测试、lint 和构建；没有配置时明确说明。
- 把验收项映射到实际检查或人工验证步骤，并记录命令、日期、提交和结果。
- schema 变化时重新生成 [db-schema.md](generated/db-schema.md) 并检查无差异。
- 未执行的检查、已知失败和未解决问题如实列出，并登记需要跟踪的技术债。

## 记录格式

每次重要验证追加一条记录：

```text
Date:
Commit:
Checks:
Result:
Unverified / failing:
Follow-up:
```
