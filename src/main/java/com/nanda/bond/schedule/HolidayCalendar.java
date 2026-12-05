package com.nanda.bond.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

@FunctionalInterface
public interface HolidayCalendar {

    boolean isBusinessDay(LocalDate date);

    /** Saturdays and Sundays are non-business days; nothing else. */
    static HolidayCalendar weekendsOnly() {
        return d -> {
            DayOfWeek w = d.getDayOfWeek();
            return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY;
        };
    }

    /** Weekends plus the supplied holiday dates. */
    static HolidayCalendar withHolidays(Collection<LocalDate> holidays) {
        Set<LocalDate> set = Set.copyOf(holidays);
        return d -> {
            DayOfWeek w = d.getDayOfWeek();
            return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !set.contains(d);
        };
    }
}