// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.Push;
import redix.support.Push.Pushed;
import redix.support.Words;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/**
 * UC-036, redix-api #53: each notification the bell tells is pushed to its person's signed-in phones once the change that told it commits, through the
 * service each phone keeps its token with, Firebase Cloud Messaging or Huawei Push Kit: the project's name as its title, the bell's words in the
 * phone's app's language as its text, and the bell row as its data. The dev pushes to the stand-in, never to Google or Huawei (Push).
 */
public class PushNotificationsTest {
    private static String project;

    /** What keeping token, through service, as the push token of the phone as is signed in on, its app in language, answers. */
    private static @NotNull Response keep(final @NotNull RequestSpecification as, final @NotNull String service, final @NotNull String token, final @NotNull String language) {
        return given(as).header("Accept-Language", language).body(Map.of("service", service, "token", token)).put("/me/push");
    }

    /** Keeps token, through Firebase, as the push token of the phone as is signed in on, its app in Arabic. */
    private static void kept(final @NotNull RequestSpecification as, final @NotNull String token) {
        keep(as, "firebase", token, "ar").then().statusCode(204);
    }

    /** person, signed in on a phone of their own besides the one they already are. */
    private static @NotNull RequestSpecification anotherPhoneOf(final @NotNull Person person) {
        return Api.as(People.signIn(person.email()).accessToken());
    }

    /** The id of the welcome as's person got on joining the project, the newest row the bell held when the case began: a push of it may come late. */
    private static @NotNull String welcomeOf(final @NotNull RequestSpecification as) {
        return String.valueOf(newestOf(as, "addedToProject").get("id"));
    }

    /** The bell's newest row of kind for as. */
    private static @NotNull Map<String, Object> newestOf(final @NotNull RequestSpecification as, final @NotNull String kind) {
        return given(as).get("/notifications").then().statusCode(200).extract().jsonPath().<Map<String, Object>>getList("findAll { it.kind == '" + kind + "' }").getFirst();
    }

    @BeforeClass(alwaysRun = true)
    public void arrange() {
        project = Projects.approved();
    }

    @Test(description = "UC-036 R1, R5: an entry sent is pushed to whoever decides it, the project's name its title, the bell's words its text, the bell row its data", testName = "e592b61a-2bc8-4383-8345-f8c8bb27da2c", priority = 1, groups = "UC-036")
    public void anEntrySentIsPushedToWhoeverDecidesIt() {
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String token = Push.token();
        kept(decider.asked(), token);

        final @NotNull String entry = Entries.waiting(project);
        final @NotNull Pushed pushed = Push.next(token, welcomeOf(decider.asked()));
        final @NotNull Map<String, Object> told = newestOf(decider.asked(), "entrySubmitted");
        assertEquals(pushed.service(), "firebase");
        assertEquals(pushed.title(), told.get("projectName"));
        assertEquals(pushed.text(), Words.ofEntry("ar", "entrySubmitted", told.get("entryNumber")));
        assertEquals(pushed.row(), told, "the bell row itself, which tapping opens");
        assertEquals(told.get("entryId"), entry);
    }

    @Test(description = "UC-036 R1, R2: an entry approved or rejected is pushed to whoever recorded it, through Huawei Push Kit for a phone without Google's services", testName = "a0ccf370-f84d-4554-a01e-2efee5abc357", priority = 2, groups = "UC-036")
    public void aDecisionIsPushedToWhoeverRecordedTheEntry() {
        final @NotNull Person recorder = People.in(project, "recordEntries", "sendEntries", "chargeAnyAccount");
        final @NotNull String token = Push.token();
        keep(recorder.asked(), "huawei", token, "en").then().statusCode(204);
        final @NotNull String welcome = welcomeOf(recorder.asked());
        final @NotNull List<String> entries = List.of(Entries.draft(project, recorder.asked()), Entries.draft(project, recorder.asked()));
        for (final @NotNull String entry : entries) {
            given(recorder.asked()).post("/projects/" + project + "/entries/" + entry + "/submit").then().statusCode(200);
        }

        Entries.approve(project, entries.getFirst());
        final @NotNull Pushed approved = Push.next(token, welcome);
        assertEquals(approved.service(), "huawei");
        assertEquals(approved.text(), Words.ofEntry("en", "entryApproved", approved.row().get("entryNumber")));
        assertEquals(approved.row().get("entryId"), entries.getFirst());

        given(Api.asAdmin()).body(Map.of("reason", "duplicate invoice")).post("/projects/" + project + "/entries/" + entries.getLast() + "/reject").then().statusCode(200);
        final @NotNull Pushed rejected = Push.next(token, welcome);
        assertEquals(rejected.text(), Words.ofEntry("en", "entryRejected", rejected.row().get("entryNumber")));
        assertEquals(rejected.row().get("entryId"), entries.getLast());
    }

    @Test(description = "UC-036 R5: each phone is pushed in the language its app is set to, Arabic for one the words do not hold", testName = "3687b8de-f555-4aeb-bbeb-6b9c304216f0", priority = 3, groups = "UC-036")
    public void eachPhoneIsPushedInItsAppsLanguage() {
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String arabic = Push.token(), english = Push.token(), french = Push.token();
        kept(decider.asked(), arabic);
        keep(anotherPhoneOf(decider), "firebase", english, "en").then().statusCode(204);
        keep(anotherPhoneOf(decider), "firebase", french, "fr").then().statusCode(204);
        final @NotNull String welcome = welcomeOf(decider.asked());

        Entries.waiting(project);
        final @NotNull Pushed inArabic = Push.next(arabic, welcome);
        assertEquals(inArabic.text(), Words.ofEntry("ar", "entrySubmitted", inArabic.row().get("entryNumber")));
        assertEquals(Push.next(english, welcome).text(), Words.ofEntry("en", "entrySubmitted", inArabic.row().get("entryNumber")));
        assertEquals(Push.next(french, welcome).text(), Words.ofEntry("ar", "entrySubmitted", inArabic.row().get("entryNumber")));
    }

    @Test(description = "UC-036 R4: a phone signed out is pushed nothing, and the person's other phones still are", testName = "2699ecd1-2a2b-45c7-bd0b-87b9feb003c3", priority = 4, groups = "UC-036")
    public void aPhoneSignedOutIsPushedNothing() {
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String signedOut = Push.token(), signedIn = Push.token();
        kept(decider.asked(), signedOut);
        kept(anotherPhoneOf(decider), signedIn);
        final @NotNull String welcome = welcomeOf(decider.asked());
        given(decider.asked()).post("/auth/sign-out").then().statusCode(204);

        Entries.waiting(project);
        assertEquals(Push.next(signedIn, welcome).row().get("kind"), "entrySubmitted");
        assertTrue(Push.nothingTo(signedOut, welcome), "the phone signed out");
    }

    @Test(description = "UC-036 R6: a token its service calls gone is forgotten, and the person's other phones are pushed all the same", testName = "83915ea9-5d58-433e-956a-9f7bd663e523", priority = 5, groups = "UC-036")
    public void aTokenItsServiceCallsGoneIsForgotten() {
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String gone = Push.goneToken(), working = Push.token();
        kept(decider.asked(), gone);
        kept(anotherPhoneOf(decider), working);
        final @NotNull String welcome = welcomeOf(decider.asked());

        Entries.waiting(project);
        Push.next(working, welcome);
        assertEquals(Push.askedFor(gone), 1);
        Entries.waiting(project);
        Push.next(working, welcome);
        assertEquals(Push.askedFor(gone), 1, "forgotten once its service called it gone");
    }

    @Test(description = "UC-036 R2: every kind the bell tells is pushed, a person added to a project told so on their phone; a token kept again by another person's phone moves to it", testName = "7fd7795e-1c06-4b2f-b6c8-fece9c458aa3", priority = 6, groups = "UC-036")
    public void aTokenMovesToThePhoneThatKeepsItLast() {
        final @NotNull Person first = People.in(project), second = People.in(project);
        final @NotNull String token = Push.token();
        kept(first.asked(), token);
        kept(second.asked(), token);
        final @NotNull String joined = welcomeOf(second.asked());

        People.addExisting(Projects.approved(), first.email()).then().statusCode(201);
        assertTrue(Push.nothingTo(token, joined), "the phone that kept the token first no longer holds it");
        People.addExisting(Projects.approved(), second.email()).then().statusCode(201);
        final @NotNull Pushed welcome = Push.next(token, joined);
        assertEquals(welcome.row().get("kind"), "addedToProject");
        assertEquals(welcome.text(), Words.of("ar", "notifications.addedToProject"));
        assertNotEquals(welcome.text(), Words.of("ar", "notifications.addedToProjectEmail"), "the phone shows the email's long welcome (the owner, 28 Dec 2026)");
    }

    @Test(description = "UC-036 R3: a change refused tells nobody and pushes nothing", testName = "44d66e7a-c37d-437d-9bd2-9f52fdb16bd5", priority = 7, groups = "UC-036")
    public void aRefusedChangePushesNothing() {
        final @NotNull Person person = People.in(project);
        final @NotNull String token = Push.token();
        kept(person.asked(), token);
        final @NotNull String welcome = welcomeOf(person.asked());

        refusedAs(People.addExisting(project, person.email()), 409, "alreadyInProject");
        assertTrue(Push.nothingTo(token, welcome));
    }

    @Test(description = "UC-036: a push token is kept only for a signed-in phone, through firebase or huawei, of 1 to 4,096 characters", testName = "73d6d6d1-2d22-422e-9713-2b2d36cea54b", priority = 8, groups = "UC-036")
    public void aPushTokenIsRefusedWhenItsServiceOrItsTokenIsNotOne() {
        final @NotNull RequestSpecification phone = People.in(project).asked();
        refusedAs(keep(phone, "apple", Push.token(), "ar"), 400, "invalidPushService");
        refusedAs(keep(phone, "firebase", "", "ar"), 400, "invalidPushToken");
        refusedAs(keep(phone, "firebase", "x".repeat(4097), "ar"), 400, "invalidPushToken");
        keep(phone, "huawei", "y".repeat(4096), "ar").then().statusCode(204);
        given(Api.anonymous()).body(Map.of("service", "firebase", "token", Push.token())).put("/me/push").then().statusCode(401);
    }

    @Test(description = "UC-036 R9: a push through Huawei Push Kit is sent as an important work notice, for its banner; one through Firebase carries none of Push Kit's fields", testName = "cf071168-ff77-43b0-9ae5-1304bff6c63d", priority = 9, groups = "UC-036")
    public void aHuaweiPushIsSentAsAnImportantWorkNotice() {
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String huawei = Push.token(), firebase = Push.token();
        keep(decider.asked(), "huawei", huawei, "en").then().statusCode(204);
        kept(anotherPhoneOf(decider), firebase);
        final @NotNull String welcome = welcomeOf(decider.asked());

        Entries.waiting(project);
        final @NotNull Map<?, ?> android = (Map<?, ?>) Push.next(huawei, welcome).message().get("android");
        assertEquals(android.get("category"), "WORK");
        assertEquals(((Map<?, ?>) android.get("notification")).get("importance"), "NORMAL");
        assertEquals(Push.next(firebase, welcome).message().get("android"), Map.of("priority", "HIGH"), "Firebase refuses a field it does not know");
    }

    @Test(description = "UC-036 R5: a rejected request to join is pushed titled REDIX, the project it asked for left unnamed (the owner, 28 Dec 2026)", testName = "70f3158f-27a7-4d90-b5c2-fb2cdf5e90b1", priority = 10, groups = "UC-036")
    public void aRejectedRequestToJoinIsPushedTitledRedix() {
        final @NotNull Registered person = Projects.newcomer();
        final @NotNull String token = Push.token();
        keep(person.asked(), "firebase", token, "en").then().statusCode(204);
        final @NotNull String request = given(person.asked()).body(Map.of("projectId", project)).post("/join-requests").then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).body(Map.of("reason", "We are full")).post("/projects/" + project + "/join-requests/" + request + "/reject").then().statusCode(200);
        final @NotNull Pushed rejected = Push.next(token, "");
        assertEquals(rejected.title(), Words.of("en", "app.title"));
        assertEquals(rejected.text(), Words.of("en", "notifications.joinRequestRejected"));
        assertEquals(rejected.row().get("projectName"), "");
    }

    @Test(description = "UC-036 R5: a request to join let in is pushed titled its project's name, not REDIX", testName = "f2b5d50b-bd78-4472-bb5b-7f01f779a3be", priority = 11, groups = "UC-036")
    public void aRequestToJoinLetInIsPushedTitledItsProject() {
        final @NotNull Registered person = Projects.newcomer();
        final @NotNull String token = Push.token();
        keep(person.asked(), "firebase", token, "en").then().statusCode(204);
        final @NotNull String request = given(person.asked()).body(Map.of("projectId", project)).post("/join-requests").then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).body(Map.of()).post("/projects/" + project + "/join-requests/" + request + "/approve").then().statusCode(200);
        final @NotNull Pushed approved = Push.next(token, "");
        assertEquals(approved.text(), Words.of("en", "notifications.joinRequestApproved"));
        assertEquals(approved.title(), approved.row().get("projectName"));
        assertNotEquals(approved.title(), Words.of("en", "app.title"));
    }
    @Test(description = "UC-036 R5: a notice about an entry names the entry by its number on the phone, never its amount, which a lock screen would show (the owner, 28 Dec 2026)", testName = "19093e9b-0dc1-4732-974c-1180805015b5", priority = 12, groups = "UC-036")
    public void aNoticeAboutAnEntryNamesItsNumberNeverItsAmount() {
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String token = Push.token();
        kept(decider.asked(), token);

        final @NotNull String entry = Entries.waiting(project);
        final @NotNull Pushed pushed = Push.next(token, welcomeOf(decider.asked()));
        final @NotNull JsonPath recorded = given(Api.asAdmin()).get("/projects/" + project + "/entries/" + entry).then().statusCode(200).extract().jsonPath();
        assertEquals(pushed.row().get("entryNumber"), recorded.getInt("entry.number"));
        assertTrue(pushed.text().contains(String.valueOf(recorded.getInt("entry.number"))), pushed.text());
        assertFalse(pushed.text().contains(recorded.getString("entry.amount")), "the phone shows the entry's amount");
    }

    @Test(description = "UC-036 R5: a notice about no entry names no number", testName = "c018d2d1-6330-4937-bc08-d13b1c742003", priority = 13, groups = "UC-036")
    public void aNoticeAboutNoEntryNamesNoNumber() {
        final @NotNull Person newcomer = People.in(project);
        final @NotNull String token = Push.token();
        kept(newcomer.asked(), token);
        final @NotNull String joined = welcomeOf(newcomer.asked());

        People.addExisting(Projects.approved(), newcomer.email()).then().statusCode(201);
        final @NotNull Pushed welcome = Push.next(token, joined);
        assertEquals(welcome.row().get("entryNumber"), 0);
        assertEquals(welcome.text(), Words.of("ar", "notifications.addedToProject"));
    }
}
