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

    private static void refusedAs(final @NotNull Response answer, final int status, final @NotNull String code) {
        answer.then().statusCode(status).body("code", equalTo(code));
    }

    @Test(description = "A partners table needs a name no other table of the item has", testName = "396cb81c-ce5b-475b-93b3-ca00936d2f17", priority = 1)
    public void aPartnersTableNeedsANameNoOtherTableOfTheItemHas() {
        final @NotNull Capital capital = Capital.made();
        refusedAs(Structure.askForTable(Api.asAdmin(), capital.project(), capital.item(), FIRST), 409, "tableNameTaken");
        refusedAs(Structure.askForTable(Api.asAdmin(), capital.project(), capital.item(), "p".repeat(101)), 400, "invalidName");
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of(FIRST, SECOND));
    }

    @Test(description = "Whoever manages users sees every table whatever is unticked", testName = "f26ffba2-e371-401f-b3b0-d338c32a65b4", priority = 2)
    public void whoeverManagesUsersSeesEveryTableWhateverIsUnticked() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 100);
        capital.moved(capital.second(), false, 100);
        final @NotNull Person manager = People.in(capital.project(), "manageUsers", "seeReports");
        People.seeTables(capital.project(), manager.id(), false, capital.first(), capital.second()).then().statusCode(200);
        assertEquals(capital.report(manager.asked()).getList("tables.name"), List.of(FIRST, SECOND));
    }

    @Test(description = "The tables show in the order they were added and in the order they are put", testName = "d3d0fba0-7161-4352-b85b-902d46d662ca", priority = 3)
    public void theTablesShowInTheOrderTheyWereAddedAndInTheOrderTheyArePut() {
        final @NotNull Capital capital = Capital.made();
        final @NotNull String third = Structure.addTable(capital.project(), capital.item(), "Partner Three");
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of(FIRST, SECOND, "Partner Three"));
        given(Api.asAdmin()).body(Map.of("ids", List.of(third, capital.second(), capital.first()))).post(capital.tables() + "/reorder").then().statusCode(200);
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of("Partner Three", SECOND, FIRST));
    }

    @Test(description = "A table holding money is not removed and one never used is", testName = "0f8c9877-f83e-4f97-97cb-fd3ba51b9b2b", priority = 4)
    public void aTableHoldingMoneyIsNotRemovedAndOneNeverUsedIs() {
        final @NotNull Capital capital = Capital.made();
        Entries.submit(capital.project(), Entries.capital(capital.project(), capital.first(), Api.asAdmin(), false, 3000));
        refusedAs(given(Api.asAdmin()).delete(capital.tables() + "/" + capital.first()), 409, "tableHasEntries");
        given(Api.asAdmin()).delete(capital.tables() + "/" + capital.second()).then().statusCode(200);
        assertEquals(Structure.tablesOf(capital.project(), capital.item()).getList("name"), List.of(FIRST));
    }

    @Test(description = "Money put in adds to its table and a choice marked minus takes out of it", testName = "5360db02-4d96-4bd3-9903-19e917d0b975", priority = 5)
    public void moneyPutInAddsToItsTableAndAChoiceMarkedMinusTakesOutOfIt() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 5000);
        capital.moved(capital.first(), true, 2000);
        capital.moved(capital.second(), false, 500);
        final @NotNull JsonPath report = capital.report(Api.asAdmin());
        assertEquals(report.getList("tables.collect { it.total as double }"), List.of(3000.0, 500.0));
        assertEquals(report.getDouble("total"), 3500.0);
        assertEquals(given(Api.asAdmin()).get("/projects/" + capital.project() + "/summary").then().statusCode(200).extract().jsonPath().getDouble("revenue"), 3500.0);
    }

    @Test(description = "The report of an item holds only the tables its reader sees", testName = "9ed30605-f72a-4a92-905c-e23092700506", priority = 6)
    public void theReportOfAnItemHoldsOnlyTheTablesItsReaderSees() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 5000);
        capital.moved(capital.second(), false, 700);
        final @NotNull Person person = People.in(capital.project(), "seeReports");
        People.seeTables(capital.project(), person.id(), false, capital.first()).then().statusCode(200);
        final @NotNull JsonPath report = capital.report(person.asked());
        assertEquals(report.getList("tables.name"), List.of(SECOND));
        assertEquals(report.getDouble("total"), 700.0);
    }

    @Test(description = "Money moves in and out only by whoever may move money", testName = "aaa4e7a2-1a02-4073-a4b5-01321878e0d0", priority = 7)
    public void moneyMovesInAndOutOnlyByWhoeverMayMoveMoney() {
        final @NotNull Capital capital = Capital.made();
        Entries.capital(capital.project(), capital.first(), Api.asAdmin(), false, 100);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(capital.project(), capital.item());
        body.remove("paymentMethodId");
        body.put("columnValues", Structure.chosen(capital.project(), Structure.CAPITAL_SET, Structure.MOVEMENT_TYPE, "إضافة مبلغ"));
        Entries.record(People.in(capital.project(), "recordEntries", "chargeAnyAccount").asked(), capital.project(), body).then().statusCode(400).body("code", equalTo("unknownTable"));
        Entries.record(People.in(capital.project(), "moveMoney", "chargeAnyAccount").asked(), capital.project(), body).then().statusCode(201);
    }

    @Test(description = "A withdrawal may be more than what was put in", testName = "a57f14eb-0640-4f75-a5b6-e4c43f9050d1", priority = 8)
    public void aWithdrawalMayBeMoreThanWhatWasPutIn() {
        final @NotNull Capital capital = Capital.made();
        capital.moved(capital.first(), false, 1000);
        capital.moved(capital.first(), true, 1500);
        assertEquals(capital.report(Api.asAdmin()).getDouble("tables[0].total"), -500.0);
    }

    @Test(description = "A choice marked minus takes out of any revenue table", testName = "65ab4040-fad2-4c43-a660-611b8cdb167b", priority = 9)
    public void aChoiceMarkedMinusTakesOutOfAnyRevenueTable() {
        final @NotNull String project = Projects.approved();
        final @NotNull JsonPath list = new JsonPath(given(Api.asAdmin()).get("/projects/" + project + "/lists").then().statusCode(200).extract().asString());
        given(Api.asAdmin()).body(Map.of("name", Structure.MOVEMENT_TYPE, "holds", "list", "listId", list.getString("find { it.name == '" + Structure.MOVEMENT_TYPE + "' }.id"),
                "isRequired", false, "showInReports", false)).post(Structure.columnsOf(project, Structure.REVENUE_SET)).then().statusCode(200);
        final @NotNull String item = Structure.itemId(project, Structure.SALE);
        for (final @NotNull String choice : List.of("إضافة مبلغ", "سحب مبلغ")) {
            final @NotNull Map<String, Object> body = Entries.purchaseOf(project, item);
            body.putAll(Map.of("amount", choice.equals("سحب مبلغ") ? 400 : 1000, "columnValues", Structure.chosen(project, Structure.REVENUE_SET, Structure.MOVEMENT_TYPE, choice)));
            body.remove("paymentMethodId");
            final @NotNull String entry = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
            Entries.submit(project, entry);
            Entries.approve(project, entry);
        }
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + item).then().statusCode(200).extract().jsonPath().getDouble("total"), 600.0);
    }

    @Test(description = "The report of an item says its tables shares are shown once asked", testName = "540e8f77-dc6d-46bd-86b2-424b1e577f77", priority = 10)
    public void theReportOfAnItemSaysItsTablesSharesAreShownOnceAsked() {
        final @NotNull Capital capital = Capital.made();
        assertTrue(capital.report(Api.asAdmin()).getBoolean("showsTablePercentages"));
        given(Api.asAdmin()).body(Map.of("isOn", false)).put("/projects/" + capital.project() + "/items/" + capital.item() + "/table-percentages").then().statusCode(200);
        assertFalse(capital.report(Api.asAdmin()).getBoolean("showsTablePercentages"));
        assertFalse(given(Api.asAdmin()).get("/projects/" + capital.project() + "/reports/items/" + Structure.itemId(capital.project(), Structure.SALE)).then().statusCode(200)
                .extract().jsonPath().getBoolean("showsTablePercentages"), "another item never asked");
    }

    @Test(description = "An entry is named by its table and its item and by one name when they are the same", testName = "76e97e32-c82e-4d61-91e1-28be4c06b2bc", priority = 11)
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
}
