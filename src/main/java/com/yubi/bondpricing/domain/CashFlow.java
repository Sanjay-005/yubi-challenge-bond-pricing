package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Single deterministic coupon and/or principal cash flow event.
 */
public record CashFlow(
        int sequence,
        LocalDate accrualStart,
        LocalDate accrualEnd,
        LocalDate paymentDate,
        BigDecimal remainingNotional,
        BigDecimal couponRate,
        BigDecimal dayCountFraction,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal totalAmount
) {
}
