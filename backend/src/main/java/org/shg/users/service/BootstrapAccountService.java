package org.shg.users.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import java.util.Set;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.domain.Permission;
import org.shg.shared.error.ApiException;
import org.shg.shared.security.PasswordRules;
import org.shg.users.api.AccountResponse;
import org.shg.users.domain.UserAccount;
import org.shg.users.repository.UserAccountRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Invoked only by the local bootstrap runner, never an HTTP controller. */
@Service
public class BootstrapAccountService {
    private final UserAccountRepository users;
    private final JdbcTemplate jdbc;
    private final AdministrationGuard guard;
    private final PasswordEncoder passwords;
    private final AuditWriter audit;
    private final Clock clock;
    public BootstrapAccountService(UserAccountRepository users, JdbcTemplate jdbc, AdministrationGuard guard,
            PasswordEncoder passwords, AuditWriter audit, Clock clock) {
        this.users = users; this.jdbc = jdbc; this.guard = guard; this.passwords = passwords; this.audit = audit; this.clock = clock;
    }
    @Transactional
    public AccountResponse initialize(String login, String password, Set<Permission> additionalPermissions) {
        guard.lock();
        if (!Integer.valueOf(0).equals(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class))) {
            throw new ApiException(409, "BOOTSTRAP_CLOSED", "Account bootstrap is only available on an empty user register.");
        }
        PasswordRules.validateNewPassword(password);
        var user = users.save(UserAccount.create(PasswordRules.normalizeLogin(login), passwords.encode(password), clock.instant()));
        users.flush();
        UUID role = UUID.fromString("00000000-0000-0000-0000-000000000001");
        var initial = java.util.EnumSet.of(Permission.USER_MANAGE, Permission.ROLE_MANAGE, Permission.GROUP_ASSIGN);
        initial.addAll(additionalPermissions);
        // Additional rights must be explicitly selected by the local operator; the default is administration only.
        for (Permission permission : initial) {
            jdbc.update("INSERT INTO role_permissions(role_id, permission_code) VALUES (?, ?) ON CONFLICT DO NOTHING", role, permission.name());
        }
        UUID grant = UUID.randomUUID();
        jdbc.update("INSERT INTO user_roles(id, user_id, role_id, valid_from, granted_by) VALUES (?, ?, ?, ?, ?)",
                grant, user.getId(), role, Timestamp.from(clock.instant()), user.getId());
        jdbc.update("INSERT INTO user_organization_assignments(id, user_role_id, valid_from, granted_by) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), grant, Timestamp.from(clock.instant()), user.getId());
        audit.append(user.getId(), "ADMIN_BOOTSTRAPPED", "USER", user.getId(), "One-time local account initialization");
        return AccountResponse.from(user);
    }
}
