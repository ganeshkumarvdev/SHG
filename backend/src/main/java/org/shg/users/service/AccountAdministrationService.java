package org.shg.users.service;

import java.time.Clock;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.shared.error.ApiException;
import org.shg.shared.security.PasswordRules;
import org.shg.users.api.AccountResponse;
import org.shg.users.domain.UserAccount;
import org.shg.users.repository.UserAccountRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AccountAdministrationService {
    private final UserAccountRepository users;
    private final AdministrationGuard guard;
    private final PasswordEncoder passwords;
    private final AuditWriter audit;
    private final Clock clock;
    public AccountAdministrationService(UserAccountRepository users, AdministrationGuard guard,
            PasswordEncoder passwords, AuditWriter audit, Clock clock) {
        this.users = users; this.guard = guard; this.passwords = passwords; this.audit = audit; this.clock = clock;
    }
    @Transactional(readOnly = true)
    public Page<AccountResponse> list(int page, int size) {
        guard.require("USER_MANAGE", false);
        return users.findAll(PageRequest.of(page, size, Sort.by("loginNormalized").and(Sort.by("id")))).map(AccountResponse::from);
    }
    @Transactional(readOnly = true)
    public AccountResponse get(UUID id) {
        guard.require("USER_MANAGE", false);
        return AccountResponse.from(users.findById(id).orElseThrow(ApiException::missing));
    }
    public AccountResponse create(String login, String temporaryPassword, String reason) {
        var actor = guard.require("USER_MANAGE", true);
        PasswordRules.validateNewPassword(temporaryPassword);
        var user = users.save(UserAccount.create(PasswordRules.normalizeLogin(login), passwords.encode(temporaryPassword), clock.instant()));
        users.flush();
        audit.append(actor.userId(), "USER_CREATED", "USER", user.getId(), reason);
        return AccountResponse.from(user);
    }
    public AccountResponse setActive(UUID id, boolean active, long expectedVersion, String reason) {
        var actor = guard.require("USER_MANAGE", true);
        if (actor.userId().equals(id)) { throw ApiException.denied(); }
        guard.requireUserDelegationCeiling(actor.userId(), id);
        var user = users.findById(id).orElseThrow(ApiException::missing);
        if (user.getVersion() != expectedVersion) { throw ApiException.conflict(); }
        boolean before = user.isActive();
        user.setActive(active);
        users.save(user);
        users.flush();
        guard.protectLastAdministrator();
        audit.appendChange(actor.userId(), active ? "USER_ACTIVATED" : "USER_DEACTIVATED", "USER", id, reason,
                java.util.Map.of("beforeActive", before, "afterActive", active));
        return AccountResponse.from(user);
    }
}
