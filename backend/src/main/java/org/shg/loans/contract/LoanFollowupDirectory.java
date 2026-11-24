package org.shg.loans.contract;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.repository.LoanRepository;
import org.springframework.stereotype.Service;

@Service
public class LoanFollowupDirectory {
    private final LoanRepository loans;
    public LoanFollowupDirectory(LoanRepository loans) { this.loans=loans; }
    public UUID require(Context context,UUID loan) {
        loans.require(context,loan,Permission.FOLLOWUP_RECORD);
        return loans.require(context,loan,Permission.LOAN_VIEW);
    }
}
