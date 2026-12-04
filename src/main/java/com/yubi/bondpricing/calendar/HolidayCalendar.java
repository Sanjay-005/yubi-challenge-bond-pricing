package com.yubi.bondpricing.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Abstraction for market settlement and payment holiday calendars.
 */
public interface HolidayCalendar {

    String calendarCode();

    boolean isHoliday(LocalDate date);

    default boolean isBusinessDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !isHoliday(date);
    }
}
