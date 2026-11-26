package org.shg.notifications.service;

import java.time.ZoneId;
import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.contract.LoanFinancialDirectory;
import org.shg.notifications.api.ReminderScheduleController.*;
import org.shg.notifications.repository.NotificationRepository;
import org.shg.notifications.repository.ReminderScheduleRepository;
import org.shg.roles.contract.ReminderRecipientDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class ReminderScheduleService {
    private final DataAccessGuard access;
    private final AdministrationGuard admin;
    private final LoanFinancialDirectory loans;
    private final ReminderRecipientDirectory recipients;
    private final NotificationRepository policies;
    private final ReminderScheduleRepository records;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    private final String zone;
    public ReminderScheduleService(DataAccessGuard access,AdministrationGuard admin,LoanFinancialDirectory loans,ReminderRecipientDirectory recipients,
            NotificationRepository policies,ReminderScheduleRepository records,AuditWriter audit,IdempotencyStore idempotency,@Value("${shg.business-zone:Asia/Kolkata}") String zone) {
        this.access=access;this.admin=admin;this.loans=loans;this.recipients=recipients;this.policies=policies;this.records=records;this.audit=audit;this.idempotency=idempotency;this.zone=ZoneId.of(zone).getId();
    }
    private void manage(Context context,UUID loan) { admin.require("REMINDER_SEND",false);loans.requireRead(context,loan); }
    public Schedule configure(UUID loan,UUID recipient,Category category,String key,Body body) {
        var context=access.current(true);manage(context,loan);String operation="SCHEDULE_REMINDERS:"+loan+":"+recipient;
        record Fingerprint(Category category,Body body) { }
        var fingerprint=new Fingerprint(category,body);var replay=idempotency.replay(context.actor().userId(),operation,key,fingerprint,Schedule.class);if(replay.isPresent()) { return replay.get(); }
        var policy=policies.policy(context,loan,zone,true);if(policy.revision()!=body.policyRevision()) { throw ApiException.conflict(); }
        if(body.enabled()) { recipients.require(context,loan,recipient); }
        var current=records.current(context,loan,recipient,category);int revision=current==null?0:current.revision();if(revision!=body.expectedRevision()) { throw ApiException.conflict(); }
        var result=records.insert(context,loan,recipient,category,revision+1,body);
        audit.appendChange(context.actor().userId(),"REMINDER_SCHEDULE_CONFIGURED","LOAN",loan,body.reason(),Map.of("scheduleRevisionId",result.id(),"revision",result.revision(),"category",category.name(),"enabled",body.enabled()));
        idempotency.complete(context.actor().userId(),operation,key,fingerprint,result);return result;
    }
    public PageResponse<Schedule> list(UUID loan,UUID recipient,Category category,int page,int size) { var context=access.current(false);manage(context,loan);return records.list(context,loan,recipient,category,page,size); }
    public PageResponse<Attempt> attempts(UUID loan,int page,int size) { var context=access.current(false);manage(context,loan);return records.attempts(context,loan,page,size); }
}
