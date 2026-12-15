// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Routes;
import redix.support.Structure;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ApproveOrRejectEntriesTest {
    private static @NotNull Response approve(final @NotNull String projectId, final @NotNull List<String> entryIds) {
        return given(Api.asAdmin()).body(Map.of("entryIds", entryIds)).post("/projects/" + projectId + "/entries/approve");
    }

    private static @NotNull Response reject(final @NotNull String projectId, final @NotNull String entryId, final @NotNull String reason) {
        return given(Api.asAdmin()).body(Map.of("reason", reason)).post("/projects/" + projectId + "/entries/" + entryId + "/reject");
    }

    /** A project whose admin approved a purchase of 1150, then rejected one of 300 because «فاتورة مكررة». */
    private static @NotNull String decided() {
        final @NotNull String project = Projects.approved();
        Entries.approve(project, Entries.waiting(project, Map.of("amount", 1150)));
        reject(project, Entries.waiting(project, Map.of("amount", 300)), "فاتورة مكررة").then().statusCode(200);
        return project;
    }

    /** The lines of the project's approval history asked with query, newest first. */
    private static @NotNull JsonPath decisions(final @NotNull String projectId, final @NotNull String query) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/approvals/history" + query).then().statusCode(200).extract().jsonPath();
    }

    private static double balanceOf(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/accounts").then().statusCode(200).extract().jsonPath().getDouble("[0].balance");
    }

    private static double itemTotal(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/reports/items/" + Structure.itemId(projectId, "تكلفة الأرض")).then().statusCode(200).extract().jsonPath()
                .getDouble("total");
    }

    @Test(description = "An approved entry counts and marks when it was approved", testName = "4909182a-9115-4fa4-960d-d68732486d96", priority = 1, groups = "UC-032")
    public void anApprovedEntryCountsAndMarksWhenItWasApproved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = Entries.waiting(project);
        assertEquals(Entries.read(project, entry).getString("entry.approvedAt"), "1900-01-01T00:00:00Z");
        approve(project, List.of(entry)).then().statusCode(200).body("approved", equalTo(List.of(entry)));
        assertEquals(Entries.read(project, entry).getString("entry.status"), "approved");
        assertNotEquals(Entries.read(project, entry).getString("entry.approvedAt"), "1900-01-01T00:00:00Z");
        assertEquals(itemTotal(project), 200.0);
    }

    @Test(description = "An accounts balance moves only with what is approved", testName = "c9c87dd8-0d2b-41da-9005-962de78a0cb6", priority = 2, groups = "UC-032")
    public void anAccountsBalanceMovesOnlyWithWhatIsApproved() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        final @NotNull String waiting = Entries.waiting(project);
        assertEquals(balanceOf(project), 0.0);
        approve(project, List.of(waiting)).then().statusCode(200);
        assertEquals(balanceOf(project), -200.0);
    }

    @Test(description = "A bulk approval names every failure and approves the rest", testName = "3dc07f83-827d-4dcc-a678-7b85f0c850d8", priority = 3, groups = "UC-032")
    public void aBulkApprovalNamesEveryFailureAndApprovesTheRest() {
        final @NotNull String project = Projects.approved();
        final @NotNull String first = Entries.waiting(project);
        final @NotNull String draft = Entries.draft(project);
        final @NotNull String second = Entries.waiting(project);
        final @NotNull String unknown = UUID.randomUUID().toString();
        final @NotNull JsonPath answer = approve(project, List.of(first, draft, second, unknown)).then().statusCode(200).extract().jsonPath();
        assertEquals(answer.getList("approved"), List.of(first, second));
        assertEquals(answer.getList("failed.entryId"), List.of(draft, unknown));
        assertEquals(answer.getList("failed.code"), List.of("entryNotPending", "unknownEntry"));
        assertTrue(Routes.of("POST", "/projects/{projectId}/entries/approve").lists(200, "entryNotPending"));
        assertTrue(Routes.of("POST", "/projects/{projectId}/entries/approve").lists(200, "unknownEntry"));
        assertEquals(Entries.read(project, draft).getString("entry.status"), "draft");
    }

    @Test(description = "An entry of another project is unknown here", testName = "ea2cf10d-c3a8-4184-8b50-7f23e4c949d9", priority = 4, groups = "UC-032")
    public void anEntryOfAnotherProjectIsUnknownHere() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirs = Entries.waiting(other);
        assertEquals(approve(project, List.of(theirs)).then().statusCode(200).extract().jsonPath().getList("failed.entryId"), List.of(theirs));
        reject(project, theirs, "Not ours").then().statusCode(404);
        assertEquals(Entries.read(other, theirs).getString("entry.status"), "pendingApproval");
    }

    @Test(description = "A rejection needs a reason and returns the entry to its author with it", testName = "1d093e94-64d2-492f-b781-6e7a63243ae9", priority = 5, groups = "UC-032")
    public void aRejectionNeedsAReasonAndReturnsTheEntryToItsAuthorWithIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = People.in(project, "recordEntries", "sendEntries", "chargeAnyAccount");
        final @NotNull String entry = Entries.draft(project, author.asked());
        given(author.asked()).post("/projects/" + project + "/entries/" + entry + "/submit").then().statusCode(200);
        refusedAs(reject(project, entry, "  "), 400, "reasonRequired");
        reject(project, entry, "Wrong supplier").then().statusCode(200);
        given(author.asked()).get("/projects/" + project + "/entries").then().statusCode(200).body("find { it.id == '" + entry + "' }.status", equalTo("rejected"))
                .body("find { it.id == '" + entry + "' }.rejectionReason", equalTo("Wrong supplier"));
    }

    @Test(description = "A rejected entry is sent again and counts only once approved", testName = "ba4b0ce5-f64a-497e-8b48-59386c602c99", priority = 6, groups = "UC-032")
    public void aRejectedEntryIsSentAgainAndCountsOnlyOnceApproved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = Entries.rejected(project);
        assertEquals(itemTotal(project), 0.0);
        Entries.submit(project, entry);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/entries/pending").then().statusCode(200).extract().jsonPath().getList("id"), List.of(entry));
        assertEquals(itemTotal(project), 0.0);
        Entries.approve(project, entry);
        assertEquals(itemTotal(project), 200.0);
    }

    @Test(description = "What is already decided cannot be decided again", testName = "fcec306d-e4b2-42a0-b987-dad39d97228d", priority = 7, groups = "UC-032")
    public void whatIsAlreadyDecidedCannotBeDecidedAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull String approved = Entries.approved(project);
        assertEquals(approve(project, List.of(approved)).then().statusCode(200).extract().jsonPath().getList("failed.entryId"), List.of(approved));
        reject(project, approved, "Too late").then().statusCode(409);
        final @NotNull String rejected = Entries.rejected(project);
        reject(project, rejected, "Again").then().statusCode(409);
    }

    @Test(description = "Approving the first expense on a pending supplier approves it too", testName = "6f9e5a06-530a-4a7b-820f-8f56ed5851c5", priority = 8, groups = "UC-032")
    public void approvingTheFirstExpenseOnAPendingSupplierApprovesItToo() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries", "addSupplier", "chargeAnyAccount");
        final @NotNull String supplier = given(field.asked()).body(Map.of("name", "Sand Co")).post("/projects/" + project + "/suppliers").then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        body.putAll(Map.of("supplierId", supplier, "submit", true));
        final @NotNull String entry = Entries.record(field.asked(), project, body).then().statusCode(201).extract().path("id");
        Entries.approve(project, entry);
        given(Api.asAdmin()).get("/projects/" + project + "/suppliers").then().body("find { it.id == '" + supplier + "' }.status", equalTo("approved"));
    }

    @Test(description = "Rejecting it leaves the supplier pending", testName = "1b260913-f8fa-46c8-a409-bd70e490a69b", priority = 9, groups = "UC-032")
    public void rejectingItLeavesTheSupplierPending() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries", "addSupplier", "chargeAnyAccount");
        final @NotNull String supplier = given(field.asked()).body(Map.of("name", "Sand Co")).post("/projects/" + project + "/suppliers").then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        body.putAll(Map.of("supplierId", supplier, "submit", true));
        reject(project, Entries.record(field.asked(), project, body).then().statusCode(201).extract().path("id"), "Unknown supplier").then().statusCode(200);
        given(Api.asAdmin()).get("/projects/" + project + "/suppliers").then().body("find { it.id == '" + supplier + "' }.status", equalTo("pendingApproval"));
    }

    @Test(description = "Each sending and decision is recorded with who and why", testName = "70e8a5bc-ac8e-4b0f-92df-485be3539da6", priority = 10, groups = "UC-032")
    public void eachSendingAndDecisionIsRecordedWithWhoAndWhy() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project);
        Entries.rejected(project);
        final @NotNull JsonPath lines = given(Api.asAdmin()).get("/projects/" + project + "/approvals/history").then().statusCode(200).extract().jsonPath();
        assertTrue(lines.getList("kind").size() >= 2, "lines " + lines.prettify());
        assertEquals(lines.getString("find { it.reason == 'Wrong supplier' }.by"), People.admin().displayName());
    }

    @Test(description = "A rejections reason past five hundred characters is refused", testName = "d7c5e3a0-6d93-4ec2-a237-9e90789646f3", priority = 11, groups = "UC-032")
    public void aRejectionsReasonPastFiveHundredCharactersIsRefused() {
        final @NotNull String project = Projects.approved();
        refusedAs(reject(project, Entries.waiting(project), "س".repeat(501)), 400, "invalidReason");
    }

    @Test(description = "Two expenses on a pending supplier approved together approve it", testName = "cb311b8b-320f-4e63-bfe8-359c12fb2366", priority = 12, groups = "UC-032")
    public void twoExpensesOnAPendingSupplierApprovedTogetherApproveIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries", "addSupplier", "chargeAnyAccount");
        final @NotNull String supplier = given(field.asked()).body(Map.of("name", "Sand Co")).post("/projects/" + project + "/suppliers").then().statusCode(201).extract().path("id");
        final @NotNull List<String> entries = new ArrayList<>();
        for (final int amount : List.of(200, 90)) {
            final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
            body.putAll(Map.of("supplierId", supplier, "submit", true, "amount", amount));
            entries.add(Entries.record(field.asked(), project, body).then().statusCode(201).extract().path("id"));
        }
        approve(project, entries).then().statusCode(200).body("approved", equalTo(entries));
        given(Api.asAdmin()).get("/projects/" + project + "/suppliers").then().body("find { it.id == '" + supplier + "' }.status", equalTo("approved"));
    }

    @Test(description = "Every approval and rejection is a line newest first saying who on which item and for how much", testName = "51dfcdb7-088f-4e95-9c30-e992c7bd29c7", priority = 13, groups = "UC-032")
    public void everyApprovalAndRejectionIsALineNewestFirstSayingWhoOnWhichItemAndForHowMuch() {
        final @NotNull JsonPath lines = decisions(decided(), "");
        assertEquals(lines.getList("kind"), List.of("rejected", "approved"));
        assertEquals(lines.getList("amount", Double.class), List.of(300.0, 1150.0));
        assertEquals(lines.getList("reason"), List.of("فاتورة مكررة", ""));
        assertEquals(lines.getList("by"), List.of(People.admin().displayName(), People.admin().displayName()));
        assertTrue(lines.getList("table", String.class).stream().noneMatch(String::isEmpty), lines.prettify());
    }

    @Test(description = "A kind keeps the decisions on entries of that kind and anything else keeps every one", testName = "271701bc-d24d-4efd-963d-ba3bf63da8c0", priority = 14, groups = "UC-032")
    public void aKindKeepsTheDecisionsOnEntriesOfThatKindAndAnythingElseKeepsEveryOne() {
        final @NotNull String project = decided();
        assertEquals(decisions(project, "?kind=purchase").getList("kind").size(), 2);
        assertEquals(decisions(project, "?kind=contractorPayment").getList("kind").size(), 0);
        assertEquals(decisions(project, "?kind=").getList("kind").size(), 2);
    }

    @Test(description = "What was typed keeps the lines whose reason or amount holds it", testName = "3cebc2cb-f7ab-49ef-9166-6553a0f876f9", priority = 15, groups = "UC-032")
    public void whatWasTypedKeepsTheLinesWhoseReasonOrAmountHoldsIt() {
        final @NotNull String project = decided();
        final @NotNull String history = "/projects/" + project + "/approvals/history";
        assertEquals(given(Api.asAdmin()).queryParam("text", "مكرره").get(history).then().statusCode(200).extract().jsonPath().getList("kind"), List.of("rejected"));
        assertEquals(given(Api.asAdmin()).queryParam("text", "1150").get(history).then().statusCode(200).extract().jsonPath().getList("kind"), List.of("approved"));
    }

    @Test(description = "Another projects decisions are not in its approval history", testName = "dc8d5912-2e17-46a8-b237-824a70d1a4ff", priority = 16, groups = "UC-032")
    public void anotherProjectsDecisionsAreNotInItsApprovalHistory() {
        decided();
        assertEquals(decisions(Projects.approved(), "").getList("kind"), List.of());
    }

    @Test(description = "Whoever does not approve entries cannot read the approval history", testName = "0d34987a-23a2-4fa0-9bbc-0c915f344756", priority = 17, groups = "UC-032")
    public void whoeverDoesNotApproveEntriesCannotReadTheApprovalHistory() {
        final @NotNull String project = decided();
        given(People.in(project).asked()).get("/projects/" + project + "/approvals/history").then().statusCode(403);
    }

    @Test(description = "An entry named twice in one approval is approved once", testName = "d1c03ceb-1c2b-488d-a56c-569e1605d286", priority = 18, groups = "UC-032")
    public void anEntryNamedTwiceInOneApprovalIsApprovedOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = Entries.waiting(project);
        final @NotNull JsonPath answer = approve(project, List.of(entry, entry)).then().statusCode(200).extract().jsonPath();
        assertEquals(answer.getList("approved"), List.of(entry));
        assertEquals(answer.getList("failed"), List.of());
        assertEquals(decisions(project, "").getList("kind"), List.of("approved"));
        assertEquals(itemTotal(project), 200.0);
    }

    @Test(description = "An entry is sent naming its account even where its table ticks the account as not required", testName = "79145de7-fc10-4adf-8dae-791700cd3c95", priority = 19, groups = "UC-032")
    public void anEntryIsSentNamingItsAccountEvenWhereItsTableTicksTheAccountAsNotRequired() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.tableId(project, Structure.ITEM, Structure.ITEM);
        Structure.tick(project, item, table, Structure.columnId(project, "الحساب"), false);
        final @NotNull Map<String, Object> body = Entries.purchaseInto(project, item, table, Map.of());
        body.remove("accountId");
        body.put("submit", true);
        Entries.record(Api.asAdmin(), project, body).then().statusCode(400).body("code", equalTo("requiredColumnMissing"))
                .body("columnKey", equalTo(Structure.key(project, "الحساب")));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/entries/pending").then().statusCode(200).extract().jsonPath().getList("$"), List.of());
    }
}
