package com.yubi.bondpricing.pricing;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * Deterministic high-precision transcendental helpers for pure BigDecimal discounting.
 */
public final class BigDecimalMath {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal LN_2 = new BigDecimal("0.693147180559945309417232121458176568");
    private static final BigDecimal EPSILON = new BigDecimal("1E-32");

    private BigDecimalMath() {
    }

    /**
     * Computes {@code base^exponent} in 34-digit DECIMAL128 precision for positive {@code base}.
     */
    public static BigDecimal pow(BigDecimal base, BigDecimal exponent) {
        if (base.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("base must be strictly positive, got: " + base);
        }
        if (exponent.compareTo(BigDecimal.ZERO) == 0 || base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE;
        }
        try {
            int exactInt = exponent.intValueExact();
            if (Math.abs(exactInt) <= 10_000) {
                return base.pow(exactInt, MC);
            }
        } catch (ArithmeticException ignored) {
            // Non-integer exponent; use exp(exponent * ln(base))
        }
        return exp(exponent.multiply(ln(base), MC));
    }

    public static BigDecimal ln(BigDecimal x) {
        if (x.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("ln argument must be positive: " + x);
        }
        if (x.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ZERO;
        }

        // Reduce x into [0.75, 1.5] by factors of 2
        int k = 0;
        BigDecimal m = x;
        BigDecimal upper = new BigDecimal("1.5");
        BigDecimal lower = new BigDecimal("0.75");
        while (m.compareTo(upper) > 0) {
            m = m.multiply(HALF, MC);
            k++;
        }
        while (m.compareTo(lower) < 0) {
            m = m.multiply(TWO, MC);
            k--;
        }

        // ln(m) = 2 * sum_{n=0}^{\infty} u^(2n+1) / (2n+1), u = (m - 1)/(m + 1)
        BigDecimal u = m.subtract(BigDecimal.ONE, MC).divide(m.add(BigDecimal.ONE, MC), MC);
        BigDecimal u2 = u.multiply(u, MC);
        BigDecimal term = u;
        BigDecimal sum = term;
        int denom = 1;
        while (term.abs().compareTo(EPSILON) > 0 && denom < 200) {
            denom += 2;
            term = term.multiply(u2, MC);
            sum = sum.add(term.divide(BigDecimal.valueOf(denom), MC), MC);
        }

        BigDecimal lnM = sum.multiply(TWO, MC);
        return k == 0 ? lnM : lnM.add(LN_2.multiply(BigDecimal.valueOf(k), MC), MC);
    }

    public static BigDecimal exp(BigDecimal x) {
        if (x.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE;
        }
        // Range reduction: x = k * ln(2) + r, then scale r by 2^-8 so |u| < 0.002
        int k = x.divideToIntegralValue(LN_2, MC).intValue();
        BigDecimal r = x.subtract(LN_2.multiply(BigDecimal.valueOf(k), MC), MC);

        BigDecimal scale = BigDecimal.valueOf(256);
        BigDecimal u = r.divide(scale, MC);

        BigDecimal term = BigDecimal.ONE;
        BigDecimal sum = BigDecimal.ONE;
        for (int n = 1; n <= 40; n++) {
            term = term.multiply(u, MC).divide(BigDecimal.valueOf(n), MC);
            sum = sum.add(term, MC);
            if (term.abs().compareTo(EPSILON) <= 0) {
                break;
            }
        }

        // Square 8 times to undo 2^-8 scaling
        for (int i = 0; i < 8; i++) {
            sum = sum.multiply(sum, MC);
        }

        if (k > 0) {
            sum = sum.multiply(TWO.pow(k, MC), MC);
        } else if (k < 0) {
            sum = sum.divide(TWO.pow(-k, MC), MC);
        }
        return sum;
    }
}
