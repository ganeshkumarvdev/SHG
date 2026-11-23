package org.shg.reversals.service;

import java.util.UUID;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.reversals.api.ReversalController.View;
import org.shg.reversals.repository.ReversalRepository;
import org.shg.shared.error.ApiException;
import org.shg.submissions.contract.SubmissionApprovalDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class ReversalAccess {
    private final AdministrationGuard admin;
    private final SubmissionApprovalDirectory submissions;
    private final ReversalRepository requests;
    public ReversalAccess(AdministrationGuard admin,SubmissionApprovalDirectory submissions,ReversalRepository requests) { this.admin=admin;this.submissions=submissions;this.requests=requests; }
    public void read(Context context,UUID submission) { submissions.requireRead(context,submission); }
    public void write(Context context,UUID submission) { admin.require("REPAYMENT_APPROVE",false);admin.require("REPAYMENT_REVERSE",false);read(context,submission); }
    public View owner(Context context,UUID submission,UUID request) {
        write(context,submission);var view=requests.get(context,submission,request);
        if(!view.requestedBy().equals(context.actor().userId())) { throw ApiException.denied(); }return view;
    }
}
