package org.shg.loans.contract;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class LoanAllocationDirectory {
    public record Approved(UUID approvalId,UUID scheduleId,UUID settingId) { }
    private final NamedParameterJdbcTemplate jdbc;
    public LoanAllocationDirectory(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public Approved require(Context context,UUID loan) {
        return jdbc.query("""
                SELECT a.id,a.schedule_version_id,a.allocation_setting_id FROM loan_approvals a
                JOIN shg_loans l ON l.id=a.loan_id JOIN loan_allocation_settings s ON s.id=a.allocation_setting_id
                WHERE l.id=:loan AND l.status='ACTIVE' AND s.mode='MANUAL'
                  AND l.latest_terms_id=a.terms_version_id AND l.latest_schedule_id=a.schedule_version_id
                """,context.parameters().addValue("loan",loan),(rs,n)->new Approved(rs.getObject("id",UUID.class),
                rs.getObject("schedule_version_id",UUID.class),rs.getObject("allocation_setting_id",UUID.class)))
                .stream().findFirst().orElseThrow(()->new ApiException(409,"APPROVED_MANUAL_LOAN_REQUIRED","Prepare allocations only for an active Admin-approved manual loan."));
    }
}
