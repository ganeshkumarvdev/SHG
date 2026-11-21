package org.shg.repayments.contract;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.repayments.api.RepaymentDraftResponse.Revision;
import org.shg.repayments.repository.RepaymentDraftRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class RepaymentWorkflowDirectory {
    public record Intake(UUID id,UUID loanId,UUID authorId,UUID revisionId,long version) { }
    private final RepaymentDraftRepository drafts;
    public RepaymentWorkflowDirectory(RepaymentDraftRepository drafts) { this.drafts=drafts; }
    public Intake own(Context context,UUID id) {
        var row=drafts.require(context,id,true); return new Intake(id,row.loan(),row.author(),row.revisionId(),row.version());
    }
    public Intake read(Context context,UUID id) {
        var row=drafts.require(context,id,false); return new Intake(id,row.loan(),row.author(),row.revisionId(),row.version());
    }
    public Intake lockSubmission(UUID id,long version) {
        var row=drafts.lock(id,version); return new Intake(id,row.loan(),row.author(),row.revisionId(),row.version());
    }
    public Revision revision(Context context,UUID draft,UUID revision) { return drafts.revision(context,draft,revision); }
}
