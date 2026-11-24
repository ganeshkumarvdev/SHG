package org.shg.notifications.service;

import java.time.*;
import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.contract.InstallmentReminderDirectory;
import org.shg.loans.contract.LoanFinancialDirectory;
import org.shg.notifications.api.NotificationController.*;
import org.shg.notifications.domain.ReminderTiming;
import org.shg.notifications.repository.NotificationRepository;
import org.shg.roles.contract.ReminderRecipientDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class NotificationService {
    private final DataAccessGuard access;
    private final AdministrationGuard admin;
    private final LoanFinancialDirectory loans;
    private final ReminderRecipientDirectory recipients;
    private final InstallmentReminderDirectory installments;
    private final NotificationRepository records;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    private final ZoneId zone;
    public NotificationService(DataAccessGuard access,AdministrationGuard admin,LoanFinancialDirectory loans,ReminderRecipientDirectory recipients,
            InstallmentReminderDirectory installments,NotificationRepository records,AuditWriter audit,IdempotencyStore idempotency,
            @Value("${shg.business-zone:Asia/Kolkata}") String zone) {
        this.access=access;this.admin=admin;this.loans=loans;this.recipients=recipients;this.installments=installments;
        this.records=records;this.audit=audit;this.idempotency=idempotency;this.zone=ZoneId.of(zone);
    }
    private void manage(Context context,UUID loan) { admin.require("REMINDER_SEND",false);loans.requireRead(context,loan); }
    public Policy configure(UUID loan,String key,PolicyBody body) {
        var context=access.current(true);manage(context,loan);String operation="CONFIGURE_REMINDERS:"+loan;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Policy.class);if(replay.isPresent()) { return replay.get(); }
        ReminderTiming.validate(body.quietStart(),body.quietEnd());var current=records.policy(context,loan,zone.getId(),false);
        int revision=current==null?0:current.revision();if(revision!=body.expectedRevision()) { throw ApiException.conflict(); }
        records.configure(context,loan,revision+1,body);
        audit.appendChange(context.actor().userId(),"REMINDER_POLICY_CONFIGURED","LOAN",loan,body.reason(),Map.of("revision",revision+1,"enabled",body.enabled()));
        var result=records.policy(context,loan,zone.getId(),true);idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public Policy policy(UUID loan) { var context=access.current(false);manage(context,loan);return records.policy(context,loan,zone.getId(),true); }
    public Run run(UUID loan,String key,RunBody body) {
        var context=access.current(true);manage(context,loan);String operation="RUN_REMINDERS:"+loan;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Run.class);if(replay.isPresent()) { return replay.get(); }
        recipients.require(context,loan,body.recipientId());var policy=records.policy(context,loan,zone.getId(),true);
        if(policy.revision()!=body.expectedPolicyRevision()) { throw ApiException.conflict(); }
        String status=!policy.enabled()?"DISABLED":ReminderTiming.quiet(context.now().atZone(zone).toLocalTime(),policy.quietStart(),policy.quietEnd())?"QUIET_HOURS":null;
        var items=status==null?installments.candidates(context,loan,policy.upcomingDays()).stream()
                .filter(item->!records.cooling(context,body.recipientId(),item.installmentId(),policy.intervalHours())).toList():List.<InstallmentReminderDirectory.Candidate>of();
        if(status==null) { status=items.isEmpty()?"NO_ELIGIBLE_ITEMS":"DELIVERED"; }
        var result=new Run(UUID.randomUUID(),loan,policy.revision(),body.recipientId(),status,items.size(),context.actor().userId(),context.now());
        records.run(context,result,body.reason());items.forEach(item->records.deliver(context,result,item));
        audit.appendChange(context.actor().userId(),"REMINDERS_RUN","LOAN",loan,body.reason(),Map.of("runId",result.id(),"policyRevision",policy.revision(),"delivered",result.deliveredCount(),"status",status));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public PageResponse<Run> history(UUID loan,int page,int size) { var context=access.current(false);manage(context,loan);return records.history(context,loan,page,size); }
    public PageResponse<Notice> inbox(boolean unread,int page,int size) { return records.inbox(access.current(false),unread,page,size); }
    public Dashboard dashboard() { return new Dashboard(records.count(access.current(false),true),"UNREAD_DELIVERY_SNAPSHOTS_WITH_CURRENT_SCOPE"); }
    public Acknowledged acknowledge(UUID id,String key) {
        var context=access.current(true);records.require(context,id);String operation="READ_NOTIFICATION:"+id;
        var replay=idempotency.replay(context.actor().userId(),operation,key,id,Acknowledged.class);if(replay.isPresent()) { return replay.get(); }
        if(records.acknowledge(context,id)) { audit.appendChange(context.actor().userId(),"NOTIFICATION_READ","NOTIFICATION",id,"Recipient acknowledged notification",Map.of()); }
        var result=new Acknowledged(id);idempotency.complete(context.actor().userId(),operation,key,id,result);return result;
    }
}
