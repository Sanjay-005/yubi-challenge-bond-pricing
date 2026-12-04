package com.yubi.bondpricing.elasticity;

import com.yubi.bondpricing.calendar.DayCountCalculator;
import com.yubi.bondpricing.calendar.HolidayCalendar;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.pricing.DeterministicBondPricer;
import com.yubi.bondpricing.pricing.YieldRootFinder;
import com.yubi.bondpricing.schedule.CashFlowScheduleGenerator;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * Computes institutional bond demand elasticity and uniform-price auction clearing allocations.
 */
@Service
public class DemandElasticityEngine {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final int QTY_SCALE = 6;
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private final DeterministicBondPricer pricer = new DeterministicBondPricer();

    public ElasticityResult analyzeAndClear(
            BondTermSheet termSheet,
            LocalDate valuationDate,
            HolidayCalendar calendar,
            BigDecimal targetSupply,
            BigDecimal referencePrice,
            BigDecimal shockedPrice,
            List<DemandBid> bids
    ) {
        Objects.requireNonNull(termSheet, "termSheet must not be null");
        Objects.requireNonNull(valuationDate, "valuationDate must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");
        if (targetSupply == null || targetSupply.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("targetSupply must be strictly positive");
        }
        if (referencePrice == null || referencePrice.compareTo(BigDecimal.ZERO) <= 0
                || shockedPrice == null || shockedPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("referencePrice and shockedPrice must be strictly positive");
        }
        if (bids == null || bids.isEmpty()) {
            throw new IllegalArgumentException("At least one DemandBid is required");
        }

        BigDecimal qRef = aggregateDemandAtPrice(bids, referencePrice);
        BigDecimal qShock = aggregateDemandAtPrice(bids, shockedPrice);

        BigDecimal arcElasticity = computeArcElasticity(referencePrice, shockedPrice, qRef, qShock);
        BigDecimal pointElasticity = computePointElasticity(bids, referencePrice);

        // Uniform-price auction clearing (sorted descending by limitPrice, deterministic bidderId tie-break)
        List<DemandBid> sortedBids = bids.stream()
                .sorted(Comparator.comparing(DemandBid::limitPrice).reversed()
                        .thenComparing(DemandBid::bidderId))
                .toList();

        BigDecimal totalBookDemand = sortedBids.stream()
                .map(DemandBid::requestedQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal clearingPrice = resolveClearingPrice(sortedBids, targetSupply);
        List<ElasticityResult.BidAllocation> allocations = allocateUniformPrice(sortedBids, targetSupply, clearingPrice);

        BigDecimal totalAllocated = allocations.stream()
                .map(ElasticityResult.BidAllocation::allocatedQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal subscriptionRatio = totalBookDemand.divide(targetSupply, 6, RoundingMode.HALF_EVEN);
        BigDecimal clearingYield = solveYieldForCleanPrice(termSheet, valuationDate, calendar, clearingPrice);

        return new ElasticityResult(
                termSheet.bondId(),
                targetSupply.setScale(QTY_SCALE, RoundingMode.HALF_EVEN),
                referencePrice.setScale(6, RoundingMode.HALF_EVEN),
                shockedPrice.setScale(6, RoundingMode.HALF_EVEN),
                qRef.setScale(QTY_SCALE, RoundingMode.HALF_EVEN),
                qShock.setScale(QTY_SCALE, RoundingMode.HALF_EVEN),
                arcElasticity.setScale(6, RoundingMode.HALF_EVEN),
                pointElasticity.setScale(6, RoundingMode.HALF_EVEN),
                clearingPrice.setScale(6, RoundingMode.HALF_EVEN),
                clearingYield.setScale(8, RoundingMode.HALF_EVEN),
                totalAllocated.setScale(QTY_SCALE, RoundingMode.HALF_EVEN),
                subscriptionRatio,
                allocations
        );
    }

    public static BigDecimal aggregateDemandAtPrice(List<DemandBid> bids, BigDecimal price) {
        return bids.stream()
                .filter(b -> b.limitPrice().compareTo(price) >= 0)
                .map(DemandBid::requestedQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal computeArcElasticity(
            BigDecimal p1, BigDecimal p2, BigDecimal q1, BigDecimal q2
    ) {
        if (p1.compareTo(p2) == 0 || q1.add(q2).compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal avgQ = q1.add(q2, MC).divide(TWO, MC);
        BigDecimal avgP = p1.add(p2, MC).divide(TWO, MC);
        BigDecimal pctDeltaQ = q2.subtract(q1, MC).divide(avgQ, MC);
        BigDecimal pctDeltaP = p2.subtract(p1, MC).divide(avgP, MC);
        return pctDeltaQ.divide(pctDeltaP, MC);
    }

    private static BigDecimal computePointElasticity(List<DemandBid> bids, BigDecimal refPrice) {
        // Interpolate piecewise-linear demand curve across distinct price levels for smooth local slope
        TreeMap<BigDecimal, BigDecimal> cumulativeByPrice = new TreeMap<>();
        for (DemandBid bid : bids) {
            cumulativeByPrice.putIfAbsent(bid.limitPrice(), BigDecimal.ZERO);
        }
        for (BigDecimal priceLevel : cumulativeByPrice.keySet()) {
            cumulativeByPrice.put(priceLevel, aggregateDemandAtPrice(bids, priceLevel));
        }

        if (cumulativeByPrice.size() < 2) {
            return BigDecimal.ZERO;
        }

        BigDecimal qAtRef = interpolateDemand(cumulativeByPrice, refPrice);
        if (qAtRef.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }

        BigDecimal deltaP = refPrice.multiply(new BigDecimal("0.005"), MC).max(new BigDecimal("0.01"));
        BigDecimal pLow = refPrice.subtract(deltaP, MC).max(new BigDecimal("0.01"));
        BigDecimal pHigh = refPrice.add(deltaP, MC);

        BigDecimal qLow = interpolateDemand(cumulativeByPrice, pLow);
        BigDecimal qHigh = interpolateDemand(cumulativeByPrice, pHigh);
        BigDecimal dQdP = qHigh.subtract(qLow, MC).divide(pHigh.subtract(pLow, MC), MC);

        return dQdP.multiply(refPrice, MC).divide(qAtRef, MC);
    }

    private static BigDecimal interpolateDemand(TreeMap<BigDecimal, BigDecimal> curve, BigDecimal price) {
        Map.Entry<BigDecimal, BigDecimal> floor = curve.floorEntry(price);
        Map.Entry<BigDecimal, BigDecimal> ceil = curve.ceilingEntry(price);
        if (floor == null) {
            return ceil.getValue();
        }
        if (ceil == null) {
            return BigDecimal.ZERO;
        }
        if (floor.getKey().compareTo(ceil.getKey()) == 0) {
            return floor.getValue();
        }
        BigDecimal weight = price.subtract(floor.getKey(), MC)
                .divide(ceil.getKey().subtract(floor.getKey(), MC), MC);
        return floor.getValue().add(
                ceil.getValue().subtract(floor.getValue(), MC).multiply(weight, MC), MC);
    }

    private static BigDecimal resolveClearingPrice(List<DemandBid> sortedDesc, BigDecimal targetSupply) {
        BigDecimal cum = BigDecimal.ZERO;
        for (DemandBid bid : sortedDesc) {
            cum = cum.add(bid.requestedQuantity());
            if (cum.compareTo(targetSupply) >= 0) {
                return bid.limitPrice();
            }
        }
        // Undersubscribed: clear at lowest submitted bid price
        return sortedDesc.get(sortedDesc.size() - 1).limitPrice();
    }

    private static List<ElasticityResult.BidAllocation> allocateUniformPrice(
            List<DemandBid> sortedDesc,
            BigDecimal targetSupply,
            BigDecimal clearingPrice
    ) {
        BigDecimal strictAboveTotal = BigDecimal.ZERO;
        BigDecimal marginalTotal = BigDecimal.ZERO;

        for (DemandBid bid : sortedDesc) {
            int cmp = bid.limitPrice().compareTo(clearingPrice);
            if (cmp > 0) {
                strictAboveTotal = strictAboveTotal.add(bid.requestedQuantity());
            } else if (cmp == 0) {
                marginalTotal = marginalTotal.add(bid.requestedQuantity());
            }
        }

        BigDecimal remainingForMarginal = targetSupply.subtract(strictAboveTotal).max(BigDecimal.ZERO);
        BigDecimal proRataFactor = BigDecimal.ZERO;
        if (marginalTotal.compareTo(BigDecimal.ZERO) > 0) {
            proRataFactor = remainingForMarginal.divide(marginalTotal, MC).min(BigDecimal.ONE);
        }

        List<ElasticityResult.BidAllocation> result = new ArrayList<>(sortedDesc.size());
        BigDecimal allocatedSoFar = BigDecimal.ZERO;

        for (DemandBid bid : sortedDesc) {
            int cmp = bid.limitPrice().compareTo(clearingPrice);
            BigDecimal alloc;
            if (cmp > 0) {
                alloc = bid.requestedQuantity().min(targetSupply.subtract(allocatedSoFar)).max(BigDecimal.ZERO);
            } else if (cmp == 0) {
                // Round DOWN to guarantee sum(allocations) <= targetSupply (zero over-allocation invariant)
                alloc = bid.requestedQuantity()
                        .multiply(proRataFactor, MC)
                        .setScale(QTY_SCALE, RoundingMode.DOWN)
                        .min(bid.requestedQuantity())
                        .min(targetSupply.subtract(allocatedSoFar).max(BigDecimal.ZERO));
            } else {
                alloc = BigDecimal.ZERO;
            }
            allocatedSoFar = allocatedSoFar.add(alloc);
            result.add(new ElasticityResult.BidAllocation(
                    bid.bidderId(),
                    bid.limitPrice(),
                    bid.requestedQuantity(),
                    alloc.setScale(QTY_SCALE, RoundingMode.DOWN)
            ));
        }
        return Collections.unmodifiableList(result);
    }

    private BigDecimal solveYieldForCleanPrice(
            BondTermSheet termSheet,
            LocalDate valuationDate,
            HolidayCalendar calendar,
            BigDecimal cleanPrice
    ) {
        List<CashFlow> fullSchedule = CashFlowScheduleGenerator.generate(termSheet, calendar);
        List<CashFlow> futureFlows = fullSchedule.stream()
                .filter(cf -> cf.paymentDate().isAfter(valuationDate))
                .toList();
        BigDecimal accrued = pricer.computeAccruedInterest(termSheet, fullSchedule, valuationDate);
        BigDecimal dirty = cleanPrice.add(accrued);

        double[] times = new double[futureFlows.size()];
        double[] cfs = new double[futureFlows.size()];
        DayCountConvention timeDcc = termSheet.dayCountConvention() == DayCountConvention.ACT_ACT_ICMA
                ? DayCountConvention.ACT_ACT_ISDA
                : termSheet.dayCountConvention();
        for (int i = 0; i < futureFlows.size(); i++) {
            times[i] = DayCountCalculator.yearFraction(valuationDate, futureFlows.get(i).paymentDate(), timeDcc)
                    .doubleValue();
            cfs[i] = futureFlows.get(i).totalAmount().doubleValue();
        }
        double ytm = YieldRootFinder.solveYield(
                dirty.doubleValue(), times, cfs, termSheet.frequency().compoundingPeriodsPerYear());
        return BigDecimal.valueOf(ytm);
    }
}
