package com.nanda.bond.benchmark;

import com.nanda.bond.api.ApiModels.BatchPriceRequest;
import com.nanda.bond.api.ApiModels.BondSpec;
import com.nanda.bond.api.ApiModels.PriceRequest;
import com.nanda.bond.api.PricingService;
import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.pricing.Bond;
import com.nanda.bond.pricing.BondPricer;
import com.nanda.bond.pricing.CashFlowModel;
import com.nanda.bond.pricing.Quote;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.Frequency;
import com.nanda.bond.schedule.HolidayCalendar;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Self-contained benchmark: warm-up first, a fixed-seed workload, per-call latency percentiles,
 * and batch throughput (parallel vs sequential) over several rounds. Timings are inherently machine-dependent,
 * so the environment is printed with the results. Every result feeds a checksum so the JIT cannot
 * discard the work being measured.
 */
public final class Benchmark {

    public record Config(int bonds, int warmupCalls, int measuredCalls, int batchSize,
                         int batchWarmupRounds, int batchRounds) {
        public static Config standard() {
            return new Config(2_000, 50_000, 100_000, 10_000, 3, 7);
        }
    }

    private static final long SEED = 20261205L;

    private record Case(Bond bond, LocalDate settlement, BigDecimal yield, BigDecimal cleanPrice, CashFlowModel model) {
    }

    @FunctionalInterface
    private interface Op {
        int run(Case c);
    }

    private record Latency(int sink, long p50Nanos) {
    }

    private Benchmark() {
    }

    public static void run(PrintStream out) {
        run(out, Config.standard());
    }

    static void run(PrintStream out, Config cfg) {
        List<Case> cases = workload(cfg.bonds());
        int checksum = 0;

        out.println("Benchmark: bond pricing engine");
        out.printf(Locale.ROOT, "Environment: Java %s (%s), %s %s, %d CPU threads, %d MB max heap%n",
                System.getProperty("java.version"), System.getProperty("java.vm.name"),
                System.getProperty("os.name"), System.getProperty("os.arch"),
                Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() / (1024 * 1024));
        out.printf(Locale.ROOT, "Workload: %d random bonds (seed %d): maturities 1.1 to 25 years, all frequencies, "
                + "day counts and business-day rules, random settlement dates%n", cfg.bonds(), SEED);
        out.printf(Locale.ROOT, "Method: %d warm-up calls, then %d timed calls per operation, one thread; "
                + "latency per call in microseconds%n%n", cfg.warmupCalls(), cfg.measuredCalls());

        out.printf(Locale.ROOT, "%-34s %8s %8s %8s %8s %8s %10s %12s%n",
                "operation", "p50", "p95", "p99", "p99.9", "max", "mean", "calls/sec");

        Latency full = measure(out, "price from yield (full path)", cases, cfg,
                c -> BondPricer.priceFromYield(c.bond(), c.settlement(), c.yield()).dirtyPrice().hashCode());
        checksum += full.sink();
        Latency solve = measure(out, "yield from price (solver)", cases, cfg,
                c -> BondPricer.yieldFromCleanPrice(c.bond(), c.settlement(), c.cleanPrice()).hashCode());
        checksum += solve.sink();
        Latency risk = measure(out, "risk measures", cases, cfg,
                c -> BondPricer.risk(c.bond(), c.settlement(), c.yield()).hashCode());
        checksum += risk.sink();
        Latency prebuilt = measure(out, "price on prebuilt cash-flow model", cases, cfg,
                c -> Double.hashCode(c.model().dirtyPrice(c.yield().doubleValue())));
        checksum += prebuilt.sink();

        double buildShare = 100.0 * (1.0 - (double) prebuilt.p50Nanos() / Math.max(1, full.p50Nanos()));
        out.printf(Locale.ROOT, "%nAt the median, about %.0f%% of a full price call is spent building the schedule and "
                + "cash-flow model; discounting itself is the rest.%n", buildShare);

        checksum += batchSection(out, cases, cfg);
        out.printf(Locale.ROOT, "%nChecksum (keeps the JIT honest, same on every run): %d%n", checksum);
    }

    private static List<Case> workload(int n) {
        Random rnd = new Random(SEED);
        Frequency[] freqs = Frequency.values();
        DayCountConvention[] counts = DayCountConvention.values();
        BusinessDayConvention[] adjustments = BusinessDayConvention.values();
        List<Case> cases = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            LocalDate issue = LocalDate.of(2010, 1, 1).plusDays(rnd.nextInt(5000));
            int life = 400 + rnd.nextInt(9000);
            LocalDate maturity = issue.plusDays(life);
            LocalDate settlement = issue.plusDays(rnd.nextInt(life - 366));
            Bond bond = new Bond(issue, maturity, BigDecimal.valueOf(rnd.nextInt(1501), 4),
                    freqs[rnd.nextInt(freqs.length)], counts[rnd.nextInt(counts.length)],
                    adjustments[rnd.nextInt(adjustments.length)], HolidayCalendar.weekendsOnly());
            BigDecimal yield = BigDecimal.valueOf(50 + rnd.nextInt(1950), 4);
            Quote q = BondPricer.priceFromYield(bond, settlement, yield);
            cases.add(new Case(bond, settlement, yield, q.cleanPrice(), CashFlowModel.build(bond, settlement)));
        }
        return cases;
    }

    private static Latency measure(PrintStream out, String name, List<Case> cases, Config cfg, Op op) {
        int n = cases.size();
        int sink = 0;
        for (int i = 0; i < cfg.warmupCalls(); i++) {
            sink += op.run(cases.get(i % n));
        }
        long[] ns = new long[cfg.measuredCalls()];
        long start = System.nanoTime();
        for (int i = 0; i < ns.length; i++) {
            Case c = cases.get(i % n);
            long t0 = System.nanoTime();
            sink += op.run(c);
            ns[i] = System.nanoTime() - t0;
        }
        long total = System.nanoTime() - start;
        Arrays.sort(ns);
        long sum = 0;
        for (long v : ns) {
            sum += v;
        }
        long p50 = percentile(ns, 50);
        out.printf(Locale.ROOT, "%-34s %8.1f %8.1f %8.1f %8.1f %8.1f %10.2f %12.0f%n", name,
                p50 / 1000.0, percentile(ns, 95) / 1000.0, percentile(ns, 99) / 1000.0,
                percentile(ns, 99.9) / 1000.0, ns[ns.length - 1] / 1000.0,
                sum / (double) ns.length / 1000.0, ns.length / (total / 1e9));
        return new Latency(sink, p50);
    }

    private static int batchSection(PrintStream out, List<Case> cases, Config cfg) {
        int n = cases.size();
        List<PriceRequest> requests = IntStream.range(0, cfg.batchSize()).mapToObj(i -> {
            Case c = cases.get(i % n);
            Bond b = c.bond();
            return new PriceRequest(new BondSpec(b.issue(), b.maturity(), b.couponRate(), b.frequency(),
                    b.dayCount(), b.businessDay(), null), c.settlement(), c.yield());
        }).toList();
        PricingService service = new PricingService();
        BatchPriceRequest batch = new BatchPriceRequest(requests);
        int sink = 0;

        double[] parallel = new double[cfg.batchRounds()];
        double[] sequential = new double[cfg.batchRounds()];
        for (int round = -cfg.batchWarmupRounds(); round < cfg.batchRounds(); round++) {
            long t0 = System.nanoTime();
            sink += service.priceBatch(batch).size();
            double parallelSeconds = (System.nanoTime() - t0) / 1e9;

            long t1 = System.nanoTime();
            for (PriceRequest r : requests) {
                sink += service.price(r).dirtyPrice().hashCode();
            }
            double sequentialSeconds = (System.nanoTime() - t1) / 1e9;

            if (round >= 0) {
                parallel[round] = cfg.batchSize() / parallelSeconds;
                sequential[round] = cfg.batchSize() / sequentialSeconds;
            }
        }
        Arrays.sort(parallel);
        Arrays.sort(sequential);
        double speedup = median(parallel) / median(sequential);
        out.printf(Locale.ROOT, "%nBatch throughput: %d bonds per batch, %d warm-up and %d timed rounds (bonds/sec)%n",
                cfg.batchSize(), cfg.batchWarmupRounds(), cfg.batchRounds());
        out.printf(Locale.ROOT, "%-34s %12s %12s %12s%n", "mode", "min", "median", "max");
        out.printf(Locale.ROOT, "%-34s %12.0f %12.0f %12.0f%n", "sequential loop (baseline)",
                sequential[0], median(sequential), sequential[sequential.length - 1]);
        out.printf(Locale.ROOT, "%-34s %12.0f %12.0f %12.0f%n", "parallel priceBatch",
                parallel[0], median(parallel), parallel[parallel.length - 1]);
        out.printf(Locale.ROOT, "Parallel speedup over sequential (medians): %.2fx on %d CPU threads%n",
                speedup, Runtime.getRuntime().availableProcessors());
        return sink;
    }

    /** Nearest-rank percentile of an ascending-sorted array. */
    static long percentile(long[] sorted, double p) {
        if (sorted.length == 0) {
            throw new IllegalArgumentException("no samples");
        }
        int index = (int) Math.ceil(p / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, index))];
    }

    /** Median of an ascending-sorted array. */
    static double median(double[] sorted) {
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0;
    }
}