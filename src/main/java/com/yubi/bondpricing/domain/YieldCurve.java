package com.yubi.bondpricing.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Immutable zero-coupon yield curve with O(log N) binary search and linear interpolation + flat extrapolation.
 */
public final class YieldCurve {
    private static final MathContext MC = MathContext.DECIMAL128;

    public record TenorPoint(double tenorYears, BigDecimal zeroRate) {
        public TenorPoint {
            if (Double.isNaN(tenorYears) || Double.isInfinite(tenorYears) || tenorYears <= 0.0) {
                throw new MarketDataException("Tenor must be finite and strictly positive");
            }
            if (zeroRate == null) {
                throw new MarketDataException("zeroRate must not be null");
            }
        }
    }

    private final String curveId;
    private final double[] tenors;
    private final BigDecimal[] rates;
    private final double[] doubleRates;

    public YieldCurve(String curveId, List<TenorPoint> points) {
        if (curveId == null || curveId.isBlank()) {
            throw new MarketDataException("curveId must not be blank");
        }
        if (points == null || points.isEmpty()) {
            throw new MarketDataException("YieldCurve requires at least one tenor point");
        }
        List<TenorPoint> sorted = points.stream()
                .sorted(Comparator.comparingDouble(TenorPoint::tenorYears))
                .toList();

        this.curveId = curveId;
        this.tenors = new double[sorted.size()];
        this.rates = new BigDecimal[sorted.size()];
        this.doubleRates = new double[sorted.size()];

        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0 && Double.compare(sorted.get(i).tenorYears(), sorted.get(i - 1).tenorYears()) == 0) {
                throw new MarketDataException("Duplicate tenor in YieldCurve: " + sorted.get(i).tenorYears());
            }
            this.tenors[i] = sorted.get(i).tenorYears();
            this.rates[i] = sorted.get(i).zeroRate();
            this.doubleRates[i] = sorted.get(i).zeroRate().doubleValue();
        }
    }

    public String curveId() {
        return curveId;
    }

    public int size() {
        return tenors.length;
    }

    /**
     * Exact BigDecimal piecewise-linear zero-rate interpolation with flat wing extrapolation.
     */
    public BigDecimal rateAt(double tenorYears) {
        if (Double.isNaN(tenorYears) || Double.isInfinite(tenorYears) || tenorYears < 0.0) {
            throw new MarketDataException("Invalid tenorYears: " + tenorYears);
        }
        if (tenors.length == 1 || tenorYears <= tenors[0]) {
            return rates[0];
        }
        if (tenorYears >= tenors[tenors.length - 1]) {
            return rates[tenors.length - 1];
        }
        int idx = Arrays.binarySearch(tenors, tenorYears);
        if (idx >= 0) {
            return rates[idx];
        }
        int upper = -idx - 1;
        int lower = upper - 1;
        BigDecimal t = BigDecimal.valueOf(tenorYears);
        BigDecimal t0 = BigDecimal.valueOf(tenors[lower]);
        BigDecimal t1 = BigDecimal.valueOf(tenors[upper]);
        BigDecimal weight = t.subtract(t0, MC).divide(t1.subtract(t0, MC), MC);
        return rates[lower].add(rates[upper].subtract(rates[lower], MC).multiply(weight, MC), MC);
    }

    /**
     * Fast primitive interpolation path aligned with {@link #rateAt(double)}.
     */
    public double rateAtFast(double tenorYears) {
        if (tenors.length == 1 || tenorYears <= tenors[0]) {
            return doubleRates[0];
        }
        if (tenorYears >= tenors[tenors.length - 1]) {
            return doubleRates[tenors.length - 1];
        }
        int idx = Arrays.binarySearch(tenors, tenorYears);
        if (idx >= 0) {
            return doubleRates[idx];
        }
        int upper = -idx - 1;
        int lower = upper - 1;
        double weight = (tenorYears - tenors[lower]) / (tenors[upper] - tenors[lower]);
        return doubleRates[lower] + (doubleRates[upper] - doubleRates[lower]) * weight;
    }
}
