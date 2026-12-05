package com.nanda.bond.sample;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class SampleRunnerTest {

    private record Result(int code, String text) {
    }

    private static final String HEADER = "id,issue,maturity,couponRate,frequency,dayCount,businessDay,settlement,yield\n";
    private static final String GOOD_ROW = "GOOD,2024-01-15,2029-01-15,0.06,SEMI_ANNUAL,THIRTY_360_BOND_BASIS,,2024-01-15,0.05\n";

    private static Result run(InputStream in) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = SampleRunner.run(in, new PrintStream(bytes, true, StandardCharsets.UTF_8));
        return new Result(code, bytes.toString(StandardCharsets.UTF_8));
    }

    private static Result runCsv(String csv) throws Exception {
        return run(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    }

    private static Result runBundledSample() throws Exception {
        try (InputStream in = SampleRunner.class.getResourceAsStream(SampleRunner.RESOURCE)) {
            assertNotNull(in, "bundled sample data must be on the classpath");
            return run(in);
        }
    }

    @Test
    void bundledSamplePassesItsSelfCheckAndExitsZero() throws Exception {
        Result r = runBundledSample();
        assertEquals(0, r.code(), r.text());
        assertTrue(r.text().contains("SELF-CHECK: PASS"), r.text());
        assertTrue(r.text().contains("Rows priced: 12 of 12"), r.text());
    }

    @Test
    void knownReferencePriceAppearsInTheReport() throws Exception {
        String text = runBundledSample().text();
        assertTrue(text.contains("GOV-5Y-SA"), text);
        assertTrue(text.contains("104.37603197"), text);
    }

    @Test
    void outputIsIdenticalOnEveryRun() throws Exception {
        assertEquals(runBundledSample().text(), runBundledSample().text());
    }

    @Test
    void badRowIsReportedWithItsLineNumberAndFailsTheRun() throws Exception {
        String bad = "BAD,2024-01-15,2029-01-15,0.06,WEEKLY,ACT_365F,,2024-01-15,0.05\n";
        Result r = runCsv(HEADER + GOOD_ROW + bad);
        assertEquals(1, r.code(), r.text());
        assertTrue(r.text().contains("ERROR line 3"), r.text());
        assertTrue(r.text().contains("(BAD)"), r.text());
        assertTrue(r.text().contains("GOOD"), "the good row must still be priced: " + r.text());
        assertTrue(r.text().contains("SELF-CHECK: FAIL"), r.text());
    }

    @Test
    void wrongColumnCountIsReported() throws Exception {
        Result r = runCsv(HEADER + GOOD_ROW + "SHORT,2024-01-15,2029-01-15\n");
        assertEquals(1, r.code(), r.text());
        assertTrue(r.text().contains("expected 9 columns"), r.text());
    }

    @Test
    void pricingFailureIsReportedPerRowAndOtherRowsStillPrice() throws Exception {
        // settlement after maturity parses fine but cannot be priced
        String late = "LATE,2024-01-15,2029-01-15,0.06,SEMI_ANNUAL,THIRTY_360_BOND_BASIS,,2030-01-01,0.05\n";
        Result r = runCsv(HEADER + late + GOOD_ROW);
        assertEquals(1, r.code(), r.text());
        assertTrue(r.text().contains("ERROR LATE"), r.text());
        assertTrue(r.text().contains("104.37603197"), r.text());
    }

    @Test
    void emptyInputFails() throws Exception {
        Result r = runCsv(HEADER);
        assertEquals(1, r.code(), r.text());
        assertTrue(r.text().contains("no data rows"), r.text());
    }
}