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
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/** A toggle, and the action a toggle or «نوع الحركة» carries: an entry counts its amount turned by the action of every column it sets on (redix-api #211). */
public class ColumnActionsTest {
    private static final @NotNull String RETURN = "مرتجع";

    /** Adds the toggle «مرتجع» carrying action, out of the reports, ticked in the table of Structure.ITEM, and answers its key (R1, R2, R4). */
    private static @NotNull String toggle(final @NotNull String projectId, final @NotNull String action) {
        final @NotNull String itemId = Structure.itemId(projectId, Structure.ITEM);
        Structure.tick(projectId, itemId, Structure.firstTableId(projectId, itemId), added(projectId, RETURN, "toggle", action).then().statusCode(201).extract().path("id"), false);
        return Structure.key(projectId, RETURN);
    }

    private static @NotNull Response added(final @NotNull String projectId, final @NotNull String name, final @NotNull String holds, final @NotNull String action) {
        return given(Api.asAdmin()).body(Map.of("name", name, "holds", holds, "showInReports", false, "action", action)).post("/projects/" + projectId + "/columns");
    }

    /** A purchase of 1,000 into the table of Structure.ITEM, «نوع الحركة» named movement, the toggle key on or off. */
    private static @NotNull Map<String, Object> purchase(final @NotNull String projectId, final @NotNull String key, final boolean on, final @NotNull String movement) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        body.putAll(Map.of("amount", 1000, "movement", movement, "columnValues", on ? Map.of(key, "true") : Map.of()));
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

    private static @NotNull Response editColumn(final @NotNull String projectId, final @NotNull String name, final @NotNull String action) {
        final @NotNull String column = "find { it.name == '" + name + "' }";
        final @NotNull JsonPath columns = Structure.columns(projectId);
        return given(Api.asAdmin()).body(Map.of("name", name, "showInReports", columns.getBoolean(column + ".showInReports"), "action", action))
                .put("/projects/" + projectId + "/columns/" + columns.getString(column + ".id"));
    }

    private static @NotNull String actionOf(final @NotNull String projectId, final @NotNull String name) {
        return Structure.columns(projectId).getString("find { it.name == '" + name + "' }.action");
    }

    /** The table of Structure.ITEM ticking what it ticks but the column named name. */
    private static @NotNull Response untick(final @NotNull String projectId, final @NotNull String name) {
        final @NotNull String itemId = Structure.itemId(projectId, Structure.ITEM), tableId = Structure.firstTableId(projectId, itemId);
        final @NotNull String columnId = Structure.columnId(projectId, name);
        final @NotNull List<Map<String, Object>> ticked = Structure.tablesOf(projectId, itemId).<Map<String, Object>>getList("find { it.id == '" + tableId + "' }.columns").stream()
                .filter(tick -> !columnId.equals(tick.get("columnId"))).toList();
        return Structure.editTable(Api.asAdmin(), projectId, itemId, tableId, Map.of("name", Structure.tableName(projectId, itemId, tableId), "columns", ticked));
    }

    private static void tickMovement(final @NotNull String projectId, final boolean required) {
        final @NotNull String itemId = Structure.itemId(projectId, Structure.ITEM);
        Structure.tick(projectId, itemId, Structure.firstTableId(projectId, itemId), Structure.columnId(projectId, Structure.MOVEMENT_TYPE), required);
    }

    @Test(description = "A toggle column is added and an entry keeps it on or off", testName = "76a73211-56b7-4705-a0e5-200c1127a546", priority = 1)
    public void aToggleColumnIsAddedAndAnEntryKeepsItOnOrOff() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = toggle(project, "none");
        assertEquals(Structure.columns(project).getString("find { it.name == '" + RETURN + "' }.holds"), "toggle");
        final @NotNull String on = recorded(project, purchase(project, key, true, "plus")), off = recorded(project, purchase(project, key, false, "plus"));
        assertEquals(new JsonPath(Entries.read(project, on).getString("entry.columnValues")).getString(key), "true");
        assertFalse(Entries.read(project, off).getString("entry.columnValues").contains(key));
        final @NotNull Map<String, Object> other = purchase(project, key, false, "plus");
        other.put("columnValues", Map.of(key, "yes"));
        record(project, other).then().statusCode(400).body("code", equalTo("invalidColumnValue")).body("columnKey", equalTo(key));
    }

    @Test(description = "A toggle is never required", testName = "b0f2529b-fae7-4808-a7c8-4ccbcd548df3", priority = 2)
    public void aToggleIsNeverRequired() {
        final @NotNull String project = Projects.approved();
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM), tableId = Structure.firstTableId(project, itemId);
        final @NotNull String key = toggle(project, "negate"), columnId = Structure.columnId(project, RETURN);
        Structure.tick(project, itemId, tableId, columnId, true);
        assertFalse(Structure.tablesOf(project, itemId).getBoolean("find { it.id == '" + tableId + "' }.columns.find { it.columnId == '" + columnId + "' }.isRequired"));
        final @NotNull Map<String, Object> sent = purchase(project, key, false, "plus");
        sent.put("submit", true);
        assertEquals(counted(project, sent), 1000.0);
    }

    @Test(description = "A toggle with the action turns the amount below zero when on", testName = "46a1837d-d6ff-4906-a924-abb9b3fb0962", priority = 3)
    public void aToggleWithTheActionTurnsTheAmountBelowZeroWhenOn() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = toggle(project, "negate");
        final @NotNull String returned = recorded(project, purchase(project, key, true, "plus"));
        assertEquals(Entries.read(project, returned).getDouble("entry.amount"), -1000.0);
        Entries.submit(project, returned);
        Entries.approve(project, returned);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM)).then().statusCode(200).extract().jsonPath()
                .getDouble("total"), -1000.0);
    }

    @Test(description = "A toggle with the action counts the amount as typed when off", testName = "d72f92f6-444e-4a7f-af10-6feffcae4dc2", priority = 4)
    public void aToggleWithTheActionCountsTheAmountAsTypedWhenOff() {
        final @NotNull String project = Projects.approved();
        assertEquals(counted(project, purchase(project, toggle(project, "negate"), false, "plus")), 1000.0);
    }

    @Test(description = "Taken out with the toggle on counts above zero", testName = "42f29d01-6703-4368-bd9e-c494320b9090", priority = 5)
    public void takenOutWithTheToggleOnCountsAboveZero() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = toggle(project, "negate");
        assertEquals(counted(project, purchase(project, key, true, "minus")), 1000.0);
        assertEquals(counted(project, purchase(project, key, false, "minus")), -1000.0);
    }

    @Test(description = "Taken out counts below zero only while the movement type carries the action", testName = "12837aea-ab3d-4a07-bed3-a54e07914e75", priority = 6)
    public void takenOutCountsBelowZeroOnlyWhileTheMovementTypeCarriesTheAction() {
        final @NotNull String project = Projects.approved();
        assertEquals(actionOf(project, Structure.MOVEMENT_TYPE), "negate");
        editColumn(project, Structure.MOVEMENT_TYPE, "none").then().statusCode(200);
        assertEquals(counted(project, purchase(project, "", false, "minus")), 1000.0);
        final @NotNull String other = Projects.approved();
        assertEquals(counted(other, purchase(other, "", false, "minus")), -1000.0);
    }

    @Test(description = "A column whose action entries count keeps its action and stays", testName = "7e6441ad-e394-4b3c-8158-6a3c37074e09", priority = 7)
    public void aColumnWhoseActionEntriesCountKeepsItsActionAndStays() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = toggle(project, "negate");
        recorded(project, purchase(project, key, true, "plus"));
        recorded(project, purchase(project, key, false, "plus"));
        final @NotNull String columnId = Structure.columnId(project, RETURN);
        given(Api.asAdmin()).get("/projects/" + project + "/columns/" + columnId + "/use").then().statusCode(200).body("counting", equalTo(1)).body("entries", equalTo(1));
        editColumn(project, RETURN, "none").then().statusCode(409).body("code", equalTo("actionCounted")).body("counting", equalTo("1"));
        untick(project, RETURN).then().statusCode(409).body("code", equalTo("actionCounted")).body("counting", equalTo("1"));
        given(Api.asAdmin()).delete("/projects/" + project + "/columns/" + columnId).then().statusCode(409).body("code", equalTo("actionCounted"));
        assertEquals(actionOf(project, RETURN), "negate");
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM);
        assertTrue(Structure.tablesOf(project, itemId).getList("[0].columns.columnId").contains(columnId));
    }

    @Test(description = "A column whose action no entry counts changes freely", testName = "33c7bafa-7408-4aa8-8523-df8babda2cc6", priority = 8)
    public void aColumnWhoseActionNoEntryCountsChangesFreely() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = toggle(project, "negate");
        recorded(project, purchase(project, key, false, "plus"));
        editColumn(project, RETURN, "none").then().statusCode(200);
        assertEquals(actionOf(project, RETURN), "none");
        recorded(project, purchase(project, key, true, "plus"));
        untick(project, RETURN).then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/columns/" + Structure.columnId(project, RETURN)).then().statusCode(200);
    }

    @Test(description = "An expense taken out is recorded without a description", testName = "32c87da3-838d-4352-aa59-33ee64588855", priority = 9)
    public void anExpenseTakenOutIsRecordedWithoutADescription() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> deduction = purchase(project, "", false, "minus");
        deduction.putAll(Map.of("description", "", "submit", true));
        assertEquals(counted(project, deduction), -1000.0);
    }

    @Test(description = "The columns say their action by name", testName = "3f7d3faf-9ac0-4603-a51e-3c7cbf539daf", priority = 10)
    public void theColumnsSayTheirActionByName() {
        final @NotNull String project = Projects.approved();
        toggle(project, "negate");
        added(project, "ملاحظة " + People.tag(), "toggle", "none").then().statusCode(201);
        final @NotNull JsonPath columns = Structure.columns(project);
        assertEquals(List.of(columns.getString("find { it.name == '" + Structure.MOVEMENT_TYPE + "' }.action"), columns.getString("find { it.name == '" + RETURN + "' }.action"),
                columns.getString("find { it.holds == 'entryDate' }.action"), columns.getString("find { it.holds == 'toggle' && it.name != '" + RETURN + "' }.action")),
                List.of("negate", "negate", "none", "none"));
    }

    @Test(description = "An action on a column that is never on is refused", testName = "df7c5ae0-ffe1-4bf1-a71f-26e7933b86cd", priority = 11)
    public void anActionOnAColumnThatIsNeverOnIsRefused() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String holds : List.of("text", "number", "money", "date", "list", "supplier", "file")) {
            refusedAs(added(project, "عمود " + holds, holds, "negate"), 400, "invalidAction");
        }
        refusedAs(editColumn(project, Structure.columns(project).getString("find { it.holds == 'entryAmount' }.name"), "negate"), 400, "invalidAction");
        added(project, RETURN, "toggle", "negate").then().statusCode(201);
    }

    @Test(description = "A table that does not ask the movement type records the amount as added", testName = "bf4ec8bc-ab4e-46bd-a907-0c1ef8a7edce", priority = 12)
    public void aTableThatDoesNotAskTheMovementTypeRecordsTheAmountAsAdded() {
        final @NotNull String project = Projects.approved();
        untick(project, Structure.MOVEMENT_TYPE).then().statusCode(200);
        final @NotNull Map<String, Object> added = purchase(project, "", false, "plus");
        added.remove("movement");
        final @NotNull String id = recorded(project, added);
        assertEquals(Entries.read(project, id).getDouble("entry.amount"), 1000.0);
        assertEquals(Entries.read(project, id).getString("entry.movement"), "none");
        refusedAs(record(project, purchase(project, "", false, "minus")), 400, "unknownColumn");
    }

    @Test(description = "A table that requires the movement type refuses to send without it", testName = "85d8995f-633d-47bc-b46c-a91b2219a26c", priority = 13)
    public void aTableThatRequiresTheMovementTypeRefusesToSendWithoutIt() {
        final @NotNull String project = Projects.approved();
        tickMovement(project, true);
        final @NotNull Map<String, Object> sent = purchase(project, "", false, "plus");
        sent.remove("movement");
        sent.put("submit", true);
        refusedAs(record(project, sent), 400, "requiredColumnMissing");
        sent.put("submit", false);
        assertEquals(counted(project, sent), 1000.0);
    }

    @Test(description = "An entry reopened and saved again keeps its amount and choices", testName = "a8a9adc1-8f56-486f-8e32-7cd33062d1dc", priority = 14)
    public void anEntryReopenedAndSavedAgainKeepsItsAmountAndChoices() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = toggle(project, "negate");
        final @NotNull Map<String, Object> typed = purchase(project, key, true, "minus");
        final @NotNull String id = recorded(project, typed);
        final @NotNull JsonPath read = Entries.read(project, id);
        assertEquals(List.of(read.getDouble("entry.amount"), read.getString("entry.movement"), new JsonPath(read.getString("entry.columnValues")).getString(key)),
                List.of(1000.0, "minus", "true"));
        given(Api.asAdmin()).body(typed).put("/projects/" + project + "/entries/" + id).then().statusCode(200);
        final @NotNull JsonPath again = Entries.read(project, id);
        assertEquals(List.of(again.getDouble("entry.amount"), again.getString("entry.movement"), new JsonPath(again.getString("entry.columnValues")).getString(key)),
                List.of(1000.0, "minus", "true"));
    }

    @Test(description = "A toggle out of the reports leaves the item report", testName = "48587410-85c9-407c-aab4-4af4daac1534", priority = 15)
    public void aToggleOutOfTheReportsLeavesTheItemReport() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = toggle(project, "none");
        final @NotNull String id = recorded(project, purchase(project, key, true, "plus"));
        Entries.submit(project, id);
        Entries.approve(project, id);
        final @NotNull String report = "/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM);
        assertFalse(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getList("tables[0].columns.name").contains(RETURN));
        given(Api.asAdmin()).body(Map.of("name", RETURN, "showInReports", true, "action", "none")).put("/projects/" + project + "/columns/" + Structure.columnId(project, RETURN))
                .then().statusCode(200);
        final @NotNull JsonPath shown = given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath();
        assertEquals(shown.getString("tables[0].rows[0].values[" + shown.getList("tables[0].columns.name").indexOf(RETURN) + "]"), "نعم");
    }

    @Test(description = "A contract payment with the toggle on counts against its contract below zero", testName = "6b731dfd-5320-44f4-9179-25f5def89be4", priority = 16)
    public void aContractPaymentWithTheToggleOnCountsAgainstItsContractBelowZero() {
        final @NotNull String project = Projects.approved();
        final @NotNull String itemId = Structure.itemId(project, Structure.ITEM);
        final @NotNull String key = toggle(project, "negate");
        final @NotNull List<String> ticked = Stream.concat(Structure.CONTRACT_COLUMNS.stream(), Stream.of(RETURN)).toList();
        final @NotNull String contract = given(Api.asAdmin()).body(Map.of("name", "شركة النخيل " + People.tag(), "columns", Structure.ticks(project, ticked), "isContract", true,
                "value", 10000)).post("/projects/" + project + "/items/" + itemId + "/tables").then().statusCode(201).extract().path("id");
        for (final @NotNull Map<String, Object> payment : List.of(Entries.paymentOf(project, itemId, contract, 1000), Entries.paymentOf(project, itemId, contract, 300))) {
            if (payment.get("amount").equals(300)) {
                payment.put("columnValues", Map.of(key, "true"));
            }
            final @NotNull String id = recorded(project, payment);
            Entries.submit(project, id);
            Entries.approve(project, id);
        }
        final @NotNull JsonPath stands = new JsonPath(given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().statusCode(200).extract().asString())
                .setRootPath("find { it.id == '" + contract + "' }");
        assertEquals(List.of(stands.getDouble("paid"), stands.getDouble("remaining")), List.of(700.0, 9300.0));
    }

    @Test(description = "A project file carries a columns action and a toggle on", testName = "e12f2454-b20d-4aed-b046-5e9112858690", priority = 17)
    public void aProjectFileCarriesAColumnsActionAndAToggleOn() {
        final @NotNull String from = Projects.approved();
        toggle(from, "negate");
        final @NotNull JsonPath exported = new JsonPath(given(Api.asAdmin()).get("/projects/" + from + "/project-file/json").then().statusCode(200).extract().asString());
        assertEquals(exported.getString("columns.find { it.name == '" + RETURN + "' }.action"), "negate");
        assertEquals(exported.getString("columns.find { it.name == '" + Structure.MOVEMENT_TYPE + "' }.action"), "negate");
        final @NotNull String to = Projects.started();
        final @NotNull String row = "{\"التاريخ\": \"" + Projects.today() + "\", \"الوصف\": \"\", \"الحساب\": \"" + Accounts.BANK + "\", \"المبلغ\": 100, \"" + RETURN + "\": \"%s\"}";
        final @NotNull String file = "{\"format\": \"redix.project\", \"version\": 5, \"accounts\": [{\"name\": \"" + Accounts.BANK + "\", \"type\": \"bank\"}], \"columns\": [{\"name\": \""
                + RETURN + "\", \"holds\": \"toggle\", \"showInReports\": false, \"action\": \"negate\"}], \"categories\": [{\"name\": \"العظم\", \"isRevenue\": false, \"items\": [{\"name\": \""
                + Structure.ITEM + "\", \"side\": \"expenses\", \"tables\": [{\"name\": \"" + Structure.ITEM + "\", \"columns\": [{\"name\": \"" + RETURN + "\"}], \"rows\": ["
                + row.formatted("نعم") + ", " + row.formatted("") + "]}]}]}]}";
        Files.upload(Api.asAdmin(), "/projects/" + to + "/project-file", "project.json", file.getBytes(StandardCharsets.UTF_8), "application/json").then().statusCode(200);
        assertEquals(actionOf(to, RETURN), "negate");
        final @NotNull List<Float> amounts = given(Api.asAdmin()).get("/projects/" + to + "/entries").then().statusCode(200).extract().jsonPath().getList("amount", Float.class);
        assertEquals(amounts.stream().sorted().toList(), List.of(-100f, 100f), "the row with «نعم» counts × −1, the row without it as typed");
    }
}
