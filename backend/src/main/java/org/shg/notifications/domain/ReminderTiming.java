package org.shg.notifications.domain;

import java.time.LocalTime;

public final class ReminderTiming {
    private ReminderTiming() { }
    public static void validate(LocalTime start,LocalTime end) {
        if((start==null)!=(end==null) || (start!=null && start.equals(end))) {
            throw new IllegalArgumentException("Provide distinct quiet-hour start/end times, or omit both.");
        }
        if((start!=null && (start.getNano()!=0 || start.getSecond()!=0)) || (end!=null && (end.getNano()!=0 || end.getSecond()!=0))) {
            throw new IllegalArgumentException("Quiet hours use whole minutes.");
        }
    }
    public static boolean quiet(LocalTime now,LocalTime start,LocalTime end) {
        if(start==null) { return false; }
        return start.isBefore(end)?!now.isBefore(start)&&now.isBefore(end):!now.isBefore(start)||now.isBefore(end);
    }
}
