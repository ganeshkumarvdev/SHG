package org.shg.reports.repository;

import java.math.BigDecimal;
import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.reports.api.OperationalReportController.*;
import org.shg.shared.api.PageResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OperationalReportRepository {
    public static final String BASIS="APPROVED_SCHEDULE_MINUS_NET_POSTED_ALLOCATIONS";
    private final NamedParameterJdbcTemplate jdbc;
    public OperationalReportRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    private record Query(String sql,MapSqlParameterSource parameters) { }
    private Query base(Context context,Filters filters,boolean export,boolean loanDates,String zone) {
        var values=context.parameters().addValue("zone",zone).addValue("reportPermission","REPORT_VIEW").addValue("exportPermission","REPORT_EXPORT")
                .addValue("groupPermission","GROUP_VIEW").addValue("loanPermission","LOAN_VIEW").addValue("paymentPermission","REPAYMENT_VIEW");
        String groups=ScopeSql.group("g","reportPermission")+" AND "+ScopeSql.group("g","groupPermission")+" AND "+ScopeSql.group("g","loanPermission")+" AND "+ScopeSql.group("g","paymentPermission");
        if(export) { groups+=" AND "+ScopeSql.group("g","exportPermission"); }
        if(filters.groupId()!=null) { groups+=" AND g.id=:group";values.addValue("group",filters.groupId()); }
        if(filters.geographyId()!=null) { groups+=" AND EXISTS(SELECT 1 FROM geography_paths p WHERE p.ancestor_id=:geography AND p.descendant_id=g.village_id)";values.addValue("geography",filters.geographyId()); }
        if(filters.groupStatus()!=null) { groups+=" AND g.status=:groupStatus";values.addValue("groupStatus",filters.groupStatus().name()); }
        if(filters.assignedUserId()!=null) {
            values.addValue("assignedUser",filters.assignedUserId());groups+=" "+"""
                    AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id AND r.enabled
                      JOIN users u ON u.id=ur.user_id AND u.active
                      WHERE ur.user_id=:assignedUser AND r.code IN ('SHG_LEADER','CO','ASSISTANT','CRP')
                        AND ur.revoked_at IS NULL AND ur.valid_from<=:now AND (ur.valid_to IS NULL OR ur.valid_to>:now)
                        AND (EXISTS(SELECT 1 FROM user_group_assignments s WHERE s.user_role_id=ur.id AND s.group_id=g.id
                              AND s.valid_from<=:now AND (s.valid_to IS NULL OR s.valid_to>:now))
                          OR EXISTS(SELECT 1 FROM user_geography_assignments s WHERE s.user_role_id=ur.id
                              AND s.valid_from<=:now AND (s.valid_to IS NULL OR s.valid_to>:now)
                              AND (s.geographical_unit_id=g.village_id OR (s.include_descendants AND EXISTS(
                                SELECT 1 FROM geography_paths p WHERE p.ancestor_id=s.geographical_unit_id AND p.descendant_id=g.village_id))))))
                    """;
        }
        String loans="TRUE";
        if(filters.loanStatus()!=null) { loans+=" AND f.loan_status=:loanStatus";values.addValue("loanStatus",filters.loanStatus().name()); }
        if(loanDates && filters.from()!=null) { loans+=" AND CAST(f.registered_at AT TIME ZONE :zone AS date)>=:from";values.addValue("from",filters.from()); }
        if(loanDates && filters.to()!=null) { loans+=" AND CAST(f.registered_at AT TIME ZONE :zone AS date)<=:to";values.addValue("to",filters.to()); }
        String cte=ScopeSql.TREE+", visible_groups AS (SELECT g.* FROM shg_groups g WHERE "+groups+"), raw_metrics AS ("+"""
                SELECT f.*,g.code AS group_code,g.name AS group_name,g.village_id,g.status AS group_status,
                       CAST(f.registered_at AT TIME ZONE :zone AS date) AS registered_date,
                       CASE WHEN f.approval_id IS NOT NULL THEN balances.scheduled_total END AS scheduled_total,
                       CASE WHEN f.approval_id IS NOT NULL THEN balances.applied_total END AS applied_total,
                       CASE WHEN f.approval_id IS NOT NULL THEN balances.unpaid_total END AS unpaid_total,
                       CASE WHEN f.approval_id IS NOT NULL THEN balances.overdue_total END AS overdue_total,balances.next_due
                  FROM reporting_loan_facts f JOIN visible_groups g ON g.id=f.group_id
                  LEFT JOIN LATERAL(SELECT coalesce(sum(b.scheduled_amount),0) AS scheduled_total,coalesce(sum(b.applied_amount),0) AS applied_total,
                          coalesce(sum(b.unpaid_amount),0) AS unpaid_total,coalesce(sum(b.unpaid_amount) FILTER(WHERE b.due_date<:today),0) AS overdue_total,
                          min(b.due_date) FILTER(WHERE b.unpaid_amount>0) AS next_due
                     FROM reporting_installment_balances b WHERE b.loan_id=f.loan_id) balances ON TRUE
                 WHERE
                """+loans+"), selected_loans AS (SELECT * FROM raw_metrics"+(Boolean.TRUE.equals(filters.overdueOnly())?" WHERE overdue_total>0":"")+") ";
        return new Query(cte,values);
    }
    private static String money(BigDecimal amount) { return amount==null?null:amount.setScale(2).toPlainString(); }
    private static final RowMapper<LoanRow> LOAN=(rs,n)-> {
        boolean approved=rs.getObject("approval_id")!=null;
        return new LoanRow(rs.getObject("loan_id",UUID.class),rs.getObject("group_id",UUID.class),rs.getString("group_code"),rs.getString("group_name"),
                rs.getObject("village_id",UUID.class),rs.getString("group_status"),rs.getString("loan_status"),rs.getString("bank_name"),rs.getObject("registered_date",java.time.LocalDate.class),
                approved,money(rs.getBigDecimal("sanctioned_amount")),money(rs.getBigDecimal("disbursed_amount")),money(rs.getBigDecimal("scheduled_total")),money(rs.getBigDecimal("applied_total")),
                money(rs.getBigDecimal("unpaid_total")),money(rs.getBigDecimal("overdue_total")),rs.getObject("next_due",java.time.LocalDate.class),
                approved?money(rs.getBigDecimal("gross_receipts")):null,approved?money(rs.getBigDecimal("reversed_receipts")):null,
                approved?money(rs.getBigDecimal("gross_receipts").subtract(rs.getBigDecimal("reversed_receipts"))):null,
                rs.getObject("as_of_date",java.time.LocalDate.class),approved?BASIS:"NO_APPROVED_SCHEDULE",false);
    };
    public PageResponse<LoanRow> loans(Context context,Filters filters,boolean export,String zone,int page,int size) {
        var query=base(context,filters,export,true,zone);query.parameters().addValue("size",size).addValue("offset",(long)page*size);
        var items=jdbc.query(query.sql()+"SELECT selected_loans.*,:today AS as_of_date FROM selected_loans ORDER BY registered_at DESC,loan_id LIMIT :size OFFSET :offset",query.parameters(),LOAN);
        return new PageResponse<>(items,page,size,jdbc.queryForObject(query.sql()+"SELECT count(*) FROM selected_loans",query.parameters(),Long.class));
    }
    public Summary summary(Context context,Filters filters,String zone) {
        var query=base(context,filters,false,true,zone);
        boolean requireLoan=filters.loanStatus()!=null || filters.from()!=null || filters.to()!=null || Boolean.TRUE.equals(filters.overdueOnly());
        String groupPredicate=requireLoan?" WHERE EXISTS(SELECT 1 FROM selected_loans l WHERE l.group_id=g.id)":"";
        String sql=query.sql()+"""
                SELECT count(*) AS loans,count(*) FILTER(WHERE loan_status='ACTIVE') AS active_loans,count(approval_id) AS approved_loans,
                    count(*) FILTER(WHERE approval_id IS NULL) AS unapproved_loans,count(DISTINCT group_id) FILTER(WHERE overdue_total>0) AS overdue_groups,
                    coalesce(sum(sanctioned_amount),0) AS sanctioned,coalesce(sum(disbursed_amount),0) AS disbursed,
                    coalesce(sum(unpaid_total),0) AS unpaid,coalesce(sum(overdue_total),0) AS overdue,
                    coalesce(sum(gross_receipts),0) AS gross,coalesce(sum(reversed_receipts),0) AS reversed,
                """+"(SELECT count(*) FROM visible_groups g"+groupPredicate+") AS groups,"+"(SELECT count(*) FROM visible_groups g"+(requireLoan?groupPredicate+" AND":" WHERE")+" g.status='ACTIVE') AS active_groups,"+"""
                    (SELECT count(*) FROM reporting_payment_facts p JOIN selected_loans l ON l.loan_id=p.loan_id WHERE p.current_submission AND p.payment_status='SUBMITTED') AS pending_verification,
                    (SELECT count(*) FROM reporting_payment_facts p JOIN selected_loans l ON l.loan_id=p.loan_id WHERE p.current_submission AND p.payment_status='VERIFIED') AS pending_approval,
                    (SELECT count(*) FROM reporting_payment_facts p JOIN selected_loans l ON l.loan_id=p.loan_id WHERE p.current_submission AND p.payment_status='RETURNED_FOR_CORRECTION') AS returned
                FROM selected_loans
                """;
        return jdbc.queryForObject(sql,query.parameters(),(rs,n)->new Summary(context.today(),rs.getLong("groups"),rs.getLong("active_groups"),rs.getLong("loans"),rs.getLong("active_loans"),rs.getLong("approved_loans"),rs.getLong("unapproved_loans"),
                rs.getLong("overdue_groups"),rs.getLong("pending_verification"),rs.getLong("pending_approval"),rs.getLong("returned"),money(rs.getBigDecimal("sanctioned")),money(rs.getBigDecimal("disbursed")),
                money(rs.getBigDecimal("unpaid")),money(rs.getBigDecimal("overdue")),money(rs.getBigDecimal("gross")),money(rs.getBigDecimal("reversed")),money(rs.getBigDecimal("gross").subtract(rs.getBigDecimal("reversed"))),BASIS,false));
    }
    public PageResponse<PaymentRow> payments(Context context,Filters filters,PaymentState status,boolean export,String zone,int page,int size) {
        var query=base(context,filters,export,false,zone);var values=query.parameters().addValue("size",size).addValue("offset",(long)page*size);
        String where=" WHERE TRUE";
        if(filters.from()!=null) { where+=" AND p.payment_date>=:from";values.addValue("from",filters.from()); }
        if(filters.to()!=null) { where+=" AND p.payment_date<=:to";values.addValue("to",filters.to()); }
        if(status!=null) { where+=" AND p.payment_status=:status";values.addValue("status",status.name()); }
        String from=" FROM reporting_payment_facts p JOIN selected_loans l ON l.loan_id=p.loan_id"+where;
        var items=jdbc.query(query.sql()+"SELECT p.*,l.group_id,l.group_code,l.group_name"+from+" ORDER BY p.payment_date DESC,p.submitted_at DESC,p.submission_id LIMIT :size OFFSET :offset",values,
                (rs,n)->new PaymentRow(rs.getObject("submission_id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getObject("group_id",UUID.class),rs.getString("group_code"),rs.getString("group_name"),
                        rs.getObject("payment_date",java.time.LocalDate.class),money(rs.getBigDecimal("amount")),rs.getString("payment_status"),rs.getBoolean("current_submission"),"APPROVED".equals(rs.getString("payment_status")),context.today()));
        return new PageResponse<>(items,page,size,jdbc.queryForObject(query.sql()+"SELECT count(*)"+from,values,Long.class));
    }
}
