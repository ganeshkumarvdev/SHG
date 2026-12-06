package org.shg.authentication.service;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetRateLimiter {
    private final JdbcTemplate jdbc;private final Clock clock;private final int keyLimit;private final int addressLimit;
    public PasswordResetRateLimiter(JdbcTemplate jdbc,Clock clock,@Value("${shg.security.reset-key-limit:5}") int keyLimit,@Value("${shg.security.reset-address-limit:20}") int addressLimit) {
        if(keyLimit<1 || addressLimit<1) { throw new IllegalArgumentException("Recovery limits must be positive"); }this.jdbc=jdbc;this.clock=clock;this.keyLimit=keyLimit;this.addressLimit=addressLimit;
    }
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public boolean allow(String purpose,String key,String address) {
        var limits=new TreeMap<String,Integer>();limits.put(hash("recovery:"+purpose+":key:"+key),keyLimit);limits.put(hash("recovery:"+purpose+":address:"+address),addressLimit);
        var now=clock.instant();jdbc.update("DELETE FROM login_rate_buckets WHERE window_start<?",Timestamp.from(now.minusSeconds(86400)));boolean allowed=true;
        for(var entry:limits.entrySet()) {
            int attempts=jdbc.queryForObject("""
                    INSERT INTO login_rate_buckets(key_hash,window_start,attempts) VALUES(?,?,1)
                    ON CONFLICT(key_hash) DO UPDATE SET attempts=CASE WHEN login_rate_buckets.window_start<=? THEN 1 ELSE LEAST(login_rate_buckets.attempts+1,?) END,
                      window_start=CASE WHEN login_rate_buckets.window_start<=? THEN EXCLUDED.window_start ELSE login_rate_buckets.window_start END RETURNING attempts
                    """,Integer.class,entry.getKey(),Timestamp.from(now),Timestamp.from(now.minusSeconds(300)),entry.getValue()+1,Timestamp.from(now.minusSeconds(300)));
            allowed &= attempts<=entry.getValue();
        }return allowed;
    }
    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
