package org.shg.approval.repository;

import java.util.UUID;
import org.shg.approval.api.PaymentApprovalController.*;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.error.ApiException;
import org.shg.submissions.contract.SubmissionApprovalDirectory.Source;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentApprovalRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public PaymentApprovalRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public UUID insert(Context context,Source source,Decide body) {
        UUID id=UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_approvals(id,submission_id,loan_id,revision_id,verification_id,plan_id,verdict,draft_version,plan_revision,
                    bank_allocation_confirmed,advance_approved,decided_by,decided_at,reason)
                VALUES (:id,:submission,:loan,:revision,:verification,:plan,:verdict,:version,:planRevision,:bank,:advance,:actorId,:now,:reason)
                """,context.parameters().addValue("id",id).addValue("submission",source.id()).addValue("loan",source.loanId()).addValue("revision",source.revisionId())
                .addValue("verification",source.verificationId()).addValue("plan",body.planId()).addValue("verdict",body.verdict().name()).addValue("version",body.expectedDraftVersion())
                .addValue("planRevision",body.expectedPlanRevision()).addValue("bank",body.bankAllocationConfirmed()).addValue("advance",body.advanceApproved()).addValue("reason",body.reason()));
        return id;
    }
    public Decision get(Context context,UUID submission) {
        return jdbc.query("SELECT * FROM payment_approvals WHERE submission_id=:submission",context.parameters().addValue("submission",submission),(rs,n)->new Decision(
                rs.getObject("id",UUID.class),submission,rs.getObject("plan_id",UUID.class),rs.getString("verdict"),rs.getObject("decided_by",UUID.class),
                rs.getTimestamp("decided_at").toInstant(),rs.getString("reason"),rs.getBoolean("bank_allocation_confirmed"),rs.getBoolean("advance_approved")))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
}
