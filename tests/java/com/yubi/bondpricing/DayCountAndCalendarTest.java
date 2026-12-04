package com.yubi.bondpricing;

import com.yubi.bondpricing.calendar.BusinessDayAdjuster;
import com.yubi.bondpricing.calendar.DayCountCalculator;
import com.yubi.bondpricing.calendar.SetHolidayCalendar;
import com.yubi.bondpricing.domain.BusinessDayConvention;
import com.yubi.bondpricing.domain.DayCountConvention;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DayCountAndCalendarTest {

    @Test
    void actActIsdaSplitsLeapAndNonLeapYearsAdditively() {
        LocalDate start = LocalDate.of(2024, 12, 30); // 2024 is leap (366)
        LocalDate mid = LocalDate.of(2025, 1, 1);
        LocalDate end = LocalDate.of(2025, 1, 3);    // 2025 is non-leap (365)

        BigDecimal dcf1 = DayCountCalculator.yearFraction(start, mid, DayCountConvention.ACT_ACT_ISDA);
        BigDecimal dcf2 = DayCountCalculator.yearFraction(mid, end, DayCountConvention.ACT_ACT_ISDA);
        BigDecimal dcfFull = DayCountCalculator.yearFraction(start, end, DayCountConvention.ACT_ACT_ISDA);

        assertThat(dcf1.add(dcf2)).isCloseTo(dcfFull, org.assertj.core.data.Offset.offset(new BigDecimal("1E-30")));
        assertThat(dcf1.doubleValue()).isCloseTo(2.0 / 366.0, org.assertj.core.data.Offset.offset(1e-12));
        assertThat(dcf2.doubleValue()).isCloseTo(2.0 / 365.0, org.assertj.core.data.Offset.offset(1e-12));
    }

    @Test
    void thirty360UsHandlesEndOfFebruaryAnd31stDayRules() {
        LocalDate febEnd = LocalDate.of(2025, 2, 28);
        LocalDate mar31 = LocalDate.of(2025, 3, 31);
        BigDecimal dcf = DayCountCalculator.yearFraction(febEnd, mar31, DayCountConvention.THIRTY_360_US);
        // start is end-of-Feb -> d1=30; d2=31 and d1=30 -> d2=30 => (30*(3-2) + (30-30))/360 = 30/360
        assertThat(dcf.doubleValue()).isCloseTo(30.0 / 360.0, org.assertj.core.data.Offset.offset(1e-12));

        LocalDate leapFeb = LocalDate.of(2024, 2, 29);
        LocalDate nextFeb = LocalDate.of(2025, 2, 28);
        BigDecimal oneYear = DayCountCalculator.yearFraction(leapFeb, nextFeb, DayCountConvention.THIRTY_360_US);
        assertThat(oneYear.doubleValue()).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-12));
    }

    @Test
    void actActIcmaGivesExactReciprocalFrequencyOnFullPeriod() {
        LocalDate pStart = LocalDate.of(2025, 1, 15);
        LocalDate pEnd = LocalDate.of(2025, 7, 15);
        BigDecimal full = DayCountCalculator.yearFraction(
                pStart, pEnd, pStart, pEnd, 2, DayCountConvention.ACT_ACT_ICMA);
        assertThat(full).isEqualByComparingTo(new BigDecimal("0.5"));
    }

    @Test
    void modifiedFollowingRollsBackwardAtMonthEndAndSkipsHolidays() {
        // 2026-10-31 is Saturday; Nov 1 is Sunday -> Following is Nov 2 (different month) -> rolls back to Oct 30 (Friday)
        SetHolidayCalendar cal = new SetHolidayCalendar("IN_NSE", Set.of(LocalDate.of(2026, 10, 30)));
        LocalDate oct31 = LocalDate.of(2026, 10, 31);

        LocalDate following = BusinessDayAdjuster.adjust(oct31, BusinessDayConvention.FOLLOWING, cal);
        LocalDate modFollowing = BusinessDayAdjuster.adjust(oct31, BusinessDayConvention.MODIFIED_FOLLOWING, cal);

        assertThat(following).isEqualTo(LocalDate.of(2026, 11, 2));
        // Oct 30 is holiday, so Modified Following goes back to Thursday Oct 29
        assertThat(modFollowing).isEqualTo(LocalDate.of(2026, 10, 29));
    }

    @Test
    void endDateBeforeStartDateThrows() {
        assertThatThrownBy(() -> DayCountCalculator.yearFraction(
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1), DayCountConvention.ACT_365F))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
