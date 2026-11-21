package org.shg.loans.contract;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.repository.LoanRepository;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Published scalar-only boundary for non-posting repayment intake. */
@Service @Transactional(propagation=Propagation.MANDATORY)
public class RepaymentLoanDirectory {
    public record Snapshot(UUID id, UUID groupId, String status, String currency, UUID termsId, UUID scheduleId) { }
    private final LoanRepository loans;
    public RepaymentLoanDirectory(LoanRepository loans) { this.loans = loans; }
    public void requireRecord(Context context, UUID loan) { loans.require(context, loan, Permission.REPAYMENT_RECORD); }
    public void requireRead(Context context, UUID loan) { loans.requireRepaymentRead(context, loan); }
    public Snapshot lockCapture(UUID loan) {
        var snapshot = loans.lockRepaymentContext(loan);
        if (!"DRAFT".equals(snapshot.status()) && !"ACTIVE".equals(snapshot.status())) {
            throw new ApiException(409, "LOAN_INTAKE_CLOSED", "This loan is not accepting repayment intake drafts.");
        }
        return snapshot;
    }
    public void lockForCancellation(UUID loan) { loans.lockRepaymentContext(loan); }
}
