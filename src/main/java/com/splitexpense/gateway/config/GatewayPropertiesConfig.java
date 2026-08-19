package com.splitexpense.gateway.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({GatewaySecurityProperties.class, RateLimitingProperties.class})
public class GatewayPropertiesConfig {
}
