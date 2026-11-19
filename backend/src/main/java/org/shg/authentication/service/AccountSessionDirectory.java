package org.shg.authentication.service;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fresh scalar lookup for revocation checks; no persistence-context identity cache. */
@Service
public class AccountSessionDirectory {
    public record State(boolean active, long authorizationVersion, boolean mustChangePassword) { }
    private final JdbcTemplate jdbc;

    public AccountSessionDirectory(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public Optional<State> find(UUID userId) {
        return jdbc.query("SELECT active, authorization_version, must_change_password FROM users WHERE id = ?",
                (rs, row) -> new State(rs.getBoolean(1), rs.getLong(2), rs.getBoolean(3)), userId).stream().findFirst();
    }
}
