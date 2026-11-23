package org.shg.allocations.service;

import java.math.BigDecimal;
import java.util.*;
import org.shg.allocations.api.AllocationController.*;
import org.shg.allocations.repository.AllocationRepository;
import org.shg.attachments.contract.PaymentProofDirectory;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.contract.LoanAllocationDirectory;
import org.shg.schedules.contract.ScheduleAllocationDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.shg.shared.idempotency.IdempotencyStore;
import org.shg.submissions.contract.SubmissionAllocationDirectory;
import org.shg.submissions.contract.SubmissionAllocationDirectory.Source;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class AllocationService {
    private final DataAccessGuard access;
    private final SubmissionAllocationDirectory submissions;
    private final LoanAllocationDirectory loans;
    private final ScheduleAllocationDirectory schedules;
    private final PaymentProofDirectory proof;
    private final AllocationRepository plans;
    private final IdempotencyStore idempotency;
    private final AuditWriter audit;
    public AllocationService(DataAccessGuard access,SubmissionAllocationDirectory submissions,LoanAllocationDirectory loans,
            ScheduleAllocationDirectory schedules,PaymentProofDirectory proof,AllocationRepository plans,IdempotencyStore idempotency,AuditWriter audit) {
        this.access=access;this.submissions=submissions;this.loans=loans;this.schedules=schedules;this.proof=proof;this.plans=plans;this.idempotency=idempotency;this.audit=audit;
    }
    private Preview validate(Context context,Source source,Prepare body) {
        var loan=loans.require(context,source.loanId());int current=plans.current(context,source.id());
        if(current!=body.expectedPlanRevision()) { throw new ApiException(409,"ALLOCATION_REVISION_CHANGED","Reload the latest allocation plan revision."); }
        proof.recheck(context,source.draftId(),source.revisionId(),source.proof());
        BigDecimal allocated=BigDecimal.ZERO;var ids=new HashSet<UUID>();var lines=new ArrayList<Proposed>();
        for(var line:body.lines()) {
            if(!ids.add(line.installmentId()) || line.amount().value().signum()<=0) { throw new IllegalArgumentException("Select distinct installments with positive allocation amounts"); }
            var entry=schedules.require(context,source.loanId(),loan.scheduleId(),line.installmentId());
            if(line.amount().value().compareTo(entry.scheduledTotal().value())>0) { throw new ApiException(409,"ALLOCATION_EXCEEDS_SCHEDULE","A proposed allocation exceeds the original scheduled installment total."); }
            boolean advance=entry.dueDate().isAfter(source.paymentDate());
            if(advance && !body.advanceRequested()) { throw new ApiException(409,"ADVANCE_INSTRUCTION_REQUIRED","Explicitly request advance allocation for future installments; final Admin bank-evidence approval remains required."); }
            allocated=allocated.add(line.amount().value());
            lines.add(new Proposed(entry.id(),entry.installmentNumber(),entry.dueDate(),entry.scheduledTotal(),line.amount(),advance));
        }
        if(allocated.add(body.unappliedAmount().value()).compareTo(source.amount().value())!=0) {
            throw new ApiException(409,"ALLOCATION_TOTAL_MISMATCH","Allocations and unapplied amount must exactly equal the verified receipt amount.");
        }
        lines.sort(Comparator.comparing(Proposed::dueDate).thenComparingInt(Proposed::installmentNumber));
        return new Preview(source.id(),source.loanId(),loan.approvalId(),loan.scheduleId(),loan.settingId(),source.verificationId(),source.draftVersion(),current,
                source.amount(),new MoneyAmount(allocated),body.unappliedAmount(),body.advanceRequested(),"PREVIEW","ORIGINAL_SCHEDULE_TOTALS_ONLY",List.copyOf(lines));
    }
    public Preview preview(UUID submission,Prepare body) {
        var context=access.current(false);submissions.requireWrite(context,submission);
        return validate(context,submissions.eligible(context,submission,body.expectedDraftVersion(),false),body);
    }
    public Prepared prepare(UUID submission,String key,Prepare body) {
        var context=access.current(true);submissions.requireWrite(context,submission);String operation="PREPARE_ALLOCATION:"+submission;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Prepared.class);if(replay.isPresent()) { return replay.get(); }
        var source=submissions.eligible(context,submission,body.expectedDraftVersion(),true);var preview=validate(context,source,body);
        var result=plans.insert(context,preview,source.revisionId(),body);
        audit.appendChange(context.actor().userId(),"REPAYMENT_ALLOCATION_PREPARED","REPAYMENT_SUBMISSION",submission,body.reason(),
                Map.of("planId",result.planId(),"revision",result.revision(),"loanId",source.loanId(),"allocatedAmount",preview.allocatedAmount(),"unappliedAmount",preview.unappliedAmount(),"advanceRequested",body.advanceRequested()));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public PageResponse<ScheduleAllocationDirectory.Installment> installments(UUID submission,int page,int size) {
        var context=access.current(false);var source=submissions.eligible(context,submission,null,false);var loan=loans.require(context,source.loanId());
        return schedules.list(context,source.loanId(),loan.scheduleId(),page,size);
    }
    public PageResponse<Plan> history(UUID submission,int page,int size) { var context=access.current(false);submissions.requireRead(context,submission);return plans.history(context,submission,page,size); }
    public Detail detail(UUID submission,UUID plan) { var context=access.current(false);submissions.requireRead(context,submission);return plans.detail(context,submission,plan); }
}
