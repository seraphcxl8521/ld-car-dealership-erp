package com.ld.cardealer.infra.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpLogic;

/**
 * 双通道 Sa-Token StpLogic：平台运营与租户员工物理隔离，静态初始化只构造配置对象。
 */
public final class ErpStpKit {

    public static final String TYPE_TENANT = "tenant";
    public static final String TYPE_PLATFORM = "platform";

    public static final String TENANT_ID_KEY = "tenantId";
    public static final String CURRENT_STORE_ID_KEY = "currentStoreId";

    public static final long TENANT_TIMEOUT = 604800L;
    public static final long TENANT_ACTIVE_TIMEOUT = 7200L;
    public static final long PLATFORM_TIMEOUT = 43200L;
    public static final long PLATFORM_ACTIVE_TIMEOUT = -1L;

    private static final String TOKEN_NAME = "Authorization";
    private static final String TOKEN_PREFIX = "Bearer";

    public static final StpLogic TENANT = createLogic(TYPE_TENANT, TENANT_TIMEOUT, TENANT_ACTIVE_TIMEOUT);
    public static final StpLogic PLATFORM = createLogic(TYPE_PLATFORM, PLATFORM_TIMEOUT, PLATFORM_ACTIVE_TIMEOUT);

    private ErpStpKit() {
    }

    private static StpLogic createLogic(String loginType, long timeout, long activeTimeout) {
        SaTokenConfig config = new SaTokenConfig()
                .setTimeout(timeout)
                .setActiveTimeout(activeTimeout)
                .setIsConcurrent(true)
                .setIsShare(false)
                .setTokenName(TOKEN_NAME)
                .setTokenPrefix(TOKEN_PREFIX)
                .setIsReadCookie(false)
                .setIsReadBody(false)
                .setIsPrint(false);
        return new StpLogic(loginType).setConfig(config);
    }

    /**
     * 启动时把双通道 StpLogic 注册到 SaManager；不触碰 SaTokenDao / SaTokenContext。
     */
    public static void registerToSaManager() {
        SaManager.putStpLogic(TENANT);
        SaManager.putStpLogic(PLATFORM);
    }

    public static void setTenantSessionAttrs(String token, long tenantId, long storeId) {
        SaSession session = tenantTokenSession(token, true);
        if (session == null) {
            throw new IllegalStateException("Tenant token session not found");
        }
        session.set(TENANT_ID_KEY, tenantId);
        session.set(CURRENT_STORE_ID_KEY, storeId);
    }

    public static Long getTenantId(String token) {
        return readTokenSessionLong(token, TENANT_ID_KEY);
    }

    public static Long getCurrentStoreId(String token) {
        return readTokenSessionLong(token, CURRENT_STORE_ID_KEY);
    }

    public static void updateCurrentStoreId(String token, long storeId) {
        SaSession session = tenantTokenSession(token, false);
        if (session == null || session.get(TENANT_ID_KEY) == null) {
            throw new IllegalStateException("Tenant token session not found");
        }
        session.set(CURRENT_STORE_ID_KEY, storeId);
    }

    private static Long readTokenSessionLong(String token, String key) {
        try {
            SaSession session = tenantTokenSession(token, false);
            if (session == null) {
                return null;
            }
            Object value = session.get(key);
            if (value == null) {
                return null;
            }
            if (value instanceof Number number) {
                return number.longValue();
            }
            return Long.valueOf(value.toString());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static SaSession tenantTokenSession(String token, boolean isCreate) {
        if (token == null || token.isBlank()) {
            return null;
        }
        return TENANT.getTokenSessionByToken(token, isCreate);
    }
}
