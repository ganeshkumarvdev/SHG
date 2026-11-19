package org.shg.shared.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Replays only after the calling service reauthorizes the current actor and resource. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class IdempotencyStore {
    private final JdbcTemplate jdbc;
    private final JsonMapper json = JsonMapper.builder().build();
    public IdempotencyStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public <T> Optional<T> replay(UUID actor, String operation, String key, Object request, Class<T> resultType) {
        validKey(key);
        var rows = jdbc.query("SELECT request_hash, result_json FROM idempotency_records WHERE actor_id = ? AND operation = ? AND request_key = ?",
                (rs, row) -> new String[] {rs.getString(1), rs.getString(2)}, actor, operation, key);
        if (rows.isEmpty()) { return Optional.empty(); }
        if (!rows.get(0)[0].equals(hash(request))) {
            throw new ApiException(409, "IDEMPOTENCY_CONFLICT", "That request key was already used with different data.");
        }
        return Optional.of(json.readValue(rows.get(0)[1], resultType));
    }
    public void complete(UUID actor, String operation, String key, Object request, Object result) {
        validKey(key);
        jdbc.update("INSERT INTO idempotency_records(actor_id, operation, request_key, request_hash, result_json) VALUES (?, ?, ?, ?, ?)",
                actor, operation, key, hash(request), json.writeValueAsString(result));
    }
    private static void validKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{8,128}")) { throw new IllegalArgumentException("A valid Idempotency-Key is required"); }
    }
    private String hash(Object request) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(request).getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
}
