package com.reglementation.discipline.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/** Validates the platform JWT again (defence in depth) and maps its "roles" claim to ROLE_*. */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    @Profile("!sans-jwt")
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        var roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles"); // to confirm with the platform Auth team
        roles.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);

        return http
                .csrf(c -> c.disable()) // stateless API, no cookies
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter)))
                .build();
    }

    /** Local tests only, never deployed: no token, every caller is "utilisateur-test" with every role. */
    @Bean
    @Profile("sans-jwt")
    SecurityFilterChain sansJwt(HttpSecurity http) throws Exception {
        var utilisateur = Jwt.withTokenValue("sans-jwt").header("alg", "none").subject("utilisateur-test").build();
        return http
                .csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .anonymous(a -> a.principal(utilisateur).authorities("ROLE_JOUEUR",
                        "ROLE_CAPITAINE", "ROLE_ENTRAINEUR", "ROLE_ARBITRE", "ROLE_ADMINISTRATION"))
                .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                .build();
    }
}
