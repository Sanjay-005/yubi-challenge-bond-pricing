package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Scheduled partial principal repayment prior to maturity for amortizing bonds.
 */
public record AmortizationStep(LocalDate paymentDate, BigDecimal principalRepayment) {
    public AmortizationStep {
        if (paymentDate == null) {
            throw new InvalidTermSheetException("AmortizationStep paymentDate must not be null");
        }
        if (principalRepayment == null || principalRepayment.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTermSheetException("AmortizationStep principalRepayment must be positive");
        }
    }
}
