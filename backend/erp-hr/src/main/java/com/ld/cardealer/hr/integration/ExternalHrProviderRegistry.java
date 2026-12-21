package com.ld.cardealer.hr.integration;

import com.ld.cardealer.common.BizException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class ExternalHrProviderRegistry {

    private final Map<String, ExternalHrProvider> providers = new LinkedHashMap<>();

    public ExternalHrProviderRegistry(List<ExternalHrProvider> providerList) {
        providerList.forEach(provider -> providers.put(provider.providerType(), provider));
    }

    public ExternalHrProvider require(String providerType) {
        String normalized = providerType == null ? "" : providerType.trim().toUpperCase();
        ExternalHrProvider provider = providers.get(normalized);
        if (provider == null) {
            throw BizException.conflict("External HR provider is not available: " + providerType);
        }
        return provider;
    }
}
