package com.yubi.bondpricing.domain;

import java.math.BigDecimal;

/**
 * Single institutional investor limit order bid for primary/secondary bond book-building.
 */
public record DemandBid(
        String bidderId,
        BigDecimal limitPrice,
        BigDecimal requestedQuantity
) {
    public DemandBid {
        if (bidderId == null || bidderId.isBlank()) {
            throw new IllegalArgumentException("bidderId must not be blank");
        }
        if (limitPrice == null || limitPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("limitPrice must be strictly positive");
        }
        if (requestedQuantity == null || requestedQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("requestedQuantity must be strictly positive");
        }
    }
}
