// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.Files;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class AttachASharedFileToARecordedEntryTest {
    private static @NotNull String file(final @NotNull String projectId) {
        return Files.upload(Api.asAdmin(), "/projects/" + projectId + "/attachments", "shared.png", Files.png(2048), "image/png").then().statusCode(201).extract().path("id");
    }

    private static @NotNull Response attach(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId, final @NotNull String fileId) {
        return given(as).body(Map.of("attachmentId", fileId)).post("/projects/" + projectId + "/entries/" + entryId + "/invoice");
    }

    private static @NotNull List<String> attachable(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).queryParam("attachable", true).get("/projects/" + projectId + "/entries").then().statusCode(200).extract().path("id");
    }

    private static @NotNull String payment(final @NotNull String projectId) {
        final @NotNull String item = Structure.itemId(projectId, Structure.EMPTY_ITEM);
        return Entries.payment(projectId, item, Contracts.add(projectId, item, "Contractor " + System.nanoTime()), 1000, false);
    }

    @Test(description = "10c_d5_every kind that pays something is listed with or without a file", testName = "d4917ab1-bb24-4b2d-81e9-9c1be17bcfb0", priority = 1, groups = "UC-039")
    public void _10cD5EveryKindThatPaysSomethingIsListedWithOrWithoutAFile() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bare = Entries.purchase(project, Map.of("submit", true));
        final @NotNull String filed = Entries.purchase(project, Map.of("submit", true, "attachmentId", file(project)));
        final @NotNull String paid = payment(project);
        Entries.submit(project, paid);
        assertTrue(attachable(Api.asAdmin(), project).containsAll(List.of(bare, filed, paid)));
    }

    @Test(description = "A removed entry is not listed and cannot take one", testName = "69a1a3c9-dc8e-4bd3-baf4-e3c50627bebe", priority = 2, groups = "UC-039")
    public void aRemovedEntryIsNotListedAndCannotTakeOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull String removed = Entries.purchase(project, Map.of("submit", true));
        Entries.approve(project, removed);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + People.admin().userId() + "/permissions/removeApprovedEntries").then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/entries/" + removed).then().statusCode(200);
        assertFalse(attachable(Api.asAdmin(), project).contains(removed), removed + " is listed");
        attach(Api.asAdmin(), project, removed, file(project)).then().statusCode(404);
    }

    @Test(description = "An entry whose amount is minus, a partner's withdrawal among them, is listed and takes a file", testName = "ea9295bd-d174-40f3-9826-0ee90adbf175", priority = 16, groups = "UC-039")
    public void anEntryWhoseAmountIsMinusAPartnersWithdrawalAmongThemIsListedAndTakesAFile() {
        final @NotNull String project = Projects.approved();
        final @NotNull String deduction = Entries.purchase(project, Map.of("amount", 50, "movement", "minus", "description", "Discount", "submit", true));
        Structure.addCapital(project, "Partner One");
        final @NotNull String withdrawal = Entries.capital(project, Structure.tableId(project, Structure.CAPITAL, "Partner One"), Api.asAdmin(), true, 300);
        Entries.submit(project, withdrawal);
        Entries.approve(project, withdrawal);
        assertTrue(attachable(Api.asAdmin(), project).containsAll(List.of(deduction, withdrawal)));
        for (final @NotNull String entry : List.of(deduction, withdrawal)) {
            final @NotNull String receipt = file(project);
            attach(Api.asAdmin(), project, entry, receipt).then().statusCode(200);
            assertTrue(Entries.read(project, entry).getList("attachments.attachmentId").contains(receipt));
        }
    }

    @Test(description = "10f_field lists and attaches to their own alone", testName = "5380611c-17d0-4d9e-9b9a-9ba7d24c701b", priority = 3, groups = "UC-039")
    public void _10fFieldListsAndAttachesToTheirOwnAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries", "attachInvoices", "chargeAnyAccount");
        final @NotNull String mine = Entries.draft(project, field.asked());
        final @NotNull String theirs = Entries.purchase(project, Map.of("submit", true));
        assertEquals(attachable(field.asked(), project), List.of(mine));
        attach(field.asked(), project, mine, file(project)).then().statusCode(200);
        refusedAs(attach(field.asked(), project, theirs, file(project)), 403, "notYourEntry");
    }

    @Test(description = "10f_whoever manages any entry lists and attaches to others but never to their drafts", testName = "f38e59e6-5977-4e72-9287-af29ebe69d1b", priority = 4, groups = "UC-039")
    public void _10fWhoeverManagesAnyEntryListsAndAttachesToOthersButNeverToTheirDrafts() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = People.in(project, "recordEntries", "sendEntries", "chargeAnyAccount");
        final @NotNull Person manager = People.in(project, "recordEntries", "attachInvoices", "manageAnyEntry");
        final @NotNull String draft = Entries.draft(project, author.asked());
        final @NotNull String sent = Entries.draft(project, author.asked());
        given(author.asked()).post("/projects/" + project + "/entries/" + sent + "/submit").then().statusCode(200);
        final @NotNull List<String> listed = attachable(manager.asked(), project);
        assertTrue(listed.contains(sent) && !listed.contains(draft), "listed " + listed);
        attach(manager.asked(), project, sent, file(project)).then().statusCode(200);
        refusedAs(attach(manager.asked(), project, draft, file(project)), 403, "notYourEntry");
    }

    @Test(description = "10a_r10_a file goes on an approved entry its figures stay and a history line is written", testName = "dd606ca4-9118-45fe-b937-bc8a2ab5829c", priority = 5, groups = "UC-039")
    public void _10aR10AFileGoesOnAnApprovedEntryItsFiguresStayAndAHistoryLineIsWritten() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = Entries.approved(project);
        final @NotNull JsonPath before = Entries.read(project, entry);
        attach(Api.asAdmin(), project, entry, file(project)).then().statusCode(200);
        final @NotNull JsonPath after = Entries.read(project, entry);
        assertEquals(after.getDouble("entry.amount"), before.getDouble("entry.amount"));
        assertEquals(after.getString("entry.status"), "approved");
        assertEquals(after.getList("attachments").size(), 1);
    }

    @Test(description = "10e_r5_an entry with a file is listed and keeps both files after the attach", testName = "5031f550-0b5d-487e-a778-21e490930d92", priority = 6, groups = "UC-039")
    public void _10eR5AnEntryWithAFileIsListedAndKeepsBothFilesAfterTheAttach() {
        final @NotNull String project = Projects.approved();
        final @NotNull String first = file(project);
        final @NotNull String entry = Entries.purchase(project, Map.of("attachmentId", first, "submit", true));
        assertTrue(attachable(Api.asAdmin(), project).contains(entry));
        final @NotNull String second = file(project);
        attach(Api.asAdmin(), project, entry, second).then().statusCode(200);
        assertEquals(Entries.read(project, entry).getList("attachments.attachmentId"), List.of(first, second));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/entries/pending").then().statusCode(200).extract().path("find { it.id == '" + entry + "' }.attachmentId"),
                first);
    }

    @Test(description = "10g_r9_the entrys page carries every file it holds the oldest first each with its role name type and date", testName = "a4961fea-2be2-48cb-a909-bd95b5c0c8e1", priority = 7, groups = "UC-039")
    public void _10gR9TheEntrysPageCarriesEveryFileItHoldsTheOldestFirstEachWithItsRoleNameTypeAndDate() {
        final @NotNull String project = Projects.approved();
        final @NotNull String first = file(project);
        final @NotNull String entry = Entries.purchase(project, Map.of("attachmentId", first));
        final @NotNull String second = file(project);
        attach(Api.asAdmin(), project, entry, second).then().statusCode(200);
        final @NotNull JsonPath files = Entries.read(project, entry);
        assertEquals(files.getList("attachments.attachmentId"), List.of(first, second));
        for (int i = 0; i < 2; i++) {
            assertEquals(files.getString("attachments[" + i + "].role"), "invoice");
            assertEquals(files.getString("attachments[" + i + "].fileName"), "shared.png");
            assertEquals(files.getString("attachments[" + i + "].contentType"), "image/png");
            assertFalse(files.getString("attachments[" + i + "].uploadedAt").isEmpty());
        }
    }

    @Test(description = "10g_an entry with no file carries none and no other entrys file", testName = "23247592-1f3a-44e1-9dc8-da24dc43bcb2", priority = 8, groups = "UC-039")
    public void _10gAnEntryWithNoFileCarriesNoneAndNoOtherEntrysFile() {
        final @NotNull String project = Projects.approved();
        Entries.purchase(project, Map.of("attachmentId", file(project)));
        final @NotNull String bare = Entries.purchase(project, Map.of());
        assertEquals(Entries.read(project, bare).getList("attachments"), List.of());
    }

    @Test(description = "Each file takes its tables role", testName = "b2def98b-35bf-4a5d-bc6c-e7fdc8ac7cc7", priority = 9, groups = "UC-039")
    public void eachFileTakesItsTablesRole() {
        final @NotNull String project = Projects.approved();
        final @NotNull String purchase = Entries.purchase(project, Map.of());
        final @NotNull String paid = payment(project);
        attach(Api.asAdmin(), project, purchase, file(project)).then().statusCode(200);
        attach(Api.asAdmin(), project, paid, file(project)).then().statusCode(200);
        assertEquals(Entries.read(project, purchase).getString("attachments[0].role"), "invoice");
        assertEquals(Entries.read(project, paid).getString("attachments[0].role"), "receipt");
    }

    @Test(description = "A waiting entry stays waiting and a draft stays a draft", testName = "0ab3ee29-b424-4cda-8d7f-1c449886b35d", priority = 10, groups = "UC-039")
    public void aWaitingEntryStaysWaitingAndADraftStaysADraft() {
        final @NotNull String project = Projects.approved();
        final @NotNull String waiting = Entries.waiting(project);
        final @NotNull String draft = Entries.draft(project);
        attach(Api.asAdmin(), project, waiting, file(project)).then().statusCode(200);
        attach(Api.asAdmin(), project, draft, file(project)).then().statusCode(200);
        assertEquals(Entries.read(project, waiting).getString("entry.status"), "pendingApproval");
        assertEquals(Entries.read(project, draft).getString("entry.status"), "draft");
    }

    @Test(description = "An approved entry stays approved and nobody is asked again", testName = "8fb5aa66-c9d8-4190-ba99-b1407660b048", priority = 11, groups = "UC-039")
    public void anApprovedEntryStaysApprovedAndNobodyIsAskedAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person decider = People.in(project, "approveEntries");
        final @NotNull String entry = Entries.approved(project);
        final int told = given(decider.asked()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("$").size();
        attach(Api.asAdmin(), project, entry, file(project)).then().statusCode(200);
        assertEquals(Entries.read(project, entry).getString("entry.status"), "approved");
        assertEquals(given(decider.asked()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("$").size(), told);
    }

    @Test(description = "A file already on an entry is refused", testName = "0aef2ae2-0a7c-4b57-b113-2108237e9b80", priority = 12, groups = "UC-039")
    public void aFileAlreadyOnAnEntryIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String shared = file(project);
        final @NotNull String entry = Entries.purchase(project, Map.of("attachmentId", shared));
        refusedAs(attach(Api.asAdmin(), project, entry, shared), 409, "invoiceAlreadyAttached");
        refusedAs(attach(Api.asAdmin(), project, Entries.purchase(project, Map.of()), shared), 409, "invoiceAlreadyAttached");
    }

    @Test(description = "A file of no such attachment is refused", testName = "e9e7655d-516d-4eb0-8a00-b264c1b78356", priority = 13, groups = "UC-039")
    public void aFileOfNoSuchAttachmentIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = Entries.purchase(project, Map.of());
        refusedAs(attach(Api.asAdmin(), project, entry, UUID.randomUUID().toString()), 400, "unknownAttachment");
        refusedAs(attach(Api.asAdmin(), project, entry, file(Projects.approved())), 400, "unknownAttachment");
    }

    @Test(description = "An edit keeps the shared file and a file chosen in the form replaces only its own", testName = "f2f517f3-c4e5-4425-8b55-0ab916fea94a", priority = 14, groups = "UC-039")
    public void anEditKeepsTheSharedFileAndAFileChosenInTheFormReplacesOnlyItsOwn() {
        final @NotNull String project = Projects.approved();
        final @NotNull String own = file(project);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        body.put("attachmentId", own);
        final @NotNull String entry = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        final @NotNull String sharedFile = file(project);
        attach(Api.asAdmin(), project, entry, sharedFile).then().statusCode(200);
        body.put("description", "بعد المشاركة");
        body.put("lastChange", Entries.lastChange(project, entry));
        given(Api.asAdmin()).body(body).put("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        assertEquals(Entries.read(project, entry).getList("attachments.attachmentId"), List.of(own, sharedFile));
        final @NotNull String chosen = file(project);
        body.put("attachmentId", chosen);
        body.put("lastChange", Entries.lastChange(project, entry));
        given(Api.asAdmin()).body(body).put("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        final @NotNull List<String> held = Entries.read(project, entry).getList("attachments.attachmentId");
        assertTrue(held.size() == 2 && held.containsAll(List.of(sharedFile, chosen)), held.toString());
    }

    @Test(description = "An edit sending back a file the entry holds keeps it once", testName = "fec9f04d-29d5-4653-a5b9-e3949a529b6f", priority = 15, groups = "UC-039")
    public void anEditSendingBackAFileTheEntryHoldsKeepsItOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        body.put("attachmentId", file(project));
        final @NotNull String entry = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        final @NotNull String sharedFile = file(project);
        attach(Api.asAdmin(), project, entry, sharedFile).then().statusCode(200);
        body.put("attachmentId", sharedFile);
        body.put("lastChange", Entries.lastChange(project, entry));
        given(Api.asAdmin()).body(body).put("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        assertEquals(Entries.read(project, entry).getList("attachments.attachmentId"), List.of(sharedFile));
    }

    @Test(description = "A change that replaced an entry's own file beside a shared one, sent again after its answer was lost, finds its file and is answered as kept, writing nothing (the owner, 28 Dec 2026)", testName = "63ef4a38-210a-44f8-8c14-e5cd9b7c5cbe", priority = 16, groups = "UC-039")
    public void aChangeThatReplacedTheOwnFileSentAgainFindsItsFileAndIsAnsweredAsKept() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        body.put("attachmentId", file(project));
        final @NotNull String entry = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        final @NotNull String sharedFile = file(project);
        attach(Api.asAdmin(), project, entry, sharedFile).then().statusCode(200);
        final @NotNull String chosen = file(project);
        body.putAll(Map.of("attachmentId", chosen, "lastChange", Entries.lastChange(project, entry)));
        given(Api.asAdmin()).body(body).put("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        final long sent = Entries.lastChange(project, entry);
        given(Api.asAdmin()).body(body).put("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        assertEquals(Entries.read(project, entry).getList("attachments.attachmentId"), List.of(sharedFile, chosen));
        assertEquals(Entries.lastChange(project, entry), sent, "sent again, the change writes nothing");
    }
}
