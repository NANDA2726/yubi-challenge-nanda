Submission Header: Problem 1 – High-Precision Bond Pricing Engine

Candidate Name: Nanda K

Institution & Roll Identifier: VIT Bhopal University | 23BAI11009

GitHub Repository Link: https://github.com/NANDA2726/yubi-challenge-nanda

Target Commit Hash: 8990eb9 (full 8990eb90e4f6dd231726910c423551d7aed9258f). The final commit sent to the coordinator differs from it only in this line.

## 1. Problem Definition
Price fixed-rate and zero-coupon bullet bonds deterministically and fast: from a term sheet, settlement date and yield return clean, accrued and dirty price and risk; invert price to yield, with exact term-sheet conventions. Not implemented: yield-curve discounting, price elasticity of demand, floating, amortizing and callable bonds.

## 2. Solution Approach with usecase
Use case: a desk prices a 5-year 6% semi-annual bond for a given settlement day.
1. Client sends the term sheet (`POST /api/v1/price`, or a CSV row in the sample run).
2. Validation returns a 400 naming any bad field.
3. The engine builds the coupon schedule backward from maturity and finds the current period.
4. It returns clean, accrued and dirty price; `/yield`, `/risk` and `/batch/price` invert price, give duration and convexity, and price in bulk.

Trade-offs:
- Dates computed from the maturity anchor, never the previous date: no month-end drift.
- Accrual dates unadjusted, payment dates adjusted; discounting uses accrual dates (simplification).
- Exact BigDecimal for money, double for discounting: speed with bounded error.

## 3. User Interface Design wherever applicable
No GUI: a JSON REST API (five endpoints; errors as `{"error","message"}`) and a one-command sample run with a self-check.

## 4. System Architecture & Technical Approach
Formulation: dirty price P(y) = sum of CFj / (1 + y/f)^tj with tj = t0 + j coupon periods; accrued = coupon × elapsed/period under the day count; a short first stub is prorated; clean = dirty − accrued; yield solves P(y) = target.
- Java 21, Spring Boot 3.3.5; one framework-free `PricingService` serves API, CSV run and benchmark.
- Strategy enums (day counts, business-day rules); immutable records.
- Solver: Newton's method safeguarded by bisection in a bracket; price is strictly decreasing in yield, so the root is unique and convergence guaranteed.
- Discounting: one `StrictMath.pow` per price, other factors by multiplication (error below 1e-13 versus 8-decimal output); bit-reproducible on any JVM.

## 5. Invariants, Concurrency & Edge Conditions
88 fixed-seed tests prove:
- dirty = clean + accrued exactly; price falls as yield rises; par bonds price at 100 under every day count.
- Yield round trip within 1e-8 on 3,000 random bonds.
- 4,000 parallel calls give one identical result; parallel batch equals sequential, in order.

  Edge cases: stubs, leap years, month ends, ACT/ACT across years, holiday rolls, zero-coupon, negative yield, malformed JSON (400), wrong method (405), isolated bad batch items, 6,000 random month-end bonds.

## 6. Empirical Benchmarks & Performance Metrics
Environment: Intel i7-10510U (8 threads), Windows host, Docker Linux container, OpenJDK 21.0.13.1. Workload: 2,000 random bonds (fixed seed), 50,000 warm-up and 100,000 timed single-thread calls. p50 in µs; baseline = original code, 2 runs; after = 5 runs, median (range).
- Price from yield: 6.5–6.6 to 3.0 (2.0–3.8); p99 97–144 to 15.7
- Yield from price: 27.9–29.6 to 5.4 (3.0–5.6); p99 421–440 to 34.3
- Risk: 10.9–11.5 to 3.8 (2.6–5.3)
- Calls/s: price 70,700 to 234,900; solver 16,300 to 127,900
- Batch of 10,000 (one run): sequential 203,245 versus parallel 741,708 bonds/s, 3.65× on 8 threads

Every after-run beats every baseline run, but only 2 baseline runs exist (best exact permutation p ≈ 0.048) and laptop-VM spread is wide: read medians. Output identical in two separate environments (Docker Desktop container and an Ubuntu sandbox; checksum −1119666453).

## 7. Trade-Off Analysis & Scalability Limits
- Double discounting trades precision for speed: versus the older per-flow version, prices differ by at most 1.6e-14 relative (12 of 1.2 million differ in the 8th decimal).

At 10× load, model building is still about 93% of a call (3.0 versus 0.2 µs prebuilt). Remedy: cache accrual dates and models keyed by terms (needs calendars with value identity). Batch uses the shared fork-join pool; use a bounded executor and asynchronous jobs with back-pressure. The stateless service scales out.

## 8. AI Assistance Audit Log 
Tools: Claude (two chat sessions) for design, code, tests;

AI flaws found and fixed:
- AI-written accrued-interest code divided by the first period's day-count length. Under 30/360, 30 Jan to 31 Jan is 0 days, so such a stub crashed (HTTP 500; whole batch failed). An equivalence harness found it (2 of 200,000 cases); zero-length periods now accrue nothing, with regression tests.
- The solver accepted yields near −199%; added a −99% floor.
- `holidays.contains(null)` threw on immutable lists; replaced.
- AI assumed `mvn` was installed and proposed a BuildKit-only cache mount with no cold-build gain; removed.