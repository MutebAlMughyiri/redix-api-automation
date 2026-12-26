// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class KeepCapitalAsTablesTest {
    private static final @NotNull String FIRST = "Partner One", SECOND = "Partner Two";

    /** A project whose رأس المال has a table of each partner, and the ids of the item and of its tables. */
    private record Capital(@NotNull String project, @NotNull String item, @NotNull String first, @NotNull String second) {
        static @NotNull Capital made() {
            final @NotNull String project = Projects.approved();
            final @NotNull String item = Structure.addCapital(project, FIRST, SECOND);
            return new Capital(project, item, Structure.tableId(project, Structure.CAPITAL, FIRST), Structure.tableId(project, Structure.CAPITAL, SECOND));
        }

        /** Money put in table, or taken out of it, approved; its id. */
        @NotNull String moved(final @NotNull String table, final boolean takeOut, final int amount) {
            final @NotNull String entry = Entries.capital(project, table, Api.asAdmin(), takeOut, amount);
            Entries.submit(project, entry);
            Entries.approve(project, entry);
            return entry;
        }

        @NotNull JsonPath report(final @NotNull RequestSpecification as) {
            return given(as).get("/projects/" + project + "/reports/items/" + item).then().statusCode(200).extract().jsonPath();
        }

        @NotNull String tables() {
            return "/projects/" + project + "/items/" + item + "/tables";
        }
    }

    private static double revenueOf(final @NotNull String projectId) {
        return summaryOf(projectId).getDouble("revenue");
    }

    private static @NotNull JsonPath summaryOf(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/summary").then().statusCode(200).extract().jsonPath();
    }

    @Test(description = "A partners table needs a name no other table of the item has", testName = "396cb81c-ce5b-475b-93b3-ca00936d2f17", priority = 1, groups = "UC-016")
    public void aPartnersTableNeedsANameNoOtherTableOfTheItemHas() {
        final @NotNull Capital capital = Capital.made();
        refusedAs(Structure.askForTable(Api.asAdmin(), capital.project(), capital.item(), FIRST), 409, "tableNameTaken");
        refusedAs(Structure.askForTable(Api.asAdmin(), capital.project(), capital.item(), "p".repeat(101)), 400, "invalidName");
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of(FIRST, SECOND));
    }

    @Test(description = "Whoever ticks tables sees every table whatever is unticked", testName = "f26ffba2-e371-401f-b3b0-d338c32a65b4", priority = 2, groups = "UC-016")
    public void whoeverTicksTablesSeesEveryTableWhateverIsUnticked() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 100);
        capital.moved(capital.second(), false, 100);
        final @NotNull Person manager = People.in(capital.project(), "tickTables", "seeReports", "seeItemReports");
        People.seeTables(capital.project(), manager.id(), false, capital.first(), capital.second()).then().statusCode(200);
        assertEquals(capital.report(manager.asked()).getList("tables.name"), List.of(FIRST, SECOND));
    }

    @Test(description = "The tables show in the order they were added and in the order they are put", testName = "d3d0fba0-7161-4352-b85b-902d46d662ca", priority = 3, groups = "UC-016")
    public void theTablesShowInTheOrderTheyWereAddedAndInTheOrderTheyArePut() {
        final @NotNull Capital capital = Capital.made();
        final @NotNull String third = Structure.addTable(capital.project(), capital.item(), "Partner Three");
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of(FIRST, SECOND, "Partner Three"));
        given(Api.asAdmin()).body(Map.of("ids", List.of(third, capital.second(), capital.first()))).post(capital.tables() + "/reorder").then().statusCode(200);
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of("Partner Three", SECOND, FIRST));
    }

    @Test(description = "A table holding money is not removed and one never used is", testName = "0f8c9877-f83e-4f97-97cb-fd3ba51b9b2b", priority = 4, groups = "UC-016")
    public void aTableHoldingMoneyIsNotRemovedAndOneNeverUsedIs() {
        final @NotNull Capital capital = Capital.made();
        Entries.submit(capital.project(), Entries.capital(capital.project(), capital.first(), Api.asAdmin(), false, 3000));
        refusedAs(given(Api.asAdmin()).delete(capital.tables() + "/" + capital.first()), 409, "tableHasEntries");
        given(Api.asAdmin()).delete(capital.tables() + "/" + capital.second()).then().statusCode(200);
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of(FIRST));
    }

    @Test(description = "Money put in adds to its table and money taken out lowers it, never the revenue", testName = "5360db02-4d96-4bd3-9903-19e917d0b975", priority = 5, groups = "UC-016")
    public void moneyPutInAddsToItsTableAndMoneyTakenOutLowersItNeverTheRevenue() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 5000);
        capital.moved(capital.first(), true, 2000);
        capital.moved(capital.second(), false, 500);
        final @NotNull JsonPath report = capital.report(Api.asAdmin());
        assertEquals(report.getList("tables.collect { it.total as double }"), List.of(3000.0, 500.0));
        assertEquals(report.getDouble("total"), 3500.0);
        final @NotNull JsonPath summary = summaryOf(capital.project());
        assertEquals(List.of(summary.getDouble("revenue"), summary.getDouble("capital"), summary.getDouble("surplus")), List.of(0.0, 3500.0, 3500.0));
        assertEquals(Accounts.balanceOf(capital.project(), Accounts.bank(capital.project())), 3500.0);
    }

    @Test(description = "The report of an item holds only the tables its reader sees", testName = "9ed30605-f72a-4a92-905c-e23092700506", priority = 6, groups = "UC-016")
    public void theReportOfAnItemHoldsOnlyTheTablesItsReaderSees() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 5000);
        capital.moved(capital.second(), false, 700);
        final @NotNull Person person = People.in(capital.project(), "seeItemReports");
        People.seeTables(capital.project(), person.id(), false, capital.first()).then().statusCode(200);
        final @NotNull JsonPath report = capital.report(person.asked());
        assertEquals(report.getList("tables.name"), List.of(SECOND));
        assertEquals(report.getDouble("total"), 700.0);
    }

    @Test(description = "Money moves in and out only by whoever records the partners' equity", testName = "aaa4e7a2-1a02-4073-a4b5-01321878e0d0", priority = 7, groups = "UC-016")
    public void moneyMovesInAndOutOnlyByWhoeverRecordsThePartnersEquity() {
        final @NotNull Capital capital = Capital.made();
        Entries.capital(capital.project(), capital.first(), Api.asAdmin(), false, 100);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(capital.project(), capital.item());
        body.remove("paymentMethodId");
        refusedAs(Entries.record(People.in(capital.project(), "recordEntries", "chargeAnyAccount").asked(), capital.project(), body), 400, "unknownTable");
        refusedAs(Entries.record(People.in(capital.project(), "recordRevenue", "chargeAnyAccount").asked(), capital.project(), body), 400, "unknownTable");
        Entries.record(People.in(capital.project(), "recordPartnersEquity", "chargeAnyAccount").asked(), capital.project(), body).then().statusCode(201);
    }

    @Test(description = "A withdrawal may be more than what was put in", testName = "a57f14eb-0640-4f75-a5b6-e4c43f9050d1", priority = 8, groups = "UC-016")
    public void aWithdrawalMayBeMoreThanWhatWasPutIn() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 1000);
        capital.moved(capital.first(), true, 1500);
        assertEquals(capital.report(Api.asAdmin()).getDouble("tables[0].total"), -500.0);
    }

    @Test(description = "Money is taken out of any revenue table", testName = "65ab4040-fad2-4c43-a660-611b8cdb167b", priority = 9, groups = "UC-016")
    public void moneyIsTakenOutOfAnyRevenueTable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.SALE);
        for (final @NotNull String movement : List.of("plus", "minus")) {
            final @NotNull Map<String, Object> body = Entries.purchaseOf(project, item);
            body.putAll(Map.of("amount", movement.equals("minus") ? 400 : 1000, "movement", movement));
            body.remove("paymentMethodId");
            final @NotNull String entry = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
            Entries.submit(project, entry);
            Entries.approve(project, entry);
        }
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + item).then().statusCode(200).extract().jsonPath().getDouble("total"), 600.0);
        assertEquals(revenueOf(project), 600.0);
        assertEquals(Accounts.balanceOf(project, Entries.purchaseOf(project, item).get("accountId")), 600.0);
    }

    @Test(description = "Only the built-in capital's report shows its tables' shares and no item is asked to", testName = "540e8f77-dc6d-46bd-86b2-424b1e577f77", priority = 10, groups = "UC-016")
    public void onlyTheBuiltInCapitalsReportShowsItsTablesSharesAndNoItemIsAskedTo() {
        final @NotNull Capital capital = Capital.made();
        assertTrue(capital.report(Api.asAdmin()).getBoolean("showsTablePercentages"));
        final @NotNull String sale = Structure.itemId(capital.project(), Structure.SALE);
        assertFalse(given(Api.asAdmin()).get("/projects/" + capital.project() + "/reports/items/" + sale).then().statusCode(200).extract().jsonPath()
                .getBoolean("showsTablePercentages"), "an item the owner adds");
        for (final @NotNull String item : List.of(capital.item(), sale)) {
            given(Api.asAdmin()).body(Map.of("isOn", true)).put("/projects/" + capital.project() + "/items/" + item + "/table-percentages").then().statusCode(404);
        }
    }

    @Test(description = "An entry is named by its table and its item and by one name when they are the same", testName = "76e97e32-c82e-4d61-91e1-28be4c06b2bc", priority = 11, groups = "UC-016")
    public void anEntryIsNamedByItsTableAndItsItemAndByOneNameWhenTheyAreTheSame() {
        final @NotNull Capital capital = Capital.made();
        final @NotNull String moved = capital.moved(capital.first(), false, 100);
        final @NotNull String sale = Structure.itemId(capital.project(), Structure.SALE);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(capital.project(), sale);
        body.remove("paymentMethodId");
        final @NotNull String sold = Entries.record(Api.asAdmin(), capital.project(), body).then().statusCode(201).extract().path("id");
        final @NotNull JsonPath listed = given(Api.asAdmin()).get("/projects/" + capital.project() + "/entries").then().statusCode(200).extract().jsonPath();
        assertEquals(listed.getString("find { it.id == '" + moved + "' }.tableName"), FIRST + " (" + Structure.CAPITAL + ")");
        assertEquals(listed.getString("find { it.id == '" + sold + "' }.tableName"), Structure.SALE);
    }

    @Test(description = "A movement counts only once approved and a rejected one never", testName = "e3e1ee01-9b36-4557-a0cb-2783d1857702", priority = 12, groups = "UC-016")
    public void aMovementCountsOnlyOnceApprovedAndARejectedOneNever() {
        final @NotNull Capital capital = Capital.made();
        final @NotNull String waiting = Entries.capital(capital.project(), capital.first(), Api.asAdmin(), false, 1000);
        Entries.submit(capital.project(), waiting);
        assertEquals(capital.report(Api.asAdmin()).getDouble("total"), 0.0);
        assertEquals(capital.report(Api.asAdmin()).getList("tables"), List.of());
        Entries.approve(capital.project(), waiting);
        assertEquals(capital.report(Api.asAdmin()).getDouble("total"), 1000.0);
        final @NotNull String rejected = Entries.capital(capital.project(), capital.first(), Api.asAdmin(), false, 500);
        Entries.submit(capital.project(), rejected);
        given(Api.asAdmin()).body(Map.of("reason", "المبلغ لا يطابق الإيصال")).post("/projects/" + capital.project() + "/entries/" + rejected + "/reject").then().statusCode(200);
        assertEquals(capital.report(Api.asAdmin()).getDouble("total"), 1000.0);
    }

    @Test(description = "A movements row names its movement type and signs its amount", testName = "dce4904d-1be0-4927-b220-ae8353e7e656", priority = 13, groups = "UC-016")
    public void aMovementsRowNamesItsMovementTypeAndSignsItsAmount() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 300);
        capital.moved(capital.first(), true, 100);
        final @NotNull JsonPath rows = capital.report(Api.asAdmin()).setRootPath("tables[0].rows");
        assertTrue(rows.getList("[0].values").contains("إضافة مبلغ"), rows.prettify());
        assertTrue(rows.getList("[1].values").contains("سحب مبلغ"), rows.prettify());
        assertEquals(List.of(rows.getDouble("[0].amount"), rows.getDouble("[1].amount")), List.of(300.0, -100.0));
    }

    @Test(description = "A movements text is its description and it takes a receipt or none", testName = "1541a415-b8c7-4cc0-ba94-0a646cc42386", priority = 14, groups = "UC-016")
    public void aMovementsTextIsItsDescriptionAndItTakesAReceiptOrNone() {
        final @NotNull Capital capital = Capital.made();
        final @NotNull String plain = capital.moved(capital.first(), false, 100);
        final @NotNull String receipt = Files.upload(Api.asAdmin(), "/projects/" + capital.project() + "/attachments", "receipt.png", Files.png(2048), "image/png").then()
                .statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> body = Map.of("id", UUID.randomUUID().toString(), "tableId", capital.first(), "itemId", capital.item(),
                "accountId", Accounts.bank(capital.project()), "date", Projects.today().toString(), "description", "سحب", "amount", 40, "movement", "minus", "attachmentId", receipt);
        final @NotNull String withReceipt = Entries.record(Api.asAdmin(), capital.project(), body).then().statusCode(201).extract().path("id");
        Entries.submit(capital.project(), withReceipt);
        Entries.approve(capital.project(), withReceipt);
        given(Api.asAdmin()).body(Map.of("description", "تحويل من البنك")).put("/projects/" + capital.project() + "/entries/" + plain + "/description").then().statusCode(200);
        final @NotNull JsonPath rows = capital.report(Api.asAdmin()).setRootPath("tables[0].rows");
        assertTrue(rows.getList("[0].values").contains("تحويل من البنك"), rows.prettify());
        assertTrue(rows.getList("[1].values").contains("سحب"), rows.prettify());
        final @NotNull String entries = "/projects/" + capital.project() + "/entries/";
        assertEquals(given(Api.asAdmin()).get(entries + plain).then().statusCode(200).extract().jsonPath().getList("attachments"), List.of());
        assertEquals(given(Api.asAdmin()).get(entries + withReceipt).then().statusCode(200).extract().jsonPath().getList("attachments.attachmentId"), List.of(receipt));
    }

    @Test(description = "The built-in capital is never disabled and keeps taking movements while its table is renamed", testName = "e21a2a20-7d79-41ea-bd12-51f8e5432bd7", priority = 15, groups = "UC-016")
    public void theBuiltInCapitalIsNeverDisabledAndKeepsTakingMovementsWhileItsTableIsRenamed() {
        final @NotNull Capital capital = Capital.made();
        refusedAs(given(Api.asAdmin()).post("/projects/" + capital.project() + "/items/" + capital.item() + "/disable"), 409, "builtInItem");
        final @NotNull Map<String, Object> body = Map.of("id", UUID.randomUUID().toString(), "tableId", capital.first(), "itemId", capital.item(), "accountId",
                Accounts.bank(capital.project()), "date", Projects.today().toString(), "description", "", "amount", 100, "movement", "plus");
        Entries.record(Api.asAdmin(), capital.project(), body).then().statusCode(201);
        Structure.renameTable(Api.asAdmin(), capital.project(), capital.item(), capital.first(), "شريك أول").then().statusCode(200);
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of("شريك أول", SECOND));
    }

    @Test(description = "What waits names each entrys table and a movement sent tells whoever approves", testName = "4261c655-3e47-4b4f-9f63-d43a3040832c", priority = 16, groups = "UC-016")
    public void whatWaitsNamesEachEntrysTableAndAMovementSentTellsWhoeverApproves() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.addCapital(project, "B", "");
        final @NotNull Person approver = People.in(project, "approveEntries");
        final @NotNull String named = Entries.capital(project, Structure.tableId(project, Structure.CAPITAL, "B"), Api.asAdmin(), false, 1000);
        final @NotNull String nameless = Entries.capital(project, Structure.tablesOf(project, item).getString("[1].id"), Api.asAdmin(), false, 1000);
        final @NotNull Map<String, Object> sale = Entries.purchaseOf(project, Structure.itemId(project, Structure.SALE));
        sale.remove("paymentMethodId");
        final @NotNull String sold = Entries.record(Api.asAdmin(), project, sale).then().statusCode(201).extract().path("id");
        for (final @NotNull String entry : List.of(named, nameless, sold)) {
            Entries.submit(project, entry);
        }
        final @NotNull Map<String, String> want = Map.of(named, "B (" + Structure.CAPITAL + ")", nameless, Structure.CAPITAL, sold, Structure.SALE);
        for (final @NotNull String path : List.of("/entries/pending", "/entries")) {
            final @NotNull JsonPath rows = given(Api.asAdmin()).get("/projects/" + project + path).then().statusCode(200).extract().jsonPath();
            want.forEach((id, name) -> assertEquals(rows.getString("find { it.id == '" + id + "' }.tableName"), name, path));
        }
        assertEquals(given(approver.asked()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.entryId == '" + named + "' }.kind"),
                List.of("entrySubmitted"));
        assertEquals(given(Api.asAdmin()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.entryId == '" + named + "' }"), List.of());
    }

    @Test(description = "Money in and out is an entry and the old routes are gone", testName = "f22552e3-345f-4a66-82e0-d93092502069", priority = 17, groups = "UC-016")
    public void moneyInAndOutIsAnEntryAndTheOldRoutesAreGone() {
        final @NotNull Capital capital = Capital.made();
        final int accounts = given(Api.asAdmin()).get("/projects/" + capital.project() + "/accounts").then().statusCode(200).extract().jsonPath().getList("$").size();
        Structure.addTable(capital.project(), capital.item(), "Partner Three");
        assertEquals(given(Api.asAdmin()).get("/projects/" + capital.project() + "/accounts").then().statusCode(200).extract().jsonPath().getList("$").size(), accounts);
        for (final @NotNull String route : List.of("/capital-movements", "/capital-movements/carry", "/revenue", "/expenses", "/contractor-payments", "/partners")) {
            given(Api.asAdmin()).body(Map.of("type", "contribution", "amount", 100)).post("/projects/" + capital.project() + route).then().statusCode(404);
        }
        for (final @NotNull String route : List.of("/partners", "/capital", "/partners/history", "/partners/" + capital.first() + "/movements")) {
            given(Api.asAdmin()).get("/projects/" + capital.project() + route).then().statusCode(404);
        }
    }

    @Test(description = "The capital's report gives each table its share of the whole capital, to ten decimals", testName = "64a366bf-3855-4b5b-a72f-c5a39b92880c", priority = 18, groups = "UC-016")
    public void theCapitalsReportGivesEachTableItsShareOfTheWholeCapitalToTenDecimals() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 2000);
        capital.moved(capital.second(), false, 1000);
        assertEquals(capital.report(Api.asAdmin()).using(new JsonPathConfig(JsonPathConfig.NumberReturnType.BIG_DECIMAL)).getList("tables.share", BigDecimal.class),
                List.of(new BigDecimal("66.6666666667"), new BigDecimal("33.3333333333")));
    }
}
