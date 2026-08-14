package com.payflow.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "payflow.gateway.rate-limiting")
public record RateLimitingProperties(boolean enabled, int replenishRate, int burstCapacity) {
}
