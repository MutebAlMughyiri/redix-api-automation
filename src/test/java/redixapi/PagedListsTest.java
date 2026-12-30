// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.Paging;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.Structure;
import redix.support.Suppliers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/** The lists read most answer a page (redix-api #212), and so does every list that can grow, of the caller's own number of rows, ten until they keep another,
 *  never more than fifty rows (redix-api #235). */
public class PagedListsTest {
    /** The most rows one page of any list holds, whatever it asks (the owner, 30 Dec 2026, redix-api #235 R7). */
    private static final int MOST = 50;

    /** A list answered a page at a time: its address, who reads it, and the field that names a row as the next page's before. */
    private record Paged(@NotNull String path, @NotNull Supplier<RequestSpecification> reader, @NotNull String key) {
        /** What reading the list with query answers. */
        @NotNull JsonPath read(final @NotNull String query) {
            return given(reader.get()).get(path + query).then().statusCode(200).extract().jsonPath();
        }

        /** The rows the page query asks, each by its key. */
        @NotNull List<String> keys(final @NotNull String query) {
            return read(query).getList(key).stream().map(String::valueOf).toList();
        }

        /** A before that names no row of the list. */
        @NotNull String unknownBefore() {
            return key.equals("number") ? "999999" : UUID.randomUUID().toString();
        }
    }

    /** The ten lists of redix-api #235 D3, each holding MOST + 1 rows or more, by name. */
    private final @NotNull Map<String, Paged> lists = new LinkedHashMap<>();

    /** The project whose suppliers, contracts, documents and waiting entries the lists hold. */
    private @NotNull String project = "";

    /** Who decides the project's entries, told of each one sent. */
    private @NotNull Person decider = new Person("", "", "");

    /** The id of the supplier, the contract and the document named last. */
    private @NotNull String lastSupplier = "", lastContract = "", lastDocument = "";

    /** What the project held before the lists were filled: its suppliers, the decider's unread notifications, and the counts of its contracts'
     * filters and of Approvals' filters. */
    private int suppliersBefore, unreadBefore;
    private @NotNull Map<String, Integer> contractsBefore = Map.of(), waitingBefore = Map.of();

    /** The counts the project's route at count answers now, by filter. */
    private @NotNull Map<String, Integer> counts(final @NotNull String count) {
        return given(Api.asAdmin()).get("/projects/" + project + count).then().statusCode(200).extract().jsonPath().getMap("$", String.class, Integer.class);
    }

    /** How many notifications the decider has not read. */
    private int unread() {
        return given(decider.asked()).get("/notifications/unread").then().statusCode(200).extract().jsonPath().getInt("unread");
    }

    /** The counts before, each of added grown by MOST + 1. */
    private static @NotNull Map<String, Integer> grown(final @NotNull Map<String, Integer> before, final @NotNull String... added) {
        final @NotNull Map<String, Integer> after = new LinkedHashMap<>(before);
        for (final @NotNull String filter : added) {
            after.merge(filter, MOST + 1, Integer::sum);
        }
        return after;
    }

    /** Fills each of the ten lists past a page of MOST. */
    @BeforeClass
    public void fillEveryListPastAPage() {
        project = Projects.approved();
        final @NotNull String path = "/projects/" + project;
        decider = People.in(project, "approveEntries");
        suppliersBefore = given(Api.asAdmin()).get(path + "/suppliers").then().statusCode(200).extract().jsonPath().getList("$").size();
        contractsBefore = counts("/contracts/count");
        waitingBefore = counts("/entries/pending/count");
        unreadBefore = unread();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        for (int k = 0; k <= MOST; k++) {
            lastSupplier = Suppliers.add(project, "Supplier " + k);
            lastContract = Contracts.add(project, item, "Contract " + k, 0);
            lastDocument = given(Api.asAdmin()).contentType("multipart/form-data").multiPart("name", "Document " + k).multiPart("group", "")
                    .multiPart("file", "plan.pdf", new byte[]{0x25, 0x50, 0x44, 0x46}, "application/pdf").post(path + "/documents").then().statusCode(200).extract().path("id");
            Entries.waiting(project);
        }
        given(Api.asAdmin()).contentType("multipart/form-data").multiPart("name", "Permit").multiPart("group", "Permits")
                .multiPart("file", "permit.pdf", new byte[]{0x25, 0x50, 0x44, 0x46}, "application/pdf").post(path + "/documents").then().statusCode(200);
        final @NotNull String reported = Projects.approved();
        final @NotNull Registered joiner = Projects.newcomer();
        for (int k = 0; k <= MOST; k++) {
            given(Api.asAdmin()).post("/projects/" + reported + "/periodic-reports").then().statusCode(200);
            Projects.waiting();
            given(Projects.newcomer().asked()).body(Map.of("projectId", project)).post("/join-requests").then().statusCode(201);
            given(joiner.asked()).body(Map.of("projectId", Projects.started())).post("/join-requests").then().statusCode(201);
            given(People.in(project).asked()).body(Map.of("gives", List.of("transferMoney"), "takes", List.of(), "reason", "I move the money")).post(path + "/permission-requests")
                    .then().statusCode(201);
        }
        lists.put("suppliers", new Paged(path + "/suppliers", Api::asAdmin, "id"));
        lists.put("contracts", new Paged(path + "/contracts", Api::asAdmin, "id"));
        lists.put("documents", new Paged(path + "/documents", Api::asAdmin, "id"));
        lists.put("what waits", new Paged(path + "/entries/pending", Api::asAdmin, "id"));
        lists.put("periodic reports", new Paged("/projects/" + reported + "/periodic-reports", Api::asAdmin, "number"));
        lists.put("projects registered", new Paged("/projects/registered", Api::asAdmin, "id"));
        lists.put("the project's join requests", new Paged(path + "/join-requests", Api::asAdmin, "id"));
        lists.put("a person's own join requests", new Paged("/join-requests/mine", joiner::asked, "id"));
        lists.put("permission requests", new Paged(path + "/permission-requests", Api::asAdmin, "id"));
        lists.put("notifications", new Paged("/notifications", decider::asked, "id"));
    }

    /** The ids of the entries the list at query gives the admin, in its order. */
    private static @NotNull List<String> ids(final @NotNull String projectId, final @NotNull String query) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries" + query).then().statusCode(200).extract().jsonPath().getList("id");
    }

    /** That the history at path answers as a page of size lines, newest first, and its before the page after it. */
    private static void pagesBy(final @NotNull RequestSpecification as, final @NotNull String path, final int size) {
        final @NotNull List<Long> first = given(as).get(path).then().statusCode(200).extract().jsonPath().getList("id", Long.class);
        assertEquals(first.size(), size, path);
        final @NotNull List<Long> next = given(as).get(path + "?before=" + first.getLast()).then().statusCode(200).extract().jsonPath().getList("id", Long.class);
        assertFalse(next.isEmpty(), path);
        assertTrue(next.getFirst() < first.getLast(), path);
    }

    @Test(description = "The entries answer a page of the caller's number of rows when no take is sent, and before reads the next", testName = "570ae50b-ae51-4d4b-b62d-4bc2e394d8e6", priority = 1, groups = "UC-031")
    public void theEntriesAnswerAPageOfTheCallersNumberOfRowsWhenNoTakeIsSentAndBeforeReadsTheNext() {
        final @NotNull Paging paging = Paging.configured();
        final @NotNull String project = Projects.approved();
        Entries.many(project, paging.size() + 1);
        final @NotNull List<String> first = ids(project, "");
        assertEquals(first.size(), paging.size());
        assertEquals(ids(project, "?before=" + first.getLast()).size(), 1);
    }

    @Test(description = "A take above pageMost is cut to it, and a take that is no number answers the caller's number of rows", testName = "b507ee87-71ce-455a-a793-b112511cb150", priority = 2, groups = "UC-031")
    public void aTakeAbovePageMostIsCutToItAndATakeThatIsNoNumberAnswersTheCallersNumberOfRows() {
        final @NotNull Paging paging = Paging.configured();
        final @NotNull String project = Projects.approved();
        Entries.many(project, paging.most() + 1);
        final @NotNull Map<String, Integer> answered = Map.of("?take=" + (paging.most() + 1), paging.most(), "?take=1000000", paging.most(), "?take=" + paging.most(), paging.most(),
                "?take=1", 1, "?take=0", paging.size(), "?take=-5", paging.size(), "?take=abc", paging.size());
        answered.forEach((query, count) -> assertEquals(ids(project, query).size(), (int) count, query));
    }

    @Test(description = "Each history answers a page of the caller's number of rows", testName = "5de2b762-c286-436d-b289-ce300e1dfca4", priority = 3, groups = "UC-069")
    public void eachHistoryAnswersAPageOfTheCallersNumberOfRows() {
        final @NotNull Paging paging = Paging.configured();
        final @NotNull String project = Projects.approved();
        final @NotNull String path = "/projects/" + project;
        final @NotNull String bank = Accounts.bank(project);
        final @NotNull List<String> waiting = new ArrayList<>();
        final @NotNull Person person = People.in(project);
        for (int k = 0; k <= paging.size(); k++) {
            given(Api.asAdmin()).body(Map.of("name", "U" + k)).post(path + "/units").then().statusCode(200);
            waiting.add(Entries.waiting(project));
            given(person.asked()).body(Map.of("displayName", "Renamed " + k, "mobile", "")).put("/me").then().statusCode(204);
        }
        given(Api.asAdmin()).body(Map.of("entryIds", waiting)).post(path + "/entries/approve").then().statusCode(200);
        for (int k = 0; k <= paging.size(); k++) {
            given(Api.asAdmin()).post(path + "/accounts/" + bank + "/" + (k % 2 == 0 ? "disable" : "enable")).then().statusCode(200);
        }
        for (final @NotNull String history : List.of("/history", "/accounts/history", "/approvals/history")) {
            pagesBy(Api.asAdmin(), path + history, paging.size());
        }
        pagesBy(person.asked(), "/me/history", paging.size());
    }

    @Test(description = "Every list a page at a time answers the caller's number of rows first, and the next after before, with no row twice", testName = "526f2e16-c0a6-41c4-9172-50e41c1644c5", priority = 4, groups = "UC-070")
    public void everyListAPageAtATimeAnswersTheCallersNumberOfRowsFirstAndTheNextAfterBeforeWithNoRowTwice() {
        final int size = Paging.configured().size();
        lists.forEach((name, list) -> {
            final @NotNull List<String> first = list.keys("");
            assertEquals(first.size(), size, name);
            final @NotNull List<String> next = list.keys("?before=" + first.getLast());
            assertFalse(next.isEmpty(), name);
            assertTrue(Collections.disjoint(first, next), name);
        });
    }

    @Test(description = "A take above fifty is answered fifty on every paged list", testName = "62df0390-a2e5-4cfb-96c7-caa15c0ba73a", priority = 5, groups = "UC-070")
    public void aTakeAboveFiftyIsAnsweredFiftyOnEveryPagedList() {
        for (final int take : List.of(MOST + 1, 5000)) {
            lists.forEach((name, list) -> assertEquals(list.keys("?take=" + take).size(), MOST, name + ", take " + take));
        }
    }

    @Test(description = "A before the list no longer holds answers listChanged", testName = "6b16f9e4-306e-4147-95ef-0f7fae9d1316", priority = 6, groups = "UC-070")
    public void aBeforeTheListNoLongerHoldsAnswersListChanged() {
        lists.forEach((name, list) -> refusedAs(given(list.reader().get()).get(list.path() + "?before=" + list.unknownBefore()), 409, "listChanged"));
    }

    @Test(description = "Add document offers every group whole while the documents are paged", testName = "e1087d08-961b-44cd-8132-213a496da3ed", priority = 7, groups = "UC-064")
    public void addDocumentOffersEveryGroupWholeWhileTheDocumentsArePaged() {
        assertFalse(lists.get("documents").read("").getList("group", String.class).contains("Permits"));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/documents/groups").then().statusCode(200).extract().jsonPath().getList("$", String.class),
                List.of("Permits"));
    }

    @Test(description = "The counts answer each filter and the unread notifications", testName = "639af26c-c76e-445d-8dd0-fc12e0fced7b", priority = 8, groups = "UC-070")
    public void theCountsAnswerEachFilterAndTheUnreadNotifications() {
        assertEquals(counts("/contracts/count"), grown(contractsBefore, "all", "noValue"));
        assertEquals(counts("/entries/pending/count"), grown(waitingBefore, "all", "purchases"));
        assertEquals(unread(), unreadBefore + MOST + 1);
    }

    @Test(description = "The search and the filters of the paged lists keep what they kept on the phone", testName = "83010d5c-e0d0-4cbf-aff5-9f6a09096c04", priority = 9, groups = "UC-070")
    public void theSearchAndTheFiltersOfThePagedListsKeepWhatTheyKeptOnThePhone() {
        final int size = Paging.configured().size();
        final String last = "?text=" + MOST;
        assertEquals(lists.get("suppliers").keys(last), List.of(lastSupplier));
        assertEquals(lists.get("contracts").keys(last), List.of(lastContract));
        assertEquals(lists.get("documents").keys(last), List.of(lastDocument));
        assertEquals(lists.get("contracts").keys("?filter=noValue").size(), size);
        assertEquals(lists.get("contracts").keys("?filter=overrun").size(), Math.min(size, contractsBefore.get("overrun")));
        assertEquals(lists.get("what waits").keys("?filter=purchases").size(), size);
        assertEquals(lists.get("what waits").keys("?filter=contractorPayments").size(), Math.min(size, waitingBefore.get("contractorPayments")));
        final @NotNull String focused = lists.get("what waits").keys("").getLast();
        assertEquals(lists.get("what waits").keys("?entry=" + focused), List.of(focused));
    }

    @Test(description = "The sync holds the suppliers and the contracts whole", testName = "b7367386-7301-4473-8eb6-3f011688dc9e", priority = 10, groups = "UC-030")
    public void theSyncHoldsTheSuppliersAndTheContractsWhole() {
        final @NotNull JsonPath synced = given(Api.asAdmin()).queryParam("since", "").get("/projects/" + project + "/sync").then().statusCode(200).extract().jsonPath();
        assertEquals(synced.getList("lists.'/projects/" + project + "/suppliers'").size(), suppliersBefore + MOST + 1);
        assertEquals(synced.getList("lists.'/projects/" + project + "/contracts'").size(), contractsBefore.get("all") + MOST + 1);
    }

    /** The suppliers person reads when they send no take. */
    private @NotNull List<String> suppliersOf(final @NotNull Person person) {
        return new Paged(lists.get("suppliers").path(), person::asked, "id").keys("");
    }

    /** What keeping number as person's number of rows answers. */
    private static @NotNull Response keepNumberOfRows(final @NotNull Person person, final int number) {
        return given(person.asked()).body(Map.of("numberOfRows", number)).put("/me/number-of-rows");
    }

    /** The number of rows person's session says, signed in anew. */
    private static int sessionNumberOfRows(final @NotNull Person person) {
        return People.signIn(person.email()).numberOfRows();
    }

    @Test(description = "A new person's number of rows is ten, which their session says and a list answers when no take is sent", testName = "c4f67fd1-0afc-4a9b-b798-f2289220456f", priority = 11, groups = "UC-010")
    public void aNewPersonsNumberOfRowsIsTenWhichTheirSessionSaysAndAListAnswersWhenNoTakeIsSent() {
        final @NotNull Person person = People.in(project);
        assertEquals(sessionNumberOfRows(person), 10);
        assertEquals(suppliersOf(person).size(), 10);
    }

    @Test(description = "A number of rows kept is the page of that person's lists alone, from their next read", testName = "91ad7087-bde3-4c53-85db-e97f0b4fdc41", priority = 12, groups = "UC-010")
    public void aNumberOfRowsKeptIsThePageOfThatPersonsListsAloneFromTheirNextRead() {
        final @NotNull Person person = People.in(project);
        keepNumberOfRows(person, 7).then().statusCode(204);
        assertEquals(suppliersOf(person).size(), 7);
        assertEquals(sessionNumberOfRows(person), 7);
        assertEquals(lists.get("suppliers").keys("").size(), Paging.configured().size());
    }

    @Test(description = "A number of rows above fifty is kept as fifty", testName = "dc90ab8e-89ee-4ae3-ae99-61082b8170f3", priority = 13, groups = "UC-010")
    public void aNumberOfRowsAboveFiftyIsKeptAsFifty() {
        final @NotNull Person person = People.in(project);
        keepNumberOfRows(person, 80).then().statusCode(204);
        assertEquals(suppliersOf(person).size(), MOST);
        assertEquals(sessionNumberOfRows(person), MOST);
    }

    @Test(description = "A number of rows that is no whole number above zero is refused, and the number stays", testName = "a71d51d4-5e89-48d8-a6d7-10523abe3142", priority = 14, groups = "UC-010")
    public void aNumberOfRowsThatIsNoWholeNumberAboveZeroIsRefusedAndTheNumberStays() {
        final @NotNull Person person = People.in(project);
        for (final int number : List.of(0, -3)) {
            refusedAs(keepNumberOfRows(person, number), 400, "invalidNumberOfRows");
        }
        assertEquals(suppliersOf(person).size(), 10);
    }
}
