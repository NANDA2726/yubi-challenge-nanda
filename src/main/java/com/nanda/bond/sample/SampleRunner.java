package com.nanda.bond.sample;

import com.nanda.bond.api.ApiModels.*;
import com.nanda.bond.api.PricingService;
import com.nanda.bond.daycount.DayCountConvention;
import com.nanda.bond.pricing.Quote;
import com.nanda.bond.pricing.Risk;
import com.nanda.bond.schedule.BusinessDayConvention;
import com.nanda.bond.schedule.Frequency;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * End-to-end run on a CSV of bonds: prices each one through the same PricingService the REST API uses,
 * recovers the yield from the price, computes risk, then audits the results against core invariants.
 * Output is fully deterministic (no timings, no randomness), so two runs print identical text.
 * Returns 0 only if every row priced and every invariant held.
 */
public final class SampleRunner {

    public static final String RESOURCE = "/sample/sample_bonds.csv";
    private static final int COLUMNS = 9;
    private static final double ROUND_TRIP_TOLERANCE = 1e-8;
    private static final BigDecimal YIELD_BUMP = new BigDecimal("0.001");

    private SampleRunner() {
    }

    private record Row(String id, PriceRequest request) {
    }

    public static int run(InputStream csv, PrintStream out) throws IOException {
        PricingService service = new PricingService();
        List<Row> rows = new ArrayList<>();
        int problems = 0;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(csv, StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("id,")) {
                    continue;
                }
                try {
                    rows.add(parse(trimmed));
                } catch (RuntimeException e) {
                    out.printf(Locale.ROOT, "ERROR line %d: %s%n", lineNo, e.getMessage());
                    problems++;
                }
            }
        }
        if (rows.isEmpty()) {
            out.println("ERROR: no data rows found");
            out.println("SELF-CHECK: FAIL");
            return 1;
        }

        out.println("Bond pricing engine: sample evaluation run");
        out.printf(Locale.ROOT, "%-15s %14s %13s %14s %10s %9s %9s %10s%n",
                "id", "clean", "accrued", "dirty", "yieldErr", "macDur", "modDur", "convexity");

        List<PriceRequest> requests = new ArrayList<>();
        List<Quote> quotes = new ArrayList<>();
        double maxError = 0;
        int priced = 0;

        for (Row row : rows) {
            try {
                PriceRequest r = row.request();
                Quote q = service.price(r);
                BigDecimal recovered = service.yieldFromPrice(new YieldRequest(r.bond(), r.settlement(), q.cleanPrice()));
                double err = recovered.subtract(r.yield()).abs().doubleValue();
                Risk risk = service.risk(new RiskRequest(r.bond(), r.settlement(), r.yield()));

                if (q.dirtyPrice().compareTo(q.cleanPrice().add(q.accruedInterest())) != 0) {
                    out.println("VIOLATION " + row.id() + ": dirty != clean + accrued");
                    problems++;
                }
                Quote bumped = service.price(new PriceRequest(r.bond(), r.settlement(), r.yield().add(YIELD_BUMP)));
                if (bumped.dirtyPrice().compareTo(q.dirtyPrice()) >= 0) {
                    out.println("VIOLATION " + row.id() + ": price did not fall when yield rose");
                    problems++;
                }
                if (err > ROUND_TRIP_TOLERANCE) {
                    out.println("VIOLATION " + row.id() + ": yield round trip error " + err);
                    problems++;
                }

                maxError = Math.max(maxError, err);
                priced++;
                requests.add(r);
                quotes.add(q);
                out.printf(Locale.ROOT, "%-15s %14s %13s %14s %10.2e %9s %9s %10s%n", row.id(),
                        q.cleanPrice().toPlainString(), q.accruedInterest().toPlainString(), q.dirtyPrice().toPlainString(),
                        err, risk.macaulayDuration().toPlainString(), risk.modifiedDuration().toPlainString(),
                        risk.convexity().toPlainString());
            } catch (RuntimeException e) {
                out.printf(Locale.ROOT, "ERROR %s: %s%n", row.id(), e.getMessage());
                problems++;
            }
        }

        if (!requests.isEmpty()) {
            List<BatchItem> batch = service.priceBatch(new BatchPriceRequest(requests));
            boolean same = batch.size() == quotes.size();
            for (int i = 0; same && i < quotes.size(); i++) {
                same = batch.get(i).ok() && quotes.get(i).equals(batch.get(i).quote());
            }
            if (!same) {
                out.println("VIOLATION: parallel batch results differ from sequential results");
                problems++;
            }
        }

        out.println();
        out.printf(Locale.ROOT, "Rows priced: %d of %d%n", priced, rows.size());
        out.printf(Locale.ROOT, "Max yield round-trip error: %.2e (tolerance %.0e)%n", maxError, ROUND_TRIP_TOLERANCE);
        out.println("Checked: dirty = clean + accrued; price falls as yield rises; parallel batch = sequential");
        boolean pass = problems == 0;
        out.println(pass ? "SELF-CHECK: PASS" : "SELF-CHECK: FAIL");
        return pass ? 0 : 1;
    }

    private static Row parse(String line) {
        String[] c = line.split(",", -1);
        if (c.length != COLUMNS) {
            throw new IllegalArgumentException("expected " + COLUMNS + " columns but found " + c.length);
        }
        String id = c[0].trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("id must not be empty");
        }
        try {
            BusinessDayConvention businessDay = c[6].isBlank() ? null : BusinessDayConvention.valueOf(c[6].trim());
            BondSpec spec = new BondSpec(LocalDate.parse(c[1].trim()), LocalDate.parse(c[2].trim()),
                    new BigDecimal(c[3].trim()), Frequency.valueOf(c[4].trim()),
                    DayCountConvention.valueOf(c[5].trim()), businessDay, null);
            return new Row(id, new PriceRequest(spec, LocalDate.parse(c[7].trim()), new BigDecimal(c[8].trim())));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("(" + id + ") " + e.getMessage(), e);
        }
    }
}