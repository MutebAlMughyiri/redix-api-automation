// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.users.NewPerson;
import redix.support.Api;
import redix.support.Emails;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.Routes;
import redix.support.Routes.Route;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ManageUsersTest {
    private static @NotNull Response create(final @NotNull String projectId, final @NotNull NewPerson request) {
        return given(Api.asAdmin()).body(request).post("/projects/" + projectId + "/users");
    }

    private static @NotNull Response edit(final @NotNull String userId, final @NotNull String displayName, final @NotNull String mobile, final @NotNull String email) {
        return given(Api.asAdmin()).body(Map.of("displayName", displayName, "mobile", mobile, "email", email)).put("/users/" + userId);
    }

    private static @NotNull Response membership(final @NotNull Person by, final @NotNull String projectId, final @NotNull String userId, final @NotNull String change) {
        return given(by.asked()).post("/projects/" + projectId + "/users/" + userId + "/" + change);
    }

    private static @NotNull Response asAdmin(final @NotNull String projectId, final @NotNull String userId, final @NotNull String change) {
        return given(Api.asAdmin()).post("/projects/" + projectId + "/users/" + userId + "/" + change);
    }

    private static @NotNull JsonPath listedTo(final @NotNull Person person, final @NotNull String projectId) {
        return new JsonPath(given(person.asked()).get("/projects").then().statusCode(200).extract().asString()).setRootPath("find { it.id == '" + projectId + "' }");
    }

    private static void takeOut(final @NotNull String projectId, final @NotNull String userId) {
        given(Api.asAdmin()).delete("/projects/" + projectId + "/users/" + userId + "/permissions/readProject").then().statusCode(200);
    }

    @Test(description = "A manager adds a person holding what was ticked who signs in with a code and sees the project", testName = "effdd74b-61db-45db-a66a-8756796c957a", priority = 1, groups = "UC-007")
    public void aManagerAddsAPersonHoldingWhatWasTickedWhoSignsInWithACodeAndSeesTheProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "recordEntries");
        given(person.asked()).get("/projects").then().statusCode(200)
                .body("find { it.id == '" + project + "' }.permissions", hasItems("readProject", "recordEntries"));
    }

    @Test(description = "A field outside its limit is refused", testName = "f9f18a2a-d91b-467e-8d1d-c09e541531d9", priority = 2, groups = "UC-007")
    public void aFieldOutsideItsLimitIsRefused() {
        final @NotNull String project = Projects.approved();
        refusedAs(create(project, People.request().displayName("n".repeat(101)).build()), 400, "invalidName");
        refusedAs(create(project, People.request().mobile("0".repeat(21)).build()), 400, "invalidMobile");
        refusedAs(create(project, People.request().email("e".repeat(250) + "@x.co").build()), 400, "emailInvalid");
        create(project, People.request().displayName("n".repeat(100)).mobile("+9665" + People.tag() + "0000000").build()).then().statusCode(201);
    }

    @Test(description = "Editing changes the name and mobile", testName = "d3194142-b43e-49eb-84ae-16a859e77170", priority = 3, groups = "UC-007")
    public void editingChangesTheNameAndMobile() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String mobile = "05" + People.tag();
        edit(person.id(), "Renamed Person", mobile, person.email()).then().statusCode(200).body("displayName", equalTo("Renamed Person"))
                .body("mobile", equalTo(People.kept(mobile))).body("email", equalTo(person.email()));
        given(person.asked()).get("/projects").then().statusCode(200);
    }

    @Test(description = "The manager changes a persons email or keeps it", testName = "86b25a1d-c06d-44c3-9291-4e8281ce8075", priority = 4, groups = "UC-007")
    public void theManagerChangesAPersonsEmailOrKeepsIt() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String changed = "changed." + person.email();
        edit(person.id(), "Person", "", changed).then().statusCode(200).body("email", equalTo(changed));
        edit(person.id(), "Person", "", changed).then().statusCode(200).body("email", equalTo(changed));
    }

    @Test(description = "The manager cannot give an email another account holds nor one not well formed", testName = "ecdaa3e0-61e5-4f5c-89c3-e8bd9993d1e8", priority = 5, groups = "UC-007")
    public void theManagerCannotGiveAnEmailAnotherAccountHoldsNorOneNotWellFormed() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Person other = People.in(project);
        refusedAs(edit(person.id(), "Person", "", other.email().toUpperCase()), 409, "emailTaken");
        refusedAs(edit(person.id(), "Person", "", "not-an-email"), 400, "emailInvalid");
        given(Api.asAdmin()).get("/projects/" + project + "/users").then().body("find { it.id == '" + person.id() + "' }.email", equalTo(person.email()));
    }

    @Test(description = "The manager changing a persons email sends the next code there and the one before opens nothing of theirs", testName = "8e141935-df06-4be4-acdd-0e1f51e0c0df", priority = 6, groups = "UC-007")
    public void theManagerChangingAPersonsEmailSendsTheNextCodeThereAndTheOneBeforeOpensNothingOfTheirs() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String code = People.codeFor(person.email());
        final @NotNull String changed = "changed." + person.email();
        edit(person.id(), "Person", "", changed).then().statusCode(200);
        assertNotEquals(People.finish(person.email(), code).then().statusCode(200).extract().path("userId"), person.id());
        assertEquals(People.signIn(changed).userId(), person.id());
    }

    @Test(description = "A code to an address the person asked for still confirms it after the manager changed their email and they signed in again", testName = "b3d55abe-6b94-4aa2-aeaf-3cd468937f7f", priority = 7, groups = "UC-007")
    public void aCodeToAnAddressThePersonAskedForStillConfirmsItAfterTheManagerChangedTheirEmailAndTheySignedInAgain() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String asked = "asked." + person.email();
        final @NotNull String changed = "changed." + person.email();
        final @NotNull String last = Emails.last();
        given(person.asked()).body(Map.of("email", asked)).post("/me/email").then().statusCode(202);
        final @NotNull String code = Emails.codeIn(Emails.next(asked, last));
        edit(person.id(), "Person", "", changed).then().statusCode(200);
        given(person.asked()).get("/projects").then().statusCode(401);
        given(Api.as(People.signIn(changed).accessToken())).body(Map.of("email", asked, "code", code)).post("/me/email/confirm").then().statusCode(204);
        assertEquals(People.signIn(asked).userId(), person.id());
    }

    @Test(description = "A mobile is ascii digits with a leading plus at most", testName = "df1ced5b-5ffd-4f34-b01f-9e68c971ba76", priority = 8, groups = "UC-007")
    public void aMobileIsAsciiDigitsWithALeadingPlusAtMost() {
        final @NotNull String project = Projects.approved();
        for (final String mobile : List.of("٠٥١٢٣٤٥٦٧٨", "05-1234567", "05 1234567", "++966512345678", "0512+34567", "05abc")) {
            refusedAs(create(project, People.request().mobile(mobile).build()), 400, "invalidMobile");
        }
        create(project, People.request().mobile("").build()).then().statusCode(201).body("mobile", equalTo(""));
    }

    @Test(description = "A mobile may start with a plus", testName = "6b630a85-f30d-4453-85d8-7935d4d3a29a", priority = 9, groups = "UC-007")
    public void aMobileMayStartWithAPlus() {
        final @NotNull String mobile = "+9665" + People.tag();
        create(Projects.approved(), People.request().mobile(mobile).build()).then().statusCode(201).body("mobile", equalTo(mobile));
    }

    @Test(description = "An edit cannot give a mobile that is not digits", testName = "af053adb-51b1-4cd0-a125-74ac8643f443", priority = 10, groups = "UC-007")
    public void anEditCannotGiveAMobileThatIsNotDigits() {
        final @NotNull Person person = People.in(Projects.approved());
        refusedAs(edit(person.id(), "Person", "٠٥١٢٣", person.email()), 400, "invalidMobile");
        refusedAs(edit(person.id(), "Person", "05-12", person.email()), 400, "invalidMobile");
    }

    @Test(description = "A bad field creates nothing", testName = "de6a70c4-49af-4408-9457-29b593eef02f", priority = 11, groups = "UC-007")
    public void aBadFieldCreatesNothing() {
        final @NotNull NewPerson request = People.request().mobile("05abc").build();
        refusedAs(create(Projects.approved(), request), 400, "invalidMobile");
        given(Api.as(People.signIn(request.getEmail()).accessToken())).get("/projects").then().statusCode(200).body("size()", equalTo(0));
    }

    @Test(description = "A suppliers mobile is digits on add and on edit", testName = "3296ac2e-b507-4970-993b-89f6546a92d2", priority = 12, groups = "UC-007")
    public void aSuppliersMobileIsDigitsOnAddAndOnEdit() {
        final @NotNull String project = "/projects/" + Projects.approved() + "/suppliers";
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "Cement Co", "mobile", "05-1234")).post(project), 400, "invalidMobile");
        final @NotNull String supplier = given(Api.asAdmin()).body(Map.of("name", "Cement Co", "mobile", "+966512345678")).post(project).then().statusCode(201)
                .extract().path("id");
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "Cement Co", "mobile", "٠٥١٢")).put(project + "/" + supplier), 400, "invalidMobile");
        given(Api.asAdmin()).body(Map.of("name", "Cement Co", "mobile", "0512345678")).put(project + "/" + supplier).then().statusCode(200);
        given(Api.asAdmin()).get(project).then().statusCode(200).body("find { it.id == '" + supplier + "' }.mobile", equalTo("0512345678"));
    }

    @Test(description = "A manager makes someone inactive in his project and active again and he keeps what he holds", testName = "dcf6a8b4-84a3-4b2a-99d6-a675fa543535", priority = 13, groups = "UC-007")
    public void aManagerMakesSomeoneInactiveInHisProjectAndActiveAgainAndHeKeepsWhatHeHolds() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "recordEntries");
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        assertTrue(listedTo(person, project).getBoolean("isInactive"));
        asAdmin(project, person.id(), "enable").then().statusCode(200);
        assertFalse(listedTo(person, project).getBoolean("isInactive"));
        assertTrue(listedTo(person, project).getList("permissions").containsAll(List.of("readProject", "recordEntries")));
    }

    @Test(description = "Every route of a project he is inactive in refuses him as for a project he is not in", testName = "728dfc1b-dd99-4fa8-8d46-ebfe64e2565a", priority = 14, groups = "UC-007")
    public void everyRouteOfAProjectHeIsInactiveInRefusesHimAsForAProjectHeIsNotIn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person inactive = People.in(project, "recordEntries", "addAccounts");
        final @NotNull Person stranger = People.in(Projects.approved(), "recordEntries", "addAccounts");
        asAdmin(project, inactive.id(), "disable").then().statusCode(200);
        final @NotNull List<Route> inProject = Routes.every().stream().filter(route -> route.path().contains("{projectId}") && !route.open()).toList();
        assertTrue(inProject.size() > 80, "the document names " + inProject.size() + " project routes");
        for (final Route route : inProject) {
            final @NotNull String path = route.in(project);
            final int asInactive = given(inactive.asked()).body("{}").request(route.method(), path).statusCode();
            final int asStranger = given(stranger.asked()).body("{}").request(route.method(), path).statusCode();
            assertEquals(asInactive, asStranger, route + " told someone inactive what it did not tell a stranger");
            assertTrue(asInactive >= 400, route + " answered someone inactive " + asInactive);
        }
    }

    @Test(description = "Inactive in one project he works in another with the same session", testName = "6910af18-178a-4274-9412-5fe8f81d4315", priority = 15, groups = "UC-007")
    public void inactiveInOneProjectHeWorksInAnotherWithTheSameSession() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull Person person = People.in(project);
        People.addExisting(other, person.email()).then().statusCode(201);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        given(person.asked()).get("/projects/" + project + "/accounts").then().statusCode(403);
        given(person.asked()).get("/projects/" + other + "/accounts").then().statusCode(200);
    }

    @Test(description = "His project list shows a project he is inactive in saying so and holding nothing", testName = "23a848ad-0dd8-4773-87ae-5248405ac2a3", priority = 16, groups = "UC-007")
    public void hisProjectListShowsAProjectHeIsInactiveInSayingSoAndHoldingNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "recordEntries");
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        assertTrue(listedTo(person, project).getBoolean("isInactive"));
        assertEquals(listedTo(person, project).getList("permissions"), List.of());
    }

    @Test(description = "Someone taken out of a project he was inactive in no longer sees it on his list", testName = "0bd9071c-7bce-4e3a-86d3-0faebb1ca5e7", priority = 17, groups = "UC-007")
    public void someoneTakenOutOfAProjectHeWasInactiveInNoLongerSeesItOnHisList() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        takeOut(project, person.id());
        given(person.asked()).get("/projects").then().statusCode(200).body("id", not(hasItems(project)));
    }

    @Test(description = "Someone inactive in every project signs in and renews as anyone does", testName = "7e3a8486-db1c-4ed0-9922-ac49d5f3a148", priority = 18, groups = "UC-007")
    public void someoneInactiveInEveryProjectSignsInAndRenewsAsAnyoneDoes() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        final @NotNull String refreshToken = People.signIn(person.email()).refreshToken();
        given(Api.anonymous()).body(Map.of("refreshToken", refreshToken)).post("/auth/refresh").then().statusCode(200);
    }

    @Test(description = "A login is no longer disabled or enabled as a whole", testName = "801dd3bf-b798-42f2-b96e-8b8704144bcc", priority = 19, groups = "UC-007")
    public void aLoginIsNoLongerDisabledOrEnabledAsAWhole() {
        final @NotNull Person person = People.in(Projects.approved());
        given(Api.asAdmin()).post("/users/" + person.id() + "/disable").then().statusCode(404);
        given(Api.asAdmin()).post("/users/" + person.id() + "/enable").then().statusCode(404);
        given(person.asked()).get("/projects").then().statusCode(200);
    }

    @Test(description = "The last active manager of a project cannot be made inactive there", testName = "68dfe69f-4eb0-4562-9c40-10bc691721fc", priority = 20, groups = "UC-007")
    public void theLastActiveManagerOfAProjectCannotBeMadeInactiveThere() {
        final @NotNull Registered project = Projects.registered();
        final @NotNull String managerId = project.userId();
        refusedAs(given(project.asked()).post("/projects/" + project.id() + "/users/" + managerId + "/disable"), 409, "lastManager");
        given(Api.asAdmin()).post("/projects/" + project.id() + "/users/" + managerId + "/disable").then().statusCode(403);
        given(project.asked()).get("/projects/" + project.id() + "/accounts").then().statusCode(200);
    }

    @Test(description = "With a second active manager the first can be made inactive and then the second cannot", testName = "a80229d5-1d3c-4e55-8c9a-03ef3fceccdb", priority = 21, groups = "UC-007")
    public void withASecondActiveManagerTheFirstCanBeMadeInactiveAndThenTheSecondCannot() {
        final @NotNull String project = Projects.approved();
        final @NotNull String adminId = People.admin().userId();
        final @NotNull Person second = People.in(project, "grantPermissions", "disableUsers");
        membership(second, project, adminId, "disable").then().statusCode(200);
        refusedAs(membership(second, project, second.id(), "disable"), 409, "lastManager");
        membership(second, project, adminId, "enable").then().statusCode(200);
    }

    @Test(description = "Making someone inactive and active again each write a history line by the manager", testName = "8ef2c7aa-f0e8-4582-940a-4fad784f49be", priority = 22, groups = "UC-007")
    public void makingSomeoneInactiveAndActiveAgainEachWriteAHistoryLineByTheManager() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        asAdmin(project, person.id(), "enable").then().statusCode(200);
        final @NotNull List<Map<String, Object>> lines = History.of(Api.asAdmin(), project, "?area=people");
        final @NotNull String name = History.nameOf(project, person.id());
        assertEquals(History.said(lines.get(0)), "enabled person " + name);
        assertEquals(History.said(lines.get(1)), "disabled person " + name);
        assertEquals(lines.get(0).get("by"), History.nameOf(project, People.admin().userId()));
    }

    @Test(description = "Doing it twice changes nothing", testName = "4762e336-0619-4ffc-b203-e871a8fdb3b9", priority = 23, groups = "UC-007")
    public void doingItTwiceChangesNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        assertTrue(listedTo(person, project).getBoolean("isInactive"));
        asAdmin(project, person.id(), "enable").then().statusCode(200);
        asAdmin(project, person.id(), "enable").then().statusCode(200);
        assertFalse(listedTo(person, project).getBoolean("isInactive"));
    }

    @Test(description = "Row190_many disables at the same moment all answer as saved and keep one row", testName = "5127eb2b-6658-450e-b953-3ad1e88073e0", priority = 24, groups = "UC-007")
    public void row190ManyDisablesAtTheSameMomentAllAnswerAsSavedAndKeepOneRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        assertEquals(IntStream.range(0, 8).parallel().map(i -> asAdmin(project, person.id(), "disable").statusCode()).boxed().distinct().toList(), List.of(200));
        assertTrue(listedTo(person, project).getBoolean("isInactive"));
        asAdmin(project, person.id(), "enable").then().statusCode(200);
        assertFalse(listedTo(person, project).getBoolean("isInactive"), "one enable undoes them all, so one row was kept");
    }

    @Test(description = "Row190_many enables at the same moment all answer as saved active and write one history line", testName = "b010036e-5fe1-47c1-8cb0-1302c8451b3e", priority = 25, groups = "UC-007")
    public void row190ManyEnablesAtTheSameMomentAllAnswerAsSavedActiveAndWriteOneHistoryLine() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        assertEquals(IntStream.range(0, 8).parallel().map(i -> asAdmin(project, person.id(), "enable").statusCode()).boxed().distinct().toList(), List.of(200));
        assertFalse(listedTo(person, project).getBoolean("isInactive"));
    }

    @Test(description = "Only whoever disables users makes someone inactive or active", testName = "4e564e7a-2f87-4588-be22-13f4eb728de3", priority = 26, groups = "UC-007")
    public void onlyWhoeverDisablesUsersMakesSomeoneInactiveOrActive() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Person member = People.in(project, "editProject", "editUsers");
        membership(member, project, person.id(), "disable").then().statusCode(403);
        membership(People.in(project, "disableUsers"), project, person.id(), "disable").then().statusCode(200);
        membership(member, project, person.id(), "enable").then().statusCode(403);
    }

    @Test(description = "Someone not in the project is not found", testName = "3a276c6c-b3c8-4a9f-883e-de2fbace770d", priority = 27, groups = "UC-007")
    public void someoneNotInTheProjectIsNotFound() {
        final @NotNull Person stranger = People.in(Projects.approved());
        final @NotNull String project = Projects.approved();
        asAdmin(project, stranger.id(), "disable").then().statusCode(404);
        asAdmin(project, stranger.id(), "enable").then().statusCode(404);
    }

    @Test(description = "Taking someone out of the project ends his being inactive there so added again he arrives active", testName = "6812ca61-54d2-4c54-a253-4e24a10a8cb5", priority = 28, groups = "UC-007")
    public void takingSomeoneOutOfTheProjectEndsHisBeingInactiveThereSoAddedAgainHeArrivesActive() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        asAdmin(project, person.id(), "disable").then().statusCode(200);
        takeOut(project, person.id());
        People.addExisting(project, person.email()).then().statusCode(201);
        assertFalse(listedTo(person, project).getBoolean("isInactive"));
        given(person.asked()).get("/projects/" + project + "/accounts").then().statusCode(200);
    }

    @Test(description = "A user answer says inactive for each project and nothing for the whole login", testName = "6010e6a4-aa11-4aa0-a109-9da3a7fecce6", priority = 29, groups = "UC-007")
    public void aUserAnswerSaysInactiveForEachProjectAndNothingForTheWholeLogin() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull Person person = People.in(project);
        People.addExisting(other, person.email()).then().statusCode(201);
        final @NotNull JsonPath user = asAdmin(project, person.id(), "disable").then().statusCode(200).extract().jsonPath();
        assertTrue(user.getBoolean("projects.find { it.projectId == '" + project + "' }.isInactive"));
        assertFalse(user.getMap("").containsKey("isActive"), "the login carries no isActive of its own");
        final @NotNull JsonPath there = given(Api.asAdmin()).get("/projects/" + other + "/users").then().statusCode(200).extract().jsonPath();
        assertFalse(there.getBoolean("find { it.id == '" + person.id() + "' }.projects.find { it.projectId == '" + other + "' }.isInactive"));
    }

    @Test(description = "Someone with no role over a login cannot change it", testName = "e76a7d0a-a78a-4da5-9e61-4ab714fd9c38", priority = 30, groups = "UC-007")
    public void someoneWithNoRoleOverALoginCannotChangeIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Person member = People.in(project, "recordEntries");
        given(member.asked()).body(Map.of("displayName", "Taken", "mobile", "", "email", person.email())).put("/users/" + person.id()).then().statusCode(403);
        given(person.asked()).get("/projects").then().statusCode(200);
    }

    @Test(description = "A manager cannot change someone in another project", testName = "4d0aaf34-cd96-4bc7-8e87-cb5ce7d60763", priority = 31, groups = "UC-007")
    public void aManagerCannotChangeSomeoneInAnotherProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        People.addExisting(Projects.approved(), person.email()).then().statusCode(201);
        final @NotNull Person manager = People.in(project, "editUsers");
        refusedAs(given(manager.asked()).body(Map.of("displayName", "Taken", "mobile", "", "email", person.email())).put("/users/" + person.id()), 403, "otherProject");
    }

    @Test(description = "A manager cannot take over the admin", testName = "4ecaf3e1-eca0-4582-b232-179f4fe901f9", priority = 32, groups = "UC-007")
    public void aManagerCannotTakeOverTheAdmin() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person manager = People.in(project, "editUsers");
        final @NotNull String adminId = People.admin().userId();
        refusedAs(given(manager.asked()).body(Map.of("displayName", "Taken", "mobile", "", "email", "taken@redix.test")).put("/users/" + adminId), 403, "otherProject");
    }

    @Test(description = "Every change is in the history", testName = "11e0f363-9a36-4ce7-9df4-2384a719cbb2", priority = 33, groups = "UC-007")
    public void everyChangeIsInTheHistory() {
        final @NotNull Person person = People.in(Projects.approved());
        edit(person.id(), "Renamed " + person.id(), "", person.email()).then().statusCode(200);
        final @NotNull Map<String, Object> line = History.mine(person.asked()).get(0);
        assertEquals(line.get("kind"), "changed");
        assertTrue(line.get("about").toString().contains("Renamed " + person.id()), line.toString());
    }

    @Test(description = "A mobile another account holds is refused", testName = "14958336-1dc3-40fe-92f7-c747211bd376", priority = 34, groups = "UC-007")
    public void aMobileAnotherAccountHoldsIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull NewPerson first = People.request().build();
        create(project, first).then().statusCode(201);
        refusedAs(create(project, People.request().mobile(first.getMobile()).build()), 409, "mobileTaken");
        refusedAs(edit(People.in(project).id(), "Person", first.getMobile(), "free" + People.tag() + "@redix.test"), 409, "mobileTaken");
    }

    @Test(description = "Each person says when they were last seen or never before their first sign in", testName = "121477b9-37d7-48f8-80ee-afd12f35f972", priority = 35, groups = "UC-007")
    public void eachPersonSaysWhenTheyWereLastSeenOrNeverBeforeTheirFirstSignIn() {
        final @NotNull String project = Projects.approved();
        final @NotNull NewPerson request = People.request().build();
        final @NotNull String id = create(project, request).then().statusCode(201).extract().path("id");
        final @NotNull String path = "find { it.id == '" + id + "' }.lastSeenAt";
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/users").then().statusCode(200).extract().path(path), "1900-01-01T00:00:00Z");
        People.signIn(request.getEmail());
        final @NotNull String seen = given(Api.asAdmin()).get("/projects/" + project + "/users").then().statusCode(200).extract().path(path);
        assertTrue(Duration.between(Instant.parse(seen), Instant.now()).abs().toMinutes() < 2, "last seen at " + seen);
        given(Api.asAdmin()).body(Map.of("roleName", "مراقب")).put("/projects/" + project + "/users/" + id + "/role-name").then().statusCode(200).body("lastSeenAt", equalTo(seen));
    }

    @Test(description = "A holder of edit users alone changes a persons name and a member without it cannot", testName = "2a30a3ad-5354-4418-bc93-6e30f8bf8a08", priority = 36, groups = "UC-007")
    public void aHolderOfEditUsersAloneChangesAPersonsNameAndAMemberWithoutItCannot() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull Map<String, String> renamed = Map.of("displayName", "Renamed Person", "mobile", "05" + People.tag(), "email", person.email());
        given(People.in(project).asked()).body(renamed).put("/users/" + person.id()).then().statusCode(403);
        given(People.in(project, "editUsers").asked()).body(renamed).put("/users/" + person.id()).then().statusCode(200).body("displayName", equalTo("Renamed Person"));
    }

    @Test(description = "Renaming a persons role takes edit users alone and name roles alone cannot", testName = "024b9554-dcca-4f7c-ae34-2f33fa824726", priority = 37, groups = "UC-007")
    public void renamingAPersonsRoleTakesEditUsersAloneAndNameRolesAloneCannot() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String path = "/projects/" + project + "/users/" + person.id() + "/role-name";
        given(People.in(project, "nameRoles").asked()).body(Map.of("roleName", "Site lead")).put(path).then().statusCode(403);
        given(person.asked()).get("/projects").then().body("find { it.id == '" + project + "' }.roleName", equalTo(""));
        given(People.in(project, "editUsers").asked()).body(Map.of("roleName", "Site lead")).put(path).then().statusCode(200);
        given(person.asked()).get("/projects").then().body("find { it.id == '" + project + "' }.roleName", equalTo("Site lead"));
    }
}
