package org.shg.authentication.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginRateLimiter {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final int accountLimit;
    private final int addressLimit;
    public LoginRateLimiter(JdbcTemplate jdbc, Clock clock,
                            @Value("${shg.security.login-account-limit:10}") int accountLimit,
                            @Value("${shg.security.login-address-limit:100}") int addressLimit) {
        if (accountLimit < 1 || addressLimit < 1) { throw new IllegalArgumentException("Login limits must be positive"); }
        this.jdbc = jdbc; this.clock = clock; this.accountLimit = accountLimit; this.addressLimit = addressLimit;
    }
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean allow(String login, String remoteAddress) {
        var limits = new TreeMap<String, Integer>();
        limits.put(hash("account:" + login.toLowerCase(Locale.ROOT)), accountLimit);
        limits.put(hash("address:" + remoteAddress), addressLimit);
        boolean allowed = true;
        var now = clock.instant();
        jdbc.update("DELETE FROM login_rate_buckets WHERE window_start < ?", Timestamp.from(now.minus(Duration.ofDays(1))));
        for (Map.Entry<String, Integer> entry : limits.entrySet()) {
            Integer attempts = jdbc.queryForObject("""
                    INSERT INTO login_rate_buckets(key_hash, window_start, attempts) VALUES (?, ?, 1)
                    ON CONFLICT (key_hash) DO UPDATE SET
                      attempts = CASE WHEN login_rate_buckets.window_start <= ? THEN 1
                                      ELSE LEAST(login_rate_buckets.attempts + 1, ?) END,
                      window_start = CASE WHEN login_rate_buckets.window_start <= ? THEN EXCLUDED.window_start
                                          ELSE login_rate_buckets.window_start END
                    RETURNING attempts
                    """, Integer.class, entry.getKey(), Timestamp.from(now), Timestamp.from(now.minusSeconds(300)),
                    entry.getValue() + 1, Timestamp.from(now.minusSeconds(300)));
            allowed &= attempts != null && attempts <= entry.getValue();
        }
        return allowed;
    }
    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
}
