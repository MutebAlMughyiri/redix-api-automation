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
import static redix.support.Api.refusedAs;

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
        return new HashMap<>(Map.of("id", UUID.randomUUID().toString(), "itemId", item, "tableId", table, "accountId", account, "date", Projects.today().toString(), "description", "",
                "amount", amount, "movement", "plus", "columnValues", Map.of(), "submit", submit));
    }

    private static @NotNull Response record(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return Entries.record(as, projectId, body);
    }

    /** A sale of amount, sent for approval; its id. */
    private static @NotNull String sold(final @NotNull Revenue revenue, final int amount) {
        return record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), amount, true)).then().statusCode(201).extract().path("id");
    }

    private static @NotNull JsonPath summary(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/summary").then().statusCode(200).extract().jsonPath();
    }

    /** Every table Add entry offers as. */
    private static @NotNull List<String> offered(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/entry-tables").then().statusCode(200).extract().jsonPath().getList("collectMany { it.items.collectMany { it.tables.id } }");
    }

    @Test(description = "Add entry offers revenue tables only to whoever records revenue", testName = "5c589f1e-b937-4074-b9f1-017ebe2057cf", priority = 1, groups = "UC-047")
    public void addEntryOffersRevenueTablesOnlyToWhoeverRecordsRevenue() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull String purchases = (String) Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM)).get("tableId");
        assertTrue(offered(Api.asAdmin(), revenue.project()).containsAll(List.of(revenue.partner(), revenue.saleTable(), purchases)));
        final @NotNull RequestSpecification recorder = People.in(revenue.project(), "addSupplier", "recordEntries", "deleteEntries", "attachInvoices", "seeReports").asked();
        final @NotNull List<String> recorded = offered(recorder, revenue.project());
        assertTrue(recorded.contains(purchases) && !recorded.contains(revenue.partner()) && !recorded.contains(revenue.saleTable()), recorded.toString());
        refusedAs(record(recorder, revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 100, true)), 400, "unknownTable");
        assertEquals(offered(People.in(revenue.project(), "seeReports").asked(), revenue.project()), List.of());
    }

    @Test(description = "A rejected revenue entry is fixed and sent again in one edit", testName = "48433a31-65a0-4942-8362-1e61d4db877d", priority = 2, groups = "UC-047")
    public void aRejectedRevenueEntryIsFixedAndSentAgainInOneEdit() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> body = money(revenue.project(), revenue.capital(), revenue.partner(), 500, true);
        final @NotNull String id = record(Api.asAdmin(), revenue.project(), body).then().statusCode(201).extract().path("id");
        assertEquals(Entries.read(revenue.project(), id).getString("entry.status"), "pendingApproval");
        given(Api.asAdmin()).body(Map.of("reason", "أرفق إيصال التحويل")).post("/projects/" + revenue.project() + "/entries/" + id + "/reject").then().statusCode(200);
        body.put("amount", 600);
        body.put("lastChange", Entries.lastChange(revenue.project(), id));
        given(Api.asAdmin()).body(body).put("/projects/" + revenue.project() + "/entries/" + id).then().statusCode(200).body("status", equalTo("pendingApproval"))
                .body("amount", equalTo(600f));
    }

    @Test(description = "An entry read to be changed names its table whatever its kind", testName = "a22833e8-6641-47fc-a5c4-00e99e567abe", priority = 3, groups = "UC-047")
    public void anEntryReadToBeChangedNamesItsTableWhateverItsKind() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> purchase = Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM));
        final @NotNull Map<String, List<String>> kinds = Map.of(
                record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 500, true)).then().statusCode(201).extract().path("id"),
                List.of("partnersEquity", revenue.partner()),
                record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, true)).then().statusCode(201).extract().path("id"),
                List.of("revenue", revenue.saleTable()),
                record(Api.asAdmin(), revenue.project(), purchase).then().statusCode(201).extract().path("id"), List.of("purchase", (String) purchase.get("tableId")));
        kinds.forEach((id, want) -> {
            final @NotNull JsonPath read = Entries.read(revenue.project(), id);
            assertEquals(List.of(read.getString("entry.kind"), read.getString("tableId")), want);
        });
    }

    @Test(description = "A revenue entry posted twice is one entry", testName = "ce1e80f6-79ea-4bdb-8006-73d56bcd5ded", priority = 4, groups = "UC-047")
    public void aRevenueEntryPostedTwiceIsOneEntry() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> body = money(revenue.project(), revenue.capital(), revenue.partner(), 500, true);
        record(Api.asAdmin(), revenue.project(), body).then().statusCode(201);
        record(Api.asAdmin(), revenue.project(), body).then().statusCode(200).body("id", equalTo(body.get("id"))).body("status", equalTo("pendingApproval"));
        assertEquals(given(Api.asAdmin()).get("/projects/" + revenue.project() + "/entries").then().extract().jsonPath().getList("findAll { it.id == '" + body.get("id") + "' }").size(), 1);
    }

    @Test(description = "Revenue kept as a draft tells nobody", testName = "2c06687f-3a10-4284-9517-a070b8c29fa1", priority = 5, groups = "UC-047")
    public void revenueKeptAsADraftTellsNobody() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull RequestSpecification approver = People.in(revenue.project(), "approveEntries").asked();
        record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 500, false)).then().statusCode(201).body("status", equalTo("draft"));
        record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, false)).then().statusCode(201).body("status", equalTo("draft"));
        assertEquals(given(approver).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.kind != 'addedToProject' }"), List.of());
    }

    @Test(description = "A draft moved to another kind of table becomes that kind and keeps nothing of the old", testName = "21a0848f-c488-45f6-ac26-213715196867", priority = 6, groups = "UC-047")
    public void aDraftMovedToAnotherKindOfTableBecomesThatKindAndKeepsNothingOfTheOld() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> purchase = Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM));
        purchase.put("description", "بلاط");
        final @NotNull String id = record(Api.asAdmin(), revenue.project(), purchase).then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> moved = money(revenue.project(), revenue.capital(), revenue.partner(), 200, false);
        moved.put("id", id);
        moved.put("lastChange", Entries.lastChange(revenue.project(), id));
        given(Api.asAdmin()).body(moved).put("/projects/" + revenue.project() + "/entries/" + id).then().statusCode(200);
        final @NotNull JsonPath read = Entries.read(revenue.project(), id);
        assertEquals(read.getString("entry.kind"), "partnersEquity", "a table of the built-in capital takes the partners' equity (redix-api #226)");
        assertEquals(read.getString("tableId"), revenue.partner());
        assertEquals(read.getString("entry.description"), "");
        assertNull(read.getString("entry.supplierId"));
    }

    @Test(description = "Revenue is above zero and asks no payment method", testName = "0f12c3a0-c99c-4ec9-9adb-c562c7d75966", priority = 7, groups = "UC-047")
    public void revenueIsAboveZeroAndAsksNoPaymentMethod() {
        final @NotNull Revenue revenue = revenue();
        for (final @NotNull Map<String, Object> negative : List.of(money(revenue.project(), revenue.sale(), revenue.saleTable(), -70, true),
                money(revenue.project(), revenue.capital(), revenue.partner(), -70, true))) {
            negative.put("description", "خصم");
            refusedAs(record(Api.asAdmin(), revenue.project(), negative), 400, "invalidAmount");
        }
        final @NotNull Map<String, Object> purchase = Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM));
        final @NotNull Object method = purchase.get("paymentMethodId");
        purchase.put("paymentMethodId", UUID.randomUUID().toString());
        refusedAs(record(Api.asAdmin(), revenue.project(), purchase), 400, "unknownPaymentMethod");
        final @NotNull Map<String, Object> sale = money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, false);
        sale.put("paymentMethodId", method);
        refusedAs(record(Api.asAdmin(), revenue.project(), sale), 400, "unknownColumn");
        record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, true)).then().statusCode(201);
    }

    @Test(description = "Revenue waits for approval counts once approved and reaches its account", testName = "80023e5e-dd6b-4646-a966-3092ca3719bc", priority = 8, groups = "UC-047")
    public void revenueWaitsForApprovalCountsOnceApprovedAndReachesItsAccount() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull Map<String, Object> body = money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, true);
        body.put("description", "إيجار");
        final @NotNull String id = record(Api.asAdmin(), revenue.project(), body).then().statusCode(201).body("status", equalTo("pendingApproval")).extract().path("id");
        final @NotNull JsonPath waiting = summary(Api.asAdmin(), revenue.project());
        assertEquals(List.of(waiting.getDouble("revenue"), waiting.getDouble("waiting.revenueAmount")), List.of(0.0, 70.0));
        final @NotNull JsonPath row = given(Api.asAdmin()).get("/projects/" + revenue.project() + "/entries").then().statusCode(200).extract().jsonPath()
                .setRootPath("find { it.id == '" + id + "' }");
        assertEquals(List.of(row.getString("kind"), row.getString("status"), row.getString("description")), List.of("revenue", "pendingApproval", "إيجار"));
        Entries.approve(revenue.project(), id);
        final @NotNull JsonPath approved = summary(Api.asAdmin(), revenue.project());
        assertEquals(List.of(approved.getDouble("revenue"), approved.getDouble("surplus")), List.of(70.0, 70.0));
        assertEquals(given(Api.asAdmin()).get("/projects/" + revenue.project() + "/accounts").then().statusCode(200).extract().jsonPath()
                .getDouble("find { it.id == '" + body.get("accountId") + "' }.balance"), 70.0);
    }

    @Test(description = "An item of a disabled category takes no revenue", testName = "8b43bb5e-2aea-4763-9902-ba2839cf125d", priority = 9, groups = "UC-047")
    public void anItemOfADisabledCategoryTakesNoRevenue() {
        final @NotNull Revenue revenue = revenue();
        sold(revenue, 70);
        given(Api.asAdmin()).post("/projects/" + revenue.project() + "/categories/" + Structure.categoryId(revenue.project(), "فلوس البيع المودعة بالحساب") + "/disable").then()
                .statusCode(200);
        refusedAs(record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, true)), 400, "unknownTable");
    }

    @Test(description = "The summary keeps revenue categories apart and they add up to the revenue for every reader, the capital none of them", testName = "c5d3508b-098e-4fd5-bcc1-62cdfcf6c092", priority = 10, groups = "UC-047")
    public void theSummaryKeepsRevenueCategoriesApartAndTheyAddUpToTheRevenueForEveryReaderTheCapitalNoneOfThem() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull String moved = record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 500, true)).then().statusCode(201)
                .extract().path("id");
        Entries.approve(revenue.project(), moved);
        Entries.approve(revenue.project(), sold(revenue, 70));
        final @NotNull JsonPath summary = summary(People.in(revenue.project(), "seeReports").asked(), revenue.project());
        assertEquals(List.of(summary.getDouble("revenue"), summary.getDouble("capital")), List.of(70.0, 500.0));
        assertEquals(summary.getList("revenueCategories.total", Float.class).stream().mapToDouble(Float::doubleValue).sum(), 70.0);
        assertFalse(summary.getList("revenueCategories.name").contains(Structure.CAPITAL), "capital is never revenue (redix-api #226 A3)");
        final @NotNull List<String> expenses = summary.getList("categories.id");
        assertFalse(summary.getList("revenueCategories.id").stream().anyMatch(expenses::contains), summary.prettify());
    }

    @Test(description = "A waiting revenue entry is deleted", testName = "ec534746-cc3e-48d2-bc8d-99146e38dfcc", priority = 11, groups = "UC-047")
    public void aWaitingRevenueEntryIsDeleted() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull String sale = sold(revenue, 70);
        final @NotNull String movement = record(Api.asAdmin(), revenue.project(), money(revenue.project(), revenue.capital(), revenue.partner(), 500, true)).then().statusCode(201)
                .extract().path("id");
        for (final @NotNull String id : List.of(sale, movement)) {
            given(Api.asAdmin()).delete("/projects/" + revenue.project() + "/entries/" + id).then().statusCode(200);
        }
        assertEquals(given(Api.asAdmin()).get("/projects/" + revenue.project() + "/entries").then().statusCode(200).extract().jsonPath().getList("$"), List.of());
    }

    @Test(description = "Removing an approved sale takes it out of the revenue", testName = "0e8eebaa-8d08-4811-8909-ebbdd153c0d4", priority = 12, groups = "UC-047")
    public void removingAnApprovedSaleTakesItOutOfTheRevenue() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull String sale = sold(revenue, 1150);
        Entries.approve(revenue.project(), sale);
        given(People.in(revenue.project(), "removeApprovedEntries").asked()).delete("/projects/" + revenue.project() + "/entries/" + sale).then().statusCode(200);
        assertEquals(summary(Api.asAdmin(), revenue.project()).getDouble("revenue"), 0.0);
    }

    @Test(description = "The revenue list and the sales invoice are gone", testName = "50ca1c04-b5c4-4dcc-bbd8-fd1b45f3336b", priority = 13, groups = "UC-047")
    public void theRevenueListAndTheSalesInvoiceAreGone() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).get("/projects/" + project + "/revenue").then().statusCode(404);
        given(Api.asAdmin()).body(Map.of("buyerName", "أحمد")).post("/projects/" + project + "/sales-invoices").then().statusCode(404);
    }

    @Test(description = "Revenue comes into any active account even for whoever may charge none", testName = "42b0e502-9a4a-4e9e-80b9-e4e479dee9b4", priority = 14, groups = "UC-047")
    public void revenueComesIntoAnyActiveAccountEvenForWhoeverMayChargeNone() {
        final @NotNull Revenue revenue = revenue();
        final @NotNull RequestSpecification recorder = People.in(revenue.project(), "recordEntries", "recordRevenue").asked();
        record(recorder, revenue.project(), money(revenue.project(), revenue.sale(), revenue.saleTable(), 70, false)).then().statusCode(201);
        refusedAs(record(recorder, revenue.project(), Entries.purchaseOf(revenue.project(), Structure.itemId(revenue.project(), Structure.ITEM))), 400, "accountNotOffered");
    }

    @Test(description = "A sale on the built-in «المبيعات» goes only into the tables of whoever records revenue", testName = "f2cd3f41-e1de-4b9c-81c0-90edecffe192", priority = 15, groups = "UC-047")
    public void aSaleOnTheBuiltInSalesGoesOnlyIntoTheTablesOfWhoeverRecordsRevenue() {
        final @NotNull String project = Projects.approved();
        final @NotNull String sales = Structure.itemId(project, Structure.SALES);
        final @NotNull String villa = Structure.addTable(project, sales, "Villa 1");
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, sales);
        body.remove("paymentMethodId");
        body.put("submit", true);
        final @NotNull RequestSpecification recorder = People.in(project, "recordEntries", "chargeAnyAccount").asked();
        assertFalse(offered(recorder, project).contains(villa));
        refusedAs(record(recorder, project, body), 400, "unknownTable");
        final @NotNull RequestSpecification seller = People.in(project, "recordRevenue", "chargeAnyAccount").asked();
        assertTrue(offered(seller, project).contains(villa));
        record(seller, project, body).then().statusCode(201);
    }
}
