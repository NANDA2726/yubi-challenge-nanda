package com.nanda.bond.benchmark;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkTest {

    private static final Benchmark.Config TINY = new Benchmark.Config(20, 50, 200, 100, 1, 2);

    private static String runTiny() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Benchmark.run(new PrintStream(bytes, true, StandardCharsets.UTF_8), TINY);
        return bytes.toString(StandardCharsets.UTF_8);
    }

    private static String checksumLine(String text) {
        return text.lines().filter(l -> l.startsWith("Checksum")).findFirst().orElseThrow();
    }

    @Test
    void percentileUsesNearestRank() {
        long[] sorted = new long[100];
        for (int i = 0; i < 100; i++) {
            sorted[i] = i + 1;
        }
        assertEquals(50L, Benchmark.percentile(sorted, 50));
        assertEquals(95L, Benchmark.percentile(sorted, 95));
        assertEquals(99L, Benchmark.percentile(sorted, 99));
        assertEquals(100L, Benchmark.percentile(sorted, 100));
        assertEquals(1L, Benchmark.percentile(sorted, 0));
    }

    @Test
    void percentilesNeverDecreaseAsPGrows() {
        long[] sorted = {3, 3, 4, 8, 15, 15, 16, 23, 42, 99};
        long previous = Long.MIN_VALUE;
        for (double p = 0; p <= 100; p += 0.5) {
            long value = Benchmark.percentile(sorted, p);
            assertTrue(value >= previous, "p" + p);
            previous = value;
        }
    }

    @Test
    void percentileOfNoSamplesIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Benchmark.percentile(new long[0], 50));
    }

    @Test
    void medianHandlesOddAndEvenCounts() {
        assertEquals(2.0, Benchmark.median(new double[]{1, 2, 3}));
        assertEquals(2.5, Benchmark.median(new double[]{1, 2, 3, 4}));
        assertEquals(7.0, Benchmark.median(new double[]{7}));
    }

    @Test
    void aSmallRunReportsEverySection() {
        String text = runTiny();
        for (String expected : List.of("price from yield (full path)", "yield from price (solver)", "risk measures",
                "price on prebuilt cash-flow model", "Batch throughput", "sequential loop (baseline)",
                "parallel priceBatch", "Parallel speedup", "Checksum", "Environment:", "Workload:")) {
            assertTrue(text.contains(expected), "missing '" + expected + "' in:\n" + text);
        }
    }

    @Test
    void checksumIsIdenticalAcrossRuns() {
        assertEquals(checksumLine(runTiny()), checksumLine(runTiny()));
    }
}