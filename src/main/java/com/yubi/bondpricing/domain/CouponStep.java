package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Scheduled step-up or step-down annual coupon rate effective from {@code effectiveDate}.
 */
public record CouponStep(LocalDate effectiveDate, BigDecimal annualRate) {
    public CouponStep {
        if (effectiveDate == null) {
            throw new InvalidTermSheetException("CouponStep effectiveDate must not be null");
        }
        if (annualRate == null || annualRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidTermSheetException("CouponStep annualRate must be non-negative");
        }
    }
}
