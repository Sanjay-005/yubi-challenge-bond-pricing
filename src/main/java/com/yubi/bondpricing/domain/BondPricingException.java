package com.yubi.bondpricing.domain;

/**
 * Base exception for deterministic bond pricing domain failures.
 */
public class BondPricingException extends RuntimeException {
    public BondPricingException(String message) {
        super(message);
    }

    public BondPricingException(String message, Throwable cause) {
        super(message, cause);
    }
}
