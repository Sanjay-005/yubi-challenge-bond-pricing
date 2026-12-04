# Yubi High-Precision Bond Pricing & Demand Elasticity Engine

**Problem Statement 1 — Yubi Engineering Campus Challenge**

A deterministic, high-throughput fixed-income valuation, risk sensitivity, and institutional demand-clearing service engineered in **Java 21 + Spring Boot 3.4 + SQL (H2 PostgreSQL Mode)**.

---

## Architectural Execution Flow

```text
  [HTTP REST / Batch Request]
               |
               v
  +-----------------------------+      +--------------------------------+
  | BondTermSheet & MarketData  | ---> | SQL Repository & Curve Cache   |
  | (Strict Domain Validation)  |      | (H2 PostgreSQL + ConcurrentMap)|
  +-----------------------------+      +--------------------------------+
               |
               v
  +-----------------------------+
  | Calendar & Day-Count Engine |  ACT/360, ACT/365F, 30/360 US, 30E/360,
  | (ISDA Business Day Rules)   |  ACT/ACT ISDA, ACT/ACT ICMA + Holidays
  +-----------------------------+
               |
               v
  +-----------------------------+
  | CashFlowScheduleGenerator   |  Short/Long First/Last Stubs, EOM,
  | (Principal Conservation)    |  Step-Up Coupons, Amortizing Schedules
  +-----------------------------+
               |
       +-------+---------------------------------------+
       |                                               |
       v                                               v
  +-------------------------------------+   +------------------------------+
  | Valuation & Risk Engine             |   | DemandElasticityEngine       |
  | - DeterministicBondPricer (DEC128)  |   | - Arc & Point Elasticity     |
  | - FastBondValuationKernel (Kahan)   |   | - Uniform-Price Clearing     |
  | - YieldRootFinder (Newton+Bisect)   |   | - Pro-Rata Tie-Break (<=Sup) |
  | - ConcurrentBatchPricingService     |   +------------------------------+
  +-------------------------------------+
       |
       v
  [Deterministic SHA-256 Audit Log + JSON / Benchmark Telemetry]
```

---

## One-Command Execution Routine (< 3 Minutes)

Ensure Docker is running, then execute **one command** from the repository root:

```bash
make run
```

Or run the equivalent Docker commands directly:

```bash
docker build -t yubi-bond-pricing-engine . && docker run --rm yubi-bond-pricing-engine
```

### What This Single Command Executes
1. **Builds & Tests (`docker build`):** Compiles Java 21 sources inside `maven:3.9.9-eclipse-temurin-21-alpine`, runs all JUnit 5 unit tests, Spring Boot `MockMvc` + SQL integration tests, and **400+ randomized `jqwik` property-based invariant checks**, and packages the Spring Boot executable JAR.
2. **End-to-End Evaluation (`docker run`):** Boots the Spring Boot server on an ephemeral port (`--server.port=0`), seeds Indian market holidays and multi-convention bond term sheets into SQL, verifies live HTTP `POST /api/v1/bonds/price` + `GET /api/v1/bonds/{id}/audits`, solves uniform-price clearing + price elasticity on an institutional order book, checks `BigDecimal` vs. `FastKernel` numerical parity across 500 unseen dynamic bonds, benchmarks 3,000 concurrent `BigDecimal` valuations and 50,000 `FastKernel` valuations, and exits cleanly with status `0`.

---

## Running Locally (Without Docker) & Live REST Server Mode

### Run Automated Test Suite (Unit + Integration + Property Invariants)
```bash
mvn test
```

### Start Live REST API Server (Port 8080)
```bash
docker run --rm -p 8080:8080 yubi-bond-pricing-engine --server.port=8080 --yubi.pricing.evaluation-mode=false
```

### Key REST Endpoints
- `POST /api/v1/bonds/price` — Price single bond (quoted yield or zero curve + credit/liquidity spreads) and persist SHA-256 SQL audit
- `POST /api/v1/bonds/batch-price` — Multi-threaded batch valuation returning `p50`/`p95`/`p99` latency (µs) and throughput
- `POST /api/v1/bonds/elasticity` — Compute arc/point price elasticity of demand and uniform-price auction allocations
- `GET /api/v1/bonds/{bondId}/audits` — Query deterministic SQL valuation audit log
- `GET /actuator/health` — Service health probe

---

## Repository Structure

```text
yubi-challenge-bond-pricing/
├── README.md                  # Architecture, run commands, and API reference
├── SUBMISSION.md              # Technical report (<= 800 words, 8 required sections)
├── Dockerfile                 # Multi-stage pinned container build & evaluation entrypoint
├── Makefile                   # One-command `make run` target
├── pom.xml                    # Pinned Java 21 / Spring Boot 3.4.0 / jqwik 1.9.2 build
├── .github/workflows/ci.yml   # Automated CI pipeline
├── src/main/...               # Modular production engine (domain, calendar, schedule, pricing, elasticity, persistence, api)
└── tests/java/...             # Unit, edge-case, integration, and jqwik invariant suites
```
