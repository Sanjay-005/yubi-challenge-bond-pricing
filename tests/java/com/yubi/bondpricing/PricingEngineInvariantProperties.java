package com.yubi.bondpricing;

import com.yubi.bondpricing.calendar.DayCountCalculator;
import com.yubi.bondpricing.calendar.SetHolidayCalendar;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.pricing.ConcurrentBatchPricingService;
import com.yubi.bondpricing.pricing.DeterministicBondPricer;
import com.yubi.bondpricing.pricing.FastBondValuationKernel;
import com.yubi.bondpricing.schedule.CashFlowScheduleGenerator;
import net.jqwik.api.*;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Property-based and mathematical invariant verification suite for the Bond Pricing Engine.
 */
class PricingEngineInvariantProperties {

    private final DeterministicBondPricer pricer = new DeterministicBondPricer();
    private final SetHolidayCalendar calendar = new SetHolidayCalendar("IN_NSE", Set.of(
            LocalDate.of(2026, 1, 26),
            LocalDate.of(2026, 8, 15),
            LocalDate.of(2026, 10, 2)
    ));

    @Property(tries = 120)
    void cleanPlusAccruedEqualsDirtyAcrossAllConventions(
            @ForAll("validConventions") DayCountConvention dcc,
            @ForAll("validFrequencies") CouponFrequency freq,
            @ForAll("validStubs") StubConvention stub,
            @ForAll @IntRange(min = 10, max = 300) int daysSinceIssue,
            @ForAll @IntRange(min = 365, max = 2500) int remainingDays,
            @ForAll @DoubleRange(min = 0.01, max = 0.14) double couponRate,
            @ForAll @DoubleRange(min = 0.01, max = 0.16) double yield
    ) {
        LocalDate valDate = LocalDate.of(2026, 6, 15);
        BondTermSheet ts = new BondTermSheet(
                "INV-BOND",
                "InvariantCorp",
                new BigDecimal("1000.00"),
                freq == CouponFrequency.ZERO_COUPON ? BigDecimal.ZERO : BigDecimal.valueOf(couponRate),
                valDate.minusDays(daysSinceIssue),
                valDate.plusDays(remainingDays),
                freq,
                dcc,
                BusinessDayConvention.MODIFIED_FOLLOWING,
                stub,
                "IN_NSE",
                false,
                List.of(),
                List.of()
        );

        PricingResult result = pricer.price(
                ts,
                MarketDataSnapshot.fromYield(valDate, BigDecimal.valueOf(yield)),
                calendar
        );

        BigDecimal reconstructedDirty = result.cleanPrice().add(result.accruedInterest());
        assertThat(reconstructedDirty.doubleValue())
                .isCloseTo(result.dirtyPrice().doubleValue(), org.assertj.core.data.Offset.offset(1e-6));
        assertThat(result.dirtyPrice().doubleValue()).isPositive();
        assertThat(result.accruedInterest().doubleValue()).isGreaterThanOrEqualTo(0.0);
    }

    @Property(tries = 100)
    void priceIsStrictlyDecreasingAndConvexInYield(
            @ForAll("validFrequencies") CouponFrequency freq,
            @ForAll @IntRange(min = 2, max = 10) int yearsToMaturity,
            @ForAll @DoubleRange(min = 0.02, max = 0.10) double yLow,
            @ForAll @DoubleRange(min = 0.01, max = 0.06) double deltaY
    ) {
        double yHigh = yLow + deltaY;
        double yMid = 0.5 * (yLow + yHigh);
        LocalDate valDate = LocalDate.of(2026, 6, 15);

        BondTermSheet ts = BondTermSheet.bullet(
                "MONOTONE-BOND",
                "TestCorp",
                new BigDecimal("1000.00"),
                freq == CouponFrequency.ZERO_COUPON ? BigDecimal.ZERO : new BigDecimal("0.08"),
                valDate,
                valDate.plusYears(yearsToMaturity),
                freq,
                DayCountConvention.ACT_365F
        );

        double pLow = pricer.price(ts, MarketDataSnapshot.fromYield(valDate, BigDecimal.valueOf(yLow)), calendar)
                .dirtyPrice().doubleValue();
        double pMid = pricer.price(ts, MarketDataSnapshot.fromYield(valDate, BigDecimal.valueOf(yMid)), calendar)
                .dirtyPrice().doubleValue();
        double pHigh = pricer.price(ts, MarketDataSnapshot.fromYield(valDate, BigDecimal.valueOf(yHigh)), calendar)
                .dirtyPrice().doubleValue();

        assertThat(pLow).isGreaterThan(pMid);
        assertThat(pMid).isGreaterThan(pHigh);
        // Jensen's inequality for strictly convex P(y)
        assertThat(pMid).isLessThan(0.5 * (pLow + pHigh));
    }

    @Property(tries = 80)
    void curvePricingRoundTripsThroughSolvedYtmAndFastKernelMatchesBigDecimal(
            @ForAll("validConventions") DayCountConvention dcc,
            @ForAll("validFrequencies") CouponFrequency freq,
            @ForAll @IntRange(min = 400, max = 2000) int daysToMaturity,
            @ForAll @DoubleRange(min = 0.0, max = 300.0) double creditSpreadBps
    ) {
        LocalDate valDate = LocalDate.of(2026, 6, 15);
        YieldCurve curve = new YieldCurve("INR_TEST", List.of(
                new YieldCurve.TenorPoint(0.5, new BigDecimal("0.065")),
                new YieldCurve.TenorPoint(2.0, new BigDecimal("0.070")),
                new YieldCurve.TenorPoint(5.0, new BigDecimal("0.075")),
                new YieldCurve.TenorPoint(10.0, new BigDecimal("0.079"))
        ));

        BondTermSheet ts = new BondTermSheet(
                "ROUNDTRIP-BOND",
                "TestCorp",
                new BigDecimal("1000.00"),
                freq == CouponFrequency.ZERO_COUPON ? BigDecimal.ZERO : new BigDecimal("0.085"),
                valDate.minusDays(45),
                valDate.plusDays(daysToMaturity),
                freq,
                dcc,
                BusinessDayConvention.MODIFIED_FOLLOWING,
                StubConvention.SHORT_FIRST,
                "IN_NSE",
                false,
                List.of(),
                List.of()
        );

        PricingResult curveResult = pricer.price(
                ts,
                MarketDataSnapshot.fromCurve(valDate, curve, BigDecimal.valueOf(creditSpreadBps)),
                calendar
        );

        // Re-pricing at solved YTM must recover dirtyPrice to sub-micro-unit tolerance
        PricingResult ytmReplay = pricer.price(
                ts,
                MarketDataSnapshot.fromYield(valDate, curveResult.yieldToMaturity()),
                calendar
        );
        assertThat(ytmReplay.dirtyPrice().doubleValue())
                .isCloseTo(curveResult.dirtyPrice().doubleValue(), org.assertj.core.data.Offset.offset(1e-5));

        // FastKernel parity check against DECIMAL128 BigDecimal pricer
        List<CashFlow> fut = CashFlowScheduleGenerator.generate(ts, calendar).stream()
                .filter(cf -> cf.paymentDate().isAfter(valDate))
                .toList();
        double[] tArr = new double[fut.size()];
        double[] cfArr = new double[fut.size()];
        DayCountConvention timeDcc = dcc == DayCountConvention.ACT_ACT_ICMA ? DayCountConvention.ACT_ACT_ISDA : dcc;
        for (int i = 0; i < fut.size(); i++) {
            tArr[i] = DayCountCalculator.yearFraction(valDate, fut.get(i).paymentDate(), timeDcc).doubleValue();
            cfArr[i] = fut.get(i).totalAmount().doubleValue();
        }
        FastBondValuationKernel.FastMetrics fast = FastBondValuationKernel.evaluateAtYield(
                tArr,
                cfArr,
                curveResult.yieldToMaturity().doubleValue(),
                curveResult.accruedInterest().doubleValue(),
                freq.compoundingPeriodsPerYear()
        );
        assertThat(fast.dirtyPrice())
                .isCloseTo(ytmReplay.dirtyPrice().doubleValue(), org.assertj.core.data.Offset.offset(1e-6));
    }

    @Test
    void parBondIdentityAndFiniteDifferenceRiskParityHold() {
        LocalDate issue = LocalDate.of(2026, 1, 15);
        LocalDate maturity = LocalDate.of(2031, 1, 15);
        BigDecimal coupon = new BigDecimal("0.08");

        BondTermSheet parBond = new BondTermSheet(
                "PAR-BOND",
                "YubiTest",
                new BigDecimal("1000.00"),
                coupon,
                issue,
                maturity,
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.THIRTY_360_US,
                BusinessDayConvention.UNADJUSTED,
                StubConvention.NONE,
                "IN_NSE",
                false,
                List.of(),
                List.of()
        );

        PricingResult base = pricer.price(parBond, MarketDataSnapshot.fromYield(issue, coupon), calendar);
        assertThat(base.cleanPrice().doubleValue())
                .isCloseTo(1000.0, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(base.accruedInterest()).isEqualByComparingTo("0.00000000");

        // Central finite-difference validation for DV01 and Convexity (1 bps step avoids 8-decimal rounding amplification in d2P/dy2)
        BigDecimal h = new BigDecimal("0.0001"); // 1 bps
        double pUp = pricer.price(parBond, MarketDataSnapshot.fromYield(issue, coupon.add(h)), calendar)
                .dirtyPrice().doubleValue();
        double pDn = pricer.price(parBond, MarketDataSnapshot.fromYield(issue, coupon.subtract(h)), calendar)
                .dirtyPrice().doubleValue();
        double p0 = base.dirtyPrice().doubleValue();

        double fdDv01 = -((pUp - pDn) / (2.0 * h.doubleValue())) * 1e-4;
        double fdConvexity = ((pUp - 2.0 * p0 + pDn) / (h.doubleValue() * h.doubleValue())) / p0;

        assertThat(base.dv01().doubleValue()).isCloseTo(fdDv01, org.assertj.core.data.Offset.offset(1e-4));
        assertThat(base.convexity().doubleValue()).isCloseTo(fdConvexity, org.assertj.core.data.Offset.offset(1e-2));
    }

    @Test
    void concurrentBatchProducesBitIdenticalChecksumsToSequential() {
        LocalDate valDate = LocalDate.of(2026, 6, 15);
        List<ConcurrentBatchPricingService.BatchPricingRequest> batch = java.util.stream.IntStream.range(0, 100)
                .mapToObj(i -> {
                    BondTermSheet ts = BondTermSheet.bullet(
                            "CONC-" + i,
                            "Issuer-" + (i % 5),
                            BigDecimal.valueOf(1000),
                            BigDecimal.valueOf(600 + i * 3, 4),
                            valDate.minusDays(60),
                            valDate.plusDays(365 + i * 10),
                            CouponFrequency.SEMI_ANNUAL,
                            DayCountConvention.ACT_365F
                    );
                    return new ConcurrentBatchPricingService.BatchPricingRequest(
                            ts, MarketDataSnapshot.fromYield(valDate, new BigDecimal("0.0825")));
                })
                .toList();

        try (ConcurrentBatchPricingService service = new ConcurrentBatchPricingService(4)) {
            var resp = service.priceBatch(batch, calendar);
            assertThat(resp.results()).hasSize(100);
            for (int i = 0; i < 100; i++) {
                PricingResult seq = pricer.price(batch.get(i).termSheet(), batch.get(i).marketData(), calendar);
                PricingResult par = resp.results().get(i);
                assertThat(par.dirtyPrice()).isEqualByComparingTo(seq.dirtyPrice());
                assertThat(par.inputChecksumSha256()).isEqualTo(seq.inputChecksumSha256());
            }
        }
    }

    @Provide
    Arbitrary<DayCountConvention> validConventions() {
        return Arbitraries.of(DayCountConvention.values());
    }

    @Provide
    Arbitrary<CouponFrequency> validFrequencies() {
        return Arbitraries.of(CouponFrequency.values());
    }

    @Provide
    Arbitrary<StubConvention> validStubs() {
        return Arbitraries.of(
                StubConvention.SHORT_FIRST,
                StubConvention.LONG_FIRST,
                StubConvention.SHORT_LAST,
                StubConvention.LONG_LAST
        );
    }
}
