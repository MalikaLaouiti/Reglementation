package com.reglementation.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * The gateway rejects requests without a valid platform JWT. Roles and ownership
 * are checked again in each service, which knows the business data.
 */
@Configuration
@EnableWebFluxSecurity
class SecurityConfig {

    @Bean
    @Profile("!sans-jwt")
    SecurityWebFilterChain gatewaySecurity(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable) // stateless API, no cookies
                .authorizeExchange(a -> a
                        .pathMatchers("/actuator/health/**").permitAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()))
                .build();
    }

    /** Local tests only, never deployed: requests pass without a token. */
    @Bean
    @Profile("sans-jwt")
    SecurityWebFilterChain sansJwt(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(a -> a.anyExchange().permitAll())
                .build();
    }
}
