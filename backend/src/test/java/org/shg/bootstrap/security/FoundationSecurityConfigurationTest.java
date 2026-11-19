package org.shg.bootstrap.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.shg.authentication.api.SessionController;
import org.shg.authentication.service.AccountSessionDirectory;
import org.shg.authentication.service.DatabaseUserDetailsService;
import org.shg.authentication.service.LoginRateLimiter;
import org.shg.authentication.service.SessionAuthenticationService;
import org.shg.bootstrap.TimeConfiguration;
import org.shg.audit.service.AuthenticationAuditService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.csrf.CsrfFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SessionController.class)
@Import({FoundationSecurityConfiguration.class, TimeConfiguration.class})
class FoundationSecurityConfigurationTest {
    @MockitoBean DatabaseUserDetailsService users;
    @MockitoBean AccountSessionDirectory accounts;
    @MockitoBean LoginRateLimiter limiter;
    @MockitoBean SessionAuthenticationService authentication;
    @MockitoBean AuthenticationAuditService audit;
    @Autowired
    private MockMvc mvc;

    @Autowired
    private FilterChainProxy securityFilters;

    @Test
    void csrfProtectionRemainsInstalled() {
        assertThat(securityFilters.getFilters("/api/v1/repayments"))
                .anyMatch(CsrfFilter.class::isInstance);
    }

    @Test
    void anonymousRequestsCannotAccessApplicationRoutes() throws Exception {
        mvc.perform(get("/api/v1/loans")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void roleNameDoesNotBypassTheFoundationDenyPolicy() throws Exception {
        mvc.perform(get("/api/v1/repayments")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/repayments").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void unsafeRequestsWithoutCsrfAreRejected() throws Exception {
        mvc.perform(post("/api/v1/repayments")).andExpect(status().isForbidden());
    }
}
