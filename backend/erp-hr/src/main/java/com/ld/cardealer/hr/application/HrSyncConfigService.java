package com.ld.cardealer.hr.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.hr.domain.HrExtSyncConfig;
import com.ld.cardealer.hr.infrastructure.HrExtSyncConfigMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.privacy.PiiCryptoService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class HrSyncConfigService {

    public record SyncConfigRequest(String providerType, String corpId, String appKey,
                                    String appSecret, Boolean syncEnabled, String autoSyncCron) {
    }

    private final HrExtSyncConfigMapper configMapper;
    private final PiiCryptoService piiCryptoService;
    private final AuditService auditService;
    private final HrAccessSupport accessSupport;

    public HrSyncConfigService(HrExtSyncConfigMapper configMapper, PiiCryptoService piiCryptoService,
                               AuditService auditService, HrAccessSupport accessSupport) {
        this.configMapper = configMapper;
        this.piiCryptoService = piiCryptoService;
        this.auditService = auditService;
        this.accessSupport = accessSupport;
    }

    public List<Map<String, Object>> list() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireSyncView(current);
        return configMapper.selectList(new LambdaQueryWrapper<HrExtSyncConfig>()
                        .eq(HrExtSyncConfig::getTenantId, current.tenantId()))
                .stream().map(this::toView).toList();
    }

    public Map<String, Object> current() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireSyncView(current);
        HrExtSyncConfig config = findConfig(current.tenantId());
        return config == null ? null : toView(config);
    }

    @Transactional
    public Map<String, Object> save(SyncConfigRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrAdmin(current);
        String provider = request.providerType() == null ? "" : request.providerType().trim().toUpperCase();
        if (!List.of("DINGTALK", "WECOM", "MANUAL", "MOCK").contains(provider)) {
            throw BizException.badRequest("providerType must be DINGTALK, WECOM, MANUAL or MOCK");
        }
        HrExtSyncConfig config = findConfig(current.tenantId());
        if (config == null) {
            config = new HrExtSyncConfig();
            config.setId(IdWorker.getId());
            config.setTenantId(current.tenantId());
        }
        config.setProviderType(provider);
        config.setCorpId(request.corpId());
        config.setAppKey(request.appKey());
        if (request.appSecret() != null && !request.appSecret().isBlank()) {
            config.setAppSecretEncrypted(piiCryptoService.encrypt(request.appSecret().trim()));
        }
        config.setSyncEnabled(Boolean.TRUE.equals(request.syncEnabled()));
        config.setAutoSyncCron(request.autoSyncCron());
        if (config.getId() == null || configMapper.selectById(config.getId()) == null) {
            configMapper.insert(config);
        } else {
            configMapper.updateById(config);
        }
        auditService.record("WRITE", "HR_SYNC_CONFIG_SAVED", "HR_SYNC_CONFIG", config.getId(),
                provider, null, "Sync config saved; secret masked", "SUCCESS");
        return toView(config);
    }

    public Map<String, Object> toView(HrExtSyncConfig config) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", config.getId());
        view.put("tenantId", config.getTenantId());
        view.put("providerType", config.getProviderType());
        view.put("corpId", config.getCorpId());
        view.put("appKey", config.getAppKey());
        boolean secretConfigured = config.getAppSecretEncrypted() != null
                && !config.getAppSecretEncrypted().isBlank();
        view.put("appSecretConfigured", secretConfigured);
        view.put("appSecretMasked", secretConfigured ? "********" : null);
        view.put("syncEnabled", config.getSyncEnabled());
        view.put("autoSyncCron", config.getAutoSyncCron());
        view.put("lastSyncAt", config.getLastSyncAt());
        return view;
    }

    public HrExtSyncConfig findConfig(long tenantId) {
        return configMapper.selectOne(new LambdaQueryWrapper<HrExtSyncConfig>()
                .eq(HrExtSyncConfig::getTenantId, tenantId)
                .last("LIMIT 1"));
    }

    public String decryptSecret(HrExtSyncConfig config) {
        if (config == null || config.getAppSecretEncrypted() == null) {
            return null;
        }
        return piiCryptoService.decrypt(config.getAppSecretEncrypted());
    }

    private void requireSyncView(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_HR")) {
            throw BizException.forbidden("Current role cannot view sync configuration");
        }
    }
}
