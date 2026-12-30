# T06：`erp-analytics` 缓存切 Redisson（消灭 `KEYS *`）

- **所属波次**：Wave 2（与 T05/T07/T10/T12 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：4 分钟
- **难度分**：2
- **委派智能体**：`pi`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T06`
- **前置依赖**：`T01`

## 目标

将 `erp-analytics` 经营/财务分析短缓存从 `StringRedisTemplate` 迁移至 `RedissonClient`，用非阻塞 `RKeys.deleteByPattern` 消灭原有的阻塞 `KEYS *` 调用，并移除 `InMemoryAnalyticsCacheStore`。

## 独占改动文件

- `backend/erp-analytics/src/main/java/com/ld/cardealer/analytics/infrastructure/cache/RedisAnalyticsCacheStore.java`
- `backend/erp-analytics/src/main/java/com/ld/cardealer/analytics/infrastructure/cache/InMemoryAnalyticsCacheStore.java`（删除）

## 实施要求

1. 删除 `InMemoryAnalyticsCacheStore.java` 及 `RedisAnalyticsCacheStore` 上的 `@ConditionalOnProperty(name = "erp.redis.enabled", ...)`。
2. `RedisAnalyticsCacheStore` 注入 `RedissonClient`：
   - `get(key)`：`redissonClient.<String>getBucket(key, StringCodec.INSTANCE).get()`；
   - `put(key, value, ttl)`：`redissonClient.<String>getBucket(key, StringCodec.INSTANCE).set(value, ttl)`；
   - `evictTenant(tenantId)`：`redissonClient.getKeys().deleteByPattern("ana:" + tenantId + ":*")`（底层使用 `SCAN` 渐进迭代删除，不阻塞 Redis 主线程）。
3. 保留原有缓存 Key 契约（`ana:{tenantId}:...`）与防串权规则不变。

## 基础验收标准

- `rg "StringRedisTemplate|\.keys\(|InMemoryAnalyticsCacheStore" backend/erp-analytics/src/main/java/` 输出为空；
- `cd backend && mvn -q -pl erp-analytics -am test-compile` 编译通过。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
