package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.calendar.HolidayCalendar;
import com.yubi.bondpricing.domain.BondTermSheet;
import com.yubi.bondpricing.domain.MarketDataSnapshot;
import com.yubi.bondpricing.domain.PricingResult;
import com.yubi.bondpricing.domain.YieldCurve;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.*;

/**
 * Thread-safe concurrent batch valuation engine with yield-curve caching and latency percentile telemetry.
 */
@Service
public class ConcurrentBatchPricingService implements AutoCloseable {

    public record BatchPricingRequest(BondTermSheet termSheet, MarketDataSnapshot marketData) {
    }

    public record BatchPricingResponse(
            List<PricingResult> results,
            int count,
            long totalWallTimeNanos,
            double throughputBondsPerSec,
            double p50Micros,
            double p95Micros,
            double p99Micros,
            double maxMicros
    ) {
    }

    private final DeterministicBondPricer pricer = new DeterministicBondPricer();
    private final ConcurrentMap<String, YieldCurve> curveCache = new ConcurrentHashMap<>();
    private final ExecutorService executor;

    public ConcurrentBatchPricingService(@Value("${yubi.pricing.batch-threads:0}") int configuredThreads) {
        int threads = configuredThreads > 0
                ? configuredThreads
                : Math.max(2, Runtime.getRuntime().availableProcessors());
        this.executor = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "bond-pricer-worker");
            t.setDaemon(true);
            return t;
        });
    }

    public void cacheCurve(YieldCurve curve) {
        curveCache.put(curve.curveId(), curve);
    }

    public YieldCurve getCachedCurve(String curveId) {
        return curveCache.get(curveId);
    }

    public PricingResult priceSingle(BondTermSheet termSheet, MarketDataSnapshot marketData, HolidayCalendar calendar) {
        if (marketData.yieldCurve() != null) {
            curveCache.putIfAbsent(marketData.yieldCurve().curveId(), marketData.yieldCurve());
        }
        return pricer.price(termSheet, marketData, calendar);
    }

    public BatchPricingResponse priceBatch(List<BatchPricingRequest> requests, HolidayCalendar calendar) {
        if (requests == null || requests.isEmpty()) {
            return new BatchPricingResponse(List.of(), 0, 0L, 0.0, 0.0, 0.0, 0.0, 0.0);
        }

        int n = requests.size();
        long[] latenciesNanos = new long[n];
        @SuppressWarnings("unchecked")
        CompletableFuture<PricingResult>[] futures = new CompletableFuture[n];

        long wallStart = System.nanoTime();
        for (int i = 0; i < n; i++) {
            final int idx = i;
            final BatchPricingRequest req = requests.get(i);
            futures[i] = CompletableFuture.supplyAsync(() -> {
                long t0 = System.nanoTime();
                PricingResult result = pricer.price(req.termSheet(), req.marketData(), calendar);
                latenciesNanos[idx] = System.nanoTime() - t0;
                return result;
            }, executor);
        }

        List<PricingResult> results = new ArrayList<>(n);
        for (CompletableFuture<PricingResult> f : futures) {
            try {
                results.add(f.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Batch pricing interrupted", e);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof RuntimeException re) {
                    throw re;
                }
                throw new IllegalStateException("Batch pricing failed", e.getCause());
            }
        }
        long wallTotal = System.nanoTime() - wallStart;

        Arrays.sort(latenciesNanos);
        double p50 = percentileMicros(latenciesNanos, 0.50);
        double p95 = percentileMicros(latenciesNanos, 0.95);
        double p99 = percentileMicros(latenciesNanos, 0.99);
        double max = latenciesNanos[n - 1] / 1_000.0;
        double throughput = wallTotal > 0 ? (n * 1_000_000_000.0) / wallTotal : 0.0;

        return new BatchPricingResponse(results, n, wallTotal, throughput, p50, p95, p99, max);
    }

    private static double percentileMicros(long[] sortedNanos, double quantile) {
        int index = (int) Math.ceil(quantile * sortedNanos.length) - 1;
        index = Math.max(0, Math.min(sortedNanos.length - 1, index));
        return sortedNanos[index] / 1_000.0;
    }

    @PreDestroy
    @Override
    public void close() {
        executor.shutdown();
    }
}
