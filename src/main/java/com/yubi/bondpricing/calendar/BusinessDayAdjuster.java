package com.yubi.bondpricing.calendar;

import com.yubi.bondpricing.domain.BusinessDayConvention;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Deterministic date adjuster implementing standard ISDA business day conventions.
 */
public final class BusinessDayAdjuster {

    private BusinessDayAdjuster() {
    }

    public static LocalDate adjust(LocalDate date, BusinessDayConvention convention, HolidayCalendar calendar) {
        Objects.requireNonNull(date, "date must not be null");
        Objects.requireNonNull(convention, "convention must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");

        if (convention == BusinessDayConvention.UNADJUSTED || calendar.isBusinessDay(date)) {
            return date;
        }

        return switch (convention) {
            case UNADJUSTED -> date;
            case FOLLOWING -> shiftForward(date, calendar);
            case MODIFIED_FOLLOWING -> {
                LocalDate forward = shiftForward(date, calendar);
                yield forward.getMonth() == date.getMonth() ? forward : shiftBackward(date, calendar);
            }
            case PRECEDING -> shiftBackward(date, calendar);
            case MODIFIED_PRECEDING -> {
                LocalDate backward = shiftBackward(date, calendar);
                yield backward.getMonth() == date.getMonth() ? backward : shiftForward(date, calendar);
            }
        };
    }

    private static LocalDate shiftForward(LocalDate date, HolidayCalendar calendar) {
        LocalDate cursor = date;
        int guard = 0;
        while (!calendar.isBusinessDay(cursor)) {
            cursor = cursor.plusDays(1);
            if (++guard > 366) {
                throw new IllegalStateException("Holiday calendar has >366 consecutive non-business days");
            }
        }
        return cursor;
    }

    private static LocalDate shiftBackward(LocalDate date, HolidayCalendar calendar) {
        LocalDate cursor = date;
        int guard = 0;
        while (!calendar.isBusinessDay(cursor)) {
            cursor = cursor.minusDays(1);
            if (++guard > 366) {
                throw new IllegalStateException("Holiday calendar has >366 consecutive non-business days");
            }
        }
        return cursor;
    }
}
