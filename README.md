# High-Precision Bond Pricing Engine

> **One-Command Run (Docker + Sample Portfolio + Benchmark):**
> ```bash
> make run
> ```
> *(Without `make`, run `mvn -B package -DskipTests && java -jar target/bond-pricing-engine.jar cli` or `docker build -t yubi-bond-pricing:1.0.0 . && docker run --rm yubi-bond-pricing:1.0.0 cli`.)*

Deterministic, high-throughput fixed-income pricing engine built in **Java 17** with a **`BigDecimal` (`DECIMAL128`, `HALF_EVEN`)** reference path and a parity-verified **`double[]` fast path**.

---

## Architecture Flow

```mermaid
flowchart LR
    TS["TermSheet (Immutable, Validated)"] --> SG["ScheduleGenerator (Backward + EOM + Stubs + Calendar)"]
    SG --> B["Bond + CashFlows"]
    B --> DS["DiscountSchedule (Period Exponents & Accrued)"]
    DS --> REF["BondPricer / YieldSolver (BigDecimal DECIMAL128, Newton + Brent)"]
    DS --> FAST["FastBondPricer (double[] Primitive Arrays)"]
    DS --> RISK["RiskCalculator (Macaulay, Modified, Convexity, DV01, Yield Elasticity)"]
    MKT["YieldCurve (CSV/JSON: Linear & Log-Linear)"] --> CBP["CurveBondPricer (Spread-Over-Curve)"]
    DS --> CBP
    TS --> BATCH["BatchPricingEngine (Fixed Thread Pool, Slot-Indexed Deterministic Output)"]
    BATCH --> REF
    BATCH --> FAST
    DEM["Order Book / Auction Ladder"] --> DEA["DemandElasticityAnalyzer (Arc + Log-Log OLS)"]
    API["Spring Boot REST API + Static UI"] --> REF
    API --> RISK
    API --> DEA
    API --> BATCH
```

```
[TermSheet + HolidayCalendar]
       │
       ▼
[ScheduleGenerator] ──► [Bond + CashFlows] ──► [DiscountSchedule]
                                                  ├──► BondPricer / YieldSolver (BigDecimal DECIMAL128)
                                                  ├──► FastBondPricer (double[] bulk path)
                                                  ├──► RiskCalculator (Duration, Convexity, DV01, E_yield)
                                                  └──► BatchPricingEngine (1/2/4/8 threads, slot-ordered)
[YieldCurve (CSV/JSON)] ──► CurveBondPricer (Linear / Log-Linear + Spread)
[Demand Ladder (JSON)]  ──► DemandElasticityAnalyzer (Arc + Log-Log OLS + Revenue Optimum)
```

---

## Both Interpretations of "Price Elasticity of Demand"

To avoid ambiguity in the specification, the engine implements and exposes **both** financial interpretations explicitly:

1. **Yield Elasticity of Price (`risk.RiskCalculator`):**
   Measures the percentage sensitivity of dirty bond price $P$ to a relative percentage change in yield $y$:
   $$E_{\text{yield}} = \frac{dP / P}{dy / y} = -D_{\text{mod}} \cdot y$$
   Returns `yieldElasticityDefined = false` with `0` when $y = 0$ (no `NaN`/`Infinity`).

2. **Demand-Side Price Elasticity (`demand.DemandElasticityAnalyzer`):**
   Given an order-book or auction demand ladder $\{(P_i, Q_i)\}$:
   - **Arc Elasticity** between adjacent points using the midpoint formula.
   - **Point Elasticity** via log-log Ordinary Least Squares: $\ln Q = \alpha + \beta \ln P \implies \hat{E} = \beta$, with $R^2$.
   - **Classification:** `ELASTIC` ($|\hat{E}| > 1$), `UNIT_ELASTIC` ($|\hat{E}| = 1 \pm 10^{-6}$), `INELASTIC` ($|\hat{E}| < 1$).
   - **Revenue Optimum:** Observed revenue-maximizing price $\arg\max_i P_i Q_i$ plus interior linear-fit optimum $P^* = a / (2b)$ where defined.
   - Degenerate curves (fewer than 2 points, $\le 0$ price/quantity, duplicate prices, flat or upward-sloping curves) raise `InvalidDemandCurveException`.

---

## Commands: Build, Test, Bench, Server & UI

| Command | Action |
|---|---|
| `make run` | Build Docker image (`maven:3.9.11-eclipse-temurin-17` -> `eclipse-temurin:17.0.14_7-jre-jammy`) and run end-to-end CLI demo + short benchmark |
| `make test` | Run full JUnit 5 + jqwik property-based & invariant test suite (`mvn -B test`) |
| `make bench` | Package jar and regenerate statistical benchmarks in [bench/results.md](bench/results.md) |
| `make wordcount` | Enforce `SUBMISSION.md <= 800` words |
| `java -jar target/bond-pricing-engine.jar server` | Start Spring Boot REST API & web UI at `http://localhost:8080` |

### REST Endpoints

- `POST /price` — dirty/clean price, accrued interest, derivative, cash-flow schedule
- `POST /yield` — yield-to-maturity solver (`NEWTON_RAPHSON` + `BRENT_FALLBACK`)
- `POST /risk` — Macaulay/modified duration, convexity, DV01, yield elasticity, schedule
- `POST /elasticity` — yield elasticity and/or demand-ladder arc + log-log OLS elasticity
- `POST /batch` — multi-bond, multi-scenario deterministic batch pricing (`REFERENCE_BIGDECIMAL` or `FAST_DOUBLE`)
- `GET /health` — service health status

---

## Pinned Versions

- **Java:** `17` (LTS) | **Spring Boot:** `3.4.5` | **JUnit Jupiter:** `5.11.4` | **jqwik:** `1.9.3`
- **Maven Plugins:** `enforcer:3.5.0`, `clean:3.4.1`, `resources:3.3.1`, `compiler:3.14.0`, `surefire:3.5.3`, `jar:3.4.2`, `exec:3.5.0`
- **Docker Images:** `maven:3.9.11-eclipse-temurin-17` (builder), `eclipse-temurin:17.0.14_7-jre-jammy` (runtime)
