// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class AskForAPermissionChangeTest {
    private static @NotNull String requests(final @NotNull String projectId) {
        return "/projects/" + projectId + "/permission-requests";
    }

    /** What as asking for gives and takes, with reason, answers. */
    private static @NotNull Response ask(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull List<String> gives, final @NotNull List<String> takes, final @NotNull String reason) {
        return given(as).body(Map.of("gives", gives, "takes", takes, "reason", reason)).post(requests(projectId));
    }

    /** The id of the request as made, asking for gives with reason. */
    private static @NotNull String asked(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull List<String> gives) {
        return ask(as, projectId, gives, List.of(), "I record the expenses").then().statusCode(201).extract().path("id");
    }

    private static @NotNull List<String> permissionsOf(final @NotNull Person person, final @NotNull String projectId) {
        return given(person.asked()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + projectId + "' }.permissions");
    }

    /** What as was told about projectId, by kind: only that project's, as every other test tells the admin about its own projects at once. */
    private static @NotNull List<String> toldOf(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.projectId == '" + projectId + "' }.kind");
    }

    /** Whether as's newest notice of kind about projectId is read. */
    private static boolean isRead(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String kind) {
        return given(as).get("/notifications").then().statusCode(200).extract().path("find { it.projectId == '" + projectId + "' && it.kind == '" + kind + "' }.isRead");
    }

    private static @NotNull JsonPath waiting(final @NotNull String projectId) {
        return given(Api.asAdmin()).get(requests(projectId)).then().statusCode(200).extract().jsonPath();
    }

    @Test(description = "Asking changes nothing until a manager decides and the managers are told", testName = "be349b1a-ebdc-4aa8-8258-1a665e8cb071", priority = 1, groups = "UC-009")
    public void askingChangesNothingUntilAManagerDecidesAndTheManagersAreTold() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "seeReports");
        final int told = toldOf(Api.asAdmin(), project).size();

        ask(person.asked(), project, List.of("recordEntries"), List.of("seeReports"), "I record the expenses").then().statusCode(201)
                .body("status", equalTo("waiting")).body("reason", equalTo("I record the expenses"));

        assertTrue(permissionsOf(person, project).contains("seeReports") && !permissionsOf(person, project).contains("recordEntries"),
                "asking changed what the person holds");
        assertEquals(toldOf(Api.asAdmin(), project).size(), told + 1, "the manager was not told");
        assertTrue(toldOf(Api.asAdmin(), project).contains("permissionRequested"), "the manager's notice is not a permission request");
        final @NotNull JsonPath listed = waiting(project);
        assertEquals(listed.getList("gives"), List.of(List.of("recordEntries")));
        assertEquals(listed.getList("takes"), List.of(List.of("seeReports")));
        assertFalse(listed.getString("[0].displayName").isEmpty(), "the request does not name who asked");
        assertEquals(given(person.asked()).get(requests(project) + "/mine").then().statusCode(200).extract().jsonPath().getList("status"), List.of("waiting"));
    }

    @Test(description = "An approved request is applied as ticking is and the person is told", testName = "681d8172-b1f7-4785-b974-be5df5f57beb", priority = 2, groups = "UC-009")
    public void anApprovedRequestIsAppliedAsTickingIsAndThePersonIsTold() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "seeReports");
        final @NotNull String request = ask(person.asked(), project, List.of("recordEntries", "transferMoney"), List.of("seeReports"), "I record the expenses")
                .then().statusCode(201).extract().path("id");

        given(Api.asAdmin()).post(requests(project) + "/" + request + "/approve").then().statusCode(200);

        final @NotNull List<String> held = permissionsOf(person, project);
        assertTrue(held.containsAll(List.of("recordEntries", "transferMoney", "readProject")) && !held.contains("seeReports"), "held after approval: " + held);
        assertTrue(toldOf(person.asked(), project).contains("permissionRequestApproved"), "the person was not told it was approved");
        given(Api.asAdmin()).post(requests(project) + "/" + request + "/approve").then().statusCode(404);
    }

    @Test(description = "A rejection needs its reason and changes nothing", testName = "275cc556-ee72-48dd-82e0-4392f32aab08", priority = 3, groups = "UC-009")
    public void aRejectionNeedsItsReasonAndChangesNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String reject = requests(project) + "/" + asked(person.asked(), project, List.of("recordEntries")) + "/reject";

        refusedAs(given(Api.asAdmin()).body(Map.of("reason", " ")).post(reject), 400, "reasonRequired");
        given(Api.asAdmin()).body(Map.of("reason", "Not this month")).post(reject).then().statusCode(200);

        assertFalse(permissionsOf(person, project).contains("recordEntries"), "a rejected request gave its permission");
        final @NotNull JsonPath mine = given(person.asked()).get(requests(project) + "/mine").then().statusCode(200).extract().jsonPath();
        assertEquals(mine.getString("[0].status"), "rejected");
        assertEquals(mine.getString("[0].rejectionReason"), "Not this month");
        assertTrue(toldOf(person.asked(), project).contains("permissionRequestRejected"), "the person was not told it was rejected");
    }

    @Test(description = "A new request replaces the waiting one and one can be withdrawn", testName = "dac34156-be6d-4ac4-8453-603024514af5", priority = 4, groups = "UC-009")
    public void aNewRequestReplacesTheWaitingOneAndOneCanBeWithdrawn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        ask(person.asked(), project, List.of("recordEntries"), List.of(), "First").then().statusCode(201);
        ask(person.asked(), project, List.of("seeReports"), List.of(), "Second").then().statusCode(201);

        assertEquals(waiting(project).getList("reason"), List.of("Second"));

        given(person.asked()).delete(requests(project) + "/mine").then().statusCode(200);
        given(person.asked()).delete(requests(project) + "/mine").then().statusCode(404);
        assertEquals(waiting(project).getList("$"), List.of());
    }

    @Test(description = "A request asks only for what changes something with a reason", testName = "9119a44f-fda6-4d5b-bc09-653a94b3511b", priority = 5, groups = "UC-009")
    public void aRequestAsksOnlyForWhatChangesSomethingWithAReason() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "seeReports");
        final @NotNull Map<String, Response> refused = Map.of(
                "nothingAsked", ask(person.asked(), project, List.of(), List.of(), "Nothing"),
                "alreadyHeld", ask(person.asked(), project, List.of("seeReports"), List.of(), "Again"),
                "notHeld", ask(person.asked(), project, List.of(), List.of("transferMoney"), "Not mine"),
                "reasonRequired", ask(person.asked(), project, List.of("transferMoney"), List.of(), "  "));

        refused.forEach((code, answer) -> answer.then().statusCode(400).body("code", equalTo(code)));
        refusedAs(ask(person.asked(), project, List.of("approveProjects"), List.of(), "The admin's"), 400, "invalidPermission");
        assertEquals(given(person.asked()).get(requests(project) + "/mine").then().statusCode(200).extract().jsonPath().getList("$"), List.of(),
                "a refused request was kept");
    }

    @Test(description = "The last manager keeps managing users whatever they ask", testName = "4d64ed9a-6031-4896-b554-f4ffbb352f83", priority = 6, groups = "UC-009")
    public void theLastManagerKeepsManagingUsersWhateverTheyAsk() {
        final @NotNull String project = Projects.approved();
        final @NotNull String request = ask(Api.asAdmin(), project, List.of(), List.of("grantPermissions"), "I step down").then().statusCode(201).extract().path("id");

        refusedAs(given(Api.asAdmin()).post(requests(project) + "/" + request + "/approve"), 409, "lastManager");

        given(Api.asAdmin()).get("/projects/" + project + "/users").then().statusCode(200);
    }

    @Test(description = "Only whoever holds the requests' permissions sees the requests and decides them", testName = "8325f98a-5c70-4062-8d0b-487ea9319a15", priority = 7, groups = "UC-009")
    public void onlyWhoeverHoldsTheRequestsPermissionsSeesTheRequestsAndDecidesThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String request = asked(person.asked(), project, List.of("recordEntries"));

        given(person.asked()).get(requests(project)).then().statusCode(403);
        given(person.asked()).post(requests(project) + "/" + request + "/approve").then().statusCode(403);
        given(person.asked()).body(Map.of("reason", "Mine")).post(requests(project) + "/" + request + "/reject").then().statusCode(403);
    }

    @Test(description = "A finished project takes requests as it takes its users", testName = "262a836a-fd01-4ba8-bda5-5a92a05d50ff", priority = 8, groups = "UC-009")
    public void aFinishedProjectTakesRequestsAsItTakesItsUsers() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        Projects.close(project);

        asked(person.asked(), project, List.of("recordEntries"));
        given(person.asked()).delete(requests(project) + "/mine").then().statusCode(200);
        given(Api.asAdmin()).post(requests(project) + "/" + asked(person.asked(), project, List.of("recordEntries")) + "/approve").then().statusCode(200);
        given(Api.asAdmin()).body(Map.of("reason", "Not now")).post(requests(project) + "/" + asked(person.asked(), project, List.of("transferMoney")) + "/reject").then().statusCode(200);

        assertTrue(permissionsOf(person, project).contains("recordEntries") && !permissionsOf(person, project).contains("transferMoney"), "what the person holds after the decisions");
    }

    @Test(description = "A permission request tells the holders of approving them and no one else", testName = "3280b6b8-32ef-4131-b1fa-9a38fd9fc874", priority = 9, groups = "UC-009")
    public void aPermissionRequestTellsTheHoldersOfApprovingThemAndNoOneElse() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person approver = People.in(project, "seePermissionRequests", "approvePermissionRequests");
        final @NotNull Person other = People.in(project, "seePermissionRequests", "rejectPermissionRequests");
        asked(People.in(project).asked(), project, List.of("recordEntries"));
        assertTrue(toldOf(approver.asked(), project).contains("permissionRequested"), "the holder of approving requests was not told");
        assertFalse(toldOf(other.asked(), project).contains("permissionRequested"), "a member who may not approve requests was told");
    }

    @Test(description = "UC-036: nobody is told of their own permission request, nor of their own decision on it; another who approves requests is told (the owner, 28 Dec 2026)", testName = "2ad21f1d-4741-4821-be0c-581479e7ae77", priority = 10, groups = "UC-009")
    public void nobodyIsToldOfTheirOwnPermissionRequestNorOfTheirOwnDecisionOnIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person asker = People.in(project, "seePermissionRequests", "approvePermissionRequests");
        final @NotNull Person approver = People.in(project, "seePermissionRequests", "approvePermissionRequests");
        final @NotNull String request = asked(asker.asked(), project, List.of("recordEntries"));
        assertTrue(toldOf(approver.asked(), project).contains("permissionRequested"), "the other holder of approving requests was not told");
        given(asker.asked()).post(requests(project) + "/" + request + "/approve").then().statusCode(200);
        assertEquals(toldOf(asker.asked(), project), List.of("addedToProject"), "the asker was told of their own request or decision");
    }

    @Test(description = "Someone removed from a project has their waiting request withdrawn, so approving it cannot let them in again; another person's request still waits (the owner, 28 Dec 2026)", testName = "5e7a3484-2da9-4168-b744-9b94a91f7fd0", priority = 11, groups = "UC-009")
    public void someoneRemovedFromAProjectHasTheirWaitingRequestWithdrawn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person removed = People.in(project);
        final @NotNull String withdrawn = asked(removed.asked(), project, List.of("recordEntries"));
        final @NotNull String stays = asked(People.in(project).asked(), project, List.of("recordEntries"));
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + removed.id() + "/permissions/readProject").then().statusCode(200);
        assertEquals(waiting(project).getList("id"), List.of(stays));
        given(Api.asAdmin()).post(requests(project) + "/" + withdrawn + "/approve").then().statusCode(404);
        assertEquals(given(removed.asked()).get("/projects").then().statusCode(200).extract().<List<String>>path("findAll { it.id == '" + project + "' }"), List.of());
    }

    @Test(description = "Someone made inactive in a project has their waiting request withdrawn (the owner, 28 Dec 2026)", testName = "dde2ab01-17e6-4fe2-8cea-165a1118bb64", priority = 12, groups = "UC-009")
    public void someoneMadeInactiveHasTheirWaitingRequestWithdrawn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person inactive = People.in(project);
        final @NotNull String withdrawn = asked(inactive.asked(), project, List.of("recordEntries"));
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + inactive.id() + "/disable").then().statusCode(200);
        assertEquals(waiting(project).getList("id"), List.of());
        given(Api.asAdmin()).post(requests(project) + "/" + withdrawn + "/approve").then().statusCode(404);
    }
    @Test(description = "UC-036: a permission request decided is read in the bell of every holder it waited for, the decider's too; one still waiting stays unread (the owner, 28 Dec 2026)", testName = "176d5c88-ef77-4df2-8d69-21a103c8bbce", priority = 13, groups = "UC-009")
    public void aPermissionRequestDecidedIsReadForEveryHolderItWaitedFor() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "seePermissionRequests", "approvePermissionRequests", "rejectPermissionRequests");
        final @NotNull Person other = People.in(project, "seePermissionRequests", "approvePermissionRequests");
        final @NotNull String approved = asked(People.in(project).asked(), project, List.of("recordEntries"));
        assertFalse(isRead(other.asked(), project, "permissionRequested"), "a request waiting is read before anyone decides it");
        given(decider.asked()).post(requests(project) + "/" + approved + "/approve").then().statusCode(200);
        assertTrue(isRead(other.asked(), project, "permissionRequested"), "the other holder's notice of a decided request is still unread");
        assertTrue(isRead(decider.asked(), project, "permissionRequested"), "the decider's own notice is still unread");

        final @NotNull String rejected = asked(People.in(project).asked(), project, List.of("recordEntries"));
        asked(People.in(project).asked(), project, List.of("recordEntries"));
        given(decider.asked()).body(Map.of("reason", "Not now")).post(requests(project) + "/" + rejected + "/reject").then().statusCode(200);
        assertFalse(isRead(other.asked(), project, "permissionRequested"), "the notice of a request still waiting was marked read");
    }

    @Test(description = "UC-036: a permission request withdrawn is read in the bell of every holder it waited for (the owner, 28 Dec 2026)", testName = "57dcea6b-e14e-4f5e-9c2b-51d0130b7e29", priority = 14, groups = "UC-009")
    public void aPermissionRequestWithdrawnIsReadForEveryHolderItWaitedFor() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person holder = People.in(project, "seePermissionRequests", "approvePermissionRequests");
        final @NotNull Person asker = People.in(project);
        asked(asker.asked(), project, List.of("recordEntries"));
        given(asker.asked()).delete(requests(project) + "/mine").then().statusCode(200);
        assertTrue(isRead(holder.asked(), project, "permissionRequested"));
    }
}
