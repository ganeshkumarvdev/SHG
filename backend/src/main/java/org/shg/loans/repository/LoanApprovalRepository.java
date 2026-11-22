package org.shg.loans.repository;

import java.time.LocalDate;
import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.api.LoanApprovalController.*;
import org.shg.loans.domain.AllocationMode;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LoanApprovalRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public LoanApprovalRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Setting insertSetting(Context context,UUID loan,AllocationMode mode,String reason) {
        UUID id=UUID.randomUUID();
        int revision=jdbc.queryForObject("SELECT coalesce(max(revision),0)+1 FROM loan_allocation_settings WHERE loan_id=:loan",context.parameters().addValue("loan",loan),Integer.class);
        jdbc.update("INSERT INTO loan_allocation_settings(id,loan_id,revision,mode,selected_by,selected_at,reason) VALUES (:id,:loan,:revision,:mode,:actorId,:now,:reason)",
                context.parameters().addValue("id",id).addValue("loan",loan).addValue("revision",revision).addValue("mode",mode.name()).addValue("reason",reason));
        return new Setting(id,loan,revision,mode,mode==AllocationMode.MANUAL?"MANUAL_INPUT_REQUIRED":"RULES_UNCONFIRMED",context.actor().userId(),context.now(),reason);
    }
    public long bump(Context context,UUID loan) {
        return jdbc.queryForObject("UPDATE shg_loans SET version=version+1 WHERE id=:loan RETURNING version",context.parameters().addValue("loan",loan),Long.class);
    }
    public PageResponse<Setting> settings(Context context,UUID loan,int page,int size) {
        var params=context.parameters().addValue("loan",loan).addValue("size",size).addValue("offset",(long)page*size);
        var items=jdbc.query("SELECT * FROM loan_allocation_settings WHERE loan_id=:loan ORDER BY revision DESC LIMIT :size OFFSET :offset",params,(rs,n)->{
            AllocationMode mode=AllocationMode.valueOf(rs.getString("mode"));
            return new Setting(rs.getObject("id",UUID.class),loan,rs.getInt("revision"),mode,mode==AllocationMode.MANUAL?"MANUAL_INPUT_REQUIRED":"RULES_UNCONFIRMED",
                    rs.getObject("selected_by",UUID.class),rs.getTimestamp("selected_at").toInstant(),rs.getString("reason"));
        });
        return new PageResponse<>(items,page,size,jdbc.queryForObject("SELECT count(*) FROM loan_allocation_settings WHERE loan_id=:loan",params,Long.class));
    }
    public void requireApprovable(Context context,UUID loan,Approve body) {
        var params=context.parameters().addValue("loan",loan).addValue("terms",body.termsVersionId()).addValue("schedule",body.scheduleVersionId()).addValue("setting",body.allocationSettingId());
        var modes=jdbc.query("""
                SELECT a.mode FROM shg_loans l JOIN loan_term_versions t ON t.loan_id=l.id AND t.id=l.latest_terms_id
                JOIN loan_schedule_versions s ON s.loan_id=l.id AND s.id=l.latest_schedule_id AND s.terms_version_id=t.id
                JOIN loan_allocation_settings a ON a.loan_id=l.id
                WHERE l.id=:loan AND t.id=:terms AND s.id=:schedule AND a.id=:setting
                  AND a.revision=(SELECT max(revision) FROM loan_allocation_settings WHERE loan_id=l.id)
                  AND t.effective_from<=:today AND s.effective_from<=:today
                  AND EXISTS(SELECT 1 FROM loan_schedules e WHERE e.schedule_version_id=s.id)
                """,params,(rs,n)->rs.getString(1));
        if(modes.isEmpty()) { throw new ApiException(409,"LOAN_APPROVAL_CONTEXT_INVALID","Select the current effective terms, schedule and allocation setting before approval."); }
        if(!"MANUAL".equals(modes.get(0))) { throw new ApiException(409,"AUTOMATIC_ALLOCATION_RULES_UNCONFIRMED","Automatic allocation rules must be confirmed before this loan can be activated."); }
    }
    public Activated activate(Context context,UUID loan,Approve body) {
        UUID id=UUID.randomUUID();
        jdbc.update("""
                INSERT INTO loan_approvals(id,loan_id,terms_version_id,schedule_version_id,allocation_setting_id,
                    approved_loan_version,approved_by,approved_at,approval_date,reason)
                VALUES (:id,:loan,:terms,:schedule,:setting,:version,:actorId,:now,:today,:reason)
                """,context.parameters().addValue("id",id).addValue("loan",loan).addValue("terms",body.termsVersionId())
                .addValue("schedule",body.scheduleVersionId()).addValue("setting",body.allocationSettingId()).addValue("version",body.expectedVersion()).addValue("reason",body.reason()));
        long version=jdbc.queryForObject("UPDATE shg_loans SET status='ACTIVE',version=version+1 WHERE id=:loan RETURNING version",context.parameters().addValue("loan",loan),Long.class);
        return new Activated(id,loan,version,"ACTIVE");
    }
    public UUID branch(Context context,UUID loan) { return jdbc.queryForObject("SELECT branch_id FROM shg_loans WHERE id=:loan",context.parameters().addValue("loan",loan),UUID.class); }
    public Approval approval(Context context,UUID loan) {
        return jdbc.query("SELECT * FROM loan_approvals WHERE loan_id=:loan",context.parameters().addValue("loan",loan),(rs,n)->new Approval(
                rs.getObject("id",UUID.class),loan,rs.getObject("terms_version_id",UUID.class),rs.getObject("schedule_version_id",UUID.class),
                rs.getObject("allocation_setting_id",UUID.class),rs.getLong("approved_loan_version"),rs.getObject("approved_by",UUID.class),
                rs.getTimestamp("approved_at").toInstant(),rs.getObject("approval_date",LocalDate.class),rs.getString("reason")))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
}
