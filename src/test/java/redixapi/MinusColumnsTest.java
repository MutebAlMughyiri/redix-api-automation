// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.History;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/**
 * The columns that turn an entry's amount below zero, «نوع الحركة» at «سحب مبلغ» and a toggle ticked, each by what it is, one to a table, handed
 * over when a table swaps one for another (findings row 517, approved 12 Dec 2026; a toggle from redix-api #211).
 */
public class MinusColumnsTest {
    private static final @NotNull String RETURN = "مرتجع";

    /** Adds the toggle «مرتجع», out of the reports, and ticks it in the table of Structure.ITEM in place of «نوع الحركة»; its key (R1, R6). */
    private static @NotNull String returns(final @NotNull String projectId) {
        swap(projectId, Structure.MOVEMENT_TYPE, Structure.newColumn(projectId, RETURN, "toggle")).then().statusCode(200);
        return Structure.key(projectId, RETURN);
    }

    /** What the table of Structure.ITEM ticks but the column named name. */
    private static @NotNull List<Map<String, Object>> ticksBut(final @NotNull String projectId, final @NotNull String name) {
        final @NotNull String itemId = Structure.itemId(projectId, Structure.ITEM), tableId = Structure.firstTableId(projectId, itemId);
        final @NotNull String columnId = Structure.columnId(projectId, name);
        return new ArrayList<>(Structure.tablesOf(projectId, itemId).<Map<String, Object>>getList("find { it.id == '" + tableId + "' }.columns").stream()
                .filter(tick -> !columnId.equals(tick.get("columnId"))).toList());
    }

    /** What saving the table of Structure.ITEM with ticks answers. */
    private static @NotNull Response saved(final @NotNull String projectId, final @NotNull List<Map<String, Object>> ticks) {
        final @NotNull String itemId = Structure.itemId(projectId, Structure.ITEM), tableId = Structure.firstTableId(projectId, itemId);
        return Structure.editTable(Api.asAdmin(), projectId, itemId, tableId, Map.of("name", Structure.tableName(projectId, itemId, tableId), "columns", ticks));
    }

    /** The table of Structure.ITEM ticking what it ticks but the column named name. */
    private static @NotNull Response untick(final @NotNull String projectId, final @NotNull String name) {
        return saved(projectId, ticksBut(projectId, name));
    }

    /** The table of Structure.ITEM ticking takerId in place of the column named dropped, in one Save (R7). */
    private static @NotNull Response swap(final @NotNull String projectId, final @NotNull String dropped, final @NotNull String takerId) {
        final @NotNull List<Map<String, Object>> ticks = ticksBut(projectId, dropped);
        ticks.add(Map.of("columnId", takerId, "isRequired", false));
        return saved(projectId, ticks);
    }

    /** A purchase of 1,000 into the table of Structure.ITEM, which asks no «نوع الحركة», the toggle key ticked or not. */
    private static @NotNull Map<String, Object> returned(final @NotNull String projectId, final @NotNull String key, final boolean on) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        body.remove("movement");
        body.putAll(Map.of("amount", 1000, "columnValues", on ? Map.of(key, "true") : Map.of()));
        return body;
    }

    /** A purchase of 1,000 into the table of Structure.ITEM, «نوع الحركة» named movement. */
    private static @NotNull Map<String, Object> moved(final @NotNull String projectId, final @NotNull String movement) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        body.putAll(Map.of("amount", 1000, "movement", movement));
        return body;
    }

    private static @NotNull Response record(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return Entries.record(Api.asAdmin(), projectId, body);
    }

    /** The amount the entry recorded from body keeps. */
    private static double counted(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return record(projectId, body).then().statusCode(201).extract().jsonPath().getDouble("amount");
    }

    private static @NotNull String recorded(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return record(projectId, body).then().statusCode(201).extract().path("id");
    }

    /** The entry recorded from body, sent and approved. */
    private static @NotNull String approved(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        final @NotNull String id = recorded(projectId, body);
        Entries.submit(projectId, id);
        Entries.approve(projectId, id);
        return id;
    }

    /** The total of Structure.ITEM's report. */
    private static double itemTotal(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/reports/items/" + Structure.itemId(projectId, Structure.ITEM)).then().statusCode(200).extract().jsonPath()
                .getDouble("total");
    }

    /** The entry's amount, its movement type and what it keeps under key. */
    private static @NotNull List<Object> kept(final @NotNull String projectId, final @NotNull String entryId, final @NotNull String key) {
        final @NotNull JsonPath read = Entries.read(projectId, entryId);
        return List.of(read.getDouble("entry.amount"), read.getString("entry.movement"), String.valueOf(new JsonPath(read.getString("entry.columnValues")).getString(key)));
    }

    @Test(description = "A toggle column is added and an entry keeps it on or off", testName = "76a73211-56b7-4705-a0e5-200c1127a546", priority = 1, groups = "UC-013")
    public void aToggleColumnIsAddedAndAnEntryKeepsItOnOrOff() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = returns(project);
        assertEquals(Structure.columns(project).getString("find { it.name == '" + RETURN + "' }.holds"), "toggle");
        final @NotNull String on = recorded(project, returned(project, key, true)), off = recorded(project, returned(project, key, false));
        assertEquals(new JsonPath(Entries.read(project, on).getString("entry.columnValues")).getString(key), "true");
        assertFalse(Entries.read(project, off).getString("entry.columnValues").contains(key));
        final @NotNull Map<String, Object> other = returned(project, key, false);
        other.put("columnValues", Map.of(key, "yes"));
        record(project, other).then().statusCode(400).body("code", equalTo("invalidColumnValue")).body("columnKey", equalTo(key));
    }

    @Test(description = "A toggle is never required", testName = "b0f2529b-fae7-4808-a7c8-4ccbcd548df3", priority = 2, groups = "UC-013")
    public void aToggleIsNeverRequired() {
        final @NotNull String project = Projects.approved();
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM), tableId = Structure.firstTableId(project, itemId);
        final @NotNull String key = returns(project), columnId = Structure.columnId(project, RETURN);
        Structure.tick(project, itemId, tableId, columnId, true);
        assertFalse(Structure.tablesOf(project, itemId).getBoolean("find { it.id == '" + tableId + "' }.columns.find { it.columnId == '" + columnId + "' }.isRequired"));
        final @NotNull Map<String, Object> sent = returned(project, key, false);
        sent.put("submit", true);
        assertEquals(counted(project, sent), 1000.0);
    }

    @Test(description = "A toggle ticked turns the amount below zero", testName = "46a1837d-d6ff-4906-a924-abb9b3fb0962", priority = 3, groups = "UC-013")
    public void aToggleTickedTurnsTheAmountBelowZero() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = returns(project);
        final @NotNull String id = approved(project, returned(project, key, true));
        assertEquals(Entries.read(project, id).getDouble("entry.amount"), -1000.0);
        assertEquals(itemTotal(project), -1000.0);
    }

    @Test(description = "A toggle left off counts the amount as typed", testName = "d72f92f6-444e-4a7f-af10-6feffcae4dc2", priority = 4, groups = "UC-013")
    public void aToggleLeftOffCountsTheAmountAsTyped() {
        final @NotNull String project = Projects.approved();
        assertEquals(counted(project, returned(project, returns(project), false)), 1000.0);
    }

    @Test(description = "A table takes one column that turns the amount below zero", testName = "4b5341f6-acfa-40ec-ae17-9cd14ce31abd", priority = 5, groups = "UC-013")
    public void aTableTakesOneColumnThatTurnsTheAmountBelowZero() {
        final @NotNull String project = Projects.approved();
        final @NotNull String returnId = Structure.newColumn(project, RETURN, "toggle"), other = Structure.newColumn(project, "خصم " + People.tag(), "toggle");
        final @NotNull List<Map<String, Object>> withBoth = ticksBut(project, RETURN);
        withBoth.add(Map.of("columnId", returnId, "isRequired", false));
        refusedAs(saved(project, withBoth), 400, "oneMinus");
        final @NotNull List<Map<String, Object>> twoToggles = ticksBut(project, Structure.MOVEMENT_TYPE);
        twoToggles.addAll(List.of(Map.of("columnId", returnId, "isRequired", false), Map.of("columnId", other, "isRequired", false)));
        refusedAs(saved(project, twoToggles), 400, "oneMinus");
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM);
        assertTrue(Structure.tablesOf(project, itemId).getList("[0].columns.columnId").contains(Structure.columnId(project, Structure.MOVEMENT_TYPE)));
        assertFalse(Structure.tablesOf(project, itemId).getList("[0].columns.columnId").contains(returnId));
    }

    @Test(description = "Swapping the movement type for a toggle hands every entry taken out over, its amount and the totals kept",
            testName = "f3b0154a-10f2-4f4b-8b1a-cdc7c670e5bd", priority = 6, groups = "UC-013")
    public void swappingTheMovementTypeForAToggleHandsEveryEntryTakenOutOver() {
        final @NotNull String project = Projects.approved();
        final @NotNull String out = approved(project, moved(project, "minus")), in = approved(project, moved(project, "plus"));
        final double total = itemTotal(project);
        final int lines = History.all(Api.asAdmin(), project, "?area=entries").size();
        swap(project, Structure.MOVEMENT_TYPE, Structure.newColumn(project, RETURN, "toggle")).then().statusCode(200);
        final @NotNull String key = Structure.key(project, RETURN);
        assertEquals(kept(project, out, key), List.of(-1000.0, "none", "true"));
        assertEquals(kept(project, in, key), List.of(1000.0, "plus", "null"));
        assertEquals(itemTotal(project), total);
        assertEquals(History.all(Api.asAdmin(), project, "?area=entries").size(), lines + 1, "one History line, for the entry handed over");
    }

    @Test(description = "Swapping a toggle back for the movement type hands its entries back as taken out", testName = "610c424b-f6a9-4467-9dd2-82be5c90a697", priority = 7, groups = "UC-013")
    public void swappingAToggleBackForTheMovementTypeHandsItsEntriesBack() {
        final @NotNull String project = Projects.approved();
        final @NotNull String movement = Structure.columnId(project, Structure.MOVEMENT_TYPE);
        final @NotNull String key = returns(project);
        final @NotNull String on = approved(project, returned(project, key, true)), off = approved(project, returned(project, key, false));
        swap(project, RETURN, movement).then().statusCode(200);
        assertEquals(kept(project, on, key), List.of(-1000.0, "minus", "null"));
        assertEquals(kept(project, off, key), List.of(1000.0, "none", "null"));
        assertEquals(itemTotal(project), 0.0);
    }

    @Test(description = "A column entries count below zero stays until another takes its place", testName = "7e6441ad-e394-4b3c-8158-6a3c37074e09", priority = 8, groups = "UC-013")
    public void aColumnEntriesCountBelowZeroStaysUntilAnotherTakesItsPlace() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = returns(project);
        recorded(project, returned(project, key, true));
        recorded(project, returned(project, key, false));
        final @NotNull String columnId = Structure.columnId(project, RETURN);
        given(Api.asAdmin()).get("/projects/" + project + "/columns/" + columnId + "/use").then().statusCode(200).body("counting", equalTo(1)).body("entries", equalTo(1));
        untick(project, RETURN).then().statusCode(409).body("code", equalTo("minusCounted")).body("counting", equalTo("1"));
        given(Api.asAdmin()).delete("/projects/" + project + "/columns/" + columnId).then().statusCode(409).body("code", equalTo("minusCounted"));
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM);
        assertTrue(Structure.tablesOf(project, itemId).getList("[0].columns.columnId").contains(columnId));
    }

    @Test(description = "A column no entry counts below zero leaves freely", testName = "33c7bafa-7408-4aa8-8523-df8babda2cc6", priority = 9, groups = "UC-013")
    public void aColumnNoEntryCountsBelowZeroLeavesFreely() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = returns(project);
        recorded(project, returned(project, key, false));
        untick(project, RETURN).then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/columns/" + Structure.columnId(project, RETURN)).then().statusCode(200);
    }

    @Test(description = "An expense taken out counts below zero and is recorded without a description", testName = "32c87da3-838d-4352-aa59-33ee64588855", priority = 10, groups = "UC-013")
    public void anExpenseTakenOutCountsBelowZeroAndIsRecordedWithoutADescription() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> deduction = moved(project, "minus");
        deduction.putAll(Map.of("description", "", "submit", true));
        assertEquals(counted(project, deduction), -1000.0);
    }

    @Test(description = "No column answers an action", testName = "54f08911-e876-40d4-9a30-326df3fce820", priority = 11, groups = "UC-013")
    public void noColumnAnswersAnAction() {
        final @NotNull String project = Projects.approved();
        returns(project);
        assertTrue(Structure.columns(project).getList("action").stream().allMatch(action -> action == null));
        final @NotNull JsonPath exported = new JsonPath(given(Api.asAdmin()).get("/projects/" + project + "/project-file/json").then().statusCode(200).extract().asString());
        assertTrue(exported.getList("columns.action").stream().allMatch(action -> action == null));
    }

    @Test(description = "A table that does not ask the movement type records the amount as added", testName = "bf4ec8bc-ab4e-46bd-a907-0c1ef8a7edce", priority = 12, groups = "UC-013")
    public void aTableThatDoesNotAskTheMovementTypeRecordsTheAmountAsAdded() {
        final @NotNull String project = Projects.approved();
        untick(project, Structure.MOVEMENT_TYPE).then().statusCode(200);
        final @NotNull Map<String, Object> added = moved(project, "plus");
        added.remove("movement");
        final @NotNull String id = recorded(project, added);
        assertEquals(Entries.read(project, id).getDouble("entry.amount"), 1000.0);
        assertEquals(Entries.read(project, id).getString("entry.movement"), "none");
        refusedAs(record(project, moved(project, "minus")), 400, "unknownColumn");
    }

    @Test(description = "A table that requires the movement type refuses to send without it", testName = "85d8995f-633d-47bc-b46c-a91b2219a26c", priority = 13, groups = "UC-013")
    public void aTableThatRequiresTheMovementTypeRefusesToSendWithoutIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM);
        Structure.tick(project, itemId, Structure.firstTableId(project, itemId), Structure.columnId(project, Structure.MOVEMENT_TYPE), true);
        final @NotNull Map<String, Object> sent = moved(project, "plus");
        sent.remove("movement");
        sent.put("submit", true);
        refusedAs(record(project, sent), 400, "requiredColumnMissing");
        sent.put("submit", false);
        assertEquals(counted(project, sent), 1000.0);
    }

    @Test(description = "An entry reopened and saved again keeps its amount and its toggle", testName = "a8a9adc1-8f56-486f-8e32-7cd33062d1dc", priority = 14, groups = "UC-013")
    public void anEntryReopenedAndSavedAgainKeepsItsAmountAndItsToggle() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = returns(project);
        final @NotNull Map<String, Object> typed = returned(project, key, true);
        final @NotNull String id = recorded(project, typed);
        assertEquals(kept(project, id, key), List.of(-1000.0, "none", "true"));
        typed.put("lastChange", Entries.lastChange(project, id));
        given(Api.asAdmin()).body(typed).put("/projects/" + project + "/entries/" + id).then().statusCode(200);
        assertEquals(kept(project, id, key), List.of(-1000.0, "none", "true"));
    }

    @Test(description = "A toggle out of the reports leaves the item report and in it says on or nothing", testName = "48587410-85c9-407c-aab4-4af4daac1534", priority = 15,
            groups = "UC-013")
    public void aToggleOutOfTheReportsLeavesTheItemReportAndInItSaysOnOrNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = returns(project);
        approved(project, returned(project, key, true));
        approved(project, returned(project, key, false));
        final @NotNull String report = "/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM);
        assertFalse(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getList("tables[0].columns.name").contains(RETURN));
        given(Api.asAdmin()).body(Map.of("name", RETURN, "showInReports", true)).put("/projects/" + project + "/columns/" + Structure.columnId(project, RETURN))
                .then().statusCode(200);
        final @NotNull JsonPath shown = given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath();
        assertEquals(shown.getList("tables[0].rows.collect { it.values[" + shown.getList("tables[0].columns.name").indexOf(RETURN) + "] }"), List.of("نعم", ""));
    }

    @Test(description = "A contract payment with the toggle on counts against its contract below zero", testName = "6b731dfd-5320-44f4-9179-25f5def89be4", priority = 16, groups = "UC-013")
    public void aContractPaymentWithTheToggleOnCountsAgainstItsContractBelowZero() {
        final @NotNull String project = Projects.approved();
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM);
        Structure.newColumn(project, RETURN, "toggle");
        final @NotNull String key = Structure.key(project, RETURN);
        final @NotNull List<String> ticked = Stream.concat(Structure.CONTRACT_COLUMNS.stream().filter(name -> !name.equals(Structure.MOVEMENT_TYPE)), Stream.of(RETURN)).toList();
        final @NotNull String contract = given(Api.asAdmin()).body(Map.of("name", "شركة النخيل " + People.tag(), "columns", Structure.ticks(project, ticked), "isContract", true,
                "value", 10000)).post("/projects/" + project + "/items/" + itemId + "/tables").then().statusCode(201).extract().path("id");
        for (final @NotNull Map<String, Object> payment : List.of(Entries.paymentOf(project, itemId, contract, 1000), Entries.paymentOf(project, itemId, contract, 300))) {
            payment.remove("movement");
            if (payment.get("amount").equals(300)) {
                payment.put("columnValues", Map.of(key, "true"));
            }
            approved(project, payment);
        }
        final @NotNull JsonPath stands = new JsonPath(given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().statusCode(200).extract().asString())
                .setRootPath("find { it.id == '" + contract + "' }");
        assertEquals(List.of(stands.getDouble("paid"), stands.getDouble("remaining")), List.of(700.0, 9300.0));
    }

    @Test(description = "A project file carries a toggle on", testName = "e12f2454-b20d-4aed-b046-5e9112858690", priority = 17, groups = "UC-013")
    public void aProjectFileCarriesAToggleOn() {
        final @NotNull String to = Projects.started();
        final @NotNull String row = "{\"التاريخ\": \"" + Projects.today() + "\", \"الوصف\": \"\", \"الحساب\": \"" + Accounts.BANK + "\", \"المبلغ\": 100, \"" + RETURN + "\": \"%s\"}";
        final @NotNull String file = "{\"format\": \"redix.project\", \"version\": 6, \"accounts\": [{\"name\": \"" + Accounts.BANK + "\", \"type\": \"bank\"}], \"columns\": [{\"name\": \""
                + RETURN + "\", \"holds\": \"toggle\", \"showInReports\": false}], \"categories\": [{\"name\": \"العظم\", \"isRevenue\": false, \"items\": [{\"name\": \""
                + Structure.ITEM + "\", \"side\": \"expenses\", \"tables\": [{\"name\": \"" + Structure.ITEM + "\", \"columns\": [{\"name\": \"" + RETURN + "\"}], \"rows\": ["
                + row.formatted("نعم") + ", " + row.formatted("") + "]}]}]}]}";
        Files.upload(Api.asAdmin(), "/projects/" + to + "/project-file", "project.json", file.getBytes(StandardCharsets.UTF_8), "application/json").then().statusCode(200);
        final @NotNull List<Float> amounts = given(Api.asAdmin()).get("/projects/" + to + "/entries").then().statusCode(200).extract().jsonPath().getList("amount", Float.class);
        assertEquals(amounts.stream().sorted().toList(), List.of(-100f, 100f), "the row with «نعم» counts × −1, the row without it as typed");
    }

    @Test(description = "A new table, a new item's table and a new contract each take one column that turns the amount below zero",
            testName = "6d639f2a-0d44-4633-a697-96c055f01642", priority = 18, groups = "UC-013")
    public void aNewTableANewItemsTableAndANewContractEachTakeOneColumnThatTurnsTheAmountBelowZero() {
        final @NotNull String project = Projects.approved();
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM);
        final @NotNull List<Map<String, Object>> withBoth = new ArrayList<>(Structure.ticks(project, Structure.PURCHASE_COLUMNS));
        withBoth.add(Map.of("columnId", Structure.newColumn(project, RETURN, "toggle"), "isRequired", false));
        final int tables = Structure.tablesOf(project, itemId).getList("id").size();
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "جدول " + People.tag(), "columns", withBoth)).post("/projects/" + project + "/items/" + itemId + "/tables"), 400,
                "oneMinus");
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "شركة النخيل " + People.tag(), "columns", withBoth, "isContract", true, "value", 10000))
                .post("/projects/" + project + "/items/" + itemId + "/tables"), 400, "oneMinus");
        assertEquals(Structure.tablesOf(project, itemId).getList("id").size(), tables);
        refusedAs(Structure.addItem(Api.asAdmin(), project, "", "بند " + People.tag(), "expenses", List.of(Map.of("name", "", "columns", withBoth))), 400, "oneMinus");
    }

    @Test(description = "A table saved again with its column that turns the amount below zero changes no entry", testName = "dc2e2026-9cf2-47b8-8bec-01a5a6ccd05a",
            priority = 19, groups = "UC-013")
    public void aTableSavedAgainWithItsColumnThatTurnsTheAmountBelowZeroChangesNoEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = returns(project);
        final @NotNull String id = approved(project, returned(project, key, true));
        final int lines = History.all(Api.asAdmin(), project, "?area=entries").size();
        swap(project, RETURN, Structure.columnId(project, RETURN)).then().statusCode(200);
        assertEquals(kept(project, id, key), List.of(-1000.0, "none", "true"));
        assertEquals(itemTotal(project), -1000.0);
        assertEquals(History.all(Api.asAdmin(), project, "?area=entries").size(), lines, "no History line, as nothing was handed over");
    }

    @Test(description = "An entry taken out by the movement type, reopened and saved again, keeps its amount and its movement type",
            testName = "93c4df92-c417-40dc-a977-8c41c98aa2b6", priority = 20, groups = "UC-013")
    public void anEntryTakenOutByTheMovementTypeReopenedAndSavedAgainKeepsItsAmountAndItsMovementType() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> typed = moved(project, "minus");
        final @NotNull String id = recorded(project, typed);
        final @NotNull JsonPath read = Entries.read(project, id);
        assertEquals(List.of(read.getDouble("entry.amount"), read.getString("entry.movement")), List.of(-1000.0, "minus"));
        typed.put("lastChange", Entries.lastChange(project, id));
        given(Api.asAdmin()).body(typed).put("/projects/" + project + "/entries/" + id).then().statusCode(200);
        final @NotNull JsonPath again = Entries.read(project, id);
        assertEquals(List.of(again.getDouble("entry.amount"), again.getString("entry.movement")), List.of(-1000.0, "minus"));
    }
}
