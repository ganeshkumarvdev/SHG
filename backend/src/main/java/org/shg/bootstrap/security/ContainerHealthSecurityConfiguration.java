package org.shg.bootstrap.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@Profile("container")
@ConditionalOnWebApplication
public class ContainerHealthSecurityConfiguration {
    @Bean @Order(0)
    SecurityFilterChain containerHealth(HttpSecurity http) throws Exception {
        http.securityMatcher(request -> request.getLocalPort() == 9090
                && request.getRequestURI().startsWith("/actuator/health"));
        http.authorizeHttpRequests(requests -> requests.requestMatchers(HttpMethod.GET,
                "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness").permitAll().anyRequest().denyAll());
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.requestCache(cache -> cache.disable());
        return http.build();
    }
}
