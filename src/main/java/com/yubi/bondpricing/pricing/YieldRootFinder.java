package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.YieldConvergenceException;

/**
 * Safeguarded Newton-Raphson + Bisection solver for YTM and Z-spread calibration.
 */
public final class YieldRootFinder {

    private static final double TOLERANCE = 1e-11;
    private static final int MAX_ITERATIONS = 100;

    private YieldRootFinder() {
    }

    /**
     * Solves for Yield-to-Maturity y such that sum(cf[i] * (1 + y/m)^(-m * t[i])) == targetDirtyPrice.
     */
    public static double solveYield(
            double targetDirtyPrice,
            double[] timesYears,
            double[] cashFlows,
            int compoundingFreq
    ) {
        return solveSpreadOverCurve(targetDirtyPrice, timesYears, cashFlows, null, compoundingFreq);
    }

    /**
     * Solves for constant spread z over baseline zero rates such that
     * sum(cf[i] * (1 + (baseRates[i] + z)/m)^(-m * t[i])) == targetDirtyPrice.
     */
    public static double solveSpreadOverCurve(
            double targetDirtyPrice,
            double[] timesYears,
            double[] cashFlows,
            double[] baseRates,
            int compoundingFreq
    ) {
        if (targetDirtyPrice <= 0.0 || timesYears.length == 0) {
            throw new YieldConvergenceException("Cannot solve yield for non-positive price or empty cash flows");
        }
        double minBaseRate = 0.0;
        if (baseRates != null) {
            minBaseRate = Double.POSITIVE_INFINITY;
            for (double r : baseRates) {
                if (r < minBaseRate) {
                    minBaseRate = r;
                }
            }
        }

        double lo = -compoundingFreq - minBaseRate + 1e-4;
        double hi = 5.0;

        // Expand upper bracket if target price is extremely distressed
        while (evalPrice(hi, timesYears, cashFlows, baseRates, compoundingFreq) > targetDirtyPrice && hi < 100.0) {
            hi *= 2.0;
        }
        double fLo = evalPrice(lo, timesYears, cashFlows, baseRates, compoundingFreq) - targetDirtyPrice;
        double fHi = evalPrice(hi, timesYears, cashFlows, baseRates, compoundingFreq) - targetDirtyPrice;
        if (fLo < 0.0 || fHi > 0.0) {
            throw new YieldConvergenceException(
                    "Target dirty price " + targetDirtyPrice + " lies outside solvable bracket [" + lo + ", " + hi + "]");
        }

        double guess = 0.05;
        if (guess <= lo || guess >= hi) {
            guess = 0.5 * (lo + hi);
        }

        for (int iter = 0; iter < MAX_ITERATIONS; iter++) {
            double price = 0.0;
            double deriv = 0.0;
            for (int i = 0; i < timesYears.length; i++) {
                double r = (baseRates == null ? 0.0 : baseRates[i]) + guess;
                double base = 1.0 + r / compoundingFreq;
                if (base <= 0.0) {
                    price = Double.POSITIVE_INFINITY;
                    break;
                }
                double df = Math.pow(base, -compoundingFreq * timesYears[i]);
                double pv = cashFlows[i] * df;
                price += pv;
                deriv -= pv * timesYears[i] / base;
            }

            double diff = price - targetDirtyPrice;
            if (Math.abs(diff) < TOLERANCE) {
                return guess;
            }

            if (diff > 0.0) {
                lo = guess;
            } else {
                hi = guess;
            }

            double nextGuess;
            if (Math.abs(deriv) > 1e-14 && Double.isFinite(price)) {
                nextGuess = guess - diff / deriv;
            } else {
                nextGuess = 0.5 * (lo + hi);
            }

            if (nextGuess <= lo || nextGuess >= hi || Double.isNaN(nextGuess)) {
                nextGuess = 0.5 * (lo + hi);
            }
            if (Math.abs(nextGuess - guess) < TOLERANCE && Math.abs(hi - lo) < TOLERANCE) {
                return nextGuess;
            }
            guess = nextGuess;
        }

        throw new YieldConvergenceException("Yield root-finder failed to converge within " + MAX_ITERATIONS + " iterations");
    }

    private static double evalPrice(
            double x,
            double[] timesYears,
            double[] cashFlows,
            double[] baseRates,
            int m
    ) {
        double sum = 0.0;
        double c = 0.0;
        for (int i = 0; i < timesYears.length; i++) {
            double r = (baseRates == null ? 0.0 : baseRates[i]) + x;
            double term = cashFlows[i] * Math.pow(1.0 + r / m, -m * timesYears[i]);
            double y = term - c;
            double t = sum + y;
            c = (t - sum) - y;
            sum = t;
        }
        return sum;
    }
}
