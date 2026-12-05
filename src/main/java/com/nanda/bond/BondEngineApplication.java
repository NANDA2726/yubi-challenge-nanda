package com.nanda.bond;

import com.nanda.bond.benchmark.Benchmark;
import com.nanda.bond.sample.SampleRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.InputStream;
import java.util.Arrays;

@SpringBootApplication
public class BondEngineApplication {

    public static void main(String[] args) throws Exception {
        if (Arrays.asList(args).contains("--sample")) {
            try (InputStream in = BondEngineApplication.class.getResourceAsStream(SampleRunner.RESOURCE)) {
                if (in == null) {
                    System.err.println("Sample data not found on the classpath: " + SampleRunner.RESOURCE);
                    System.exit(2);
                }
                System.exit(SampleRunner.run(in, System.out));
            }
        }
        if (Arrays.asList(args).contains("--benchmark")) {
            Benchmark.run(System.out);
            System.exit(0);
        }
        SpringApplication.run(BondEngineApplication.class, args);
    }
}