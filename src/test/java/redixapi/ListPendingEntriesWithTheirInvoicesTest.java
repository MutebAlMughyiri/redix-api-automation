// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.Paging;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Routes;
import redix.support.Structure;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ListPendingEntriesWithTheirInvoicesTest {
    private static @NotNull JsonPath inbox(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/pending").then().statusCode(200).extract().jsonPath();
    }

    /** Each entry the list at query gives as, newest first: its number and its kind, "5 purchase". */
    private static @NotNull List<String> listed(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String query) {
        final @NotNull JsonPath rows = given(as).get("/projects/" + projectId + "/entries" + query).then().statusCode(200).extract().jsonPath();
        return rows.getList("collect { it.number + ' ' + it.kind }");
    }

    /** The ids of the entries the list at query gives the admin, in its order. */
    private static @NotNull List<String> ids(final @NotNull String projectId, final @NotNull String query) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries" + query).then().statusCode(200).extract().jsonPath().getList("id");
    }

    /** Every entry the admin sees in projectId, newest first, read a page of the most a read may ask at a time, each after the last row read (redix-api #212). */
    private static @NotNull List<Map<String, Object>> every(final @NotNull String projectId) {
        final int most = Paging.configured().most();
        final @NotNull List<Map<String, Object>> rows = new ArrayList<>();
        for (String before = ""; ; ) {
            final @NotNull List<Map<String, Object>> page = given(Api.asAdmin()).get("/projects/" + projectId + "/entries?take=" + most + before).then().statusCode(200).extract()
                    .jsonPath().getList("$");
            rows.addAll(page);
            if (page.size() < most) {
                return rows;
            }
            before = "&before=" + page.getLast().get("id");
        }
    }

    /** An entry of amount on the item named item, sent for approval by as; its id. */
    private static @NotNull String sent(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String item, final int amount) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, item));
        if (item.equals(Structure.SALE)) {
            body.remove("paymentMethodId");
        }
        body.putAll(Map.of("amount", amount, "submit", true));
        return Entries.record(as, projectId, body).then().statusCode(201).extract().path("id");
    }

    /** Why the list says as may not change each entry, by its id: "" where they may. */
    private static @NotNull Map<String, String> refusals(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        final @NotNull Map<String, String> refused = new HashMap<>();
        for (final @NotNull Map<String, Object> row : given(as).get("/projects/" + projectId + "/entries").then().statusCode(200).extract().jsonPath().<Map<String, Object>>getList("$")) {
            refused.put(row.get("id").toString(), row.get("changeRefusal").toString());
        }
        return refused;
    }

    private static int numberOf(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/" + entryId).then().statusCode(200).extract().jsonPath().getInt("entry.number");
    }

    @Test(description = "The inbox is oldest first with the file when there is one", testName = "3b3d9fa8-6dc7-404e-9f53-2b9a9a5d34df", priority = 1, groups = "UC-031")
    public void theInboxIsOldestFirstWithTheFileWhenThereIsOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull String first = Entries.waiting(project);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        final @NotNull String file = Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "invoice.png", Files.png(2048), "image/png").then().statusCode(201)
                .extract().path("id");
        body.putAll(Map.of("attachmentId", file, "submit", true));
        final @NotNull String second = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        final @NotNull JsonPath pending = inbox(project);
        assertEquals(pending.getList("id"), List.of(first, second));
        assertEquals(pending.getString("[1].attachmentId"), file);
        assertEquals(pending.getString("[1].contentType"), "image/png");
        assertEquals(pending.getString("[0].attachmentId"), "");
    }

    @Test(description = "A draft and what is decided are not in the inbox", testName = "8882b989-e783-414f-843c-0df1395d15c3", priority = 2, groups = "UC-031")
    public void aDraftAndWhatIsDecidedAreNotInTheInbox() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        Entries.approved(project);
        Entries.rejected(project);
        final @NotNull String waiting = Entries.waiting(project);
        assertEquals(inbox(project).getList("id"), List.of(waiting));
    }

    @Test(description = "Finances inbox leads each waiting entry with its number", testName = "480b5fd2-e0d9-4d5b-b648-5588ab00ec53", priority = 3, groups = "UC-031")
    public void financesInboxLeadsEachWaitingEntryWithItsNumber() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = Entries.waiting(project);
        assertEquals(inbox(project).getInt("[0].number"), numberOf(project, entry));
    }

    @Test(description = "The inbox shows the entrys own number not its place in the inbox", testName = "c0d6c4cd-5130-4127-b8cf-8eca61c71487", priority = 4, groups = "UC-031")
    public void theInboxShowsTheEntrysOwnNumberNotItsPlaceInTheInbox() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        Entries.approved(project);
        final @NotNull String waiting = Entries.waiting(project);
        final @NotNull JsonPath pending = inbox(project);
        assertEquals(pending.getList("$").size(), 1);
        assertEquals(pending.getInt("[0].number"), numberOf(project, waiting));
        assertFalse(pending.getInt("[0].number") == 1, "the third entry kept is not the inbox's first place");
    }

    @Test(description = "Only whoever decides entries sees the inbox or decides", testName = "2d18b46e-334e-4777-95a1-9c139c02e049", priority = 5, groups = "UC-031")
    public void onlyWhoeverDecidesEntriesSeesTheInboxOrDecides() {
        final @NotNull String project = Projects.approved();
        final @NotNull String waiting = Entries.waiting(project);
        for (final @NotNull Person person : List.of(People.in(project, "recordEntries"), People.in(project, "grantPermissions", "seeReports", "generateReports"), People.in(project, "seeReports"))) {
            given(person.asked()).get("/projects/" + project + "/entries/pending").then().statusCode(403);
            given(person.asked()).body(Map.of("entryIds", List.of(waiting))).post("/projects/" + project + "/entries/approve").then().statusCode(403);
            given(person.asked()).body(Map.of("reason", "x")).post("/projects/" + project + "/entries/" + waiting + "/reject").then().statusCode(403);
        }
        given(People.in(project, "seeApprovals").asked()).get("/projects/" + project + "/entries/pending").then().statusCode(200);
    }

    @Test(description = "The list gives only what the search keeps the newest first a page at a time", testName = "e17c9c96-494c-4032-ba7c-09b5c131aaba", priority = 6, groups = "UC-031")
    public void theListGivesOnlyWhatTheSearchKeepsTheNewestFirstAPageAtATime() {
        final @NotNull String project = Projects.approved();
        sent(Api.asAdmin(), project, Structure.SALE, 100);
        sent(Api.asAdmin(), project, Structure.SALE, 200);
        for (final int amount : List.of(300, 400, 500)) {
            sent(Api.asAdmin(), project, Structure.ITEM, amount);
        }
        assertEquals(listed(Api.asAdmin(), project, ""), List.of("5 purchase", "4 purchase", "3 purchase", "2 revenue", "1 revenue"));
        assertEquals(listed(Api.asAdmin(), project, "?kinds=purchase&kinds=contractorPayment&take=2"), List.of("5 purchase", "4 purchase"));
        assertEquals(listed(Api.asAdmin(), project, "?text=200"), List.of("2 revenue"));
        assertEquals(Routes.of("GET", "/projects/{projectId}/entries").queryLists(), List.of("kinds", "statuses"));
    }

    @Test(description = "Where entries stand whose they are and their period are read from the query", testName = "da21a938-3bc0-46fc-8885-682f56892f92", priority = 7, groups = "UC-031")
    public void whereEntriesStandWhoseTheyAreAndTheirPeriodAreReadFromTheQuery() {
        final @NotNull String project = Projects.approved();
        Entries.approve(project, sent(Api.asAdmin(), project, Structure.SALE, 100));
        sent(Api.asAdmin(), project, Structure.ITEM, 300);
        final @NotNull RequestSpecification reader = People.in(project, "seeReports").asked();
        final @NotNull String today = Projects.today().toString();
        assertEquals(listed(reader, project, ""), List.of("2 purchase", "1 revenue"));
        assertEquals(listed(reader, project, "?statuses=pendingApproval"), List.of("2 purchase"));
        assertEquals(listed(reader, project, "?from=" + today + "&to=" + today), List.of("2 purchase", "1 revenue"));
        assertEquals(listed(reader, project, "?from=" + Projects.today().plusDays(1)), List.of());
        assertEquals(listed(reader, project, "?mine=true"), List.of());
    }

    @Test(description = "The count is what the search keeps of what the caller sees", testName = "d413a3f0-0bef-41d5-ba4b-e0c5a4b6e87a", priority = 8, groups = "UC-031")
    public void theCountIsWhatTheSearchKeepsOfWhatTheCallerSees() {
        final @NotNull String project = Projects.approved();
        sent(Api.asAdmin(), project, Structure.SALE, 100);
        sent(Api.asAdmin(), project, Structure.ITEM, 300);
        final @NotNull RequestSpecification reader = People.in(project).asked();
        final @NotNull Map<String, Integer> shown = Map.of("", 2, "?kinds=revenue", 1, "?statuses=approved", 0, "?mine=true", 0, "?kinds=purchase&text=300", 1);
        shown.forEach((query, count) -> {
            final @NotNull JsonPath counted = given(reader).get("/projects/" + project + "/entries/count" + query).then().statusCode(200).extract().jsonPath();
            assertEquals(List.of(counted.getInt("seen"), counted.getInt("shown")), List.of(2, count), query);
        });
    }

    @Test(description = "A row says why its caller may not change it", testName = "0c0316a9-9d76-4e20-8922-dd170b3a0045", priority = 9, groups = "UC-031")
    public void aRowSaysWhyItsCallerMayNotChangeIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull RequestSpecification recorder = People.in(project, "recordEntries", "chargeAnyAccount").asked();
        final @NotNull String own = sent(recorder, project, Structure.ITEM, 100);
        final @NotNull String others = sent(Api.asAdmin(), project, Structure.ITEM, 200);
        assertEquals(List.of(refusals(recorder, project).get(own), refusals(recorder, project).get(others)), List.of("entryWaitingForDecision", "notYourEntry"));
        assertEquals(List.of(refusals(Api.asAdmin(), project).get(own), refusals(Api.asAdmin(), project).get(others)), List.of("", ""));
        assertEquals(refusals(People.in(project, "manageAnyEntry").asked(), project).get(own), "unknownTable");
        Entries.approve(project, others);
        assertEquals(refusals(Api.asAdmin(), project).get(others), "entryApproved");
        Entries.approve(project, own);
        Projects.close(project);
        assertEquals(refusals(Api.asAdmin(), project).get(own), "projectFinished");
    }

    @Test(description = "The entries list read in batches keeps its order and its take", testName = "fd6baf61-f6a0-47d7-9406-d06095f50f0a", priority = 10, groups = "UC-031")
    public void theEntriesListReadInBatchesKeepsItsOrderAndItsTake() {
        final @NotNull String project = Projects.approved();
        Entries.many(project, 1200);
        final @NotNull List<Map<String, Object>> rows = every(project);
        final @NotNull List<String> every = rows.stream().map(row -> row.get("id").toString()).toList();
        assertEquals(new HashSet<>(every).size(), 1200);
        final @NotNull Comparator<Map<String, Object>> newestFirst = Comparator.<Map<String, Object>, String>comparing(row -> row.get("enteredAt").toString())
                .thenComparing(row -> (Integer) row.get("number")).reversed();
        assertEquals(rows, rows.stream().sorted(newestFirst).toList());
        final int most = Paging.configured().most();
        for (final int take : List.of(1, most - 1, most, most + 1, 5000)) {
            assertEquals(ids(project, "?take=" + take), every.subList(0, Math.min(take, most)), "take " + take);
        }
    }

    @Test(description = "A page begins after the entry its before names", testName = "80995934-a849-4af1-96dc-8d966cb44245", priority = 11, groups = "UC-031")
    public void aPageBeginsAfterTheEntryItsBeforeNames() {
        final @NotNull String project = Projects.approved();
        Entries.many(project, 1200);
        final @NotNull List<String> every = every(project).stream().map(row -> row.get("id").toString()).toList();
        final int most = Paging.configured().most();
        for (final int at : List.of(0, 499, 500, 1100, every.size() - 1)) {
            assertEquals(ids(project, "?take=" + most + "&before=" + every.get(at)), every.subList(at + 1, Math.min(at + 1 + most, every.size())), "after " + at);
        }
        for (final @NotNull String before : List.of(UUID.randomUUID().toString(), "x")) {
            refusedAs(given(Api.asAdmin()).get("/projects/" + project + "/entries?before=" + before), 409, "listChanged");
        }
    }

    @Test(description = "A thousand entries are listed within two seconds and their report issued within five", testName = "37c07e1f-be4b-460c-be76-7afcde6a5c22", priority = 12, groups = "UC-031")
    public void aThousandEntriesAreListedWithinTwoSecondsAndTheirReportIssuedWithinFive() {
        final @NotNull String project = Projects.approved();
        Entries.many(project, 1000);
        final long listing = System.nanoTime();
        assertEquals(every(project).size(), 1000);
        assertTrue(System.nanoTime() - listing < 2_000_000_000L, "the list took longer than 2 seconds");
        final long issuing = System.nanoTime();
        given(Api.asAdmin()).post("/projects/" + project + "/periodic-reports").then().statusCode(200);
        assertTrue(System.nanoTime() - issuing < 5_000_000_000L, "the report took longer than 5 seconds");
    }

    @Test(description = "A row says why its caller may not change its description or take it away, and what taking it away asks", testName = "68d907fd-59f2-4370-b7d0-d16639a93cde", priority = 13,
            groups = "UC-031")
    public void aRowSaysWhyItsCallerMayNotChangeItsDescriptionOrTakeItAwayAndWhatTakingItAwayAsks() {
        final @NotNull String project = Projects.approved();
        final @NotNull RequestSpecification recorder = People.in(project, "recordEntries", "chargeAnyAccount", "describeEntries", "deleteEntries").asked();
        final @NotNull String own = sent(recorder, project, Structure.ITEM, 100);
        final @NotNull String others = sent(Api.asAdmin(), project, Structure.ITEM, 200);
        Entries.approve(project, others);
        final @NotNull Map<String, Map<String, Object>> rows = new HashMap<>();
        for (final @NotNull Map<String, Object> row : given(recorder).get("/projects/" + project + "/entries").then().statusCode(200).extract().jsonPath().<Map<String, Object>>getList("$")) {
            rows.put(row.get("id").toString(), row);
        }
        assertEquals(List.of(rows.get(own).get("describeRefusal"), rows.get(own).get("removedWith"), rows.get(own).get("removeRefusal")),
                List.of("", "deleteEntries", "entryWaitingForDecision"));
        assertEquals(List.of(rows.get(others).get("describeRefusal"), rows.get(others).get("removedWith"), rows.get(others).get("removeRefusal")),
                List.of("notYourEntry", "removeApprovedEntries", ""));
    }

    @Test(description = "An empty filter narrows nothing, in the list and in its count", testName = "8d9f53a1-5590-4ff4-9487-bb518c6e53f3", priority = 14, groups = "UC-031")
    public void anEmptyFilterNarrowsNothingInTheListAndInItsCount() {
        final @NotNull String project = Projects.approved();
        sent(Api.asAdmin(), project, Structure.SALE, 100);
        sent(Api.asAdmin(), project, Structure.ITEM, 300);
        final @NotNull RequestSpecification reader = People.in(project).asked();
        assertEquals(listed(reader, project, "?from=&to=&number="), List.of("2 purchase", "1 revenue"));
        final @NotNull JsonPath counted = given(reader).get("/projects/" + project + "/entries/count?from=&to=&number=").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(counted.getInt("seen"), counted.getInt("shown")), List.of(2, 2));
    }

    @Test(description = "A filter written wrong is refused, in the list and in its count", testName = "19cabfea-0f14-4fc5-adcb-a82a097e01cd", priority = 15, groups = "UC-031")
    public void aFilterWrittenWrongIsRefusedInTheListAndInItsCount() {
        final @NotNull String project = Projects.approved();
        sent(Api.asAdmin(), project, Structure.ITEM, 300);
        final @NotNull RequestSpecification reader = People.in(project).asked();
        for (final @NotNull String query : List.of("?from=31-12-2026", "?to=2026-13-40", "?number=abc", "?number=1.5")) {
            refusedAs(given(reader).get("/projects/" + project + "/entries" + query), 400, "badRequest");
            refusedAs(given(reader).get("/projects/" + project + "/entries/count" + query), 400, "badRequest");
        }
    }
}
