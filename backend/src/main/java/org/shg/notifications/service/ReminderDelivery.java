package org.shg.notifications.service;

import java.time.ZoneId;
import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.contract.InstallmentReminderDirectory;
import org.shg.notifications.api.NotificationController.*;
import org.shg.notifications.domain.ReminderTiming;
import org.shg.notifications.repository.NotificationRepository;
import org.shg.shared.security.SessionIdentity;
import org.shg.submissions.contract.PaymentReminderDirectory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Caller must authorize the manager and recipient while holding the authorization policy lock. */
@Service @Transactional(propagation=Propagation.MANDATORY)
public class ReminderDelivery {
    private final NotificationRepository records;
    private final InstallmentReminderDirectory installments;
    private final PaymentReminderDirectory payments;
    private final AuditWriter audit;
    private final ZoneId zone;
    public ReminderDelivery(NotificationRepository records,InstallmentReminderDirectory installments,PaymentReminderDirectory payments,AuditWriter audit,
            @Value("${shg.business-zone:Asia/Kolkata}") String zone) {
        this.records=records;this.installments=installments;this.payments=payments;this.audit=audit;this.zone=ZoneId.of(zone);
    }
    public Run deliver(Context context,UUID loan,UUID recipient,Policy policy,boolean paymentReview,String reason) {
        String status=!policy.enabled()?"DISABLED":ReminderTiming.quiet(context.now().atZone(zone).toLocalTime(),policy.quietStart(),policy.quietEnd())?"QUIET_HOURS":null;
        var installmentItems=!paymentReview && status==null?installments.candidates(context,loan,policy.upcomingDays()).stream()
                .filter(item->!records.cooling(context,recipient,item.installmentId(),policy.intervalHours())).toList():List.<InstallmentReminderDirectory.Candidate>of();
        // This is an authorization projection for the intended recipient, never a thread-local login/session.
        var recipientContext=new Context(new SessionIdentity(recipient,"reminder-recipient",0),context.now(),context.today());
        var paymentItems=paymentReview && status==null?payments.candidates(recipientContext,loan).stream()
                .filter(item->!records.paymentCooling(context,recipient,item.submissionId(),item.kind(),policy.intervalHours())).toList():List.<PaymentReminderDirectory.Candidate>of();
        int count=installmentItems.size()+paymentItems.size();if(status==null) { status=count==0?"NO_ELIGIBLE_ITEMS":"DELIVERED"; }
        var result=new Run(UUID.randomUUID(),loan,policy.revision(),recipient,status,count,context.actor().userId(),context.now());
        records.run(context,result,reason);installmentItems.forEach(item->records.deliver(context,result,item));paymentItems.forEach(item->records.deliverPayment(context,result,item));
        audit.appendChange(context.actor().userId(),"REMINDERS_RUN","LOAN",loan,reason,Map.of("runId",result.id(),"policyRevision",policy.revision(),"delivered",count,"status",status,"category",paymentReview?"PAYMENT_REVIEW":"INSTALLMENTS"));
        return result;
    }
}
