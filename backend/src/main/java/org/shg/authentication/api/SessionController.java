package org.shg.authentication.api;

import java.time.Clock;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.shg.shared.security.SessionIdentity;
import org.shg.authentication.service.AccountSessionDirectory;
import org.shg.authentication.service.LoginRateLimiter;
import org.shg.authentication.service.SessionAuthenticationService;
import org.shg.shared.error.ApiException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class SessionController {
    public record LoginRequest(@NotBlank @Size(max = 150) String login, @NotBlank @Size(max = 200) String password) {
        @Override public String toString() { return "LoginRequest[redacted]"; }
    }
    public record CsrfResponse(String headerName, String token) { }
    public record MeResponse(java.util.UUID id, String login, boolean passwordChangeRequired) { }
    private final SessionAuthenticationService authentication;
    private final LoginRateLimiter rateLimiter;
    private final AccountSessionDirectory accounts;
    private final SessionAuthenticationStrategy strategy;
    private final SecurityContextRepository contexts;
    private final Clock clock;
    public SessionController(SessionAuthenticationService authentication, LoginRateLimiter rateLimiter,
                             AccountSessionDirectory accounts, SessionAuthenticationStrategy strategy,
                             SecurityContextRepository contexts, Clock clock) {
        this.authentication = authentication; this.rateLimiter = rateLimiter; this.accounts = accounts;
        this.strategy = strategy; this.contexts = contexts; this.clock = clock;
    }
    @GetMapping("/csrf")
    ResponseEntity<CsrfResponse> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new CsrfResponse(token.getHeaderName(), token.getToken()));
    }
    @PostMapping("/login")
    MeResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof UsernamePasswordAuthenticationToken current
                && current.isAuthenticated()) { throw ApiException.denied(); }
        if (!rateLimiter.allow(body.login(), request.getRemoteAddr())) {
            response.setHeader("Retry-After", "300");
            throw new ApiException(429, "LOGIN_RATE_LIMIT", "Too many login attempts. Try again later.");
        }
        SessionIdentity identity = authentication.authenticate(body.login(), body.password());
        var authenticated = UsernamePasswordAuthenticationToken.authenticated(identity, null, List.of());
        strategy.onAuthentication(authenticated, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authenticated);
        SecurityContextHolder.setContext(context);
        request.getSession().setAttribute("SHG_AUTHENTICATED_AT", clock.instant());
        contexts.saveContext(context, request, response);
        return me(authenticated);
    }
    @GetMapping("/me")
    MeResponse me(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionIdentity identity)) {
            throw new ApiException(401, "AUTHENTICATION_REQUIRED", "Authentication is required.");
        }
        var state = accounts.find(identity.userId()).orElseThrow(ApiException::missing);
        return new MeResponse(identity.userId(), identity.login(), state.mustChangePassword());
    }
}
