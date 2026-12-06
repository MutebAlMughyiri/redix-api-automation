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
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class RemoveAnApprovedEntryTest {
    /** Someone who reads the project and its reports and removes approved entries, and nothing else. */
    private static @NotNull Person remover(final @NotNull String projectId) {
        return People.in(projectId, "seeReports", "removeApprovedEntries");
    }

    /** A purchase of amount the admin recorded, sent and approved. */
    private static @NotNull String approved(final @NotNull String projectId, final int amount) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        body.putAll(Map.of("amount", amount, "submit", true));
        final @NotNull String id = Entries.record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
        Entries.approve(projectId, id);
        return id;
    }

    private static @NotNull Response remove(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId) {
        return given(as).delete("/projects/" + projectId + "/entries/" + entryId);
    }

    private static @NotNull Response restore(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId) {
        return given(as).post("/projects/" + projectId + "/entries/" + entryId + "/restore");
    }

    private static double expenses(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/summary").then().statusCode(200).extract().jsonPath().getDouble("expenses");
    }

    private static @NotNull List<String> listed(final @NotNull String projectId, final @NotNull String list) {
        return given(Api.asAdmin()).get("/projects/" + projectId + list).then().statusCode(200).extract().jsonPath().getList("id");
    }

    /** How many lines of the history at path hold an amount of amount. */
    private static int linesOf(final @NotNull String projectId, final @NotNull String path, final double amount) {
        return given(Api.asAdmin()).get("/projects/" + projectId + path).then().statusCode(200).extract().jsonPath().getList("findAll { it.amount == " + amount + " }").size();
    }

    @Test(description = "Whoever holds the removal removes an approved entry and the history says who", testName = "0c5f799e-40a1-41d3-b630-34d3a0697bdf", priority = 1)
    public void whoeverHoldsTheRemovalRemovesAnApprovedEntryAndTheHistorySaysWho() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person remover = remover(project);
        final @NotNull String id = approved(project, 200);
        remove(remover.asked(), project, id).then().statusCode(200);
        final @NotNull Map<String, Object> line = History.of(Api.asAdmin(), project, "?area=entries").get(0);
        assertEquals(line.get("action"), "deleted");
        assertEquals(line.get("by"), History.nameOf(project, remover.id()));
    }

    @Test(description = "Without the removal an approved entry stays whatever else one holds", testName = "070743c7-4d10-43f4-81dc-3a04ceae0456", priority = 2)
    public void withoutTheRemovalAnApprovedEntryStaysWhateverElseOneHolds() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = approved(project, 200);
        remove(People.in(project, "recordEntries", "chargeAnyAccount").asked(), project, id).then().statusCode(403);
        remove(Api.asAdmin(), project, id).then().statusCode(403);
        assertTrue(listed(project, "/entries").contains(id));
    }

    @Test(description = "The removal alone deletes nothing that is not approved", testName = "5477c0a0-2ba8-4ed0-ac00-2f12a4821cca", priority = 3)
    public void theRemovalAloneDeletesNothingThatIsNotApproved() {
        final @NotNull String project = Projects.approved();
        remove(remover(project).asked(), project, Entries.draft(project)).then().statusCode(403);
    }

    @Test(description = "A removed entry leaves every list and is changed no more", testName = "831dd7d4-da05-4ae6-936c-85cbabc3432c", priority = 4)
    public void aRemovedEntryLeavesEveryListAndIsChangedNoMore() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person remover = remover(project);
        final @NotNull String kept = approved(project, 100);
        final @NotNull String id = approved(project, 200);
        remove(remover.asked(), project, id).then().statusCode(200);
        for (final @NotNull String list : List.of("/entries", "/entries/mine")) {
            assertFalse(listed(project, list).contains(id), list);
            assertTrue(listed(project, list).contains(kept), list);
        }
        final @NotNull String entry = "/projects/" + project + "/entries/" + id;
        given(Api.asAdmin()).get(entry).then().statusCode(404);
        given(Api.asAdmin()).get(entry + "/row").then().statusCode(404);
        final @NotNull Map<String, Object> changed = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        changed.putAll(Map.of("id", id, "amount", 300));
        given(Api.asAdmin()).body(changed).put(entry).then().statusCode(404);
        given(Api.asAdmin()).body(Map.of("description", "x")).put(entry + "/description").then().statusCode(404);
        given(Api.asAdmin()).post(entry + "/submit").then().statusCode(404);
        remove(remover.asked(), project, id).then().statusCode(404);
    }

    @Test(description = "A removed entry leaves the summary its account and its item", testName = "5717d2b6-910a-4e89-ae1f-4fe89ac8c6de", priority = 5)
    public void aRemovedEntryLeavesTheSummaryItsAccountAndItsItem() {
        final @NotNull String project = Projects.approved();
        approved(project, 100);
        final @NotNull String id = approved(project, 200);
        assertEquals(expenses(project), 300.0);
        remove(remover(project).asked(), project, id).then().statusCode(200);
        assertEquals(expenses(project), 100.0);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/accounts").then().statusCode(200).extract().jsonPath().getDouble("[0].balance"), -100.0);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM)).then().statusCode(200).extract().jsonPath()
                .getDouble("total"), 100.0);
    }

    @Test(description = "A removed payment leaves what its contract paid", testName = "8b7a0c6e-984a-4ccb-8c6f-bd26e0255187", priority = 6)
    public void aRemovedPaymentLeavesWhatItsContractPaid() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull String contract = Contracts.add(project, item, "Contractor Co");
        final @NotNull String payment = Entries.payment(project, item, contract, 3000, false);
        Entries.submit(project, payment);
        Entries.approve(project, payment);
        final @NotNull String paid = "find { it.id == '" + contract + "' }.paid";
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().extract().jsonPath().getDouble(paid), 3000.0);
        remove(remover(project).asked(), project, payment).then().statusCode(200);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().extract().jsonPath().getDouble(paid), 0.0);
    }

    @Test(description = "A removed movement leaves its tables total and keeps its table", testName = "6f6cff43-56db-4be0-8eec-cc19d6dccd69", priority = 7)
    public void aRemovedMovementLeavesItsTablesTotalAndKeepsItsTable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String capital = Structure.addCapital(project, "خالد", "سعد");
        final @NotNull String table = Structure.tableId(project, Structure.CAPITAL, "خالد");
        final @NotNull String movement = Entries.capital(project, table, Api.asAdmin(), false, 300);
        Entries.submit(project, movement);
        Entries.approve(project, movement);
        final @NotNull String report = "/projects/" + project + "/reports/items/" + capital;
        assertEquals(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getDouble("total"), 300.0);
        final @NotNull String tables = "/projects/" + project + "/items/" + capital + "/tables/" + table;
        given(Api.asAdmin()).delete(tables).then().statusCode(409).body("code", equalTo("tableHasEntries"));
        remove(remover(project).asked(), project, movement).then().statusCode(200);
        assertEquals(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getDouble("total"), 0.0);
        given(Api.asAdmin()).delete(tables).then().statusCode(409).body("code", equalTo("tableHasEntries"));
    }

    @Test(description = "The histories leave the removed entrys approval", testName = "62ae095e-50f4-4514-8de8-40200f2fedbb", priority = 8)
    public void theHistoriesLeaveTheRemovedEntrysApproval() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = approved(project, 200);
        assertEquals(linesOf(project, "/approvals/history", 200), 1);
        assertTrue(linesOf(project, "/accounts/history", 200) > 0);
        remove(remover(project).asked(), project, id).then().statusCode(200);
        assertEquals(linesOf(project, "/approvals/history", 200), 0);
        assertEquals(linesOf(project, "/accounts/history", 200), 0);
    }

    @Test(description = "A report issued before keeps the removed entry and the next shows the difference", testName = "23a73259-187e-49b0-986b-d7656b02d29b", priority = 9)
    public void aReportIssuedBeforeKeepsTheRemovedEntryAndTheNextShowsTheDifference() {
        final @NotNull String project = Projects.approved();
        approved(project, 100);
        final @NotNull String id = approved(project, 40);
        final @NotNull String reports = "/projects/" + project + "/periodic-reports";
        final @NotNull JsonPath first = given(Api.asAdmin()).post(reports).then().statusCode(200).extract().jsonPath();
        assertEquals(first.getInt("number"), 1);
        assertEquals(first.getDouble("expenses"), 140.0);
        remove(remover(project).asked(), project, id).then().statusCode(200);
        final @NotNull JsonPath next = given(Api.asAdmin()).post(reports).then().statusCode(200).extract().jsonPath();
        assertEquals(next.getInt("number"), 2);
        assertEquals(next.getDouble("expenses"), 100.0);
    }

    @Test(description = "Nothing is reversed any more", testName = "be72683d-083b-4237-9bb9-f5a7d96a6989", priority = 10)
    public void nothingIsReversedAnyMore() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).post("/projects/" + project + "/entries/" + approved(project, 200) + "/reverse").then().statusCode(404);
    }

    @Test(description = "Only a removed entry comes back and only for whoever holds the removal", testName = "6958230a-fd8b-436b-9fd8-9b32113c640e", priority = 11)
    public void onlyARemovedEntryComesBackAndOnlyForWhoeverHoldsTheRemoval() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person remover = remover(project);
        final @NotNull String id = approved(project, 200);
        restore(remover.asked(), project, id).then().statusCode(404);
        remove(remover.asked(), project, id).then().statusCode(200);
        restore(Api.asAdmin(), project, id).then().statusCode(403);
    }

    @Test(description = "A removed entry comes back with every figure and the history says who", testName = "4f58b8b6-21ca-47e8-b5df-02a552f0dc1c", priority = 12)
    public void aRemovedEntryComesBackWithEveryFigureAndTheHistorySaysWho() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person remover = remover(project);
        final @NotNull String id = approved(project, 200);
        remove(remover.asked(), project, id).then().statusCode(200);
        restore(remover.asked(), project, id).then().statusCode(200);
        assertEquals(expenses(project), 200.0);
        assertTrue(listed(project, "/entries").contains(id));
        final @NotNull Map<String, Object> line = History.of(Api.asAdmin(), project, "?area=entries").get(0);
        assertEquals(line.get("action"), "restored");
        assertEquals(line.get("by"), History.nameOf(project, remover.id()));
    }
}
