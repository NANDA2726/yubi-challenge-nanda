# Yubi Engineering Campus Challenge: Problem 1, High-Precision Bond Pricing Engine

A deterministic bond pricing engine in Java 21 and Spring Boot 3.3.5. From a term sheet, a settlement date and a
yield it returns clean price, accrued interest, dirty price, duration and convexity, and it inverts a price back to a
yield. It supports five day-count conventions, coupon schedules with short first-period stubs, business-day
adjustment with holiday calendars, and parallel batch pricing, behind a REST API.

The full technical write-up is in [SUBMISSION.md](SUBMISSION.md).

## Run (one command)

```
make run
```

Without `make` (for example Windows PowerShell):

```
docker build -t yubi-bond .
docker run --rm yubi-bond
```

This builds the image and runs the sample evaluation on `src/main/resources/sample/sample_bonds.csv` (12 bonds
covering every day count, frequency and a stub, a month-end schedule, a zero-coupon bond, a negative yield and a
30-year bond). It prints a results table, audits the results against the system invariants, and ends with:

```
SELF-CHECK: PASS
```

The exit code is `0` on success and non-zero if any row fails to price or any invariant is violated. The output is
fully deterministic: two runs, or two machines, print identical text. A cold build measured 95.2 s on a laptop (i7-10510U) with the build cache cleared and the base images already pulled.

Requirements: Docker 23 or newer (BuildKit is the default builder). Nothing else is needed on the host.

## Tests

```
make test
```

or `docker build --target test -t yubi-bond-test .`. This runs all 88 tests inside Docker. With JDK 21 and Maven
installed locally, `mvn test` runs the same suite. Tests live in `tests/`.

## Benchmark

```
make bench
```

or `docker run --rm yubi-bond --benchmark`. Prints the environment, warm-up, per-call latency percentiles
(p50, p95, p99, p99.9, max, mean, calls per second) for four operations, batch throughput (sequential versus
parallel) and a checksum that is identical on every run. Timings depend on the machine; results are in SUBMISSION.md.

## REST API

```
make serve
```

or `docker run --rm -p 8080:8080 yubi-bond --server`. The server listens on `http://localhost:8080`.

| Endpoint | Input | Output |
|---|---|---|
| `POST /api/v1/price` | bond, settlement, yield | clean price, accrued interest, dirty price |
| `POST /api/v1/yield` | bond, settlement, cleanPrice | yield |
| `POST /api/v1/risk` | bond, settlement, yield | Macaulay duration, modified duration, convexity |
| `POST /api/v1/schedule` | bond | coupon periods (accrual start/end, payment date) |
| `POST /api/v1/batch/price` | `requests`: list of price requests (max 10,000) | list of results, in request order |

Example:

```
curl -s -X POST http://localhost:8080/api/v1/price -H "Content-Type: application/json" -d '{
  "bond": {"issue":"2024-01-15","maturity":"2029-01-15","couponRate":0.06,
           "frequency":"SEMI_ANNUAL","dayCount":"THIRTY_360_BOND_BASIS"},
  "settlement":"2024-01-15","yield":0.05}'
```

returns `{"cleanPrice":104.37603197,"accruedInterest":0.00000000,"dirtyPrice":104.37603197}`.

PowerShell:

```
$body = '{"bond":{"issue":"2024-01-15","maturity":"2029-01-15","couponRate":0.06,"frequency":"SEMI_ANNUAL","dayCount":"THIRTY_360_BOND_BASIS"},"settlement":"2024-01-15","yield":0.05}'
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/price -ContentType "application/json" -Body $body
```

Fields:

- Dates are `yyyy-MM-dd`. Rates and yields are decimals (`0.06` is 6%). Prices are per 100 of nominal.
- `couponRate` is between 0 and 1; `0` means a zero-coupon bond. `frequency` also sets the yield compounding.
- `frequency`: `ANNUAL`, `SEMI_ANNUAL`, `QUARTERLY`, `MONTHLY`.
- `dayCount`: `THIRTY_360_BOND_BASIS`, `THIRTY_E_360`, `ACT_360`, `ACT_365F`, `ACT_ACT_ISDA`.
- `businessDay` (optional, default `MODIFIED_FOLLOWING`): `UNADJUSTED`, `FOLLOWING`, `MODIFIED_FOLLOWING`, `PRECEDING`.
- `holidays` (optional): a list of dates added to the weekend calendar (max 10,000).
- Settlement must be on or after issue and before maturity. Yields below -99% are rejected.

Errors are JSON: `400 {"error":"invalid_request","message":"..."}` for bad values (the message names the field),
`400 {"error":"malformed_request",...}` for unparseable bodies, `422 {"error":"calculation_failed",...}` if the
solver cannot converge. In a batch, a bad item returns `{"ok":false,"error":"..."}` in its own slot and never fails
the other items.

## How it works (execution flow)

```
CSV row or JSON request
  -> PricingService         validates input, maps to a Bond, one code path for API, sample run and benchmark
  -> ScheduleGenerator      accrual dates built backward from maturity (each date computed from the maturity
                            anchor, so month ends never drift); coupon periods with adjusted payment dates
  -> CashFlowModel          outstanding cash flows, exact accrued interest, stub proration, time of each flow
  -> BondPricer             price from yield; yield from price (Newton safeguarded by bisection); risk measures
  -> Quote / Risk           values rounded once, to 8 decimals (HALF_EVEN)
```

Key decisions: exact `BigDecimal` for money, accrued interest and year fractions; `double` with one
`StrictMath.pow` per price for discounting (bit-reproducible on every JVM and platform); price is strictly
decreasing in yield, so the solver's root is unique and bracketed.

## Repository layout

```
README.md          this file
SUBMISSION.md      technical write-up
Dockerfile         multi-stage build (test stage, build stage, runtime), base images pinned by digest
Makefile           run, test, bench, serve
src/main/java/com/nanda/bond/
    daycount/      day-count conventions
    schedule/      frequency, business-day rules, holiday calendars, schedule generation
    pricing/       bond term sheet, cash-flow model, pricer, quote and risk types
    api/           REST controller, error handler, request validation and service
    sample/        CSV sample runner with self-check
    benchmark/     benchmark harness
src/main/resources/sample/sample_bonds.csv     sample evaluation data
tests/             unit, edge-case, property and invariant tests
```

## Pinned environment

Java 21 (Eclipse Temurin), Maven 3.9.9 and Spring Boot 3.3.5, whose parent POM pins every library version. Both
Docker base images are pinned by SHA-256 digest in the `Dockerfile`.

## Scope

Implemented: fixed-rate and zero-coupon bullet bonds, five day counts, four business-day rules, stubs, price and
yield conversion, duration and convexity, batch pricing. Not implemented: yield-curve discounting from market data,
price elasticity of demand, floating-rate, amortizing and callable structures. Pricing discounts at accrual dates;
payment-date adjustment affects the schedule only.