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
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class SubmitAnEntryForApprovalTest {
    private static @NotNull Map<String, Object> purchase(final @NotNull String projectId) {
        return Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
    }

    private static @NotNull JsonPath recorded(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return Entries.record(as, projectId, body).then().statusCode(201).extract().jsonPath();
    }

    private static @NotNull Response submit(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId) {
        return given(as).post("/projects/" + projectId + "/entries/" + entryId + "/submit");
    }

    private static void reject(final @NotNull String projectId, final @NotNull String entryId) {
        given(Api.asAdmin()).body(Map.of("reason", "Wrong supplier")).post("/projects/" + projectId + "/entries/" + entryId + "/reject").then().statusCode(200);
    }

    private static int numberOf(final @NotNull String projectId, final @NotNull String entryId) {
        return Entries.read(Api.asAdmin(), projectId, entryId).getInt("entry.number");
    }

    private static @NotNull Person field(final @NotNull String projectId) {
        return People.in(projectId, "recordEntries", "sendEntries", "chargeAnyAccount");
    }

    @Test(description = "A draft with its file is sent and is pending", testName = "3d46d196-11cc-4735-a600-4e9e3bcbb6b1", priority = 1, groups = "UC-028")
    public void aDraftWithItsFileIsSentAndIsPending() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("attachmentId", Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "invoice.png", Files.png(2048), "image/png").then().statusCode(201)
                .extract().path("id"));
        final @NotNull String id = recorded(Api.asAdmin(), project, body).getString("id");
        submit(Api.asAdmin(), project, id).then().statusCode(200).body("entry.status", equalTo("pendingApproval"));
    }

    @Test(description = "A draft with no file is sent", testName = "eb29ba5d-f9ce-4e7d-9b7b-5559235bae91", priority = 2, groups = "UC-028")
    public void aDraftWithNoFileIsSent() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = recorded(Api.asAdmin(), project, purchase(project)).getString("id");
        submit(Api.asAdmin(), project, id).then().statusCode(200).body("entry.status", equalTo("pendingApproval")).body("attachments", equalTo(List.of()));
    }

    @Test(description = "Every required column left empty is named", testName = "9aeb1f24-c627-435d-8fd7-d596f4fff837", priority = 3, groups = "UC-028")
    public void everyRequiredColumnLeftEmptyIsNamed() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull List<String> keys = Stream.of("Truck number", "Driver").map(name -> Structure.addColumn(project, name, "text", true)).toList();
        final @NotNull String id = recorded(Api.asAdmin(), project, body).getString("id");
        submit(Api.asAdmin(), project, id).then().statusCode(400).body("code", equalTo("entryIncomplete")).body("missing", hasItems(keys.toArray()));
    }

    @Test(description = "What a draft holds is what answers its columns", testName = "0658d2c4-9eba-4139-9405-21c86290a3dc", priority = 4, groups = "UC-028")
    public void whatADraftHoldsIsWhatAnswersItsColumns() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("columnValues", Map.of(Structure.addColumn(project, "Truck number", "text", true), "Truck 7"));
        submit(Api.asAdmin(), project, recorded(Api.asAdmin(), project, body).getString("id")).then().statusCode(200);
    }

    @Test(description = "A draft contractor payment is sent with or without its receipt and waits on its contract", testName = "798ad66e-ac39-471e-92a1-d3e36c9d0c0d", priority = 5, groups = "UC-028")
    public void aDraftContractorPaymentIsSentWithOrWithoutItsReceiptAndWaitsOnItsContract() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull String contract = Contracts.add(project, item, "Contractor Co");
        submit(Api.asAdmin(), project, Entries.payment(project, item, contract, 1500, false)).then().statusCode(200);
        final @NotNull Map<String, Object> withReceipt = Entries.paymentOf(project, item, contract, 500);
        withReceipt.put("attachmentId", Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "receipt.png", Files.png(2048), "image/png").then().statusCode(201)
                .extract().path("id"));
        submit(Api.asAdmin(), project, recorded(Api.asAdmin(), project, withReceipt).getString("id")).then().statusCode(200);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().extract().jsonPath().getDouble("find { it.id == '" + contract + "' }.pending"), 2000.0);
    }

    @Test(description = "A rejected entry can be sent again", testName = "dbadbbcd-4507-4191-84b0-d7dceb909680", priority = 6, groups = "UC-028")
    public void aRejectedEntryCanBeSentAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = Entries.waiting(project);
        reject(project, id);
        submit(Api.asAdmin(), project, id).then().statusCode(200).body("entry.status", equalTo("pendingApproval"));
    }

    @Test(description = "An entry already sent cannot be sent again", testName = "807e3fd9-e83d-4976-bf96-c7a67986f926", priority = 7, groups = "UC-028")
    public void anEntryAlreadySentCannotBeSentAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = Entries.waiting(project);
        refusedAs(submit(Api.asAdmin(), project, id), 409, "entryNotSubmittable");
        Entries.approve(project, id);
        refusedAs(submit(Api.asAdmin(), project, id), 409, "entryNotSubmittable");
    }

    @Test(description = "Field sends their own entry and not anothers and finance sends anyones rejected entry but not their draft", testName = "f842e83f-124c-4d00-8c33-db16fd6aa149", priority = 8, groups = "UC-028")
    public void fieldSendsTheirOwnEntryAndNotAnothersAndFinanceSendsAnyonesRejectedEntryButNotTheirDraft() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = field(project);
        final @NotNull Person other = field(project);
        final @NotNull Person finance = People.in(project, "recordEntries", "sendEntries", "chargeAnyAccount", "manageAnyEntry");
        final @NotNull String draft = recorded(author.asked(), project, purchase(project)).getString("id");
        refusedAs(submit(other.asked(), project, draft), 403, "notYourEntry");
        refusedAs(submit(finance.asked(), project, draft), 403, "notYourEntry");
        submit(author.asked(), project, draft).then().statusCode(200);
        reject(project, draft);
        submit(finance.asked(), project, draft).then().statusCode(200);
    }

    @Test(description = "A draft is its authors alone until it is sent", testName = "70cbec59-672b-45ec-9e66-54474b56e065", priority = 9, groups = "UC-028")
    public void aDraftIsItsAuthorsAloneUntilItIsSent() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = field(project);
        final @NotNull Person other = People.in(project, "recordEntries", "chargeAnyAccount", "manageAnyEntry");
        final @NotNull String draft = recorded(author.asked(), project, purchase(project)).getString("id");
        given(other.asked()).get("/projects/" + project + "/entries/" + draft).then().statusCode(404);
        assertTrue(!given(other.asked()).get("/projects/" + project + "/entries").then().statusCode(200).extract().jsonPath().getList("id").contains(draft));
        submit(author.asked(), project, draft).then().statusCode(200);
        Entries.read(other.asked(), project, draft);
    }

    @Test(description = "Who holds no send entries cannot send an entry", testName = "7f1ace3a-e338-4e52-8b1e-38dffe48a546", priority = 10, groups = "UC-028")
    public void whoHoldsNoSendEntriesCannotSendAnEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = field(project);
        final @NotNull String draft = recorded(author.asked(), project, purchase(project)).getString("id");
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + author.id() + "/permissions/sendEntries").then().statusCode(200);
        submit(author.asked(), project, draft).then().statusCode(403);
    }

    @Test(description = "Row_201_an opened entry reads itself by its ID", testName = "41555254-ac3e-4d95-a0a6-fe3a3a6eca39", priority = 11, groups = "UC-028")
    public void row201AnOpenedEntryReadsItselfByItsId() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = Entries.waiting(project);
        given(Api.asAdmin()).get("/projects/" + project + "/entries/" + id + "/row").then().statusCode(200).body("id", equalTo(id)).body("status", equalTo("pendingApproval"));
    }

    @Test(description = "Row_201_someone elses draft and an entry that does not exist are not found", testName = "90080583-c336-45f8-ad02-20c4e4bc34dc", priority = 12, groups = "UC-028")
    public void row201SomeoneElsesDraftAndAnEntryThatDoesNotExistAreNotFound() {
        final @NotNull String project = Projects.approved();
        final @NotNull String draft = recorded(field(project).asked(), project, purchase(project)).getString("id");
        given(field(project).asked()).get("/projects/" + project + "/entries/" + draft + "/row").then().statusCode(404);
        given(Api.asAdmin()).get("/projects/" + project + "/entries/" + UUID.randomUUID() + "/row").then().statusCode(404);
    }

    @Test(description = "An entry of another project is not found and someone outside is refused", testName = "f17feaf7-0c34-4ece-884d-021d3e86cda0", priority = 13, groups = "UC-028")
    public void anEntryOfAnotherProjectIsNotFoundAndSomeoneOutsideIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String theirs = Entries.draft(Projects.approved());
        submit(Api.asAdmin(), project, theirs).then().statusCode(404);
        submit(People.in(Projects.approved(), "recordEntries").asked(), project, Entries.draft(project)).then().statusCode(403);
    }

    @Test(description = "A finished project sends nothing", testName = "dff237bb-4d27-400c-8803-6985b94ab148", priority = 14, groups = "UC-028")
    public void aFinishedProjectSendsNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull String draft = Entries.draft(project);
        Projects.close(project);
        refusedAs(submit(Api.asAdmin(), project, draft), 409, "projectFinished");
    }

    @Test(description = "Sending is in the history and a refusal is not", testName = "2f4270e5-3675-4d58-b7c8-45d8fd13ed51", priority = 15, groups = "UC-028")
    public void sendingIsInTheHistoryAndARefusalIsNot() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = recorded(Api.asAdmin(), project, purchase(project)).getString("id");
        submit(field(project).asked(), project, entry).then().statusCode(403);
        submit(Api.asAdmin(), project, entry).then().statusCode(200);
        final @NotNull List<String> actions = History.of(Api.asAdmin(), project, "?area=entries").stream().map(line -> line.get("action").toString()).toList();
        assertEquals(actions, List.of("sent", "drafted"));
    }

    @Test(description = "A kept entry has a number and the next one kept in the project has the next", testName = "7e6fac86-b872-49af-9f77-29ae68509c3a", priority = 16, groups = "UC-028")
    public void aKeptEntryHasANumberAndTheNextOneKeptInTheProjectHasTheNext() {
        final @NotNull String project = Projects.approved();
        final int first = numberOf(project, Entries.draft(project));
        assertEquals(numberOf(project, Entries.draft(project)), first + 1);
    }

    @Test(description = "Each project counts its own and takes none of another projects numbers", testName = "9c896fa7-dc90-4f81-828f-211c3c28a14b", priority = 17, groups = "UC-028")
    public void eachProjectCountsItsOwnAndTakesNoneOfAnotherProjectsNumbers() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final int first = numberOf(project, Entries.draft(project));
        final int theirs = numberOf(other, Entries.draft(other));
        assertEquals(theirs, first, "each project counts from its own start");
        assertEquals(numberOf(project, Entries.draft(project)), first + 1);
    }

    @Test(description = "A draft and a pending entry have their number and a deleted draft leaves its number unused", testName = "84b43c85-df9a-43cd-89b1-f0e0e120ebd3", priority = 18, groups = "UC-028")
    public void aDraftAndAPendingEntryHaveTheirNumberAndADeletedDraftLeavesItsNumberUnused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String draft = Entries.draft(project);
        final int number = numberOf(project, draft);
        assertEquals(numberOf(project, Entries.waiting(project)), number + 1);
        given(Api.asAdmin()).delete("/projects/" + project + "/entries/" + draft).then().statusCode(200);
        assertEquals(numberOf(project, Entries.draft(project)), number + 2, "the deleted draft's number stays unused");
    }

    @Test(description = "An upload sent again answers its number and takes no other", testName = "1dd1033b-6e02-4367-9644-4f0dd3395716", priority = 19, groups = "UC-028")
    public void anUploadSentAgainAnswersItsNumberAndTakesNoOther() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String id = recorded(Api.asAdmin(), project, body).getString("id");
        final int number = numberOf(project, id);
        Entries.record(Api.asAdmin(), project, body).then().statusCode(200).body("number", equalTo(number));
        assertEquals(numberOf(project, Entries.draft(project)), number + 1);
    }

    @Test(description = "Changing moving approving removing and restoring an entry keeps its number", testName = "3a8bc124-fecc-4968-914c-8f9936ce0954", priority = 20, groups = "UC-028")
    public void changingMovingApprovingRemovingAndRestoringAnEntryKeepsItsNumber() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String id = recorded(Api.asAdmin(), project, body).getString("id");
        final int number = numberOf(project, id);
        final @NotNull Map<String, Object> moved = Entries.purchaseOf(project, Structure.itemId(project, "الخرسانة"));
        moved.putAll(Map.of("id", id, "amount", 350));
        moved.remove("submit");
        moved.put("lastChange", Entries.lastChange(project, id));
        given(Api.asAdmin()).body(moved).put("/projects/" + project + "/entries/" + id).then().statusCode(200);
        assertEquals(numberOf(project, id), number);
        Entries.submit(project, id);
        Entries.approve(project, id);
        assertEquals(numberOf(project, id), number);
        for (final @NotNull String permission : List.of("removeApprovedEntries", "restoreEntries")) {
            given(Api.asAdmin()).post("/projects/" + project + "/users/" + People.admin().userId() + "/permissions/" + permission).then().statusCode(200);
        }
        given(Api.asAdmin()).delete("/projects/" + project + "/entries/" + id).then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + project + "/entries/" + id + "/restore").then().statusCode(200);
        assertEquals(numberOf(project, id), number);
    }

    @Test(description = "Entries arriving at the same moment each take a number of their own", testName = "4978d384-f6ab-4f9f-83dd-d3cde0603d94", priority = 21, groups = "UC-028")
    public void entriesArrivingAtTheSameMomentEachTakeANumberOfTheirOwn() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        final @NotNull List<Integer> numbers = IntStream.range(0, 8).parallel().mapToObj(i -> Entries.record(Api.asAdmin(), project, purchase(project)).then().statusCode(201)
                .extract().jsonPath().getString("id")).map(id -> numberOf(project, id)).toList();
        assertEquals(numbers.stream().distinct().count(), 8L, "numbers " + numbers);
    }

    @Test(description = "The database refuses a second entry of the project with the same number", testName = "a026023e-1cc4-4637-a2b4-bc661078bdac", priority = 22, enabled = false, groups = "UC-028")
    public void theDatabaseRefusesASecondEntryOfTheProjectWithTheSameNumber() {
        throw new AssertionError("about the table's unique index, inside the server; entries arriving at once is the 21st test");
    }

    @Test(description = "The number filter lists that entry alone and a number no entry has lists nothing", testName = "86b411a7-266f-4a1b-8ec8-e02764bf8cea", priority = 23, groups = "UC-028")
    public void theNumberFilterListsThatEntryAloneAndANumberNoEntryHasListsNothing() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        final @NotNull String id = Entries.draft(project);
        final int number = numberOf(project, id);
        Entries.draft(project);
        assertEquals(given(Api.asAdmin()).queryParam("number", number).get("/projects/" + project + "/entries").then().statusCode(200).extract().path("id"), List.of(id));
        assertEquals(given(Api.asAdmin()).queryParam("number", 9999).get("/projects/" + project + "/entries").then().statusCode(200).extract().path("id"), List.of());
    }

    @Test(description = "A number of an entry the person may not see lists nothing as a number no entry has", testName = "bd8a89c3-5db3-4c24-ae13-6fb10766b449", priority = 24, groups = "UC-028")
    public void aNumberOfAnEntryThePersonMayNotSeeListsNothingAsANumberNoEntryHas() {
        final @NotNull String project = Projects.approved();
        final int number = numberOf(project, Entries.draft(project));
        assertEquals(given(field(project).asked()).queryParam("number", number).get("/projects/" + project + "/entries").then().statusCode(200).extract().path("id"), List.of());
    }

    @Test(description = "Entry numbers_every entry is numbered in its project by its date then when it was made and every figure stays", testName = "11b9f541-164e-4ad7-92fa-acede0e327c3", priority = 25, enabled = false, groups = "UC-028")
    public void entryNumbersEveryEntryIsNumberedInItsProjectByItsDateThenWhenItWasMadeAndEveryFigureStays() {
        throw new AssertionError("about the migration that numbered the entries that existed before, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "Reading a draft answers what its kind has and empty for the rest", testName = "a453c652-bc46-4a55-ba1d-72eac58ed696", priority = 26, groups = "UC-028")
    public void readingADraftAnswersWhatItsKindHasAndEmptyForTheRest() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull JsonPath draft = Entries.read(Api.asAdmin(), project, recorded(Api.asAdmin(), project, body).getString("id"));
        assertEquals(draft.getString("entry.status"), "draft");
        assertEquals(draft.getString("itemId"), body.get("itemId"));
        assertEquals(draft.getString("entry.supplierId"), null);
        assertFalse(draft.getBoolean("isOutsideContract"));
        assertEquals(draft.getList("attachments"), List.of());
    }

    @Test(description = "Reading a credit note answers what it is linked to", testName = "9f5ce5be-d721-4257-90cc-2e52effe5d45", priority = 27, groups = "UC-028")
    public void readingACreditNoteAnswersWhatItIsLinkedTo() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull Map<String, Object> credit = Entries.purchaseOf(project, item);
        credit.putAll(Map.of("amount", 200, "movement", "minus"));
        final @NotNull JsonPath read = Entries.read(Api.asAdmin(), project, recorded(Api.asAdmin(), project, credit).getString("id"));
        assertEquals(read.getDouble("entry.amount"), -200.0);
        assertEquals(read.getString("itemId"), item);
        assertEquals(read.getString("tableId"), credit.get("tableId"));
    }

    @Test(description = "A rejected revenue entry is sent again and waits once more", testName = "fa04e901-8a56-40f8-99a9-fd1e1821329e", priority = 28, groups = "UC-028")
    public void aRejectedRevenueEntryIsSentAgainAndWaitsOnceMore() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "Partner One");
        final @NotNull String table = Structure.tableId(project, Structure.CAPITAL, "Partner One");
        final @NotNull String movement = Entries.capital(project, table, Api.asAdmin(), false, 5000);
        Entries.submit(project, movement);
        reject(project, movement);
        submit(Api.asAdmin(), project, movement).then().statusCode(200).body("entry.status", equalTo("pendingApproval"));
    }

    @Test(description = "Money in a table read by its ID is left to whoever has that table ticked and whoever manages users", testName = "7d4ff924-a70b-4759-bcf3-2355c7ff3230", priority = 29, groups = "UC-028")
    public void moneyInATableReadByItsIdIsLeftToWhoeverHasThatTableTickedAndWhoeverManagesUsers() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "Partner One");
        final @NotNull String table = Structure.tableId(project, Structure.CAPITAL, "Partner One");
        final @NotNull String movement = Entries.capital(project, table, Api.asAdmin(), false, 5000);
        Entries.submit(project, movement);
        final @NotNull Person ticked = People.in(project);
        Entries.read(ticked.asked(), project, movement);
        People.seeTables(project, ticked.id(), false, table).then().statusCode(200);
        given(ticked.asked()).get("/projects/" + project + "/entries/" + movement).then().statusCode(404);
        final @NotNull Person manager = People.in(project, "tickTables");
        People.seeTables(project, manager.id(), false, table).then().statusCode(200);
        Entries.read(manager.asked(), project, movement);
    }

    @Test(description = "A list shows ones own entries and others only to whoever sees others entries", testName = "e012a053-9596-461a-a651-7ba4726ded9d", priority = 30, groups = "UC-028")
    public void aListShowsOnesOwnEntriesAndOthersOnlyToWhoeverSeesOthersEntries() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person author = field(project);
        final @NotNull String sent = recorded(author.asked(), project, purchase(project)).getString("id");
        submit(author.asked(), project, sent).then().statusCode(200);
        final @NotNull Person bare = People.bare(project, "recordEntries", "chargeAnyAccount");
        final @NotNull String own = recorded(bare.asked(), project, purchase(project)).getString("id");
        final @NotNull List<Object> listed = given(bare.asked()).get("/projects/" + project + "/entries").then().statusCode(200).extract().jsonPath().getList("id");
        assertTrue(listed.contains(own) && !listed.contains(sent), listed.toString());
        assertTrue(given(People.in(project).asked()).get("/projects/" + project + "/entries").then().statusCode(200).extract().jsonPath().getList("id").contains(sent));
    }
}
