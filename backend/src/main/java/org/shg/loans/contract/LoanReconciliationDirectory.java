package org.shg.loans.contract;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.repository.LoanRepository;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class LoanReconciliationDirectory {
    private final LoanRepository loans;
    private final NamedParameterJdbcTemplate jdbc;
    public LoanReconciliationDirectory(LoanRepository loans,NamedParameterJdbcTemplate jdbc) { this.loans=loans;this.jdbc=jdbc; }
    public void read(Context context,UUID loan) {
        loans.require(context,loan,Permission.RECONCILIATION_VIEW);loans.require(context,loan,Permission.LOAN_VIEW);loans.require(context,loan,Permission.REPAYMENT_VIEW);
    }
    public UUID approved(Context context,UUID loan,boolean lock) {
        return jdbc.query("SELECT a.id FROM loan_approvals a JOIN shg_loans l ON l.id=a.loan_id WHERE l.id=:loan"+(lock?" FOR UPDATE OF l":""),
                context.parameters().addValue("loan",loan),(rs,n)->rs.getObject(1,UUID.class)).stream().findFirst()
                .orElseThrow(()->new ApiException(409,"APPROVED_LOAN_REQUIRED","Import only against the identified Admin-approved loan."));
    }
}
