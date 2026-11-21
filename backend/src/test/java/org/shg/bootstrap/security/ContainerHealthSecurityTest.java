package org.shg.bootstrap.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers=ContainerHealthSecurityTest.HealthController.class)
@ActiveProfiles("container")
@Import({ContainerHealthSecurityConfiguration.class, ContainerHealthSecurityTest.DenyOthers.class,
        ContainerHealthSecurityTest.HealthController.class})
class ContainerHealthSecurityTest {
    @Autowired MockMvc mvc;
    @RestController static class HealthController {
        @GetMapping({"/actuator/health", "/actuator/health/readiness", "/actuator/health/liveness"})
        String health() { return "UP"; }
    }
    @TestConfiguration(proxyBeanMethods=false) static class DenyOthers {
        @Bean @Order(1) SecurityFilterChain denied(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().denyAll()).build();
        }
    }
    @Test void loopbackManagementPortCanReadMinimalHealth() throws Exception {
        mvc.perform(get("/actuator/health/readiness").with(request -> { request.setLocalPort(9090); return request; }))
                .andExpect(status().isOk()).andExpect(content().string("UP"));
    }
    @Test void applicationPortCannotUseTheManagementException() throws Exception {
        mvc.perform(get("/actuator/health/readiness").with(request -> { request.setLocalPort(8080); return request; }))
                .andExpect(status().isForbidden());
    }
    @Test void managementExceptionDoesNotPermitOtherPaths() throws Exception {
        mvc.perform(get("/actuator/health/components").with(request -> { request.setLocalPort(9090); return request; }))
                .andExpect(status().isForbidden());
    }
    @Test void unsafeHealthRequestsAreDenied() throws Exception {
        mvc.perform(post("/actuator/health").with(request -> { request.setLocalPort(9090); return request; }))
                .andExpect(status().isForbidden());
    }
}
