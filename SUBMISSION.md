**Submission Header:** Problem 1 – High-Precision Bond Pricing Engine  
**Candidate Name:** Sanjay Shakthivel  
**Institution & Roll Identifier:** VIT Chennai | 23BCE1233  
**GitHub Repository Link:** https://github.com/Sanjay-005/yubi-challenge-bond-pricing.git  
**Target Commit Hash:** Frozen `main` HEAD (verified container build commit `ce89def`)  

## 1. Problem Definition
Institutional debt marketplaces require deterministic, auditable fixed-income valuation under complex contractual rules and heavy concurrent load. Standard IEEE-754 floating-point math introduces rounding drift across multi-year schedules, while naive loops fail under mixed day-count conventions, stub periods, holiday shifts, and institutional demand-book clearing. The engine must deterministically price heterogeneous bonds, compute risk sensitivities, model price elasticity of demand, and scale concurrently with zero numerical or allocation invariant breaches.

## 2. Solution Approach with Use Case
**User Flow (Yubi Debt Desk & Primary Book-Building):**
1. **Contract Ingestion:** Submit an immutable `BondTermSheet` (step-up coupons, amortization, day-count, business-day, and stub rules) and market snapshot (zero curve + spreads or quoted yield) via REST or batch API.
2. **Schedule & Calendar Resolution:** `CashFlowScheduleGenerator` generates EOM-preserving dates, resolves NSE/RBI holidays from SQL, and computes coupon/principal schedules.
3. **Valuation & Audit:** `DeterministicBondPricer` outputs dirty/clean price, accrued interest, YTM, Z-spread, duration, DV01, and convexity, persisting a SHA-256 fingerprint in SQL.
4. **Demand Elasticity & Clearing:** `DemandElasticityEngine` measures bid sensitivity and clears supply via uniform-price auction.

**Trade-Off:** Dual-path design pairs `DeterministicBondPricer` (`DECIMAL128`) for auditability with `FastBondValuationKernel` (`double[]` + Kahan summation) for sub-microsecond throughput, avoiding pure-`double` drift and pure-`BigDecimal` latency.

## 3. User Interface Design
An API-first JSON REST interface (`/api/v1/bonds/price`, `/batch-price`, `/elasticity`, `/{bondId}/audits`) returns RFC-7807 `ProblemDetail` errors on invalid inputs, paired with a one-command evaluation runner (`make run` / `docker run`) emitting structured benchmark telemetry.

## 4. System Architecture & Technical Approach
- **Math Formulation:** Cash flows $CF_i$ at year fractions $t_i$ discount via $P_{\text{dirty}} = \sum_i CF_i (1 + r_i/m)^{-m t_i}$ using pure `DECIMAL128` `BigDecimalMath.pow` ($\exp(-m t_i \ln(\text{base}))$). Analytical derivatives yield $\text{DV01} = -\frac{dP}{dy}\cdot 10^{-4}$ and Convexity $\frac{1}{P}\frac{d^2P}{dy^2}$. Arc elasticity uses midpoint normalization $E_d = \frac{\Delta Q / \bar{Q}}{\Delta P / \bar{P}}$.
- **Structures & Primitives:** `YieldCurve` stores sorted primitive `double[]` and `BigDecimal[]` arrays with $O(\log K)$ `Arrays.binarySearch` interpolation. `YieldRootFinder` combines Newton-Raphson with bracketed bisection for guaranteed convergence. `ConcurrentBatchPricingService` uses `ConcurrentHashMap` curve caching and a bounded `ExecutorService` (`CompletableFuture`) sized to CPU cores. `BondPricingRepository` persists indexed tables in H2 (`MODE=PostgreSQL`).

## 5. Invariants, Concurrency & Edge Conditions
- **Invariants:** (1) `dirtyPrice == cleanPrice + accruedInterest`; (2) exact principal conservation $\sum \text{principal}_i = \text{faceValue}$; (3) strict yield monotonicity ($\partial P/\partial y < 0$) and convexity; (4) `FastKernel` parity $\le 10^{-6}$ vs. `DECIMAL128`; (5) monotone demand $Q(P_2) \le Q(P_1)$ and zero over-allocation ($\sum \text{alloc}_i \le \text{targetSupply}$); (6) bit-identical SHA-256 outputs across threads.
- **Adversarial Tests:** `jqwik` property fuzzing (400+ randomized bonds/books), leap-year crossings (`2024-02-29`), month-end holiday shifts (`MODIFIED_FOLLOWING`), step-up amortizers, pro-rata auction ties, and invalid REST inputs (`400 Bad Request`).

## 6. Empirical Benchmarks & Performance Metrics
**Environment:** Docker `eclipse-temurin:21-jre-alpine` (`Java 21.0.13.1`, `-XX:+UseG1GC`), Spring Boot 3.4.0, H2 PostgreSQL mode; 3,000 unseen multi-convention bonds (0.5–9 yr, 5–12% coupon, 25–325 bps spread) and 50,000 10-period `FastKernel` runs post-warmup:
- **Concurrent `BigDecimal` Batch (3,000 bonds):** `3,637.6 bonds/sec`, `p50 = 1,388.86 µs`, `p95 = 12,412.65 µs`, `p99 = 22,536.13 µs`.
- **`FastKernel` Path (50,000 bonds):** `285.2 ns` avg (`3,506,563 bonds/sec`).
- **Numerical Parity (500 bonds):** Max drift = `3.010e-07`.
- **Container Build & Eval:** `29.68 s` fresh Maven build+18 tests; `1.74 s` end-to-end `docker run` evaluation.

## 7. Trade-Off Analysis & Scalability Limits
- **Trade-Off:** Immutable `BigDecimal` cash flows prioritize thread-safety and precision over GC overhead; `FastKernel` trades 34-digit precision for zero-allocation speed bounded by parity tests.
- **10× Scale Bottlenecks & Remediation:** At 10× load (30,000+ bonds/sec), `BigDecimalMath` allocations increase G1GC pauses and synchronous SQL audit inserts contend on DB locks. **Remediation:** Route live quotes via `FastKernel` over primitive buffers, stream audits asynchronously over Kafka/batch JDBC into partitioned PostgreSQL, and scale stateless Kubernetes pods backed by Redis curve caches.

## 8. AI Assistance Audit Log (Mandatory)
- **Tools Used:** Antigravity AI coding assistant (Google Gemini).
- **Diagnosed AI Bug & Fix:** Initial generated code rounded solved `ytm` to 8 decimal places (`OUTPUT_SCALE = 8`) and tested convexity with finite-difference step $h = 10^{-5}$. Under `jqwik` fuzzing, long-duration bonds failed round-trip parity by `1.043e-5` (duration amplification $\Delta P \approx P \cdot D_{\text{mod}} \cdot \Delta y$), while $h = 10^{-5}$ amplified 8-decimal price rounding by $10^{10}$ in $\frac{\Delta^2 P}{h^2}$. **Fix:** Raised `ytm` scale to 10 (matching SQL `NUMERIC(14,10)`) and changed finite-difference step to 1 bps ($10^{-4}$), restoring parity to $< 10^{-6}$.
