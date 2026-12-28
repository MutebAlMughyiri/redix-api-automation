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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ManageCategoriesAndItemsTest {
    private static @NotNull Response asAdmin(final @NotNull String method, final @NotNull String path, final @NotNull Object body) {
        return given(Api.asAdmin()).body(body).request(method, path);
    }

    private static @NotNull String item(final @NotNull String projectId, final @NotNull String name) {
        return "/projects/" + projectId + "/items/" + Structure.itemId(projectId, name);
    }

    private static @NotNull Response changeSide(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String type) {
        return asAdmin("PUT", "/projects/" + projectId + "/items/" + itemId + "/side", Map.of("side", type));
    }

    private static @NotNull String addItem(final @NotNull String projectId, final @NotNull String categoryId, final @NotNull String name, final @NotNull String type) {
        return Structure.addItem(Api.asAdmin(), projectId, categoryId, name, type).then().statusCode(201).extract().path("id");
    }

    private static @NotNull String addCategory(final @NotNull String projectId, final @NotNull String name) {
        return asAdmin("POST", "/projects/" + projectId + "/categories", Map.of("name", name, "side", "expenses")).then().statusCode(201).extract().path("id");
    }

    private static @NotNull JsonPath entryTables(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/entry-tables").then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull List<String> offeredItemNames(final @NotNull String projectId, final @NotNull String itemType) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/categories/offered?side=" + itemType).then().statusCode(200).extract().path("collectMany { it.items }.name");
    }

    private static @NotNull List<String> enteredItemIds(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return entryTables(as, projectId).getList("collectMany { it.items }.id");
    }

    private static @NotNull String tables(final @NotNull String projectId, final @NotNull String itemId) {
        return "/projects/" + projectId + "/items/" + itemId + "/tables";
    }

    /** A contract of 5,000 named Contractor Co as the sheet's form types it, its table ticked «عقد». */
    private static @NotNull Map<String, Object> contractTable(final @NotNull String projectId) {
        return Map.of("name", "Contractor Co", "columns", Structure.ticks(projectId, Structure.CONTRACT_COLUMNS), "isContract", true, "value", 5000);
    }

    /** The project's entry entryId, as its entries list shows it. */
    private static @NotNull JsonPath entryOf(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries").then().statusCode(200).extract().jsonPath().setRootPath("find { it.id == '" + entryId + "' }");
    }

    /** The project's contract contractId, as its contracts list shows it. */
    private static @NotNull JsonPath contractOf(final @NotNull String projectId, final @NotNull String contractId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/contracts").then().statusCode(200).extract().jsonPath().setRootPath("find { it.id == '" + contractId + "' }");
    }

    /** What moving the item's table tableId to the item to answers as, named name, ticking the columns it ticks (redix-api #200). */
    private static @NotNull Response moveTable(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull String to, final @NotNull String name) {
        return moveTable(Api.asAdmin(), projectId, itemId, tableId, to, name);
    }

    /** Moves the table tableId of itemId to the item to, keeping its columns, as as asks it. */
    private static @NotNull Response moveTable(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull String to, final @NotNull String name) {
        final @NotNull List<Object> ticked = Structure.tablesOf(projectId, itemId).getList("find { it.id == '" + tableId + "' }.columns");
        return Structure.editTable(as, projectId, itemId, tableId, Map.of("name", name, "columns", ticked, "itemId", to));
    }

    private static @NotNull Response move(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String categoryId) {
        return asAdmin("PUT", "/projects/" + projectId + "/items/" + itemId + "/category", categoryId.isEmpty() ? Map.of() : Map.of("categoryId", categoryId));
    }

    @Test(description = "An item holding a contract keeps its side", testName = "4a606dd6-be2e-403e-8487-749fe3d3b7d2", priority = 1, groups = "UC-012")
    public void anItemHoldingAContractKeepsItsSide() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = addItem(project, "", "Guarding", "expenses");
        Contracts.add(project, item, "Contractor Co");
        refusedAs(changeSide(project, item, "revenue"), 409, "itemHasContract");
        assertEquals(Structure.item(project, "Guarding").get("side"), "expenses");
    }

    @Test(description = "Ras al mal is built in on the partners side and its tables are added like any others yet it never moves", testName = "7b212b86-c05a-448e-a888-d51b2da70898", priority = 2, groups = "UC-012")
    public void rasAlMalIsBuiltInOnThePartnersSideAndItsTablesAreAddedLikeAnyOthersYetItNeverMoves() {
        final @NotNull String project = Projects.approved();
        final @NotNull String capital = Structure.addCapital(project, "Partner One");
        Structure.addTable(project, capital, "Extra");
        assertEquals(Structure.tablesOf(project, capital).getList("collect { it.name + ' ' + it.kind }"), List.of("Partner One table", "Extra table"));
        assertEquals(List.of(Structure.item(project, Structure.CAPITAL).get("side"), Structure.item(project, Structure.CAPITAL).get("builtIn")), List.of("partnersEquity", "capital"));
        refusedAs(changeSide(project, capital, "expenses"), 409, "builtInItem");
        refusedAs(move(project, capital, Structure.categoryId(project, "إيرادات أخرى")), 409, "builtInItem");
        assertEquals(Structure.item(project, Structure.CAPITAL).get("side"), "partnersEquity");
    }

    @Test(description = "A new project holds the three built-in items alone and the four fixed columns and the movement type alone", testName = "34c2ece3-c74b-4478-8c57-29ccb2ea52de", priority = 3,
            groups = "UC-012")
    public void aNewProjectHoldsTheThreeBuiltInItemsAloneAndTheFourFixedColumnsAndTheMovementTypeAlone() {
        final @NotNull String project = Projects.started();
        final @NotNull JsonPath structure = Structure.of(project);
        assertEquals(structure.getList("name"), Structure.BUILT_INS);
        assertEquals(structure.getList("collectMany { it.items }.collect { it.side + ' ' + it.builtIn + ' ' + it.isActive }"),
                List.of("revenue sales true", "partnersEquity capital true", "partnersEquity distributions true"));
        for (final @NotNull String item : structure.<String>getList("collectMany { it.items }.id")) {
            assertEquals(Structure.tablesOf(project, item).getList("$"), List.of(), "a built-in item starts with no table");
        }
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/payment-methods").then().statusCode(200).extract().jsonPath().getList("$"), List.of());
        final @NotNull JsonPath columns = Structure.columns(project);
        assertEquals(columns.getList("name"), List.of("التاريخ", "الوصف", Structure.MOVEMENT_TYPE, "الحساب", "المبلغ"));
        assertEquals(columns.getList("holds"), List.of("entryDate", "description", "movement", "account", "entryAmount"));
        assertEquals(columns.getList("showInReports"), List.of(true, true, true, true, true));
    }

    @Test(description = "The tables of ras al mal show to whoever ticks tables and to anyone else those ticked for them", testName = "3ce63de0-c0fb-4f7c-b453-be5e08e5ae70", priority = 4, groups = "UC-012")
    public void theTablesOfRasAlMalShowToWhoeverTicksTablesAndToAnyoneElseThoseTickedForThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull String capital = Structure.addCapital(project, "Partner One", "Partner Two");
        final @NotNull Person manager = People.in(project, "tickTables");
        final @NotNull Person reader = People.in(project);
        assertEquals(given(reader.asked()).get(tables(project, capital)).then().statusCode(200).extract().path("name"), List.of("Partner One", "Partner Two"));
        for (final @NotNull Person person : List.of(manager, reader)) {
            People.seeTables(project, person.id(), false, Structure.tableId(project, Structure.CAPITAL, "Partner Two")).then().statusCode(200);
        }
        assertEquals(given(manager.asked()).get(tables(project, capital)).then().statusCode(200).extract().path("name"), List.of("Partner One", "Partner Two"));
        assertEquals(given(reader.asked()).get(tables(project, capital)).then().statusCode(200).extract().path("name"), List.of("Partner One"));
    }

    @Test(description = "Revenue goes into every revenue item and ras al mal is none of them yet takes its partners entries", testName = "6c3f80a3-e421-4a2c-98ae-b1652a26ff6e", priority = 5, groups = "UC-012")
    public void revenueGoesIntoEveryRevenueItemAndRasAlMalIsNoneOfThemYetTakesItsPartnersEntries() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "Partner One");
        final @NotNull List<String> revenue = offeredItemNames(project, "revenue");
        assertTrue(revenue.containsAll(List.of("البيع", "استرجاع الضرائب", "إيرادات أخرى")) && !revenue.contains(Structure.CAPITAL), revenue.toString());
        assertEquals(offeredItemNames(project, "partnersEquity"), List.of(), "a built-in item is never offered to move a sheet into");
        assertEquals(entryTables(Api.asAdmin(), project).getList("collectMany { it.items }.find { it.name == '" + Structure.CAPITAL + "' }.tables.name"), List.of("Partner One"));
    }

    @Test(description = "Land cost can be recorded because its category holds one item with a table", testName = "c268fdce-dccb-4e3d-b317-73e0e58be5c3", priority = 6, groups = "UC-012")
    public void landCostCanBeRecordedBecauseItsCategoryHoldsOneItemWithATable() {
        final @NotNull String project = Projects.approved();
        final @NotNull JsonPath structure = Structure.of(project);
        assertEquals(structure.getList("find { it.name == 'تكلفة الأراضي' }.items.collect { it.name + ' ' + it.side }"), List.of("تكلفة الأرض expenses"));
        final @NotNull String land = structure.getString("find { it.name == 'تكلفة الأراضي' }.items[0].id");
        Entries.draftIn(project, land, Structure.firstTableId(project, land));
    }

    @Test(description = "A table no entry is in is removed", testName = "8d419d17-129c-4f0c-a7d5-5c6e927ae22b", priority = 7, groups = "UC-012")
    public void aTableNoEntryIsInIsRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String table = Structure.addTable(project, item, "Villa 1");
        given(Api.asAdmin()).delete(tables(project, item) + "/" + table).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getList("name"), List.of(Structure.OTHER_ITEM));
    }

    @Test(description = "A table added after a removal still goes last", testName = "1f9676c4-cf82-4761-a8a6-04d2afbe4b17", priority = 8, groups = "UC-012")
    public void aTableAddedAfterARemovalStillGoesLast() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String first = Structure.addTable(project, item, "Villa 1");
        Structure.addTable(project, item, "Villa 2");
        given(Api.asAdmin()).delete(tables(project, item) + "/" + first).then().statusCode(200);
        Structure.addTable(project, item, "Villa 1");
        assertEquals(Structure.tablesOf(project, item).getList("name"), List.of(Structure.OTHER_ITEM, "Villa 2", "Villa 1"));
    }

    @Test(description = "A table holding entries becomes a contract whose entries are its payments but is never removed", testName = "379252f5-42ad-4e5b-a45c-9f72c25b4f47", priority = 9, groups = "UC-012")
    public void aTableHoldingEntriesBecomesAContractWhoseEntriesAreItsPaymentsButIsNeverRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String table = Structure.addTable(project, item, "Villa 1");
        final @NotNull String entry = Entries.draftIn(project, item, table);
        Entries.submit(project, entry);
        Entries.approve(project, entry);
        refusedAs(given(Api.asAdmin()).delete(tables(project, item) + "/" + table), 409, "tableHasEntries");
        asAdmin("PUT", tables(project, item) + "/" + table, contractTable(project)).then().statusCode(200);
        assertEquals(entryOf(project, entry).getString("kind"), "contractorPayment");
        assertEquals(contractOf(project, table).getDouble("paid"), entryOf(project, entry).getDouble("amount"));
        refusedAs(given(Api.asAdmin()).delete(tables(project, item) + "/" + table), 409, "tableHasEntries");
        assertEquals(Structure.tablesOf(project, item).getList("collect { it.name + ' ' + it.kind }"), List.of(Structure.OTHER_ITEM + " table", "Contractor Co contract"));
    }

    @Test(description = "An items only table is removed too and the item then offers none", testName = "3e30255c-034f-46cb-9624-07d2c77e7fa1", priority = 10, groups = "UC-012")
    public void anItemsOnlyTableIsRemovedTooAndTheItemThenOffersNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        given(Api.asAdmin()).delete(tables(project, item) + "/" + Structure.firstTableId(project, item)).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getList("$"), List.of());
        assertFalse(enteredItemIds(Api.asAdmin(), project).contains(item));
    }

    @Test(description = "An items tables are reordered as one list contracts too", testName = "41750933-8228-4de6-a2e6-1382d4953abe", priority = 11, groups = "UC-012")
    public void anItemsTablesAreReorderedAsOneListContractsToo() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String own = Structure.firstTableId(project, item);
        final @NotNull String first = Structure.addTable(project, item, "Villa 1");
        final @NotNull String contract = Contracts.add(project, item, "Contractor Co");
        final @NotNull List<String> order = List.of(contract, own, first);
        asAdmin("POST", tables(project, item) + "/reorder", Map.of("ids", order)).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getList("id"), order);
    }

    @Test(description = "An item lists its tables and contracts with their entries and a new table goes last", testName = "afa28b04-88ab-4e14-9e51-7bb2149efc0d", priority = 12, groups = "UC-012")
    public void anItemListsItsTablesAndContractsWithTheirEntriesAndANewTableGoesLast() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        Structure.addTable(project, item, "Villa 1");
        Contracts.add(project, item, "Contractor Co");
        Structure.addTable(project, item, "Villa 2");
        final @NotNull JsonPath listed = Structure.tablesOf(project, item);
        assertEquals(listed.getList("name"), List.of(Structure.OTHER_ITEM, "Villa 1", "Contractor Co", "Villa 2"));
        assertEquals(listed.getList("kind"), List.of("table", "table", "contract", "table"));
        assertTrue(listed.getList("count").stream().allMatch(count -> ((Integer) count) == 0));
    }

    @Test(description = "An order of tables names every table exactly once", testName = "40e66a45-b514-4497-8538-f4940b25690e", priority = 13, groups = "UC-012")
    public void anOrderOfTablesNamesEveryTableExactlyOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String own = Structure.firstTableId(project, item);
        final @NotNull String first = Structure.addTable(project, item, "Villa 1");
        final @NotNull String reorder = tables(project, item) + "/reorder";
        refusedAs(asAdmin("POST", reorder, Map.of("ids", List.of(own))), 400, "invalidOrder");
        refusedAs(asAdmin("POST", reorder, Map.of("ids", List.of(own, first, first))), 400, "invalidOrder");
        refusedAs(asAdmin("POST", reorder, Map.of("ids", List.of(own, UUID.randomUUID().toString()))), 400, "invalidOrder");
        assertEquals(Structure.tablesOf(project, item).getList("id"), List.of(own, first));
    }

    @Test(description = "One projects routes never reach anothers tables", testName = "52371f77-163c-46a2-bb0c-956aaa3c7497", priority = 14, groups = "UC-012")
    public void oneProjectsRoutesNeverReachAnothersTables() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String theirs = Structure.addTable(other, Structure.itemId(other, Structure.OTHER_ITEM), "Villa 1");
        asAdmin("PUT", tables(project, item) + "/" + theirs, Map.of("name", "Taken", "columns", Structure.ticks(project, Structure.PURCHASE_COLUMNS))).then().statusCode(404);
        given(Api.asAdmin()).delete(tables(project, item) + "/" + theirs).then().statusCode(404);
        assertEquals(Structure.tablesOf(other, Structure.itemId(other, Structure.OTHER_ITEM)).getList("name"), List.of(Structure.OTHER_ITEM, "Villa 1"));
    }

    @Test(description = "Table_an item of either side takes tables and one with none takes its first", testName = "6976695a-8d17-47b3-a786-5266ecaad691", priority = 15, groups = "UC-012")
    public void tableAnItemOfEitherSideTakesTablesAndOneWithNoneTakesItsFirst() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String name : List.of(Structure.EMPTY_ITEM, Structure.SALE)) {
            Structure.addTable(project, Structure.itemId(project, name), "Villa 1");
            assertTrue(Structure.tablesOf(project, Structure.itemId(project, name)).getList("name").contains("Villa 1"), name);
        }
    }

    @Test(description = "Table_a table added is offered and takes a purchase", testName = "45534bbe-7eb9-4c2a-9680-deaa52d75c84", priority = 16, groups = "UC-012")
    public void tableATableAddedIsOfferedAndTakesAPurchase() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.addTable(project, item, "Villa 1");
        assertTrue(entryTables(Api.asAdmin(), project).getList("collectMany { it.items }.find { it.id == '" + item + "' }.tables.id").contains(table));
        Entries.draftIn(project, item, table);
    }

    @Test(description = "An item offers an expense each named table and each active contract in its sheets order", testName = "952c622a-ccbd-45da-a0f6-40aba46380a9", priority = 17, groups = "UC-012")
    public void anItemOffersAnExpenseEachNamedTableAndEachActiveContractInItsSheetsOrder() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String table = Structure.addTable(project, item, "Villa 1");
        final @NotNull String active = Contracts.add(project, item, "Contractor Co");
        final @NotNull String disabled = Contracts.add(project, item, "Gone Co");
        given(Api.asAdmin()).post("/projects/" + project + "/contracts/" + disabled + "/disable").then().statusCode(200);
        assertEquals(entryTables(Api.asAdmin(), project).getList("collectMany { it.items }.find { it.id == '" + item + "' }.tables.id"),
                List.of(Structure.firstTableId(project, item), table, active));
    }

    @Test(description = "No disabled item or category and no item without a table is offered", testName = "5825d823-7bbc-46e6-b48d-a8a5bdf71a13", priority = 18, groups = "UC-012")
    public void noDisabledItemOrCategoryAndNoItemWithoutATableIsOffered() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String category = Structure.categoryId(project, "الإشراف");
        final @NotNull List<String> categoryItems = Structure.of(project).getList("find { it.name == 'الإشراف' }.items.id");
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/disable").then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + project + "/categories/" + category + "/disable").then().statusCode(200);
        final @NotNull List<String> offered = enteredItemIds(Api.asAdmin(), project);
        assertFalse(offered.contains(item));
        assertTrue(categoryItems.stream().noneMatch(offered::contains));
        assertFalse(offered.contains(Structure.itemId(project, Structure.EMPTY_ITEM)), "an item with no table is not offered");
        final @NotNull List<String> revenue = List.of(Structure.itemId(project, Structure.SALE));
        assertTrue(enteredItemIds(People.in(project, "recordEntries").asked(), project).stream().noneMatch(revenue::contains));
        assertTrue(enteredItemIds(People.in(project, "recordEntries", "recordRevenue").asked(), project).containsAll(revenue));
    }

    @Test(description = "An items side changes while it has no entry and it is offered on its new side", testName = "bf528b3a-49f0-4818-a28b-c70d38c2aee0", priority = 19, groups = "UC-012")
    public void anItemsSideChangesWhileItHasNoEntryAndItIsOfferedOnItsNewSide() {
        final @NotNull String project = Projects.approved();
        changeSide(project, addItem(project, "", "Guarding", "expenses"), "revenue").then().statusCode(200);
        assertTrue(offeredItemNames(project, "revenue").contains("Guarding"));
        assertFalse(offeredItemNames(project, "expenses").contains("Guarding"));
    }

    @Test(description = "A changed side is in the history old and new", testName = "20a3d49e-d6ab-43b8-a927-527e9c947728", priority = 20, groups = "UC-012")
    public void aChangedSideIsInTheHistoryOldAndNew() {
        final @NotNull String project = Projects.approved();
        final @NotNull String name = "Item " + UUID.randomUUID().toString().substring(0, 6);
        changeSide(project, addItem(project, "", name, "expenses"), "revenue").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=structure").get(0), "changed item " + name);
    }

    @Test(description = "An item with an entry keeps its side", testName = "c942df83-48d7-4e0f-860c-baf0f5f7e9e9", priority = 21, groups = "UC-012")
    public void anItemWithAnEntryKeepsItsSide() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = addItem(project, "", "Guarding", "expenses");
        Entries.draftIn(project, item, Structure.firstTableId(project, item));
        refusedAs(changeSide(project, item, "revenue"), 409, "itemHasEntries");
        assertEquals(Structure.item(project, "Guarding").get("side"), "expenses");
        final @NotNull String rent = addItem(project, "", "Rent", "revenue");
        final @NotNull Map<String, Object> revenue = Entries.purchaseOf(project, rent);
        revenue.remove("paymentMethodId");
        Entries.record(Api.asAdmin(), project, revenue).then().statusCode(201);
        refusedAs(changeSide(project, rent, "expenses"), 409, "itemHasEntries");
        refusedAs(given(Api.asAdmin()).delete(tables(project, rent) + "/" + Structure.firstTableId(project, rent)), 409, "tableHasEntries");
        assertEquals(Structure.item(project, "Rent").get("side"), "revenue");
    }

    @Test(description = "Only finance changes a side and never another projects", testName = "ceb94af0-59d0-4bdf-9b36-2a0828e38895", priority = 22, groups = "UC-012")
    public void onlyFinanceChangesASideAndNeverAnotherProjects() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = addItem(project, "", "Guarding", "expenses");
        given(People.in(project, "recordEntries").asked()).body(Map.of("side", "revenue")).put("/projects/" + project + "/items/" + item + "/side").then().statusCode(403);
        changeSide(Projects.approved(), item, "revenue").then().statusCode(404);
        changeSide(project, item, "sideways").then().statusCode(400);
        assertEquals(Structure.item(project, "Guarding").get("side"), "expenses");
    }

    @Test(description = "A table takes another name and other columns at any time", testName = "cd0184d9-7bda-43fe-8756-5bd44bc7f0b8", priority = 23, groups = "UC-012")
    public void aTableTakesAnotherNameAndOtherColumnsAtAnyTime() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.firstTableId(project, item);
        final @NotNull String entry = Entries.draftIn(project, item, table);
        Entries.submit(project, entry);
        Entries.approve(project, entry);
        asAdmin("PUT", tables(project, item) + "/" + table, Map.of("name", "Steel", "columns", Structure.ticks(project, Structure.REVENUE_COLUMNS))).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getString("[0].name"), "Steel");
        assertEquals(Structure.tablesOf(project, item).getList("[0].columns.columnId"), Structure.tickedIds(project, Structure.REVENUE_COLUMNS));
        assertEquals(Structure.tablesOf(project, item).getInt("[0].count"), 1);
        final @NotNull List<Map<String, Object>> lacking = List.of(Map.of("columnId", UUID.randomUUID().toString(), "isRequired", false));
        refusedAs(asAdmin("PUT", tables(project, item) + "/" + table, Map.of("name", "Iron", "columns", lacking)), 400, "unknownColumn");
        assertEquals(Structure.tablesOf(project, item).getString("[0].name"), "Steel");
    }

    @Test(description = "An item is added on its side and revenue entry offers every revenue item and no expense one", testName = "36f4c864-2dde-44b6-83d1-41155d6149f9", priority = 24, groups = "UC-012")
    public void anItemIsAddedOnItsSideAndRevenueEntryOffersEveryRevenueItemAndNoExpenseOne() {
        final @NotNull String project = Projects.approved();
        addItem(project, Structure.categoryId(project, "إيرادات أخرى"), "Rent", "revenue");
        final @NotNull List<String> revenue = offeredItemNames(project, "revenue");
        assertTrue(revenue.contains("Rent"));
        final @NotNull List<String> expenses = Structure.of(project).getList("collectMany { it.items }.findAll { it.type == 'expenses' }.name");
        assertTrue(revenue.stream().noneMatch(expenses::contains), "revenue offers an expense item: " + revenue);
    }

    @Test(description = "An item is added with its tables each with its name and its columns", testName = "7f766d99-eb66-44f0-9100-0b390a64e2a4", priority = 25, groups = "UC-012")
    public void anItemIsAddedWithItsTablesEachWithItsNameAndItsColumns() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<Map<String, Object>> purchases = Structure.ticks(project, Structure.PURCHASE_COLUMNS);
        final @NotNull List<Map<String, Object>> payments = Structure.ticks(project, Structure.CONTRACT_COLUMNS);
        final @NotNull String item = Structure.addItem(Api.asAdmin(), project, "", "Plumbing", "expenses", List.of(Map.of("name", "Materials", "columns", purchases),
                Map.of("name", "Wages", "columns", payments), contractTable(project))).then().statusCode(201).extract().path("id");
        final @NotNull JsonPath listed = Structure.tablesOf(project, item);
        assertEquals(listed.getList("collect { it.name + ' ' + it.kind }"), List.of("Materials table", "Wages table", "Contractor Co contract"));
        assertEquals(listed.getList("columns.columnId"), List.of(Structure.tickedIds(project, Structure.PURCHASE_COLUMNS), Structure.tickedIds(project, Structure.CONTRACT_COLUMNS),
                Structure.tickedIds(project, Structure.CONTRACT_COLUMNS)));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().extract().jsonPath().getFloat("find { it.itemId == '" + item + "' }.value"), 5000f);
    }

    @Test(description = "An item is added on its side at the end of its category", testName = "07022213-5818-49b4-bd3f-add2f759ec88", priority = 26, groups = "UC-012")
    public void anItemIsAddedOnItsSideAtTheEndOfItsCategory() {
        final @NotNull String project = Projects.approved();
        Structure.addItem(Api.asAdmin(), project, Structure.categoryId(project, "الإشراف"), "  Safety  ", "expenses").then().statusCode(201).body("name", equalTo("Safety"))
                .body("side", equalTo("expenses")).body("tables.name", equalTo(List.of("Safety"))).body("tables[0].columns.columnId", equalTo(Structure.tickedIds(project, Structure.PURCHASE_COLUMNS)));
        assertEquals(Structure.of(project).getList("find { it.name == 'الإشراف' }.items.name").getLast(), "Safety");
    }

    @Test(description = "A waiting or rejected project has no structure to read", testName = "ca7e32cc-2e58-416a-a7c9-c6520a3917b3", priority = 27, groups = "UC-012")
    public void aWaitingOrRejectedProjectHasNoStructureToRead() {
        final @NotNull String waiting = Projects.pending();
        final @NotNull String rejected = Projects.pending();
        asAdmin("POST", "/projects/" + rejected + "/reject", Map.of("reason", "No land deed")).then().statusCode(200);
        given(Api.asAdmin()).get("/projects/" + waiting + "/categories").then().statusCode(403);
        given(Api.asAdmin()).get("/projects/" + rejected + "/categories").then().statusCode(403);
        Projects.approve(waiting);
        assertEquals(Structure.of(waiting).getList("name"), Structure.BUILT_INS);
    }

    @Test(description = "A change in one project leaves other projects alone", testName = "08e83dbd-eca2-4aa0-8b4a-a8aed569af8d", priority = 28, groups = "UC-012")
    public void aChangeInOneProjectLeavesOtherProjectsAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        asAdmin("PUT", "/projects/" + project + "/categories/" + Structure.categoryId(project, "الإشراف"), Map.of("name", "Oversight")).then().statusCode(200);
        addCategory(project, "Custom works");
        assertEquals(Structure.of(other).getList("name"), Structure.LINES);
    }

    @Test(description = "A route of one project never reaches anothers rows", testName = "cddc0cde-8d23-4b95-8c46-b42358521910", priority = 29, groups = "UC-012")
    public void aRouteOfOneProjectNeverReachesAnothersRows() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirCategory = Structure.categoryId(other, "الإشراف");
        final @NotNull String theirItem = Structure.itemId(other, Structure.ITEM);
        asAdmin("PUT", "/projects/" + project + "/categories/" + theirCategory, Map.of("name", "Taken")).then().statusCode(404);
        given(Api.asAdmin()).post("/projects/" + project + "/categories/" + theirCategory + "/disable").then().statusCode(404);
        asAdmin("PUT", "/projects/" + project + "/items/" + theirItem, Map.of("name", "Taken")).then().statusCode(404);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + theirItem + "/disable").then().statusCode(404);
        assertEquals(Structure.of(other).getList("name"), Structure.LINES);
    }

    @Test(description = "The order of categories is the order the report reads", testName = "8a0368a9-77e6-4575-aa6b-1361ea2824ab", priority = 30, groups = "UC-012")
    public void theOrderOfCategoriesIsTheOrderTheReportReads() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = new ArrayList<>(Structure.of(project).getList("findAll { it.side == 'expenses' }.id"));
        Collections.reverse(ids);
        asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(Structure.of(project).getList("findAll { it.side == 'expenses' }.id"), ids);
    }

    @Test(description = "The order of items is the order the report reads", testName = "f3609143-e0b3-4fbb-8cc5-7968eb66ed52", priority = 31, groups = "UC-012")
    public void theOrderOfItemsIsTheOrderTheReportReads() {
        final @NotNull String project = Projects.approved();
        final @NotNull String category = Structure.categoryId(project, "العظم");
        final @NotNull List<String> ids = new ArrayList<>(Structure.of(project).getList("find { it.name == 'العظم' }.items.id"));
        Collections.reverse(ids);
        asAdmin("POST", "/projects/" + project + "/categories/" + category + "/items/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(Structure.of(project).getList("find { it.name == 'العظم' }.items.id"), ids);
    }

    @Test(description = "An order must name every row exactly once", testName = "1268e6dc-f30a-48c8-a4cc-814d4f168f12", priority = 32, groups = "UC-012")
    public void anOrderMustNameEveryRowExactlyOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = Structure.of(project).getList("findAll { it.side == 'expenses' }.id");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", ids.subList(1, ids.size()))), 400, "invalidOrder");
        final @NotNull List<String> twice = new ArrayList<>(ids);
        twice.add(ids.getFirst());
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", twice)), 400, "invalidOrder");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", Structure.of(project).getList("id"))), 400, "invalidOrder");
        final @NotNull String category = Structure.categoryId(project, "الإشراف");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/" + category + "/items/reorder", Map.of("ids", List.of(UUID.randomUUID().toString()))), 400, "invalidOrder");
        assertEquals(Structure.of(project).getList("name"), Structure.LINES);
    }

    @Test(description = "A disabled item disappears from entry and stays listed", testName = "39cb2598-ad12-41f0-b475-727b0af2739c", priority = 33, groups = "UC-012")
    public void aDisabledItemDisappearsFromEntryAndStaysListed() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/disable").then().statusCode(200);
        assertFalse(enteredItemIds(Api.asAdmin(), project).contains(item));
        assertEquals(Structure.item(project, Structure.ITEM).get("isActive"), false);
    }

    @Test(description = "An item holding no table is deleted and History keeps what it was", testName = "796448d9-5db2-4389-9db2-a15c8f4b0e51", priority = 34, groups = "UC-012")
    public void anItemHoldingNoTableIsDeletedAndHistoryKeepsWhatItWas() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).delete(item(project, Structure.EMPTY_ITEM)).then().statusCode(200);
        assertFalse(Structure.of(project).getList("collectMany { it.items }.name").contains(Structure.EMPTY_ITEM));
        assertEquals(History.said(Api.asAdmin(), project, "?area=structure").getFirst(), "deleted item " + Structure.EMPTY_ITEM);
    }

    @Test(description = "A disabled category takes its items out of entry and stays listed", testName = "fb5abc46-2bd1-4441-a3c4-95c6c7ba3446", priority = 35, groups = "UC-012")
    public void aDisabledCategoryTakesItsItemsOutOfEntryAndStaysListed() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> items = Structure.of(project).getList("find { it.name == 'العظم' }.items.id");
        given(Api.asAdmin()).post("/projects/" + project + "/categories/" + Structure.categoryId(project, "العظم") + "/disable").then().statusCode(200);
        assertTrue(items.stream().noneMatch(enteredItemIds(Api.asAdmin(), project)::contains));
        assertEquals(Structure.of(project).getString("find { it.name == 'العظم' }.isActive"), "false");
    }

    @Test(description = "A disabled item comes back when enabled", testName = "32850aba-f7ec-41d5-8c39-4f23dc17ae82", priority = 36, groups = "UC-012")
    public void aDisabledItemComesBackWhenEnabled() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/disable").then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/enable").then().statusCode(200);
        assertTrue(enteredItemIds(Api.asAdmin(), project).contains(item));
        assertEquals(Structure.item(project, Structure.ITEM).get("isActive"), true);
    }

    @Test(description = "An expense item is not offered for revenue", testName = "062c8c7d-f94f-4658-9af1-8c48bba6627c", priority = 37, groups = "UC-012")
    public void anExpenseItemIsNotOfferedForRevenue() {
        final @NotNull String project = Projects.approved();
        assertFalse(offeredItemNames(project, "revenue").contains(Structure.ITEM));
        assertTrue(offeredItemNames(project, "expenses").contains(Structure.ITEM));
    }

    @Test(description = "A revenue item is not offered for expenses", testName = "ab91d5fc-b11d-449c-abce-85f50f3eda0b", priority = 38, groups = "UC-012")
    public void aRevenueItemIsNotOfferedForExpenses() {
        final @NotNull String project = Projects.approved();
        assertFalse(offeredItemNames(project, "expenses").contains(Structure.SALE));
        assertTrue(offeredItemNames(project, "revenue").contains(Structure.SALE));
        given(Api.asAdmin()).get("/projects/" + project + "/categories/offered?side=sideways").then().statusCode(400);
    }

    @Test(description = "A new item is offered to field at once", testName = "de7dc3b8-cd9b-4506-b7e2-1879315346f6", priority = 39, groups = "UC-012")
    public void aNewItemIsOfferedToFieldAtOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries");
        final @NotNull String item = addItem(project, Structure.categoryId(project, "الإشراف"), "Safety", "expenses");
        assertTrue(enteredItemIds(field.asked(), project).contains(item));
    }

    @Test(description = "A category or an item needs a name of at most100 characters and a table may have none", testName = "ee865f9e-e950-40b5-ac2c-f2833899070d", priority = 40, groups = "UC-012")
    public void aCategoryOrAnItemNeedsANameOfAtMost100CharactersAndATableMayHaveNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String category = Structure.categoryId(project, "الإشراف");
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "  " + "c".repeat(100) + "  ", "side", "expenses")).then().statusCode(201).body("name", equalTo("c".repeat(100)));
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "c".repeat(101), "side", "expenses")), 400, "invalidName");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "   ", "side", "expenses")), 400, "invalidName");
        refusedAs(Structure.addItem(Api.asAdmin(), project, category, "i".repeat(101), "expenses"), 400, "invalidName");
        refusedAs(Structure.askForTable(Api.asAdmin(), project, item, "s".repeat(101)), 400, "invalidName");
        refusedAs(asAdmin("PUT", "/projects/" + project + "/items/" + item, Map.of("name", "")), 400, "invalidName");
        Structure.addTable(project, item, "s".repeat(100));
        Structure.addTable(project, item, "");
    }

    @Test(description = "Two tables of one item never have one name nor two of them none", testName = "685d6eaf-1830-4583-90da-152991819b06", priority = 41, groups = "UC-012")
    public void twoTablesOfOneItemNeverHaveOneNameNorTwoOfThemNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String table = Structure.addTable(project, item, "Villa 1");
        refusedAs(Structure.askForTable(Api.asAdmin(), project, item, " Villa 1 "), 409, "tableNameTaken");
        refusedAs(Structure.askForTable(Api.asAdmin(), project, item, ""), 409, "tableNameTaken");
        refusedAs(asAdmin("PUT", tables(project, item) + "/" + table, Map.of("name", "", "columns", Structure.ticks(project, Structure.PURCHASE_COLUMNS))), 409, "tableNameTaken");
        Structure.addTable(project, Structure.itemId(project, Structure.ITEM), "Villa 1");
    }

    @Test(description = "Everyone with access reads the structure and only finance changes it", testName = "4c1ca8b1-c36b-4852-a5bb-0c9778d0bf13", priority = 42, groups = "UC-012")
    public void everyoneWithAccessReadsTheStructureAndOnlyFinanceChangesIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person reader = People.in(project);
        given(reader.asked()).get("/projects/" + project + "/categories").then().statusCode(200).body("name", equalTo(Structure.LINES));
        given(reader.asked()).body(Map.of("name", "Custom works", "side", "expenses")).post("/projects/" + project + "/categories").then().statusCode(403);
        given(People.in(project, "addCategories").asked()).body(Map.of("name", "Custom works", "side", "expenses")).post("/projects/" + project + "/categories").then().statusCode(201);
        given(People.in(Projects.approved()).asked()).get("/projects/" + project + "/categories").then().statusCode(403);
    }

    @Test(description = "A finished project refuses every change and stays readable", testName = "257818a8-e014-4f01-b909-896671373ccb", priority = 43, groups = "UC-012")
    public void aFinishedProjectRefusesEveryChangeAndStaysReadable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        Projects.close(project);
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "Custom works", "side", "expenses")), 409, "projectFinished");
        refusedAs(asAdmin("PUT", "/projects/" + project + "/items/" + item, Map.of("name", "Renamed")), 409, "projectFinished");
        refusedAs(Structure.askForTable(Api.asAdmin(), project, item, "Villa 1"), 409, "projectFinished");
        refusedAs(changeSide(project, item, "revenue"), 409, "projectFinished");
        assertEquals(Structure.of(project).getList("name"), Structure.LINES);
    }

    @Test(description = "The expenses are listed first then the revenue then the partners equity each in its order", testName = "171c5689-4a33-41f3-b452-214d9e7106d2", priority = 44, groups = "UC-012")
    public void theExpensesAreListedFirstThenTheRevenueThenThePartnersEquityEachInItsOrder() {
        final @NotNull JsonPath structure = Structure.of(Projects.approved());
        assertEquals(structure.getList("name"), Structure.LINES);
        assertEquals(structure.getList("side"), List.of("expenses", "expenses", "expenses", "expenses", "expenses", "revenue", "revenue", "revenue", "revenue", "partnersEquity",
                "partnersEquity"));
        assertEquals(structure.getList("collect { it.items.size() }"), List.of(1, 6, 9, 14, 2, 1, 1, 1, 1, 1, 1));
    }

    @Test(description = "An item added standing alone is a line of its side by itself", testName = "1387f9dc-25e7-40cc-b80c-cf7bf454d4af", priority = 45, groups = "UC-012")
    public void anItemAddedStandingAloneIsALineOfItsSideByItself() {
        final @NotNull String project = Projects.approved();
        Structure.addItem(Api.asAdmin(), project, "", "Guarding", "expenses").then().statusCode(201);
        Structure.addItem(Api.asAdmin(), project, "", "Rent", "revenue").then().statusCode(201);
        final @NotNull JsonPath lines = Structure.of(project);
        assertEquals(lines.getList("findAll { it.standsAlone }.collect { it.name + ' ' + it.side }"),
                List.of("Guarding expenses", Structure.SALES + " revenue", "Rent revenue", Structure.CAPITAL + " partnersEquity", Structure.DISTRIBUTIONS + " partnersEquity"));
        final @NotNull JsonPath summary = given(Api.asAdmin()).get("/projects/" + project + "/summary").then().statusCode(200).extract().jsonPath();
        assertTrue(summary.prettify().contains("Guarding") && summary.prettify().contains("Rent"), summary.prettify());
    }

    @Test(description = "An item goes to a category of its side alone", testName = "8cecba76-4acc-48cd-9437-c27e6c22b195", priority = 46, groups = "UC-012")
    public void anItemGoesToACategoryOfItsSideAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String expenses = Structure.categoryId(project, "الإشراف");
        final @NotNull String revenue = Structure.categoryId(project, "إيرادات أخرى");
        refusedAs(Structure.addItem(Api.asAdmin(), project, revenue, "Guarding", "expenses"), 409, "itemOfOtherSide");
        refusedAs(Structure.addItem(Api.asAdmin(), project, expenses, "Rent", "revenue"), 409, "itemOfOtherSide");
        refusedAs(move(project, Structure.itemId(project, Structure.ITEM), revenue), 409, "itemOfOtherSide");
        refusedAs(changeSide(project, Structure.itemId(project, "الخرسانة"), "revenue"), 409, "itemOfOtherSide");
    }

    @Test(description = "An item moves into and out of a category of its side at any time", testName = "da3becfd-7e19-43a2-b03b-b5ea16b26a5c", priority = 47, groups = "UC-012")
    public void anItemMovesIntoAndOutOfACategoryOfItsSideAtAnyTime() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        Entries.draftIn(project, item, Structure.firstTableId(project, item));
        move(project, item, Structure.categoryId(project, "الإشراف")).then().statusCode(200);
        assertEquals(Structure.of(project).getList("find { it.name == 'الإشراف' }.items.name").getLast(), Structure.ITEM);
        move(project, item, "").then().statusCode(200);
        assertTrue(Structure.of(project).getBoolean("find { it.name == '" + Structure.ITEM + "' }.standsAlone"));
        move(project, item, UUID.randomUUID().toString()).then().statusCode(404);
    }

    @Test(description = "A main category is added to a side renamed and deleted while it holds no item", testName = "e3126420-d5c8-4207-a5f8-7b714f8ab6b2", priority = 48, groups = "UC-012")
    public void aMainCategoryIsAddedToASideRenamedAndDeletedWhileItHoldsNoItem() {
        final @NotNull String project = Projects.approved();
        final @NotNull String path = "/projects/" + project + "/categories";
        final @NotNull String category = asAdmin("POST", path, Map.of("name", "Land", "side", "revenue")).then().statusCode(201).body("side", equalTo("revenue"))
                .body("standsAlone", equalTo(false)).extract().path("id");
        assertEquals(Structure.of(project).getList("findAll { it.side == 'revenue' }.name").getLast(), "Land", "at the end of its side");
        asAdmin("PUT", path + "/" + category, Map.of("name", "Lands")).then().statusCode(200);
        final @NotNull String item = addItem(project, category, "Rent", "revenue");
        refusedAs(given(Api.asAdmin()).delete(path + "/" + category), 409, "categoryHasItems");
        move(project, item, "").then().statusCode(200);
        given(Api.asAdmin()).delete(path + "/" + category).then().statusCode(200);
        assertFalse(Structure.of(project).getList("name").contains("Lands"));
    }

    @Test(description = "A contracts tick needs the contract permissions beside the table ones", testName = "f9d54d8e-79fc-49a8-b56a-6387edc7b89e", priority = 49, groups = "UC-012")
    public void aContractsTickNeedsTheContractPermissionsBesideTheTableOnes() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person structure = People.in(project, "addItems", "addTables", "editTables", "deleteTables");
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String table = Structure.addTable(project, item, "Villa 1");
        final @NotNull Map<String, Object> contract = contractTable(project);
        Structure.addItem(structure.asked(), project, "", "Plumbing", "expenses", List.of(contract)).then().statusCode(403);
        given(structure.asked()).body(contract).post(tables(project, item)).then().statusCode(403);
        given(structure.asked()).body(contract).put(tables(project, item) + "/" + table).then().statusCode(403);
        given(People.in(project, "editTables", "addContracts").asked()).body(contract).put(tables(project, item) + "/" + table).then().statusCode(200);
        given(structure.asked()).delete(tables(project, item) + "/" + table).then().statusCode(403);
        assertEquals(Structure.tablesOf(project, item).getList("collect { it.name + ' ' + it.kind }"), List.of(Structure.OTHER_ITEM + " table", "Contractor Co contract"));
    }

    @Test(description = "A contract holding no payment is unticked back to a table", testName = "98a5afec-ade9-4042-b1b4-979135289890", priority = 50, groups = "UC-012")
    public void aContractHoldingNoPaymentIsUntickedBackToATable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String contract = Contracts.add(project, item, "Contractor Co");
        asAdmin("PUT", tables(project, item) + "/" + contract, Map.of("name", "Villa 1", "columns", Structure.ticks(project, Structure.PURCHASE_COLUMNS))).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getList("collect { it.name + ' ' + it.kind }"), List.of(Structure.OTHER_ITEM + " table", "Villa 1 table"));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().extract().jsonPath().getList("$"), List.of());
    }

    @Test(description = "A revenue item takes no contract", testName = "0da4b838-12fc-4b49-b058-83b6f6dea42f", priority = 51, groups = "UC-012")
    public void aRevenueItemTakesNoContract() {
        final @NotNull String project = Projects.approved();
        refusedAs(asAdmin("POST", tables(project, Structure.itemId(project, Structure.SALE)), contractTable(project)), 400, "itemNotOffered");
        refusedAs(Structure.addItem(Api.asAdmin(), project, "", "Rent", "revenue", List.of(contractTable(project))), 400, "itemNotOffered");
    }

    @Test(description = "A table ticking a column the project lacks is refused and adds nothing", testName = "1976f34e-e21c-4119-8322-a423a9fbb220", priority = 53, groups = "UC-012")
    public void aTableTickingAColumnTheProjectLacksIsRefusedAndAddsNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> table = Map.of("name", "Extra", "columns", List.of(Map.of("columnId", "00000000-0000-0000-0000-000000000000", "isRequired", false)));
        final @NotNull Object before = Structure.of(project).getList("items.flatten().name");
        refusedAs(Structure.addItem(Api.asAdmin(), project, "", "Extra", "expenses", List.of(table)), 400, "unknownColumn");
        assertEquals(Structure.of(project).getList("items.flatten().name"), before);
        final @NotNull String item = Structure.addCapital(project, "Partner One");
        refusedAs(given(Api.asAdmin()).body(table).post("/projects/" + project + "/items/" + item + "/tables"), 400, "unknownColumn");
        assertEquals(Structure.tablesOf(project, item).getList("name"), List.of("Partner One"));
    }

    @Test(description = "A contract holding a payment is unticked its payments becoming purchases but is never removed", testName = "97e14620-a54c-4703-95e4-42678cb6b3a2", priority = 54, groups = "UC-012")
    public void aContractHoldingAPaymentIsUntickedItsPaymentsBecomingPurchasesButNeverRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String contract = Contracts.add(project, item, "Contractor Co");
        final @NotNull String payment = Entries.payment(project, item, contract, 300, false);
        asAdmin("PUT", tables(project, item) + "/" + contract, Map.of("name", "Villa 1", "columns", Structure.ticks(project, Structure.PURCHASE_COLUMNS))).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getString("find { it.id == '" + contract + "' }.kind"), "table");
        assertEquals(entryOf(project, payment).getString("kind"), "purchase");
        refusedAs(given(Api.asAdmin()).delete(tables(project, item) + "/" + contract), 409, "tableHasEntries");
    }

    @Test(description = "Each table counts its approved entries alone", testName = "85cbdb60-40fd-4e9e-b74e-d737834b316f", priority = 55, groups = "UC-012")
    public void eachTableCountsItsApprovedEntriesAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.firstTableId(project, item);
        for (int approved = 0; approved < 2; approved++) {
            final @NotNull String entry = Entries.draftIn(project, item, table);
            Entries.submit(project, entry);
            Entries.approve(project, entry);
        }
        Entries.submit(project, Entries.draftIn(project, item, table));
        Entries.draftIn(project, item, table);
        assertEquals(Structure.tablesOf(project, item).getInt("find { it.id == '" + table + "' }.count"), 2);
    }

    @Test(description = "A table moves to another item of its side with its entries, last among its tables, and History says so", testName = "cd89644c-d25d-43e2-a6a5-a65f21d6b5e9", priority = 56, groups = "UC-012")
    public void aTableMovesToAnotherItemOfItsSideWithItsEntriesLastAmongItsTablesAndHistorySaysSo() {
        final @NotNull String project = Projects.approved();
        final @NotNull String from = Structure.itemId(project, Structure.OTHER_ITEM), to = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.addTable(project, from, "Villa 1");
        final @NotNull String entry = Entries.draftIn(project, from, table);
        Entries.submit(project, entry);
        Entries.approve(project, entry);
        moveTable(project, from, table, to, "Villa 1").then().statusCode(200);
        assertFalse(Structure.tablesOf(project, from).getList("id").contains(table));
        final @NotNull List<String> moved = Structure.tablesOf(project, to).getList("id");
        assertEquals(moved.getLast(), table);
        assertEquals(Structure.tablesOf(project, to).getInt("find { it.id == '" + table + "' }.count"), 1);
        assertEquals(entryOf(project, entry).getString("kind"), "purchase");
        assertEquals(History.said(Api.asAdmin(), project, "?area=structure").getFirst(), "changed table Villa 1");
    }

    @Test(description = "A table with no name of its own keeps the title it showed when it moves", testName = "3e236bc4-3c2c-437e-b0a6-b8fca1a8512d", priority = 57, groups = "UC-012")
    public void aTableWithNoNameOfItsOwnKeepsTheTitleItShowedWhenItMoves() {
        final @NotNull String project = Projects.approved();
        final @NotNull String from = Structure.itemId(project, Structure.OTHER_ITEM), to = Structure.itemId(project, Structure.ITEM);
        final @NotNull String own = Structure.firstTableId(project, from);
        moveTable(project, from, own, to, "").then().statusCode(200);
        assertEquals(Structure.tableName(project, to, own), Structure.OTHER_ITEM);
    }

    @Test(description = "A table moves only to an enabled item of its side, and a refused move leaves it where it was", testName = "08e9cbe5-d6d0-47da-a759-ff157ff4c6cc", priority = 58, groups = "UC-012")
    public void aTableMovesOnlyToAnEnabledItemOfItsSideAndARefusedMoveLeavesItWhereItWas() {
        final @NotNull String project = Projects.approved();
        final @NotNull String from = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String table = Structure.addTable(project, from, "Villa 1");
        refusedAs(moveTable(project, from, table, Structure.itemId(project, Structure.SALE), "Villa 1"), 400, "tableItemNotOffered");
        final @NotNull String disabled = addItem(project, "", "Guarding", "expenses");
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + disabled + "/disable").then().statusCode(200);
        refusedAs(moveTable(project, from, table, disabled, "Villa 1"), 400, "tableItemNotOffered");
        assertTrue(Structure.tablesOf(project, from).getList("id").contains(table));
    }

    @Test(description = "A table named as a table of the item it moves to is refused", testName = "a2d85f32-d940-4b81-9dbb-6165232e69e5", priority = 59, groups = "UC-012")
    public void aTableNamedAsATableOfTheItemItMovesToIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String from = Structure.itemId(project, Structure.OTHER_ITEM), to = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.addTable(project, from, "Villa 1");
        Structure.addTable(project, to, "Villa 1");
        refusedAs(moveTable(project, from, table, to, "Villa 1"), 409, "tableNameTaken");
        assertTrue(Structure.tablesOf(project, from).getList("id").contains(table));
    }

    @Test(description = "A table moves only for whoever may edit tables, and never in a finished project", testName = "19b78a56-1d8c-40fd-97f2-1240f10d5705", priority = 60, groups = "UC-012")
    public void aTableMovesOnlyForWhoeverMayEditTablesAndNeverInAFinishedProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull String from = Structure.itemId(project, Structure.OTHER_ITEM), to = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.addTable(project, from, "Villa 1");
        moveTable(People.in(project, "addTables").asked(), project, from, table, to, "Villa 1").then().statusCode(403);
        assertTrue(Structure.tablesOf(project, from).getList("id").contains(table));
        moveTable(People.in(project, "editTables").asked(), project, from, table, to, "Villa 1").then().statusCode(200);
        Projects.close(project);
        refusedAs(moveTable(project, to, table, from, "Villa 1"), 409, "projectFinished");
        assertTrue(Structure.tablesOf(project, to).getList("id").contains(table));
    }

    @Test(description = "A moved tables approved entries count in the report of its new item and leave the old one", testName = "54f6545e-d5e5-4ff7-b845-2a9571d00e23", priority = 61, groups = "UC-012")
    public void aMovedTablesApprovedEntriesCountInTheReportOfItsNewItemAndLeaveTheOldOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull String from = Structure.itemId(project, Structure.OTHER_ITEM), to = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.addTable(project, from, "Villa 1");
        final @NotNull String entry = Entries.draftIn(project, from, table);
        Entries.submit(project, entry);
        Entries.approve(project, entry);
        final @NotNull String reports = "/projects/" + project + "/reports/items/";
        final @NotNull JsonPath fromBefore = given(Api.asAdmin()).get(reports + from).then().statusCode(200).extract().jsonPath();
        final @NotNull JsonPath toBefore = given(Api.asAdmin()).get(reports + to).then().statusCode(200).extract().jsonPath();
        moveTable(project, from, table, to, "Villa 1").then().statusCode(200);
        final @NotNull JsonPath fromAfter = given(Api.asAdmin()).get(reports + from).then().statusCode(200).extract().jsonPath();
        final @NotNull JsonPath toAfter = given(Api.asAdmin()).get(reports + to).then().statusCode(200).extract().jsonPath();
        final double moved = fromBefore.getDouble("total") - fromAfter.getDouble("total");
        assertTrue(moved > 0, "nothing left the old item");
        assertEquals(toAfter.getDouble("total") - toBefore.getDouble("total"), moved);
        assertTrue(toAfter.getList("tables.id").contains(table));
        assertFalse(fromAfter.getList("tables.id").contains(table));
    }

    @Test(description = "Deleting a contracts table asks to delete contracts beside deleting tables", testName = "2039a1ea-bb6f-4c33-9b03-b77dde00c58d", priority = 62, groups = "UC-012")
    public void deletingAContractsTableAsksToDeleteContractsBesideDeletingTables() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String contract = Contracts.add(project, item, "Contractor " + System.nanoTime());
        given(People.in(project, "deleteTables", "editContracts").asked()).delete(tables(project, item) + "/" + contract).then().statusCode(403);
        given(People.in(project, "deleteTables", "deleteContracts").asked()).delete(tables(project, item) + "/" + contract).then().statusCode(200);
    }

    @Test(description = "An order naming no category of the project is refused", testName = "e4c061d8-5b9a-4ab0-96c1-65996e0e5162", priority = 63, groups = "UC-012")
    public void anOrderNamingNoCategoryOfTheProjectIsRefused() {
        refusedAs(given(Api.asAdmin()).body(Map.of("ids", List.of(UUID.randomUUID().toString()))).post("/projects/" + Projects.approved() + "/categories/reorder"), 400,
                "invalidOrder");
    }

    @Test(description = "An item holding a table a built-in item or another projects item is not deleted", testName = "7b6faf26-f1ae-43d4-b10b-c87989b762cd", priority = 64, groups = "UC-012")
    public void anItemHoldingATableABuiltInItemOrAnotherProjectsItemIsNotDeleted() {
        final @NotNull String project = Projects.approved();
        refusedAs(given(Api.asAdmin()).delete(item(project, Structure.OTHER_ITEM)), 409, "itemHasTables");
        refusedAs(given(Api.asAdmin()).delete(item(project, Structure.DISTRIBUTIONS)), 409, "builtInItem");
        given(Api.asAdmin()).delete("/projects/" + Projects.approved() + "/items/" + Structure.itemId(project, Structure.EMPTY_ITEM)).then().statusCode(404);
        assertTrue(Structure.of(project).getList("collectMany { it.items }.name").containsAll(List.of(Structure.OTHER_ITEM, Structure.DISTRIBUTIONS, Structure.EMPTY_ITEM)));
    }

    @Test(description = "Deleting an item asks its own permission", testName = "c07f2881-9f84-4618-b6a6-56fa7addae18", priority = 65, groups = "UC-012")
    public void deletingAnItemAsksItsOwnPermission() {
        final @NotNull String project = Projects.approved();
        given(People.in(project, "deleteCategories", "disableItems", "deleteTables").asked()).delete(item(project, Structure.EMPTY_ITEM)).then().statusCode(403);
        given(People.in(project, "deleteItems").asked()).delete(item(project, Structure.EMPTY_ITEM)).then().statusCode(200);
    }

    @Test(description = "Reordering an items tables asks to edit tables not items", testName = "f8bc3864-291d-4684-869f-9847971ce641", priority = 66, groups = "UC-012")
    public void reorderingAnItemsTablesAsksToEditTablesNotItems() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull List<String> order = List.of(Structure.addTable(project, item, "Villa 1"), Structure.firstTableId(project, item));
        final @NotNull String reorder = tables(project, item) + "/reorder";
        given(People.in(project, "editItems").asked()).body(Map.of("ids", order)).post(reorder).then().statusCode(403);
        given(People.in(project, "editTables").asked()).body(Map.of("ids", order)).post(reorder).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getList("id"), order);
    }
}
