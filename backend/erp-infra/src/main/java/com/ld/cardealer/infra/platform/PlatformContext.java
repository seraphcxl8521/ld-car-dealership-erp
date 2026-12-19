package com.ld.cardealer.infra.platform;

public final class PlatformContext {

    public record PlatformUser(long platformUserId, String username, String realName) {
    }

    private static final ThreadLocal<PlatformUser> CURRENT = new ThreadLocal<>();

    private PlatformContext() {
    }

    public static void set(PlatformUser user) {
        CURRENT.set(user);
    }

    public static PlatformUser require() {
        PlatformUser user = CURRENT.get();
        if (user == null) {
            throw new IllegalStateException("No platform context for current request");
        }
        return user;
    }

    public static PlatformUser get() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
