package com.yubi.bondpricing.schedule;

import com.yubi.bondpricing.calendar.BusinessDayAdjuster;
import com.yubi.bondpricing.calendar.DayCountCalculator;
import com.yubi.bondpricing.calendar.HolidayCalendar;
import com.yubi.bondpricing.domain.*;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Generates deterministic coupon and principal cash-flow schedules with stub, holiday, step-up, and amortization support.
 */
public final class CashFlowScheduleGenerator {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final int MONETARY_SCALE = 8;

    private CashFlowScheduleGenerator() {
    }

    public static List<CashFlow> generate(BondTermSheet termSheet, HolidayCalendar calendar) {
        Objects.requireNonNull(termSheet, "termSheet must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");

        if (termSheet.frequency() == CouponFrequency.ZERO_COUPON) {
            return generateZeroCouponSchedule(termSheet, calendar);
        }

        List<LocalDate> unadjustedDates = buildUnadjustedPeriodBoundaries(
                termSheet.issueDate(),
                termSheet.maturityDate(),
                termSheet.frequency().monthsPerPeriod(),
                termSheet.stubConvention()
        );

        int periods = unadjustedDates.size() - 1;
        Map<Integer, BigDecimal> amortByPeriod = mapAmortizationToPeriods(
                termSheet, unadjustedDates, calendar);

        List<CashFlow> flows = new ArrayList<>(periods);
        BigDecimal remainingNotional = termSheet.faceValue();
        int freq = termSheet.frequency().periodsPerYear();

        for (int i = 0; i < periods; i++) {
            LocalDate rawStart = unadjustedDates.get(i);
            LocalDate rawEnd = unadjustedDates.get(i + 1);

            LocalDate adjStart = BusinessDayAdjuster.adjust(rawStart, termSheet.businessDayConvention(), calendar);
            LocalDate adjEnd = BusinessDayAdjuster.adjust(rawEnd, termSheet.businessDayConvention(), calendar);

            LocalDate accrualStart = termSheet.accrualAdjusted() ? adjStart : rawStart;
            LocalDate accrualEnd = termSheet.accrualAdjusted() ? adjEnd : rawEnd;
            if (accrualEnd.isBefore(accrualStart)) {
                accrualEnd = accrualStart;
            }

            BigDecimal effectiveRate = resolveCouponRate(termSheet, accrualStart);
            BigDecimal dcf = DayCountCalculator.yearFraction(
                    accrualStart,
                    accrualEnd,
                    rawStart,
                    rawEnd,
                    freq,
                    termSheet.dayCountConvention()
            );

            BigDecimal couponAmount = remainingNotional
                    .multiply(effectiveRate, MC)
                    .multiply(dcf, MC)
                    .setScale(MONETARY_SCALE, RoundingMode.HALF_EVEN);

            BigDecimal principalRepaid;
            if (i == periods - 1) {
                principalRepaid = remainingNotional;
            } else {
                principalRepaid = amortByPeriod.getOrDefault(i, BigDecimal.ZERO);
                if (principalRepaid.compareTo(remainingNotional) > 0) {
                    principalRepaid = remainingNotional;
                }
            }

            BigDecimal total = couponAmount.add(principalRepaid);
            flows.add(new CashFlow(
                    i + 1,
                    accrualStart,
                    accrualEnd,
                    adjEnd,
                    remainingNotional,
                    effectiveRate,
                    dcf,
                    couponAmount,
                    principalRepaid,
                    total
            ));

            remainingNotional = remainingNotional.subtract(principalRepaid);
        }

        return Collections.unmodifiableList(flows);
    }

    private static List<CashFlow> generateZeroCouponSchedule(BondTermSheet termSheet, HolidayCalendar calendar) {
        List<AmortizationStep> amortSteps = termSheet.amortizationSchedule();
        if (amortSteps.isEmpty()) {
            LocalDate payDate = BusinessDayAdjuster.adjust(
                    termSheet.maturityDate(), termSheet.businessDayConvention(), calendar);
            return List.of(new CashFlow(
                    1,
                    termSheet.issueDate(),
                    termSheet.maturityDate(),
                    payDate,
                    termSheet.faceValue(),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    termSheet.faceValue(),
                    termSheet.faceValue()
            ));
        }

        List<CashFlow> flows = new ArrayList<>();
        BigDecimal remaining = termSheet.faceValue();
        LocalDate prevDate = termSheet.issueDate();
        int seq = 1;

        for (AmortizationStep step : amortSteps) {
            if (step.paymentDate().equals(termSheet.maturityDate())) {
                continue;
            }
            LocalDate payDate = BusinessDayAdjuster.adjust(
                    step.paymentDate(), termSheet.businessDayConvention(), calendar);
            BigDecimal repay = step.principalRepayment().min(remaining);
            flows.add(new CashFlow(
                    seq++,
                    prevDate,
                    step.paymentDate(),
                    payDate,
                    remaining,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    repay,
                    repay
            ));
            remaining = remaining.subtract(repay);
            prevDate = step.paymentDate();
        }

        LocalDate matPay = BusinessDayAdjuster.adjust(
                termSheet.maturityDate(), termSheet.businessDayConvention(), calendar);
        flows.add(new CashFlow(
                seq,
                prevDate,
                termSheet.maturityDate(),
                matPay,
                remaining,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                remaining,
                remaining
        ));
        return Collections.unmodifiableList(flows);
    }

    private static List<LocalDate> buildUnadjustedPeriodBoundaries(
            LocalDate issueDate,
            LocalDate maturityDate,
            int periodMonths,
            StubConvention stub
    ) {
        if (stub == StubConvention.SHORT_LAST || stub == StubConvention.LONG_LAST) {
            boolean preserveEom = isEndOfMonth(issueDate);
            List<LocalDate> dates = new ArrayList<>();
            dates.add(issueDate);
            int k = 1;
            LocalDate boundaryAfterLast;
            while (true) {
                LocalDate next = stepMonths(issueDate, k * periodMonths, preserveEom);
                if (!next.isBefore(maturityDate)) {
                    boundaryAfterLast = next;
                    break;
                }
                dates.add(next);
                k++;
            }
            if (stub == StubConvention.LONG_LAST && dates.size() >= 2 && !boundaryAfterLast.equals(maturityDate)) {
                dates.remove(dates.size() - 1);
            }
            dates.add(maturityDate);
            return dates;
        }

        // Backward from maturityDate (NONE, SHORT_FIRST, LONG_FIRST)
        boolean preserveEom = isEndOfMonth(maturityDate);
        List<LocalDate> reversed = new ArrayList<>();
        reversed.add(maturityDate);
        int k = 1;
        boolean exactMatch = false;
        while (true) {
            LocalDate prev = stepMonths(maturityDate, -k * periodMonths, preserveEom);
            if (prev.equals(issueDate)) {
                reversed.add(issueDate);
                exactMatch = true;
                break;
            }
            if (prev.isBefore(issueDate)) {
                break;
            }
            reversed.add(prev);
            k++;
        }

        if (!exactMatch) {
            if (stub == StubConvention.NONE) {
                throw new InvalidTermSheetException(
                        "Issue and maturity dates do not align cleanly with periodMonths=" + periodMonths
                                + " under StubConvention.NONE");
            }
            reversed.add(issueDate);
        }

        Collections.reverse(reversed);
        if (stub == StubConvention.LONG_FIRST && !exactMatch && reversed.size() >= 3) {
            reversed.remove(1);
        }
        return reversed;
    }

    private static Map<Integer, BigDecimal> mapAmortizationToPeriods(
            BondTermSheet termSheet,
            List<LocalDate> unadjustedDates,
            HolidayCalendar calendar
    ) {
        if (termSheet.amortizationSchedule().isEmpty()) {
            return Map.of();
        }
        Map<Integer, BigDecimal> map = new HashMap<>();
        int periods = unadjustedDates.size() - 1;
        for (AmortizationStep step : termSheet.amortizationSchedule()) {
            int matchedPeriod = periods - 1;
            for (int i = 0; i < periods; i++) {
                LocalDate adjEnd = BusinessDayAdjuster.adjust(
                        unadjustedDates.get(i + 1), termSheet.businessDayConvention(), calendar);
                if (!step.paymentDate().isAfter(unadjustedDates.get(i + 1)) || !step.paymentDate().isAfter(adjEnd)) {
                    matchedPeriod = i;
                    break;
                }
            }
            map.merge(matchedPeriod, step.principalRepayment(), BigDecimal::add);
        }
        return map;
    }

    private static BigDecimal resolveCouponRate(BondTermSheet termSheet, LocalDate accrualStart) {
        BigDecimal rate = termSheet.annualCouponRate();
        for (CouponStep step : termSheet.couponSteps()) {
            if (!step.effectiveDate().isAfter(accrualStart)) {
                rate = step.annualRate();
            } else {
                break;
            }
        }
        return rate;
    }

    private static LocalDate stepMonths(LocalDate anchor, int monthsDelta, boolean preserveEom) {
        YearMonth ym = YearMonth.from(anchor).plusMonths(monthsDelta);
        if (preserveEom) {
            return ym.atEndOfMonth();
        }
        int day = Math.min(anchor.getDayOfMonth(), ym.lengthOfMonth());
        return ym.atDay(day);
    }

    private static boolean isEndOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }
}
