// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.report;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Draws a run's page from its record, as REDIX_REPORT says: extent, the default, or allure (redix-api #216). The record is the run's
 * allure-results folder, in Allure's open format, which every suite writes; the page goes beside it, in extent/ or allure/. Only the last 10
 * runs are kept. The API suite draws when its run ends; the web suite and the app run this from a checkout beside them:
 * {@code mvn -q -f ../redix-api-automation/pom.xml compile exec:java -Dexec.args=<the run's folder>}.
 */
public final class ReportPage {
    private static final int RUNS_KEPT = 10;

    private ReportPage() {
    }

    public static void main(final @NotNull String[] args) {
        draw(Path.of(args[0]));
    }

    /** Draws run's page, deletes the runs before the last 10, and prints where the page is. */
    public static void draw(final @NotNull Path run) {
        final @NotNull Path page = Page.valueOf(System.getenv().getOrDefault("REDIX_REPORT", "extent").toUpperCase(Locale.ROOT)).drawing.apply(run);
        keepTheLastRuns(run.toAbsolutePath().getParent());
        System.out.println("The report: " + page.toAbsolutePath());
    }

    /** The two pages a run can have, each drawn from the same record. */
    private enum Page {
        EXTENT(ExtentPage::draw),

        ALLURE(ReportPage::allure);

        private final @NotNull UnaryOperator<Path> drawing;

        Page(final @NotNull UnaryOperator<Path> drawing) {
            this.drawing = drawing;
        }
    }

    /**
     * Allure's classic page, by Allure 3's generator, which runs on Node. Its analytics are off: Allure's other page, awesome, always loads Google's
     * tag, and a report must call nobody. The page reads its data from files beside it, so it opens through {@code npx allure@3.34.1 open <folder>}.
     */
    private static @NotNull Path allure(final @NotNull Path run) {
        final @NotNull Path page = run.resolve("allure");
        final @NotNull String npx = File.separatorChar == '\\' ? "npx.cmd" : "npx";
        final @NotNull ProcessBuilder generator = new ProcessBuilder(npx, "--yes", "allure@3.34.1", "classic", run.resolve("allure-results").toString(), "-o", page.toString());
        generator.environment().put("ALLURE_NO_ANALYTICS", "true");
        try {
            final int exit = generator.inheritIO().start().waitFor();
            if (exit != 0) {
                throw new IllegalStateException("Allure's generator stopped with " + exit + " for " + run);
            }
        } catch (final IOException e) {
            throw new UncheckedIOException("Allure's generator did not start; is Node installed?", e);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Drawing Allure's page was interrupted", e);
        }
        return page.resolve("index.html");
    }

    private static void keepTheLastRuns(final @NotNull Path reports) {
        try (final Stream<Path> runs = Files.list(reports)) {
            runs.filter(Files::isDirectory).sorted(Comparator.reverseOrder()).skip(RUNS_KEPT).forEach(ReportPage::delete);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void delete(final @NotNull Path run) {
        try (final Stream<Path> files = Files.walk(run)) {
            for (final Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
