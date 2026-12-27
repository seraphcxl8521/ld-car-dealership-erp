package com.ld.cardealer.bootstrap.config;

import com.ld.cardealer.agent.oauth.AgentTokenAuthInterceptor;
import com.ld.cardealer.iam.api.AuthInterceptor;
import com.ld.cardealer.infra.web.ApiRateLimitInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final AgentTokenAuthInterceptor agentTokenAuthInterceptor;
    private final ApiRateLimitInterceptor apiRateLimitInterceptor;
    private final String[] allowedOrigins;

    public WebConfig(AuthInterceptor authInterceptor, AgentTokenAuthInterceptor agentTokenAuthInterceptor,
                     ApiRateLimitInterceptor apiRateLimitInterceptor,
                     @Value("${erp.cors.allowed-origins:http://localhost:5173,http://127.0.0.1:5173}")
                     String allowedOrigins) {
        this.authInterceptor = authInterceptor;
        this.agentTokenAuthInterceptor = agentTokenAuthInterceptor;
        this.apiRateLimitInterceptor = apiRateLimitInterceptor;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiRateLimitInterceptor)
                .addPathPatterns("/api/**");
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**", "/oauth/authorize/decision")
                .excludePathPatterns("/api/auth/login", "/api/auth/refresh", "/api/platform/auth/login",
                        "/.well-known/oauth-protected-resource",
                        "/.well-known/oauth-authorization-server",
                        "/oauth/authorize", "/oauth/token", "/oauth/register", "/oauth/revoke",
                        "/mcp", "/mcp/**", "/api/agent/tools", "/api/agent/tools/**");
        registry.addInterceptor(agentTokenAuthInterceptor)
                .addPathPatterns("/mcp", "/mcp/**", "/api/agent/tools", "/api/agent/tools/**");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "X-Store-Id", "Idempotency-Key", "X-Trace-Id")
                .exposedHeaders("X-Trace-Id", "Retry-After");
    }
}
