package org.shg.verification.repository;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class VerificationRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public VerificationRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void insert(Context context,UUID id,UUID submission,String verdict,String reason) {
        jdbc.update("INSERT INTO payment_verifications(id,submission_id,verdict,reviewed_by,reviewed_at,reason) VALUES (:id,:submission,:verdict,:actorId,:now,:reason)",
                context.parameters().addValue("id",id).addValue("submission",submission).addValue("verdict",verdict).addValue("reason",reason));
    }
}
