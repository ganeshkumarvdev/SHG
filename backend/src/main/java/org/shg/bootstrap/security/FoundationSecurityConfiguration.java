package org.shg.bootstrap.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.shg.audit.service.AuthenticationAuditService;
import org.shg.shared.security.SessionIdentity;
import org.shg.authentication.service.AccountSessionDirectory;
import org.shg.authentication.service.DatabaseUserDetailsService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class FoundationSecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() {
        var delegate = new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(12)));
        return new PasswordEncoder() {
            public String encode(CharSequence password) {
                if (password.toString().getBytes(StandardCharsets.UTF_8).length > 72) {
                    throw new IllegalArgumentException("Password exceeds supported byte length");
                }
                return delegate.encode(password);
            }
            public boolean matches(CharSequence password, String encoded) {
                if (password == null || password.toString().getBytes(StandardCharsets.UTF_8).length > 72) { return false; }
                try { return delegate.matches(password, encoded); }
                catch (IllegalArgumentException error) { return false; }
            }
        };
    }
    @Bean
    AuthenticationManager authenticationManager(DatabaseUserDetailsService users, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }
    @Bean
    HttpSessionCsrfTokenRepository csrfTokens() { return new HttpSessionCsrfTokenRepository(); }
    @Bean
    SecurityContextRepository securityContexts() {
        return new DelegatingSecurityContextRepository(new RequestAttributeSecurityContextRepository(),
                new HttpSessionSecurityContextRepository());
    }
    @Bean
    SessionAuthenticationStrategy sessionStrategy(HttpSessionCsrfTokenRepository tokens) {
        return new CompositeSessionAuthenticationStrategy(List.of(new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(tokens)));
    }
    @Bean
    @ConditionalOnWebApplication
    SecurityFilterChain foundationSecurityFilterChain(HttpSecurity http, HttpSessionCsrfTokenRepository tokens,
            SecurityContextRepository contexts, AccountSessionDirectory accounts, AuthenticationAuditService audit, Clock clock,
            @Value("${shg.security.absolute-session-timeout:PT8H}") String maximumAge) throws Exception {
        http.csrf(csrf -> csrf.csrfTokenRepository(tokens));
        http.securityContext(security -> security.securityContextRepository(contexts).requireExplicitSave(true));
        http.requestCache(cache -> cache.disable());
        http.authorizeHttpRequests(requests -> requests
                .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/password-resets").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/notifications", "/api/v1/dashboard/notification-summary").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/v1/dashboard/operations", "/api/v1/reports/loans", "/api/v1/reports/payments").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/v1/reports/loans/exports", "/api/v1/reports/payments/exports").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/v1/notifications/*/read").authenticated()
                .requestMatchers("/api/v1/auth/me", "/api/v1/auth/capabilities", "/api/v1/auth/password-changes",
                        "/api/v1/users", "/api/v1/users/**", "/api/v1/roles", "/api/v1/roles/**", "/api/v1/permissions",
                        "/api/v1/geographical-units", "/api/v1/geographical-units/**",
                        "/api/v1/groups", "/api/v1/groups/**", "/api/v1/members", "/api/v1/members/**",
                        "/api/v1/banks", "/api/v1/banks/**", "/api/v1/branches/**", "/api/v1/loans", "/api/v1/loans/**",
                        "/api/v1/repayment-drafts", "/api/v1/repayment-drafts/**",
                        "/api/v1/repayment-submissions", "/api/v1/repayment-submissions/**").authenticated()
                .anyRequest().denyAll());
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, error) -> SecurityProblems.write(response, 401, "AUTHENTICATION_REQUIRED"))
                .accessDeniedHandler((request, response, error) -> SecurityProblems.write(response, 403, "ACCESS_DENIED")));
        http.logout(logout -> logout.logoutUrl("/api/v1/auth/logout")
                .deleteCookies("__Host-SHGSESSION")
                .logoutSuccessHandler((request, response, authentication) -> {
                    if (authentication != null && authentication.getPrincipal() instanceof SessionIdentity identity) {
                        try { audit.logout(identity.userId()); }
                        catch (RuntimeException unavailable) {
                            org.slf4j.LoggerFactory.getLogger(FoundationSecurityConfiguration.class).error("Logout audit could not be recorded");
                        }
                    }
                    response.setStatus(204);
                }));
        Duration age = Duration.parse(maximumAge);
        if (age.isNegative() || age.isZero()) { throw new IllegalArgumentException("Session maximum age must be positive"); }
        http.addFilterAfter(new SessionRevocationFilter(accounts, clock, age), SecurityContextHolderFilter.class);
        return http.build();
    }
}
