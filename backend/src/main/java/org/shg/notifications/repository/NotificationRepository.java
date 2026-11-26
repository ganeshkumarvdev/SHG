package org.shg.notifications.repository;

import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.contract.InstallmentReminderDirectory.Candidate;
import org.shg.notifications.api.NotificationController.*;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public NotificationRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Policy policy(Context context,UUID loan,String zone,boolean required) {
        return jdbc.query("SELECT * FROM loan_reminder_policies WHERE loan_id=:loan ORDER BY revision DESC LIMIT 1",context.parameters().addValue("loan",loan),
                (rs,n)->new Policy(loan,rs.getInt("revision"),rs.getBoolean("enabled"),rs.getInt("interval_hours"),rs.getInt("upcoming_days"),
                        rs.getObject("quiet_start",LocalTime.class),rs.getObject("quiet_end",LocalTime.class),zone)).stream().findFirst()
                .orElseGet(()-> { if(required) { throw new ApiException(409,"REMINDER_POLICY_REQUIRED","Configure a reminder policy before delivery."); } return null; });
    }
    public void configure(Context context,UUID loan,int revision,PolicyBody body) {
        jdbc.update("""
                INSERT INTO loan_reminder_policies(loan_id,revision,enabled,interval_hours,upcoming_days,quiet_start,quiet_end,configured_by,configured_at,reason)
                VALUES(:loan,:revision,:enabled,:hours,:days,:start,:end,:actorId,:now,:reason)
                """,context.parameters().addValue("loan",loan).addValue("revision",revision).addValue("enabled",body.enabled())
                .addValue("hours",body.intervalHours()).addValue("days",body.upcomingDays()).addValue("start",body.quietStart()).addValue("end",body.quietEnd()).addValue("reason",body.reason()));
    }
    public boolean cooling(Context context,UUID recipient,UUID installment,int hours) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM in_app_notifications WHERE recipient_id=:recipient AND installment_id=:installment AND created_at>:cutoff)",
                context.parameters().addValue("recipient",recipient).addValue("installment",installment).addValue("cutoff",Timestamp.from(context.now().minusSeconds(hours*3600L))),Boolean.class));
    }
    public boolean paymentCooling(Context context,UUID recipient,UUID submission,String kind,int hours) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM in_app_notifications WHERE recipient_id=:recipient AND submission_id=:submission AND kind=:kind AND created_at>:cutoff)",
                context.parameters().addValue("recipient",recipient).addValue("submission",submission).addValue("kind",kind)
                        .addValue("cutoff",Timestamp.from(context.now().minusSeconds(hours*3600L))),Boolean.class));
    }
    public void deliverPayment(Context context,Run run,org.shg.submissions.contract.PaymentReminderDirectory.Candidate item) {
        jdbc.update("INSERT INTO in_app_notifications(id,run_id,loan_id,submission_id,recipient_id,kind,created_at) VALUES(:id,:run,:loan,:submission,:recipient,:kind,:now)",
                context.parameters().addValue("id",UUID.randomUUID()).addValue("run",run.id()).addValue("loan",run.loanId()).addValue("submission",item.submissionId())
                        .addValue("recipient",run.recipientId()).addValue("kind",item.kind()));
    }
    public void run(Context context,Run run,String reason) {
        jdbc.update("""
                INSERT INTO reminder_runs(id,loan_id,policy_revision,recipient_id,status,delivered_count,initiated_by,initiated_at,reason)
                VALUES(:id,:loan,:revision,:recipient,:status,:count,:actorId,:now,:reason)
                """,context.parameters().addValue("id",run.id()).addValue("loan",run.loanId()).addValue("revision",run.policyRevision()).addValue("recipient",run.recipientId())
                .addValue("status",run.status()).addValue("count",run.deliveredCount()).addValue("reason",reason));
    }
    public void deliver(Context context,Run run,Candidate item) {
        jdbc.update("""
                INSERT INTO in_app_notifications(id,run_id,loan_id,installment_id,recipient_id,kind,due_date,unpaid_amount,created_at)
                VALUES(:id,:run,:loan,:installment,:recipient,:kind,:due,:amount,:now)
                """,context.parameters().addValue("id",UUID.randomUUID()).addValue("run",run.id()).addValue("loan",run.loanId()).addValue("installment",item.installmentId())
                .addValue("recipient",run.recipientId()).addValue("kind",item.kind()).addValue("due",item.dueDate()).addValue("amount",item.unpaid()));
    }
    private static final RowMapper<Run> RUN=(rs,n)->new Run(rs.getObject("id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getInt("policy_revision"),
            rs.getObject("recipient_id",UUID.class),rs.getString("status"),rs.getInt("delivered_count"),rs.getObject("initiated_by",UUID.class),rs.getTimestamp("initiated_at").toInstant());
    public PageResponse<Run> history(Context context,UUID loan,int page,int size) {
        var parameters=context.parameters().addValue("loan",loan).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query("SELECT * FROM reminder_runs WHERE loan_id=:loan ORDER BY initiated_at DESC,id LIMIT :size OFFSET :offset",parameters,RUN),page,size,
                jdbc.queryForObject("SELECT count(*) FROM reminder_runs WHERE loan_id=:loan",parameters,Long.class));
    }
    private static final String INBOX_FROM=" FROM in_app_notifications n JOIN shg_loans l ON l.id=n.loan_id JOIN shg_groups g ON g.id=l.group_id LEFT JOIN notification_reads r ON r.notification_id=n.id";
    private static String visible(boolean unread) {
        return " WHERE n.recipient_id=:actorId AND "+ScopeSql.group("g","loanPermission")+" AND "+ScopeSql.group("g","paymentPermission")+(unread?" AND r.notification_id IS NULL":"");
    }
    private org.springframework.jdbc.core.namedparam.MapSqlParameterSource parameters(Context context) {
        return context.parameters().addValue("loanPermission","LOAN_VIEW").addValue("paymentPermission","REPAYMENT_VIEW");
    }
    private static final RowMapper<Notice> NOTICE=(rs,n)->new Notice(rs.getObject("id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getObject("installment_id",UUID.class),
            rs.getString("kind"),rs.getObject("due_date",LocalDate.class),rs.getBigDecimal("unpaid_amount")==null?null:rs.getBigDecimal("unpaid_amount").toPlainString(),rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("read_at")==null?null:rs.getTimestamp("read_at").toInstant(),rs.getObject("submission_id",UUID.class));
    public PageResponse<Notice> inbox(Context context,boolean unread,int page,int size) {
        var parameters=parameters(context).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query(ScopeSql.TREE+"SELECT n.*,r.read_at"+INBOX_FROM+visible(unread)+" ORDER BY n.created_at DESC,n.id LIMIT :size OFFSET :offset",parameters,NOTICE),page,size,count(context,unread));
    }
    public long count(Context context,boolean unread) { return jdbc.queryForObject(ScopeSql.TREE+"SELECT count(*)"+INBOX_FROM+visible(unread),parameters(context),Long.class); }
    public void require(Context context,UUID id) {
        Boolean found=jdbc.queryForObject(ScopeSql.TREE+"SELECT EXISTS(SELECT 1"+INBOX_FROM+visible(false)+" AND n.id=:id)",parameters(context).addValue("id",id),Boolean.class);
        if(!Boolean.TRUE.equals(found)) { throw ApiException.missing(); }
    }
    public boolean acknowledge(Context context,UUID id) {
        return jdbc.update("INSERT INTO notification_reads(notification_id,read_by,read_at) VALUES(:id,:actorId,:now) ON CONFLICT(notification_id) DO NOTHING",context.parameters().addValue("id",id))==1;
    }
}
