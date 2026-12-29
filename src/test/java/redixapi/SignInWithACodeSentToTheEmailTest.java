// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.auth.AskRequest;
import redix.model.auth.RefreshRequest;
import redix.model.auth.Session;
import redix.model.auth.SignInRequest;
import redix.model.users.NewPerson;
import redix.support.Api;
import redix.support.Emails;
import redix.support.Google;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.ServerClock;
import redix.support.Words;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class SignInWithACodeSentToTheEmailTest {
    /** The session renewing with refreshToken answers. */
    private static @NotNull Session renewed(final @NotNull String refreshToken) {
        return given(Api.anonymous()).body(RefreshRequest.builder().refreshToken(refreshToken).build()).post("/auth/refresh").then().statusCode(200).extract().as(Session.class);
    }

    private static @NotNull Person person() {
        return People.in(Projects.approved());
    }

    /** Asks for the code of login in language. */
    private static @NotNull Response askForCode(final @NotNull String login, final @NotNull String language) {
        return given(Api.anonymous()).header("Accept-Language", language).body(AskRequest.builder().login(login).build()).post("/auth/sign-in-code");
    }

    /** The email that reached address once the code of login was asked for in language. */
    private static @NotNull String emailAfterAsking(final @NotNull String address, final @NotNull String login, final @NotNull String language) {
        final @NotNull String last = Emails.last();
        askForCode(login, language).then().statusCode(202);
        return Emails.next(address, last);
    }

    /** Signs login in with code on install, whatever the API answers. */
    private static @NotNull Response finishOn(final @NotNull String login, final @NotNull String code, final @NotNull String install) {
        return given(Api.anonymous()).body(SignInRequest.builder().login(login).install(install).code(code).build()).post("/auth/sign-in-code/finish");
    }

    private static @NotNull String wrongCode(final @NotNull String code) {
        return code.equals("0000") ? "1111" : "0000";
    }

    /** An email no account holds. */
    private static @NotNull String newcomer() {
        return "newcomer" + People.tag() + "@redix.test";
    }

    /** The verifier the app keeps while Google's page is open, which only it shows at the end (redix-api #188 R8). */
    private static final @NotNull String VERIFIER = "the-app-keeps-this-verifier-and-shows-it-only-at-the-end-0123";

    /** The app's first step of signing in with Google, as it opens the phone's browser, the redirect not followed. */
    private static @NotNull Response googleStart(final @NotNull String app, final @NotNull String challenge, final @NotNull String language) {
        return given(Api.anonymous()).redirects().follow(false).queryParam("app", app).queryParam("challenge", challenge).queryParam("language", language)
            .get("/auth/google/start");
    }

    /** The app this suite signs in as, a dev build's id. */
    private static final @NotNull String APP = "com.techdetails.redix.dev";

    /** The link REDIX's return page sends the app on to, with the code it may trade or none. */
    private static final @NotNull Pattern APP_LINK = Pattern.compile(Pattern.quote(APP) + ":/google-signed-in(\\?code=[A-Za-z0-9_-]+)?");

    /** Google's return to REDIX for the app's sign-in: the address Google's page sent the phone's browser back to, and the cookie the start kept. */
    private record GoogleReturn(@NotNull String address, @NotNull String cookie) {
        /** The link REDIX's return page sends the app on to, the page opened as the phone's browser opens it. */
        @NotNull String appLink() {
            final @NotNull String page = given(Api.anonymous()).urlEncodingEnabled(false).redirects().follow(false).cookie("redix_google", cookie).get(address)
                .then().statusCode(200).extract().asString();
            final @NotNull Matcher link = APP_LINK.matcher(page);
            assertTrue(link.find(), page);
            return link.group();
        }
    }

    /** The app's sign-in begun with verifier's challenge, through Google's page, as far as Google's return. */
    private static @NotNull GoogleReturn googleReturn(final @NotNull String verifier) {
        final @NotNull Response started = googleStart(APP, Google.challengeOf(verifier), "en");
        final @NotNull String back = given().urlEncodingEnabled(false).redirects().follow(false).get(started.header("Location")).then().statusCode(302).extract()
            .header("Location");
        return new GoogleReturn(back, started.cookie("redix_google"));
    }

    /** The code REDIX's return page hands the app once Google's page chose email. */
    private static @NotNull String codeHandedFor(final @NotNull String email) {
        Google.chooses(email);
        return Google.queryOf(googleReturn(VERIFIER).appLink()).get("code");
    }

    /** The app's last step: code, with verifier, traded for a session. */
    private static @NotNull Response finishGoogle(final @NotNull String code, final @NotNull String verifier) {
        return given(Api.anonymous()).body(Map.of("code", code, "verifier", verifier, "install", People.INSTALL)).post("/auth/google/finish");
    }

    @Test(description = "The code sent to the email opens a session with a 15 minute access token", testName = "30e7ec12-32cd-4572-a4ac-9e241e087486", priority = 1, groups = "UC-002")
    public void theCodeSentToTheEmailOpensASessionWithA15MinuteAccessToken() {
        final @NotNull Person person = person();
        final @NotNull Session session = People.signIn(person.email());
        final @NotNull Duration left = Duration.between(Instant.now(), Instant.parse(session.accessTokenExpiresAt()));
        assertEquals(session.userId(), person.id());
        assertFalse(session.accessToken().isEmpty());
        assertFalse(session.refreshToken().isEmpty());
        assertTrue(left.compareTo(Duration.ofMinutes(14)) > 0 && left.compareTo(Duration.ofMinutes(16)) < 0, "the token works " + left);
    }

    @Test(description = "Someone inactive in every project signs in and renews as anyone does", testName = "9f1d19a5-5f5b-4a29-b8a4-3885859a1c2f", priority = 2, groups = "UC-002")
    public void someoneInactiveInEveryProjectSignsInAndRenewsAsAnyoneDoes() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + person.id() + "/disable").then().statusCode(200);
        final @NotNull Session session = People.signIn(person.email());
        given(Api.anonymous()).body(RefreshRequest.builder().refreshToken(session.refreshToken()).build()).post("/auth/refresh").then().statusCode(200);
    }

    @Test(description = "An access token works for15 minutes by the servers clock", testName = "780bb397-efc3-4fea-b324-89e44150c9f9", priority = 3, groups = {"UC-002", "clock"})
    public void anAccessTokenWorksFor15MinutesByTheServersClock() {
        final @NotNull String token = People.signIn(person().email()).accessToken();
        ServerClock.whileAhead(Duration.ofMinutes(14), () -> given(Api.as(token)).get("/projects").then().statusCode(200));
        ServerClock.whileAhead(Duration.ofMinutes(15).plusSeconds(5), () -> given(Api.as(token)).get("/projects").then().statusCode(401));
    }

    @Test(description = "A session says when its access token expires at sign in and at each renewal", testName = "90322d93-99a3-488b-ba44-052a2f419538", priority = 4, groups = "UC-002")
    public void aSessionSaysWhenItsAccessTokenExpiresAtSignInAndAtEachRenewal() {
        final @NotNull Person person = person();
        final @NotNull Session session = People.signIn(person.email());
        final @NotNull Session renewed = given(Api.anonymous()).body(RefreshRequest.builder().refreshToken(session.refreshToken()).build())
                .post("/auth/refresh").then().statusCode(200).extract().as(Session.class);
        assertTrue(Instant.parse(session.accessTokenExpiresAt()).isAfter(Instant.now()));
        assertTrue(!Instant.parse(renewed.accessTokenExpiresAt()).isBefore(Instant.parse(session.accessTokenExpiresAt())));
    }

    @Test(description = "An access token is refused once the moment its session named has passed", testName = "bd7d9f50-2ec6-434f-a838-6b5b776cba63", priority = 5, groups = {"UC-002", "clock"})
    public void anAccessTokenIsRefusedOnceTheMomentItsSessionNamedHasPassed() {
        final @NotNull Session session = People.signIn(person().email());
        final @NotNull Duration left = Duration.between(Instant.now(), Instant.parse(session.accessTokenExpiresAt()));
        ServerClock.whileAhead(left.minusSeconds(30), () -> given(Api.as(session.accessToken())).get("/projects").then().statusCode(200));
        ServerClock.whileAhead(left.plusSeconds(2), () -> given(Api.as(session.accessToken())).get("/projects").then().statusCode(401));
    }

    @Test(description = "A refresh replaces the refresh token, and the one it replaced is refused once the new one has renewed", testName = "49e3afff-0324-4616-9ac3-1eea9684d840",
            priority = 6, groups = "UC-002")
    public void aRefreshReplacesTheRefreshTokenAndTheOneItReplacedIsRefusedOnceTheNewOneHasRenewed() {
        final @NotNull String first = People.signIn(person().email()).refreshToken();
        final @NotNull String second = renewed(first).refreshToken();
        assertNotEquals(second, first);
        renewed(second);
        refusedAs(given(Api.anonymous()).body(RefreshRequest.builder().refreshToken(first).build()).post("/auth/refresh"), 401, "sessionExpired");
    }

    @Test(description = "A session used within12 hours stays open and one unused for12 hours ends", testName = "99b554d2-021b-4457-912c-b4c53f3c1f33", priority = 7, groups = {"UC-002", "clock"})
    public void aSessionUsedWithin12HoursStaysOpenAndOneUnusedFor12HoursEnds() {
        final @NotNull String used = People.signIn(person().email()).refreshToken();
        final @NotNull String unused = People.signIn(person().email()).refreshToken();
        final @NotNull String renewedAt11Hours = ServerClock.whileAhead(Duration.ofHours(11).plusMinutes(59), () -> renewed(used).refreshToken());
        ServerClock.whileAhead(Duration.ofHours(12).plusMinutes(1), () -> {
            refusedAs(given(Api.anonymous()).body(RefreshRequest.builder().refreshToken(unused).build()).post("/auth/refresh"), 401, "sessionExpired");
            return renewed(renewedAt11Hours);
        });
    }

    @Test(description = "A migration that stops before the users table seeds nothing and succeeds_as a rollback does", testName = "e7e11692-91a6-4f9d-ab00-a5d81e83a13a", priority = 8, enabled = false, groups = "UC-002")
    public void aMigrationThatStopsBeforeTheUsersTableSeedsNothingAndSucceedsAsARollbackDoes() {
        throw new AssertionError("about the database's migrations, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "A sign in is in the history with the user and the time", testName = "484ac12d-59e9-48da-8d0d-645c515d9df5", priority = 9, groups = "UC-002")
    public void aSignInIsInTheHistoryWithTheUserAndTheTime() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Map<String, Object> line = History.mine(person.asked()).get(0);
        assertEquals(line.get("kind"), "signIn");
        assertEquals(line.get("by"), History.nameOf(project, person.id()));
        assertFalse(line.get("at").toString().isEmpty());
    }

    @Test(description = "A session says what its user holds everywhere", testName = "63740293-33e6-4379-85fc-8f7567e50178", priority = 10, groups = "UC-002")
    public void aSessionSaysWhatItsUserHoldsEverywhere() {
        final @NotNull Person person = person();
        assertTrue(People.signIn(person.email()).permissions().isEmpty());
    }

    @Test(description = "An unknown email gets the same answer as a known one", testName = "9b176248-d928-4618-83f6-9b07e3b87ea1", priority = 11, groups = "UC-002")
    public void anUnknownEmailGetsTheSameAnswerAsAKnownOne() {
        final @NotNull Person person = person();
        final @NotNull String known = askForCode(person.email(), "en").then().statusCode(202).extract().asString();
        assertEquals(askForCode(newcomer(), "en").then().statusCode(202).extract().asString(), known);
        refusedAs(People.finish(newcomer(), "0000"), 400, "codeWrong");
    }

    @Test(description = "The answer leaves before the code is sent so how long it takes says nothing", testName = "d16904f4-d974-4346-9680-99c7e5723b87", priority = 12, groups = "UC-002")
    public void theAnswerLeavesBeforeTheCodeIsSentSoHowLongItTakesSaysNothing() {
        for (final @NotNull String login : List.of(person().email(), newcomer(), "05" + People.tag())) {
            final @NotNull Response answer = askForCode(login, "en");
            answer.then().statusCode(202);
            assertTrue(answer.time() < 2000, login + " took " + answer.time() + " ms");
        }
    }

    @Test(description = "A code of four digits works once", testName = "42e5660e-1c2c-444e-909e-b118463b2ae2", priority = 13, groups = "UC-002")
    public void aCodeOfFourDigitsWorksOnce() {
        final @NotNull Person person = person();
        final @NotNull String code = People.codeFor(person.email());
        assertEquals(code.length(), 4);
        People.finish(person.email(), code).then().statusCode(200);
        refusedAs(People.finish(person.email(), code), 400, "codeWrong");
    }

    @Test(description = "A code works within 2 minutes and not after, by the server's clock (redix-api #232 R11)", testName = "1e5be367-2ba0-4374-9c54-9199de729a75", priority = 14,
            groups = {"UC-002", "clock"})
    public void aCodeWorksWithin2MinutesAndNotAfter() {
        final @NotNull Person within = person();
        final @NotNull Person after = person();
        final @NotNull String inTime = People.codeFor(within.email());
        final @NotNull String late = People.codeFor(after.email());
        ServerClock.whileAhead(Duration.ofSeconds(105), () -> People.finish(within.email(), inTime)).then().statusCode(200);
        refusedAs(ServerClock.whileAhead(Duration.ofSeconds(125), () -> People.finish(after.email(), late)), 400, "codeWrong");
    }

    @Test(description = "Five wrong codes end it so the right one is refused after them but not with a try left", testName = "ce1491b0-bc39-48fc-86a7-744dfb15cf4f", priority = 15, groups = "UC-002")
    public void fiveWrongCodesEndItSoTheRightOneIsRefusedAfterThemButNotWithATryLeft() {
        final @NotNull Person ended = person();
        final @NotNull String code = People.codeFor(ended.email());
        for (int i = 0; i < 5; i++) {
            refusedAs(People.finish(ended.email(), wrongCode(code)), 400, "codeWrong");
        }
        refusedAs(People.finish(ended.email(), code), 400, "codeWrong");
        final @NotNull Person tried = person();
        final @NotNull String kept = People.codeFor(tried.email());
        for (int i = 0; i < 4; i++) {
            refusedAs(People.finish(tried.email(), wrongCode(kept)), 400, "codeWrong");
        }
        People.finish(tried.email(), kept).then().statusCode(200);
    }

    @Test(description = "A new code ends the earlier one", testName = "7edf9b69-3c10-4d03-98fc-c813196109bd", priority = 16, groups = "UC-002")
    public void aNewCodeEndsTheEarlierOne() {
        final @NotNull Person person = person();
        final @NotNull String earlier = People.codeFor(person.email());
        final @NotNull String later = People.codeFor(person.email());
        if (!earlier.equals(later)) {
            refusedAs(People.finish(person.email(), earlier), 400, "codeWrong");
        }
        People.finish(person.email(), later).then().statusCode(200);
    }

    @Test(description = "Asking again within a minute or past an emails hours and days codes is refused", testName = "794e0c6d-1f91-4fd0-a212-e132db223799", priority = 17, enabled = false, groups = "UC-002")
    public void askingAgainWithinAMinuteOrPastAnEmailsHoursAndDaysCodesIsRefused() {
        throw new AssertionError("needs a server with its rations as they are outside Dev, which lifts them so that the tests' sign-ins never meet them; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "A caller asks for five codes an hour", testName = "9e13a0b4-0b79-4a8d-a650-d928d02d4fc5", priority = 18, enabled = false, groups = "UC-002")
    public void aCallerAsksForFiveCodesAnHour() {
        throw new AssertionError("needs a server with its rations as they are outside Dev, which lifts them so that the tests' sign-ins never meet them; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "A device that asks with six logins in an hour is blocked for an hour", testName = "97997a5c-c7a6-4897-bce9-e867fe937c86", priority = 19, enabled = false, groups = "UC-002")
    public void aDeviceThatAsksWithSixLoginsInAnHourIsBlockedForAnHour() {
        throw new AssertionError("needs a server with its rations as they are outside Dev, which lifts them so that the tests' sign-ins never meet them; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "Only the codes hash is kept", testName = "291b1a89-f457-4dfc-820d-f3f6bad02d3c", priority = 20, enabled = false, groups = "UC-002")
    public void onlyTheCodesHashIsKept() {
        throw new AssertionError("about what the database keeps, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "The email is in the language the phone asked in and arabic for any other", testName = "0b5c8555-1bd3-4561-9c89-a62661058d1d", priority = 21, groups = "UC-002")
    public void theEmailIsInTheLanguageThePhoneAskedInAndArabicForAnyOther() {
        final @NotNull Person person = person();
        assertEquals(Emails.templateOf(emailAfterAsking(person.email(), person.email(), "en")), "sign-in-en");
        assertEquals(Emails.templateOf(emailAfterAsking(person.email(), person.email(), "fr")), "sign-in-ar");
        final @NotNull Person weighed = person();
        assertEquals(Emails.templateOf(emailAfterAsking(weighed.email(), weighed.email(), "ar;q=0.2, en;q=0.8")), "sign-in-en");
    }

    @Test(description = "An email names its Resend template and carries the code alone", testName = "2c8d84b3-3acf-488e-b33e-b620d57252d0", priority = 22, groups = "UC-002")
    public void anEmailNamesItsResendTemplateAndCarriesTheCodeAlone() {
        final @NotNull Person person = person();
        final @NotNull String email = emailAfterAsking(person.email(), person.email(), "ar");
        assertEquals(email, "To: " + person.email() + "\nTemplate: sign-in-ar\nPictures: \n\nCODE: " + Emails.codeIn(email) + "\n");
    }

    @Test(description = "Development keeps each email as a file in its folder and sends nothing", testName = "1916d3c7-fb37-4b1c-8c0a-f48554d7039e", priority = 23, groups = "UC-002")
    public void developmentKeepsEachEmailAsAFileInItsFolderAndSendsNothing() {
        final @NotNull Person person = person();
        final @NotNull String email = emailAfterAsking(person.email(), person.email(), "en");
        assertTrue(email.startsWith("To: " + person.email() + "\nTemplate: "), email);
    }

    @Test(description = "The code opens the account whatever the case of the emails letters", testName = "56e4976b-f2e2-4ccf-9e87-6f3b5dc3aaba", priority = 24, groups = "UC-002")
    public void theCodeOpensTheAccountWhateverTheCaseOfTheEmailsLetters() {
        final @NotNull Person person = person();
        for (final @NotNull String login : List.of(person.email().toUpperCase(), " " + person.email() + " ")) {
            final @NotNull String code = Emails.codeIn(emailAfterAsking(person.email(), login, "en"));
            People.finish(login, code).then().statusCode(200).body("userId", equalTo(person.id()));
        }
    }

    @Test(description = "An instance set up for Google offers it and its start sends the browser to Google", testName = "87c88f9f-8902-4cdc-98e0-c6716c59636c", priority = 25, groups = "UC-002")
    public void anInstanceSetUpForGoogleOffersItAndItsStartSendsTheBrowserToGoogle() {
        given(Api.anonymous()).get("/config").then().statusCode(200).body("googleSignIn", equalTo("1"));
        final @NotNull Response started = googleStart(APP, Google.challengeOf(VERIFIER), "ar");
        started.then().statusCode(303);
        final @NotNull String location = started.header("Location");
        assertTrue(location.startsWith(Google.ADDRESS + "/o/oauth2/v2/auth?"), location);
        final @NotNull Map<String, String> asked = Google.queryOf(location);
        assertFalse(asked.get("client_id").isEmpty());
        assertEquals(asked.get("redirect_uri"), Api.URL + "/auth/google/callback");
        assertEquals(asked.get("scope"), "openid email");
        assertEquals(asked.get("code_challenge_method"), "S256");
        assertEquals(asked.get("code_challenge").length(), 43);
        assertNotEquals(asked.get("code_challenge"), Google.challengeOf(VERIFIER), "Google is sent the server's own challenge, never the app's");
        assertEquals(asked.get("hl"), "ar");
        assertFalse(asked.get("state").isEmpty());
    }

    @Test(description = "Google's start refuses an app that is not REDIX or a challenge that is no S256 one", testName = "066d8f47-81d9-44c1-9395-c22700582f7a", priority = 26, groups = "UC-002")
    public void googlesStartRefusesAnAppThatIsNotRedixOrAChallengeThatIsNoS256One() {
        googleStart("com.other.app", Google.challengeOf(VERIFIER), "ar").then().statusCode(400);
        googleStart(APP, "short", "ar").then().statusCode(400);
        googleStart(APP, Google.challengeOf(VERIFIER), "fr").then().statusCode(400);
    }

    @Test(description = "Google's return that no start began has nowhere to go and opens nothing", testName = "2ec708f6-e355-4182-b70a-c11fef2e9ccd", priority = 27, groups = "UC-002")
    public void googlesReturnThatNoStartBeganHasNowhereToGoAndOpensNothing() {
        final @NotNull String page = given(Api.anonymous()).redirects().follow(false).get("/auth/google/callback?code=some-code&state=some-state")
            .then().statusCode(200).extract().asString();
        assertTrue(page.contains(Words.of("ar", "signIn.googleFailed")), page);
        assertFalse(page.contains("signIn.googleOpenApp"), page);
        assertFalse(page.contains("http-equiv"), page);
    }

    @Test(description = "A code the app was not handed opens no session", testName = "70dc8696-9070-495d-adec-7a36f6a45d81", priority = 28, groups = "UC-002")
    public void aCodeTheAppWasNotHandedOpensNoSession() {
        refusedAs(given(Api.anonymous()).body(Map.of("code", "123456", "verifier", VERIFIER, "install", People.INSTALL)).post("/auth/google/finish"), 401, "googleFailed");
    }

    @Test(description = "A Google account signs in the account holding its verified email", testName = "89345b41-c05f-4d6c-a3b7-a2b88a5cd14c", priority = 29, groups = "UC-002")
    public void aGoogleAccountSignsInTheAccountHoldingItsVerifiedEmail() {
        final @NotNull Person person = person();
        final @NotNull Session session = finishGoogle(codeHandedFor(person.email().toUpperCase()), VERIFIER).then().statusCode(200)
            .body("userId", equalTo(person.id())).extract().as(Session.class);
        assertEquals(History.kindsOf(Api.as(session.accessToken())).get(0), "google");
    }

    @Test(description = "A hand-off code opens once and only with the verifier the app began with", testName = "6c5a417d-8e5f-4e14-adb7-db70f6b67cb1", priority = 30, groups = "UC-002")
    public void aHandOffCodeOpensOnceAndOnlyWithTheVerifierTheAppBeganWith() {
        final @NotNull Person person = person();
        final @NotNull String code = codeHandedFor(person.email());
        refusedAs(finishGoogle(code, VERIFIER + "-another-app"), 401, "googleFailed");
        finishGoogle(code, VERIFIER).then().statusCode(200).body("userId", equalTo(person.id()));
        refusedAs(finishGoogle(code, VERIFIER), 401, "googleFailed");
    }

    @Test(description = "A code serves once even when requests carry it at the same moment", testName = "95206271-4669-40de-9d69-f8fd4ae82e55", priority = 31, groups = "UC-002")
    public void aCodeServesOnceEvenWhenRequestsCarryItAtTheSameMoment() throws Exception {
        final @NotNull Person person = person();
        final @NotNull String code = People.codeFor(person.email());
        final @NotNull CountDownLatch ready = new CountDownLatch(1);
        final @NotNull List<Future<Integer>> answers = new ArrayList<>();
        try (final @NotNull ExecutorService five = Executors.newFixedThreadPool(5)) {
            for (int i = 0; i < 5; i++) {
                answers.add(five.submit(() -> {
                    ready.await();
                    return People.finish(person.email(), code).statusCode();
                }));
            }
            ready.countDown();
            final @NotNull List<Integer> statuses = new ArrayList<>();
            for (final @NotNull Future<Integer> answer : answers) {
                statuses.add(answer.get());
            }
            assertEquals(statuses.stream().sorted().toList(), List.of(200, 400, 400, 400, 400), "one session, and four answered as a wrong code");
        }
    }

    @Test(description = "The first user is the admin from configuration who approves projects", testName = "6025b888-ab17-4ba3-9db4-f025e10370b1", priority = 32, groups = "UC-002")
    public void theFirstUserIsTheAdminFromConfigurationWhoApprovesProjects() {
        final @NotNull Session admin = People.admin();
        assertTrue(admin.permissions().contains("approveProjects"), "the admin holds " + admin.permissions());
    }

    @Test(description = "No other route signs anyone in", testName = "de8a5cb4-73b7-4369-80c4-179ebfe7a4da", priority = 33, groups = "UC-002")
    public void noOtherRouteSignsAnyoneIn() {
        final @NotNull Person person = person();
        for (final @NotNull String path : List.of("/auth/sign-in", "/auth/forgot-password", "/auth/reset-with-code", "/auth/change-password", "/users/" + person.id() + "/reset-password",
                "/projects/register")) {
            given(person.asked()).body(Map.of("username", person.email(), "password", "Redix-passw0rd-1")).post(path).then().statusCode(anyOf(equalTo(404), equalTo(405)));
        }
    }

    @Test(description = "A wrong code opens nothing", testName = "20a467ea-4470-4d97-8367-d855eb242aaf", priority = 34, groups = "UC-002")
    public void aWrongCodeOpensNothing() {
        final @NotNull Person person = person();
        final @NotNull String code = People.codeFor(person.email());
        refusedAs(People.finish(person.email(), wrongCode(code)), 400, "codeWrong");
        refusedAs(People.finish(person.email(), ""), 400, "codeWrong");
        People.finish(person.email(), code).then().statusCode(200);
    }

    @Test(description = "An email no account holds becomes one as its code is typed and never before", testName = "05dfabe9-c351-487a-bcd4-aee116d658cb", priority = 35, groups = "UC-002")
    public void anEmailNoAccountHoldsBecomesOneAsItsCodeIsTypedAndNeverBefore() {
        final @NotNull String email = newcomer();
        final @NotNull String code = People.codeFor(email);
        final @NotNull Session session = People.finish(email, code).then().statusCode(200).extract().as(Session.class);
        assertEquals(session.email(), email);
        given(Api.as(session.accessToken())).get("/projects").then().statusCode(200).body("size()", equalTo(0));
    }

    @Test(description = "A code of one email opens no other", testName = "55e74d95-4475-421b-91a7-c333d0d0a953", priority = 36, groups = "UC-002")
    public void aCodeOfOneEmailOpensNoOther() {
        final @NotNull Person person = person();
        final @NotNull Person other = person();
        final @NotNull String code = People.codeFor(person.email());
        final @NotNull String theirs = People.codeFor(other.email());
        if (!code.equals(theirs)) {
            refusedAs(People.finish(other.email(), code), 400, "codeWrong");
        }
        People.finish(other.email(), theirs).then().statusCode(200);
    }

    @Test(description = "A mobile signs in once its account keeps it and its code goes to the email", testName = "bd38ae4b-51a0-4f91-b10c-13257b2ec43b", priority = 37, groups = "UC-002")
    public void aMobileSignsInOnceItsAccountKeepsItAndItsCodeGoesToTheEmail() {
        final @NotNull Person person = person();
        final @NotNull String mobile = "05" + People.tag();
        given(person.asked()).body(Map.of("displayName", "Person", "mobile", mobile)).put("/me").then().statusCode(204);
        final @NotNull String code = Emails.codeIn(emailAfterAsking(person.email(), mobile, "en"));
        People.finish(mobile, code).then().statusCode(200).body("userId", equalTo(person.id())).body("mobile", equalTo(People.kept(mobile)));
    }

    @Test(description = "A mobile no account holds gets no code and makes no account", testName = "6f77e33c-a7be-4a69-afb2-c3838b7a274f", priority = 38, groups = "UC-002")
    public void aMobileNoAccountHoldsGetsNoCodeAndMakesNoAccount() {
        final @NotNull String mobile = "05" + People.tag();
        final int before = Emails.codes();
        askForCode(mobile, "en").then().statusCode(202);
        Emails.settle();
        assertEquals(Emails.codes(), before, "a mobile no account holds is sent nothing");
        refusedAs(People.finish(mobile, "0000"), 400, "codeWrong");
    }

    @Test(description = "Only an email or a mobile asks for a code", testName = "73cade4a-d4c9-415b-a994-fe5d29efc8b8", priority = 39, groups = "UC-002")
    public void onlyAnEmailOrAMobileAsksForACode() {
        for (final @NotNull String login : List.of("", " ", "muteb", "no-at-sign.redix.test", "05-12", "two@@redix.test")) {
            refusedAs(askForCode(login, "en"), 400, "invalidLogin");
        }
    }

    @Test(description = "An email Google proved that no account holds makes its account", testName = "e74ecb12-1a64-4df9-9dc2-c7338ad795ac", priority = 40, groups = "UC-002")
    public void anEmailGoogleProvedThatNoAccountHoldsMakesItsAccount() {
        final @NotNull String email = newcomer();
        final @NotNull String made = finishGoogle(codeHandedFor(email), VERIFIER).then().statusCode(200).extract().path("userId");
        finishGoogle(codeHandedFor(email), VERIFIER).then().statusCode(200).body("userId", equalTo(made));
    }

    @Test(description = "Asking for a code makes no account, so the person added by that email later takes the name typed for them",
            testName = "4f344f2e-84f5-422e-a670-8350f5b2dad4", priority = 41, groups = "UC-002")
    public void askingForACodeMakesNoAccountSoThePersonAddedByThatEmailLaterTakesTheNameTypedForThem() {
        final @NotNull String email = newcomer();
        askForCode(email, "ar").then().statusCode(202);
        final @NotNull NewPerson typed = People.request().email(email).build();
        given(Api.asAdmin()).body(typed).post("/projects/" + Projects.approved() + "/users").then().statusCode(201).body("displayName", equalTo(typed.getDisplayName()))
                .body("mobile", equalTo(People.kept(typed.getMobile())));
    }

    @Test(description = "An install named past 64 characters is refused and one of 64 signs in", testName = "ead8d226-80dd-4a89-8546-5e480c0854f0", priority = 42, groups = "UC-002")
    public void anInstallNamedPast64CharactersIsRefusedAndOneOf64SignsIn() {
        final @NotNull Person person = person();
        final @NotNull String code = People.codeFor(person.email());
        refusedAs(finishOn(person.email(), code, "i".repeat(65)), 400, "badRequest");
        refusedAs(given(Api.anonymous()).body(Map.of("code", "123456", "verifier", VERIFIER, "install", "i".repeat(65))).post("/auth/google/finish"), 400, "badRequest");
        finishOn(person.email(), code, "i".repeat(64)).then().statusCode(200).body("userId", equalTo(person.id()));
    }

    @Test(description = "A sign in request whose body is not JSON is refused", testName = "f6dadb08-bd1f-4ae4-b7b1-a11c98e34fe8", priority = 43, groups = "UC-002")
    public void aSignInRequestWhoseBodyIsNotJsonIsRefused() {
        final @NotNull Person person = person();
        for (final @NotNull String body : List.of("not json", "{\"login\": ")) {
            for (final @NotNull String path : List.of("/auth/sign-in-code", "/auth/sign-in-code/finish", "/auth/refresh", "/auth/google/finish")) {
                refusedAs(given(Api.anonymous()).body(body).post(path), 400, "badRequest");
            }
            refusedAs(given(person.asked()).body(body).post("/auth/biometrics"), 400, "badRequest");
        }
        askForCode(person.email(), "en").then().statusCode(202);
    }

    @Test(description = "A cancel on Google's page, an email Google has not verified or a return replayed hands the app no code",
            testName = "fe973d02-9a71-45b9-8fe7-fb0cd4b501fb", priority = 44, groups = "UC-002")
    public void aCancelOnGooglesPageAnEmailGoogleHasNotVerifiedOrAReturnReplayedHandsTheAppNoCode() {
        Google.cancels();
        assertEquals(googleReturn(VERIFIER).appLink(), APP + ":/google-signed-in");
        Google.choosesUnverified(newcomer());
        assertEquals(googleReturn(VERIFIER).appLink(), APP + ":/google-signed-in");
        Google.chooses(person().email());
        final @NotNull GoogleReturn back = googleReturn(VERIFIER);
        assertTrue(back.appLink().contains("?code="), "the first return hands a code");
        assertEquals(back.appLink(), APP + ":/google-signed-in", "Google trades its code once, so the same return again hands none");
    }

    @Test(description = "The sign-in code is asked for and typed at sign-in-code alone; the old email-code paths answer nothing",
            testName = "dd289854-a4df-49d5-8a36-52e491120c07", priority = 45, groups = "UC-002")
    public void theSignInCodeIsAskedForAndTypedAtSignInCodeAloneTheOldEmailCodePathsAnswerNothing() {
        final @NotNull Person person = person();
        askForCode(person.email(), "en").then().statusCode(202);
        for (final @NotNull String path : List.of("/auth/email-code", "/auth/email-code/finish")) {
            given(Api.anonymous()).body(AskRequest.builder().login(person.email()).build()).post(path).then().statusCode(404);
        }
    }

    @Test(description = "Findings row 688: a renewal whose answer was lost renews again with the token it sent", testName = "fe1b5662-706d-4ad1-924b-f79153c4a949", priority = 46, groups = "UC-002")
    public void aRenewalWhoseAnswerWasLostRenewsAgainWithTheTokenItSent() {
        final @NotNull String sent = People.signIn(person().email()).refreshToken();
        renewed(sent);
        renewed(renewed(sent).refreshToken());
    }
}
