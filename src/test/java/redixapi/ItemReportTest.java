// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.Files;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;
import redix.support.Workbook;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class ItemReportTest {
    @Test(description = "An items tables and its contracts among them add up to its total", testName = "d0ec9674-4566-4a12-b7a2-88c1dac30dbe", priority = 1, groups = "UC-050")
    public void anItemsTablesAndItsContractsAmongThemAddUpToItsTotal() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull JsonPath tables = Structure.tablesOf(project, item);
        final @NotNull String table = tables.getString("[0].id");
        final @NotNull String contract = Contracts.add(project, item, "شركة النخيل " + People.tag());
        for (final @NotNull String id : List.of(Entries.waiting(project, Map.of("itemId", item, "tableId", table, "amount", 115)), Entries.waiting(project, Map.of("itemId", item, "tableId", table, "amount", 50)), Entries.waiting(project, Map.of("itemId", item, "tableId", contract, "amount", 300)))) {
            Entries.approve(project, id);
        }
        final @NotNull JsonPath report = given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + item).then().statusCode(200).extract().jsonPath();
        assertEquals(report.getDouble("total"), 465.0);
        assertEquals(report.getList("tables.id"), List.of(table, contract));
        assertEquals(List.of(report.getString("tables[0].kind"), report.getString("tables[0].name"), report.getDouble("tables[0].total")),
                List.of("table", tables.getString("[0].name"), 165.0));
        assertEquals(List.of(report.getString("tables[1].kind"), report.getDouble("tables[1].total"), report.getDouble("tables[1].value"), report.getDouble("tables[1].paid"),
                report.getDouble("tables[1].remaining")), List.of("contract", 300.0, 10000.0, 300.0, 9700.0));
    }

    @Test(description = "An item of another project is not found", testName = "ff934308-60cb-405e-8146-8ccaeaaa7c50", priority = 2, groups = "UC-050")
    public void anItemOfAnotherProjectIsNotFound() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String path = "/projects/" + project + "/reports/items/" + Structure.itemId(other, Structure.ITEM);
        for (final @NotNull String asked : List.of(path, path + "/pdf", path + "/xlsx")) {
            given(Api.asAdmin()).get(asked).then().statusCode(404);
        }
    }

    @Test(description = "A purchase table prints its items columns in their order each under its own name and no invoice number", testName = "1750defd-7e18-4f07-9456-3ec6185157dc", priority = 3, groups = "UC-050")
    public void aPurchaseTablePrintsItsItemsColumnsInTheirOrderEachUnderItsOwnNameAndNoInvoiceNumber() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "invoice.png", Files.png(2048), "image/png").then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> columns = new HashMap<>(Structure.chosen(project, Structure.ENTRY_TYPE, "مرتجع"));
        columns.put(Structure.key(project, "سعر الحبة"), "64");
        columns.put(Structure.key(project, "العدد"), "5");
        Entries.approved(project, Map.of("amount", 320, "movement", "minus", "description", "بلاط", "supplierId", Suppliers.add(project, "شركة النخيل"), "attachmentId", file,
                "columnValues", columns));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM) + "/xlsx");
        assertEquals(book.row(Structure.ITEM, 1), List.of(Structure.ITEM));
        assertEquals(book.row(Structure.ITEM, 2), List.of("رقم القيد", "التاريخ", "الوصف", "نوع الحركة", "الحساب", "المورد", "سعر الحبة", "العدد", "نوع القيد", "طريقة الدفع", "المرفق", "المبلغ"));
        assertEquals(book.row(Structure.ITEM, 3), List.of("1", String.valueOf(Workbook.day(Projects.today())), "بلاط", "سحب مبلغ", Accounts.BANK, "شركة النخيل", "64", "5", "مرتجع",
                Projects.PAYMENT_METHODS.get(0), "فتح المرفق", "-320"));
    }

    @Test(description = "Every row of an items table shows its entrys number and a draft is not there", testName = "d4bee8be-c3d6-495b-ad50-477ec5a3f095", priority = 4, groups = "UC-050")
    public void everyRowOfAnItemsTableShowsItsEntrysNumberAndADraftIsNotThere() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        Entries.approved(project, Map.of("amount", 50));
        Entries.draftIn(project, item, Structure.firstTableId(project, item));
        Entries.approved(project, Map.of("amount", 100));
        assertEquals(Workbook.at(Api.asAdmin(), "/projects/" + project + "/reports/items/" + item + "/xlsx").column(Structure.ITEM, "A"), List.of(Structure.ITEM, "رقم القيد", "1", "3", "الاجمالي"));
    }

    @Test(description = "A sheets file holds only the tables its reader sees", testName = "b03505af-c86f-4c20-995e-97a8ca031349", priority = 5, groups = "UC-050")
    public void aSheetsFileHoldsOnlyTheTablesItsReaderSees() {
        final @NotNull String project = Projects.approved();
        final @NotNull String capital = Structure.addCapital(project, "سالم", "خالد");
        final @NotNull String salem = Structure.tableId(project, Structure.CAPITAL, "سالم");
        Entries.moved(project, salem, false, 300);
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "خالد"), false, 100);
        given(Api.asAdmin()).post("/projects/" + project + "/periodic-reports").then().statusCode(200);
        final @NotNull People.Person narrowed = People.in(project, "seeItemReports", "downloadReports");
        People.seeTables(project, narrowed.id(), false, salem).then().statusCode(200);
        final @NotNull String path = "/projects/" + project + "/reports/items/" + capital + "/xlsx";
        final @NotNull List<String> managers = Workbook.at(Api.asAdmin(), path).column(Structure.CAPITAL, "A");
        assertTrue(managers.contains("سالم") && managers.contains("خالد"), managers.toString());
        final @NotNull Workbook seen = Workbook.at(narrowed.asked(), path);
        final @NotNull List<String> titles = seen.column(Structure.CAPITAL, "A");
        assertTrue(!titles.contains("سالم") && titles.contains("خالد"), titles.toString());
        assertEquals(seen.value(Structure.CAPITAL, "G4"), "100");
    }

    @Test(description = "A report says whether its category holds other items too", testName = "73f0abf8-956c-4106-8492-f4e064cc8a41", priority = 6, groups = "UC-050")
    public void aReportSaysWhetherItsCategoryHoldsOtherItemsToo() {
        final @NotNull String project = Projects.approved();
        final @NotNull String reports = "/projects/" + project + "/reports/items/";
        assertEquals(given(Api.asAdmin()).get(reports + Structure.itemId(project, "تكلفة الأرض")).then().statusCode(200).extract().jsonPath().getBoolean("categoryHoldsOthers"), false);
        assertEquals(given(Api.asAdmin()).get(reports + Structure.itemId(project, Structure.ITEM)).then().statusCode(200).extract().jsonPath().getBoolean("categoryHoldsOthers"), true);
    }

    @Test(description = "A table without the unit price and the quantity prints neither", testName = "4826ab88-1e06-4068-88d2-7c06f0428108", priority = 7, groups = "UC-050")
    public void aTableWithoutTheUnitPriceAndTheQuantityPrintsNeither() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.firstTableId(project, item);
        final @NotNull List<String> ticked = Structure.PURCHASE_COLUMNS.stream().filter(name -> !List.of("سعر الحبة", "العدد").contains(name)).toList();
        Structure.editTable(Api.asAdmin(), project, item, table, Map.of("name", Structure.tableName(project, item, table), "columns", Structure.ticks(project, ticked))).then().statusCode(200);
        Entries.approved(project, Map.of("amount", 100));
        final @NotNull List<String> header = Workbook.at(Api.asAdmin(), "/projects/" + project + "/reports/items/" + item + "/xlsx").row(Structure.ITEM, 2);
        assertTrue(header.contains("المورد"), header.toString());
        assertTrue(!header.contains("سعر الحبة") && !header.contains("العدد"), header.toString());
    }

    @Test(description = "An item's sheet takes its name without the letters Excel forbids, cut to 28 letters", testName = "b87e2ae7-e0bb-4ae1-9033-94359ae55bda", priority = 8, groups = "UC-050")
    public void anItemsSheetTakesItsNameWithoutTheLettersExcelForbidsCutTo28Letters() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, String> sheets = Map.of(Structure.EMPTY_ITEM, "Tiles: [north/south] of the second villa", Structure.OTHER_ITEM, "/?*");
        final @NotNull List<String> named = new ArrayList<>();
        sheets.forEach((item, name) -> {
            final @NotNull String itemId = Structure.itemId(project, item);
            given(Api.asAdmin()).body(Map.of("name", name)).put("/projects/" + project + "/items/" + itemId).then().statusCode(200);
            named.addAll(Workbook.at(Api.asAdmin(), "/projects/" + project + "/reports/items/" + itemId + "/xlsx").sheets());
        });
        assertEquals(new HashSet<>(named), Set.of("Tiles   north south  of the ", "-"));
    }

    @Test(description = "The item's PDF is made for a purchase with a unit price and a count, and for an item showing its tables' shares", testName = "765d946c-2cf7-4908-b316-6fa2e7a7077c", priority = 9, groups = "UC-050")
    public void theItemsPdfIsMadeForAPurchaseWithAUnitPriceAndACountAndForAnItemShowingItsTablesShares() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> columns = new HashMap<>(Map.of(Structure.key(project, "سعر الحبة"), "64", Structure.key(project, "العدد"), "5"));
        Entries.approved(project, Map.of("amount", 320, "columnValues", columns));
        Structure.addCapital(project, "سالم", "خالد");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "سالم"), false, 150);
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "خالد"), false, 50);
        final @NotNull String capital = Structure.itemId(project, Structure.CAPITAL);
        given(Api.asAdmin()).body(Map.of("isOn", true)).put("/projects/" + project + "/items/" + capital + "/table-percentages").then().statusCode(200);
        for (final @NotNull String item : List.of(Structure.itemId(project, Structure.ITEM), capital)) {
            final byte @NotNull [] pdf = given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + item + "/pdf").then().statusCode(200).extract().asByteArray();
            assertEquals(new String(pdf, 0, 4, StandardCharsets.ISO_8859_1), "%PDF", item);
        }
    }
}
