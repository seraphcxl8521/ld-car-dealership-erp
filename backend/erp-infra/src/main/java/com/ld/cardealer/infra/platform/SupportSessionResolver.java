package com.ld.cardealer.infra.platform;

public interface SupportSessionResolver {

    record SupportSession(String token, long platformUserId, String platformUserName,
                          long grantId, long targetTenantId, String grantScope,
                          boolean grantActive) {
    }

    SupportSession resolve(String token);
}
