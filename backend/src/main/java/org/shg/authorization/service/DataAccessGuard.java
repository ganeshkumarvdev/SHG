package org.shg.authorization.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.shg.shared.error.ApiException;
import org.shg.shared.security.SessionIdentity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DataAccessGuard {
    public record Context(SessionIdentity actor, Instant now, LocalDate today) {
        public MapSqlParameterSource parameters() {
            return new MapSqlParameterSource("actorId", actor.userId()).addValue("now", Timestamp.from(now)).addValue("today", today);
        }
    }
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ZoneId businessZone;
    public DataAccessGuard(JdbcTemplate jdbc, Clock clock, @Value("${shg.business-zone:Asia/Kolkata}") String zone) {
        this.jdbc = jdbc; this.clock = clock; this.businessZone = ZoneId.of(zone);
    }
    @Transactional(propagation = Propagation.MANDATORY)
    public Context current(boolean mutation) {
        // Shared read locks serialize permission-sensitive reads against all privileged writes.
        jdbc.queryForObject("SELECT id FROM security_policy_lock WHERE id = 1 " + (mutation ? "FOR UPDATE" : "FOR SHARE"), Integer.class);
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionIdentity identity)) {
            throw new ApiException(401, "AUTHENTICATION_REQUIRED", "Authentication is required.");
        }
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM users WHERE id = ? AND active AND NOT must_change_password AND authorization_version = ?)
                """, Boolean.class, identity.userId(), identity.authorizationVersion()))) { throw ApiException.denied(); }
        return new Context(identity, clock.instant(), LocalDate.now(clock.withZone(businessZone)));
    }
}
