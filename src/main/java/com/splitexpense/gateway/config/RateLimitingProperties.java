package com.splitexpense.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "splitexpense.gateway.rate-limiting")
public record RateLimitingProperties(boolean enabled, int replenishRate, int burstCapacity) {
}
