// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static redix.support.Api.refusedAs;

public class EditOrDeleteAnUnapprovedEntryTest {
    /** Someone of the field: records, deletes their own entries, adds suppliers, attaches invoices and charges any account. */
    private static @NotNull Person field(final @NotNull String projectId) {
        return People.in(projectId, "addSupplier", "recordEntries", "sendEntries", "describeEntries", "deleteEntries", "attachInvoices", "seeReports",
                "chargeAnyAccount");
    }

    private static @NotNull Map<String, Object> purchase(final @NotNull String projectId, final int amount) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        body.put("amount", amount);
        return body;
    }

    /** A purchase of amount as recorded and kept as a draft, or sent when submit. */
    private static @NotNull String recorded(final @NotNull RequestSpecification as, final @NotNull String projectId, final int amount, final boolean submit) {
        final @NotNull Map<String, Object> body = purchase(projectId, amount);
        body.put("submit", submit);
        return Entries.record(as, projectId, body).then().statusCode(201).extract().path("id");
    }

    /** What changing the entry entryId to a purchase of amount, sent when submit, answers as, made on the entry as as reads it now. */
    private static @NotNull Response change(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId, final int amount, final boolean submit) {
        return changeAt(as, projectId, entryId, amount, submit, Entries.lastChange(as, projectId, entryId));
    }

    /** What the same change answers as, made on the entry as it stood at lastChange: sent again with the lastChange of its first send, it is that send whose answer was lost. */
    private static @NotNull Response changeAt(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId, final int amount, final boolean submit, final long lastChange) {
        final @NotNull Map<String, Object> body = purchase(projectId, amount);
        body.putAll(Map.of("id", entryId, "submit", submit, "lastChange", lastChange));
        return given(as).body(body).put("/projects/" + projectId + "/entries/" + entryId);
    }

    private static @NotNull String entry(final @NotNull String projectId, final @NotNull String entryId) {
        return "/projects/" + projectId + "/entries/" + entryId;
    }

    /** The entries list as as sees it, asked with query. */
    private static @NotNull JsonPath listed(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String query) {
        return given(as).get("/projects/" + projectId + "/entries" + query).then().statusCode(200).extract().jsonPath();
    }

    @Test(description = "Someone who reads sees every sent entry with its status and no one elses draft", testName = "c8287da6-3668-4699-ade4-d56c3e008447", priority = 1, groups = "UC-033")
    public void someoneWhoReadsSeesEverySentEntryWithItsStatusAndNoOneElsesDraft() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = field(project);
        final @NotNull String sent = recorded(Api.asAdmin(), project, 100, true);
        final @NotNull String draft = recorded(field.asked(), project, 200, false);
        final @NotNull JsonPath reader = listed(People.in(project, "seeReports").asked(), project, "");
        assertEquals(reader.getString("find { it.id == '" + sent + "' }.status"), "pendingApproval");
        assertFalse(reader.getList("id").contains(draft));
        assertEquals(listed(field.asked(), project, "").getString("find { it.id == '" + draft + "' }.status"), "draft");
    }

    @Test(description = "Nobody but its author sends changes describes deletes or attaches to a draft", testName = "f0f3f20b-0e5c-47df-bc53-56a1e2957b6e", priority = 2, groups = "UC-033")
    public void nobodyButItsAuthorSendsChangesDescribesDeletesOrAttachesToADraft() {
        final @NotNull String project = Projects.approved();
        final @NotNull String draft = recorded(field(project).asked(), project, 200, false);
        given(Api.asAdmin()).post(entry(project, draft) + "/submit").then().statusCode(403);
        changeAt(Api.asAdmin(), project, draft, 300, false, 0).then().statusCode(403);
        given(Api.asAdmin()).body(Map.of("description", "x")).put(entry(project, draft) + "/description").then().statusCode(403);
        given(Api.asAdmin()).delete(entry(project, draft)).then().statusCode(403);
        given(Api.asAdmin()).body(Map.of("attachmentId", UUID.randomUUID().toString())).post(entry(project, draft) + "/invoice").then().statusCode(403);
    }

    @Test(description = "Once sent the manager reads and changes it before approval", testName = "2b6d64cc-0544-4d15-81be-0c01b3b06864", priority = 3, groups = "UC-033")
    public void onceSentTheManagerReadsAndChangesItBeforeApproval() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = field(project);
        final @NotNull String draft = recorded(field.asked(), project, 200, false);
        given(field.asked()).post(entry(project, draft) + "/submit").then().statusCode(200);
        Entries.read(Api.asAdmin(), project, draft);
        change(Api.asAdmin(), project, draft, 300, true).then().statusCode(200);
        assertEquals(Entries.read(Api.asAdmin(), project, draft).getDouble("entry.amount"), 300.0);
    }

    @Test(description = "The field changes their own draft and not someone elses", testName = "82f624f3-2790-4209-b4b3-e9d1497dcf30", priority = 4, groups = "UC-033")
    public void theFieldChangesTheirOwnDraftAndNotSomeoneElses() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = field(project);
        final @NotNull String theirs = recorded(field(project).asked(), project, 100, false);
        changeAt(field.asked(), project, theirs, 300, false, 0).then().statusCode(403);
        final @NotNull String draft = recorded(field.asked(), project, 200, false);
        final @NotNull Map<String, Object> body = purchase(project, 250);
        body.putAll(Map.of("id", draft, "description", "بلاط", "lastChange", Entries.lastChange(field.asked(), project, draft)));
        given(field.asked()).body(body).put(entry(project, draft)).then().statusCode(200);
        final @NotNull JsonPath read = Entries.read(field.asked(), project, draft);
        assertEquals(read.getDouble("entry.amount"), 250.0);
        assertEquals(read.getString("entry.description"), "بلاط");
    }

    @Test(description = "An edit goes through the checks of a new entry", testName = "3b417a6b-b8cc-4a09-b96b-a6d25d1ce950", priority = 5, groups = "UC-033")
    public void anEditGoesThroughTheChecksOfANewEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = field(project);
        refusedAs(change(field.asked(), project, recorded(field.asked(), project, 200, false), 0, false), 400, "invalidAmount");
    }

    @Test(description = "What waits for a decision is neither changed nor deleted by the field", testName = "34d4c019-9897-41d4-b8b3-e679a899aa72", priority = 6, groups = "UC-033")
    public void whatWaitsForADecisionIsNeitherChangedNorDeletedByTheField() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = field(project);
        final @NotNull String sent = recorded(field.asked(), project, 200, true);
        change(field.asked(), project, sent, 300, false).then().statusCode(409);
        given(field.asked()).delete(entry(project, sent)).then().statusCode(409);
    }

    @Test(description = "A rejected entry is fixed and sent again in one edit and keeps who entered it and when", testName = "d19a54cd-3ac1-4b8a-bea8-55eb18ff6fd2", priority = 7, groups = "UC-033")
    public void aRejectedEntryIsFixedAndSentAgainInOneEditAndKeepsWhoEnteredItAndWhen() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = field(project);
        final @NotNull String id = recorded(field.asked(), project, 100, true);
        final @NotNull String createdAt = Entries.read(Api.asAdmin(), project, id).getString("entry.createdAt");
        given(Api.asAdmin()).body(Map.of("reason", "المبلغ")).post(entry(project, id) + "/reject").then().statusCode(200);
        change(field.asked(), project, id, 175, true).then().statusCode(200).body("status", equalTo("pendingApproval"));
        final @NotNull JsonPath read = Entries.read(Api.asAdmin(), project, id);
        assertEquals(read.getDouble("entry.amount"), 175.0);
        assertEquals(read.getString("entry.createdByUserId"), field.id());
        assertEquals(read.getString("entry.createdAt"), createdAt);
        assertEquals(History.of(Api.asAdmin(), project, "?area=entries").get(0).get("action"), "sent");
    }

    @Test(description = "Notes hold two thousand characters and change on an approved entry", testName = "0f1660cc-bd72-4a12-ba0f-ce4f6ed5bd85", priority = 8, groups = "UC-033")
    public void notesHoldTwoThousandCharactersAndChangeOnAnApprovedEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = Entries.approved(project);
        given(Api.asAdmin()).body(Map.of("description", "ن".repeat(2001))).put(entry(project, id) + "/description").then().statusCode(400);
        given(Api.asAdmin()).body(Map.of("description", "ن".repeat(2000))).put(entry(project, id) + "/description").then().statusCode(200);
        assertEquals(Entries.read(Api.asAdmin(), project, id).getString("entry.description"), "ن".repeat(2000));
    }

    @Test(description = "An approved entry stays as the server keeps it", testName = "2b8fca54-d78f-4c51-a47c-c43c97434a73", priority = 9, groups = "UC-033")
    public void anApprovedEntryStaysAsTheServerKeepsIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = Entries.approved(project);
        given(Api.asAdmin()).delete(entry(project, id)).then().statusCode(403);
        change(Api.asAdmin(), project, id, 999, true).then().statusCode(409);
        assertEquals(Entries.read(Api.asAdmin(), project, id).getDouble("entry.amount"), 200.0);
    }

    @Test(description = "A bill not approved is deleted draft waiting or rejected and its history stays", testName = "854614bc-ceb3-4aff-b0bd-caaf968845a5", priority = 10, groups = "UC-033")
    public void aBillNotApprovedIsDeletedDraftWaitingOrRejectedAndItsHistoryStays() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String id : List.of(Entries.rejected(project), Entries.waiting(project), Entries.draft(project))) {
            given(Api.asAdmin()).delete(entry(project, id)).then().statusCode(200);
            given(Api.asAdmin()).get(entry(project, id)).then().statusCode(404);
        }
        assertEquals(History.of(Api.asAdmin(), project, "?area=entries").stream().filter(line -> line.get("action").equals("deleted")).count(), 3L);
    }

    @Test(description = "Deleting is a permission of its own", testName = "38cf25b6-6bec-4244-8950-ea6d403115fa", priority = 11, groups = "UC-033")
    public void deletingIsAPermissionOfItsOwn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "addSupplier", "recordEntries", "attachInvoices", "seeReports", "chargeAnyAccount");
        given(field.asked()).delete(entry(project, recorded(field.asked(), project, 50, false))).then().statusCode(403);
    }

    @Test(description = "A list row carries its notes account and payment method", testName = "fe99bf0d-1bf9-4471-b99a-ada259a86360", priority = 12, groups = "UC-033")
    public void aListRowCarriesItsNotesAccountAndPaymentMethod() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project, 100);
        body.put("description", "بلاط");
        final @NotNull String id = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        final @NotNull JsonPath row = listed(Api.asAdmin(), project, "").setRootPath("find { it.id == '" + id + "' }");
        assertEquals(row.getString("description"), "بلاط");
        assertEquals(row.getString("accountName"), given(Api.asAdmin()).get("/projects/" + project + "/accounts").then().extract().path("find { it.id == '" + body.get("accountId") + "' }.name"));
        assertEquals(row.getString("paymentMethodName"),
                given(Api.asAdmin()).get("/projects/" + project + "/payment-methods").then().extract().path("find { it.id == '" + body.get("paymentMethodId") + "' }.name"));
    }

    @Test(description = "The list gives the newest as many as asked and every one when not asked", testName = "622baa14-9af3-4cc8-9894-08dcdfedde54", priority = 13, groups = "UC-033")
    public void theListGivesTheNewestAsManyAsAskedAndEveryOneWhenNotAsked() {
        final @NotNull String project = Projects.approved();
        recorded(Api.asAdmin(), project, 100, false);
        recorded(Api.asAdmin(), project, 200, false);
        final @NotNull String newest = recorded(Api.asAdmin(), project, 300, false);
        assertEquals(listed(Api.asAdmin(), project, "").getList("id").size(), 3);
        final @NotNull List<String> two = listed(Api.asAdmin(), project, "?take=2").getList("id");
        assertEquals(two.size(), 2);
        assertEquals(two.get(0), newest);
    }

    @Test(description = "A draft changed without its supplier no longer names one", testName = "37a8d9f5-cb4f-4dd1-9a39-a9a5c0e89655", priority = 14, groups = "UC-033")
    public void aDraftChangedWithoutItsSupplierNoLongerNamesOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project, 200);
        final @NotNull String supplier = Suppliers.add(project, "شركة النخيل");
        body.put("supplierId", supplier);
        final @NotNull String draft = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        assertEquals(Entries.read(Api.asAdmin(), project, draft).getString("entry.supplierId"), supplier);
        change(Api.asAdmin(), project, draft, 200, false).then().statusCode(200);
        assertFalse(Entries.read(Api.asAdmin(), project, draft).getMap("entry").containsKey("supplierId"));
    }

    @Test(description = "A draft changed to take money out keeps the movement it was changed to", testName = "1a6bf3f3-b23f-4466-b725-ac3a1732fa76", priority = 15, groups = "UC-033")
    public void aDraftChangedToTakeMoneyOutKeepsTheMovementItWasChangedTo() {
        final @NotNull String project = Projects.approved();
        final @NotNull String draft = recorded(Api.asAdmin(), project, 200, false);
        for (final @NotNull String movement : List.of("minus", "plus")) {
            final @NotNull Map<String, Object> body = purchase(project, 200);
            body.putAll(Map.of("id", draft, "submit", false, "movement", movement, "lastChange", Entries.lastChange(project, draft)));
            given(Api.asAdmin()).body(body).put(entry(project, draft)).then().statusCode(200);
            final @NotNull JsonPath read = Entries.read(Api.asAdmin(), project, draft);
            assertEquals(read.getString("entry.movement"), movement);
            assertEquals(read.getDouble("entry.amount"), movement.equals("minus") ? -200.0 : 200.0);
        }
    }

    @Test(description = "Findings row 687: a change sent again after it went for approval is answered as kept", testName = "09762d04-2c07-44e1-9016-cdc239abdd55", priority = 16, groups = "UC-033")
    public void aChangeSentAgainAfterItWentForApprovalIsAnsweredAsKept() {
        final @NotNull String project = Projects.approved();
        final @NotNull RequestSpecification recorder = field(project).asked();
        final @NotNull String id = recorded(recorder, project, 150, false);
        final long read = Entries.lastChange(recorder, project, id);
        changeAt(recorder, project, id, 175, true, read).then().statusCode(200).body("status", equalTo("pendingApproval"));
        final long sent = Entries.lastChange(project, id);
        changeAt(recorder, project, id, 175, true, read).then().statusCode(200).body("status", equalTo("pendingApproval"));
        assertEquals(Entries.lastChange(project, id), sent, "sent again, the change writes nothing");
    }

    @Test(description = "Findings row 687: another change to an entry waiting for approval is still refused", testName = "af9e7c53-9666-4436-b779-c4120b0bc600", priority = 17, groups = "UC-033")
    public void anotherChangeToAnEntryWaitingForApprovalIsStillRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull RequestSpecification recorder = field(project).asked();
        final @NotNull String id = recorded(recorder, project, 150, false);
        final long read = Entries.lastChange(recorder, project, id);
        changeAt(recorder, project, id, 175, true, read).then().statusCode(200);
        refusedAs(changeAt(recorder, project, id, 180, true, read), 409, "entryWaitingForDecision");
        assertEquals(Entries.read(project, id).getDouble("entry.amount"), 175.0);
    }

    @Test(description = "A change that carries no last change, sent by an app older than it, is refused as appTooOld and changes nothing (the owner, 28 Dec 2026)", testName = "ccc26920-4934-4cd9-9d6e-a85beb1a908b", priority = 18, groups = "UC-033")
    public void aChangeThatCarriesNoLastChangeIsRefusedAsFromAnAppTooOldAndChangesNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull RequestSpecification recorder = field(project).asked();
        final @NotNull String id = recorded(recorder, project, 150, false);
        final long before = Entries.lastChange(recorder, project, id);
        final @NotNull Map<String, Object> body = purchase(project, 175);
        body.put("id", id);
        refusedAs(given(recorder).body(body).put(entry(project, id)), 409, "appTooOld");
        assertEquals(Entries.read(recorder, project, id).getDouble("entry.amount"), 150.0);
        assertEquals(Entries.lastChange(recorder, project, id), before);
    }

    @Test(description = "A change sent again after someone else changed the entry is refused as entryChangedSince and overwrites nothing (the owner, 28 Dec 2026)", testName = "71b00f72-f2d8-48e6-a081-9696a4e80b71", priority = 19, groups = "UC-033")
    public void aChangeSentAgainAfterSomeoneElseChangedTheEntryIsRefusedAsEntryChangedSinceAndOverwritesNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = recorded(field(project).asked(), project, 150, true);
        final long read = Entries.lastChange(project, id);
        changeAt(Api.asAdmin(), project, id, 175, true, read).then().statusCode(200);
        change(People.in(project, "recordEntries", "sendEntries", "chargeAnyAccount", "manageAnyEntry").asked(), project, id, 180, true).then().statusCode(200);
        final long changed = Entries.lastChange(project, id);
        refusedAs(changeAt(Api.asAdmin(), project, id, 175, true, read), 409, "entryChangedSince");
        assertEquals(Entries.read(project, id).getDouble("entry.amount"), 180.0);
        assertEquals(Entries.lastChange(project, id), changed);
    }

    @Test(description = "A change sent again after its entry was rejected is answered as kept and leaves the rejection as it was (the owner, 28 Dec 2026)", testName = "3e0cff3b-f009-451f-9d5e-e13cbf9c23c0", priority = 20, groups = "UC-033")
    public void aChangeSentAgainAfterItsEntryWasRejectedIsAnsweredAsKeptAndLeavesTheRejection() {
        final @NotNull String project = Projects.approved();
        final @NotNull RequestSpecification recorder = field(project).asked();
        final @NotNull String id = recorded(recorder, project, 150, false);
        final long read = Entries.lastChange(recorder, project, id);
        changeAt(recorder, project, id, 175, true, read).then().statusCode(200);
        given(Api.asAdmin()).body(Map.of("reason", "المبلغ")).post(entry(project, id) + "/reject").then().statusCode(200);
        final long rejected = Entries.lastChange(project, id);
        changeAt(recorder, project, id, 175, true, read).then().statusCode(200).body("status", equalTo("rejected"));
        assertEquals(Entries.lastChange(project, id), rejected);
    }
}
