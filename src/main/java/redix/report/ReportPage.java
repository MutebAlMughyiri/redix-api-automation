// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.report;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import java.util.function.BinaryOperator;
import java.util.stream.Stream;

/**
 * Draws a run's page from its record, as REDIX_REPORT says: extent, the default, or allure (redix-api #216). The record is the run's
 * allure-results folder, in Allure's open format, which every suite writes; the page goes beside it, in extent/ or allure/. Only the last 10
 * runs are kept. The API suite draws when its run ends; the web suite and the app run this from a checkout beside them, after their runs:
 * {@code mvn -q -f ../redix-api-automation/pom.xml compile exec:java -Dexec.args=<their reports folder>}, which draws each run there that has no
 * page yet.
 */
public final class ReportPage {
    private static final int RUNS_KEPT = 10;
    /** The folder of a run that holds its record. */
    public static final @NotNull String RECORD = "allure-results";

    private ReportPage() {
    }

    /** Draws each run in the reports folder args[0] names that has a record and no page yet. */
    public static void main(final @NotNull String[] args) {
        try (final Stream<Path> runs = Files.list(Path.of(args[0]))) {
            runs.filter(run -> Files.isDirectory(run.resolve(RECORD)) && Stream.of(Page.values()).noneMatch(page -> Files.exists(run.resolve(page.folder))))
                    .sorted().toList().forEach(ReportPage::draw);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Draws run's page, deletes the runs before the last 10, and prints where the page is. */
    public static void draw(final @NotNull Path run) {
        final @NotNull Page drawn = Page.valueOf(System.getenv().getOrDefault("REDIX_REPORT", "extent").toUpperCase(Locale.ROOT));
        final @NotNull Path page = drawn.drawing.apply(run.resolve(RECORD), run.resolve(drawn.folder));
        keepTheLastRuns(run.toAbsolutePath().getParent());
        System.out.println("The report: " + page.toAbsolutePath());
    }

    /** The two pages a run can have, each drawn from the same record. */
    private enum Page {
        EXTENT(
                "extent",
                ExtentPage::draw),

        ALLURE(
                "allure",
                ReportPage::allure);

        /** The folder of the run the page goes in. */
        private final @NotNull String folder;
        /** Draws the page from a run's record into its folder, and answers the page's file. */
        private final @NotNull BinaryOperator<Path> drawing;

        Page(final @NotNull String folder, final @NotNull BinaryOperator<Path> drawing) {
            this.folder = folder;
            this.drawing = drawing;
        }
    }

    /**
     * Allure's classic page, by Allure 3's generator, which runs on Node. Its analytics are off: Allure's other page, awesome, always loads Google's
     * tag, and a report must call nobody. The page reads its data from files beside it, so it opens through {@code npx allure@3.34.1 open <folder>}.
     * What the generator writes is read and shown only when it fails, never handed this JVM's own streams: the API suite draws inside Surefire's
     * forked JVM, whose standard input and output are its channel to Maven (redix-api findings row 570).
     */
    private static @NotNull Path allure(final @NotNull Path results, final @NotNull Path page) {
        final @NotNull String npx = File.separatorChar == '\\' ? "npx.cmd" : "npx";
        final @NotNull ProcessBuilder generator = new ProcessBuilder(npx, "--yes", "allure@3.34.1", "classic", results.toString(), "-o", page.toString());
        generator.environment().put("ALLURE_NO_ANALYTICS", "true");
        try {
            final @NotNull Process drawing = generator.redirectErrorStream(true).start();
            drawing.getOutputStream().close();
            final @NotNull String said = new String(drawing.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (drawing.waitFor() != 0) {
                throw new IllegalStateException("Allure's generator stopped with " + drawing.exitValue() + " for " + results + ":\n" + said);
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
