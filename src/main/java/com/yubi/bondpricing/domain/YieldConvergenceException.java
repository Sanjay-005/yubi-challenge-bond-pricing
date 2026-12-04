package com.yubi.bondpricing.domain;

/**
 * Thrown when root-finding for Yield-to-Maturity or Z-spread cannot converge within tolerance.
 */
public class YieldConvergenceException extends BondPricingException {
    public YieldConvergenceException(String message) {
        super(message);
    }
}
