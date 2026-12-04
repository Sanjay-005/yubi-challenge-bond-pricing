package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Complete deterministic valuation output including price, risk sensitivities, and schedule.
 */
public record PricingResult(
        String bondId,
        LocalDate valuationDate,
        BigDecimal dirtyPrice,
        BigDecimal cleanPrice,
        BigDecimal accruedInterest,
        BigDecimal yieldToMaturity,
        BigDecimal zSpreadBps,
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal dv01,
        BigDecimal convexity,
        String inputChecksumSha256,
        List<CashFlow> futureCashFlows
) {
}
