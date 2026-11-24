package org.shg.followups.service;

import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.followups.api.FollowupController.*;
import org.shg.followups.repository.FollowupRepository;
import org.shg.loans.contract.LoanFollowupDirectory;
import org.shg.roles.contract.FollowupStaffDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class FollowupService {
    private final DataAccessGuard access;
    private final LoanFollowupDirectory loans;
    private final FollowupStaffDirectory staff;
    private final FollowupRepository records;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    public FollowupService(DataAccessGuard access,LoanFollowupDirectory loans,FollowupStaffDirectory staff,
            FollowupRepository records,AuditWriter audit,IdempotencyStore idempotency) {
        this.access=access;this.loans=loans;this.staff=staff;this.records=records;this.audit=audit;this.idempotency=idempotency;
    }
    public Saved save(UUID loan,UUID id,String key,Body body) {
        var context=access.current(true);UUID group=loans.require(context,loan);
        if(id!=null) { records.current(context,loan,id); }
        String operation=id==null?"CREATE_FOLLOWUP:"+loan:"REVISE_FOLLOWUP:"+id;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Saved.class);
        if(replay.isPresent()) { return replay.get(); }
        staff.require(context,group,body.assignedUserId());
        if(body.followupDate().getYear()<1 || body.followupDate().getYear()>9999 || body.followupDate().isAfter(context.today())
                || (body.nextFollowupDate()!=null && (body.nextFollowupDate().getYear()>9999 || !body.nextFollowupDate().isAfter(body.followupDate())))) {
            throw new IllegalArgumentException("Record a completed contact date and a later next-contact date.");
        }
        int current=id==null?0:records.current(context,loan,id);
        if(current!=body.expectedRevision()) { throw ApiException.conflict(); }
        UUID savedId=id==null?UUID.randomUUID():id;int revision=current+1;
        records.insert(context,loan,group,savedId,revision,body);
        audit.appendChange(context.actor().userId(),"LOAN_FOLLOWUP_RECORDED","LOAN",loan,body.reason(),
                Map.of("followupId",savedId,"revision",revision,"assignedUserId",body.assignedUserId(),"noPaymentReported",body.noPaymentReported()));
        var result=new Saved(savedId,revision);idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public PageResponse<Entry> list(UUID loan,UUID id,int page,int size) {
        var context=access.current(false);loans.require(context,loan);
        if(id!=null) { records.current(context,loan,id); } return records.list(context,loan,id,page,size);
    }
}
