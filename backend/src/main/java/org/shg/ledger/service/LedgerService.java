package org.shg.ledger.service;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.ledger.api.LedgerController.*;
import org.shg.ledger.repository.LedgerRepository;
import org.shg.loans.contract.LoanFinancialDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.submissions.contract.SubmissionApprovalDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class LedgerService {
    private final DataAccessGuard access;
    private final SubmissionApprovalDirectory submissions;
    private final LoanFinancialDirectory loans;
    private final LedgerRepository ledger;
    public LedgerService(DataAccessGuard access,SubmissionApprovalDirectory submissions,LoanFinancialDirectory loans,LedgerRepository ledger) {
        this.access=access;this.submissions=submissions;this.loans=loans;this.ledger=ledger;
    }
    public Batch batch(UUID submission) { var context=access.current(false);submissions.requireRead(context,submission);return ledger.batch(context,submission); }
    public Summary summary(UUID loan) { var context=access.current(false);loans.requireRead(context,loan);return ledger.summary(context,loan); }
    public PageResponse<Installment> installments(UUID loan,int page,int size) { var context=access.current(false);loans.requireRead(context,loan);return ledger.installments(context,loan,page,size); }
}
