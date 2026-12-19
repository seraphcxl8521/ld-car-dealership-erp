package com.ld.cardealer.infra.platform;

public interface PlatformSessionResolver {

    PlatformContext.PlatformUser resolve(String token);
}
