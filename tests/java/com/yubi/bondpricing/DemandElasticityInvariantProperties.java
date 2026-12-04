package com.yubi.bondpricing;

import com.yubi.bondpricing.calendar.SetHolidayCalendar;
import com.yubi.bondpricing.domain.BondTermSheet;
import com.yubi.bondpricing.domain.CouponFrequency;
import com.yubi.bondpricing.domain.DayCountConvention;
import com.yubi.bondpricing.domain.DemandBid;
import com.yubi.bondpricing.domain.ElasticityResult;
import com.yubi.bondpricing.elasticity.DemandElasticityEngine;
import net.jqwik.api.*;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DemandElasticityInvariantProperties {

    private final DemandElasticityEngine engine = new DemandElasticityEngine();
    private final SetHolidayCalendar calendar = SetHolidayCalendar.weekendOnly("IN_NSE");
    private final LocalDate valDate = LocalDate.of(2026, 6, 15);
    private final BondTermSheet bond = BondTermSheet.bullet(
            "ELAST-BOND",
            "YubiIssuer",
            new BigDecimal("1000.00"),
            new BigDecimal("0.085"),
            LocalDate.of(2025, 6, 15),
            LocalDate.of(2030, 6, 15),
            CouponFrequency.SEMI_ANNUAL,
            DayCountConvention.ACT_365F
    );

    @Property(tries = 100)
    void auctionClearingNeverOverAllocatesAndPreservesMonotonicity(
            @ForAll @IntRange(min = 10_000, max = 500_000) int supply,
            @ForAll @IntRange(min = 3, max = 20) int bidCount,
            @ForAll @DoubleRange(min = 950.0, max = 1030.0) double basePrice
    ) {
        List<DemandBid> bids = new ArrayList<>();
        for (int i = 0; i < bidCount; i++) {
            double p = basePrice + (i % 5) * 2.5 - 5.0;
            double q = 15_000 + (i * 7_500);
            bids.add(new DemandBid("BIDDER-" + i, BigDecimal.valueOf(p), BigDecimal.valueOf(q)));
        }

        BigDecimal targetSupply = BigDecimal.valueOf(supply);
        BigDecimal refPrice = BigDecimal.valueOf(basePrice);
        BigDecimal higherPrice = BigDecimal.valueOf(basePrice + 3.0);

        // Monotonicity: demand at higher price <= demand at lower price
        BigDecimal qLow = DemandElasticityEngine.aggregateDemandAtPrice(bids, refPrice);
        BigDecimal qHigh = DemandElasticityEngine.aggregateDemandAtPrice(bids, higherPrice);
        assertThat(qHigh).isLessThanOrEqualTo(qLow);

        ElasticityResult result = engine.analyzeAndClear(
                bond, valDate, calendar, targetSupply, refPrice, higherPrice, bids);

        // Zero over-allocation invariant
        assertThat(result.totalAllocatedQuantity()).isLessThanOrEqualTo(targetSupply);
        assertThat(result.arcPriceElasticity().doubleValue()).isLessThanOrEqualTo(0.0);

        for (ElasticityResult.BidAllocation alloc : result.allocations()) {
            assertThat(alloc.allocatedQuantity()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            assertThat(alloc.allocatedQuantity()).isLessThanOrEqualTo(alloc.requestedQuantity());
        }
    }

    @Test
    void proRataTieBreakSplitsMarginalBucketWithoutExceedingSupply() {
        List<DemandBid> bids = List.of(
                new DemandBid("HIGH-1", new BigDecimal("1005.00"), new BigDecimal("400")),
                new DemandBid("TIE-A",  new BigDecimal("1000.00"), new BigDecimal("300")),
                new DemandBid("TIE-B",  new BigDecimal("1000.00"), new BigDecimal("300")),
                new DemandBid("LOW-1",  new BigDecimal("995.00"),  new BigDecimal("500"))
        );

        // Supply = 700 -> HIGH-1 gets 400, remaining 300 split evenly (150 each) between TIE-A & TIE-B
        ElasticityResult res = engine.analyzeAndClear(
                bond, valDate, calendar,
                new BigDecimal("700"),
                new BigDecimal("1000.00"),
                new BigDecimal("1004.00"),
                bids
        );

        assertThat(res.clearingPrice()).isEqualByComparingTo("1000.00");
        assertThat(res.totalAllocatedQuantity()).isEqualByComparingTo("700");
        assertThat(res.allocations().stream()
                .filter(a -> a.bidderId().equals("LOW-1"))
                .findFirst().orElseThrow().allocatedQuantity()).isEqualByComparingTo("0");
    }
}
