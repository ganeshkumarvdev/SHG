package org.shg.notifications.service;

import java.time.Clock;
import org.shg.notifications.repository.ReminderScheduleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component @EnableScheduling
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix="shg.reminders",name="scheduler-enabled",havingValue="true")
public class ReminderWorker {
    private static final Logger LOG=LoggerFactory.getLogger(ReminderWorker.class);
    private final ReminderScheduleRepository records;
    private final ScheduledReminderProcessor processor;
    private final Clock clock;
    public ReminderWorker(ReminderScheduleRepository records,ScheduledReminderProcessor processor,Clock clock) { this.records=records;this.processor=processor;this.clock=clock; }
    @Scheduled(fixedDelayString="${shg.reminders.worker-delay-ms:60000}",initialDelayString="${shg.reminders.worker-delay-ms:60000}")
    public void tick() {
        try {
            for(var id:records.due(clock.instant())) {
                try { processor.process(id); }
                catch(RuntimeException failure) {
                    LOG.warn("Scheduled reminder rolled back: scheduleRevisionId={}, type={}",id,failure.getClass().getSimpleName());
                    try { processor.recordFailure(id); }
                    catch(RuntimeException unavailable) { LOG.warn("Reminder failure history unavailable: scheduleRevisionId={}, type={}",id,unavailable.getClass().getSimpleName()); }
                }
            }
        } catch(RuntimeException failure) { LOG.warn("Reminder polling unavailable: type={}",failure.getClass().getSimpleName()); }
    }
}
