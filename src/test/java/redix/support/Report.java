// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.qameta.allure.AllureExternalKey;
import io.qameta.allure.AllureLifecycle;
import io.qameta.allure.AttachmentOptions;
import io.qameta.allure.FileSystemResultsWriter;
import io.qameta.allure.model.Label;
import io.qameta.allure.model.Status;
import io.qameta.allure.model.StatusDetails;
import io.qameta.allure.model.StepResult;
import io.qameta.allure.model.TestResult;
import io.qameta.allure.util.ResultsUtils;
import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.annotations.Test;
import redix.report.ReportPage;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * What each case did, kept in Allure's open results format in the run's folder, reports/<its start> (redix-api #216): the case, named as its test
 * case is and carrying its test case UUID (testName), its groups, each request as a step with the JSON it sent and was answered, and how it ended.
 * When the run ends, ReportPage draws Extent's or Allure's page from it, as REDIX_REPORT says. Before the first case it waits for the API to answer
 * /health, so a run never starts against nothing.
 */
public final class Report implements ISuiteListener, ITestListener {
    private static final @NotNull Path RUN = Path.of("reports", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")));
    private static final @NotNull AllureLifecycle RECORD = new AllureLifecycle(new FileSystemResultsWriter(RUN.resolve(ReportPage.RECORD)));

    @Override
    public void onStart(final @NotNull ISuite suite) {
        waitForTheApi();
    }

    @Override
    public void onFinish(final @NotNull ISuite suite) {
        ReportPage.draw(RUN);
    }

    @Override
    public void onTestStart(final @NotNull ITestResult result) {
        final @NotNull AllureExternalKey key = AllureExternalKey.random(Report.class);
        final @NotNull Test test = result.getMethod().getConstructorOrMethod().getMethod().getAnnotation(Test.class);
        RECORD.scheduleTest(key, new TestResult().setName(nameOf(result)).setTestCaseId(test.testName()).setFullName(result.getMethod().getQualifiedName())
                .setLabels(labelsOf(result)));
        RECORD.startTest(key);
    }

    @Override
    public void onTestSuccess(final @NotNull ITestResult result) {
        end(result, Status.PASSED);
    }

    @Override
    public void onTestFailure(final @NotNull ITestResult result) {
        end(result, ResultsUtils.getStatus(result.getThrowable()).orElse(Status.BROKEN));
    }

    @Override
    public void onTestSkipped(final @NotNull ITestResult result) {
        if (RECORD.getCurrentRootKey().isEmpty()) {
            onTestStart(result);
        }
        end(result, Status.SKIPPED);
    }

    private static @NotNull String nameOf(final @NotNull ITestResult result) {
        final String description = result.getMethod().getDescription();
        return description == null || description.isBlank() ? result.getMethod().getMethodName() : description;
    }

    /** The class as the case's suite, and each of its groups as a tag: its use case, and a channel where it has one. */
    private static @NotNull List<Label> labelsOf(final @NotNull ITestResult result) {
        return new ArrayList<>(Stream.concat(Stream.of(ResultsUtils.createSuiteLabel(result.getTestClass().getRealClass().getSimpleName())),
                Arrays.stream(result.getMethod().getGroups()).map(ResultsUtils::createTagLabel)).toList());
    }

    private static void end(final @NotNull ITestResult result, final @NotNull Status status) {
        final @NotNull AllureExternalKey key = RECORD.getCurrentRootKey().orElseThrow();
        RECORD.updateTest(key, test -> test.setStatus(status).setStatusDetails(ResultsUtils.getStatusDetails(result.getThrowable()).orElseGet(StatusDetails::new)));
        RECORD.stopTest(key);
        RECORD.writeTest(key);
    }

    private static void waitForTheApi() {
        final @NotNull Instant until = Instant.now().plus(Duration.ofSeconds(60));
        final @NotNull HttpRequest health = HttpRequest.newBuilder(URI.create(Api.URL + "/health")).timeout(Duration.ofSeconds(2)).build();
        try (final HttpClient client = HttpClient.newHttpClient()) {
            while (Instant.now().isBefore(until)) {
                try {
                    if (client.send(health, HttpResponse.BodyHandlers.ofString()).statusCode() == 200) {
                        return;
                    }
                } catch (final java.io.IOException notYet) {
                    // The API is still starting.
                }
                Thread.sleep(1000);
            }
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        throw new IllegalStateException("The API at " + Api.URL + " did not answer /health within 60 seconds");
    }

    /**
     * Records each request as a step of the running case, named by its method, path and status, with the JSON it sent and was answered beside it.
     * A route whose bodies hold a code or a token keeps only its line, as the report is shared (redix-api #216 C8). An answer that is not JSON - a
     * workbook, a PDF - is named by its type and size, so the report stays small enough to open (findings row 530).
     */
    static final class Exchange implements Filter {
        /** The routes whose bodies hold a code or a token: every one under /auth/, and the emailed code confirming a new address (UC-010). */
        private static final @NotNull List<String> SECRET = List.of("/auth/", "/me/email/confirm");

        @Override
        public @NotNull Response filter(final @NotNull FilterableRequestSpecification request, final @NotNull FilterableResponseSpecification response, final @NotNull FilterContext context) {
            final @NotNull Response answer = context.next(request, response);
            if (RECORD.getCurrentRootKey().isEmpty()) {
                return answer;
            }
            final boolean json = answer.getContentType().contains("json");
            final int size = answer.asByteArray().length;
            final @NotNull String line = request.getMethod() + " " + request.getURI() + " → " + answer.getStatusCode();
            RECORD.startStep(new StepResult().setName(json || size == 0 ? line : line + ", " + answer.getContentType() + ", " + size + " bytes").setStatus(Status.PASSED));
            if (SECRET.stream().noneMatch(request.getURI()::contains)) {
                final Object body = request.getBody();
                if (body != null) {
                    keep("sent", String.valueOf(body));
                }
                if (json) {
                    keep("answered", answer.asPrettyString());
                }
            }
            RECORD.stopStep();
            return answer;
        }

        private static void keep(final @NotNull String name, final @NotNull String json) {
            RECORD.addAttachment(name, "application/json", new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), AttachmentOptions.withFileExtension(".json"));
        }
    }
}
