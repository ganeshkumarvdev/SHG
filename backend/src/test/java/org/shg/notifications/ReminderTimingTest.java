package org.shg.notifications;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.shg.notifications.domain.ReminderTiming;
import static org.junit.jupiter.api.Assertions.*;

class ReminderTimingTest {
    @Test void overnightQuietHoursIncludeStartAndExcludeEnd() {
        var start=LocalTime.of(22,0);var end=LocalTime.of(7,0);
        assertTrue(ReminderTiming.quiet(start,start,end));
        assertTrue(ReminderTiming.quiet(LocalTime.MIDNIGHT,start,end));
        assertTrue(ReminderTiming.quiet(LocalTime.of(6,59),start,end));
        assertFalse(ReminderTiming.quiet(end,start,end));
        assertFalse(ReminderTiming.quiet(LocalTime.NOON,start,end));
    }
    @Test void sameDayQuietHoursAndDisabledWindow() {
        var start=LocalTime.of(10,0);var end=LocalTime.of(12,0);
        assertTrue(ReminderTiming.quiet(start,start,end));
        assertFalse(ReminderTiming.quiet(end,start,end));
        assertFalse(ReminderTiming.quiet(LocalTime.of(9,59),start,end));
        assertFalse(ReminderTiming.quiet(LocalTime.NOON,null,null));
        ReminderTiming.validate(null,null);
    }
    @Test void ambiguousOrSubMinuteWindowsAreRejected() {
        assertThrows(IllegalArgumentException.class,()->ReminderTiming.validate(LocalTime.NOON,null));
        assertThrows(IllegalArgumentException.class,()->ReminderTiming.validate(LocalTime.NOON,LocalTime.NOON));
        assertThrows(IllegalArgumentException.class,()->ReminderTiming.validate(LocalTime.of(10,0,1),LocalTime.NOON));
    }
}
