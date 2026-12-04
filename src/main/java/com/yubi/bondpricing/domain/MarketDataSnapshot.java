package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Point-in-time market data input for valuation.
 */
public record MarketDataSnapshot(
        LocalDate valuationDate,
        YieldCurve yieldCurve,
        BigDecimal creditSpreadBps,
        BigDecimal liquiditySpreadBps,
        BigDecimal quotedYield
) {
    private static final BigDecimal BPS_DIVISOR = BigDecimal.valueOf(10_000);

    public MarketDataSnapshot {
        Objects.requireNonNull(valuationDate, "valuationDate must not be null");
        creditSpreadBps = creditSpreadBps == null ? BigDecimal.ZERO : creditSpreadBps;
        liquiditySpreadBps = liquiditySpreadBps == null ? BigDecimal.ZERO : liquiditySpreadBps;
        if (yieldCurve == null && quotedYield == null) {
            throw new MarketDataException("Either yieldCurve or quotedYield must be provided");
        }
    }

    public static MarketDataSnapshot fromYield(LocalDate valuationDate, BigDecimal quotedYield) {
        return new MarketDataSnapshot(valuationDate, null, BigDecimal.ZERO, BigDecimal.ZERO, quotedYield);
    }

    public static MarketDataSnapshot fromCurve(LocalDate valuationDate, YieldCurve curve, BigDecimal creditSpreadBps) {
        return new MarketDataSnapshot(valuationDate, curve, creditSpreadBps, BigDecimal.ZERO, null);
    }

    public BigDecimal totalSpreadDecimal() {
        return creditSpreadBps.add(liquiditySpreadBps).divide(BPS_DIVISOR);
    }
}
