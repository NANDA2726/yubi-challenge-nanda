package com.nanda.bond.schedule;

import java.time.LocalDate;
import java.util.Objects;

public enum BusinessDayConvention {

    UNADJUSTED {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            Objects.requireNonNull(date, "date must not be null");
            return date;
        }
    },

    /** Next business day. */
    FOLLOWING {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            return rollForward(date, calendar);
        }
    },

    /** Next business day, unless that crosses into the next month; then the previous business day. */
    MODIFIED_FOLLOWING {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            LocalDate forward = rollForward(date, calendar);
            return forward.getMonth() == date.getMonth() ? forward : rollBackward(date, calendar);
        }
    },

    /** Previous business day. */
    PRECEDING {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            return rollBackward(date, calendar);
        }
    };

    public abstract LocalDate adjust(LocalDate date, HolidayCalendar calendar);

    private static final int MAX_ROLL_DAYS = 31;

    static LocalDate rollForward(LocalDate date, HolidayCalendar calendar) {
        Objects.requireNonNull(date, "date must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        LocalDate d = date;
        for (int i = 0; i <= MAX_ROLL_DAYS; i++) {
            if (calendar.isBusinessDay(d)) {
                return d;
            }
            d = d.plusDays(1);
        }
        throw new IllegalStateException("no business day within " + MAX_ROLL_DAYS + " days after " + date);
    }

    static LocalDate rollBackward(LocalDate date, HolidayCalendar calendar) {
        Objects.requireNonNull(date, "date must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        LocalDate d = date;
        for (int i = 0; i <= MAX_ROLL_DAYS; i++) {
            if (calendar.isBusinessDay(d)) {
                return d;
            }
            d = d.minusDays(1);
        }
        throw new IllegalStateException("no business day within " + MAX_ROLL_DAYS + " days before " + date);
    }
}