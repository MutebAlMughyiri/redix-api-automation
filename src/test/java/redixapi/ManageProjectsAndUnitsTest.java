// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.projects.Start;
import redix.support.Api;
import redix.support.Entries;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ManageProjectsAndUnitsTest {
    private static @NotNull String uniqueName() {
        return "Project " + UUID.randomUUID().toString().substring(0, 8);
    }

    private static @NotNull Start project(final @NotNull String name, final @NotNull List<String> units) {
        return Projects.start(name, units).build();
    }

    private static @NotNull Response start(final @NotNull Start project) {
        return Projects.start(Api.asAdmin(), project);
    }

    /** A project the admin started with units and approved, which the admin manages, as starting it answered. */
    private static @NotNull JsonPath approvedWith(final @NotNull String... units) {
        final @NotNull JsonPath started = start(project(uniqueName(), List.of(units))).then().statusCode(201).extract().jsonPath();
        given(Api.asAdmin()).post("/projects/" + started.getString("id") + "/approve").then().statusCode(200);
        return started;
    }

    private static @NotNull JsonPath listed(final @NotNull String projectId) {
        return new JsonPath(given(Api.asAdmin()).get("/projects").then().statusCode(200).extract().jsonPath().prettify())
                .setRootPath("find { it.id == '" + projectId + "' }");
    }

    private static @NotNull List<String> projectNames() {
        return given(Api.asAdmin()).get("/projects").then().statusCode(200).extract().jsonPath().getList("name");
    }

    private static @NotNull Response describe(final @NotNull String projectId, final @NotNull String description) {
        return given(Api.asAdmin()).body(Map.of("description", description)).put("/projects/" + projectId + "/description");
    }

    /** A map link no place answers, which a project's location may hold. */
    private static final @NotNull String MAP_LINK = "https://maps.app.goo.gl/AbC123xYz";

    private static @NotNull Response locate(final @NotNull String projectId, final @NotNull String location) {
        return given(Api.asAdmin()).body(Map.of("location", location)).put("/projects/" + projectId + "/location");
    }

    private static @NotNull Response addUnit(final @NotNull String projectId, final @NotNull String name) {
        return given(Api.asAdmin()).body(Map.of("name", name)).post("/projects/" + projectId + "/units");
    }

    private static @NotNull Response renameUnit(final @NotNull String projectId, final @NotNull String unitId, final @NotNull String name) {
        return given(Api.asAdmin()).body(Map.of("name", name)).put("/projects/" + projectId + "/units/" + unitId);
    }

    private static @NotNull Response close(final @NotNull String projectId) {
        return given(Api.asAdmin()).post("/projects/" + projectId + "/close");
    }

    @Test(description = "More_info_a description is kept for everyone in the project and in the history", testName = "9f8499bc-1e97-414e-b75e-5e2da38d2dc1", priority = 1, groups = "UC-006")
    public void moreInfoADescriptionIsKeptForEveryoneInTheProjectAndInTheHistory() {
        final @NotNull String project = approvedWith("A1").getString("id");
        final @NotNull Person member = People.in(project);
        describe(project, "  Villas by the sea  ").then().statusCode(200).body("description", equalTo("Villas by the sea"));
        given(member.asked()).get("/projects").then().statusCode(200).body("find { it.id == '" + project + "' }.description", equalTo("Villas by the sea"));
    }

    @Test(description = "More_info_an empty description clears it", testName = "81625f15-ba3a-499b-b55b-ba7070da8864", priority = 2, groups = "UC-006")
    public void moreInfoAnEmptyDescriptionClearsIt() {
        final @NotNull String project = approvedWith("A1").getString("id");
        describe(project, "Villas by the sea").then().statusCode(200);
        describe(project, "").then().statusCode(200).body("description", equalTo(""));
        assertEquals(listed(project).getString("description"), "");
    }

    @Test(description = "More_info_a description of2000 characters is kept and one longer is refused", testName = "2777ff0c-c14a-4585-b7c2-32027c36b2d4", priority = 3, groups = "UC-006")
    public void moreInfoADescriptionOf2000CharactersIsKeptAndOneLongerIsRefused() {
        final @NotNull String project = approvedWith("A1").getString("id");
        describe(project, "d".repeat(2000)).then().statusCode(200);
        refusedAs(describe(project, "d".repeat(2001)), 400, "invalidDescription");
        assertEquals(listed(project).getString("description").length(), 2000);
    }

    @Test(description = "More_info_a project made with a description too long is not made", testName = "1e8d2a61-38c8-40ab-9b8d-5ae558aace54", priority = 4, groups = "UC-006")
    public void moreInfoAProjectMadeWithADescriptionTooLongIsNotMade() {
        final @NotNull String name = uniqueName();
        final @NotNull Start body = project(name, List.of("A1"));
        body.setDescription("d".repeat(2001));
        refusedAs(start(body), 400, "invalidDescription");
        assertTrue(!projectNames().contains(name));
    }

    @Test(description = "More_info_a newcomers project with a description too long creates nothing", testName = "1991c670-7754-4902-90db-a1d5cb82a980", priority = 5, groups = "UC-006")
    public void moreInfoANewcomersProjectWithADescriptionTooLongCreatesNothing() {
        final @NotNull Registered person = Projects.newcomer();
        refusedAs(Projects.start(person.asked(), Projects.start(uniqueName(), List.of("A1")).description("d".repeat(2001)).build()), 400, "invalidDescription");
        given(person.asked()).get("/projects").then().statusCode(200).body("size()", equalTo(0));
    }

    @Test(description = "More_info_only whoever edits the project describes it", testName = "6ed94fdb-e94c-4065-9a79-1031af7a1292", priority = 6, groups = "UC-006")
    public void moreInfoOnlyWhoeverEditsTheProjectDescribesIt() {
        final @NotNull String project = approvedWith("A1").getString("id");
        given(People.in(project).asked()).body(Map.of("description", "Mine")).put("/projects/" + project + "/description").then().statusCode(403);
        given(People.in(project, "editProject").asked()).body(Map.of("description", "Ours")).put("/projects/" + project + "/description").then()
                .statusCode(200).body("description", equalTo("Ours"));
    }

    @Test(description = "More_info_a finished project keeps its description", testName = "7dab4f02-43f8-40ea-87ca-96d2842ead63", priority = 7, groups = "UC-006")
    public void moreInfoAFinishedProjectKeepsItsDescription() {
        final @NotNull String project = approvedWith("A1").getString("id");
        describe(project, "Villas by the sea").then().statusCode(200);
        close(project).then().statusCode(200);
        refusedAs(describe(project, "Changed"), 409, "projectFinished");
        assertEquals(listed(project).getString("description"), "Villas by the sea");
    }

    @Test(description = "More_info_a description written when the project is made is kept", testName = "4131d5f6-dc88-4448-81ea-453e1247c7c1", priority = 8, groups = "UC-006")
    public void moreInfoADescriptionWrittenWhenTheProjectIsMadeIsKept() {
        final @NotNull Start body = project(uniqueName(), List.of("A1"));
        body.setDescription("Villas by the sea");
        final @NotNull String project = start(body).then().statusCode(201).body("description", equalTo("Villas by the sea")).extract().path("id");
        assertEquals(listed(project).getString("description"), "Villas by the sea");
    }

    @Test(description = "More_info_the admin reads the description before deciding", testName = "f2d5c59c-9964-41b1-b204-35dea758a733", priority = 9, groups = "UC-006")
    public void moreInfoTheAdminReadsTheDescriptionBeforeDeciding() {
        final @NotNull String project = Projects.start(Projects.newcomer().asked(), Projects.start(uniqueName(), List.of("A1")).description("Villas by the sea").build()).then()
                .statusCode(201).extract().path("id");
        given(Api.asAdmin()).get("/projects/registered").then().statusCode(200)
                .body("find { it.id == '" + project + "' }.description", equalTo("Villas by the sea"));
    }

    @Test(description = "A project keeps its units in order", testName = "3fc22322-e540-4c41-b078-f596a333e9fa", priority = 10, groups = "UC-006")
    public void aProjectKeepsItsUnitsInOrder() {
        assertEquals(approvedWith("B2", "A1", "C3").getList("units.name"), List.of("B2", "A1", "C3"));
    }

    @Test(description = "A bad unit name creates nothing", testName = "41437138-d56c-4c0d-b308-23bda736e25c", priority = 11, groups = "UC-006")
    public void aBadUnitNameCreatesNothing() {
        final @NotNull String name = uniqueName();
        refusedAs(start(project(name, List.of("A1", " "))), 400, "invalidName");
        assertTrue(!projectNames().contains(name));
    }

    @Test(description = "A request missing a field is a bad request", testName = "4ebafc99-c9fc-4031-99a4-d867168ee6a1", priority = 12, groups = "UC-006")
    public void aRequestMissingAFieldIsABadRequest() {
        final @NotNull String name = uniqueName();
        given(Api.asAdmin()).body(Map.of("name", name, "units", List.of("A1"))).post("/projects").then().statusCode(400);
        assertTrue(!projectNames().contains(name));
    }

    @Test(description = "A unit is added at the end", testName = "ce76f080-abaf-41bf-9661-3f7b2e142900", priority = 13, groups = "UC-006")
    public void aUnitIsAddedAtTheEnd() {
        final @NotNull String project = approvedWith("B2", "A1").getString("id");
        addUnit(project, "C0").then().statusCode(200).body("units.name", equalTo(List.of("B2", "A1", "C0")));
    }

    @Test(description = "A finished project is read only and stays listed", testName = "228399a4-fcdd-4db4-9b82-8844df57d76a", priority = 14, groups = "UC-006")
    public void aFinishedProjectIsReadOnlyAndStaysListed() {
        final @NotNull String project = approvedWith("A1").getString("id");
        close(project).then().statusCode(200).body("status", equalTo("finished"));
        refusedAs(addUnit(project, "B2"), 409, "projectFinished");
        assertEquals(listed(project).getString("status"), "finished");
        assertEquals(listed(project).getList("units.name"), List.of("A1"));
    }

    @Test(description = "A running project is renamed and the history shows both names", testName = "6cfcf5ca-9069-4d89-876c-72a652e7490c", priority = 15, groups = "UC-006")
    public void aRunningProjectIsRenamedAndTheHistoryShowsBothNames() {
        final @NotNull String project = approvedWith("A1").getString("id");
        final @NotNull String renamed = uniqueName();
        given(Api.asAdmin()).body(Map.of("name", "  " + renamed + "  ")).put("/projects/" + project).then().statusCode(200).body("name", equalTo(renamed));
        assertEquals(listed(project).getString("name"), renamed);
    }

    @Test(description = "A unit is renamed in place and the history shows both names", testName = "acdc9193-d8cd-43df-806b-8e5177eacbad", priority = 16, groups = "UC-006")
    public void aUnitIsRenamedInPlaceAndTheHistoryShowsBothNames() {
        final @NotNull JsonPath created = approvedWith("A1", "B2", "C3");
        renameUnit(created.getString("id"), created.getString("units[1].id"), "B9").then().statusCode(200)
                .body("units.name", equalTo(List.of("A1", "B9", "C3"))).body("units[1].id", equalTo(created.getString("units[1].id")));
    }

    @Test(description = "A project or a unit is renamed only to an acceptable name", testName = "3408bd1b-e088-4ca0-a778-82fb7bfb4eae", priority = 17, groups = "UC-006")
    public void aProjectOrAUnitIsRenamedOnlyToAnAcceptableName() {
        final @NotNull JsonPath created = approvedWith("A1");
        final @NotNull String project = created.getString("id");
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "   ")).put("/projects/" + project), 400, "invalidName");
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "p".repeat(101))).put("/projects/" + project), 400, "invalidName");
        refusedAs(renameUnit(project, created.getString("units[0].id"), ""), 400, "invalidName");
        refusedAs(renameUnit(project, created.getString("units[0].id"), "u".repeat(101)), 400, "invalidName");
        assertEquals(listed(project).getString("name"), created.getString("name"));
        assertEquals(listed(project).getList("units.name"), List.of("A1"));
    }

    @Test(description = "A rename cannot take another units name and may keep its own", testName = "44a28a22-af0e-4ab3-9dd7-fd4a282baa26", priority = 18, groups = "UC-006")
    public void aRenameCannotTakeAnotherUnitsNameAndMayKeepItsOwn() {
        final @NotNull JsonPath created = approvedWith("A1", "B2");
        final @NotNull String project = created.getString("id");
        refusedAs(renameUnit(project, created.getString("units[1].id"), " A1 "), 409, "unitNameTaken");
        renameUnit(project, created.getString("units[0].id"), "A1").then().statusCode(200).body("units.name", equalTo(List.of("A1", "B2")));
    }

    @Test(description = "A unit nothing uses is deleted and the history keeps what it was", testName = "bfd603de-7f1e-4e1b-ba9f-da2b6706a2dd", priority = 19, groups = "UC-006")
    public void aUnitNothingUsesIsDeletedAndTheHistoryKeepsWhatItWas() {
        final @NotNull JsonPath created = approvedWith("A1", "B2");
        given(Api.asAdmin()).delete("/projects/" + created.getString("id") + "/units/" + created.getString("units[0].id")).then().statusCode(200)
                .body("units.name", equalTo(List.of("B2")));
    }

    @Test(description = "Expenses and contracts belong to the project so a unit is deleted whatever they hold", testName = "67da9801-30ff-476e-aa72-10e3f892e3c3", priority = 20, groups = "UC-006")
    public void expensesAndContractsBelongToTheProjectSoAUnitIsDeletedWhateverTheyHold() {
        final @NotNull String project = Projects.approved();
        addUnit(project, "B2").then().statusCode(200);
        Entries.approved(project);
        given(Api.asAdmin()).delete("/projects/" + project + "/units/" + listed(project).getString("units[0].id")).then().statusCode(200)
                .body("units.name", equalTo(List.of("B2")));
    }

    @Test(description = "A unit added after a deletion still goes last", testName = "d7eccb1e-b98f-4843-a800-49a53df45337", priority = 21, groups = "UC-006")
    public void aUnitAddedAfterADeletionStillGoesLast() {
        final @NotNull JsonPath created = approvedWith("A1", "B2", "C3");
        final @NotNull String project = created.getString("id");
        given(Api.asAdmin()).delete("/projects/" + project + "/units/" + created.getString("units[1].id")).then().statusCode(200);
        addUnit(project, "B2").then().statusCode(200).body("units.name", equalTo(List.of("A1", "C3", "B2")));
    }

    @Test(description = "A finished project refuses renames and deletions", testName = "50bbc73b-c071-4626-b438-8a7b15e95195", priority = 22, groups = "UC-006")
    public void aFinishedProjectRefusesRenamesAndDeletions() {
        final @NotNull JsonPath created = approvedWith("A1");
        final @NotNull String project = created.getString("id");
        close(project).then().statusCode(200);
        refusedAs(given(Api.asAdmin()).body(Map.of("name", uniqueName())).put("/projects/" + project), 409, "projectFinished");
        refusedAs(renameUnit(project, created.getString("units[0].id"), "B2"), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).delete("/projects/" + project + "/units/" + created.getString("units[0].id")), 409, "projectFinished");
        refusedAs(close(project), 409, "projectFinished");
    }

    @Test(description = "A unit of another project is not found", testName = "3377280b-86cb-445c-85b5-ffeb07c5d548", priority = 23, groups = "UC-006")
    public void aUnitOfAnotherProjectIsNotFound() {
        final @NotNull String project = approvedWith("A1").getString("id");
        final @NotNull String otherUnit = approvedWith("B2").getString("units[0].id");
        renameUnit(project, otherUnit, "C3").then().statusCode(404);
        given(Api.asAdmin()).delete("/projects/" + project + "/units/" + otherUnit).then().statusCode(404);
    }

    @Test(description = "Only whoever holds its permission renames, deletes or closes", testName = "6deded6b-b7eb-4516-a16d-2fdc35f99700", priority = 24, groups = "UC-006")
    public void onlyWhoeverHoldsItsPermissionRenamesDeletesOrCloses() {
        final @NotNull JsonPath created = approvedWith("A1");
        final @NotNull String project = created.getString("id");
        final @NotNull Person member = People.in(project);
        given(member.asked()).body(Map.of("name", uniqueName())).put("/projects/" + project).then().statusCode(403);
        given(member.asked()).body(Map.of("name", "B2")).put("/projects/" + project + "/units/" + created.getString("units[0].id")).then().statusCode(403);
        given(member.asked()).delete("/projects/" + project + "/units/" + created.getString("units[0].id")).then().statusCode(403);
        given(member.asked()).post("/projects/" + project + "/close").then().statusCode(403);
        assertEquals(listed(project).getList("units.name"), List.of("A1"));
    }

    @Test(description = "A project with entries waiting for approval cannot be closed", testName = "00ec1d68-1b39-4658-9ab4-234e8fd0895a", priority = 25, groups = "UC-006")
    public void aProjectWithEntriesWaitingForApprovalCannotBeClosed() {
        final @NotNull String project = Projects.approved();
        Entries.waiting(project);
        refusedAs(close(project), 409, "pendingEntries");
        assertEquals(listed(project).getString("status"), "active");
    }

    @Test(description = "Only entries waiting for approval hold a project open", testName = "3a51c9fa-078f-4e74-9f28-f42804f19cfa", priority = 26, groups = "UC-006")
    public void onlyEntriesWaitingForApprovalHoldAProjectOpen() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        Entries.approved(project);
        Entries.rejected(project);
        close(project).then().statusCode(200).body("status", equalTo("finished"));
    }

    @Test(description = "An entry waiting in another project holds nothing open", testName = "01483623-c23c-44d1-be05-2343857f4c7c", priority = 27, groups = "UC-006")
    public void anEntryWaitingInAnotherProjectHoldsNothingOpen() {
        final @NotNull String project = approvedWith("A1").getString("id");
        Entries.waiting(Projects.approved());
        close(project).then().statusCode(200).body("status", equalTo("finished"));
    }

    @Test(description = "The status travels as its glossary name", testName = "1633c73e-7ea9-4336-9f30-98e08155dcf6", priority = 28, groups = "UC-006")
    public void theStatusTravelsAsItsGlossaryName() {
        final @NotNull String pending = Projects.pending();
        assertEquals(listed(pending).getString("status"), "pendingApproval");
        final @NotNull String project = approvedWith("A1").getString("id");
        assertEquals(listed(project).getString("status"), "active");
        close(project).then().statusCode(200);
        assertEquals(listed(project).getString("status"), "finished");
    }

    @Test(description = "A units name cannot repeat in its project compared trimmed", testName = "55492df2-fd15-463f-89df-99ac2f5f2531", priority = 29, groups = "UC-006")
    public void aUnitsNameCannotRepeatInItsProjectComparedTrimmed() {
        final @NotNull String project = approvedWith("A1").getString("id");
        refusedAs(addUnit(project, "  A1  "), 409, "unitNameTaken");
        assertEquals(listed(project).getList("units.name"), List.of("A1"));
    }

    @Test(description = "A new project cannot repeat a units name and saves nothing", testName = "d194902d-d7fa-4f81-8d68-9012f736c52e", priority = 30, groups = "UC-006")
    public void aNewProjectCannotRepeatAUnitsNameAndSavesNothing() {
        final @NotNull String name = uniqueName();
        refusedAs(start(project(name, List.of("A1", " A1"))), 400, "unitNameTaken");
        assertTrue(!projectNames().contains(name));
    }

    @Test(description = "Projects may repeat a name and each their units names", testName = "01058145-28b0-47af-a3b6-0f3bddb26f8a", priority = 31, groups = "UC-006")
    public void projectsMayRepeatANameAndEachTheirUnitsNames() {
        final @NotNull String name = uniqueName();
        final @NotNull String first = start(project(name, List.of("A1"))).then().statusCode(201).extract().path("id");
        final @NotNull String second = start(project(name, List.of("A1"))).then().statusCode(201).extract().path("id");
        assertTrue(!first.equals(second));
        given(Api.asAdmin()).get("/projects").then().body("findAll { it.name == '" + name + "' }.size()", equalTo(2));
    }

    @Test(description = "A newcomers project cannot repeat a units name", testName = "08465e47-9b47-4f7f-a10b-b7fbbfe2e3d8", priority = 32, groups = "UC-006")
    public void aNewcomersProjectCannotRepeatAUnitsName() {
        final @NotNull Registered person = Projects.newcomer();
        refusedAs(Projects.start(person.asked(), project(uniqueName(), List.of("A1", "A1 "))), 400, "unitNameTaken");
        given(person.asked()).get("/projects").then().statusCode(200).body("size()", equalTo(0));
    }

    @Test(description = "A project or a unit needs a name of at most100 characters", testName = "5229df27-8dc9-455b-b35d-bbda0b155a1b", priority = 33, groups = "UC-006")
    public void aProjectOrAUnitNeedsANameOfAtMost100Characters() {
        final @NotNull String hundred = "P" + UUID.randomUUID().toString().replace("-", "") + "p".repeat(67);
        final @NotNull String project = start(project("  " + hundred + "  ", List.of("u".repeat(100)))).then().statusCode(201)
                .body("name", equalTo(hundred)).body("units[0].name", equalTo("u".repeat(100))).extract().path("id");
        refusedAs(start(project(hundred + "p", List.of("A1"))), 400, "invalidName");
        refusedAs(start(project(uniqueName(), List.of("u".repeat(101)))), 400, "invalidName");
        refusedAs(start(project("   ", List.of("A1"))), 400, "invalidName");
        given(Api.asAdmin()).get("/projects").then().body("name", not(hasItem(hundred + "p")));
        assertEquals(listed(project).getString("name"), hundred);
    }

    @Test(description = "Whoever starts a project manages it", testName = "d7b8c6cc-4046-4cc7-ac65-a425e8c28cd1", priority = 34, groups = "UC-006")
    public void whoeverStartsAProjectManagesIt() {
        final @NotNull Registered person = Projects.waiting();
        Projects.approve(person.id());
        given(person.asked()).get("/projects").then().statusCode(200).body("find { it.id == '" + person.id() + "' }.permissions", hasItem("editProject"));
        given(person.asked()).body(Map.of("name", "B2")).post("/projects/" + person.id() + "/units").then().statusCode(200);
    }

    @Test(description = "Creating a project is in the history with its name", testName = "83321662-f97a-4953-b17e-ef7836bfbb57", priority = 35, groups = "UC-006")
    public void creatingAProjectIsInTheHistoryWithItsName() {
        final @NotNull JsonPath started = approvedWith("A1");
        final @NotNull List<String> said = History.said(Api.asAdmin(), started.getString("id"), "?area=project");
        assertEquals(said.get(said.size() - 1), "registered project " + started.getString("name"));
    }

    @Test(description = "Adding a unit is in the history with its name", testName = "004984d7-f449-43ac-b147-1562acf4d232", priority = 36, groups = "UC-006")
    public void addingAUnitIsInTheHistoryWithItsName() {
        final @NotNull String project = approvedWith().getString("id");
        addUnit(project, "B9").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=project").get(0), "created unit B9");
    }

    @Test(description = "Closing a project is in the history with its status old and new", testName = "017244c9-1750-465c-808c-3a79fb1696f5", priority = 37, groups = "UC-006")
    public void closingAProjectIsInTheHistoryWithItsStatusOldAndNew() {
        final @NotNull JsonPath started = approvedWith();
        close(started.getString("id")).then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), started.getString("id"), "?area=project").get(0), "closed project " + started.getString("name"));
    }

    @Test(description = "An entry waiting in another project holds this one open no more", testName = "96d5edcf-ea0d-4a46-94fc-b19d2d36c3d7", priority = 38, groups = "UC-006")
    public void anEntryWaitingInAnotherProjectHoldsThisOneOpenNoMore() {
        final @NotNull String waiting = Projects.approved();
        Entries.waiting(waiting);
        final @NotNull String project = Projects.approved();
        close(project).then().statusCode(200).body("status", equalTo("finished"));
        refusedAs(close(waiting), 409, "pendingEntries");
    }

    @Test(description = "A manager puts the project in a zone of the list", testName = "cfdee666-eb04-49c7-a016-be530ed2bce9", priority = 39, groups = "UC-006")
    public void aManagerPutsTheProjectInAZoneOfTheList() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).get("/projects").then().body("find { it.id == '" + project + "' }.timeZone", equalTo("Asia/Riyadh"))
                .body("find { it.id == '" + project + "' }.utcOffsetMinutes", equalTo(180));
        given(Api.asAdmin()).body(Map.of("timeZone", "Asia/Shanghai")).put("/projects/" + project + "/time-zone").then().statusCode(200)
                .body("timeZone", equalTo("Asia/Shanghai")).body("utcOffsetMinutes", equalTo(480));
        final int lines = History.of(Api.asAdmin(), project, "").size();
        given(Api.asAdmin()).body(Map.of("timeZone", "Asia/Shanghai")).put("/projects/" + project + "/time-zone").then().statusCode(200);
        assertEquals(History.of(Api.asAdmin(), project, "").size(), lines, "choosing the zone it is in already wrote a line");
    }

    @Test(description = "Only a zone of the list only by its manager only while open", testName = "e3d7eb6a-3bf5-4952-9d6b-e012a5f44bc4", priority = 40, groups = "UC-006")
    public void onlyAZoneOfTheListOnlyByItsManagerOnlyWhileOpen() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person member = People.in(project);
        refusedAs(given(Api.asAdmin()).body(Map.of("timeZone", "Mars/Olympus")).put("/projects/" + project + "/time-zone"), 400, "unknownTimeZone");
        given(member.asked()).body(Map.of("timeZone", "Asia/Dubai")).put("/projects/" + project + "/time-zone").then().statusCode(403);
        close(project).then().statusCode(200);
        refusedAs(given(Api.asAdmin()).body(Map.of("timeZone", "Asia/Dubai")).put("/projects/" + project + "/time-zone"), 409, "projectFinished");
    }

    @Test(description = "The zones offered come with their city and offset", testName = "7d58fbd6-4f34-4949-9f64-6588630797d3", priority = 41, groups = "UC-006")
    public void theZonesOfferedComeWithTheirCityAndOffset() {
        final @NotNull JsonPath offered = given(Api.asAdmin()).get("/time-zones").then().statusCode(200).extract().jsonPath();
        assertEquals(offered.getList("$").size(), 18);
        assertEquals(List.of(offered.getString("[0].name"), offered.getString("[0].wordKey"), offered.getInt("[0].utcOffsetMinutes")), List.of("Asia/Riyadh", "timeZone.riyadh", 180));
        for (final @NotNull String language : List.of("ar", "en")) {
            final @NotNull Map<String, Object> words = given(Api.anonymous()).get("/translations/" + language).then().statusCode(200).extract().jsonPath().getMap("$");
            for (final @NotNull String key : offered.getList("wordKey", String.class)) {
                assertTrue(words.containsKey(key), key + " has no word in " + language);
            }
        }
    }

    @Test(description = "More_info_a location is kept for everyone in the project and in the history", testName = "ffbdb317-4f62-450b-b7f9-0414db91679c", priority = 42, groups = "UC-006")
    public void moreInfoALocationIsKeptForEveryoneInTheProjectAndInTheHistory() {
        final @NotNull JsonPath started = approvedWith("A1");
        final @NotNull String project = started.getString("id");
        final @NotNull Person member = People.in(project);
        assertEquals(listed(project).getString("location"), "");
        locate(project, "  " + MAP_LINK + "  ").then().statusCode(200).body("location", equalTo(MAP_LINK));
        given(member.asked()).get("/projects").then().statusCode(200).body("find { it.id == '" + project + "' }.location", equalTo(MAP_LINK));
        assertEquals(History.said(Api.asAdmin(), project, "?area=project").get(0), "changed projectLocation " + started.getString("name"));
    }

    @Test(description = "More_info_an empty location clears it", testName = "a0f16491-7e5b-4b35-97f1-6d478b8472bf", priority = 43, groups = "UC-006")
    public void moreInfoAnEmptyLocationClearsIt() {
        final @NotNull String project = approvedWith("A1").getString("id");
        locate(project, MAP_LINK).then().statusCode(200);
        locate(project, "  ").then().statusCode(200).body("location", equalTo(""));
        assertEquals(listed(project).getString("location"), "");
    }

    @Test(description = "More_info_a location that is not an https link is refused", testName = "52e96ffb-a7c7-4f9a-bb40-53fca5baa666", priority = 44, groups = "UC-006")
    public void moreInfoALocationThatIsNotAnHttpsLinkIsRefused() {
        final @NotNull String project = approvedWith("A1").getString("id");
        locate(project, MAP_LINK).then().statusCode(200);
        for (final String location : List.of("Al Yasmin, Riyadh", "http://maps.google.com/?q=24.7,46.6", "javascript:alert(1)", "https://maps.app.goo.gl/AbC 123")) {
            refusedAs(locate(project, location), 400, "invalidLocation");
        }
        assertEquals(listed(project).getString("location"), MAP_LINK);
    }

    @Test(description = "More_info_a location of 2000 characters is kept and one longer is refused", testName = "2ece7e1b-92ad-470c-a6f4-4085c30e6377", priority = 45, groups = "UC-006")
    public void moreInfoALocationOf2000CharactersIsKeptAndOneLongerIsRefused() {
        final @NotNull String project = approvedWith("A1").getString("id");
        final @NotNull String longest = "https://www.google.com/maps/place/" + "a".repeat(2000 - 34);
        locate(project, longest).then().statusCode(200);
        refusedAs(locate(project, longest + "a"), 400, "invalidLocation");
        assertEquals(listed(project).getString("location"), longest);
    }

    @Test(description = "More_info_only whoever edits the project sets its location", testName = "439e43a2-bd78-42fb-a072-a69c0c5c4d07", priority = 46, groups = "UC-006")
    public void moreInfoOnlyWhoeverEditsTheProjectSetsItsLocation() {
        final @NotNull String project = approvedWith("A1").getString("id");
        given(People.in(project).asked()).body(Map.of("location", MAP_LINK)).put("/projects/" + project + "/location").then().statusCode(403);
        assertEquals(listed(project).getString("location"), "");
    }

    @Test(description = "More_info_a finished project refuses a location", testName = "1a4b3819-0d03-4e40-83f8-7d5bc8aaf5d5", priority = 47, groups = "UC-006")
    public void moreInfoAFinishedProjectRefusesALocation() {
        final @NotNull String project = approvedWith("A1").getString("id");
        locate(project, MAP_LINK).then().statusCode(200);
        close(project).then().statusCode(200);
        refusedAs(locate(project, "https://maps.apple.com/?q=Riyadh"), 409, "projectFinished");
        assertEquals(listed(project).getString("location"), MAP_LINK);
    }

    @Test(description = "A unit named nothing is refused", testName = "dde069af-1759-4b40-91e7-4734cf462482", priority = 48, groups = "UC-006")
    public void aUnitNamedNothingIsRefused() {
        final @NotNull String project = Projects.approved();
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "  ")).post("/projects/" + project + "/units"), 400, "invalidName");
    }

    @Test(description = "More_info_whoever edits the project turns selling on and off, which changes no figure", testName = "5e99a8e8-4121-4597-a147-1b4b1a59fdf7", priority = 49, groups = "UC-006")
    public void moreInfoWhoeverEditsTheProjectTurnsSellingOnAndOffWhichChangesNoFigure() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 300));
        final @NotNull String figures = given(Api.asAdmin()).get("/projects/" + project + "/summary").then().statusCode(200).extract().asString();
        assertEquals(listed(project).getBoolean("sells"), false);
        given(People.in(project, "editProject").asked()).body(Map.of("sells", true)).put("/projects/" + project + "/sales").then().statusCode(200);
        assertEquals(listed(project).getBoolean("sells"), true);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/summary").then().statusCode(200).extract().asString(), figures);
        given(Api.asAdmin()).body(Map.of("sells", false)).put("/projects/" + project + "/sales").then().statusCode(200);
        assertEquals(listed(project).getBoolean("sells"), false);
    }

    @Test(description = "More_info_selling is turned on by none but whoever edits the project, nor in a finished project", testName = "602e1cab-f9e8-4eb4-9734-4f450170a8ce", priority = 50, groups = "UC-006")
    public void moreInfoSellingIsTurnedOnByNoneButWhoeverEditsTheProjectNorInAFinishedProject() {
        final @NotNull String project = approvedWith("A1").getString("id");
        given(People.in(project).asked()).body(Map.of("sells", true)).put("/projects/" + project + "/sales").then().statusCode(403);
        close(project).then().statusCode(200);
        refusedAs(given(Api.asAdmin()).body(Map.of("sells", true)).put("/projects/" + project + "/sales"), 409, "projectFinished");
        assertEquals(listed(project).getBoolean("sells"), false);
    }
}
