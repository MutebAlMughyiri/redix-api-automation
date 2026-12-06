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
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class RecordAVatRefundOrSaleRevenueTest {
    /** A project with رأس المال, one partner's table شريك in it, and a bank account. */
    private record Revenue(@NotNull String project, @NotNull String capital, @NotNull String partner, @NotNull String sale, @NotNull String saleTable) {
    }

    private static @NotNull Revenue revenue() {
        final @NotNull String project = Projects.approved();
        final @NotNull String capital = Structure.addCapital(project, "شريك");
        final @NotNull String sale = Structure.itemId(project, Structure.SALE);
        Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        return new Revenue(project, capital, Structure.tableId(project, Structure.CAPITAL, "شريك"), sale, Structure.tablesOf(project, sale).getString("find { it.kind == 'table' }.id"));
    }

    /** Money of amount into table of item as Add entry sends it, with no payment method, sent when submit. */
    private static @NotNull Map<String, Object> money(final @NotNull String projectId, final @NotNull String item, final @NotNull String table, final int amount, final boolean submit) {
        final @NotNull String account = given(Api.asAdmin()).get("/projects/" + projectId + "/accounts").then().statusCode(200).extract().path("[0].id");
        return new HashMap<>(Map.of("id", UUID.randomUUID().toString(), "itemId", item, "tableId", table, "accountId", account, "date", LocalDate.now().toString(), "description", "",
                "amount", amount, "movement", "plus", "columnValues", Map.of(), "submit", submit));
    }

    private static @NotNull Response record(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return Entries.record(as, projectId, body);
    }

    private static @NotNull JsonPath read(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/" + entryId).then().statusCode(200).extract().jsonPath();
    }

    /** Every table Add entry offers as. */
    private static @NotNull List<String> offered(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/entry-tables").then().statusCode(200).extract().jsonPath().getList("collectMany { it.items.collectMany { it.tables.id } }");
    }

    @Test(description = "Add entry offers revenue tables only to whoever moves money", testName = "5c589f1e-b937-4074-b9f1-017ebe2057cf", priority = 1)
    public void addEntryOffersRevenueTablesOnlyToWhoeverMovesMoney() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull String purchases = (String) Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM)).get("tableId");
        assertTrue(offered(Api.asAdmin(), revenue.project()).containsAll(List.of(revenue.partner(), revenue.saleTable(), purchases)));
        final @NotNull RequestSpecification recorder = People.in(revenue.project(), "addSupplier", "recordEntries", "deleteEntries", "attachFiles", "seeReports").asked();
        final @NotNull List<String> recorded = offered(recorder, revenue.project());
        assertTrue(recorded.contains(purchases) && !recorded.contains(revenue.partner()) && !recorded.contains(revenue.saleTable()), recorded.toString());
        record(recorder, revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 100, true)).then().statusCode(400).body("code", equalTo("unknownTable"));
        assertEquals(offered(People.in(revenue.project(), "seeReports").asked(), revenue.project()), List.of());
    }

    @Test(description = "A rejected revenue entry is fixed and sent again in one edit", testName = "48433a31-65a0-4942-8362-1e61d4db877d", priority = 2)
    public void aRejectedRevenueEntryIsFixedAndSentAgainInOneEdit() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> body = money(revenue.project(), revenue.capital(), revenue.partner(), 500, true);
        final @NotNull String id = record(Api.asAdmin(), revenue.project(), body).then().statusCode(201).extract().path("id");
        assertEquals(read(revenue.project(), id).getString("entry.status"), "pendingApproval");
        given(Api.asAdmin()).body(Map.of("reason", "أرفق إيصال التحويل")).post("/projects/" + revenue.project() + "/entries/" + id + "/reject").then().statusCode(200);
        body.put("amount", 600);
        given(Api.asAdmin()).body(body).put("/projects/" + revenue.project() + "/entries/" + id).then().statusCode(200).body("status", equalTo("pendingApproval"))
                .body("amount", equalTo(600));
    }

    @Test(description = "An entry read to be changed names its table whatever its kind", testName = "a22833e8-6641-47fc-a5c4-00e99e567abe", priority = 3)
    public void anEntryReadToBeChangedNamesItsTableWhateverItsKind() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> purchase = Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM));
        final @NotNull Map<String, List<String>> kinds = Map.of(
                record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 500, true)).then().statusCode(201).extract().path("id"),
                List.of("revenue", revenue.partner()),
                record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, true)).then().statusCode(201).extract().path("id"),
                List.of("revenue", revenue.saleTable()),
                record(Api.asAdmin(), revenue.project(), purchase).then().statusCode(201).extract().path("id"), List.of("purchase", (String) purchase.get("tableId")));
        kinds.forEach((id, want) -> {
            final @NotNull JsonPath read = read(revenue.project(), id);
            assertEquals(List.of(read.getString("entry.kind"), read.getString("tableId")), want);
        });
    }

    @Test(description = "A revenue entry posted twice is one entry", testName = "ce1e80f6-79ea-4bdb-8006-73d56bcd5ded", priority = 4)
    public void aRevenueEntryPostedTwiceIsOneEntry() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> body = money(revenue.project(), revenue.capital(), revenue.partner(), 500, true);
        record(Api.asAdmin(), revenue.project(), body).then().statusCode(201);
        record(Api.asAdmin(), revenue.project(), body).then().statusCode(200).body("id", equalTo(body.get("id"))).body("status", equalTo("pendingApproval"));
        assertEquals(given(Api.asAdmin()).get("/projects/" + revenue.project() + "/entries").then().extract().jsonPath().getList("findAll { it.id == '" + body.get("id") + "' }").size(), 1);
    }

    @Test(description = "Revenue kept as a draft tells nobody", testName = "2c06687f-3a10-4284-9517-a070b8c29fa1", priority = 5)
    public void revenueKeptAsADraftTellsNobody() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull RequestSpecification approver = People.in(revenue.project(), "approveEntries").asked();
        record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 500, false)).then().statusCode(201).body("status", equalTo("draft"));
        record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, false)).then().statusCode(201).body("status", equalTo("draft"));
        assertEquals(given(approver).get("/notifications").then().statusCode(200).extract().jsonPath().getList("$"), List.of());
    }

    @Test(description = "A draft moved to another kind of table becomes that kind and keeps nothing of the old", testName = "21a0848f-c488-45f6-ac26-213715196867", priority = 6)
    public void aDraftMovedToAnotherKindOfTableBecomesThatKindAndKeepsNothingOfTheOld() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> purchase = Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM));
        purchase.put("description", "بلاط");
        final @NotNull String id = record(Api.asAdmin(), revenue.project(), purchase).then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> moved = money(revenue.project(), revenue.capital(), revenue.partner(), 200, false);
        moved.put("id", id);
        given(Api.asAdmin()).body(moved).put("/projects/" + revenue.project() + "/entries/" + id).then().statusCode(200);
        final @NotNull JsonPath read = read(revenue.project(), id);
        assertEquals(read.getString("entry.kind"), "revenue");
        assertEquals(read.getString("tableId"), revenue.partner());
        assertEquals(read.getString("entry.description"), "");
        assertNull(read.getString("entry.supplierId"));
    }

    @Test(description = "Revenue is above zero and asks no payment method", testName = "0f12c3a0-c99c-4ec9-9adb-c562c7d75966", priority = 7)
    public void revenueIsAboveZeroAndAsksNoPaymentMethod() {
        final @NotNull Revenue revenue = revenue();
        for (final @NotNull Map<String, Object> negative : List.of(money(revenue.project(), revenue.sale(), revenue.saleTable(), -70, true),
                money(revenue.project(), revenue.capital(), revenue.partner(), -70, true))) {
            negative.put("description", "خصم");
            record(Api.asAdmin(), revenue.project(), negative).then().statusCode(400).body("code", equalTo("invalidAmount"));
        }
        final @NotNull Map<String, Object> purchase = Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM));
        final @NotNull Object method = purchase.get("paymentMethodId");
        purchase.put("paymentMethodId", UUID.randomUUID().toString());
        record(Api.asAdmin(), revenue.project(), purchase).then().statusCode(400).body("code", equalTo("unknownPaymentMethod"));
        final @NotNull Map<String, Object> sale = money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, false);
        sale.put("paymentMethodId", method);
        record(Api.asAdmin(), revenue.project(), sale).then().statusCode(400).body("code", equalTo("unknownColumn"));
        record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, true)).then().statusCode(201);
    }
}
