# 子任务 Spec：F01 修复 `PayableMapper` MySQL UPDATE 求值缺陷并补测（`DEF-01` P0、`DEF-03` P1）

- 所属计划：[Issue #50 验收缺陷修复实现计划](../2026-12-30-issue50-acceptance-bugfix.md)
- 波次：Wave 1（并行）
- 预估时长：5 分钟
- 难度分：3
- 委派智能体：`claude`
- 独立工作树 / 分支：是 / `feat/issue50-F01`
- 前置依赖：无

## 独占文件范围

- `backend/erp-finance/src/main/java/com/ld/cardealer/finance/infrastructure/PayableMapper.java`
- `backend/erp-bootstrap/src/test/java/com/ld/cardealer/bootstrap/PayableAndInvoiceRegistrationIntegrationTest.java`

## 根因与修复要求

1. **修复 `DEF-01`（`reduceUnpaid`，L25-37）**：
   - MySQL 单表 `UPDATE` 的 `SET` 子句从左到右求值，后续列赋值会读取前面已更新的列；
   - 当前先更新 `adjusted_amount_cents = adjusted_amount_cents - #{reductionCents}`，再在 `status` / `closed_at` 中用 `adjusted_amount_cents - #{reductionCents} <= paid_amount_cents` 判断，导致双倍扣减判断，首次部分退货即误置 `CLOSED`；
   - 修复为：先基于更新前的 `adjusted_amount_cents` 计算 `status` 与 `closed_at`（置于金额列赋值之前），或采用不依赖重复扣减的清晰表达式（如在 `adjusted_amount_cents` 更新之后直接比较 `adjusted_amount_cents <= paid_amount_cents`），确保逻辑在 MySQL 8.0 下严格准确且可读。
2. **修复 `DEF-03`（`applyPayment`，L11-23）**：
   - 同源求值缺陷：先更新 `paid_amount_cents = paid_amount_cents + #{amountCents}`，随后 `CASE WHEN paid_amount_cents + #{amountCents} >= adjusted_amount_cents` 导致累计付款达 50% 即提前置 `PAID`；
   - 同法修复，确保仅当实际累计已付 `>= adjusted_amount_cents` 时才置为 `PAID` 并写入 `paid_at`。
3. **补基础回归用例**：
   - 在 `PayableAndInvoiceRegistrationIntegrationTest.java` 中补充「50% 部分付款保持 `PARTIAL_PAID`（不提前 `PAID`）」的断言/用例（`DEF-01` 已有 `AftersalesPurchaseIntegrationTest` 既有失败用例覆盖，无需重复改写）。

## 本地基础验证

- `cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -pl erp-finance,erp-bootstrap -am test-compile` 通过；
- 不操作本地共享 Docker `erp_test`（真实 MySQL 8.0 定向集成回归统一由 Wave 2 `F07` 执行，避免并行工作树冲突）。

## 25 分钟预警 / 30 分钟熔断交接要求

收到预警或熔断指令时，记录已完成修改的文件、SQL 变更点与未完成测试项，保留分支现场并停止。
