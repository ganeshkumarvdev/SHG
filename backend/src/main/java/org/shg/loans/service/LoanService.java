package org.shg.loans.service;

import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.banking.contract.BankDirectory;
import org.shg.groups.contract.GroupLoanDirectory;
import org.shg.loans.api.LoanController.Register;
import org.shg.loans.api.LoanController.Revise;
import org.shg.loans.api.LoanResponse;
import org.shg.loans.api.LoanResponse.Captured;
import org.shg.loans.repository.LoanRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class LoanService {
    private final DataAccessGuard access;
    private final GroupLoanDirectory groups;
    private final BankDirectory banks;
    private final LoanRepository loans;
    private final IdempotencyStore idempotency;
    private final AuditWriter audit;
    private final org.shg.authorization.service.AdministrationGuard admin;
    private final org.shg.loans.repository.LoanApprovalRepository approvals;
    public LoanService(DataAccessGuard access, GroupLoanDirectory groups, BankDirectory banks, LoanRepository loans,
                       IdempotencyStore idempotency, AuditWriter audit,
                       org.shg.authorization.service.AdministrationGuard admin, org.shg.loans.repository.LoanApprovalRepository approvals) {
        this.access = access; this.groups = groups; this.banks = banks; this.loans = loans; this.idempotency = idempotency; this.audit = audit;
        this.admin=admin; this.approvals=approvals;
    }
    public PageResponse<LoanResponse> list(UUID group, int page, int size) {
        var context = access.current(false); if (group != null) { groups.require(context, group, Permission.LOAN_VIEW); }
        return loans.list(context, group, page, size);
    }
    public LoanResponse get(UUID id) { return loans.get(access.current(false), id); }
    public PageResponse<LoanResponse.TermResponse> terms(UUID id, int page, int size) { return loans.terms(access.current(false), id, page, size); }
    public LoanResponse.TermResponse term(UUID id, UUID version) { return loans.term(access.current(false), id, version); }
    public Captured register(UUID group, String key, Register body) {
        var context = access.current(true); groups.require(context, group, Permission.LOAN_CREATE);
        if(body.allocationMode()!=null) { admin.require("LOAN_APPROVE",false); }
        String operation = "REGISTER_LOAN:" + group;
        var replay = idempotency.replay(context.actor().userId(), operation, key, body, Captured.class);
        if (replay.isPresent()) { return replay.get(); }
        groups.requireRegistration(group); banks.requireActiveBranch(body.branchId()); body.terms().validateFacts();
        UUID loan = UUID.randomUUID(), terms = UUID.randomUUID();
        loans.create(context, loan, group, body.branchId(), body.registrationReference());
        loans.insertTerms(context, terms, loan, 1, body.terms(), body.reason());
        long version = loans.attachTerms(loan, terms);
        if(body.allocationMode()!=null) {
            var setting=approvals.insertSetting(context,loan,body.allocationMode(),body.reason());
            audit.appendChange(context.actor().userId(),"LOAN_ALLOCATION_SELECTED","LOAN",loan,body.reason(),
                    Map.of("settingId",setting.id(),"mode",body.allocationMode().name()));
        }
        var result = new Captured(loan, terms, 1, version);
        audit.appendChange(context.actor().userId(), "LOAN_REGISTERED", "LOAN", loan, body.reason(),
                Map.of("groupId", group, "branchId", body.branchId(), "termsVersionId", terms,
                        "facts", body.terms().withoutAccountReference()));
        idempotency.complete(context.actor().userId(), operation, key, body, result); return result;
    }
    public Captured revise(UUID loan, String key, Revise body) {
        var context = access.current(true); loans.require(context, loan, Permission.LOAN_UPDATE);
        String operation = "REVISE_TERMS:" + loan;
        var replay = idempotency.replay(context.actor().userId(), operation, key, body, Captured.class);
        if (replay.isPresent()) { return replay.get(); }
        loans.lockDraft(loan, body.expectedVersion()); body.terms().validateFacts();
        UUID terms = UUID.randomUUID(); int revision = loans.nextRevision(loan);
        loans.insertTerms(context, terms, loan, revision, body.terms(), body.reason());
        var result = new Captured(loan, terms, revision, loans.attachTerms(loan, terms));
        audit.appendChange(context.actor().userId(), "LOAN_TERMS_CAPTURED", "LOAN", loan, body.reason(),
                Map.of("termsVersionId", terms, "revision", revision, "facts", body.terms().withoutAccountReference()));
        idempotency.complete(context.actor().userId(), operation, key, body, result); return result;
    }
}
