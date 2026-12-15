// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.report;

import com.aventstack.extentreports.ExtentReports;
import com.aventstack.extentreports.ExtentTest;
import com.aventstack.extentreports.MediaEntityBuilder;
import com.aventstack.extentreports.Status;
import com.aventstack.extentreports.markuputils.CodeLanguage;
import com.aventstack.extentreports.markuputils.MarkupHelper;
import com.aventstack.extentreports.reporter.ExtentSparkReporter;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.qameta.allure.model.Attachment;
import io.qameta.allure.model.Label;
import io.qameta.allure.model.StatusDetails;
import io.qameta.allure.model.StepResult;
import io.qameta.allure.model.TestResult;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Extent's page of a run, drawn from its record (redix-api #216): a test per case, named as the case is, its groups as categories; a node per
 * step, holding the JSON it sent and was answered; the pictures linked, never written into the page, so it stays light (findings row 530); then
 * how the case ended, with the failure's message and trace.
 */
final class ExtentPage {
    /** Allure writes its statuses and stages in lower case, as "passed". */
    private static final @NotNull ObjectMapper JSON = JsonMapper.builder().enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    private static final @NotNull Map<io.qameta.allure.model.Status, Status> ENDS = Map.of(
            io.qameta.allure.model.Status.PASSED, Status.PASS,
            io.qameta.allure.model.Status.FAILED, Status.FAIL,
            io.qameta.allure.model.Status.BROKEN, Status.FAIL,
            io.qameta.allure.model.Status.SKIPPED, Status.SKIP);

    private ExtentPage() {
    }

    static @NotNull Path draw(final @NotNull Path results, final @NotNull Path folder) {
        final @NotNull Path page = folder.resolve("index.html");
        final @NotNull ExtentReports report = new ExtentReports();
        report.attachReporter(new ExtentSparkReporter(page.toFile()));
        casesIn(results).forEach(result -> add(report, result, results));
        report.flush();
        return page;
    }

    private static @NotNull List<TestResult> casesIn(final @NotNull Path results) {
        try (final Stream<Path> files = Files.list(results)) {
            return files.filter(file -> file.getFileName().toString().endsWith("-result.json")).map(ExtentPage::read)
                    .sorted(Comparator.comparing(TestResult::getStart)).toList();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static @NotNull TestResult read(final @NotNull Path file) {
        try {
            return JSON.readValue(file.toFile(), TestResult.class);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void add(final @NotNull ExtentReports report, final @NotNull TestResult result, final @NotNull Path results) {
        final @NotNull ExtentTest test = report.createTest(result.getName(), Objects.requireNonNullElse(result.getTestCaseId(), "")).assignCategory(tagsOf(result));
        test.getModel().setStartTime(new Date(result.getStart()));
        for (final StepResult step : result.getSteps()) {
            final @NotNull ExtentTest node = test.createNode(step.getName());
            step.getParameters().forEach(parameter -> node.info(MarkupHelper.createCodeBlock(parameter.getValue(), CodeLanguage.JSON)));
            step.getAttachments().forEach(attachment -> show(node, attachment, results));
        }
        result.getAttachments().forEach(attachment -> show(test, attachment, results));
        final @NotNull String why = whyOf(result);
        if (why.isEmpty()) {
            test.log(ENDS.get(result.getStatus()), result.getStatus().value());
        } else {
            test.log(ENDS.get(result.getStatus()), MarkupHelper.createCodeBlock(why));
        }
        test.getModel().setEndTime(new Date(result.getStop()));
    }

    private static @NotNull String[] tagsOf(final @NotNull TestResult result) {
        return result.getLabels().stream().filter(label -> "tag".equals(label.getName())).map(Label::getValue).toArray(String[]::new);
    }

    /** A picture, linked from the page by its path; anything else is JSON a request sent or was answered. */
    private static void show(final @NotNull ExtentTest test, final @NotNull Attachment attachment, final @NotNull Path results) {
        if (attachment.getType().startsWith("image/")) {
            test.info(attachment.getName(), MediaEntityBuilder.createScreenCaptureFromPath("../" + results.getFileName() + "/" + attachment.getSource()).build());
            return;
        }
        try {
            test.info(MarkupHelper.createCodeBlock(Files.readString(results.resolve(attachment.getSource())), CodeLanguage.JSON));
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The failure's or the skip's message and trace; empty for a case that passed. */
    private static @NotNull String whyOf(final @NotNull TestResult result) {
        final @NotNull StatusDetails details = Objects.requireNonNullElseGet(result.getStatusDetails(), StatusDetails::new);
        return Stream.of(details.getMessage(), details.getTrace()).filter(Objects::nonNull).collect(Collectors.joining("\n\n"));
    }
}
