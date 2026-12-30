// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.common.mapper.TypeRef;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.SpecificationQuerier;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.OldDatabase;
import redix.support.Projects;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;

public class SetUpTheEnvironmentAndBaseCodeTest {
    /** The built server the start cases run: REDIX_SERVER_PROGRAM, as ci/dev-server.sh and the PC's api-tests.ps1 name the one they started. */
    private static final @NotNull String SERVER = System.getenv().getOrDefault("REDIX_SERVER_PROGRAM", "");

    /** Where the Dev server under test keeps Go's profiler, REDIX_Dev_Profiling__Address, as the PC's dev-api.ps1 and CI's dev-server.sh start it (the owner, 27 Dec 2026). */
    private static final @NotNull String PROFILER = System.getenv().getOrDefault("REDIX_PROFILER_URL", "http://127.0.0.1:6061");

    /** Where the Dev server under test keeps its metrics page, REDIX_Dev_Metrics__Address, as CI's dev-server.sh starts it on dev's port of the server (redix-api #151, the owner, 28 Dec 2026). */
    private static final @NotNull String METRICS = System.getenv().getOrDefault("REDIX_METRICS_URL", "http://127.0.0.1:9472");

    /** How a server a start case ran ended: its exit code, -1 when it still ran after a minute, and what it wrote. */
    private record Ended(int code, @NotNull String said) {
    }

    /**
     * Starts the built server as Dev on an empty database of its own, its only REDIX_ settings a valid signing key and variables, after settings
     * import kept stored, a settings file's lines; and checks it stops at once, exit code 1, naming named. A wrong setting stops it before it
     * listens, so the Dev server the other cases use is never in its way (redix-api findings row 571).
     */
    private static void stopsNaming(final @NotNull Map<String, String> variables, final @NotNull String stored, final @NotNull String named) throws IOException, InterruptedException {
        assertFalse(SERVER.isEmpty(), "Set REDIX_SERVER_PROGRAM: the built server the start cases run");
        final @NotNull Path folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "server-starts")), "start");
        final @NotNull Map<String, String> settings = new HashMap<>(Map.of("REDIX_Environment", "Dev", "REDIX_Database__Path", folder.resolve("redix.db").toString(),
                "REDIX_Jwt__SigningKey", Base64.getEncoder().encodeToString(new byte[32])));
        settings.putAll(variables);
        if (!stored.isEmpty()) {
            final @NotNull Ended imported = ran(folder, settings, stored, "settings", "import");
            assertEquals(imported.code(), 0, imported.said());
        }
        final @NotNull Ended started = ran(folder, settings, "");
        assertEquals(started.code(), 1, started.said());
        assertTrue(started.said().contains(named), started.said());
    }

    /** What a start case asks of server, one that answers its health. */
    private interface Asked<A> {
        @NotNull A of(@NotNull Process server) throws IOException, InterruptedException;
    }

    /**
     * What asked answers once the built server, started as Dev on an empty database of its own after settings import kept stored, answers its
     * health on 127.0.0.1:5171; the server is stopped after (redix-api #232 R52).
     */
    private static <A> @NotNull A afterStoring(final @NotNull String stored, final @NotNull Asked<A> asked) throws IOException, InterruptedException {
        assertFalse(SERVER.isEmpty(), "Set REDIX_SERVER_PROGRAM: the built server the start cases run");
        final @NotNull Path folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "server-starts")), "stored");
        final @NotNull Map<String, String> settings = Map.of("REDIX_Environment", "Dev", "REDIX_Database__Path", folder.resolve("redix.db").toString(),
                "REDIX_Jwt__SigningKey", Base64.getEncoder().encodeToString(new byte[32]), "LOCALAPPDATA", folder.toString(), "XDG_DATA_HOME", folder.toString());
        final @NotNull Ended imported = ran(folder, settings, stored + "\nREDIX_Urls=http://127.0.0.1:5171\nREDIX_Web__Urls=\n", "settings", "import");
        assertEquals(imported.code(), 0, imported.said());
        final @NotNull Path said = folder.resolve("said.txt");
        final @NotNull ProcessBuilder builder = new ProcessBuilder(SERVER).redirectErrorStream(true).redirectOutput(said.toFile());
        builder.environment().keySet().removeIf(name -> name.startsWith("REDIX_"));
        builder.environment().putAll(settings);
        final @NotNull Process server = builder.start();
        try {
            assertTrue(answersWithin(server, "http://127.0.0.1:5171/health", 60), "The server answers its health: " + Files.readString(said));
            return asked.of(server);
        } finally {
            server.destroyForcibly().waitFor();
        }
    }

    /** Whether address, one of server's, answers 200 within seconds; false at once when server ended. */
    private static boolean answersWithin(final @NotNull Process server, final @NotNull String address, final int seconds) throws InterruptedException {
        final long started = System.nanoTime();
        while (!answers(address)) {
            if (!server.isAlive() || System.nanoTime() - started > TimeUnit.SECONDS.toNanos(seconds)) {
                return false;
            }
            Thread.sleep(200);
        }
        return true;
    }

    /** Whether the profiler answers on 127.0.0.1:6071 once a server started after settings import kept stored (redix-api #232 R52). */
    private static boolean profilerAnswersAfterStoring(final @NotNull String stored) throws IOException, InterruptedException {
        return afterStoring(stored, server -> answersWithin(server, "http://127.0.0.1:6071/debug/pprof/heap?debug=1", 5));
    }

    /** The metrics page on 127.0.0.1:9482 of a server started after settings import kept stored and that address (redix-api #232, step 6). */
    private static @NotNull String metricsPageAfterStoring(final @NotNull String stored) throws IOException, InterruptedException {
        return afterStoring("REDIX_Metrics__Address=127.0.0.1:9482\n" + stored, server -> {
            assertTrue(answersWithin(server, "http://127.0.0.1:9482/metrics", 5), "The metrics page answers");
            return given().get("http://127.0.0.1:9482/metrics").then().statusCode(200).extract().asString();
        });
    }

    /** Whether address answers 200; false while nothing listens there, which is the answer a closed port gives. */
    private static boolean answers(final @NotNull String address) throws InterruptedException {
        try (final @NotNull HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create(address)).build(), HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (final IOException closed) {
            return false;
        }
    }

    /** The admin's GET of path, saying it takes encoding: gzip, or identity for none; the body as it arrived, never unzipped. */
    private static @NotNull HttpResponse<byte[]> fetched(final @NotNull String path, final @NotNull String encoding) throws IOException, InterruptedException {
        try (final @NotNull HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create(Api.URL + path)).header("Authorization", SpecificationQuerier.query(Api.asAdmin()).getHeaders().getValue("Authorization")).header("Accept-Encoding", encoding).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
        }
    }

    /** The admin's POST of body to path as JSON, coded as coding says in Content-Encoding: the answer's status and body. */
    private static @NotNull HttpResponse<String> sentCoded(final @NotNull String path, final byte @NotNull [] body, final @NotNull String coding) throws IOException, InterruptedException {
        try (final @NotNull HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create(Api.URL + path)).header("Authorization", SpecificationQuerier.query(Api.asAdmin()).getHeaders().getValue("Authorization"))
                    .header("Content-Type", "application/json").header("Content-Encoding", coding).POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    /** text's bytes gzipped, as a client sends a body it compresses. */
    static byte @NotNull [] gzipped(final byte @NotNull [] text) throws IOException {
        final @NotNull ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (final @NotNull GZIPOutputStream writer = new GZIPOutputStream(zipped)) {
            writer.write(text);
        }
        return zipped.toByteArray();
    }

    /** The value of the metrics page's line that names figure, failing when the page holds none. */
    private static double figureOf(final @NotNull String page, final @NotNull String figure) {
        final @NotNull Matcher line = Pattern.compile("(?m)^" + Pattern.quote(figure) + " (\\S+)$").matcher(page);
        assertTrue(line.find(), "The metrics page holds " + figure + ":\n" + page);
        return Double.parseDouble(line.group(1));
    }

    /** Runs the built server with arguments, settings as its only REDIX_ variables and input on its standard input, its output kept in folder, a run's own under target/. */
    private static @NotNull Ended ran(final @NotNull Path folder, final @NotNull Map<String, String> settings, final @NotNull String input, final @NotNull String... arguments) throws IOException, InterruptedException {
        final @NotNull List<String> command = new ArrayList<>(List.of(SERVER));
        command.addAll(List.of(arguments));
        final @NotNull Path said = folder.resolve("said.txt");
        final @NotNull ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(said.toFile());
        builder.environment().keySet().removeIf(name -> name.startsWith("REDIX_"));
        builder.environment().putAll(settings);
        final @NotNull Process server = builder.start();
        try (final @NotNull OutputStream standardInput = server.getOutputStream()) {
            standardInput.write(input.getBytes(StandardCharsets.UTF_8));
        }
        final boolean ended = server.waitFor(1, TimeUnit.MINUTES);
        if (!ended) {
            server.destroyForcibly().waitFor();
        }
        return new Ended(ended ? server.exitValue() : -1, Files.readString(said));
    }


    @Test(description = "Health answers against migrated database", testName = "c20d7979-8304-46a1-a527-0f6f98879f81", priority = 1, groups = "UC-001")
    public void healthAnswersAgainstMigratedDatabase() {
        given(Api.anonymous()).get("/health").then().statusCode(200).body(equalTo("Healthy"));
    }

    @Test(description = "Bundle holds every word of the language", testName = "3861c06f-5c4c-435d-a7e1-876cafc0267a", priority = 2, groups = "UC-001")
    public void bundleHoldsEveryWordOfTheLanguage() {
        final @NotNull Map<String, String> arabic = bundle("ar");
        final @NotNull Map<String, String> english = bundle("en");
        assertEquals(arabic.keySet(), english.keySet(), "Both languages hold the same words");
        assertTrue(arabic.values().stream().noneMatch(String::isBlank), "No Arabic word is blank");
        assertTrue(english.values().stream().noneMatch(String::isBlank), "No English word is blank");
        assertEquals(arabic.get("permissions.group.reports"), "التقارير");
        assertEquals(english.get("permissions.group.reports"), "Reports");
    }

    @Test(description = "Unknown language is not found", testName = "ce439b6c-dc2c-47e0-b71b-586ca8493608", priority = 3, groups = "UC-001")
    public void unknownLanguageIsNotFound() {
        given(Api.anonymous()).get("/translations/fr").then().statusCode(404).contentType("application/problem+json");
    }

    @Test(description = "Unchanged bundle answers not modified", testName = "977af17b-832e-477d-a8fe-ae1de08c613a", priority = 4, groups = "UC-001")
    public void unchangedBundleAnswersNotModified() {
        final @NotNull String etag = given(Api.anonymous()).get("/translations/en").then().statusCode(200).extract().header("ETag");
        given(Api.anonymous()).header("If-None-Match", etag).get("/translations/en").then().statusCode(304).body(emptyString());
        given(Api.anonymous()).header("If-None-Match", "\"OTHER\"").get("/translations/en").then().statusCode(200);
    }

    @Test(description = "Swagger is served outside production only", testName = "3fbddb79-8d93-41f7-a53b-3b970104e668", priority = 5, groups = "UC-001")
    public void swaggerIsServedOutsideProductionOnly() {
        given(Api.anonymous()).get("/swagger").then().statusCode(200).contentType(ContentType.HTML).body(containsString("/openapi/v1.json"));
        given(Api.anonymous()).get("/openapi/v1.json").then().statusCode(200).contentType(ContentType.JSON).body("openapi", equalTo("3.1.0"))
                .body("paths.'/health'.get.summary", startsWith("Answers Healthy"));
    }

    private static @NotNull Map<String, String> bundle(final @NotNull String language) {
        return given(Api.anonymous()).get("/translations/" + language).then().statusCode(200).contentType(ContentType.JSON)
                .header("ETag", startsWith("\"")).extract().as(new TypeRef<>() {});
    }

    @Test(description = "The privacy policy and the terms are served to anyone in Arabic and English naming REDIXs contact", testName = "c373949f-d2a4-4dd7-950a-a81fc0cd5199", priority = 6, groups = "UC-001")
    public void thePrivacyPolicyAndTheTermsAreServedToAnyoneInArabicAndEnglishNamingRedixsContact() {
        final @NotNull Pattern contact = Pattern.compile("<h2>(التواصل|Contact)</h2>\n<p>[^<]*(<span dir=\"ltr\">)?info@[a-z0-9.-]+\\.[a-z]+");
        for (final @NotNull Map.Entry<String, List<String>> page : Map.of("/privacy", List.of("سياسة الخصوصية", "privacy policy", "tech details"), "/terms",
                List.of("شروط استخدام", "terms of use", "tech details")).entrySet()) {
            final @NotNull String text = given(Api.anonymous()).get(page.getKey()).then().statusCode(200).contentType("text/html; charset=utf-8").extract().asString();
            for (final @NotNull String words : page.getValue()) {
                assertTrue(text.toLowerCase().contains(words), page.getKey() + " does not say " + words);
            }
            final @NotNull List<String> named = new ArrayList<>();
            final @NotNull Matcher found = contact.matcher(text);
            while (found.find()) {
                named.add(found.group(1));
            }
            assertEquals(named, List.of("التواصل", "Contact"), page.getKey());
        }
    }

    @Test(description = "An answer keeps the trace id of the apps traceparent", testName = "a90a4d9d-0806-4595-b5dc-b57ff47afc45", priority = 7, groups = "UC-001")
    public void anAnswerKeepsTheTraceIdOfTheAppsTraceparent() {
        final @NotNull String sent = "00-11111111111111111111111111111111-2222222222222222-01";
        final @NotNull String kept = given(Api.anonymous()).header("traceparent", sent).get("/health").then().statusCode(200).extract().header("X-Trace-Id");
        assertTrue(kept.startsWith("00-11111111111111111111111111111111-"), kept);
        assertNotEquals(kept, sent);
        assertEquals(given(Api.anonymous()).header("traceparent", "not a trace").get("/health").then().statusCode(200).extract().header("X-Trace-Id").length(), 55);
    }

    @Test(description = "A route answers at its path and under api v1 and an unknown path or method is refused as a problem", testName = "d3bc3b29-8d57-4397-a10d-8847eafda3a7", priority = 8, groups = "UC-001")
    public void aRouteAnswersAtItsPathAndUnderApiV1AndAnUnknownPathOrMethodIsRefusedAsAProblem() {
        final @NotNull String project = Projects.approved();
        final @NotNull String read = given(Api.asAdmin()).get("/projects/" + project + "/accounts").then().statusCode(200).contentType("application/json; charset=utf-8").extract().asString();
        assertEquals(given(Api.asAdmin()).get("/api/v1/projects/" + project + "/accounts").then().statusCode(200).extract().asString(), read);
        given(Api.asAdmin()).get("/nothing-here").then().statusCode(404).contentType("application/problem+json").body("status", equalTo(404));
        given(Api.asAdmin()).delete("/projects/" + project + "/accounts").then().statusCode(405).contentType("application/problem+json").body("title", equalTo("Method Not Allowed"))
                .header("Allow", containsString("GET"));
    }

    @Test(description = "Every answer takes its type as said and tells no other site where it came from", testName = "23abaf05-7b2b-4164-a7ad-a677f3eec15e", priority = 9, groups = "UC-001")
    public void everyAnswerTakesItsTypeAsSaidAndTellsNoOtherSiteWhereItCameFrom() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull Response answer : List.of(given(Api.asAdmin()).get("/projects/" + project + "/accounts"), given(Api.asAdmin()).get("/nothing-here"),
                given(Api.asAdmin()).delete("/projects/" + project + "/accounts"), given(Api.anonymous()).get("/privacy"))) {
            answer.then().header("X-Content-Type-Options", "nosniff").header("Referrer-Policy", "same-origin").header("Strict-Transport-Security", nullValue());
        }
    }

    @Test(description = "A missing body is refused, a body that is not JSON is refused as of a type not supported, and an enum is read from its name or its number, sent as a number or as text",
            testName = "17e1bbac-bbdd-40d7-b726-a53d258bf97a", priority = 10, groups = "UC-001")
    public void aMissingBodyIsRefusedABodyThatIsNotJsonIsRefusedAsOfATypeNotSupportedAndAnEnumIsReadFromItsNameOrItsNumberSentAsANumberOrAsText() {
        final @NotNull String accounts = "/projects/" + Projects.approved() + "/accounts";
        given(Api.asAdmin()).post(accounts).then().statusCode(400);
        given(Api.asAdmin()).contentType(ContentType.TEXT).body("{\"type\":\"bank\",\"name\":\"Plain\"}").post(accounts).then().statusCode(415);
        given(Api.asAdmin()).body(Map.of("type", 0, "name", "Number")).post(accounts).then().statusCode(200);
        given(Api.asAdmin()).body(Map.of("type", "0", "name", "Text")).post(accounts).then().statusCode(200);
        given(Api.asAdmin()).body(Map.of("type", 7, "name", "None")).post(accounts).then().statusCode(400);
        given(Api.asAdmin()).body(Map.of("type", "7", "name", "None")).post(accounts).then().statusCode(400);
        final @NotNull List<String> types = given(Api.asAdmin()).get(accounts).then().statusCode(200).extract().path("findAll { it.name == 'Number' || it.name == 'Text' }.type");
        assertEquals(types, List.of("bank", "bank"));
    }

    @Test(description = "A route reading a body refuses an empty one: an email and its confirmation, a contract, a join request and its approval, a person's details, one's own and the email choices",
            testName = "3531ce9b-edcd-4857-972a-267fc59d23ef", priority = 11, groups = "UC-001")
    public void aRouteReadingABodyRefusesAnEmptyOne() {
        final @NotNull String project = "/projects/" + Projects.approved();
        final @NotNull String any = UUID.randomUUID().toString();
        for (final @NotNull List<String> route : List.of(List.of("POST", "/me/email"), List.of("POST", "/me/email/confirm"), List.of("PUT", project + "/contracts/" + any),
                List.of("POST", "/join-requests"), List.of("POST", project + "/join-requests/" + any + "/approve"), List.of("PUT", "/users/" + any), List.of("PUT", "/me"),
                List.of("PUT", "/me/emails"))) {
            given(Api.asAdmin()).request(route.get(0), route.get(1)).then().statusCode(400);
        }
    }

    @Test(description = "A link the web opens that is neither empty nor https:// stops the server at its start, naming its variable", testName = "44395652-56cb-42f4-b779-91216907ee5d", priority = 12, groups = "UC-001")
    public void aLinkTheWebOpensThatIsNotHttpsStopsTheServerAtItsStartNamingItsVariable() throws IOException, InterruptedException {
        for (final @NotNull String variable : List.of("REDIX_Stores__AppStore", "REDIX_Stores__GooglePlay", "REDIX_Stores__AppGallery", "REDIX_Monitoring__Url")) {
            stopsNaming(Map.of(variable, "http://example.test/redix"), "", variable);
        }
    }

    @Test(description = "No signing key, or one not written in base64, stops the server at its start", testName = "d73068e3-c399-473b-b7f0-a6b401b7a29f", priority = 13, groups = "UC-001")
    public void noSigningKeyOrOneNotInBase64StopsTheServerAtItsStart() throws IOException, InterruptedException {
        stopsNaming(Map.of("REDIX_Jwt__SigningKey", ""), "", "REDIX_Jwt__SigningKey");
        stopsNaming(Map.of("REDIX_Jwt__SigningKey", "not base64!"), "", "REDIX_Jwt__SigningKey");
    }

    @Test(description = "A session length that is no duration above zero stops the server at its start, naming its variable", testName = "d9abadb7-2e9f-4658-b919-0d1a81f229bf", priority = 14, groups = "UC-002")
    public void aSessionLengthThatIsNoDurationAboveZeroStopsTheServerAtItsStartNamingItsVariable() throws IOException, InterruptedException {
        stopsNaming(Map.of("REDIX_Sessions__IdleTimeout", "forever"), "", "REDIX_Sessions__IdleTimeout");
        stopsNaming(Map.of("REDIX_Sessions__WebIdleTimeout", "0s"), "", "REDIX_Sessions__WebIdleTimeout");
    }

    @Test(description = "A request size that is no whole number of megabytes above 0 stops the server at its start, naming the key", testName = "0112d0b9-15d9-4729-960f-29896d9d0555", priority = 15, groups = "UC-070")
    public void aRequestSizeThatIsNoWholeNumberAboveZeroStopsTheServerAtItsStartNamingTheKey() throws IOException, InterruptedException {
        stopsNaming(Map.of(), "REDIX_requestSizeMegabytes=0", "requestSizeMegabytes");
    }

    @Test(description = "A page most that is no whole number above 0 stops the server at its start, naming the key", testName = "c299eb5c-5a15-4321-929f-5a0887d32b35", priority = 16, groups = "UC-070")
    public void aPageMostThatIsNoWholeNumberAboveZeroStopsTheServerAtItsStartNamingTheKey() throws IOException, InterruptedException {
        stopsNaming(Map.of(), "REDIX_pageMost=-5", "pageMost");
        stopsNaming(Map.of(), "REDIX_pageMost=many", "pageMost");
    }
    @Test(description = "The profiler answers on the port its setting names on the server itself", testName = "adecf864-a190-4d61-8c91-3e7e2f81dba9", priority = 17, groups = "UC-001")
    public void theProfilerAnswersOnThePortItsSettingNamesOnTheServerItself() {
        given().get(PROFILER + "/debug/pprof/heap?debug=1").then().statusCode(200).body(containsString("heap profile"));
        given().get(PROFILER + "/debug/pprof/goroutine?debug=1").then().statusCode(200).body(containsString("goroutine profile"));
    }

    @Test(description = "Neither the API's door nor the web's serves the profiler", testName = "68a1c74d-ddd2-45f7-8370-82e0bedef4cf", priority = 18, groups = "UC-001")
    public void neitherTheApisDoorNorTheWebsServesTheProfiler() {
        for (final @NotNull String door : List.of(Api.URL, Api.WEB)) {
            given().redirects().follow(false).get(door + "/debug/pprof/heap?debug=1").then().statusCode(404);
        }
    }

    @Test(description = "A profiler address off the server itself stops the server at its start, naming its variable", testName = "7b437aac-4470-4c14-9d46-94856c64c6a4", priority = 19, groups = "UC-001")
    public void aProfilerAddressOffTheServerItselfStopsTheServerAtItsStartNamingItsVariable() throws IOException, InterruptedException {
        for (final @NotNull String address : List.of("0.0.0.0:6061", ":6061", "192.0.2.10:6061", "localhost:6061", "127.0.0.1")) {
            stopsNaming(Map.of("REDIX_Profiling__Address", address), "", "REDIX_Profiling__Address");
        }
        stopsNaming(Map.of(), "REDIX_Profiling__Address=0.0.0.0:6061", "REDIX_Profiling__Address");
    }

    @Test(description = "A start that names no environment, or names it empty, stops at once naming REDIX_Environment and opens no database: the server, migrate, settings export and settings import alike",
            testName = "508fbdfd-75d4-45d0-a80b-8bc733305697", priority = 20, groups = "UC-001")
    public void aStartThatNamesNoEnvironmentStopsNamingItAndOpensNoDatabase() throws IOException, InterruptedException {
        assertFalse(SERVER.isEmpty(), "Set REDIX_SERVER_PROGRAM: the built server the start cases run");
        for (final @NotNull Map<String, String> environment : List.of(Map.<String, String>of(), Map.of("REDIX_Environment", ""))) {
            for (final @NotNull List<String> arguments : List.of(List.<String>of(), List.of("migrate"), List.of("settings", "export"), List.of("settings", "import"))) {
                final @NotNull Path folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "server-starts")), "start");
                final @NotNull Map<String, String> settings = new HashMap<>(Map.of("REDIX_Database__Path", folder.resolve("redix.db").toString(),
                        "REDIX_Prod_Database__Path", folder.resolve("prod.db").toString(), "REDIX_Jwt__SigningKey", Base64.getEncoder().encodeToString(new byte[32]),
                        "LOCALAPPDATA", folder.toString(), "XDG_DATA_HOME", folder.toString()));
                settings.putAll(environment);
                final @NotNull Ended ended = ran(folder, settings, "REDIX_Urls=http://127.0.0.1:1\n", arguments.toArray(String[]::new));
                assertEquals(ended.code(), 1, arguments + ": " + ended.said());
                assertTrue(ended.said().contains("REDIX_Environment"), arguments + ": " + ended.said());
                try (final @NotNull Stream<Path> kept = Files.list(folder)) {
                    assertEquals(kept.map(path -> path.getFileName().toString()).toList(), List.of("said.txt"), arguments + " opened or made no database");
                }
            }
        }
    }

    @Test(description = "The metrics page answers on the port its setting names on the server itself", testName = "be541372-5b53-419d-8927-95f213bf0f73", priority = 21, groups = "UC-001")
    public void theMetricsPageAnswersOnThePortItsSettingNamesOnTheServerItself() {
        final @NotNull String page = given().get(METRICS + "/metrics").then().statusCode(200).contentType(startsWith("text/plain")).extract().asString();
        assertTrue(figureOf(page, "redix_goroutines") > 0, page);
        assertTrue(figureOf(page, "redix_heap_bytes") > 0, page);
        assertTrue(figureOf(page, "redix_database_bytes{file=\"database\"}") > 0, page);
        for (final @NotNull String figure : List.of("redix_heap_goal_bytes", "redix_gc_cycles_total", "redix_gc_pause_seconds_total", "redix_database_bytes{file=\"wal\"}",
                "redix_connection_waits_total{pool=\"write\"}", "redix_connection_waits_total{pool=\"read\"}", "redix_connection_wait_seconds_total{pool=\"write\"}",
                "redix_connection_wait_seconds_total{pool=\"read\"}")) {
            assertTrue(figureOf(page, figure) >= 0, figure);
        }
        assertTrue(page.contains("\nredix_memory_bytes ") || page.startsWith("# redix_memory_bytes is not measured: "), page);
    }

    @Test(description = "Neither the API's door nor the web's serves the metrics page", testName = "c0c2d4f2-163b-49b6-ac46-4f3fcf5cc20c", priority = 22, groups = "UC-001")
    public void neitherTheApisDoorNorTheWebsServesTheMetricsPage() {
        for (final @NotNull String door : List.of(Api.URL, Api.WEB)) {
            given().redirects().follow(false).get(door + "/metrics").then().statusCode(404);
        }
    }

    @Test(description = "A metrics page address off the server itself stops the server at its start, naming its variable", testName = "86335da3-db64-4649-b28b-ee9994017f37", priority = 23, groups = "UC-001")
    public void aMetricsPageAddressOffTheServerItselfStopsTheServerAtItsStartNamingItsVariable() throws IOException, InterruptedException {
        for (final @NotNull String address : List.of("0.0.0.0:9472", ":9472", "192.0.2.10:9472", "localhost:9472", "127.0.0.1")) {
            stopsNaming(Map.of("REDIX_Metrics__Address", address), "", "REDIX_Metrics__Address");
        }
        stopsNaming(Map.of(), "REDIX_Metrics__Address=0.0.0.0:9472", "REDIX_Metrics__Address");
    }

    @Test(description = "redix-api #232 R6: a server not started to let the tests move its clock has no route that moves it", testName = "0839641d-afdb-4e8f-b9e2-9ee2363704e0", priority = 24, groups = "UC-001")
    public void aServerNotStartedToLetTheTestsMoveItsClockHasNoRouteThatMovesIt() {
        given(Api.anonymous()).body(Map.of("aheadSeconds", 43200)).put("/test/clock").then().statusCode(404);
    }

    @Test(description = "redix-api #232 R10: a database holding History lines under the old names, upgraded by migrate, keeps every line, AssignProject now Give and RemoveProject Take",
            testName = "ae91bcff-0b0e-402b-9bd9-4a567c1063b9", priority = 25, groups = "UC-001")
    public void aDatabaseHoldingHistoryLinesUnderTheOldNamesUpgradedKeepsEveryLineUnderItsNewName() throws IOException, InterruptedException, SQLException {
        assertFalse(SERVER.isEmpty(), "Set REDIX_SERVER_PROGRAM: the built server the start cases run");
        final @NotNull Path folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "server-starts")), "upgrade");
        final @NotNull Path file = folder.resolve("redix.db");
        try (final @NotNull Connection old = OldDatabase.at(file, 97); final @NotNull Statement statement = old.createStatement()) {
            statement.executeUpdate("INSERT INTO users (id, display_name, mobile, created_at) VALUES ('user-a', 'A', '', '2026-12-01T09:00:00Z')");
            statement.executeUpdate("INSERT INTO history (at, project_id, user_id, action, table_name, record_id, before, after) VALUES "
                    + "('2026-12-01T09:00:00Z', 'project-a', 'user-a', 'AssignProject', 'Users', 'user-b', '{}', '{\"on\":true}'), "
                    + "('2026-12-01T09:01:00Z', 'project-a', 'user-a', 'RemoveProject', 'Users', 'user-c', '{}', '{\"on\":false}'), "
                    + "('2026-12-01T09:02:00Z', 'project-a', 'user-a', 'Create', 'Users', 'user-d', '{}', '{}')");
        }
        final @NotNull Ended migrated = ran(folder, Map.of("REDIX_Environment", "Dev", "REDIX_Database__Path", file.toString(),
                "REDIX_Jwt__SigningKey", Base64.getEncoder().encodeToString(new byte[32])), "", "migrate");
        assertEquals(migrated.code(), 0, migrated.said());
        final @NotNull List<String> upgraded = new ArrayList<>();
        try (final @NotNull Connection database = OldDatabase.open(file); final @NotNull Statement statement = database.createStatement();
             final @NotNull ResultSet lines = statement.executeQuery("SELECT action, record_id, after FROM history WHERE project_id = 'project-a' ORDER BY id")) {
            while (lines.next()) {
                upgraded.add(lines.getString("action") + "|" + lines.getString("record_id") + "|" + lines.getString("after"));
            }
        }
        assertEquals(upgraded, List.of("Give|user-b|{\"on\":true}", "Take|user-c|{\"on\":false}", "Create|user-d|{}"));
    }

    @Test(description = "redix-api #232 R52: a profiler address the database keeps turns the profiler on at the start, and an empty one leaves it off",
            testName = "cf63dab1-782f-40e8-9626-270860a86dfa", priority = 26, groups = "UC-001")
    public void aStoredProfilerAddressTurnsTheProfilerOnAndAnEmptyOneLeavesItOff() throws IOException, InterruptedException {
        assertTrue(profilerAnswersAfterStoring("REDIX_Profiling__Address=127.0.0.1:6071"), "A stored address turns the profiler on");
        assertFalse(profilerAnswersAfterStoring("REDIX_Profiling__Address="), "An empty stored address leaves it off");
    }

    @Test(description = "redix-api #232: a JSON body sent gzipped is read as the same body sent plain", testName = "571c4b2d-a8a2-46d2-ab99-a7582968db9e", priority = 30, groups = "UC-001")
    public void aJsonBodySentGzippedIsReadAsTheSameBodySentPlain() throws IOException, InterruptedException {
        final @NotNull String accounts = "/projects/" + Projects.approved() + "/accounts";
        final @NotNull HttpResponse<String> answer = sentCoded(accounts, gzipped("{\"type\":\"bank\",\"name\":\"Zipped\"}".getBytes(StandardCharsets.UTF_8)), "gzip");
        assertEquals(answer.statusCode(), 200, answer.body());
        final @NotNull List<String> names = given(Api.asAdmin()).get(accounts).then().statusCode(200).extract().path("name");
        assertTrue(names.contains("Zipped"), "the account sent gzipped is kept: " + names);
    }

    @Test(description = "redix-api #232: a body in a coding the server does not read, and one that says gzip but is not, is refused as unreadable and keeps nothing", testName = "e7b23028-b877-4d4b-8df9-ee561c91095a", priority = 31,
            groups = "UC-001")
    public void aBodyCodedOtherThanGzipOrSayingGzipButNotIsRefusedAsUnreadable() throws IOException, InterruptedException {
        final @NotNull String accounts = "/projects/" + Projects.approved() + "/accounts";
        final byte @NotNull [] plain = "{\"type\":\"bank\",\"name\":\"Coded\"}".getBytes(StandardCharsets.UTF_8);
        for (final @NotNull HttpResponse<String> refused : List.of(sentCoded(accounts, gzipped(plain), "br"), sentCoded(accounts, plain, "gzip"))) {
            assertEquals(refused.statusCode(), 400, refused.body());
            assertTrue(refused.body().contains("\"code\":\"badRequest\""), refused.body());
        }
        final @NotNull List<String> names = given(Api.asAdmin()).get(accounts).then().statusCode(200).extract().path("name");
        assertFalse(names.contains("Coded"), "nothing refused is kept: " + names);
    }

    @Test(description = "redix-api #232: a gzipped body over the request size once unzipped is refused as the same body sent plain is", testName = "0fd9fc11-7d48-4d3f-a453-0f9c2f736a5c", priority = 32,
            groups = "UC-001")
    public void aGzippedBodyOverTheRequestSizeOnceUnzippedIsRefusedAsTheSameBodySentPlainIs() throws IOException, InterruptedException {
        final @NotNull String accounts = "/projects/" + Projects.approved() + "/accounts";
        final @NotNull String large = "{\"type\":\"bank\",\"name\":\"Large\"" + " ".repeat(31 << 20) + "}";
        final byte @NotNull [] zipped = gzipped(large.getBytes(StandardCharsets.UTF_8));
        assertTrue(zipped.length < 1 << 20, "sent zipped under a megabyte: " + zipped.length);
        final @NotNull HttpResponse<String> answer = sentCoded(accounts, zipped, "gzip");
        assertEquals(answer.statusCode(), 400, answer.body());
        final @NotNull List<String> names = given(Api.asAdmin()).get(accounts).then().statusCode(200).extract().path("name");
        assertFalse(names.contains("Large"), "a body over the request size is not kept: " + names);
    }

    @Test(description = "redix-api #232: an answer over 1 KB is gzipped and whole for a client that takes it and plain for one that does not, one of 1 KB or less goes as it is, an answer, a refusal, the words and a JSON file alike; a workbook goes as it is",
            testName = "a8305b7a-d2e3-454b-beda-96e46f16f20b", priority = 27, groups = "UC-001")
    public void anAnswerOver1KbIsGzippedForAClientThatTakesItAndOneOf1KbOrLessGoesAsItIs() throws IOException, InterruptedException {
        final @NotNull String project = "/projects/" + Projects.approved();
        final @NotNull List<Boolean> over = new ArrayList<>();
        for (final @NotNull String path : List.of(project + "/accounts", "/nothing-here", "/translations/ar", project + "/project-file/json")) {
            final @NotNull HttpResponse<byte[]> zipped = fetched(path, "gzip"), plain = fetched(path, "identity");
            final boolean large = plain.body().length > 1024;
            over.add(large);
            assertEquals(zipped.headers().firstValue("Content-Encoding").orElse(""), large ? "gzip" : "", path + ", " + plain.body().length + " bytes");
            assertEquals(plain.headers().firstValue("Content-Encoding").orElse(""), "", path);
            assertEquals(List.of(zipped.headers().firstValue("Vary").orElse(""), plain.headers().firstValue("Vary").orElse("")), List.of("Accept-Encoding", "Accept-Encoding"), path);
            final byte @NotNull [] arrived = large ? new GZIPInputStream(new ByteArrayInputStream(zipped.body())).readAllBytes() : zipped.body();
            final @NotNull String traceId = "\"traceId\":\"[^\"]*\"";
            assertEquals(new String(arrived, StandardCharsets.UTF_8).replaceAll(traceId, ""), new String(plain.body(), StandardCharsets.UTF_8).replaceAll(traceId, ""), path);
        }
        assertTrue(over.contains(true) && over.contains(false), "answers on both sides of 1 KB: " + over);
        final @NotNull HttpResponse<byte[]> workbook = fetched(project + "/project-file/xlsx", "gzip");
        assertEquals(workbook.statusCode(), 200);
        assertEquals(workbook.headers().firstValue("Content-Encoding").orElse(""), "", "A workbook is compressed already");
    }

    @Test(description = "redix-api #232 step 6: the metrics page holds how often each named query ran and how long its runs took, by its name alone",
            testName = "9405a8e6-10ee-41d1-a2db-ae091ca67c54", priority = 28, groups = "UC-001")
    public void theMetricsPageHoldsHowOftenEachNamedQueryRanAndHowLong() {
        final @NotNull String project = Projects.approved();
        final @NotNull String runs = "redix_query_runs_total{query=\"AccountsOf\"}", seconds = "redix_query_seconds_total{query=\"AccountsOf\"}";
        final @NotNull String before = given().get(METRICS + "/metrics").asString();
        for (int time = 0; time < 5; time++) {
            given(Api.asAdmin()).get("/projects/" + project + "/accounts").then().statusCode(200);
        }
        final @NotNull String after = given().get(METRICS + "/metrics").asString();
        assertTrue(figureOf(after, runs) >= figureOf(before, runs) + 5, "Each run is counted");
        assertTrue(figureOf(after, seconds) > figureOf(before, seconds), "Each run's time is added");
        after.lines().filter(line -> line.startsWith("redix_query_")).forEach(line ->
                assertTrue(line.matches("redix_query_(runs|seconds)_total\\{query=\"[A-Za-z0-9]+\"} [0-9.]+"), "A query's name and its figure, nothing else: " + line));
    }

    @Test(description = "redix-api #232 step 6: the metrics page holds no query until the setting the database keeps turns them on",
            testName = "fc290db5-2926-4dfc-991a-e505d48cb9dc", priority = 29, groups = "UC-001")
    public void theMetricsPageHoldsNoQueryUntilItsStoredSettingTurnsThemOn() throws IOException, InterruptedException {
        assertFalse(metricsPageAfterStoring("").contains("redix_query_runs_total{"), "Off as every instance starts");
        assertTrue(metricsPageAfterStoring("REDIX_Metrics__Queries=true").contains("redix_query_runs_total{"), "On once stored true");
        assertFalse(metricsPageAfterStoring("REDIX_Metrics__Queries=").contains("redix_query_runs_total{"), "Off once stored empty");
    }
}
