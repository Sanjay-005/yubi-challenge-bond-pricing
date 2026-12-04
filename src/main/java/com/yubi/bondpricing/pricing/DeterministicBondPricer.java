package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.calendar.DayCountCalculator;
import com.yubi.bondpricing.calendar.HolidayCalendar;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.schedule.CashFlowScheduleGenerator;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic fixed-income valuation engine supporting both quoted-yield and curve-spread pricing
 * with exact DECIMAL128 internal precision and HALF_EVEN monetary rounding.
 */
public final class DeterministicBondPricer {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final int OUTPUT_SCALE = 8;
    private static final BigDecimal ONE_BPS = new BigDecimal("0.0001");
    private static final BigDecimal TEN_THOUSAND = BigDecimal.valueOf(10_000);

    public PricingResult price(BondTermSheet termSheet, MarketDataSnapshot marketData, HolidayCalendar calendar) {
        Objects.requireNonNull(termSheet, "termSheet must not be null");
        Objects.requireNonNull(marketData, "marketData must not be null");
        Objects.requireNonNull(calendar, "calendar must not be null");

        LocalDate valDate = marketData.valuationDate();
        if (valDate.isBefore(termSheet.issueDate()) || !valDate.isBefore(termSheet.maturityDate())) {
            throw new MarketDataException(
                    "valuationDate " + valDate + " must fall in [issueDate, maturityDate): ["
                            + termSheet.issueDate() + ", " + termSheet.maturityDate() + ")");
        }

        List<CashFlow> fullSchedule = CashFlowScheduleGenerator.generate(termSheet, calendar);
        List<CashFlow> futureFlows = fullSchedule.stream()
                .filter(cf -> cf.paymentDate().isAfter(valDate))
                .toList();

        if (futureFlows.isEmpty()) {
            throw new MarketDataException("No future cash flows remain after valuationDate " + valDate);
        }

        BigDecimal accruedInterest = computeAccruedInterest(termSheet, fullSchedule, valDate);
        int compFreq = termSheet.frequency().compoundingPeriodsPerYear();
        BigDecimal m = BigDecimal.valueOf(compFreq);

        double[] timesArr = new double[futureFlows.size()];
        double[] cfArr = new double[futureFlows.size()];
        BigDecimal[] timesBd = new BigDecimal[futureFlows.size()];

        for (int i = 0; i < futureFlows.size(); i++) {
            CashFlow cf = futureFlows.get(i);
            BigDecimal t = DayCountCalculator.yearFraction(
                    valDate,
                    cf.paymentDate(),
                    termSheet.dayCountConvention() == DayCountConvention.ACT_ACT_ICMA
                            ? DayCountConvention.ACT_ACT_ISDA
                            : termSheet.dayCountConvention()
            );
            timesBd[i] = t;
            timesArr[i] = t.doubleValue();
            cfArr[i] = cf.totalAmount().doubleValue();
        }

        BigDecimal dirtyPrice;
        BigDecimal ytm;
        BigDecimal zSpreadBps;

        if (marketData.quotedYield() != null) {
            ytm = marketData.quotedYield();
            dirtyPrice = discountWithFlatYield(futureFlows, timesBd, ytm, m);
            if (marketData.yieldCurve() != null) {
                double[] baseRates = sampleCurveRates(marketData.yieldCurve(), timesArr);
                double z = YieldRootFinder.solveSpreadOverCurve(
                        dirtyPrice.doubleValue(), timesArr, cfArr, baseRates, compFreq);
                zSpreadBps = BigDecimal.valueOf(z).multiply(TEN_THOUSAND, MC);
            } else {
                zSpreadBps = BigDecimal.ZERO;
            }
        } else {
            YieldCurve curve = marketData.yieldCurve();
            BigDecimal spread = marketData.totalSpreadDecimal();
            dirtyPrice = discountWithCurve(futureFlows, timesBd, timesArr, curve, spread, m);
            double solvedYtm = YieldRootFinder.solveYield(dirtyPrice.doubleValue(), timesArr, cfArr, compFreq);
            ytm = BigDecimal.valueOf(solvedYtm);
            zSpreadBps = marketData.creditSpreadBps().add(marketData.liquiditySpreadBps());
        }

        BigDecimal cleanPrice = dirtyPrice.subtract(accruedInterest, MC);

        // Analytical risk sensitivities evaluated at YTM
        BigDecimal base = BigDecimal.ONE.add(ytm.divide(m, MC), MC);
        BigDecimal invFreq = BigDecimal.ONE.divide(m, MC);
        BigDecimal weightedPvSum = BigDecimal.ZERO;
        BigDecimal d2PSum = BigDecimal.ZERO;
        BigDecimal pvCheck = BigDecimal.ZERO;

        for (int i = 0; i < futureFlows.size(); i++) {
            BigDecimal t = timesBd[i];
            BigDecimal exponent = m.multiply(t, MC).negate();
            BigDecimal df = BigDecimalMath.pow(base, exponent);
            BigDecimal pv = futureFlows.get(i).totalAmount().multiply(df, MC);
            pvCheck = pvCheck.add(pv, MC);
            weightedPvSum = weightedPvSum.add(t.multiply(pv, MC), MC);
            BigDecimal secondTerm = pv.multiply(t, MC)
                    .multiply(t.add(invFreq, MC), MC)
                    .divide(base.multiply(base, MC), MC);
            d2PSum = d2PSum.add(secondTerm, MC);
        }

        BigDecimal macaulayDuration = pvCheck.compareTo(BigDecimal.ZERO) > 0
                ? weightedPvSum.divide(pvCheck, MC)
                : BigDecimal.ZERO;
        BigDecimal modifiedDuration = macaulayDuration.divide(base, MC);
        BigDecimal dv01 = pvCheck.multiply(modifiedDuration, MC).multiply(ONE_BPS, MC);
        BigDecimal convexity = pvCheck.compareTo(BigDecimal.ZERO) > 0
                ? d2PSum.divide(pvCheck, MC)
                : BigDecimal.ZERO;

        String checksum = DeterministicChecksum.sha256(termSheet, marketData);

        return new PricingResult(
                termSheet.bondId(),
                valDate,
                dirtyPrice.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN),
                cleanPrice.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN),
                accruedInterest.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN),
                ytm.setScale(10, RoundingMode.HALF_EVEN),
                zSpreadBps.setScale(4, RoundingMode.HALF_EVEN),
                macaulayDuration.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN),
                modifiedDuration.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN),
                dv01.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN),
                convexity.setScale(OUTPUT_SCALE, RoundingMode.HALF_EVEN),
                checksum,
                futureFlows
        );
    }

    public BigDecimal computeAccruedInterest(
            BondTermSheet termSheet,
            List<CashFlow> fullSchedule,
            LocalDate valuationDate
    ) {
        if (termSheet.frequency() == CouponFrequency.ZERO_COUPON) {
            return BigDecimal.ZERO;
        }
        int freq = termSheet.frequency().periodsPerYear();
        for (CashFlow cf : fullSchedule) {
            if (!valuationDate.isBefore(cf.accrualStart()) && valuationDate.isBefore(cf.accrualEnd())) {
                if (valuationDate.equals(cf.accrualStart())) {
                    return BigDecimal.ZERO;
                }
                BigDecimal dcf = DayCountCalculator.yearFraction(
                        cf.accrualStart(),
                        valuationDate,
                        cf.accrualStart(),
                        cf.accrualEnd(),
                        freq,
                        termSheet.dayCountConvention()
                );
                return cf.remainingNotional()
                        .multiply(cf.couponRate(), MC)
                        .multiply(dcf, MC);
            }
        }
        return BigDecimal.ZERO;
    }

    private static BigDecimal discountWithFlatYield(
            List<CashFlow> flows,
            BigDecimal[] timesBd,
            BigDecimal yield,
            BigDecimal m
    ) {
        BigDecimal base = BigDecimal.ONE.add(yield.divide(m, MC), MC);
        if (base.compareTo(BigDecimal.ZERO) <= 0) {
            throw new MarketDataException("Yield results in non-positive compounding base: " + yield);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < flows.size(); i++) {
            BigDecimal exponent = m.multiply(timesBd[i], MC).negate();
            BigDecimal df = BigDecimalMath.pow(base, exponent);
            sum = sum.add(flows.get(i).totalAmount().multiply(df, MC), MC);
        }
        return sum;
    }

    private static BigDecimal discountWithCurve(
            List<CashFlow> flows,
            BigDecimal[] timesBd,
            double[] timesArr,
            YieldCurve curve,
            BigDecimal spread,
            BigDecimal m
    ) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < flows.size(); i++) {
            BigDecimal zeroRate = curve.rateAt(timesArr[i]).add(spread, MC);
            BigDecimal base = BigDecimal.ONE.add(zeroRate.divide(m, MC), MC);
            if (base.compareTo(BigDecimal.ZERO) <= 0) {
                throw new MarketDataException("Negative compounding base at tenor " + timesArr[i]);
            }
            BigDecimal exponent = m.multiply(timesBd[i], MC).negate();
            BigDecimal df = BigDecimalMath.pow(base, exponent);
            sum = sum.add(flows.get(i).totalAmount().multiply(df, MC), MC);
        }
        return sum;
    }

    private static double[] sampleCurveRates(YieldCurve curve, double[] timesArr) {
        double[] rates = new double[timesArr.length];
        for (int i = 0; i < timesArr.length; i++) {
            rates[i] = curve.rateAtFast(timesArr[i]);
        }
        return rates;
    }
}
