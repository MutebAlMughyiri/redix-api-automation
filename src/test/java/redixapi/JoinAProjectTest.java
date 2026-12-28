// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.Structure;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** UC-075: a person asks to join a project by its UUID, and whoever holds approveJoinRequests lets them in, or rejectJoinRequests rejects the request (redix-api #202). */
public class JoinAProjectTest {
    private static @NotNull String joins(final @NotNull String projectId) {
        return "/projects/" + projectId + "/join-requests";
    }

    /** What asking, as as, to join the project typed answers. */
    private static @NotNull Response ask(final @NotNull RequestSpecification as, final @NotNull String typed) {
        return given(as).body(Map.of("projectId", typed)).post("/join-requests");
    }

    /** The id of the request person keeps to join projectId. */
    private static @NotNull String asked(final @NotNull Registered person, final @NotNull String projectId) {
        return ask(person.asked(), projectId).then().statusCode(201).extract().path("id");
    }

    /** The person's join requests, waiting or rejected, newest first. */
    private static @NotNull JsonPath mine(final @NotNull RequestSpecification as) {
        return given(as).get("/join-requests/mine").then().statusCode(200).extract().jsonPath();
    }

    /** The requests waiting in projectId, as its manager, the admin, lists them. */
    private static @NotNull JsonPath waiting(final @NotNull String projectId) {
        return given(Api.asAdmin()).get(joins(projectId)).then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull List<String> projectIdsOf(final @NotNull RequestSpecification as) {
        return given(as).get("/projects").then().statusCode(200).extract().path("id");
    }

    /** What as was told about projectId, kind and project name, as "kind name". */
    private static @NotNull List<String> toldOf(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        final @NotNull List<Map<String, Object>> told = given(as).get("/notifications").then().statusCode(200).extract().jsonPath()
                .getList("findAll { it.projectId == '" + projectId + "' }");
        return told.stream().map(notice -> notice.get("kind") + " " + notice.get("projectName")).toList();
    }

    /** Whether as's newest notice of a request to join projectId is read. */
    private static boolean joinNoticeIsRead(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/notifications").then().statusCode(200).extract().path("find { it.projectId == '" + projectId + "' && it.kind == 'joinRequested' }.isRead");
    }

    private static @NotNull String nameOf(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + projectId + "' }.name");
    }

    @Test(description = "Asking with a project's UUID keeps a waiting request that names no project", testName = "c6e809dc-1253-4e84-aa03-06ceda886230", priority = 1, groups = "UC-075")
    public void askingWithAProjectsUuidKeepsAWaitingRequestThatNamesNoProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Registered person = Projects.newcomer();

        final @NotNull JsonPath kept = ask(person.asked(), " " + project + " ").then().statusCode(201).extract().jsonPath();

        assertEquals(kept.getString("status"), "waiting");
        assertEquals(kept.getString("projectId"), project);
        assertFalse(kept.getMap("$").containsKey("projectName"), "the request names the project: " + kept.getMap("$"));
        assertEquals(mine(person.asked()).getList("status"), List.of("waiting"));
        assertEquals(mine(person.asked()).getList("projectId"), List.of(project));
    }

    @Test(description = "A waiting request gives nothing in the project", testName = "79acf31c-fc96-48a9-b9db-62d36f0b724a", priority = 2, groups = "UC-075")
    public void aWaitingRequestGivesNothingInTheProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Registered person = Projects.newcomer();
        asked(person, project);

        assertFalse(projectIdsOf(person.asked()).contains(project), "a waiting request put the project in the person's list");
        given(person.asked()).get("/projects/" + project + "/members").then().statusCode(403);
        given(person.asked()).get(joins(project)).then().statusCode(403);
    }

    @Test(description = "Approving lets the person in holding what was ticked, as adding them by email does", testName = "ed673c10-2eca-4d2c-bc38-e6e1e5cd8bbf", priority = 3, groups = "UC-075")
    public void approvingLetsThePersonInHoldingWhatWasTickedAsAddingThemByEmailDoes() {
        final @NotNull String project = Projects.approved();
        final @NotNull String table = Structure.firstTableId(project, Structure.itemId(project, Structure.ITEM));
        final @NotNull Registered person = Projects.newcomer();
        final @NotNull String request = asked(person, project);

        final @NotNull JsonPath listed = waiting(project);
        assertEquals(listed.getList("id"), List.of(request));
        assertEquals(listed.getString("[0].email"), person.email());
        assertFalse(listed.getString("[0].displayName").isEmpty() || listed.getString("[0].mobile").isEmpty() || listed.getString("[0].askedAt").isEmpty(),
                "the request does not say who asks and when: " + listed.getMap("[0]"));

        given(Api.asAdmin()).body(Map.of("permissions", List.of("recordEntries"), "roleName", " Site engineer ", "unseenTableIds", List.of(table)))
                .post(joins(project) + "/" + request + "/approve").then().statusCode(200);

        final @NotNull JsonPath held = given(Api.asAdmin()).get("/projects/" + project + "/users").then().statusCode(200).extract().jsonPath();
        final @NotNull String in = "find { it.id == '" + person.userId() + "' }.projects.find { it.projectId == '" + project + "' }";
        final @NotNull List<String> permissions = held.getList(in + ".permissions");
        assertTrue(permissions.size() == 2 && permissions.containsAll(List.of("readProject", "recordEntries")), "held after approval: " + permissions);
        assertEquals(held.getString(in + ".roleName"), "Site engineer");
        assertEquals(held.getList(in + ".unseenTables"), List.of(table));
        assertTrue(projectIdsOf(person.asked()).contains(project), "the approved person does not have the project");
        assertEquals(mine(person.asked()).getList("$"), List.of(), "an approved request stayed in the person's list");
        assertEquals(waiting(project).getList("$"), List.of());
        final @NotNull String who = listed.getString("[0].displayName");
        assertTrue(History.said(Api.asAdmin(), project, "?area=people").containsAll(List.of("sent joinRequest " + who, "approved joinRequest " + who)),
                "History does not hold the request: " + History.said(Api.asAdmin(), project, "?area=people"));
    }

    @Test(description = "A UUID outside answers alike and nothing is kept", testName = "f5ed66ce-67cb-45c5-b2a7-05de05575b6f", priority = 4, groups = "UC-075")
    public void aUuidOutsideAnswersAlikeAndNothingIsKept() {
        final @NotNull Registered person = Projects.newcomer();
        final @NotNull String rejectedProject = Projects.waiting().id();
        given(Api.asAdmin()).body(Map.of("reason", "No land deed attached")).post("/projects/" + rejectedProject + "/reject").then().statusCode(200);
        final @NotNull String project = Projects.approved();
        final @NotNull Person member = People.in(project);

        Api.refusedAs(ask(person.asked(), "not a project"), 400, "invalidProjectId");
        for (final @NotNull String outside : List.of(UUID.randomUUID().toString(), Projects.waiting().id(), rejectedProject)) {
            Api.refusedAs(ask(person.asked(), outside), 404, "noSuchProject");
        }
        Api.refusedAs(ask(member.asked(), project), 409, "alreadyInProject");
        Api.refusedAs(ask(Api.asAdmin(), project), 403, "adminNotAdded");

        assertEquals(mine(person.asked()).getList("$"), List.of(), "a refused request was kept");
        assertEquals(mine(member.asked()).getList("$"), List.of(), "a refused request was kept");
        assertEquals(waiting(project).getList("$"), List.of());
    }

    @Test(description = "Mine lists the waiting and the rejected newest first, and withdrawing and dismissing remove them", testName = "21c0c160-9c57-4edc-b8c5-8250133c70da", priority = 5, groups = "UC-075")
    public void mineListsTheWaitingAndTheRejectedNewestFirstAndWithdrawingAndDismissingRemoveThem() {
        final @NotNull String first = Projects.approved();
        final @NotNull String second = Projects.approved();
        final @NotNull Registered person = Projects.newcomer();
        final @NotNull String rejected = asked(person, first);
        final @NotNull String waitingOne = asked(person, second);
        given(Api.asAdmin()).body(Map.of("reason", "We are full")).post(joins(first) + "/" + rejected + "/reject").then().statusCode(200);

        final @NotNull JsonPath listed = mine(person.asked());
        assertEquals(listed.getList("id"), List.of(waitingOne, rejected));
        assertEquals(listed.getList("status"), List.of("waiting", "rejected"));
        assertEquals(listed.getString("[1].rejectionReason"), "We are full");

        given(Projects.newcomer().asked()).delete("/join-requests/" + waitingOne).then().statusCode(404);
        given(person.asked()).delete("/join-requests/" + waitingOne).then().statusCode(200);
        given(person.asked()).delete("/join-requests/" + rejected).then().statusCode(200);
        given(person.asked()).delete("/join-requests/" + rejected).then().statusCode(404);
        assertEquals(mine(person.asked()).getList("$"), List.of());
        assertEquals(waiting(second).getList("$"), List.of(), "a withdrawn request still waits");
    }

    @Test(description = "Asking again replaces the waiting request and two projects keep two", testName = "75166812-f555-41f2-ab6b-30ebd3144336", priority = 6, groups = "UC-075")
    public void askingAgainReplacesTheWaitingRequestAndTwoProjectsKeepTwo() {
        final @NotNull String first = Projects.approved();
        final @NotNull String second = Projects.approved();
        final @NotNull Registered person = Projects.newcomer();
        asked(person, first);
        final @NotNull String again = asked(person, first);
        asked(person, second);

        assertEquals(waiting(first).getList("id"), List.of(again));
        assertEquals(mine(person.asked()).getList("projectId"), List.of(second, first));
    }

    @Test(description = "Only whoever holds the join requests' permissions decides, a rejection with its reason", testName = "f4a9e2e4-9069-4a89-9736-5b59d07416f1", priority = 7, groups = "UC-075")
    public void onlyWhoeverHoldsTheJoinRequestsPermissionsDecidesARejectionWithItsReason() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person member = People.in(project);
        final @NotNull Registered person = Projects.newcomer();
        final @NotNull String request = joins(project) + "/" + asked(person, project);

        given(member.asked()).get(joins(project)).then().statusCode(403);
        given(member.asked()).body(Map.of()).post(request + "/approve").then().statusCode(403);
        given(member.asked()).body(Map.of("reason", "No")).post(request + "/reject").then().statusCode(403);
        Api.refusedAs(given(Api.asAdmin()).body(Map.of("reason", " ")).post(request + "/reject"), 400, "reasonRequired");
        Api.refusedAs(given(Api.asAdmin()).body(Map.of("reason", "x".repeat(501))).post(request + "/reject"), 400, "invalidReason");
        given(Api.asAdmin()).body(Map.of("reason", "x".repeat(500))).post(request + "/reject").then().statusCode(200);
        given(Api.asAdmin()).body(Map.of()).post(request + "/approve").then().statusCode(404);
        assertFalse(projectIdsOf(person.asked()).contains(project), "a rejected request let the person in");

        final @NotNull Registered addedMeanwhile = Projects.newcomer();
        final @NotNull String meanwhile = asked(addedMeanwhile, project);
        People.addExisting(project, addedMeanwhile.email()).then().statusCode(201);
        Api.refusedAs(given(Api.asAdmin()).body(Map.of()).post(joins(project) + "/" + meanwhile + "/approve"), 409, "alreadyInProject");
    }

    @Test(description = "Asking tells every user manager, approving tells the person by the project's name, and a rejection names no project", testName = "20d5b5df-a9fa-4689-a4de-22907cf72e7d", priority = 8, groups = "UC-075")
    public void askingTellsEveryUserManagerApprovingTellsThePersonByTheProjectsNameAndARejectionNamesNoProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull String name = nameOf(project);
        final @NotNull Person manager = People.in(project, "approveJoinRequests");
        final @NotNull Registered approved = Projects.newcomer();
        final @NotNull Registered rejected = Projects.newcomer();

        final @NotNull String approving = asked(approved, project);
        assertTrue(toldOf(Api.asAdmin(), project).contains("joinRequested " + name), "the admin, approving join requests, was not told");
        assertTrue(toldOf(manager.asked(), project).contains("joinRequested " + name), "the second manager was not told");
        given(Api.asAdmin()).body(Map.of()).post(joins(project) + "/" + approving + "/approve").then().statusCode(200);
        assertEquals(toldOf(approved.asked(), project), List.of("joinRequestApproved " + name));

        given(Api.asAdmin()).body(Map.of("reason", "Not now")).post(joins(project) + "/" + asked(rejected, project) + "/reject").then().statusCode(200);
        assertEquals(toldOf(rejected.asked(), project), List.of("joinRequestRejected "));
    }

    @Test(description = "Approving a join past the seven asks to grant permissions a table left unticked to tick tables and a role name to name roles", testName = "f931fa6b-ea21-4ea6-8ab6-d13c627ffce4", priority = 9, groups = "UC-075")
    public void approvingAJoinPastTheSevenAsksToGrantPermissionsATableLeftUntickedToTickTablesAndARoleNameToNameRoles() {
        final @NotNull String project = Projects.approved();
        final @NotNull String table = Structure.firstTableId(project, Structure.itemId(project, Structure.ITEM));
        final @NotNull String approve = joins(project) + "/" + asked(Projects.newcomer(), project) + "/approve";
        final @NotNull Person approver = People.in(project, "seeJoinRequests", "approveJoinRequests");
        for (final @NotNull Map<String, ?> refused : List.<Map<String, ?>>of(Map.of("permissions", List.of("recordEntries")), Map.of("unseenTableIds", List.of(table)), Map.of("roleName", "Site engineer"))) {
            given(approver.asked()).body(refused).post(approve).then().statusCode(403);
        }
        given(People.in(project, "seeJoinRequests", "approveJoinRequests", "grantPermissions", "tickTables", "nameRoles").asked())
                .body(Map.of("permissions", List.of("recordEntries"), "roleName", "Site engineer", "unseenTableIds", List.of(table))).post(approve).then().statusCode(200);
    }

    @Test(description = "A join request tells the holders of approving joins and no one else", testName = "557827ba-63c8-45e6-9d99-9ff88b6419f2", priority = 10, groups = "UC-075")
    public void aJoinRequestTellsTheHoldersOfApprovingJoinsAndNoOneElse() {
        final @NotNull String project = Projects.approved();
        final @NotNull String told = "joinRequested " + nameOf(project);
        final @NotNull Person approver = People.in(project, "approveJoinRequests");
        final @NotNull Person other = People.in(project, "seeJoinRequests", "rejectJoinRequests");
        asked(Projects.newcomer(), project);
        assertTrue(toldOf(approver.asked(), project).contains(told), "the holder of approving joins was not told");
        assertFalse(toldOf(other.asked(), project).contains(told), "a member who may not approve joins was told");
    }

    @Test(description = "An inactive member is refused as one already in the project", testName = "246d3b1d-6594-48f7-9a07-d859301886be", priority = 11, groups = "UC-075")
    public void anInactiveMemberIsRefusedAsOneAlreadyInTheProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person member = People.in(project);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + member.id() + "/disable").then().statusCode(200);
        Api.refusedAs(ask(member.asked(), project), 409, "alreadyInProject");
    }

    @Test(description = "Withdrawing and rejecting each write a History line", testName = "c4730a2c-cae0-4076-892f-900a784674d5", priority = 12, groups = "UC-075")
    public void withdrawingAndRejectingEachWriteAHistoryLine() {
        final @NotNull String project = Projects.approved();
        final @NotNull Registered withdrawing = Projects.newcomer();
        final @NotNull String withdrawn = asked(withdrawing, project);
        final @NotNull String withdrew = waiting(project).getString("find { it.id == '" + withdrawn + "' }.displayName");
        given(withdrawing.asked()).delete("/join-requests/" + withdrawn).then().statusCode(200);
        final @NotNull String rejected = asked(Projects.newcomer(), project);
        final @NotNull String refused = waiting(project).getString("find { it.id == '" + rejected + "' }.displayName");
        given(Api.asAdmin()).body(Map.of("reason", "We are full")).post(joins(project) + "/" + rejected + "/reject").then().statusCode(200);
        final @NotNull List<String> said = History.said(Api.asAdmin(), project, "?area=people");
        assertTrue(said.containsAll(List.of("deleted joinRequest " + withdrew, "rejected joinRequest " + refused)), said.toString());
    }

    @Test(description = "A finished project still accepts requests to join", testName = "924f63d7-33a5-49de-9193-d4079c8b0859", priority = 13, groups = "UC-075")
    public void aFinishedProjectStillAcceptsRequestsToJoin() {
        final @NotNull String project = Projects.approved();
        Projects.close(project);
        final @NotNull String request = asked(Projects.newcomer(), project);
        assertEquals(waiting(project).getList("id"), List.of(request));
    }

    @Test(description = "Someone added by email while their request waits is not approved again and a rejection still closes it", testName = "f8746ac2-8321-4d14-82a6-868f5633f7f0", priority = 14, groups = "UC-075")
    public void someoneAddedByEmailWhileTheirRequestWaitsIsNotApprovedAgainAndARejectionStillClosesIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Registered person = Projects.newcomer();
        final @NotNull String request = joins(project) + "/" + asked(person, project);
        People.addExisting(project, person.email()).then().statusCode(201);
        Api.refusedAs(given(Api.asAdmin()).body(Map.of()).post(request + "/approve"), 409, "alreadyInProject");
        given(Api.asAdmin()).body(Map.of("reason", "Added by email")).post(request + "/reject").then().statusCode(200);
        assertEquals(waiting(project).getList("$"), List.of());
    }
    @Test(description = "UC-036: a request to join decided is read in the bell of every approver it waited for; one still waiting stays unread (the owner, 28 Dec 2026)", testName = "f06d12c7-7c97-46a0-94d6-500c8e988f96", priority = 15, groups = "UC-075")
    public void aRequestToJoinDecidedIsReadForEveryApproverItWaitedFor() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person other = People.in(project, "seeJoinRequests", "approveJoinRequests");
        final @NotNull String rejected = asked(Projects.newcomer(), project);
        assertFalse(joinNoticeIsRead(other.asked(), project), "a request waiting is read before anyone decides it");
        given(Api.asAdmin()).body(Map.of("reason", "We are full")).post(joins(project) + "/" + rejected + "/reject").then().statusCode(200);
        assertTrue(joinNoticeIsRead(other.asked(), project), "the other approver's notice of a decided request is still unread");

        final @NotNull String approved = asked(Projects.newcomer(), project);
        asked(Projects.newcomer(), project);
        given(Api.asAdmin()).body(Map.of("permissions", List.of(), "roleName", "", "unseenTableIds", List.of())).post(joins(project) + "/" + approved + "/approve").then().statusCode(200);
        assertFalse(joinNoticeIsRead(other.asked(), project), "the notice of a request still waiting was marked read");
    }

    @Test(description = "UC-036: a request to join withdrawn is read in the bell of every approver it waited for (the owner, 28 Dec 2026)", testName = "027ec3ca-76f5-4cc2-9d16-40ea75496460", priority = 16, groups = "UC-075")
    public void aRequestToJoinWithdrawnIsReadForEveryApproverItWaitedFor() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person approver = People.in(project, "seeJoinRequests", "approveJoinRequests");
        final @NotNull Registered asker = Projects.newcomer();
        final @NotNull String request = asked(asker, project);
        given(asker.asked()).delete("/join-requests/" + request).then().statusCode(200);
        assertTrue(joinNoticeIsRead(approver.asked(), project));
    }
}
