package com.yubi.bondpricing;

import com.yubi.bondpricing.calendar.SetHolidayCalendar;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.schedule.CashFlowScheduleGenerator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CashFlowScheduleGeneratorTest {

    private final SetHolidayCalendar calendar = SetHolidayCalendar.weekendOnly("TEST");

    @Test
    void preservesEndOfMonthDatesAcrossLeapAndShortMonths() {
        BondTermSheet bond = new BondTermSheet(
                "EOM-BOND",
                "TestIssuer",
                new BigDecimal("1000"),
                new BigDecimal("0.08"),
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2026, 2, 28),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US,
                BusinessDayConvention.UNADJUSTED,
                StubConvention.NONE,
                "TEST",
                false,
                List.of(),
                List.of()
        );

        List<CashFlow> flows = CashFlowScheduleGenerator.generate(bond, calendar);
        assertThat(flows).hasSize(4);
        assertThat(flows.get(0).paymentDate()).isEqualTo(LocalDate.of(2024, 8, 31));
        assertThat(flows.get(1).paymentDate()).isEqualTo(LocalDate.of(2025, 2, 28));
        assertThat(flows.get(2).paymentDate()).isEqualTo(LocalDate.of(2025, 8, 31));
        assertThat(flows.get(3).paymentDate()).isEqualTo(LocalDate.of(2026, 2, 28));
    }

    @Test
    void stubNoneRejectsMisalignedDates() {
        BondTermSheet misaligned = new BondTermSheet(
                "BAD-STUB",
                "TestIssuer",
                new BigDecimal("1000"),
                new BigDecimal("0.08"),
                LocalDate.of(2025, 1, 10),
                LocalDate.of(2026, 6, 30),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.ACT_365F,
                BusinessDayConvention.MODIFIED_FOLLOWING,
                StubConvention.NONE,
                "TEST",
                false,
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> CashFlowScheduleGenerator.generate(misaligned, calendar))
                .isInstanceOf(InvalidTermSheetException.class);
    }

    @Test
    void stepUpAndAmortizingBondConservesExactPrincipal() {
        BondTermSheet bond = new BondTermSheet(
                "AMORT-STEP",
                "YubiCorp",
                new BigDecimal("1000.00"),
                new BigDecimal("0.08"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2028, 1, 15),
                CouponFrequency.ANNUAL,
                DayCountConvention.ACT_365F,
                BusinessDayConvention.UNADJUSTED,
                StubConvention.NONE,
                "TEST",
                false,
                List.of(new CouponStep(LocalDate.of(2026, 1, 15), new BigDecimal("0.10"))),
                List.of(
                        new AmortizationStep(LocalDate.of(2026, 1, 15), new BigDecimal("300.00")),
                        new AmortizationStep(LocalDate.of(2027, 1, 15), new BigDecimal("300.00"))
                )
        );

        List<CashFlow> flows = CashFlowScheduleGenerator.generate(bond, calendar);
        assertThat(flows).hasSize(3);
        assertThat(flows.get(0).couponRate()).isEqualByComparingTo("0.08");
        assertThat(flows.get(1).couponRate()).isEqualByComparingTo("0.10");
        assertThat(flows.get(1).remainingNotional()).isEqualByComparingTo("700.00");
        assertThat(flows.get(2).remainingNotional()).isEqualByComparingTo("400.00");
        assertThat(flows.get(2).principalAmount()).isEqualByComparingTo("400.00");

        BigDecimal totalPrincipal = flows.stream()
                .map(CashFlow::principalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalPrincipal).isEqualByComparingTo("1000.00");
    }
}
