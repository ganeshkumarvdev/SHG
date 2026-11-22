package org.shg.loans.service;

import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.banking.contract.BankDirectory;
import org.shg.groups.contract.GroupLoanDirectory;
import org.shg.loans.api.LoanApprovalController.*;
import org.shg.loans.repository.LoanApprovalRepository;
import org.shg.loans.repository.LoanRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class LoanApprovalService {
    private final DataAccessGuard access;
    private final AdministrationGuard admin;
    private final LoanRepository loans;
    private final LoanApprovalRepository approvals;
    private final BankDirectory banks;
    private final GroupLoanDirectory groups;
    private final IdempotencyStore idempotency;
    private final AuditWriter audit;
    public LoanApprovalService(DataAccessGuard access,AdministrationGuard admin,LoanRepository loans,LoanApprovalRepository approvals,
                               BankDirectory banks,GroupLoanDirectory groups,IdempotencyStore idempotency,AuditWriter audit) {
        this.access=access;this.admin=admin;this.loans=loans;this.approvals=approvals;this.banks=banks;this.groups=groups;this.idempotency=idempotency;this.audit=audit;
    }
    public Selected select(UUID loan,String key,Select body) {
        var context=access.current(true);admin.require("LOAN_APPROVE",false);loans.require(context,loan,Permission.LOAN_VIEW);
        String operation="LOAN_ALLOCATION_SETTING:"+loan;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Selected.class);if(replay.isPresent()) { return replay.get(); }
        loans.lockDraft(loan,body.expectedVersion());
        var setting=approvals.insertSetting(context,loan,body.mode(),body.reason());
        var result=new Selected(setting.id(),loan,setting.revision(),approvals.bump(context,loan));
        audit.appendChange(context.actor().userId(),"LOAN_ALLOCATION_SELECTED","LOAN",loan,body.reason(),Map.of("settingId",setting.id(),"mode",body.mode().name()));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public Activated approve(UUID loan,String key,Approve body) {
        var context=access.current(true);admin.require("LOAN_APPROVE",false);UUID group=loans.require(context,loan,Permission.LOAN_VIEW);
        String operation="LOAN_APPROVE:"+loan;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Activated.class);if(replay.isPresent()) { return replay.get(); }
        loans.lockDraft(loan,body.expectedVersion());groups.requireRegistration(group);banks.requireActiveBranch(approvals.branch(context,loan));
        approvals.requireApprovable(context,loan,body);var result=approvals.activate(context,loan,body);
        audit.appendChange(context.actor().userId(),"LOAN_APPROVED","LOAN",loan,body.reason(),Map.of("approvalId",result.approvalId(),
                "termsVersionId",body.termsVersionId(),"scheduleVersionId",body.scheduleVersionId(),"allocationSettingId",body.allocationSettingId()));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public PageResponse<Setting> settings(UUID loan,int page,int size) {
        var context=access.current(false);loans.require(context,loan,Permission.LOAN_VIEW);return approvals.settings(context,loan,page,size);
    }
    public Approval approval(UUID loan) { var context=access.current(false);loans.require(context,loan,Permission.LOAN_VIEW);return approvals.approval(context,loan); }
}
