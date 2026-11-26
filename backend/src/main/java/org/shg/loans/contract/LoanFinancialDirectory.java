package org.shg.loans.contract;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.repository.LoanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class LoanFinancialDirectory {
    private final LoanRepository loans;
    public LoanFinancialDirectory(LoanRepository loans) { this.loans=loans; }
    public void requireRead(Context context,UUID loan) { loans.require(context,loan,Permission.LOAN_VIEW);loans.require(context,loan,Permission.REPAYMENT_VIEW); }
    public boolean canRead(Context context,UUID loan) {
        try { requireRead(context,loan);return true; }
        catch(org.shg.shared.error.ApiException denied) {
            if(denied.status()!=403 && denied.status()!=404) { throw denied; }return false;
        }
    }
}
