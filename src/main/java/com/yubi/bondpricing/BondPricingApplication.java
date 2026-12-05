package com.yubi.bondpricing;

import com.yubi.bondpricing.cli.BenchmarkRunner;
import com.yubi.bondpricing.cli.CliRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.nio.file.Path;

/**
 * Entry point supporting CLI demo, benchmark runner, and Spring Boot REST/UI server modes.
 */
@SpringBootApplication
public class BondPricingApplication {

    public static void main(String[] args) {
        if (args.length > 0 && "cli".equalsIgnoreCase(args[0])) {
            CliRunner.run();
            return;
        }
        if (args.length > 0 && "bench".equalsIgnoreCase(args[0])) {
            BenchmarkRunner.runFullAndWriteReport(Path.of("bench/results.md"));
            return;
        }
        SpringApplication.run(BondPricingApplication.class, args);
    }
}
