package com.yubi.bondpricing.pricing;

/**
 * Low-latency primitive valuation kernel using Kahan compensated summation to minimize IEEE-754 drift.
 */
public final class FastBondValuationKernel {

    public record FastMetrics(
            double dirtyPrice,
            double cleanPrice,
            double macaulayDuration,
            double modifiedDuration,
            double dv01,
            double convexity
    ) {
    }

    private FastBondValuationKernel() {
    }

    public static FastMetrics evaluateAtYield(
            double[] timesYears,
            double[] cashFlows,
            double yield,
            double accruedInterest,
            int compoundingFreq
    ) {
        double dirty = 0.0, dirtyComp = 0.0;
        double weightedT = 0.0, weightedTComp = 0.0;
        double d2P = 0.0, d2PComp = 0.0;

        double base = 1.0 + yield / compoundingFreq;
        double invFreq = 1.0 / compoundingFreq;

        for (int i = 0; i < timesYears.length; i++) {
            double t = timesYears[i];
            double df = Math.pow(base, -compoundingFreq * t);
            double pv = cashFlows[i] * df;

            // Kahan summation for dirty price
            double y1 = pv - dirtyComp;
            double t1 = dirty + y1;
            dirtyComp = (t1 - dirty) - y1;
            dirty = t1;

            // Kahan summation for Macaulay numerator
            double wt = t * pv;
            double y2 = wt - weightedTComp;
            double t2 = weightedT + y2;
            weightedTComp = (t2 - weightedT) - y2;
            weightedT = t2;

            // Second derivative accumulator
            double cTerm = pv * t * (t + invFreq) / (base * base);
            double y3 = cTerm - d2PComp;
            double t3 = d2P + y3;
            d2PComp = (t3 - d2P) - y3;
            d2P = t3;
        }

        double macDur = dirty > 0.0 ? weightedT / dirty : 0.0;
        double modDur = macDur / base;
        double dv01 = dirty * modDur * 1e-4;
        double convexity = dirty > 0.0 ? d2P / dirty : 0.0;
        double clean = dirty - accruedInterest;
        return new FastMetrics(dirty, clean, macDur, modDur, dv01, convexity);
    }

    public static double priceFromCurve(
            double[] timesYears,
            double[] cashFlows,
            double[] zeroRates,
            double spreadDecimal,
            int compoundingFreq
    ) {
        double dirty = 0.0;
        double comp = 0.0;
        for (int i = 0; i < timesYears.length; i++) {
            double r = zeroRates[i] + spreadDecimal;
            double term = cashFlows[i] * Math.pow(1.0 + r / compoundingFreq, -compoundingFreq * timesYears[i]);
            double y = term - comp;
            double t = dirty + y;
            comp = (t - dirty) - y;
            dirty = t;
        }
        return dirty;
    }
}
