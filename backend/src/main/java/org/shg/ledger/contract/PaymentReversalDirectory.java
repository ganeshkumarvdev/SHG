package org.shg.ledger.contract;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.repository.LedgerRepository;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class PaymentReversalDirectory {
    public record Posted(UUID batchId,UUID approvalId,UUID submissionId,UUID loanId,MoneyAmount amount,String loanStatus,boolean reversed) { }
    private final LedgerRepository ledger;
    public PaymentReversalDirectory(LedgerRepository ledger) { this.ledger=ledger; }
    public Posted lockAvailable(Context context,UUID submission) {
        var source=ledger.postedSource(context,submission,true);
        if(source.reversed() || !"ACTIVE".equals(source.loanStatus())) {
            throw new ApiException(409,"PAYMENT_REVERSAL_UNAVAILABLE","Reversal requires an unreversed posted payment on an active loan; settled/closed loans require a separate reopening workflow.");
        }
        return source;
    }
    public Posted read(Context context,UUID submission) { return ledger.postedSource(context,submission,false); }
    public UUID reverse(Context context,UUID decision,Posted source) { return ledger.compensate(context,decision,source); }
}
