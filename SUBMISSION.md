# Submission Header: Problem 1 – High-Precision Bond Pricing Engine

- **Candidate Name:** Alok Tiwari
- **Institution & Roll Identifier:** VIT Bhopal University | `23BCE10824`
- **GitHub Repository Link:** `<<FILL_AFTER_PUSH>>`
- **Target Commit Hash:** `<<FILL_AFTER_FINAL_COMMIT>>`

## 1. Problem Definition

Build a deterministic, high-throughput bond pricing engine handling immutable validated term sheets, seven day-count conventions, backward cash-flow schedules (stubs, EOM rules, data-driven holiday calendars), yield-curve interpolation, analytical risk sensitivities, yield solving, and both interpretations of price elasticity of demand.

## 2. Solution Approach with Use Case

From a fixed-income user's viewpoint:
1. Supply a `TermSheet` (face, coupon, frequency, issue/first-coupon/maturity dates, day-count, business-day rule, holiday calendar, EOM, redemption, T+n lag, currency) via Java API, CLI, REST, or UI. Invalid inputs fail fast with typed errors (`InvalidTermSheetException`); nothing is silently corrected.
2. Generate an immutable schedule backward from maturity, adjusting payment dates against the calendar.
3. Price on `settlementDate` (mid-period, zero/negative yields, zero-coupon, 100-year bonds) or solve YTM from clean/dirty price.
4. Compute duration, convexity, DV01, yield elasticity, or auction-ladder demand elasticity.

**Trade-Off:** IEEE-754 `double` introduces binary rounding drift, whereas `BigDecimal` is ~1,000x slower for bulk grids. We isolate a `BigDecimal` (`DECIMAL128`, `HALF_EVEN`) reference engine from a primitive `double[]` fast path (`FastBondPricer`), verifying parity within `1e-9` relative error.

## 3. User Interface Design

A zero-dependency single-page UI (`src/main/resources/static/index.html`) backed by Spring Boot REST endpoints (`POST /price`, `/yield`, `/risk`, `/elasticity`, `/batch`, `GET /health`):
- Left panel: validated term-sheet inputs with presets (5Y Par, 10Y Zero-Coupon, Long-Stub EOM, 30Y Sovereign) and yield solver.
- Right panel: KPI grid (clean/dirty price, accrued, durations, convexity, DV01, yield elasticity), inline SVG price-vs-yield curve, cash-flow table, and demand-ladder analyzer.

## 4. System Architecture & Technical Approach

- **Domain (`domain`):** Immutable value objects (`TermSheet`, `Bond`, `CashFlow`, `Money`, `Yield`, `HolidayCalendar`) safe for lock-free sharing.
- **Day-Count (`daycount`):** Strategy pattern for `30/360 US`, `30E/360`, `30E/360 ISDA`, `ACT/360`, `ACT/365 Fixed`, `ACT/ACT ISDA`, and `ACT/ACT ICMA` (notional sub-period partitioning for stubs).
- **Schedule & Pricing (`schedule`, `pricing`):** `ScheduleGenerator` creates unadjusted accrual periods backward from maturity and adjusts payment dates. `DiscountSchedule` precomputes period exponents $e_k$ and accrued interest once per `(Bond, settlementDate)`. `BondPricer` evaluates $P_{\text{dirty}} = \sum CF_k (1+y/f)^{-e_k}$ via 42-digit `BigDecimalMath` (`ln`/`exp`/`pow`), hoisting $\ln(1+y/f)$ once per call and stepping unit periods by single multiplications. `YieldSolver` pairs Newton-Raphson (analytic derivative) with bracketed Brent fallback and typed `ConvergenceException`. `YieldCurve` loads CSV/JSON curves with linear and log-linear interpolation.
- **Risk & Elasticity (`risk`, `demand`):** Analytic Macaulay/modified duration, convexity, DV01, and yield elasticity $E_y = -D_{\text{mod}} y$; plus order-book arc elasticity, log-log OLS point elasticity ($\ln Q = \alpha + \beta \ln P$), classification, and revenue optimum.

## 5. Invariants, Concurrency & Edge Conditions

Automated JUnit 5 and `jqwik` property tests prove all 12 invariants: par pricing (`clean == face`), 10,000-trial round-trip `yield(price(y)) == y` within `1e-10`, exact `dirty == clean + accrued`, strict monotonicity, zero-coupon closed form, undiscounted cash-flow sum, ISDA/ICMA edge dates, finite-difference duration/convexity parity, `BigDecimal` vs `double[]` parity (`< 1e-9`), and typed error rejection (never `NaN`/`Infinity`).

`BatchPricingEngine` guarantees bit-identical output across `1, 2, 4, 8` threads and 100 runs by precomputing immutable `DiscountSchedule`/`CompiledBond` objects once and writing each bond's output into disjoint index slots (`out[i]`), avoiding shared mutable state.

## 6. Empirical Benchmarks & Performance Metrics

Measured on Windows 11 (`amd64`), AMD Family 23 (`availableProcessors=4`), 6,086 MB RAM, OpenJDK `21.0.7` (seed `20261205`, 10,000-bond fast / 1,000-bond `BigDecimal` portfolio × 5 scenarios):
- **Single-Bond Latency (10Y Semi-Annual):** `BigDecimal` p50 `278.50 us` (p95 `758.90 us`, p99 `4,248.30 us`); Fast `double[]` p50 `0.800 us` (p95 `1.300 us`, p99 `2.300 us`) — **348.1x p50 speedup**.
- **Yield Solve (500 Solves):** p50 `1,705.20 us` (p95 `67,891.80 us`); 500/500 converged via Newton-Raphson in `1–9` iterations (mode `5`, `36.2%`).
- **Batch Throughput:** Fast path `381,957` (1T), `800,762` (2T), `1,194,820` (4T), `1,064,478` (8T) bonds/sec; `BigDecimal` `571` (1T) to `1,361` (8T) bonds/sec (**1,126.9x** 4T speedup).

## 7. Trade-Off Analysis & Scalability Limits

- **10x Scale Bottlenecks:** (1) Per-request schedule generation for 100k+ monthly bonds allocates millions of `LocalDate`/`BigDecimal` objects, raising GC pause times; (2) single-JVM thread pools saturate memory bandwidth past physical cores (seen at 8T on 4 cores); (3) JSON serialization dominates REST batch latency.
- **Remediation:** Cache immutable `CompiledBond` schedules by term-sheet hash, shard batches across stateless workers over gRPC/Arrow binary payloads, and reserve `BigDecimal` for sign-off while routing scenario grids to `double[]` kernels.

## 8. AI Assistance Audit Log (MANDATORY)

- **AI Tools Used:** Antigravity with Gemini 4 Hydrogen (High).
- **Verified Flawed AI Output & Fix:** `<<TO BE FILLED BY ALOK FROM REAL BUGS>>` *(Real incidents logged in `AI_BUG_NOTES.md`.)*
