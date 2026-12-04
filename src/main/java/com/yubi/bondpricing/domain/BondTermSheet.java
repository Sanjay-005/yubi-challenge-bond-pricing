package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Immutable contractual specification of a fixed-income bond.
 */
public record BondTermSheet(
        String bondId,
        String issuer,
        BigDecimal faceValue,
        BigDecimal annualCouponRate,
        LocalDate issueDate,
        LocalDate maturityDate,
        CouponFrequency frequency,
        DayCountConvention dayCountConvention,
        BusinessDayConvention businessDayConvention,
        StubConvention stubConvention,
        String calendarCode,
        boolean accrualAdjusted,
        List<CouponStep> couponSteps,
        List<AmortizationStep> amortizationSchedule
) {
    public BondTermSheet {
        if (bondId == null || bondId.isBlank()) {
            throw new InvalidTermSheetException("bondId must not be blank");
        }
        issuer = (issuer == null || issuer.isBlank()) ? "UNKNOWN" : issuer;
        if (faceValue == null || faceValue.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTermSheetException("faceValue must be strictly positive");
        }
        if (annualCouponRate == null || annualCouponRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidTermSheetException("annualCouponRate must be non-negative");
        }
        if (issueDate == null || maturityDate == null || !maturityDate.isAfter(issueDate)) {
            throw new InvalidTermSheetException("maturityDate must be strictly after issueDate");
        }
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(dayCountConvention, "dayCountConvention must not be null");
        businessDayConvention = businessDayConvention == null ? BusinessDayConvention.MODIFIED_FOLLOWING : businessDayConvention;
        stubConvention = stubConvention == null ? StubConvention.SHORT_FIRST : stubConvention;
        calendarCode = (calendarCode == null || calendarCode.isBlank()) ? "IN_NSE" : calendarCode;

        couponSteps = couponSteps == null ? List.of() : couponSteps.stream()
                .sorted(Comparator.comparing(CouponStep::effectiveDate))
                .toList();

        amortizationSchedule = amortizationSchedule == null ? List.of() : amortizationSchedule.stream()
                .sorted(Comparator.comparing(AmortizationStep::paymentDate))
                .toList();

        BigDecimal totalAmort = amortizationSchedule.stream()
                .map(AmortizationStep::principalRepayment)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalAmort.compareTo(faceValue) > 0) {
            throw new InvalidTermSheetException("Total scheduled amortization exceeds faceValue");
        }
        for (AmortizationStep step : amortizationSchedule) {
            if (!step.paymentDate().isAfter(issueDate) || step.paymentDate().isAfter(maturityDate)) {
                throw new InvalidTermSheetException("Amortization paymentDate must fall within (issueDate, maturityDate]");
            }
        }
    }

    /**
     * Convenience factory for standard bullet fixed-rate bonds.
     */
    public static BondTermSheet bullet(
            String bondId,
            String issuer,
            BigDecimal faceValue,
            BigDecimal annualCouponRate,
            LocalDate issueDate,
            LocalDate maturityDate,
            CouponFrequency frequency,
            DayCountConvention dayCountConvention
    ) {
        return new BondTermSheet(
                bondId,
                issuer,
                faceValue,
                annualCouponRate,
                issueDate,
                maturityDate,
                frequency,
                dayCountConvention,
                BusinessDayConvention.MODIFIED_FOLLOWING,
                StubConvention.SHORT_FIRST,
                "IN_NSE",
                false,
                List.of(),
                List.of()
        );
    }
}
