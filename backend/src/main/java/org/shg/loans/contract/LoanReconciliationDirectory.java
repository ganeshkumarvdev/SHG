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
        record Approved(UUID id,String status) { }
        var approved=jdbc.query("SELECT a.id,l.status FROM loan_approvals a JOIN shg_loans l ON l.id=a.loan_id WHERE l.id=:loan"+(lock?" FOR UPDATE OF l":""),
                context.parameters().addValue("loan",loan),(rs,n)->new Approved(rs.getObject(1,UUID.class),rs.getString(2))).stream().findFirst()
                .orElseThrow(()->new ApiException(409,"APPROVED_LOAN_REQUIRED","Import only against the identified Admin-approved loan."));
        if(lock && approved.status().equals("CLOSED")) { throw new ApiException(409,"LOAN_RECONCILIATION_CLOSED","Closed-loan reconciliation is sealed; history remains available."); }
        return approved.id();
    }
}
