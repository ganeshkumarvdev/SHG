package org.shg.repayments.contract;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.contract.RepaymentLoanDirectory;
import org.shg.repayments.repository.RepaymentDraftRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class RepaymentEvidenceDirectory {
    public record Target(UUID draftId, UUID revisionId, long version) { }
    private final RepaymentDraftRepository drafts;
    private final RepaymentLoanDirectory loans;
    public RepaymentEvidenceDirectory(RepaymentDraftRepository drafts,RepaymentLoanDirectory loans) { this.drafts=drafts; this.loans=loans; }
    public Target read(Context context,UUID id) {
        var record=drafts.require(context,id,false); return new Target(id,record.revisionId(),record.version());
    }
    public Target own(Context context,UUID id) {
        var record=drafts.require(context,id,true); return new Target(id,record.revisionId(),record.version());
    }
    public Target lockUpload(Context context,UUID id,long version) {
        var record=drafts.require(context,id,true); loans.lockCapture(record.loan());
        var locked=drafts.lock(id,version); return new Target(id,locked.revisionId(),locked.version());
    }
}
