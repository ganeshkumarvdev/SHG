package org.shg.users.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.shg.shared.security.SessionIdentity;
import org.shg.authentication.service.LoginRateLimiter;
import org.shg.shared.error.ApiException;
import org.shg.users.service.PasswordChangeService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PasswordChangeController {
    public record ChangeRequest(@NotBlank @Size(max = 200) String currentPassword,
                                @NotBlank @Size(max = 200) String newPassword) {
        @Override public String toString() { return "ChangeRequest[redacted]"; }
    }
    private final PasswordChangeService changes;
    private final LoginRateLimiter limiter;
    public PasswordChangeController(PasswordChangeService changes, LoginRateLimiter limiter) { this.changes = changes; this.limiter = limiter; }

    @PostMapping("/api/v1/auth/password-changes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@Valid @RequestBody ChangeRequest body, HttpServletRequest request, Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof SessionIdentity identity)) { throw ApiException.denied(); }
        if (!limiter.allow("change:" + identity.login(), request.getRemoteAddr())) {
            throw new ApiException(429, "LOGIN_RATE_LIMIT", "Too many attempts. Try again later.");
        }
        changes.change(body.currentPassword(), body.newPassword());
        request.getSession().invalidate();
        SecurityContextHolder.clearContext();
    }
}
