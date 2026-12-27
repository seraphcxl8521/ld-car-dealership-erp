package com.ld.cardealer.agent.config;

import org.springframework.context.annotation.Configuration;

/**
 * Agent 专属 SPI 适配 Bean（Store / TokenAuthenticator / Scope / Workspace / Audit / State）
 * 分别在 oauth、gateway、spi 包中以 @Bean 声明，覆盖 agent-oauth / agent-mcp Starter 的默认实现。
 */
@Configuration
public class AgentConfig {
}
