package com.yubi.bondpricing.domain;

/**
 * Thrown when market data inputs (yield curves, valuation dates, spreads) are invalid or stale.
 */
public class MarketDataException extends BondPricingException {
    public MarketDataException(String message) {
        super(message);
    }
}
