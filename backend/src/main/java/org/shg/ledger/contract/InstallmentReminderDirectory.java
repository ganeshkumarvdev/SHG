package org.shg.ledger.contract;

import java.time.LocalDate;
import java.util.*;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Outstanding scheduled amounts only; this projection does not calculate bank interest or penalties. */
@Service
public class InstallmentReminderDirectory {
    public record Candidate(UUID installmentId,LocalDate dueDate,String kind,java.math.BigDecimal unpaid) { }
    private final NamedParameterJdbcTemplate jdbc;
    public InstallmentReminderDirectory(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<Candidate> candidates(Context context,UUID loan,int upcomingDays) {
        var rows=jdbc.query("""
                SELECT s.id,s.due_date,s.total-coalesce((SELECT sum(a.amount) FROM effective_repayment_allocations a WHERE a.installment_id=s.id),0) AS unpaid
                  FROM loan_schedules s JOIN loan_approvals p ON p.loan_id=s.loan_id AND p.schedule_version_id=s.schedule_version_id
                  JOIN shg_loans l ON l.id=s.loan_id AND l.status='ACTIVE'
                 WHERE s.loan_id=:loan AND s.due_date<=:until
                   AND s.total>coalesce((SELECT sum(a.amount) FROM effective_repayment_allocations a WHERE a.installment_id=s.id),0)
                 ORDER BY s.due_date,s.id LIMIT 1001
                """,context.parameters().addValue("loan",loan).addValue("until",context.today().plusDays(upcomingDays)),
                (rs,n)-> { LocalDate due=rs.getObject("due_date",LocalDate.class);return new Candidate(rs.getObject("id",UUID.class),due,
                        due.isBefore(context.today())?"OVERDUE":due.equals(context.today())?"DUE":"UPCOMING",rs.getBigDecimal("unpaid")); });
        if(rows.size()>1000) { throw new ApiException(409,"REMINDER_BATCH_TOO_LARGE","This loan requires a batched reminder worker before delivery."); }
        return rows;
    }
}
