// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

// written by pi agent (redix-api code review follow-up).
package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;

public class TellPeopleWhatHappenedTest {
    private static @NotNull JsonPath told(final @NotNull RequestSpecification as) {
        return given(as).get("/notifications").then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull List<String> kindsAbout(final @NotNull RequestSpecification as, final @NotNull String entryId) {
        return told(as).getList("findAll { it.entryId == '" + entryId + "' }.kind");
    }

    private static @NotNull Person author(final @NotNull String projectId) {
        return People.in(projectId, "recordEntries", "sendEntries", "chargeAnyAccount", "deleteEntries");
    }

    private static @NotNull String sentBy(final @NotNull Person author, final @NotNull String projectId) {
        final @NotNull String entry = Entries.draft(projectId, author.asked());
        given(author.asked()).post("/projects/" + projectId + "/entries/" + entry + "/submit").then().statusCode(200);
        return entry;
    }

    @Test(description = "Sending an entry tells whoever decides and not who sent it", testName = "7af8f836-4eff-4582-97f4-7a3b3d8f7bed", priority = 1, groups = "UC-036")
    public void sendingAnEntryTellsWhoeverDecidesAndNotWhoSentIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull Person author = author(project);
        final @NotNull String entry = sentBy(author, project);
        assertEquals(kindsAbout(decider.asked(), entry), List.of("entrySubmitted"));
        assertEquals(kindsAbout(author.asked(), entry), List.of());
        assertEquals(kindsAbout(People.in(project).asked(), entry), List.of());
    }

    @Test(description = "Saving a draft tells nobody", testName = "03a2976b-9088-40d8-9882-fc6119996988", priority = 2, groups = "UC-036")
    public void savingADraftTellsNobody() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String draft = Entries.draft(project, author(project).asked());
        assertEquals(kindsAbout(decider.asked(), draft), List.of());
    }

    @Test(description = "Sending a draft later tells whoever decides", testName = "6581c63a-09ae-471a-bc73-fae5e098018b", priority = 3, groups = "UC-036")
    public void sendingADraftLaterTellsWhoeverDecides() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull Person author = author(project);
        final @NotNull String draft = Entries.draft(project, author.asked());
        given(author.asked()).post("/projects/" + project + "/entries/" + draft + "/submit").then().statusCode(200);
        assertEquals(kindsAbout(decider.asked(), draft), List.of("entrySubmitted"));
    }

    @Test(description = "Approving tells its author", testName = "d5ff00b0-6fb9-4d06-a37c-d1782a1d4672", priority = 4, groups = "UC-036")
    public void approvingTellsItsAuthor() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = author(project);
        final @NotNull String entry = sentBy(author, project);
        Entries.approve(project, entry);
        assertEquals(kindsAbout(author.asked(), entry), List.of("entryApproved"));
    }

    @Test(description = "Rejecting tells its author", testName = "c8f5c153-2fac-4295-822a-c30b5c674d21", priority = 5, groups = "UC-036")
    public void rejectingTellsItsAuthor() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = author(project);
        final @NotNull String entry = sentBy(author, project);
        given(Api.asAdmin()).body(Map.of("reason", "Wrong supplier")).post("/projects/" + project + "/entries/" + entry + "/reject").then().statusCode(200);
        assertEquals(kindsAbout(author.asked(), entry), List.of("entryRejected"));
    }

    @Test(description = "Nobody is told of their own decision", testName = "1de537ac-0b10-425f-9b41-37c91092f94c", priority = 6, groups = "UC-036")
    public void nobodyIsToldOfTheirOwnDecision() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries", "rejectEntries", "recordEntries", "sendEntries", "chargeAnyAccount");
        final @NotNull String entry = sentBy(decider, project);
        given(decider.asked()).body(Map.of("entryIds", List.of(entry))).post("/projects/" + project + "/entries/approve").then().statusCode(200);
        assertEquals(kindsAbout(decider.asked(), entry), List.of());
        final @NotNull String rejected = sentBy(decider, project);
        given(decider.asked()).body(Map.of("reason", "Wrong supplier")).post("/projects/" + project + "/entries/" + rejected + "/reject").then().statusCode(200);
        assertEquals(kindsAbout(decider.asked(), rejected), List.of());
    }

    @Test(description = "The admins decision tells the manager of the project", testName = "77cd614d-e7f5-42f7-8379-15e3b8b543cb", priority = 7, groups = "UC-036")
    public void theAdminsDecisionTellsTheManagerOfTheProject() {
        final @NotNull Registered person = Projects.waiting();
        Projects.approve(person.id());
        assertEquals(told(person.asked()).getList("findAll { it.projectId == '" + person.id() + "' }.kind"), List.of("projectApproved"));
        final @NotNull Registered rejected = Projects.waiting();
        given(Api.asAdmin()).body(Map.of("reason", "ناقص")).post("/projects/" + rejected.id() + "/reject").then().statusCode(200);
        assertEquals(told(rejected.asked()).getList("findAll { it.projectId == '" + rejected.id() + "' }.kind"), List.of("projectRejected"));
        for (final @NotNull Registered manager : List.of(person, rejected)) {
            assertEquals(told(manager.asked()).getString("find { it.projectId == '" + manager.id() + "' }.entryId"), "00000000-0000-0000-0000-000000000000");
        }
    }

    @Test(description = "Marking one read changes only your own", testName = "905c7320-0e16-488c-8836-a37273566f68", priority = 8, groups = "UC-036")
    public void markingOneReadChangesOnlyYourOwn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull Person other = People.in(project, "approveEntries");
        final @NotNull String entry = sentBy(author(project), project);
        final @NotNull String mine = told(decider.asked()).getString("find { it.entryId == '" + entry + "' }.id");
        given(other.asked()).post("/notifications/" + mine + "/read").then().statusCode(404);
        assertEquals(told(decider.asked()).getString("find { it.id == '" + mine + "' }.isRead"), "false");
        given(decider.asked()).post("/notifications/" + mine + "/read").then().statusCode(200);
        assertEquals(told(decider.asked()).getString("find { it.id == '" + mine + "' }.isRead"), "true");
        assertEquals(told(other.asked()).getString("find { it.entryId == '" + entry + "' }.isRead"), "false");
    }

    @Test(description = "Deleting a draft takes what was told about it", testName = "a2759345-2635-4aaf-a0ad-b8b5f3efb621", priority = 9, groups = "UC-036")
    public void deletingADraftTakesWhatWasToldAboutIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull Person author = author(project);
        final @NotNull String entry = sentBy(author, project);
        given(Api.asAdmin()).body(Map.of("reason", "Wrong supplier")).post("/projects/" + project + "/entries/" + entry + "/reject").then().statusCode(200);
        assertEquals(kindsAbout(author.asked(), entry), List.of("entryRejected"));
        given(author.asked()).delete("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        assertEquals(kindsAbout(author.asked(), entry), List.of());
        assertEquals(kindsAbout(decider.asked(), entry), List.of());
    }

    @Test(description = "Someone who left a project is no longer told of it, but that they were removed (the owner, 28 Dec 2026)", testName = "3df479e5-34ba-4d75-9c9f-2f1b4b3c07be", priority = 10, groups = "UC-036")
    public void someoneWhoLeftAProjectIsNoLongerToldOfIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String entry = sentBy(author(project), project);
        assertEquals(kindsAbout(decider.asked(), entry), List.of("entrySubmitted"));
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + decider.id() + "/permissions/readProject").then().statusCode(200);
        assertEquals(told(decider.asked()).getList("findAll { it.projectId == '" + project + "' }.kind"), List.of("removedFromProject"));
    }

    @Test(description = "Nobody reads them without signing in", testName = "11847f8a-0127-4cdd-be52-f1b1d7169898", priority = 11, groups = "UC-036")
    public void nobodyReadsThemWithoutSigningIn() {
        given(Api.anonymous()).get("/notifications").then().statusCode(401);
    }

    @Test(description = "A notification about an entry names it in a row of its own and one about the project has none", testName = "b960d471-d697-46f7-ab9c-cb195349f891", priority = 12, enabled = false, groups = "UC-036")
    public void aNotificationAboutAnEntryNamesItInARowOfItsOwnAndOneAboutTheProjectHasNone() {
        throw new AssertionError("about the row that keeps a notification's entry, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "The database refuses a notification naming an entry that is not", testName = "ea4345ee-e5ea-43b4-907e-d3cee67a51a7", priority = 13, enabled = false, groups = "UC-036")
    public void theDatabaseRefusesANotificationNamingAnEntryThatIsNot() {
        throw new AssertionError("about the table's foreign key, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "The database keeps a notification naming its project", testName = "e30d3943-182e-475e-9a4d-b9df110faaca", priority = 14, enabled = false, groups = "UC-036")
    public void theDatabaseKeepsANotificationNamingItsProject() {
        throw new AssertionError("about the table's foreign key, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "The database refuses a notification naming no project", testName = "53a87daf-0f7c-4aaf-8655-2a149e254bb4", priority = 15, enabled = false, groups = "UC-036")
    public void theDatabaseRefusesANotificationNamingNoProject() {
        throw new AssertionError("about the table's foreign key, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "Notification project key_every notification keeps its project which the database now names", testName = "14b5911f-8eb5-4a4c-9725-95063c7119be", priority = 16, enabled = false, groups = "UC-036")
    public void notificationProjectKeyEveryNotificationKeepsItsProjectWhichTheDatabaseNowNames() {
        throw new AssertionError("about the migration that gave every notification its project's key, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "A user who cannot see the entry table is not notified about the entry", testName = "b17b2162-f346-4fa8-97f1-08b00b90bc16", priority = 17, groups = "UC-036")
    public void aUserWhoCannotSeeTheEntryTableIsNotNotifiedAboutTheEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull String table = given(Api.asAdmin()).get("/projects/" + project + "/entry-tables").then().statusCode(200).extract().jsonPath().getString("[0].items[0].tables[0].id");
        final @NotNull Person author = author(project);
        final @NotNull Person hidden = People.in(project, "approveEntries");
        final @NotNull Person seen = People.in(project, "approveEntries");
        People.seeTables(project, hidden.id(), false, table).then().statusCode(200);
        final @NotNull String entry = Entries.draft(project, author.asked());
        given(author.asked()).post("/projects/" + project + "/entries/" + entry + "/submit").then().statusCode(200);
        assertEquals(kindsAbout(hidden.asked(), entry), List.of(), "a decider who cannot see the table was told");
        assertEquals(kindsAbout(seen.asked(), entry), List.of("entrySubmitted"), "a decider who can see the table was not told");
    }

    @Test(description = "Someone made inactive in a project is not told of it", testName = "36870bb2-a800-4c26-8ff2-2a76fa63c308", priority = 18, groups = "UC-036")
    public void someoneMadeInactiveInAProjectIsNotToldOfIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person inactive = People.in(project, "approveEntries");
        final @NotNull Person active = People.in(project, "approveEntries");
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + inactive.id() + "/disable").then().statusCode(200);
        final @NotNull String entry = sentBy(author(project), project);
        assertEquals(kindsAbout(active.asked(), entry), List.of("entrySubmitted"), "an active decider was not told");
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + inactive.id() + "/enable").then().statusCode(200);
        assertEquals(kindsAbout(inactive.asked(), entry), List.of(), "a decider inactive when it was sent was told");
    }

    @Test(description = "UC-036: the admin deciding a project they manage is told nothing of their own decision, nor of their own project registered (the owner, 28 Dec 2026)", testName = "6c026f49-003a-4ff1-aef4-cb5b33d594c8", priority = 19, groups = "UC-036")
    public void theAdminIsToldNothingOfTheirOwnProjectRegisteredNorOfTheirDecisionOnIt() {
        final @NotNull String project = Projects.pending();
        Projects.approve(project);
        assertEquals(told(Api.asAdmin()).getList("findAll { it.projectId == '" + project + "' }"), List.of());
    }

    @Test(description = "UC-007 R5: someone removed from a project is told nothing of the decision on their entry, even once they are back (the owner, 28 Dec 2026)", testName = "cb2d4c90-d5a8-4ca4-83b9-13d8994cbd02", priority = 20, groups = "UC-036")
    public void someoneRemovedFromAProjectIsToldNothingOfTheDecisionOnTheirEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = author(project);
        final @NotNull String entry = sentBy(author, project);
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + author.id() + "/permissions/readProject").then().statusCode(200);
        Entries.approve(project, entry);
        People.addExisting(project, author.email()).then().statusCode(201);
        assertEquals(kindsAbout(author.asked(), entry), List.of());
    }

    @Test(description = "UC-007 R5: someone made inactive in a project is told nothing of the decision on their entry, even once active again (the owner, 28 Dec 2026)", testName = "b4f25205-6294-48eb-bcdb-7b30193ee074", priority = 21, groups = "UC-036")
    public void someoneMadeInactiveIsToldNothingOfTheDecisionOnTheirEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = author(project);
        final @NotNull String entry = sentBy(author, project);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + author.id() + "/disable").then().statusCode(200);
        given(Api.asAdmin()).body(Map.of("reason", "Wrong supplier")).post("/projects/" + project + "/entries/" + entry + "/reject").then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + author.id() + "/enable").then().statusCode(200);
        assertEquals(kindsAbout(author.asked(), entry), List.of());
    }
    @Test(description = "UC-036: an entry decided is read in the bell of every decider it waited for, the decider's too; another entry still waiting stays unread (the owner, 28 Dec 2026)", testName = "6810c3ed-794a-4ae6-9295-c6889a0b9ec3", priority = 22, groups = "UC-036")
    public void anEntryDecidedIsReadForEveryDeciderItWaitedFor() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person other = People.in(project, "approveEntries");
        final @NotNull Person author = author(project);
        final @NotNull String approved = sentBy(author, project), rejected = sentBy(author, project), waiting = sentBy(author, project);
        Entries.approve(project, approved);
        given(Api.asAdmin()).body(Map.of("reason", "Wrong supplier")).post("/projects/" + project + "/entries/" + rejected + "/reject").then().statusCode(200);
        for (final @NotNull String decided : List.of(approved, rejected)) {
            assertEquals(told(other.asked()).getList("findAll { it.entryId == '" + decided + "' && it.kind == 'entrySubmitted' }.isRead"), List.of(true), decided);
            assertEquals(told(Api.asAdmin()).getList("findAll { it.entryId == '" + decided + "' && it.kind == 'entrySubmitted' }.isRead"), List.of(true), "the decider's own notice");
        }
        assertEquals(told(other.asked()).getList("findAll { it.entryId == '" + waiting + "' && it.kind == 'entrySubmitted' }.isRead"), List.of(false), "an entry still waiting");
    }

    @Test(description = "UC-066: a project decided is read in the bell of the admin it waited for; another project still waiting stays unread (the owner, 28 Dec 2026)", testName = "9852d5d9-d43f-4523-8943-53853ea73c07", priority = 23, groups = "UC-036")
    public void aProjectDecidedIsReadForTheAdminItWaitedFor() {
        final @NotNull String approved = given(Projects.newcomer().asked()).body(Map.of("name", "Project " + System.nanoTime(), "startDate", "2026-12-01", "units", List.of("A1"), "description", ""))
                .post("/projects").then().statusCode(201).extract().path("id");
        final @NotNull String waiting = given(Projects.newcomer().asked()).body(Map.of("name", "Project " + System.nanoTime(), "startDate", "2026-12-01", "units", List.of("A1"), "description", ""))
                .post("/projects").then().statusCode(201).extract().path("id");
        Projects.approve(approved);
        assertEquals(told(Api.asAdmin()).getList("findAll { it.projectId == '" + approved + "' && it.kind == 'projectRegistered' }.isRead"), List.of(true));
        assertEquals(told(Api.asAdmin()).getList("findAll { it.projectId == '" + waiting + "' && it.kind == 'projectRegistered' }.isRead"), List.of(false));
    }

    @Test(description = "UC-036: an approved entry removed tells whoever recorded it, naming its number (the owner, 28 Dec 2026)", testName = "7329a0f9-179f-4e99-bbd0-ae1bd5ae74d7", priority = 24, groups = "UC-036")
    public void anApprovedEntryRemovedTellsWhoeverRecordedItByItsNumber() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = author(project);
        final @NotNull String entry = sentBy(author, project);
        Entries.approve(project, entry);
        final int number = Entries.read(project, entry).getInt("entry.number");
        given(People.in(project, "seeReports", "removeApprovedEntries").asked()).delete("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        final @NotNull Map<String, Object> removed = told(author.asked()).getMap("find { it.kind == 'entryRemoved' }");
        assertEquals(removed.get("entryId"), entry);
        assertEquals(removed.get("entryNumber"), number);
        assertEquals(removed.get("isRead"), false);
    }

    @Test(description = "UC-036: nobody is told of their own approved entry removed, and an entry removed before it was approved tells nobody (the owner, 28 Dec 2026)", testName = "7ec5a1c0-747f-4182-829c-d880a3ff561a", priority = 25, groups = "UC-036")
    public void anEntryRemovedByItsOwnRecorderOrBeforeItWasApprovedTellsNobody() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person remover = People.in(project, "recordEntries", "sendEntries", "chargeAnyAccount", "seeReports", "removeApprovedEntries");
        final @NotNull String own = sentBy(remover, project);
        Entries.approve(project, own);
        given(remover.asked()).delete("/projects/" + project + "/entries/" + own).then().statusCode(200);
        assertEquals(kindsAbout(remover.asked(), own), List.of("entryApproved"), "their own approved entry removed");

        final @NotNull Person author = author(project);
        final @NotNull String waiting = sentBy(author, project);
        given(Api.asAdmin()).delete("/projects/" + project + "/entries/" + waiting).then().statusCode(200);
        assertEquals(kindsAbout(author.asked(), waiting), List.of(), "an entry still waiting, deleted");
    }

    @Test(description = "UC-036: a manager ticking or unticking a person's permission tells them their permissions changed, once until they read it (the owner, 28 Dec 2026)", testName = "447bb190-932a-4f7d-bee1-1756553fce8d", priority = 26, groups = "UC-036")
    public void aManagerChangingAPersonsPermissionsTellsThemOnceUntilRead() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String permissions = "/projects/" + project + "/users/" + person.id() + "/permissions/";
        final @NotNull String changed = "findAll { it.kind == 'permissionsChanged' && it.projectId == '" + project + "' }";
        given(Api.asAdmin()).post(permissions + "approveEntries").then().statusCode(200);
        given(Api.asAdmin()).post(permissions + "rejectEntries").then().statusCode(200);
        final @NotNull List<String> once = told(person.asked()).getList(changed + ".id");
        assertEquals(once.size(), 1, "two ticks before reading tell once");

        given(person.asked()).post("/notifications/" + once.get(0) + "/read").then().statusCode(200);
        given(Api.asAdmin()).delete(permissions + "approveEntries").then().statusCode(200);
        assertEquals(told(person.asked()).getList(changed + ".isRead"), List.of(false, true), "an untick after reading tells again");
    }

    @Test(description = "UC-036: a tick that changes nothing, and a permission request approved, tell nobody that permissions changed (the owner, 28 Dec 2026)", testName = "297d135d-0be8-423b-bdda-36288801448e", priority = 27, groups = "UC-036")
    public void aTickThatChangesNothingOrARequestApprovedTellsNoPermissionsChanged() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "approveEntries");
        final @NotNull String permissions = "/projects/" + project + "/users/" + person.id() + "/permissions/";
        given(Api.asAdmin()).post(permissions + "approveEntries").then().statusCode(200);
        given(Api.asAdmin()).delete(permissions + "rejectEntries").then().statusCode(200);
        final @NotNull String request = given(person.asked()).body(Map.of("gives", List.of("recordEntries"), "takes", List.of(), "reason", "I record the expenses"))
                .post("/projects/" + project + "/permission-requests").then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).post("/projects/" + project + "/permission-requests/" + request + "/approve").then().statusCode(200);
        assertEquals(told(person.asked()).getList("findAll { it.projectId == '" + project + "' }.kind"), List.of("permissionRequestApproved", "addedToProject"));
    }

    @Test(description = "UC-036: someone removed from a project is told so once, the project named, and nothing of it after (the owner, 28 Dec 2026)", testName = "2bf4bf4e-3bc4-4ac4-9f44-62a55516b6aa", priority = 28, groups = "UC-036")
    public void someoneRemovedFromAProjectIsToldOnceOfItAndNothingAfter() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "approveEntries");
        final @NotNull String name = given(person.asked()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + project + "' }.name");
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + person.id() + "/permissions/readProject").then().statusCode(200);
        final @NotNull JsonPath removed = told(person.asked());
        assertEquals(removed.getList("findAll { it.projectId == '" + project + "' }.kind"), List.of("removedFromProject"));
        assertEquals(removed.getString("find { it.kind == 'removedFromProject' }.projectName"), name);

        sentBy(author(project), project);
        assertEquals(told(person.asked()).getList("findAll { it.projectId == '" + project + "' }.kind"), List.of("removedFromProject"), "an entry sent after");
    }

    @Test(description = "UC-036, the owner 31 Dec 2026: a person's notifications hold what each of their projects told them, each naming its own project, and the unread count counts them all; a project not theirs tells them nothing",
            testName = "5c6c1304-5ead-46d7-8aa8-837a2c462929", priority = 29, groups = "UC-036")
    public void aPersonsNotificationsHoldWhatEachOfTheirProjectsToldThemAndNothingOfAProjectNotTheirs() {
        final @NotNull String first = Projects.approved();
        final @NotNull String second = Projects.approved();
        final @NotNull String notTheirs = Projects.approved();
        final @NotNull Person person = People.in(first);
        People.addExisting(second, person.email()).then().statusCode(201);
        sentBy(author(notTheirs), notTheirs);
        final @NotNull JsonPath list = told(person.asked());
        final @NotNull JsonPath projects = given(person.asked()).get("/projects").then().statusCode(200).extract().jsonPath();
        for (final @NotNull String project : List.of(first, second)) {
            assertEquals(list.getList("findAll { it.projectId == '" + project + "' }.projectName"), List.of(projects.getString("find { it.id == '" + project + "' }.name")), project);
        }
        assertEquals(list.getList("findAll { it.projectId == '" + notTheirs + "' }"), List.of(), "a project not theirs");
        assertEquals(given(person.asked()).get("/notifications/unread").then().statusCode(200).extract().jsonPath().getInt("unread"), 2);
    }
}
