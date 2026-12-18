package com.ld.cardealer.bootstrap.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI().info(new Info()
                .title("LD Car Dealer ERP Demo")
                .version("0.0.1")
                .description("Vertical slice: purchase inbound, vehicle lock, sales order, cashier review, delivery"));
    }
}
