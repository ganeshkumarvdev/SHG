package org.shg.ledger.contract;

import java.util.UUID;
import org.shg.allocations.api.AllocationController.Detail;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.repository.LedgerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class PaymentPostingDirectory {
    private final LedgerRepository ledger;
    public PaymentPostingDirectory(LedgerRepository ledger) { this.ledger=ledger; }
    public void requireAvailable(Context context,UUID loan,Detail plan) { ledger.requireAvailable(context,loan,plan); }
    public UUID post(Context context,UUID approval,Detail plan) { return ledger.post(context,approval,plan); }
}
