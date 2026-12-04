package com.yubi.bondpricing.domain;

/**
 * Thrown when a bond term sheet violates structural, date, or principal conservation constraints.
 */
public class InvalidTermSheetException extends BondPricingException {
    public InvalidTermSheetException(String message) {
        super(message);
    }
}
