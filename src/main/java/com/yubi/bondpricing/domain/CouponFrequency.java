package com.yubi.bondpricing.domain;

/**
 * Coupon payment frequency per calendar year.
 */
public enum CouponFrequency {
    ANNUAL(1, 12),
    SEMI_ANNUAL(2, 6),
    QUARTERLY(4, 3),
    MONTHLY(12, 1),
    ZERO_COUPON(0, 0);

    private final int periodsPerYear;
    private final int monthsPerPeriod;

    CouponFrequency(int periodsPerYear, int monthsPerPeriod) {
        this.periodsPerYear = periodsPerYear;
        this.monthsPerPeriod = monthsPerPeriod;
    }

    public int periodsPerYear() {
        return periodsPerYear;
    }

    public int monthsPerPeriod() {
        return monthsPerPeriod;
    }

    public int compoundingPeriodsPerYear() {
        return periodsPerYear == 0 ? 2 : periodsPerYear;
    }
}
