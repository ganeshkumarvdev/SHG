package org.shg.users.service;

import org.shg.audit.service.AuditWriter;
import org.shg.shared.security.SessionIdentity;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.shared.error.ApiException;
import org.shg.shared.security.PasswordRules;
import org.shg.users.repository.UserAccountRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordChangeService {
    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final AdministrationGuard guard;
    private final AuditWriter audit;
    public PasswordChangeService(UserAccountRepository users, PasswordEncoder passwords, AdministrationGuard guard, AuditWriter audit) {
        this.users = users; this.passwords = passwords; this.guard = guard; this.audit = audit;
    }
    @Transactional
    public void change(String currentPassword, String newPassword) {
        guard.lock();
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionIdentity identity)) { throw ApiException.denied(); }
        var user = users.findById(identity.userId()).orElseThrow(ApiException::missing);
        if (!user.isActive() || user.getAuthorizationVersion() != identity.authorizationVersion()
                || !passwords.matches(currentPassword, user.getPasswordHash())) {
            throw new ApiException(401, "AUTHENTICATION_FAILED", "Authentication failed.");
        }
        PasswordRules.validateNewPassword(newPassword);
        if (passwords.matches(newPassword, user.getPasswordHash())) {
            throw new ApiException(400, "PASSWORD_REUSE", "Choose a different password.");
        }
        user.changePassword(passwords.encode(newPassword));
        users.save(user);
        users.flush();
        audit.append(user.getId(), "PASSWORD_CHANGED", "USER", user.getId(), "Account owner changed password");
    }
}
