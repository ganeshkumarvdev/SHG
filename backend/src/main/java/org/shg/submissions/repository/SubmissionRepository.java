package org.shg.submissions.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.shg.attachments.contract.PaymentProofDirectory.Pin;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.submissions.api.SubmissionResponse.Decision;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SubmissionRepository {
    public record Row(UUID id,UUID draft,UUID loan,UUID revision,UUID submittedBy,Instant submittedAt,String status,
                      long draftVersion,boolean currentRequest,Decision decision) { }
    private static final String FROM=" FROM repayment_submissions s JOIN repayment_drafts d ON d.id=s.draft_id"
            + " JOIN shg_loans l ON l.id=s.loan_id JOIN shg_groups g ON g.id=l.group_id LEFT JOIN payment_verifications v ON v.submission_id=s.id LEFT JOIN payment_approvals a ON a.submission_id=s.id"
            + " LEFT JOIN financial_ledger_batches b ON b.approval_id=a.id LEFT JOIN financial_ledger_reversals z ON z.original_batch_id=b.id ";
    private static final String STATUS="CASE WHEN z.id IS NOT NULL THEN 'REVERSED' ELSE coalesce(a.verdict,v.verdict,'SUBMITTED') END";
    private static final String SELECT="SELECT s.*,d.version AS draft_version,(d.latest_submission_id=s.id) AS current_request,"
            + STATUS+" AS status,v.id AS decision_id,v.verdict,v.reviewed_by,v.reviewed_at,v.reason AS decision_reason";
    private static final String READ="("+ScopeSql.group("g","view")+" OR (s.submitted_by=:actorId AND "+ScopeSql.group("g","record")+"))";
    private final NamedParameterJdbcTemplate jdbc;
    public SubmissionRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static org.springframework.jdbc.core.namedparam.MapSqlParameterSource parameters(Context context) {
        return context.parameters().addValue("view","REPAYMENT_VIEW").addValue("record","REPAYMENT_RECORD");
    }
    private static Row row(ResultSet rs) throws SQLException {
        UUID decision=rs.getObject("decision_id",UUID.class);
        var review=decision==null?null:new Decision(decision,rs.getString("verdict"),rs.getObject("reviewed_by",UUID.class),
                rs.getTimestamp("reviewed_at").toInstant(),rs.getString("decision_reason"));
        return new Row(rs.getObject("id",UUID.class),rs.getObject("draft_id",UUID.class),rs.getObject("loan_id",UUID.class),
                rs.getObject("revision_id",UUID.class),rs.getObject("submitted_by",UUID.class),rs.getTimestamp("submitted_at").toInstant(),
                rs.getString("status"),rs.getLong("draft_version"),rs.getBoolean("current_request"),review);
    }
    public Row get(Context context,UUID id) {
        return jdbc.query(ScopeSql.TREE+SELECT+FROM+" WHERE s.id=:id AND "+READ,parameters(context).addValue("id",id),
                (rs,n)->row(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<UUID> ids(Context context,UUID draft,String status,int page,int size) {
        var params=parameters(context).addValue("size",size).addValue("offset",(long)page*size);
        String where=" WHERE "+READ;
        if(draft!=null) { where+=" AND s.draft_id=:draft"; params.addValue("draft",draft); }
        if(status!=null) { where+=" AND ("+STATUS+")=:status"; params.addValue("status",status); }
        return new PageResponse<>(jdbc.query(ScopeSql.TREE+"SELECT s.id"+FROM+where+" ORDER BY s.submitted_at DESC,s.id LIMIT :size OFFSET :offset",params,
                (rs,n)->rs.getObject(1,UUID.class)),page,size,jdbc.queryForObject(ScopeSql.TREE+"SELECT count(*)"+FROM+where,params,Long.class));
    }
    public void requirePermission(Context context,UUID id,String permission) {
        if(!hasPermission(context,id,permission)) { throw ApiException.missing(); }
    }
    public boolean hasPermission(Context context,UUID id,String permission) {
        return Boolean.TRUE.equals(jdbc.queryForObject(ScopeSql.TREE+"SELECT EXISTS(SELECT 1"+FROM+"WHERE s.id=:id AND "+ScopeSql.group("g","permission")+")",
                context.parameters().addValue("id",id).addValue("permission",permission),Boolean.class));
    }
    public boolean contributed(Context context,UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM repayment_submissions s JOIN repayment_drafts d ON d.id=s.draft_id
                  WHERE s.id=:id AND (s.submitted_by=:actorId OR d.created_by=:actorId OR EXISTS(
                    SELECT 1 FROM repayment_draft_revisions r WHERE r.draft_id=d.id AND r.created_by=:actorId)))
                """,context.parameters().addValue("id",id),Boolean.class));
    }
    public void insert(Context context,UUID id,UUID draft,UUID loan,UUID revision,String reason,List<Pin> proof) {
        jdbc.update("INSERT INTO repayment_submissions(id,draft_id,loan_id,revision_id,submitted_by,submitted_at,reason)"
                + " VALUES (:id,:draft,:loan,:revision,:actorId,:now,:reason)",context.parameters().addValue("id",id).addValue("draft",draft)
                .addValue("loan",loan).addValue("revision",revision).addValue("reason",reason));
        for(var pin:proof) {
            jdbc.update("INSERT INTO repayment_submission_evidence(submission_id,draft_id,revision_id,evidence_id,sha256) VALUES (:id,:draft,:revision,:file,:hash)",
                    context.parameters().addValue("id",id).addValue("draft",draft).addValue("revision",revision).addValue("file",pin.evidenceId()).addValue("hash",pin.sha256()));
        }
    }
    public List<Pin> proof(Context context,UUID id) {
        return jdbc.query("SELECT evidence_id,sha256 FROM repayment_submission_evidence WHERE submission_id=:id ORDER BY evidence_id",
                context.parameters().addValue("id",id),(rs,n)->new Pin(rs.getObject(1,UUID.class),rs.getString(2)));
    }
    public long submitted(Context context,UUID draft,UUID submission) {
        return jdbc.queryForObject("UPDATE repayment_drafts SET status='SUBMITTED',latest_submission_id=:submission,version=version+1 WHERE id=:draft RETURNING version",
                context.parameters().addValue("draft",draft).addValue("submission",submission),Long.class);
    }
    public void lockPending(Context context,Row row,long expectedVersion) {
        var states=jdbc.query("SELECT status,version,latest_submission_id FROM repayment_drafts WHERE id=:draft FOR UPDATE",
                context.parameters().addValue("draft",row.draft()),(rs,n)->"SUBMITTED".equals(rs.getString("status"))
                        && rs.getLong("version")==expectedVersion && row.id().equals(rs.getObject("latest_submission_id",UUID.class)));
        if(states.isEmpty() || !states.get(0)) { throw ApiException.conflict(); }
    }
    public void lockVerified(Context context,Row row,long expectedVersion) {
        var states=jdbc.query("SELECT status,version,latest_submission_id FROM repayment_drafts WHERE id=:draft FOR UPDATE",
                context.parameters().addValue("draft",row.draft()),(rs,n)->"VERIFIED".equals(rs.getString("status"))
                        && rs.getLong("version")==expectedVersion && row.id().equals(rs.getObject("latest_submission_id",UUID.class)));
        if(states.isEmpty() || !states.get(0)) { throw ApiException.conflict(); }
    }
    public long reviewed(Context context,UUID draft,String verdict) {
        return jdbc.queryForObject("UPDATE repayment_drafts SET status=:status,version=version+1 WHERE id=:draft RETURNING version",
                context.parameters().addValue("draft",draft).addValue("status",verdict),Long.class);
    }
}
