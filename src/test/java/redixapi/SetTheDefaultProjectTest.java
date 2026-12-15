// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.response.Response;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Emails;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class SetTheDefaultProjectTest {
    private static @NotNull Response makeDefault(final @NotNull Person person, final @NotNull String projectId) {
        return given(person.asked()).post("/projects/" + projectId + "/default");
    }

    private static @NotNull String defaultOf(final @NotNull Person person) {
        return People.signIn(person.email()).defaultProjectId();
    }

    /** The email person's account holds, as a member of projectId is listed. */
    private static @NotNull String emailOf(final @NotNull String projectId, final @NotNull Person person) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/users").then().statusCode(200).extract().path("find { it.id == '" + person.id() + "' }.email");
    }

    private static void addExisting(final @NotNull String projectId, final @NotNull Person person) {
        People.addExisting(projectId, person.email()).then().statusCode(201);
    }

    /** The code sent to address once person asks for it, in language. */
    private static @NotNull String confirmationTo(final @NotNull Person person, final @NotNull String address, final @NotNull String language) {
        final @NotNull String last = Emails.last();
        given(person.asked()).header("Accept-Language", language).body(Map.of("email", address)).post("/me/email").then().statusCode(202);
        return Emails.next(address, last);
    }

    private static @NotNull Response confirm(final @NotNull Person person, final @NotNull String address, final @NotNull String code) {
        return given(person.asked()).body(Map.of("email", address, "code", code)).post("/me/email/confirm");
    }

    private static @NotNull String wrongCode(final @NotNull String code) {
        return code.equals("0000") ? "1111" : "0000";
    }

    @Test(description = "A default project is kept for the next session which opens it", testName = "151fc630-8ed4-4bdf-bf43-978cbebcde66", priority = 1, groups = "UC-010")
    public void aDefaultProjectIsKeptForTheNextSessionWhichOpensIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        assertEquals(defaultOf(person), "");
        makeDefault(person, project).then().statusCode(200).body("defaultProjectId", equalTo(project));
        assertEquals(defaultOf(person), project);
    }

    @Test(description = "A default without access is not offered", testName = "c1d4fe96-e1b7-49ef-8022-860e2f118554", priority = 2, groups = "UC-010")
    public void aDefaultWithoutAccessIsNotOffered() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        makeDefault(person, project).then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + person.id() + "/permissions/readProject").then().statusCode(200);
        assertEquals(defaultOf(person), "");
    }

    @Test(description = "A default project he is inactive in is skipped not cleared and comes back when he is active again", testName = "e894067c-3426-434e-be59-681c57e280fc", priority = 3, groups = "UC-010")
    public void aDefaultProjectHeIsInactiveInIsSkippedNotClearedAndComesBackWhenHeIsActiveAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        makeDefault(person, project).then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + person.id() + "/disable").then().statusCode(200);
        assertEquals(defaultOf(person), "");
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + person.id() + "/enable").then().statusCode(200);
        assertEquals(defaultOf(person), project);
    }

    @Test(description = "A project without access cannot be the default", testName = "8945b4db-5bef-4c52-8723-d1a898f72875", priority = 4, groups = "UC-010")
    public void aProjectWithoutAccessCannotBeTheDefault() {
        final @NotNull Person person = People.in(Projects.approved());
        makeDefault(person, Projects.approved()).then().statusCode(403);
        assertEquals(defaultOf(person), "");
    }

    @Test(description = "A waiting project cannot be the default", testName = "b87a89ed-d511-4785-84b5-0460d9c99500", priority = 5, groups = "UC-010")
    public void aWaitingProjectCannotBeTheDefault() {
        final @NotNull Projects.Registered waiting = Projects.waiting();
        given(waiting.asked()).post("/projects/" + waiting.id() + "/default").then().statusCode(403);
        assertEquals(People.signIn(waiting.email()).defaultProjectId(), "");
    }

    @Test(description = "A finished project can be the default", testName = "0cc0f9fb-5307-4daa-9c4e-a4e25d87732a", priority = 6, groups = "UC-010")
    public void aFinishedProjectCanBeTheDefault() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        Projects.close(project);
        makeDefault(person, project).then().statusCode(200);
        assertEquals(defaultOf(person), project);
    }

    @Test(description = "A new default replaces the old", testName = "fc2e9d5a-078f-4d7b-938f-b345e3a7cc51", priority = 7, groups = "UC-010")
    public void aNewDefaultReplacesTheOld() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull Person person = People.in(project);
        addExisting(other, person);
        makeDefault(person, project).then().statusCode(200);
        makeDefault(person, other).then().statusCode(200).body("defaultProjectId", equalTo(other));
        assertEquals(defaultOf(person), other);
    }

    @Test(description = "A default project is a row keyed by its user so a new default changes that row", testName = "69caad81-e233-4f75-83d7-a5f494cc7363", priority = 8, groups = "UC-010")
    public void aDefaultProjectIsARowKeyedByItsUserSoANewDefaultChangesThatRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull Person person = People.in(project);
        addExisting(other, person);
        makeDefault(person, project).then().statusCode(200);
        makeDefault(person, other).then().statusCode(200);
        given(person.asked()).delete("/projects/default").then().statusCode(200).body("defaultProjectId", equalTo(""));
        assertEquals(defaultOf(person), "", "one removal leaves none, so the second default changed the first's row");
    }

    @Test(description = "The database refuses a second default project for one user by its key", testName = "586d8d1b-8b52-4e31-aae8-053dd2f5c102", priority = 9, enabled = false, groups = "UC-010")
    public void theDatabaseRefusesASecondDefaultProjectForOneUserByItsKey() {
        throw new AssertionError("about the table's key, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "User default projects keyed by user_every default stays keyed by its user and its own ID goes", testName = "dcf8aea4-c451-4e82-8e9c-16522ae5cd2c", priority = 10, enabled = false, groups = "UC-010")
    public void userDefaultProjectsKeyedByUserEveryDefaultStaysKeyedByItsUserAndItsOwnIdGoes() {
        throw new AssertionError("about the migration that keyed the table by its user, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "Removing the default leaves none so sign in shows the list", testName = "bb3178b3-fb79-4caa-b09c-ef1886ad7d4e", priority = 11, groups = "UC-010")
    public void removingTheDefaultLeavesNoneSoSignInShowsTheList() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        makeDefault(person, project).then().statusCode(200);
        given(person.asked()).delete("/projects/default").then().statusCode(200).body("defaultProjectId", equalTo(""));
        assertEquals(defaultOf(person), "");
        given(person.asked()).delete("/projects/default").then().statusCode(200);
    }

    @Test(description = "A default is one users alone", testName = "48360c69-1e0d-4980-b5b8-0fc1ce8a32f1", priority = 12, groups = "UC-010")
    public void aDefaultIsOneUsersAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Person other = People.in(project);
        makeDefault(person, project).then().statusCode(200);
        assertEquals(defaultOf(other), "");
        given(other.asked()).delete("/projects/default").then().statusCode(200);
        assertEquals(defaultOf(person), project);
    }

    @Test(description = "A new address holds only once its code is entered and the old one until then", testName = "4143d142-bc3f-449d-ac37-153770dadb1f", priority = 13, groups = "UC-010")
    public void aNewAddressHoldsOnlyOnceItsCodeIsEnteredAndTheOldOneUntilThen() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String address = "new." + person.email();
        final @NotNull String code = Emails.codeIn(confirmationTo(person, address, "en"));
        assertEquals(emailOf(project, person), person.email());
        confirm(person, address, code).then().statusCode(204);
        assertEquals(emailOf(project, person), address);
        assertEquals(People.signIn(address).userId(), person.id());
    }

    @Test(description = "A wrong code leaves the old address", testName = "703e89c7-6f34-464e-8413-5f4db1a1adff", priority = 14, groups = "UC-010")
    public void aWrongCodeLeavesTheOldAddress() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String address = "new." + person.email();
        final @NotNull String code = Emails.codeIn(confirmationTo(person, address, "en"));
        refusedAs(confirm(person, address, wrongCode(code)), 400, "codeWrong");
        refusedAs(confirm(person, address, ""), 400, "codeWrong");
        assertEquals(emailOf(project, person), person.email());
    }

    @Test(description = "A code confirms only the address it was sent to", testName = "bab0a270-9151-4a28-96fc-571f8e3e48b5", priority = 15, groups = "UC-010")
    public void aCodeConfirmsOnlyTheAddressItWasSentTo() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String code = Emails.codeIn(confirmationTo(person, "new." + person.email(), "en"));
        refusedAs(confirm(person, "other." + person.email(), code), 400, "codeWrong");
        assertEquals(emailOf(project, person), person.email());
    }

    @Test(description = "An address another account holds or one not well formed is refused and nothing is sent", testName = "14277f25-6fea-46a5-8322-4b8420c85fb2", priority = 16, groups = "UC-010")
    public void anAddressAnotherAccountHoldsOrOneNotWellFormedIsRefusedAndNothingIsSent() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Person other = People.in(project);
        final @NotNull String last = Emails.last();
        refusedAs(given(person.asked()).body(Map.of("email", other.email().toUpperCase())).post("/me/email"), 409, "emailTaken");
        refusedAs(given(person.asked()).body(Map.of("email", "not-an-email")).post("/me/email"), 400, "emailInvalid");
        Emails.settle();
        assertEquals(Emails.codesTo(other.email(), last).size(), 0);
        assertEquals(Emails.codesTo("not-an-email", "").size(), 0);
    }

    @Test(description = "An address another account took before its code was entered is refused", testName = "06b2739c-5547-4294-a137-96efddea494a", priority = 17, groups = "UC-010")
    public void anAddressAnotherAccountTookBeforeItsCodeWasEnteredIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Person other = People.in(project);
        final @NotNull String address = "wanted." + person.email();
        final @NotNull String code = Emails.codeIn(confirmationTo(person, address, "en"));
        given(Api.asAdmin()).body(Map.of("displayName", "Other", "mobile", "", "email", address)).put("/users/" + other.id()).then().statusCode(200);
        refusedAs(confirm(person, address, code), 409, "emailTaken");
        assertEquals(emailOf(project, person), person.email());
    }

    @Test(description = "The confirmation is in the language the phone asked in", testName = "df70aa4e-0cbf-420b-9137-3aa6a34da08e", priority = 18, groups = "UC-010")
    public void theConfirmationIsInTheLanguageThePhoneAskedIn() {
        final @NotNull Person english = People.in(Projects.approved());
        assertEquals(Emails.templateOf(confirmationTo(english, "new." + english.email(), "en")), "confirm-en");
        final @NotNull Person arabic = People.in(Projects.approved());
        assertEquals(Emails.templateOf(confirmationTo(arabic, "new." + arabic.email(), "ar")), "confirm-ar");
    }

    @Test(description = "A confirmed address is in the history by the person with the old and the new", testName = "df8eaa6b-82a4-4356-82c5-49f4d34dc24e", priority = 19, groups = "UC-010")
    public void aConfirmedAddressIsInTheHistoryByThePersonWithTheOldAndTheNew() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String address = "confirmed" + UUID.randomUUID().toString().substring(0, 6) + "@redix.test";
        confirm(person, address, Emails.codeIn(confirmationTo(person, address, "en"))).then().statusCode(204);
        final @NotNull Map<String, Object> line = History.mine(person.asked()).get(0);
        assertEquals(line.get("kind"), "changed");
        assertEquals(line.get("by"), History.nameOf(project, person.id()));
        assertTrue(line.get("about").toString().contains(address), line.toString());
    }

    @Test(description = "A person keeps their own name and mobile and a mobile another account holds is refused", testName = "66034773-322e-4493-94e5-1e75ec499379", priority = 20, groups = "UC-010")
    public void aPersonKeepsTheirOwnNameAndMobileAndAMobileAnotherAccountHoldsIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String mobile = "05" + People.tag();
        given(person.asked()).body(Map.of("displayName", "Own Name", "mobile", mobile)).put("/me").then().statusCode(204);
        assertEquals(History.nameOf(project, person.id()), "Own Name");
        final @NotNull Person other = People.in(project);
        refusedAs(given(other.asked()).body(Map.of("displayName", "Other", "mobile", mobile)).put("/me"), 409, "mobileTaken");
        refusedAs(given(other.asked()).body(Map.of("displayName", "n".repeat(101), "mobile", "")).put("/me"), 400, "invalidName");
        given(other.asked()).body(Map.of("displayName", "", "mobile", "")).put("/me").then().statusCode(204);
    }

    @Test(description = "A confirmed address signs its person out of every other device", testName = "5659c4c5-e99d-428c-94d2-7eaa7f7d6223", priority = 21, groups = "UC-010")
    public void aConfirmedAddressSignsItsPersonOutOfEveryOtherDevice() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String other = People.signIn(person.email()).accessToken();
        final @NotNull String address = "new." + person.email();
        confirm(person, address, Emails.codeIn(confirmationTo(person, address, "en"))).then().statusCode(204);
        given(person.asked()).get("/projects").then().statusCode(200);
        given(Api.as(other)).get("/projects").then().statusCode(401);
    }

    @Test(description = "A confirmation asked in a language REDIX does not speak is in Arabic", testName = "1ce4cbc5-7cc2-44c0-9b97-2ce3b9425e8c", priority = 22, groups = "UC-010")
    public void aConfirmationAskedInALanguageRedixDoesNotSpeakIsInArabic() {
        final @NotNull Person person = People.in(Projects.approved());
        assertEquals(Emails.templateOf(confirmationTo(person, "new." + person.email(), "fr")), "confirm-ar");
    }

    @Test(description = "A project the person is not in cannot be their default", testName = "56509789-be1b-42de-9393-2afb49030637", priority = 23, groups = "UC-010")
    public void aProjectThePersonIsNotInCannotBeTheirDefault() {
        given(Api.asAdmin()).post("/projects/" + UUID.randomUUID() + "/default").then().statusCode(403);
    }
}
