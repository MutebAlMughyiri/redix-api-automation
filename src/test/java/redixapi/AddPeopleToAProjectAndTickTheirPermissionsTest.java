// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.users.NewPerson;
import redix.support.Admin;
import redix.support.Api;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class AddPeopleToAProjectAndTickTheirPermissionsTest {
    private static @NotNull Response create(final @NotNull String projectId, final @NotNull NewPerson request) {
        return given(Api.asAdmin()).body(request).post("/projects/" + projectId + "/users");
    }

    private static @NotNull Response tick(final @NotNull String projectId, final @NotNull String userId, final @NotNull String permission) {
        return given(Api.asAdmin()).post("/projects/" + projectId + "/users/" + userId + "/permissions/" + permission);
    }

    private static @NotNull Response untick(final @NotNull String projectId, final @NotNull String userId, final @NotNull String permission) {
        return given(Api.asAdmin()).delete("/projects/" + projectId + "/users/" + userId + "/permissions/" + permission);
    }

    private static void addExisting(final @NotNull String projectId, final @NotNull Person person) {
        People.addExisting(projectId, person.email()).then().statusCode(201);
    }

    private static @NotNull List<String> permissionsOf(final @NotNull Person person, final @NotNull String projectId) {
        return given(person.asked()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + projectId + "' }.permissions");
    }

    private static @NotNull JsonPath user(final @NotNull String projectId, final @NotNull String userId) {
        return new JsonPath(given(Api.asAdmin()).get("/projects/" + projectId + "/users").then().statusCode(200).extract().asString())
                .setRootPath("find { it.id == '" + userId + "' }");
    }

    private static @NotNull String tableIn(final @NotNull String projectId) {
        return Structure.addTable(projectId, Structure.itemId(projectId, Structure.ITEM), "Table " + System.nanoTime());
    }

    private static @NotNull List<Integer> atOnce(final @NotNull Supplier<Response> request) {
        return IntStream.range(0, 8).parallel().mapToObj(i -> request.get().statusCode()).distinct().toList();
    }

    @Test(description = "A user sees only their projects", testName = "dc6df5d5-9718-47d5-8b58-81cd9e9730d2", priority = 1, groups = "UC-008")
    public void aUserSeesOnlyTheirProjects() {
        final @NotNull String project = Projects.approved();
        Projects.approved();
        final @NotNull Person person = People.in(project);
        given(person.asked()).get("/projects").then().statusCode(200).body("id", equalTo(List.of(project)));
    }

    @Test(description = "Adding a person keeps the email the manager typed", testName = "1a41cc51-a3eb-4d6e-a61b-8e7e8c37e284", priority = 2, groups = "UC-008")
    public void addingAPersonKeepsTheEmailTheManagerTyped() {
        final @NotNull NewPerson request = People.request().build();
        create(Projects.approved(), People.request().email("  " + request.getEmail() + "  ").build()).then().statusCode(201).body("email", equalTo(request.getEmail()));
    }

    @Test(description = "Adding a person needs a well formed email and creates nothing without", testName = "eb880a29-4a60-4711-ba5e-b375f84d5a68", priority = 3, groups = "UC-008")
    public void addingAPersonNeedsAWellFormedEmailAndCreatesNothingWithout() {
        final @NotNull String project = Projects.approved();
        for (final String email : List.of("", "no-at-sign", "two@@redix.test", "spaces in@redix.test")) {
            refusedAs(create(project, People.request().email(email).build()), 400, "emailInvalid");
        }
    }

    @Test(description = "Someone already in REDIX is added by their email with their own name and mobile", testName = "070d0873-d82f-401e-bd11-fe40d0386ef7", priority = 4, groups = "UC-008")
    public void someoneAlreadyInRedixIsAddedByTheirEmailWithTheirOwnNameAndMobile() {
        final @NotNull NewPerson typed = People.request().build();
        final @NotNull Person person = People.in(Projects.approved(), typed);
        final @NotNull String other = Projects.approved();
        create(other, People.bareRequest("recordEntries").email(person.email().toUpperCase()).build()).then().statusCode(201).body("id", equalTo(person.id()))
                .body("displayName", equalTo(typed.getDisplayName())).body("mobile", equalTo(People.kept(typed.getMobile())))
                .body("projects.find { it.projectId == '" + other + "' }.permissions", equalTo(List.of("readProject", "recordEntries")));
    }

    @Test(description = "A refused person names the first field wrong in the order the form has them", testName = "dae88848-3507-4539-baf4-ca9a7823ffbd", priority = 5, groups = "UC-008")
    public void aRefusedPersonNamesTheFirstFieldWrongInTheOrderTheFormHasThem() {
        final @NotNull String project = Projects.approved();
        refusedAs(create(project, People.request().displayName("n".repeat(101)).mobile("05-x").email("").build()), 400, "invalidName");
        refusedAs(create(project, People.request().mobile("05-x").email("").build()), 400, "invalidMobile");
        refusedAs(create(project, People.request().email("").build()), 400, "emailInvalid");
    }

    @Test(description = "Permissions follow what is ticked in each project", testName = "70f857e4-72dd-4128-af5d-4c14e0711dd4", priority = 6, groups = "UC-008")
    public void permissionsFollowWhatIsTickedInEachProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull Person person = People.in(project, "recordEntries");
        addExisting(other, person);
        tick(other, person.id(), "approveEntries").then().statusCode(200);
        assertTrue(permissionsOf(person, project).contains("recordEntries") && !permissionsOf(person, project).contains("approveEntries"));
        assertTrue(permissionsOf(person, other).contains("approveEntries") && !permissionsOf(person, other).contains("recordEntries"));
    }

    @Test(description = "A manager sees only their projects people and none of their other projects", testName = "d42b2bff-ffc9-416b-a6b6-ec75204dfeb6", priority = 7, groups = "UC-008")
    public void aManagerSeesOnlyTheirProjectsPeopleAndNoneOfTheirOtherProjects() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Person elsewhere = People.in(other);
        addExisting(other, person);
        final @NotNull Person manager = People.in(project, "seeUsers");
        final @NotNull JsonPath people = given(manager.asked()).get("/projects/" + project + "/users").then().statusCode(200).extract().jsonPath();
        assertFalse(people.getList("id").contains(elsewhere.id()));
        assertEquals(people.getList("find { it.id == '" + person.id() + "' }.projects.projectId"), List.of(project));
        given(manager.asked()).get("/projects/" + other + "/users").then().statusCode(403);
    }

    @Test(description = "A person added holds what was ticked and seeing the project", testName = "af8d3ccf-63c9-4b23-a6d1-cb64a2847fa5", priority = 8, groups = "UC-008")
    public void aPersonAddedHoldsWhatWasTickedAndSeeingTheProject() {
        final @NotNull String project = Projects.approved();
        create(project, People.bareRequest("recordEntries", "seeReports").build()).then().statusCode(201)
                .body("projects[0].permissions", equalTo(List.of("readProject", "recordEntries", "seeReports")));
    }

    @Test(description = "A new person cannot be given the admins permission", testName = "02f52ad0-be1d-4eb7-bf25-33cdfc8746b4", priority = 9, groups = "UC-008")
    public void aNewPersonCannotBeGivenTheAdminsPermission() {
        final @NotNull NewPerson request = People.request("approveProjects").build();
        refusedAs(create(Projects.approved(), request), 400, "invalidPermission");
        given(Api.as(People.signIn(request.getEmail()).accessToken())).get("/projects").then().statusCode(200).body("size()", equalTo(0));
    }

    @Test(description = "Someone already in REDIX added with only their email sees the project", testName = "a665033f-e1db-4ae5-8119-ba44d7cfb3a3", priority = 10, groups = "UC-008")
    public void someoneAlreadyInRedixAddedWithOnlyTheirEmailSeesTheProject() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String other = Projects.approved();
        addExisting(other, person);
        assertEquals(permissionsOf(person, other), Stream.concat(Stream.of("readProject"), People.EVERY_MEMBER.stream()).toList());
    }

    @Test(description = "A person with no name typed goes by their email until they type one", testName = "2a3b3538-4158-45bc-ba0e-e53e8721d966", priority = 11, groups = "UC-008")
    public void aPersonWithNoNameTypedGoesByTheirEmailUntilTheyTypeOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull String email = "unnamed" + People.tag() + "@redix.test";
        final @NotNull Person person = People.in(project, People.request().displayName("").email(email).build());
        assertEquals(user(project, person.id()).getString("displayName"), email);
        given(person.asked()).body(Map.of("displayName", "Typed Name", "mobile", "")).put("/me").then().statusCode(204);
        assertEquals(user(project, person.id()).getString("displayName"), "Typed Name");
    }

    @Test(description = "Ticking gives one permission and unticking takes one", testName = "f0a57567-b927-4327-8f8d-5dd9941a302d", priority = 12, groups = "UC-008")
    public void tickingGivesOnePermissionAndUntickingTakesOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project);
        tick(project, person.id(), "recordEntries").then().statusCode(200);
        tick(project, person.id(), "recordEntries").then().statusCode(200);
        assertEquals(permissionsOf(person, project), List.of("readProject", "recordEntries"));
        untick(project, person.id(), "recordEntries").then().statusCode(200);
        assertEquals(permissionsOf(person, project), List.of("readProject"));
    }

    @Test(description = "Unticking see the project takes them out of the project", testName = "2f1bc09f-33a4-46d3-8507-c6ae5944e600", priority = 13, groups = "UC-008")
    public void untickingSeeTheProjectTakesThemOutOfTheProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "recordEntries");
        untick(project, person.id(), "readProject").then().statusCode(200);
        given(person.asked()).get("/projects").then().statusCode(200).body("id", not(hasItem(project)));
        given(person.asked()).get("/projects/" + project + "/accounts").then().statusCode(403);
        given(Api.asAdmin()).get("/projects/" + project + "/users").then().body("id", not(hasItem(person.id())));
    }

    @Test(description = "Row190_many ticks of one permission at the same moment all answer as saved and keep one row", testName = "5a622b3e-f598-4a11-9129-b492ab03ae9a", priority = 14, groups = "UC-008")
    public void row190ManyTicksOfOnePermissionAtTheSameMomentAllAnswerAsSavedAndKeepOneRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project);
        assertEquals(atOnce(() -> tick(project, person.id(), "recordEntries")), List.of(200));
        assertEquals(permissionsOf(person, project), List.of("readProject", "recordEntries"));
        untick(project, person.id(), "recordEntries").then().statusCode(200);
        assertEquals(permissionsOf(person, project), List.of("readProject"), "one untick takes it, so one row was kept");
    }

    @Test(description = "Row190_many unticks of one permission at the same moment all answer as done and leave no row", testName = "387d9d74-3191-47ae-a025-b119063def3f", priority = 15, groups = "UC-008")
    public void row190ManyUnticksOfOnePermissionAtTheSameMomentAllAnswerAsDoneAndLeaveNoRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project, "recordEntries");
        assertEquals(atOnce(() -> untick(project, person.id(), "recordEntries")), List.of(200));
        assertEquals(permissionsOf(person, project), List.of("readProject"));
    }

    @Test(description = "Row190_many first role names at the same moment all answer as saved and keep one row", testName = "9482a860-c333-44ea-a80f-4d81cab26df9", priority = 16, groups = "UC-008")
    public void row190ManyFirstRoleNamesAtTheSameMomentAllAnswerAsSavedAndKeepOneRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        assertEquals(atOnce(() -> given(Api.asAdmin()).body(Map.of("roleName", "Site engineer")).put("/projects/" + project + "/users/" + person.id() + "/role-name")),
                List.of(200));
        given(person.asked()).get("/projects").then().body("find { it.id == '" + project + "' }.roleName", equalTo("Site engineer"));
    }

    @Test(description = "Row190_a save refused for anything but the same row twice is still refused", testName = "187f4253-dff6-4533-960b-f60c75fec446", priority = 17, groups = "UC-008")
    public void row190ASaveRefusedForAnythingButTheSameRowTwiceIsStillRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project);
        assertEquals(atOnce(() -> tick(project, person.id(), "approveProjects")), List.of(400));
        assertEquals(atOnce(() -> given(Api.asAdmin()).body(Map.of("roleName", "r".repeat(51))).put("/projects/" + project + "/users/" + person.id() + "/role-name")),
                List.of(400));
        assertEquals(permissionsOf(person, project), List.of("readProject"));
    }

    @Test(description = "Row190_a change to a row no longer there is still refused", testName = "e804beda-7441-480e-a54b-1429c1da4f0a", priority = 18, groups = "UC-008")
    public void row190AChangeToARowNoLongerThereIsStillRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String table = tableIn(project);
        given(Api.asAdmin()).delete("/projects/" + project + "/items/" + Structure.itemId(project, Structure.ITEM) + "/tables/" + table).then().statusCode(200);
        assertEquals(atOnce(() -> People.seeTables(project, person.id(), false, table)), List.of(404));
        untick(project, person.id(), "readProject").then().statusCode(200);
        assertEquals(atOnce(() -> tick(project, person.id(), "recordEntries")), List.of(404));
    }

    @Test(description = "Row190_many unticks of one table at the same moment all answer as done and leave it unticked", testName = "f710b9a6-26d1-4f7e-ba2a-8763b773784b", priority = 19, groups = "UC-008")
    public void row190ManyUnticksOfOneTableAtTheSameMomentAllAnswerAsDoneAndLeaveItUnticked() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String table = tableIn(project);
        assertEquals(atOnce(() -> People.seeTables(project, person.id(), false, table)), List.of(200));
        assertEquals(user(project, person.id()).getList("projects[0].unseenTables"), List.of(table));
    }

    @Test(description = "The admins permission or an unknown name is refused", testName = "324b869f-d80e-4471-8f4c-3f775fd49990", priority = 20, groups = "UC-008")
    public void theAdminsPermissionOrAnUnknownNameIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project);
        refusedAs(tick(project, person.id(), "approveProjects"), 400, "invalidPermission");
        refusedAs(tick(project, person.id(), "flyToTheMoon"), 400, "invalidPermission");
        assertEquals(permissionsOf(person, project), List.of("readProject"));
    }

    @Test(description = "The last who grants permissions cannot lose it", testName = "910a1c42-8a40-4d1c-922d-f9e82fc01612", priority = 21, groups = "UC-008")
    public void theLastWhoGrantsPermissionsCannotLoseIt() {
        final @NotNull Projects.Registered project = Projects.registered();
        final @NotNull String managerId = project.userId();
        refusedAs(given(project.asked()).delete("/projects/" + project.id() + "/users/" + managerId + "/permissions/grantPermissions"), 409, "lastManager");
        refusedAs(given(project.asked()).delete("/projects/" + project.id() + "/users/" + managerId + "/permissions/readProject"), 409, "lastManager");
        given(project.asked()).get("/projects/" + project.id() + "/users").then().statusCode(200);
    }

    @Test(description = "With a second manager the first can leave", testName = "b099c879-b73d-4f36-a147-e8ebef5a1cb9", priority = 22, groups = "UC-008")
    public void withASecondManagerTheFirstCanLeave() {
        final @NotNull String project = Projects.approved();
        final @NotNull String adminId = People.admin().userId();
        final @NotNull Person second = People.in(project, "grantPermissions");
        given(second.asked()).delete("/projects/" + project + "/users/" + adminId + "/permissions/grantPermissions").then().statusCode(200);
        refusedAs(given(second.asked()).delete("/projects/" + project + "/users/" + second.id() + "/permissions/grantPermissions"), 409, "lastManager");
        given(second.asked()).post("/projects/" + project + "/users/" + adminId + "/permissions/grantPermissions").then().statusCode(200);
    }

    @Test(description = "A manager inactive in the project does not count as the one who stays", testName = "7ec02a72-77b7-4354-a901-92e4ed817847", priority = 23, groups = "UC-008")
    public void aManagerInactiveInTheProjectDoesNotCountAsTheOneWhoStays() {
        final @NotNull String project = Projects.approved();
        final @NotNull String adminId = People.admin().userId();
        final @NotNull Person second = People.in(project, "grantPermissions");
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + second.id() + "/disable").then().statusCode(200);
        refusedAs(untick(project, adminId, "grantPermissions"), 409, "lastManager");
    }

    @Test(description = "The people of a project are listed those active there first by name", testName = "583a3916-4262-4c0a-8ada-9f240663bb3c", priority = 24, groups = "UC-008")
    public void thePeopleOfAProjectAreListedThoseActiveThereFirstByName() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person zed = People.in(project, People.request().displayName("Zed " + System.nanoTime()).build());
        final @NotNull Person amy = People.in(project, People.request().displayName("Amy " + System.nanoTime()).build());
        final @NotNull Person bob = People.in(project, People.request().displayName("Bob " + System.nanoTime()).build());
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + amy.id() + "/disable").then().statusCode(200);
        final @NotNull List<String> order = given(Api.asAdmin()).get("/projects/" + project + "/users").then().statusCode(200).extract().path("id");
        assertTrue(order.indexOf(bob.id()) < order.indexOf(zed.id()) && order.indexOf(zed.id()) < order.indexOf(amy.id()), "listed " + order);
        assertEquals(order.getLast(), amy.id());
    }

    @Test(description = "Every permission change is in the history", testName = "f26caba8-21d3-41cb-b93a-f7faec753f0f", priority = 25, groups = "UC-008")
    public void everyPermissionChangeIsInTheHistory() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + person.id() + "/permissions/approveEntries").then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + person.id() + "/permissions/approveEntries").then().statusCode(200);
        final @NotNull List<Map<String, Object>> lines = History.of(Api.asAdmin(), project, "?area=people");
        assertEquals(History.said(lines.get(0)), "taken permission approveEntries");
        assertEquals(History.said(lines.get(1)), "given permission approveEntries");
        assertEquals(lines.get(0).get("about"), History.nameOf(project, person.id()));
    }

    @Test(description = "Someone already in the project or the admin is refused", testName = "1cb111f2-357d-418d-a5b6-4a2e02b53f66", priority = 26, groups = "UC-008")
    public void someoneAlreadyInTheProjectOrTheAdminIsRefused() {
        final @NotNull String project = Projects.approved();
        refusedAs(People.addExisting(project, People.in(project).email()), 409, "alreadyInProject");
        refusedAs(People.addExisting(Projects.registered().id(), Admin.email()), 403, "forbidden");
        final @NotNull Projects.Registered registered = Projects.registered();
        refusedAs(given(registered.asked()).body(Map.of("email", Admin.email())).post("/projects/" + registered.id() + "/users"), 409, "adminNotAdded");
    }

    @Test(description = "A manager types what someone is called in the project of at most 50 letters and that person reads it", testName = "409e9472-736e-40d5-b1db-76ead00600ae", priority = 27, groups = "UC-008")
    public void aManagerTypesWhatSomeoneIsCalledInTheProjectOfAtMost50LettersAndThatPersonReadsIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String longest = "م".repeat(50);
        for (final @NotNull List<String> typed : List.of(List.of("  مشرف مالي  ", "مشرف مالي"), List.of(longest, longest), List.of("", ""))) {
            given(Api.asAdmin()).body(Map.of("roleName", typed.get(0))).put("/projects/" + project + "/users/" + person.id() + "/role-name").then().statusCode(200)
                    .body("projects[0].roleName", equalTo(typed.get(1)));
            given(person.asked()).get("/projects").then().body("find { it.id == '" + project + "' }.roleName", equalTo(typed.get(1)));
        }
        refusedAs(given(Api.asAdmin()).body(Map.of("roleName", longest + "م")).put("/projects/" + project + "/users/" + person.id() + "/role-name"), 400, "invalidRoleName");
        final @NotNull Person outside = People.in(Projects.approved());
        given(Api.asAdmin()).body(Map.of("roleName", "مشرف")).put("/projects/" + project + "/users/" + outside.id() + "/role-name").then().statusCode(404);
    }

    @Test(description = "Adding a person past the seven asks to grant permissions a table left unticked to tick tables and a role name to name roles", testName = "66c63527-33ed-4233-9627-410a348fbeb8", priority = 28, groups = "UC-008")
    public void addingAPersonPastTheSevenAsksToGrantPermissionsATableLeftUntickedToTickTablesAndARoleNameToNameRoles() {
        final @NotNull String project = Projects.approved();
        final @NotNull String table = tableIn(project);
        final @NotNull Person adder = People.in(project, "addUsers");
        for (final @NotNull NewPerson refused : List.of(People.request("recordEntries").build(), People.request().unseenTableIds(List.of(table)).build(), People.request().roleName("Site engineer").build())) {
            given(adder.asked()).body(refused).post("/projects/" + project + "/users").then().statusCode(403);
        }
        given(adder.asked()).body(People.request().build()).post("/projects/" + project + "/users").then().statusCode(201);
        given(People.in(project, "addUsers", "grantPermissions", "tickTables", "nameRoles").asked()).body(People.request("recordEntries").unseenTableIds(List.of(table)).roleName("Site engineer").build())
                .post("/projects/" + project + "/users").then().statusCode(201);
    }

    @Test(description = "A retired permission is ticked by no one and adds no one", testName = "fcd540f1-55ed-40c9-bff1-bfb52b60a28a", priority = 29, groups = "UC-008")
    public void aRetiredPermissionIsTickedByNoOneAndAddsNoOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project);
        for (final @NotNull String retired : List.of("manageUsers", "manageProject", "manageStructure", "manageSettings", "attachFiles", "moveMoney", "manageProjectFiles",
                "seeAllCapital", "seeChosenCapital")) {
            refusedAs(tick(project, person.id(), retired), 400, "invalidPermission");
        }
        refusedAs(create(project, People.bareRequest("manageUsers").build()), 400, "badRequest");
        assertEquals(permissionsOf(person, project), List.of("readProject"));
        tick(project, person.id(), "transferMoney").then().statusCode(200);
    }

    @Test(description = "A permission there is none of cannot be taken, and a person added with a role name over the limit is refused", testName = "e0d10f73-6be5-4b0c-8e29-f573947fb097", priority = 30, groups = "UC-008")
    public void aPermissionThereIsNoneOfCannotBeTakenAndAPersonAddedWithARoleNameOverTheLimitIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        refusedAs(given(Api.asAdmin()).delete("/projects/" + project + "/users/" + person.id() + "/permissions/flyDrones"), 400, "invalidPermission");
        refusedAs(given(Api.asAdmin()).body(People.request().roleName("r".repeat(51)).build()).post("/projects/" + project + "/users"),
                400, "invalidRoleName");
    }

    @Test(description = "Taking a person out asks to remove users and unticking anything else to grant permissions", testName = "f8e54bb7-0715-4e39-8874-024e1a48f2f9", priority = 31,
            groups = "UC-008")
    public void takingAPersonOutAsksToRemoveUsersAndUntickingAnythingElseToGrantPermissions() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "recordEntries");
        final @NotNull String permissions = "/projects/" + project + "/users/" + person.id() + "/permissions/";
        final @NotNull Person granter = People.in(project, "grantPermissions");
        given(granter.asked()).delete(permissions + "readProject").then().statusCode(403);
        given(granter.asked()).delete(permissions + "ReadProject").then().statusCode(403);
        final @NotNull Person remover = People.in(project, "removeUsers");
        given(remover.asked()).delete(permissions + "recordEntries").then().statusCode(403);
        given(remover.asked()).delete(permissions + "readProject").then().statusCode(200);
        given(Api.asAdmin()).get("/projects/" + project + "/users").then().body("id", not(hasItem(person.id())));
    }
}
