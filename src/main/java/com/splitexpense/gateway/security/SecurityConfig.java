package com.splitexpense.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Reactive vs. servlet security: Spring Cloud Gateway runs entirely on WebFlux
 * (Netty, non-blocking). Security must therefore be wired with the reactive
 * building blocks — {@code @EnableWebFluxSecurity} and a
 * {@link SecurityWebFilterChain} bean — never the servlet-stack
 * {@code @EnableWebSecurity} / {@code SecurityFilterChain} pair used by a
 * Spring MVC application. Those servlet types (HttpServletRequest,
 * jakarta.servlet.Filter) aren't even on this classpath, and a
 * servlet-style blocking filter would stall the Netty event loop if they were.
 *
 * <p>Actual JWT verification happens in
 * {@link com.splitexpense.gateway.filter.JwtAuthenticationGlobalFilter}, a Spring
 * Cloud Gateway {@code GlobalFilter} — not Spring Security's own
 * authentication filter chain. This chain exists only to switch off Spring
 * Security's servlet-oriented defaults (form login, HTTP basic, CSRF) that
 * don't make sense for a stateless, credential-less edge proxy, and to permit
 * every exchange through to the gateway filters that actually decide.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(exchange -> exchange.anyExchange().permitAll())
                .build();
    }
}
