package org.shg.users.api;

import java.time.Instant;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.users.service.PasswordRecoveryService;
import org.shg.authentication.service.PasswordResetRateLimiter;
import org.shg.shared.error.ApiException;
import org.springframework.http.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class PasswordRecoveryController {
    public record Issue(@NotNull @Min(0) Long expectedVersion,@NotBlank @Size(max=200) String currentPassword,@NotBlank @Size(max=1000) String reason) {
        @Override public String toString() { return "Issue[redacted]"; }
    }
    public record Issued(UUID grantId,String token,Instant expiresAt) {
        @Override public String toString() { return "Issued[redacted]"; }
    }
    public record Redeem(@NotBlank @Size(max=128) String token,@NotBlank @Size(max=200) String newPassword) {
        @Override public String toString() { return "Redeem[redacted]"; }
    }
    private final PasswordRecoveryService recovery;
    private final PasswordResetRateLimiter rate;
    public PasswordRecoveryController(PasswordRecoveryService recovery,PasswordResetRateLimiter rate) { this.recovery=recovery;this.rate=rate; }
    private void limit(String purpose,String key,HttpServletRequest request) {
        if(!rate.allow(purpose,key,request.getRemoteAddr())) { throw new ApiException(429,"PASSWORD_RESET_RATE_LIMIT","Too many recovery attempts. Try again later."); }
    }
    @PostMapping("/users/{user}/password-reset-grants") ResponseEntity<Issued> issue(@PathVariable UUID user,@Valid @RequestBody Issue body,HttpServletRequest request) {
        limit("issue",request.getUserPrincipal().getName(),request);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).header("Pragma","no-cache").body(recovery.issue(user,body));
    }
    @PostMapping("/users/{user}/password-reset-grants/{grant}/revocation") ResponseEntity<Void> revoke(@PathVariable UUID user,@PathVariable UUID grant,@Valid @RequestBody Issue body,HttpServletRequest request) {
        limit("issue",request.getUserPrincipal().getName(),request);recovery.revoke(user,grant,body);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @PostMapping("/auth/password-resets") ResponseEntity<Void> redeem(@Valid @RequestBody Redeem body,HttpServletRequest request) {
        limit("redeem",body.token(),request);recovery.redeem(body);
        var session=request.getSession(false);if(session!=null) { session.invalidate(); }SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
