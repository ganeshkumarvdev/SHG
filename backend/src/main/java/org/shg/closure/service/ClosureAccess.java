package org.shg.closure.service;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.closure.api.LoanClosureController.View;
import org.shg.closure.repository.ClosureRepository;
import org.shg.loans.contract.LoanClosureDirectory;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;

@Service
public class ClosureAccess {
    private final LoanClosureDirectory loans;
    private final AdministrationGuard admin;
    private final ClosureRepository records;
    public ClosureAccess(LoanClosureDirectory loans,AdministrationGuard admin,ClosureRepository records) { this.loans=loans;this.admin=admin;this.records=records; }
    public void read(Context context,UUID loan) {
        for(var permission:new Permission[]{Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.RECONCILIATION_VIEW,Permission.LOAN_CLOSURE_VIEW}) { loans.require(context,loan,permission); }
    }
    public void request(Context context,UUID loan) { read(context,loan);loans.require(context,loan,Permission.LOAN_CLOSURE_REQUEST); }
    public void verify(Context context,UUID loan) { read(context,loan);loans.require(context,loan,Permission.LOAN_CLOSURE_VERIFY); }
    public void approve(Context context,UUID loan) { admin.require("LOAN_CLOSURE_APPROVE",false);read(context,loan); }
    public View owner(Context context,UUID loan,UUID request) {
        request(context,loan);var view=records.get(context,loan,request);
        if(!view.requestedBy().equals(context.actor().userId())) { throw ApiException.denied(); }return view;
    }
}
