package org.shg.followups.repository;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.followups.api.FollowupController.*;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class FollowupRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public FollowupRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public int current(Context context,UUID loan,UUID id) {
        var values=context.parameters().addValue("loan",loan).addValue("id",id);
        Integer revision=jdbc.queryForObject("SELECT max(revision) FROM loan_followups WHERE loan_id=:loan AND id=:id",values,Integer.class);
        if(revision==null) { throw ApiException.missing(); } return revision;
    }
    public void insert(Context context,UUID loan,UUID group,UUID id,int revision,Body body) {
        jdbc.update("""
                INSERT INTO loan_followups(id,revision,loan_id,group_id,assigned_user_id,followup_date,method,outcome,remarks,
                  next_followup_date,no_payment_reported,recorded_by,recorded_at,reason)
                VALUES(:id,:revision,:loan,:group,:assigned,:date,:method,:outcome,:remarks,:next,:noPayment,:actorId,:now,:reason)
                """,context.parameters().addValue("id",id).addValue("revision",revision).addValue("loan",loan).addValue("group",group)
                .addValue("assigned",body.assignedUserId()).addValue("date",body.followupDate()).addValue("method",body.method())
                .addValue("outcome",body.outcome()).addValue("remarks",body.remarks()).addValue("next",body.nextFollowupDate())
                .addValue("noPayment",body.noPaymentReported()).addValue("reason",body.reason()));
    }
    public PageResponse<Entry> list(Context context,UUID loan,UUID id,int page,int size) {
        var values=context.parameters().addValue("loan",loan).addValue("id",id).addValue("size",size).addValue("offset",(long)page*size);
        String where=" WHERE f.loan_id=:loan"+(id==null?" AND NOT EXISTS(SELECT 1 FROM loan_followups newer WHERE newer.id=f.id AND newer.revision>f.revision)":" AND f.id=:id");
        var items=jdbc.query("SELECT f.* FROM loan_followups f"+where+" ORDER BY f.recorded_at DESC,f.id,f.revision DESC LIMIT :size OFFSET :offset",values,
                (rs,n)->new Entry(rs.getObject("id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getObject("group_id",UUID.class),rs.getInt("revision"),
                        rs.getObject("assigned_user_id",UUID.class),rs.getObject("followup_date",java.time.LocalDate.class),rs.getString("method"),rs.getString("outcome"),
                        rs.getString("remarks"),rs.getObject("next_followup_date",java.time.LocalDate.class),rs.getBoolean("no_payment_reported"),
                        rs.getObject("recorded_by",UUID.class),rs.getTimestamp("recorded_at").toInstant(),rs.getString("reason")));
        Long total=jdbc.queryForObject("SELECT count(*) FROM loan_followups f"+where,values,Long.class);
        return new PageResponse<>(items,page,size,total);
    }
}
