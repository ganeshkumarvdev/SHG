package org.shg.authorization.service;

import java.time.*;
import org.shg.authorization.service.DataAccessGuard.Context;
import java.util.UUID;
import org.shg.shared.security.SessionIdentity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Revalidates an explicit retained delegation; does not establish a browser or thread-local identity. */
@Service @Transactional(propagation=Propagation.MANDATORY)
public class ReminderDelegationGuard {
    private final AdministrationGuard administration;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ZoneId zone;
    public ReminderDelegationGuard(AdministrationGuard administration,JdbcTemplate jdbc,Clock clock,@Value("${shg.business-zone:Asia/Kolkata}") String zone) {
        this.administration=administration;this.jdbc=jdbc;this.clock=clock;this.zone=ZoneId.of(zone);
    }
    public void lock() { administration.lock(); }
    public Context context(UUID owner,long authorizationVersion) {
        return new Context(new SessionIdentity(owner,"scheduled-reminder-delegation",authorizationVersion),clock.instant(),LocalDate.now(clock.withZone(zone)));
    }
    public boolean authorized(Context context) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM users WHERE id=? AND active AND NOT must_change_password AND authorization_version=?)",
                Boolean.class,context.actor().userId(),context.actor().authorizationVersion()))
                && administration.organizationPermissions(context.actor().userId()).contains("REMINDER_SEND");
    }
}
