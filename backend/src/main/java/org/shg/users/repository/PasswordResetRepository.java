package org.shg.users.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PasswordResetRepository {
    public record Grant(UUID id,UUID user,long userVersion,long userAuthorizationVersion,UUID issuer,long issuerAuthorizationVersion,Instant expiresAt,boolean ended) {
        @Override public String toString() { return "Grant[redacted]"; }
    }
    private final JdbcTemplate jdbc;
    public PasswordResetRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Grant byHash(String hash) { return jdbc.query("SELECT g.*,EXISTS(SELECT 1 FROM password_reset_endings e WHERE e.grant_id=g.id) AS ended FROM password_reset_grants g WHERE token_hash=?",
            (rs,n)->new Grant(rs.getObject("id",UUID.class),rs.getObject("user_id",UUID.class),rs.getLong("user_version"),rs.getLong("user_authorization_version"),rs.getObject("issued_by",UUID.class),rs.getLong("issuer_authorization_version"),rs.getTimestamp("expires_at").toInstant(),rs.getBoolean("ended")),hash).stream().findFirst().orElse(null); }
    public void supersede(UUID user,UUID actor,Instant now) {
        jdbc.update("INSERT INTO password_reset_endings(grant_id,outcome,ended_by,ended_at) SELECT g.id,'REVOKED',?,? FROM password_reset_grants g WHERE g.user_id=? AND NOT EXISTS(SELECT 1 FROM password_reset_endings e WHERE e.grant_id=g.id)",actor,Timestamp.from(now),user);
    }
    public void insert(UUID id,UUID user,String hash,long version,long authorizationVersion,UUID issuer,long issuerVersion,Instant now,Instant expires,String reason) {
        jdbc.update("INSERT INTO password_reset_grants(id,user_id,token_hash,user_version,user_authorization_version,issued_by,issuer_authorization_version,issued_at,expires_at,reason) VALUES(?,?,?,?,?,?,?,?,?,?)",
                id,user,hash,version,authorizationVersion,issuer,issuerVersion,Timestamp.from(now),Timestamp.from(expires),reason);
    }
    public boolean revoke(UUID user,UUID grant,UUID actor,Instant now) {
        return jdbc.update("INSERT INTO password_reset_endings(grant_id,outcome,ended_by,ended_at) SELECT id,'REVOKED',?,? FROM password_reset_grants WHERE id=? AND user_id=? ON CONFLICT(grant_id) DO NOTHING",actor,Timestamp.from(now),grant,user)==1;
    }
    public void redeemed(UUID grant,UUID user,Instant now) { jdbc.update("INSERT INTO password_reset_endings(grant_id,outcome,ended_by,ended_at) VALUES(?,'REDEEMED',?,?)",grant,user,Timestamp.from(now)); }
}
