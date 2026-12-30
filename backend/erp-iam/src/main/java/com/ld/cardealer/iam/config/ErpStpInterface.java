package com.ld.cardealer.iam.config;

import cn.dev33.satoken.stp.StpInterface;
import com.ld.cardealer.infra.security.ErpStpKit;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sa-Token 角色与权限数据源：租户通道读取当前请求的 TenantContext，平台通道返回平台管理员角色。
 */
@Component
public class ErpStpInterface implements StpInterface {

    public static final String PLATFORM_ADMIN_ROLE = "PLATFORM_ADMIN";

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        // 权限码桥接待后续注解鉴权接入，默认不授予任何权限。
        return List.of();
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        if (ErpStpKit.TYPE_PLATFORM.equals(loginType)) {
            return List.of(PLATFORM_ADMIN_ROLE);
        }
        if (!ErpStpKit.TYPE_TENANT.equals(loginType)) {
            return List.of();
        }
        TenantContext.CurrentUser current = TenantContext.peek();
        if (current == null || current.roleCodes() == null) {
            return List.of();
        }
        return List.copyOf(current.roleCodes());
    }
}
