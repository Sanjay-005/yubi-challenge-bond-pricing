package com.yubi.bondpricing.calendar;

import com.yubi.bondpricing.domain.DayCountConvention;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Exact BigDecimal day-count fraction calculator across standard fixed-income conventions.
 */
public final class DayCountCalculator {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final BigDecimal DAYS_360 = BigDecimal.valueOf(360);
    private static final BigDecimal DAYS_365 = BigDecimal.valueOf(365);

    private DayCountCalculator() {
    }

    public static BigDecimal yearFraction(
            LocalDate start,
            LocalDate end,
            DayCountConvention convention
    ) {
        return yearFraction(start, end, null, null, 0, convention);
    }

    public static BigDecimal yearFraction(
            LocalDate start,
            LocalDate end,
            LocalDate periodStart,
            LocalDate periodEnd,
            int frequencyPerYear,
            DayCountConvention convention
    ) {
        Objects.requireNonNull(start, "start must not be null");
        Objects.requireNonNull(end, "end must not be null");
        Objects.requireNonNull(convention, "convention must not be null");

        if (end.isBefore(start)) {
            throw new IllegalArgumentException("end date (" + end + ") must not precede start date (" + start + ")");
        }
        if (start.equals(end)) {
            return BigDecimal.ZERO;
        }

        return switch (convention) {
            case ACT_360 -> BigDecimal.valueOf(ChronoUnit.DAYS.between(start, end)).divide(DAYS_360, MC);
            case ACT_365F -> BigDecimal.valueOf(ChronoUnit.DAYS.between(start, end)).divide(DAYS_365, MC);
            case THIRTY_360_US -> thirty360Us(start, end);
            case THIRTY_E_360 -> thirtyE360(start, end);
            case ACT_ACT_ISDA -> actActIsda(start, end);
            case ACT_ACT_ICMA -> actActIcma(start, end, periodStart, periodEnd, frequencyPerYear);
        };
    }

    private static BigDecimal thirty360Us(LocalDate start, LocalDate end) {
        int y1 = start.getYear();
        int m1 = start.getMonthValue();
        int d1 = start.getDayOfMonth();

        int y2 = end.getYear();
        int m2 = end.getMonthValue();
        int d2 = end.getDayOfMonth();

        boolean startEndOfFeb = isEndOfFebruary(start);
        boolean endEndOfFeb = isEndOfFebruary(end);

        if (startEndOfFeb && endEndOfFeb) {
            d2 = 30;
        }
        if (startEndOfFeb) {
            d1 = 30;
        }
        if (d2 == 31 && (d1 == 30 || d1 == 31)) {
            d2 = 30;
        }
        if (d1 == 31) {
            d1 = 30;
        }

        long numerator = 360L * (y2 - y1) + 30L * (m2 - m1) + (d2 - d1);
        return BigDecimal.valueOf(numerator).divide(DAYS_360, MC);
    }

    private static BigDecimal thirtyE360(LocalDate start, LocalDate end) {
        int y1 = start.getYear();
        int m1 = start.getMonthValue();
        int d1 = Math.min(start.getDayOfMonth(), 30);

        int y2 = end.getYear();
        int m2 = end.getMonthValue();
        int d2 = Math.min(end.getDayOfMonth(), 30);

        long numerator = 360L * (y2 - y1) + 30L * (m2 - m1) + (d2 - d1);
        return BigDecimal.valueOf(numerator).divide(DAYS_360, MC);
    }

    private static BigDecimal actActIsda(LocalDate start, LocalDate end) {
        BigDecimal total = BigDecimal.ZERO;
        for (int year = start.getYear(); year <= end.getYear(); year++) {
            LocalDate segStart = (year == start.getYear()) ? start : LocalDate.of(year, 1, 1);
            LocalDate segEnd = (year == end.getYear()) ? end : LocalDate.of(year + 1, 1, 1);
            long days = ChronoUnit.DAYS.between(segStart, segEnd);
            if (days > 0) {
                BigDecimal denom = BigDecimal.valueOf(Year.isLeap(year) ? 366L : 365L);
                total = total.add(BigDecimal.valueOf(days).divide(denom, MC), MC);
            }
        }
        return total;
    }

    private static BigDecimal actActIcma(
            LocalDate start,
            LocalDate end,
            LocalDate periodStart,
            LocalDate periodEnd,
            int frequencyPerYear
    ) {
        if (periodStart == null || periodEnd == null || frequencyPerYear <= 0 || !periodEnd.isAfter(periodStart)) {
            return actActIsda(start, end);
        }
        long actualDays = ChronoUnit.DAYS.between(start, end);
        long periodDays = ChronoUnit.DAYS.between(periodStart, periodEnd);
        BigDecimal denom = BigDecimal.valueOf(periodDays).multiply(BigDecimal.valueOf(frequencyPerYear), MC);
        return BigDecimal.valueOf(actualDays).divide(denom, MC);
    }

    private static boolean isEndOfFebruary(LocalDate date) {
        return date.getMonthValue() == 2 && date.getDayOfMonth() == date.lengthOfMonth();
    }
}
