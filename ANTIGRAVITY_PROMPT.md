# MASTER BRIEF FOR ANTIGRAVITY: Yubi Engineering Campus Challenge, Problem 1

You are my senior engineering pair. Build a complete, submission-ready repository for the
**Yubi Engineering Campus Challenge, Problem 1: High-Precision Bond Pricing Engine**.
I will defend every design decision live with Yubi's platform engineers, so:

* Keep the code clear and modular. No clever tricks I cannot explain.
* After each phase, give me a short plain-English explanation of what you built and why.
* Never invent benchmark numbers, test results, or audit-log entries. Run things and report real output.

## 0\. Candidate details (for SUBMISSION.md header)

* Candidate: Alok Tiwari
* Institution: VIT Bhopal University | Roll number: `<<23BCE10824>>`
* Repo URL: `<<FILL\_AFTER\_PUSH>>` | Commit SHA: `<<FILL\_AFTER\_FINAL\_COMMIT>>`
* Problem: **Problem 1 – High-Precision Bond Pricing Engine**

## 1\. The official problem statement (verbatim intent)

"Construct a deterministic, high-throughput bond pricing engine that handles market data, complex
term-sheet conventions, day-count fractions, cash-flow schedules, price elasticity of demand."

## 2\. How I will be graded. Optimize for this.

|Pillar|Weight|What they check|
|-|-|-|
|Correctness \& System Invariants|35%|Stable under stress, unseen inputs, edge cases; no violated invariants|
|Software Engineering Rigor|25%|Clean modules, reproducible build, docs, automated tests|
|Performance \& Quantitative Depth|20%|Latency/throughput numbers that are statistically sound|
|Technical Defense|20%|I can explain details and adapt live to changed constraints|

## 3\. Non-negotiable mandates (failure = disqualification)

1. **One-command run.** `make run` builds and runs end-to-end on sample data in **under 3 minutes**.
2. **Strict dependency pinning.** Every dependency and base image pinned to an exact version (no `latest`, no ranges). Build must succeed from a clean clone.
3. **Invariant tests.** Automated tests that prove core invariants (see section 7).
4. **No hardcoding.** No lookup tables of answers, no over-fitting. It will run on **out-of-sample data, stress workloads and adversarial inputs**.
5. **Freeze.** Nothing may depend on post-deadline changes. Deadline: Sunday 5:00 PM IST.

## 4\. Tech stack (chosen to match my strengths: Java, Spring Boot, Docker, JUnit)

* **Java 17 (LTS)**, **Maven** (pin plugin versions too), **JUnit 5**, **jqwik** (property-based tests), **Spring Boot 3.x** only for the thin REST layer and the web UI.
* Money and rate math: `java.math.BigDecimal` with an explicit `MathContext` (DECIMAL128) and `RoundingMode.HALF\_EVEN`. Never use `double` in the reference pricing path.
* A separate, clearly-labelled **fast path** using primitive `double` arrays for bulk throughput, with a test proving it matches the BigDecimal path within a stated tolerance (e.g. 1e-9 relative).
* Docker: multi-stage build, pinned base images (e.g. `maven:3.9.x-eclipse-temurin-17`, `eclipse-temurin:17-jre`). Verify the exact tags exist before using them.
* Verify every pinned version actually resolves. Do not guess version numbers.

## 5\. Repository layout (must match exactly)

```
yubi-challenge-bond-pricing/
├── README.md        # architecture flow + ONE run command + how to run tests
├── SUBMISSION.md    # <= 800 words, exact 8-section template (section 10)
├── Dockerfile
├── Makefile         # targets: run, test, bench, build
├── pom.xml
├── src/main/java/.../
│   ├── domain/      # immutable value objects: Bond, TermSheet, CashFlow, Money, Yield
│   ├── daycount/    # DayCountConvention strategy implementations
│   ├── schedule/    # schedule generation, business-day adjustment, calendars
│   ├── pricing/     # price/yield/accrued, solver
│   ├── risk/        # duration, convexity, DV01, elasticity
│   ├── demand/      # demand-side price elasticity (section 6.6)
│   ├── batch/       # high-throughput batch engine
│   ├── api/         # Spring Boot REST controllers + DTO validation
│   └── cli/         # demo runner used by `make run`
├── src/main/resources/static/   # simple UI
├── src/test/java/...            # unit, edge-case, property, invariant, parity tests
├── data/sample/                 # sample term sheets + market data (CSV/JSON)
└── bench/                       # benchmark harness + generated results
```

## 6\. Functional requirements

### 6.1 Term-sheet model (immutable, validated)

Face value, coupon rate, coupon frequency (annual, semi-annual, quarterly, monthly), issue date,
first-coupon date (optional, supports **short/long stubs**), maturity date, day-count convention,
business-day convention, holiday calendar, end-of-month rule, redemption value (default 100),
settlement lag (T+n), currency. Support **zero-coupon** bonds. Reject invalid input with clear
typed errors (maturity <= issue, negative frequency, etc.). Never silently correct.

### 6.2 Day-count conventions (Strategy pattern, one class each)

30/360 US (Bond Basis), 30E/360, 30E/360 ISDA, ACT/360, ACT/365 Fixed, ACT/ACT ISDA, ACT/ACT ICMA.
Handle leap years, February month-ends, and the 31st-day rules exactly per published definitions.
Cite the rule each class implements in its Javadoc.

### 6.3 Cash-flow schedule

Backward generation from maturity, EOM rule, stub handling, business-day adjustment
(Following, Modified Following, Preceding, None) using a **calendar supplied as data** (weekends plus a
holiday list from input), not hardcoded dates.
Output: ordered list of (accrual start, accrual end, payment date, coupon amount, principal).

### 6.4 Pricing

* Price from yield: dirty price, accrued interest, clean price (dirty = clean + accrued).
* Yield from price: **Newton-Raphson with bisection/Brent fallback**; guaranteed bracketing; configurable tolerance; max iterations; detect non-convergence and return a typed error rather than a wrong number.
* Handle fractional first period (settlement mid-period), settlement on a coupon date, and last coupon period.
* Support negative and zero yields and very long maturities (e.g. 100 years).

### 6.5 Risk measures

Macaulay duration, modified duration, convexity, DV01/PV01. Validate analytic results against a
bump-and-reprice finite difference in tests.

### 6.6 "Price elasticity of demand" (the vague phrase in the brief, so be explicit)

Implement and document **both** interpretations and state them clearly in the README:

1. **Yield elasticity of price:** `E = (dP/P) / (dy/y)` derived from modified duration.
2. **Demand elasticity w.r.t. price:** given a demand curve as input data (price vs quantity bids,
e.g. an order-book or auction ladder), compute **arc elasticity** between points and **point
elasticity** via log-log least-squares fit. Output elasticity, classification
(elastic / unit / inelastic) and the revenue-maximizing price point where defined.
Handle degenerate input (single point, zero quantity, non-monotone curve) with explicit errors.

### 6.7 Market data

Ingest a yield curve (tenor to rate), with linear and log-linear interpolation. Price a bond off
the curve (spread over curve). Input from CSV/JSON in `data/sample/`.

### 6.8 High-throughput batch engine

`List<TermSheet>` in, results out. Precompute schedules once, reuse across yield scenarios, use
parallel streams or a fixed thread pool, and **produce identical results regardless of thread count or
ordering** (determinism is a graded property). Target: tens of thousands of bonds/sec on a laptop;
report whatever you actually measure.

### 6.9 REST API + simple UI (SUBMISSION section 3 asks for UI where applicable)

Endpoints: `POST /price`, `POST /yield`, `POST /risk`, `POST /elasticity`, `POST /batch`, `GET /health`.
Bean Validation on DTOs, consistent error JSON. A single static page: enter a bond, see schedule table,
clean/dirty price, accrued, duration, and a price-vs-yield chart. Keep it simple and working.

## 7\. Invariants that MUST have automated tests

1. Par: coupon == yield (on a coupon date) gives clean price == face.
2. Round-trip: `yield(price(y)) == y` within 1e-10 for 10,000 random valid bonds.
3. `dirty == clean + accrued` always.
4. Price strictly decreases as yield increases (monotonicity), across all conventions.
5. Zero-coupon closed form: `P = R / (1+y/f)^(f\*t)` matches the engine.
6. Sum of undiscounted cash flows == total coupons + redemption.
7. Day-count fractions: published textbook/ISDA examples, leap years, Feb 28/29/30/31 edges.
8. **Determinism:** same input yields byte-identical output across 100 runs and across 1, 2, 8 threads.
9. BigDecimal path vs fast `double` path parity within stated tolerance.
10. Duration/convexity match bump-and-reprice within tolerance.
11. Invalid inputs raise typed errors; no NaN/Infinity ever leaks out.
12. Immutability and thread-safety of domain objects (shared across threads).
Use **jqwik property tests** for 2, 3, 4 and 8. Derive expected values **independently of the code
under test** (closed forms or textbook numbers you can cite). Do not copy the engine's own output into assertions.

## 8\. Benchmarks (real, statistically honest)

Build `bench/` harness (JMH is fine if it stays simple, otherwise a custom harness with warm-up).
Report: single-bond price latency **p50/p95/p99**, yield-solve latency, batch throughput (bonds/sec)
at 1/2/4/8 threads, speedup of fast path vs BigDecimal path, iteration-count distribution of the solver.
Record environment: CPU, cores, RAM, OS, JDK version, JVM flags, dataset size and generation seed.
Write results to `bench/results.md` automatically. `make bench` regenerates them. **Never fabricate numbers.**

## 9\. Build and run

* `make run`: builds the Docker image and runs the demo: prices the sample portfolio, prints the schedule/prices/risk/elasticity, runs a short benchmark, and exits. **Must finish < 3 minutes.**
* `make test`: runs the full suite. `make bench`: full benchmark.
* README must contain that one command at the top, then the architecture flow diagram (ASCII or Mermaid).
* Generate sample data with a fixed seed, plus a handful of hand-written textbook bonds.

## 10\. SUBMISSION.md (HARD LIMIT: 800 words; add `make wordcount` that fails above 800)

Use exactly this structure:

```
Submission Header: Problem 1 – High-Precision Bond Pricing Engine
Candidate Name / Institution \& Roll Identifier / GitHub Repository Link / Target Commit Hash
1. Problem Definition
2. Solution Approach with usecase (step-by-step from the user's viewpoint; decision trade-offs + rationale)
3. User Interface Design
4. System Architecture \& Technical Approach (math formulation; data structures/algorithms and why)
5. Invariants, Concurrency \& Edge Conditions
6. Empirical Benchmarks \& Performance Metrics (real numbers from bench/results.md + environment)
7. Trade-Off Analysis \& Scalability Limits (explicit bottlenecks at 10x scale + remediation architecture)
8. AI Assistance Audit Log (MANDATORY)
```

Section 8 rules: list the AI tools used (Antigravity + the model it used). Include **at least one real
instance** where the AI produced flawed logic, with diagnosis and fix. Leave this as
`<<TO BE FILLED BY ALOK FROM REAL BUGS>>`. **Do not invent a bug.** Keep a running file
`AI\_BUG\_NOTES.md` where you log every bug, wrong assumption, or failing test you hit and fix
during the build (what broke, why, how fixed). I will use it for section 8.

## 11\. Working method (follow this order, commit after each phase)

1. Scaffold repo, `pom.xml` with pinned versions, Dockerfile, Makefile, empty test run passing.
2. Domain model + validation. 3. Day-count conventions + tests. 4. Schedule generator + tests.
3. Pricing + solver + tests. 6. Risk + elasticity (both kinds) + tests. 7. Yield curve/market data.
4. Batch engine + determinism tests. 9. REST API + UI. 10. Benchmarks. 11. README + SUBMISSION.md.
5. Final verification: fresh clone into an empty folder, run `make run` from scratch, time it, run `make test`.
Use small, meaningful commit messages. At the end print a **defense cheat-sheet**: the 10 questions a
Yubi engineer is most likely to ask about this design (e.g. why BigDecimal, why Brent fallback, how is
determinism guaranteed under parallelism, what breaks at 10x) with concise answers.

## 12\. Definition of done (check every box)

* \[ ] `make run` works from a clean clone in under 3 minutes
* \[ ] All dependencies and Docker images pinned and verified
* \[ ] All section 7 invariants tested and passing
* \[ ] No hardcoded answers; works on unseen random and adversarial inputs
* \[ ] Real benchmark results with environment recorded
* \[ ] SUBMISSION.md at or under 800 words with all 8 sections
* \[ ] README has run command + architecture flow
* \[ ] `AI\_BUG\_NOTES.md` populated with real issues
* \[ ] No TODOs, dead code, or secrets in the repo

