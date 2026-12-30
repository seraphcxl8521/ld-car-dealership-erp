# T05：`erp-infra` Redisson 收敛与移除生产态 `InMemory*`

- **所属波次**：Wave 2（与 T06/T07/T10/T12 并行）
- **关联 Issue / ADR**：[Issue #50](https://github.com/seraphcxl8521/ld-car-dealership-erp/issues/50) · [ADR-018](../../design-docs/018-auth-redis-shedlock-http-and-mysql-test-standardization.md)
- **预估时长**：6 分钟
- **难度分**：3
- **委派智能体**：`claude`
- **工作树 / 分支**：独立子工作树 / `feat/issue50-T05`
- **前置依赖**：`T01`

## 目标

将 `erp-infra` 中全部 3 个基于 `StringRedisTemplate` 的安全基础设施（分布式锁、滑动窗口限流、安全状态存储）改写为 Redisson 实现，移除 JWT 黑名单接口与生产态 `InMemory*` 降级分支。

## 独占改动文件

- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/RedisDistributedLock.java`
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/RedisRateLimiter.java`
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/RedisSecurityStateStore.java`
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/SecurityStateStore.java`
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/InMemoryDistributedLock.java`（删除）
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/InMemoryRateLimiter.java`（删除）
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/security/InMemorySecurityStateStore.java`（删除）
- `backend/erp-infra/src/main/java/com/ld/cardealer/infra/web/ApiRateLimitInterceptor.java`（如有必要微调）

> **注意**：不修改或删除 `JwtTokenProvider.java`（归 `T08` 处理，避免冲突）。

## 实施要求

1. **移除 `@ConditionalOnProperty(name = "erp.redis.enabled", ...)` 与 3 个 `InMemory*` 类**：生产与集成环境统一装配 Redisson 实现（纯单测按需自行 mock 接口）。
2. **`RedisDistributedLock` → Redisson `RLock`**：
   - 注入 `RedissonClient`；
   - `tryAcquire(key, ttl)` 使用 `RLock lock = redissonClient.getLock("erp:lock:" + key)` + `lock.tryLock(0, Math.max(1, ttl.toMillis()), TimeUnit.MILLISECONDS)`；
   - `Handle.close()` 校验 `if (lock.isHeldByCurrentThread()) lock.unlock()`，防止误释放或异常。
3. **`RedisRateLimiter` → Redisson `RScript` 原子滑动窗口**：
   - 注入 `RedissonClient`；
   - 使用 `redissonClient.getScript(StringCodec.INSTANCE).eval(RScript.Mode.READ_WRITE, SLIDING_WINDOW_SCRIPT, RScript.ReturnType.MULTI, ...)` 执行原子 ZSET 滑动窗口脚本，保留精确 `remaining` 与 `retryAfterSeconds` 返回值，保持 `erp:rate:` 前缀与 `ApiRateLimitInterceptor` 100% 契约兼容。
4. **`SecurityStateStore` & `RedisSecurityStateStore`**：
   - **删除** `blacklistToken(String jti, Duration ttl)` 与 `isTokenBlacklisted(String jti)`（Sa-Token 登出/踢下线实时失效，不再需要 JWT 黑名单）；
   - 登录失败计数/锁定期：使用 `RAtomicLong` + `expire`（或 `RScript` 原子自增并续期），`loginLockRemaining` 通过 `remainTimeToLive()` 获取毫秒并转 `Duration`；
   - 一次性临时状态：`putState` 使用 `RBucket<String>`（`StringCodec.INSTANCE`）`set(value, ttl)`，`consumeState` 使用 `bucket.getAndDelete()` 原子消费。
5. **严禁引入 `com.cxl.ai:*` 或 `StringRedisTemplate`**。

## 基础验收标准

- `rg "StringRedisTemplate|InMemoryDistributedLock|InMemoryRateLimiter|InMemorySecurityStateStore|blacklistToken" backend/erp-infra/src/main/java/` 输出为空；
- `cd backend && mvn -q -pl erp-infra -am test-compile` 编译通过。

## 25 分钟预警交接 / 30 分钟熔断记录模板

若触发 25 分钟预警，请立即停止新增修改并在回复中输出：
- **已完成**：
- **已改动文件**：
- **剩余未完成点与卡点**：
