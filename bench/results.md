# Benchmark Results

## Environment

- **Generated At:** 2026-12-05T11:30:30.534243700Z
- **OS:** Windows 11 10.0 (amd64)
- **CPU / Cores:** AMD64 Family 23 Model 24 Stepping 1, AuthenticAMD (availableProcessors=4)
- **System RAM:** 6086 MB
- **JDK:** 21.0.7 (OpenJDK 64-Bit Server VM 21.0.7+6-LTS)
- **JVM Flags:** (default)
- **Dataset & Seed:** seed=`20261205`, fastPortfolio=`10000` bonds x `5` scenarios, refPortfolio=`1000` bonds x `5` scenarios

## Single-Bond Latency (Precomputed Schedule)

| Path | p50 (us) | p95 (us) | p99 (us) |
|---|---:|---:|---:|
| BigDecimal (`DECIMAL128`) Price | 278.50 | 758.90 | 4248.30 |
| Fast (`double[]`) Price | 0.800 | 1.300 | 2.300 |
| Yield Solve (`BigDecimal` Newton+Brent) | 1705.20 | 67891.80 | 203836.90 |

- **Single-bond p50 Speedup (Fast vs BigDecimal):** 348.1x

## Batch Throughput (Bond-Valuations / Sec, Schedule Reused)

| Threads | Fast Path (`double[]`) bonds/sec | Reference (`BigDecimal`) bonds/sec |
|---:|---:|---:|
| 1 | 381,957 | 571 |
| 2 | 800,762 | 650 |
| 4 | 1,194,820 | 1,060 |
| 8 | 1,064,478 | 1,361 |

- **4-Thread Batch Speedup (Fast vs BigDecimal):** 1126.9x

## Yield Solver Iteration Distribution (500 Solves)

- **Methods:** Newton-Raphson=500, Brent Fallback=0

| Iterations | Count | Share (%) |
|---:|---:|---:|
| 1 | 1 | 0.2% |
| 3 | 3 | 0.6% |
| 4 | 69 | 13.8% |
| 5 | 181 | 36.2% |
| 6 | 169 | 33.8% |
| 7 | 59 | 11.8% |
| 8 | 15 | 3.0% |
| 9 | 3 | 0.6% |
