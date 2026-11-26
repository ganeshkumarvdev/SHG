package org.shg.notifications.service;

import java.time.ZoneId;
import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.ReminderDelegationGuard;
import org.shg.loans.contract.LoanFinancialDirectory;
import org.shg.notifications.api.ReminderScheduleController.Category;
import org.shg.notifications.repository.NotificationRepository;
import org.shg.notifications.repository.ReminderScheduleRepository;
import org.shg.roles.contract.ReminderRecipientDirectory;
import org.shg.shared.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScheduledReminderProcessor {
    private final ReminderDelegationGuard authority;
    private final LoanFinancialDirectory loans;
    private final ReminderRecipientDirectory recipients;
    private final NotificationRepository policies;
    private final ReminderScheduleRepository records;
    private final ReminderDelivery delivery;
    private final AuditWriter audit;
    private final String zone;
    public ScheduledReminderProcessor(ReminderDelegationGuard authority,LoanFinancialDirectory loans,ReminderRecipientDirectory recipients,NotificationRepository policies,
            ReminderScheduleRepository records,ReminderDelivery delivery,AuditWriter audit,@Value("${shg.business-zone:Asia/Kolkata}") String zone) {
        this.authority=authority;this.loans=loans;this.recipients=recipients;this.policies=policies;this.records=records;this.delivery=delivery;this.audit=audit;this.zone=ZoneId.of(zone).getId();
    }
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void process(UUID id) {
        authority.lock();var schedule=records.currentById(id);if(schedule==null || !schedule.enabled()) { return; }
        var context=authority.context(schedule.configuredBy(),schedule.authorizationVersion());if(!records.due(id,context.now())) { return; }
        String status=null;UUID run=null;
        if(!authority.authorized(context)) { status="AUTHORIZATION_REVOKED"; }
        if(status==null && !loans.canRead(context,schedule.loanId())) { status="AUTHORIZATION_REVOKED"; }
        if(status==null) {
            try { recipients.require(context,schedule.loanId(),schedule.recipientId()); }
            catch(ApiException denied) { if(!denied.code().equals("REMINDER_RECIPIENT_UNAVAILABLE")) { throw denied; }status="RECIPIENT_UNAVAILABLE"; }
        }
        if(status==null) {
            var policy=policies.policy(context,schedule.loanId(),zone,true);
            if(policy.revision()!=schedule.policyRevision()) { status="STALE_POLICY"; }
            else {
                var result=delivery.deliver(context,schedule.loanId(),schedule.recipientId(),policy,schedule.category()==Category.PAYMENT_REVIEW,
                        "Scheduled reminder delegation "+schedule.id());status=result.status();run=result.id();
            }
        }
        records.attempt(id,context.now(),status,run);
        audit.appendChange(schedule.configuredBy(),"REMINDER_SCHEDULE_ATTEMPTED","LOAN",schedule.loanId(),"Scheduled reminder delegation "+id,
                Map.of("scheduleRevisionId",id,"category",schedule.category().name(),"status",status));
    }
    /** A separate transaction records safe retry/backoff metadata after a delivery transaction rolled back. */
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void recordFailure(UUID id) {
        authority.lock();var schedule=records.currentById(id);if(schedule==null || !schedule.enabled()) { return; }
        var context=authority.context(schedule.configuredBy(),schedule.authorizationVersion());if(!records.due(id,context.now())) { return; }
        records.attempt(id,context.now(),"FAILED",null);
        audit.appendChange(schedule.configuredBy(),"REMINDER_SCHEDULE_ATTEMPTED","LOAN",schedule.loanId(),"Scheduled reminder delivery rolled back",
                Map.of("scheduleRevisionId",id,"status","FAILED"));
    }
}
