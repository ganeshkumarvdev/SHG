package org.shg.loans.contract;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.repository.LoanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Schedule module boundary. No mutable loan object crosses this boundary. */
@Service @Transactional(propagation=Propagation.MANDATORY)
public class LoanCaptureDirectory {
    private final LoanRepository loans;
    public LoanCaptureDirectory(LoanRepository loans) { this.loans = loans; }
    public void requireRead(Context context, UUID loan) { loans.require(context, loan, Permission.LOAN_VIEW); }
    public void requireCapture(Context context, UUID loan) { loans.require(context, loan, Permission.LOAN_SCHEDULE_MANAGE); }
    public void lockDraft(UUID loan, long expectedVersion) { loans.lockDraft(loan, expectedVersion); }
    public void requireOwnTerms(UUID loan, UUID terms) { loans.requireOwnTerms(loan, terms); }
    public long attachSchedule(UUID loan, UUID schedule) { return loans.attachSchedule(loan, schedule); }
}
