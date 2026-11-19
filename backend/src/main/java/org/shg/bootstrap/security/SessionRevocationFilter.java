package org.shg.bootstrap.security;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.shg.shared.security.SessionIdentity;
import org.shg.authentication.service.AccountSessionDirectory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Installed only inside the security chain, not as a second servlet filter. */
final class SessionRevocationFilter extends OncePerRequestFilter {
    private static final Set<String> SETUP_ROUTES = Set.of("/api/v1/auth/me", "/api/v1/auth/csrf",
            "/api/v1/auth/password-changes", "/api/v1/auth/logout");
    private final AccountSessionDirectory accounts;
    private final Clock clock;
    private final Duration maximumAge;
    SessionRevocationFilter(AccountSessionDirectory accounts, Clock clock, Duration maximumAge) {
        this.accounts = accounts; this.clock = clock; this.maximumAge = maximumAge;
    }
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof SessionIdentity identity) {
            var session = request.getSession(false);
            var state = accounts.find(identity.userId());
            Object started = session == null ? null : session.getAttribute("SHG_AUTHENTICATED_AT");
            if (state.isEmpty() || !state.get().active()
                    || state.get().authorizationVersion() != identity.authorizationVersion()
                    || !(started instanceof Instant at) || !clock.instant().isBefore(at.plus(maximumAge))) {
                SecurityContextHolder.clearContext();
                if (session != null) {
                    try { session.invalidate(); } catch (IllegalStateException ignored) { /* A concurrent logout already invalidated it. */ }
                }
                SecurityProblems.write(response, 401, "SESSION_EXPIRED");
                return;
            }
            String path = request.getRequestURI().substring(request.getContextPath().length());
            if (state.get().mustChangePassword() && !SETUP_ROUTES.contains(path)) {
                SecurityProblems.write(response, 403, "PASSWORD_CHANGE_REQUIRED");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
