// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import redix.model.auth.SignInRequest;
import redix.model.users.NewPerson;
import redix.support.Api;
import redix.support.Emails;
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.Words;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/**
 * UC-077, redix-api #124: each notification the bell tells is mailed to its person after the change that told it commits, when they keep its
 * kind on: the welcome and an entry waiting until turned off, every other kind once turned on; to an address no code or Google ever reached,
 * the welcome alone. The Dev server keeps each mail in its folder (Emails).
 */
public class EmailTheNoticesTest {
    private static final @NotNull List<String> KINDS = List.of("entrySubmitted", "entryApproved", "entryRejected", "projectApproved", "projectRejected",
            "permissionRequested", "permissionRequestApproved", "permissionRequestRejected", "joinRequested", "joinRequestApproved", "joinRequestRejected",
            "addedToProject", "projectRegistered");

    private static String project, second;

    /** The bell's rows of kind for as, newest first. */
    private static @NotNull List<Map<String, Object>> toldOf(final @NotNull RequestSpecification as, final @NotNull String kind) {
        return given(as).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.kind == '" + kind + "' }");
    }

    /** Keeps the email choice of whoever as is signed in as for each kind named, true or false. */
    private static void choose(final @NotNull RequestSpecification as, final @NotNull Map<String, Boolean> byEmail) {
        final @NotNull List<Map<String, Object>> kinds = byEmail.entrySet().stream().map(chosen -> Map.<String, Object>of("kind", chosen.getKey(), "byEmail", chosen.getValue())).toList();
        given(as).body(Map.of("kinds", kinds)).put("/me/emails").then().statusCode(204);
    }

    /** Signs email in again, asking in language: the person's emails' language from then on (D6). */
    private static @NotNull Person signedInIn(final @NotNull Person person, final @NotNull String language) {
        final @NotNull String code = People.codeFor(person.email());
        final @NotNull String token = given(Api.anonymous()).header("Accept-Language", language)
                .body(SignInRequest.builder().login(person.email()).install(People.INSTALL).code(code).build()).post("/auth/sign-in-code/finish")
                .then().statusCode(200).extract().path("accessToken");
        return new Person(person.id(), person.email(), token);
    }

    @BeforeClass(alwaysRun = true)
    public void arrange() {
        project = Projects.approved();
        second = Projects.approved();
    }

    @Test(description = "UC-077 R3, R5: a person added to a project is mailed the bell's welcome, naming the project and linking the notification, even before their first sign-in", testName = "7d34cc8b-3063-4d54-82af-b228797aee34", priority = 1, groups = "UC-077")
    public void aPersonAddedToAProjectIsEmailedEvenBeforeTheyFirstSignIn() {
        final @NotNull NewPerson typed = People.request().build();
        final @NotNull String last = Emails.last();
        given(Api.asAdmin()).body(typed).post("/projects/" + project + "/users").then().statusCode(201);
        final @NotNull String welcome = Emails.nextNotice(typed.getEmail(), last);

        final @NotNull Map<String, Object> told = toldOf(Api.as(People.signIn(typed.getEmail()).accessToken()), "addedToProject").getFirst();
        assertEquals(Emails.templateOf(welcome), "welcome-ar");
        assertEquals(Emails.variable(welcome, "TITLE"), told.get("projectName"));
        assertEquals(Emails.variable(welcome, "TEXT"), Words.of("ar", "notifications.addedToProjectEmail"));
        assertTrue(Emails.variable(welcome, "LINK").endsWith("/notification/" + told.get("id") + "/open"), Emails.variable(welcome, "LINK"));
    }

    @Test(description = "UC-077 R7: the welcome carries the server's web address, each store's page and the stores' badges; a store not set opens the web", testName = "39552d48-b357-4144-b4a5-e9aa0b9143ae", priority = 8, groups = "UC-077")
    public void theWelcomeCarriesTheServersLinksAndTheStoresBadges() {
        final @NotNull NewPerson typed = People.request().build();
        final @NotNull String last = Emails.last();
        given(Api.asAdmin()).body(typed).post("/projects/" + project + "/users").then().statusCode(201);
        final @NotNull String welcome = Emails.nextNotice(typed.getEmail(), last);

        final @NotNull String link = Emails.variable(welcome, "LINK"), web = link.substring(0, link.indexOf("/notification/"));
        assertEquals(Emails.variable(welcome, "WEB"), web);
        assertTrue(Emails.variable(welcome, "ANDROID").startsWith("https://play.google.com/"), "dev gives Google Play's page: " + Emails.variable(welcome, "ANDROID"));
        assertEquals(Emails.variable(welcome, "IPHONE"), web, "dev gives no App Store page, so the badge opens the web");
        assertEquals(Emails.variable(welcome, "HUAWEI"), web, "dev gives no AppGallery page, so the badge opens the web");
        assertEquals(Emails.picturesOf(welcome), "app-store, google-play");
    }

    @Test(description = "UC-077 R1, R2: every kind the bell tells can be mailed, the welcome and an entry waiting on until turned off, every other kind once turned on (the owner, 28 Dec 2026)", testName = "4056970f-fefc-435d-a377-4008287946bb", priority = 3, groups = "UC-077")
    public void everyKindTheBellTellsCanBeEmailedTheWelcomeAndAnEntryWaitingUntilTurnedOff() {
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull JsonPath choices = given(decider.asked()).get("/me/emails").then().statusCode(200).extract().jsonPath();
        assertEquals(choices.getList("kinds.kind"), KINDS);
        assertEquals(choices.getList("kinds.findAll { it.byEmail }.kind"), List.of("entrySubmitted", "addedToProject"));
        assertTrue(choices.getBoolean("isProven"), "a code to the email signed them in");

        final @NotNull String last = Emails.last();
        final @NotNull String waiting = Entries.waiting(project);
        assertEquals(Emails.variable(Emails.nextNotice(decider.email(), last), "TEXT"), Words.ofEntry("ar", "entrySubmitted", Entries.read(project, waiting).getInt("entry.number")),
                "an entry waiting is mailed to a decider who never chose, named by its number");

        choose(decider.asked(), Map.of("entrySubmitted", false));
        assertEquals(given(decider.asked()).get("/me/emails").then().statusCode(200).extract().jsonPath().getList("kinds.findAll { it.byEmail }.kind"), List.of("addedToProject"));
        final @NotNull String turnedOff = Emails.last();
        Entries.waiting(project);
        Emails.settle();
        assertEquals(Emails.noticesTo(decider.email(), turnedOff), List.of(), "an entry waiting turned off stays off");
    }

    @Test(description = "UC-077 R2: each person's choices are kept, a kind turned off mails nothing, and a kind that is not one is refused unknownKind", testName = "7d75993b-ea0e-4601-b2c6-0aa376b62678", priority = 4, groups = "UC-077")
    public void eachPersonsEmailChoicesAreKeptAndAKindTurnedOffSendsNothing() {
        final @NotNull Person person = People.in(project);
        choose(person.asked(), Map.of("addedToProject", false, "entryApproved", true));
        final @NotNull JsonPath choices = given(person.asked()).get("/me/emails").then().statusCode(200).extract().jsonPath();
        assertEquals(choices.getList("kinds.findAll { it.byEmail }.kind"), List.of("entrySubmitted", "entryApproved"), "an entry waiting stays on, as it never was chosen");

        final @NotNull String last = Emails.last();
        People.addExisting(second, person.email()).then().statusCode(201);
        Emails.settle();
        assertEquals(toldOf(person.asked(), "addedToProject").size(), 2, "the bell welcomes them to the second project too");
        assertEquals(Emails.noticesTo(person.email(), last), List.of(), "the welcome turned off mails nothing");

        refusedAs(given(person.asked()).body(Map.of("kinds", List.of(Map.of("kind", "notAKind", "byEmail", true)))).put("/me/emails"), 400, "unknownKind");
    }

    @Test(description = "UC-077 R4: an address no code ever reached is mailed the welcome alone, and every kind chosen once a code signs it in", testName = "535fd35b-2c18-4228-8043-172353e5bf5e", priority = 5, groups = "UC-077")
    public void anAddressNeverSignedInWithGetsTheWelcomeAlone() {
        final @NotNull NewPerson typed = People.request("approveEntries").build();
        final @NotNull Person person = People.in(project, typed);
        choose(person.asked(), Map.of("entrySubmitted", true));
        final @NotNull String typedAgain = "again." + typed.getEmail();
        given(Api.asAdmin()).body(Map.of("displayName", typed.getDisplayName(), "mobile", typed.getMobile(), "email", typedAgain)).put("/users/" + person.id())
                .then().statusCode(200);

        final @NotNull String last = Emails.last();
        Entries.waiting(project);
        People.addExisting(second, typedAgain).then().statusCode(201);
        final @NotNull String welcome = Emails.nextNotice(typedAgain, last);
        Emails.settle();
        assertEquals(Emails.noticesTo(typedAgain, last), List.of(welcome), "the address another person typed is mailed the welcome alone");
        assertEquals(Emails.variable(welcome, "TEXT"), Words.of("ar", "notifications.addedToProjectEmail"));

        People.signIn(typedAgain);
        final @NotNull String proven = Emails.last();
        final @NotNull String waiting = Entries.waiting(project);
        assertEquals(Emails.variable(Emails.nextNotice(typedAgain, proven), "TEXT"), Words.ofEntry("ar", "entrySubmitted", Entries.read(project, waiting).getInt("entry.number")));
    }

    @Test(description = "UC-077 R1: a change refused tells nobody and mails nothing", testName = "47778002-9be9-4ec9-af10-cdf6816fa109", priority = 6, groups = "UC-077")
    public void aRefusedChangeEmailsNothing() {
        final @NotNull Person person = People.in(project);
        final @NotNull String last = Emails.last();
        refusedAs(People.addExisting(project, person.email()), 409, "alreadyInProject");
        Emails.settle();
        assertEquals(Emails.noticesTo(person.email(), last), List.of());
    }

    @Test(description = "UC-077 R5: a notice is mailed in the language its person last signed in with", testName = "1b2335df-755a-46c6-9a80-a64d593c77b0", priority = 7, groups = "UC-077")
    public void theEmailIsInTheLanguageThePersonLastSignedInWith() {
        final @NotNull Person person = signedInIn(People.in(project), "en");
        final @NotNull String english = Emails.last();
        People.addExisting(second, person.email()).then().statusCode(201);
        final @NotNull String welcome = Emails.nextNotice(person.email(), english);
        assertEquals(Emails.templateOf(welcome), "welcome-en");
        assertEquals(Emails.variable(welcome, "TEXT"), Words.of("en", "notifications.addedToProjectEmail"));

        signedInIn(person, "ar");
        final @NotNull String arabic = Emails.last();
        People.addExisting(Projects.approved(), person.email()).then().statusCode(201);
        assertEquals(Emails.templateOf(Emails.nextNotice(person.email(), arabic)), "welcome-ar");
    }

    @Test(description = "UC-077 R5: a rejected request to join is emailed titled REDIX, the project it asked for left unnamed (the owner, 28 Dec 2026)", testName = "5baf95f8-c4c1-4dcb-b531-3df68c89b231", priority = 8, groups = "UC-077")
    public void aRejectedRequestToJoinIsEmailedTitledRedix() {
        final @NotNull Registered person = Projects.newcomer();
        choose(person.asked(), Map.of("joinRequestRejected", true));
        final @NotNull String request = given(person.asked()).body(Map.of("projectId", project)).post("/join-requests").then().statusCode(201).extract().path("id");
        final @NotNull String last = Emails.last();
        given(Api.asAdmin()).body(Map.of("reason", "We are full")).post("/projects/" + project + "/join-requests/" + request + "/reject").then().statusCode(200);
        final @NotNull String rejected = Emails.nextNotice(person.email(), last);
        assertEquals(Emails.variable(rejected, "TITLE"), Words.of("ar", "app.title"));
        assertEquals(Emails.variable(rejected, "TEXT"), Words.of("ar", "notifications.joinRequestRejected"));
    }
    @Test(description = "UC-077 R3: the welcome email tells the newcomer how to sign in, which the bell's welcome leaves out, saying only that they were added (the owner, 28 Dec 2026)", testName = "effc4c98-5cb5-42b9-a9a6-373b82927072", priority = 9, groups = "UC-077")
    public void theWelcomeEmailTellsHowToSignInAndTheBellOnlyThatThePersonWasAdded() {
        final @NotNull NewPerson typed = People.request().build();
        final @NotNull String last = Emails.last();
        given(Api.asAdmin()).body(typed).post("/projects/" + project + "/users").then().statusCode(201);
        final @NotNull String welcome = Emails.nextNotice(typed.getEmail(), last);
        assertEquals(Emails.variable(welcome, "TEXT"), Words.of("ar", "notifications.addedToProjectEmail"));
        assertNotEquals(Emails.variable(welcome, "TEXT"), Words.of("ar", "notifications.addedToProject"), "the email says only what the bell says");
        assertEquals(Words.of("en", "notifications.addedToProject"), "You were added to this project");
    }
}
