package com.ld.cardealer.iam.config;

import com.ld.cardealer.infra.security.ErpStpKit;
import org.springframework.context.annotation.Configuration;

/**
 * 容器启动时把租户与平台两套 StpLogic 注册回 SaManager。
 */
@Configuration
public class SaTokenConfiguration {

    public SaTokenConfiguration() {
        ErpStpKit.registerToSaManager();
    }
}
