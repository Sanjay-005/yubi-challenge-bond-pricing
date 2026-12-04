package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Demand curve elasticity analysis and uniform-price auction clearing result.
 */
public record ElasticityResult(
        String bondId,
        BigDecimal targetSupply,
        BigDecimal referencePrice,
        BigDecimal shockedPrice,
        BigDecimal demandAtReference,
        BigDecimal demandAtShocked,
        BigDecimal arcPriceElasticity,
        BigDecimal pointPriceElasticity,
        BigDecimal clearingPrice,
        BigDecimal clearingYield,
        BigDecimal totalAllocatedQuantity,
        BigDecimal subscriptionRatio,
        List<BidAllocation> allocations
) {
    public record BidAllocation(
            String bidderId,
            BigDecimal limitPrice,
            BigDecimal requestedQuantity,
            BigDecimal allocatedQuantity
    ) {
    }
}
