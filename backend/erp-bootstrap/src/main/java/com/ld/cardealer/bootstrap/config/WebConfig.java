package com.ld.cardealer.bootstrap.config;

import com.ld.cardealer.iam.api.AuthInterceptor;
import com.ld.cardealer.infra.web.ApiRateLimitInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final ApiRateLimitInterceptor apiRateLimitInterceptor;

    public WebConfig(AuthInterceptor authInterceptor, ApiRateLimitInterceptor apiRateLimitInterceptor) {
        this.authInterceptor = authInterceptor;
        this.apiRateLimitInterceptor = apiRateLimitInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiRateLimitInterceptor)
                .addPathPatterns("/api/**");
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/auth/refresh", "/api/platform/auth/login");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins("http://localhost:5173", "http://127.0.0.1:5173")
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "X-Store-Id", "Idempotency-Key", "X-Trace-Id")
                .exposedHeaders("X-Trace-Id", "Retry-After");
    }
}
