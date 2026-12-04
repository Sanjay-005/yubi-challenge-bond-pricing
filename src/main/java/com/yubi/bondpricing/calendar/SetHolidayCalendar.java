package com.yubi.bondpricing.calendar;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Immutable holiday calendar backed by a pre-indexed set of market holidays.
 */
public final class SetHolidayCalendar implements HolidayCalendar {

    private final String calendarCode;
    private final Set<LocalDate> holidays;

    public SetHolidayCalendar(String calendarCode, Set<LocalDate> holidays) {
        this.calendarCode = calendarCode;
        this.holidays = holidays == null ? Set.of() : Collections.unmodifiableSet(new HashSet<>(holidays));
    }

    public static SetHolidayCalendar weekendOnly(String calendarCode) {
        return new SetHolidayCalendar(calendarCode, Set.of());
    }

    @Override
    public String calendarCode() {
        return calendarCode;
    }

    @Override
    public boolean isHoliday(LocalDate date) {
        return holidays.contains(date);
    }

    public Set<LocalDate> holidays() {
        return holidays;
    }
}
