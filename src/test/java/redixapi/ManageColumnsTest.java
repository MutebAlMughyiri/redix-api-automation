// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/** UC-013, redix-api #196: a project keeps one list of columns of its own, in one order, and each table ticks the ones it asks. */
public class ManageColumnsTest {
    private static final @NotNull String ACCOUNT = "الحساب";

    private static @NotNull Response send(final @NotNull String method, final @NotNull String path, final @NotNull Object body) {
        return given(Api.asAdmin()).body(body).request(method, path);
    }

    private static @NotNull Map<String, Object> column(final @NotNull String name, final @NotNull String holds) {
        return new HashMap<>(Map.of("name", name, "holds", holds, "showInReports", false));
    }

    private static @NotNull String columns(final @NotNull String projectId) {
        return "/projects/" + projectId + "/columns";
    }

    /** The address of the project's column named name. */
    private static @NotNull String columnOf(final @NotNull String projectId, final @NotNull String name) {
        return columns(projectId) + "/" + Structure.columnId(projectId, name);
    }

    /** Adds a list column named name with choices, ticked by no table, and answers its id. */
    private static @NotNull String addList(final @NotNull String projectId, final @NotNull String name, final @NotNull String... choices) {
        final @NotNull Map<String, Object> body = column(name, "list");
        body.put("choices", List.of(choices));
        return send("POST", columns(projectId), body).then().statusCode(201).extract().path("id");
    }

    private static @NotNull JsonPath columnNamed(final @NotNull String projectId, final @NotNull String name) {
        return Structure.columns(projectId).setRootPath("find { it.name == '" + name + "' }");
    }

    /** The id of the first table of the item named item. */
    private static @NotNull String tableOf(final @NotNull String projectId, final @NotNull String item) {
        return Structure.firstTableId(projectId, Structure.itemId(projectId, item));
    }

    /** Ticks the column columnId in the first table of the item named item. */
    private static void tick(final @NotNull String projectId, final @NotNull String item, final @NotNull String columnId, final boolean required) {
        Structure.tick(projectId, Structure.itemId(projectId, item), tableOf(projectId, item), columnId, required);
    }

    private static @NotNull Response draft(final @NotNull String projectId, final @NotNull String item, final @NotNull Map<String, Object> values) {
        final @NotNull String itemId = Structure.itemId(projectId, item);
        return Entries.draftIn(projectId, itemId, tableOf(projectId, item), values);
    }

    private static @NotNull String columnValuesOf(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/" + entryId).then().statusCode(200).extract().path("entry.columnValues");
    }

    @Test(description = "A column is added last renamed and removed", testName = "b9bd9b81-dc05-4c5d-afa1-4478a0db9c80", priority = 1, groups = "UC-013")
    public void aColumnIsAddedLastRenamedAndRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String weight = send("POST", columns(project), column("Weight", "number")).then().statusCode(201).extract().path("id");
        assertEquals(Structure.columns(project).getString("[-1].id"), weight);
        send("PUT", columns(project) + "/" + weight, Map.of("name", "Mass", "showInReports", true)).then().statusCode(200);
        assertEquals(columnNamed(project, "Mass").getString("id"), weight);
        assertTrue(columnNamed(project, "Mass").getBoolean("showInReports"));
        given(Api.asAdmin()).delete(columns(project) + "/" + weight).then().statusCode(200);
        assertFalse(Structure.columns(project).getList("id").contains(weight));
    }

    @Test(description = "A column says how many tables tick it and how many entries hold its value", testName = "34df6f25-214f-45f0-b802-7f4f80f53ae8", priority = 2, groups = "UC-013")
    public void aColumnSaysHowManyTablesTickItAndHowManyEntriesHoldItsValue() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, "Weight", "number", false);
        tick(project, "الخرسانة", Structure.columnId(project, "Weight"), false);
        draft(project, Structure.ITEM, Map.of(key, "12.5")).then().statusCode(201);
        final @NotNull String use = columnOf(project, "Weight") + "/use";
        given(Api.asAdmin()).get(use).then().statusCode(200).body("tables", equalTo(2)).body("entries", equalTo(1));
        given(Api.asAdmin()).get(use + "?tableId=" + tableOf(project, "الخرسانة")).then().statusCode(200).body("entries", equalTo(0));
    }

    @Test(description = "Unticking a column takes its values off that tables entries alone", testName = "418556c5-86e2-41c5-9357-e317915f966c", priority = 3, groups = "UC-013")
    public void untickingAColumnTakesItsValuesOffThatTablesEntriesAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, "Weight", "number", false);
        tick(project, "الخرسانة", Structure.columnId(project, "Weight"), false);
        final @NotNull String unticked = draft(project, Structure.ITEM, Map.of(key, "12.5")).then().statusCode(201).extract().path("id");
        final @NotNull String kept = draft(project, "الخرسانة", Map.of(key, "13.5")).then().statusCode(201).extract().path("id");
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        Structure.editTable(Api.asAdmin(), project, item, tableOf(project, Structure.ITEM), Map.of("name", Structure.ITEM, "columns", Structure.ticks(project, Structure.PURCHASE_COLUMNS)))
                .then().statusCode(200);
        assertFalse(columnValuesOf(project, unticked).contains("12.5"), "its value is still on the unticked table's entry");
        assertTrue(columnValuesOf(project, kept).contains("13.5"), "the other table's entry lost its value");
    }

    @Test(description = "A column needs a name of at most 100 characters that the project has not", testName = "6c6bf101-8fc9-403f-8838-48fa00ec3e46", priority = 5, groups = "UC-013")
    public void aColumnNeedsANameOfAtMost100CharactersThatTheProjectHasNot() {
        final @NotNull String project = Projects.approved();
        refusedAs(send("POST", columns(project), column("n".repeat(101), "text")), 400, "invalidName");
        refusedAs(send("POST", columns(project), column("  ", "text")), 400, "invalidName");
        refusedAs(send("POST", columns(project), column("العدد", "text")), 409, "columnNameTaken");
        refusedAs(send("PUT", columnOf(project, "العدد"), Map.of("name", "سعر الحبة", "showInReports", true)), 409, "columnNameTaken");
        send("POST", columns(project), column("n".repeat(100), "text")).then().statusCode(201);
    }

    @Test(description = "A list column gains choices keeps them in their order and is reordered", testName = "7f8c5ea8-2e5c-4200-a1ec-96c959e6c9b3", priority = 6, groups = "UC-013")
    public void aListColumnGainsChoicesKeepsThemInTheirOrderAndIsReordered() {
        final @NotNull String project = Projects.approved();
        final @NotNull String choices = columns(project) + "/" + addList(project, "Grade", "B", "A") + "/choices";
        send("POST", choices, Map.of("name", "C")).then().statusCode(200);
        refusedAs(send("POST", choices, Map.of("name", "C")), 409, "choiceNameTaken");
        refusedAs(send("POST", choices, Map.of("name", "n".repeat(101))), 400, "invalidName");
        assertEquals(columnNamed(project, "Grade").getList("choices.name"), List.of("B", "A", "C"));
        final @NotNull List<String> ids = new ArrayList<>(columnNamed(project, "Grade").getList("choices.id"));
        Collections.reverse(ids);
        send("POST", choices + "/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(columnNamed(project, "Grade").getList("choices.name"), List.of("C", "A", "B"));
        refusedAs(send("POST", choices + "/reorder", Map.of("ids", ids.subList(1, 3))), 400, "invalidOrder");
    }

    @Test(description = "An entry can hold the choice a list column gained", testName = "62455902-2ceb-4460-ac48-88bfb8357e5c", priority = 7, groups = "UC-013")
    public void anEntryCanHoldTheChoiceAListColumnGained() {
        final @NotNull String project = Projects.approved();
        final @NotNull String grade = addList(project, "Grade", "A");
        tick(project, Structure.ITEM, grade, false);
        send("POST", columns(project) + "/" + grade + "/choices", Map.of("name", "C")).then().statusCode(200);
        final @NotNull String gained = columnNamed(project, "Grade").getString("choices.find { it.name == 'C' }.id");
        final @NotNull String entry = draft(project, Structure.ITEM, Map.of(Structure.key(project, "Grade"), gained)).then().statusCode(201).extract().path("id");
        assertTrue(columnValuesOf(project, entry).contains(gained));
    }

    @Test(description = "A list column is added with its choices or nothing is and a blank choice is left out", testName = "02d3096b-8fc1-4a30-b7e6-4d4c8c5431bc", priority = 8, groups = "UC-013")
    public void aListColumnIsAddedWithItsChoicesOrNothingIsAndABlankChoiceIsLeftOut() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> floor = column("Floor", "list");
        floor.put("choices", List.of("Ground", "Ground"));
        refusedAs(send("POST", columns(project), floor), 409, "choiceNameTaken");
        floor.put("choices", List.of("Ground", "n".repeat(101)));
        refusedAs(send("POST", columns(project), floor), 400, "invalidName");
        final @NotNull Map<String, Object> taken = column("العدد", "list");
        taken.put("choices", List.of("Ground"));
        refusedAs(send("POST", columns(project), taken), 409, "columnNameTaken");
        assertFalse(Structure.columns(project).getList("name").contains("Floor"));
        floor.put("choices", List.of("Ground", " ", "First"));
        send("POST", columns(project), floor).then().statusCode(201);
        assertEquals(columnNamed(project, "Floor").getString("holds"), "list");
        assertEquals(columnNamed(project, "Floor").getList("choices.name"), List.of("Ground", "First"));
    }

    @Test(description = "A new column goes last in the projects one order", testName = "1559bf20-d83b-5382-8b0c-389c2e0ce8ae", priority = 29, groups = "UC-013")
    public void aNewColumnGoesLastInTheProjectsOneOrder() {
        final @NotNull String project = Projects.approved();
        Structure.newColumn(project, "Weight", "number");
        assertEquals(Structure.columns(project).getList("name").getLast(), "Weight");
        final @NotNull List<String> ids = new ArrayList<>(Structure.columns(project).getList("id"));
        Collections.reverse(ids);
        send("POST", columns(project) + "/reorder", Map.of("ids", ids)).then().statusCode(200);
        Structure.newColumn(project, "Length", "number");
        assertEquals(Structure.columns(project).getList("name").getLast(), "Length");
        assertEquals(Structure.columns(project).getList("id").subList(0, ids.size()), ids);
    }

    @Test(description = "An entry keeps the ID of the choice chosen and is refused its name", testName = "ba46916f-67d8-48f5-b0d8-c10867f4df18", priority = 9, groups = "UC-013")
    public void anEntryKeepsTheIdOfTheChoiceChosenAndIsRefusedItsName() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> returned = Structure.chosen(project, Structure.ENTRY_TYPE, "مرتجع");
        final @NotNull String entry = draft(project, Structure.ITEM, returned).then().statusCode(201).extract().path("id");
        final @NotNull String key = returned.keySet().iterator().next();
        assertTrue(columnValuesOf(project, entry).contains(returned.get(key).toString()));
        draft(project, Structure.ITEM, Map.of(key, "مرتجع")).then().statusCode(400).body("code", equalTo("invalidColumnValue")).body("columnKey", equalTo(key));
    }

    @Test(description = "A value that fits its column is kept", testName = "4521345b-3c37-4969-8774-f9e8406bb73c", priority = 10, groups = "UC-013")
    public void aValueThatFitsItsColumnIsKept() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, "Weight", "number", false);
        final @NotNull String entry = draft(project, Structure.ITEM, Map.of(key, "12.5")).then().statusCode(201).extract().path("id");
        assertTrue(columnValuesOf(project, entry).contains("12.5"));
        draft(project, Structure.ITEM, Map.of(key, "heavy")).then().statusCode(400).body("code", equalTo("invalidColumnValue")).body("columnKey", equalTo(key));
    }

    @Test(description = "Every column is removed but the four fixed ones", testName = "a54f7072-ecd9-4bf2-bdad-6205e64afd35", priority = 11, groups = "UC-013")
    public void everyColumnIsRemovedButTheFourFixedOnes() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String name : Structure.columns(project).<String>getList("name")) {
            if (!Structure.FIXED_COLUMNS.contains(name)) {
                given(Api.asAdmin()).delete(columnOf(project, name)).then().statusCode(200);
            }
        }
        for (final @NotNull String id : Structure.columns(project).<String>getList("id")) {
            refusedAs(given(Api.asAdmin()).delete(columns(project) + "/" + id), 409, "fixedColumn");
        }
        assertEquals(Structure.columns(project).getList("name"), Structure.FIXED_COLUMNS);
    }

    @Test(description = "The fixed columns are renamed and moved, and stay in the reports but the account", testName = "13d74bf6-3fc1-4c5a-9513-65757b0d25ec", priority = 12, groups = "UC-013")
    public void theFixedColumnsAreRenamedAndMovedAndStayInTheReportsButTheAccount() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String name : Structure.FIXED_COLUMNS.stream().filter(name -> !name.equals(ACCOUNT)).toList()) {
            final @NotNull String id = Structure.columnId(project, name);
            final @NotNull String holds = columnNamed(project, name).getString("holds");
            send("PUT", columns(project) + "/" + id, Map.of("name", "Renamed " + holds, "showInReports", true)).then().statusCode(200);
            refusedAs(send("PUT", columns(project) + "/" + id, Map.of("name", "Renamed " + holds, "showInReports", false)), 409, "fixedColumn");
            assertEquals(columnNamed(project, "Renamed " + holds).getString("holds"), holds);
            assertTrue(columnNamed(project, "Renamed " + holds).getBoolean("showInReports"));
        }
        final @NotNull List<String> ids = new ArrayList<>(Structure.columns(project).getList("id"));
        Collections.reverse(ids);
        send("POST", columns(project) + "/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(Structure.columns(project).getList("id"), ids);
    }

    @Test(description = "The account leaves the reports when unticked, and comes back when ticked", testName = "841610ba-3e01-44c5-9558-0f785f52e707", priority = 12, groups = "UC-013")
    public void theAccountLeavesTheReportsWhenUntickedAndComesBackWhenTicked() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = Structure.columnId(project, ACCOUNT);
        Entries.approved(project, Map.of());
        final @NotNull String report = "/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM);
        send("PUT", columns(project) + "/" + id, Map.of("name", ACCOUNT, "showInReports", false)).then().statusCode(200);
        assertFalse(columnNamed(project, ACCOUNT).getBoolean("showInReports"));
        assertFalse(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getList("tables[0].columns.name").contains(ACCOUNT));
        send("PUT", columns(project) + "/" + id, Map.of("name", ACCOUNT, "showInReports", true)).then().statusCode(200);
        assertTrue(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getList("tables[0].columns.name").contains(ACCOUNT));
    }

    @Test(description = "A column that is not a fixed one is renamed taken out of the reports and required by its table", testName = "3adc1c73-a051-468d-a33f-cb972109d299", priority = 13, groups = "UC-013")
    public void aColumnThatIsNotAFixedOneIsRenamedTakenOutOfTheReportsAndRequiredByItsTable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String supplier = Structure.columnId(project, "المورد");
        send("PUT", columns(project) + "/" + supplier, Map.of("name", "الشركة", "showInReports", false)).then().statusCode(200);
        assertEquals(columnNamed(project, "الشركة").getString("id"), supplier);
        assertFalse(columnNamed(project, "الشركة").getBoolean("showInReports"));
        tick(project, Structure.ITEM, supplier, true);
        assertTrue(Structure.tablesOf(project, Structure.itemId(project, Structure.ITEM)).getBoolean("[0].columns.find { it.columnId == '" + supplier + "' }.isRequired"));
        assertFalse(Structure.tablesOf(project, Structure.itemId(project, "الخرسانة")).getBoolean("[0].columns.find { it.columnId == '" + supplier + "' }.isRequired"));
    }

    @Test(description = "Every table requires the date the account and the amount and the description and the movement type where it says so", testName = "5c0e2a47-8d1b-4f39-a6e2-3b7d9c41f8a5", priority = 30, groups = "UC-013")
    public void everyTableRequiresTheDateTheAccountAndTheAmountAndTheDescriptionAndTheMovementTypeWhereItSaysSo() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String description = Structure.columnId(project, "الوصف");
        final @NotNull List<String> required = Structure.FIXED_COLUMNS.stream().filter(name -> !name.equals("الوصف")).map(name -> Structure.columnId(project, name)).toList();
        final @NotNull List<String> withMovement = new ArrayList<>(required);
        withMovement.add(1, Structure.columnId(project, Structure.MOVEMENT_TYPE));
        assertEquals(Structure.tablesOf(project, item).getList("[0].columns.findAll { it.isRequired }.columnId"), withMovement);
        final @NotNull List<Map<String, Object>> asked = new ArrayList<>();
        for (final @NotNull String id : Structure.tickedIds(project, Structure.PURCHASE_COLUMNS)) {
            asked.add(Map.of("columnId", id, "isRequired", id.equals(description)));
        }
        Structure.editTable(Api.asAdmin(), project, item, tableOf(project, Structure.ITEM), Map.of("name", Structure.ITEM, "columns", asked)).then().statusCode(200);
        final @NotNull List<String> withDescription = new ArrayList<>(required);
        withDescription.add(1, description);
        assertEquals(Structure.tablesOf(project, item).getList("[0].columns.findAll { it.isRequired }.columnId"), withDescription);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, item);
        body.put("description", "");
        body.put("submit", true);
        refusedAs(Entries.record(Api.asAdmin(), project, body), 400, "requiredColumnMissing");
    }

    @Test(description = "Removing a column takes it from every table and its values off every entry", testName = "51ed72a5-a22c-4965-8c2c-073057b44175", priority = 14, groups = "UC-013")
    public void removingAColumnTakesItFromEveryTableAndItsValuesOffEveryEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, "Weight", "number", false);
        final @NotNull String weight = Structure.columnId(project, "Weight");
        tick(project, "الخرسانة", weight, false);
        final @NotNull String first = draft(project, Structure.ITEM, Map.of(key, "12.5")).then().statusCode(201).extract().path("id");
        final @NotNull String second = draft(project, "الخرسانة", Map.of(key, "13.5")).then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).get(columns(project) + "/" + weight + "/use").then().statusCode(200).body("tables", equalTo(2)).body("entries", equalTo(2));
        given(Api.asAdmin()).delete(columns(project) + "/" + weight).then().statusCode(200);
        assertFalse(Structure.columns(project).getList("name").contains("Weight"));
        for (final @NotNull String item : List.of(Structure.ITEM, "الخرسانة")) {
            assertFalse(Structure.tablesOf(project, Structure.itemId(project, item)).getList("[0].columns.columnId").contains(weight), item);
        }
        assertFalse(columnValuesOf(project, first).contains("12.5") || columnValuesOf(project, second).contains("13.5"), "its value is still on an entry");
    }

    @Test(description = "A removed column can be removed or changed no more and its name is free again", testName = "79268d64-6b0d-4067-84bb-ff22ae064c2c", priority = 15, groups = "UC-013")
    public void aRemovedColumnCanBeRemovedOrChangedNoMoreAndItsNameIsFreeAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull String weight = Structure.newColumn(project, "Weight", "number");
        given(Api.asAdmin()).delete(columns(project) + "/" + weight).then().statusCode(200);
        given(Api.asAdmin()).delete(columns(project) + "/" + weight).then().statusCode(404);
        given(Api.asAdmin()).get(columns(project) + "/" + weight + "/use").then().statusCode(404);
        send("PUT", columns(project) + "/" + weight, Map.of("name", "Weight", "showInReports", false)).then().statusCode(404);
        send("POST", columns(project), column("Weight", "text")).then().statusCode(201);
    }

    @Test(description = "What a column holds never changes", testName = "8a365586-0b2d-498d-8bd9-c42560b35262", priority = 16, groups = "UC-013")
    public void whatAColumnHoldsNeverChanges() {
        final @NotNull String project = Projects.approved();
        Structure.newColumn(project, "Weight", "number");
        send("PUT", columnOf(project, "Weight"), column("Weight", "text")).then().statusCode(200);
        assertEquals(columnNamed(project, "Weight").getString("holds"), "number");
    }

    @Test(description = "An order must name every column of the project exactly once", testName = "9c6a08e1-1937-4b61-86e3-e291e8439902", priority = 17, groups = "UC-013")
    public void anOrderMustNameEveryColumnOfTheProjectExactlyOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = Structure.columns(project).getList("id");
        refusedAs(send("POST", columns(project) + "/reorder", Map.of("ids", ids.subList(1, ids.size()))), 400, "invalidOrder");
        final @NotNull List<String> twice = new ArrayList<>(ids);
        twice.add(ids.getFirst());
        refusedAs(send("POST", columns(project) + "/reorder", Map.of("ids", twice)), 400, "invalidOrder");
        assertEquals(Structure.columns(project).getList("id"), ids);
    }

    @Test(description = "Everyone with access reads the columns and only whoever holds a column permission changes them", testName = "8c3f63cf-3860-44e1-a28f-1b70784dc02a", priority = 18, groups = "UC-013")
    public void everyoneWithAccessReadsTheColumnsAndOnlyWhoeverHoldsAColumnPermissionChangesThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person reader = People.in(project);
        given(reader.asked()).get(columns(project)).then().statusCode(200).body("size()", equalTo(Structure.columns(project).getList("id").size()));
        given(reader.asked()).body(column("Weight", "number")).post(columns(project)).then().statusCode(403);
        given(reader.asked()).body(Map.of("name", "C")).post(columnOf(project, Structure.ENTRY_TYPE) + "/choices").then().statusCode(403);
        given(reader.asked()).delete(columnOf(project, "العدد")).then().statusCode(403);
        given(reader.asked()).get(columnOf(project, "العدد") + "/use").then().statusCode(403);
        given(People.in(project, "addColumns").asked()).body(column("Weight", "number")).post(columns(project)).then().statusCode(201);
    }

    @Test(description = "A route of one project never reaches anothers columns", testName = "8ffd3d9d-a9fe-4929-a8c2-863b9327b08d", priority = 19, groups = "UC-013")
    public void aRouteOfOneProjectNeverReachesAnothersColumns() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirs = columns(project) + "/" + Structure.columnId(other, "العدد");
        given(Api.asAdmin()).get(theirs + "/use").then().statusCode(404);
        given(Api.asAdmin()).delete(theirs).then().statusCode(404);
        send("PUT", theirs, Map.of("name", "Taken", "showInReports", false)).then().statusCode(404);
        send("POST", columns(project) + "/" + Structure.columnId(other, Structure.ENTRY_TYPE) + "/choices", Map.of("name", "Taken")).then().statusCode(404);
        assertTrue(Structure.columns(other).getList("name").contains("العدد"));
        assertFalse(columnNamed(other, Structure.ENTRY_TYPE).getList("choices.name").contains("Taken"));
    }

    @Test(description = "A finished project refuses every change of its columns and stays readable", testName = "e1dcb412-fa4a-42f9-8bcd-8f2dc0041094", priority = 20, groups = "UC-013")
    public void aFinishedProjectRefusesEveryChangeOfItsColumnsAndStaysReadable() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = Structure.columns(project).getList("id");
        Projects.close(project);
        refusedAs(send("POST", columns(project), column("Weight", "number")), 409, "projectFinished");
        refusedAs(send("POST", columns(project) + "/reorder", Map.of("ids", ids)), 409, "projectFinished");
        refusedAs(send("PUT", columnOf(project, "العدد"), Map.of("name", "Count", "showInReports", true)), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).delete(columnOf(project, "العدد")), 409, "projectFinished");
        assertEquals(Structure.columns(project).getList("id"), ids);
    }

    @Test(description = "Two tables of one item each ask the columns they tick and no other", testName = "9dec5f14-e4c9-4fb0-a67b-ee0308de1472", priority = 21, groups = "UC-013")
    public void twoTablesOfOneItemEachAskTheColumnsTheyTickAndNoOther() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String other = Structure.addTable(project, item, "Other");
        final @NotNull String key = Structure.addColumn(project, item, other, "Truck number", "text", false);
        Entries.draftIn(project, item, other, Map.of(key, "7")).then().statusCode(201);
        refusedAs(Entries.draftIn(project, item, tableOf(project, Structure.ITEM), Map.of(key, "7")), 400, "unknownColumn");
    }

    @Test(description = "The project has one column of each fact of the entry and any number of values", testName = "c9d848c5-af56-4b69-8068-6a7211a21a15", priority = 22, groups = "UC-013")
    public void theProjectHasOneColumnOfEachFactOfTheEntryAndAnyNumberOfValues() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String fact : List.of("entryDate", "movement", "account", "entryAmount", "description", "supplier", "paymentMethod", "file", "agreement")) {
            refusedAs(send("POST", columns(project), column("Second " + fact, fact)), 409, "holdsTaken");
        }
        for (final @NotNull String value : List.of("text", "number", "money", "date")) {
            send("POST", columns(project), column("First " + value, value)).then().statusCode(201);
            send("POST", columns(project), column("Second " + value, value)).then().statusCode(201);
        }
        refusedAs(send("POST", columns(project), column("Flag", "yesNo")), 400, "badRequest");
        given(Api.asAdmin()).delete(columnOf(project, "المورد")).then().statusCode(200);
        send("POST", columns(project), column("الشركة", "supplier")).then().statusCode(201);
    }

    @Test(description = "What an entry keeps in its own place stays on it when its column is removed", testName = "dc0871b3-f3ec-40f6-aab2-ecd432ac8de2", priority = 23, groups = "UC-013")
    public void whatAnEntryKeepsInItsOwnPlaceStaysOnItWhenItsColumnIsRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = draft(project, Structure.ITEM, Map.of()).then().statusCode(201).extract().path("id");
        final @NotNull String method = given(Api.asAdmin()).get("/projects/" + project + "/entries/" + entry).then().statusCode(200).extract().path("entry.paymentMethodId");
        given(Api.asAdmin()).delete(columnOf(project, "طريقة الدفع")).then().statusCode(200);
        given(Api.asAdmin()).get("/projects/" + project + "/entries/" + entry).then().statusCode(200).body("entry.paymentMethodId", equalTo(method));
    }

    @Test(description = "Every table asks the account and an entry is not sent without it", testName = "76b8290a-be35-4678-af67-68e5dad17fe8", priority = 24, groups = "UC-013")
    public void everyTableAsksTheAccountAndAnEntryIsNotSentWithoutIt() {
        final @NotNull String project = Projects.approved();
        refusedAs(given(Api.asAdmin()).delete(columnOf(project, "الحساب")), 409, "fixedColumn");
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        body.remove("accountId");
        body.put("submit", true);
        refusedAs(Entries.record(Api.asAdmin(), project, body), 400, "requiredColumnMissing");
        body.put("submit", false);
        Entries.record(Api.asAdmin(), project, body).then().statusCode(201);
    }

    @Test(description = "A choices name is taken once in its column and free in another", testName = "8df9c399-daa9-44c1-a16b-9eb32907719e", priority = 25, groups = "UC-013")
    public void aChoicesNameIsTakenOnceInItsColumnAndFreeInAnother() {
        final @NotNull String project = Projects.approved();
        final @NotNull String grade = addList(project, "Grade", "A", "B");
        addList(project, "Class", "A");
        final @NotNull String second = columns(project) + "/" + grade + "/choices/" + columnNamed(project, "Grade").getString("choices[1].id");
        refusedAs(send("PUT", second, Map.of("name", "A", "isOffered", true)), 409, "choiceNameTaken");
        refusedAs(send("POST", columns(project) + "/" + Structure.columnId(project, "العدد") + "/choices", Map.of("name", "A")), 400, "invalidHolds");
        assertEquals(columnNamed(project, "Grade").getList("choices.name"), List.of("A", "B"));
        assertEquals(columnNamed(project, "Class").getList("choices.name"), List.of("A"));
    }

    @Test(description = "A choice is renamed stopped and offered again and never deleted", testName = "06bb0fd9-16ad-4c2f-a494-1adc4902d9e5", priority = 26, groups = "UC-013")
    public void aChoiceIsRenamedStoppedAndOfferedAgainAndNeverDeleted() {
        final @NotNull String project = Projects.approved();
        final @NotNull String grade = addList(project, "Grade", "A", "B");
        final @NotNull String choice = columns(project) + "/" + grade + "/choices/" + columnNamed(project, "Grade").getString("choices[0].id");
        send("PUT", choice, Map.of("name", "First", "isOffered", false)).then().statusCode(200);
        assertEquals(columnNamed(project, "Grade").getList("choices.collect { it.name + ' ' + it.isOffered }"), List.of("First false", "B true"));
        send("PUT", choice, Map.of("name", "First", "isOffered", true)).then().statusCode(200);
        given(Api.asAdmin()).delete(choice).then().statusCode(405);
        assertEquals(columnNamed(project, "Grade").getList("choices.collect { it.name + ' ' + it.isOffered }"), List.of("First true", "B true"));
    }

    @Test(description = "A choice of a list moves no amount", testName = "cd61c921-df42-4fb4-954c-232c71686db8", priority = 27, groups = "UC-013")
    public void aChoiceOfAListMovesNoAmount() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String choice : List.of("شراء", "مرتجع")) {
            draft(project, Structure.ITEM, Structure.chosen(project, Structure.ENTRY_TYPE, choice)).then().statusCode(201).body("amount", equalTo(200f));
        }
        assertFalse(columnNamed(project, Structure.ENTRY_TYPE).getMap("choices[0]").containsKey("sign"));
    }

    @Test(description = "Every change of a column and a choice is in the history", testName = "a0e14822-b4f2-465e-be3d-24dfa11bfafb", priority = 28, groups = "UC-013")
    public void everyChangeOfAColumnAndAChoiceIsInTheHistory() {
        final @NotNull String project = Projects.approved();
        final @NotNull String grade = addList(project, "Grade", "A");
        send("POST", columns(project) + "/" + grade + "/choices", Map.of("name", "B")).then().statusCode(200);
        Structure.newColumn(project, "Weight", "number");
        final @NotNull List<String> said = History.said(Api.asAdmin(), project, "?area=structure");
        for (final @NotNull String name : List.of("Grade", "B", "Weight")) {
            assertTrue(said.stream().anyMatch(line -> line.startsWith("created ") && line.endsWith(" " + name)), name + " is not in " + said.subList(0, Math.min(8, said.size())));
        }
    }

    @Test(description = "A new table is offered the columns the last table of an item of its side ticks", testName = "e8a3f1c6-2b74-4d95-9c0e-71d5a4b8f203", priority = 31, groups = "UC-012")
    public void aNewTableIsOfferedTheColumnsTheLastTableOfAnItemOfItsSideTicks() {
        final @NotNull String project = Projects.started();
        final @NotNull String fixed = "/projects/" + project + "/items/";
        final @NotNull String first = Structure.addItem(Api.asAdmin(), project, "", "Plumbing", "expenses", List.of()).then().statusCode(201).extract().path("id");
        assertEquals(given(Api.asAdmin()).get(fixed + first + "/tables/new").then().statusCode(200).extract().jsonPath().getList("columns"), List.of());
        final @NotNull String weight = Structure.newColumn(project, "Weight", "number");
        final @NotNull List<Map<String, Object>> ticked = List.of(Map.of("columnId", weight, "isRequired", true));
        Structure.addItem(Api.asAdmin(), project, "", "Steel", "expenses", List.of(Map.of("name", "Bars", "columns", ticked))).then().statusCode(201);
        final @NotNull JsonPath offered = given(Api.asAdmin()).get(fixed + first + "/tables/new").then().statusCode(200).extract().jsonPath();
        assertTrue(offered.getList("columns.columnId").contains(weight), offered.prettify());
        assertTrue(offered.getBoolean("columns.find { it.columnId == '" + weight + "' }.isRequired"));
        final @NotNull String revenue = Structure.addItem(Api.asAdmin(), project, "", "Rent", "revenue", List.of()).then().statusCode(201).extract().path("id");
        assertEquals(given(Api.asAdmin()).get(fixed + revenue + "/tables/new").then().statusCode(200).extract().jsonPath().getList("columns"), List.of());
    }

    @Test(description = "A contract added on its own ticks the columns of the last contract", testName = "4b9d7e21-c3a8-4f50-8d16-a2e9f05c7b38", priority = 32, groups = "UC-020")
    public void aContractAddedOnItsOwnTicksTheColumnsOfTheLastContract() {
        final @NotNull String project = Projects.approved();
        final @NotNull String stage = Structure.newColumn(project, "Stage", "text");
        final @NotNull List<Map<String, Object>> ticked = new ArrayList<>(Structure.ticks(project, Structure.CONTRACT_COLUMNS));
        ticked.add(Map.of("columnId", stage, "isRequired", false));
        Structure.addItem(Api.asAdmin(), project, "", "Guarding", "expenses", List.of(Map.of("name", "Guard Co", "columns", ticked, "isContract", true, "value",
                5000))).then().statusCode(201);
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        given(Api.asAdmin()).body(Map.of("itemId", item, "name", "Contractor Co", "value", 10000)).post("/projects/" + project + "/contracts").then().statusCode(200);
        assertTrue(Structure.tablesOf(project, item).getList("find { it.kind == 'contract' }.columns.columnId").contains(stage));
    }

    @Test(description = "An items report shows its columns in the projects one order once it is changed", testName = "94805b19-f8a9-4f03-8224-09effbefd920", priority = 33, groups = "UC-013")
    public void anItemsReportShowsItsColumnsInTheProjectsOneOrderOnceItIsChanged() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of());
        final @NotNull List<String> ids = new ArrayList<>(Structure.columns(project).getList("id"));
        Collections.reverse(ids);
        send("POST", columns(project) + "/reorder", Map.of("ids", ids)).then().statusCode(200);
        final @NotNull List<String> order = Structure.columns(project).getList("name");
        final @NotNull List<String> shown = given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM)).then().statusCode(200)
                .extract().jsonPath().getList("tables[0].columns.name");
        assertEquals(shown, order.stream().filter(shown::contains).toList());
    }

    @Test(description = "A text column keeps quotes, backslashes and control letters as sent, and column values that are no object are refused", testName = "32883ef9-9162-46d0-8f14-1cab60f4f048",
            priority = 34, groups = "UC-013")
    public void aTextColumnKeepsQuotesBackslashesAndControlLettersAsSentAndColumnValuesThatAreNoObjectAreRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, "Note", "text", false);
        final @NotNull String sent = "a \"quoted\" \\ path\b\f\n\r\t\u0001 end";
        final @NotNull String entry = draft(project, Structure.ITEM, Map.of(key, sent)).then().statusCode(201).extract().path("id");
        assertEquals(JsonPath.from(columnValuesOf(project, entry)).getString("'" + key + "'"), sent);
        final @NotNull Map<String, Object> listed = Entries.purchaseInto(project, Structure.itemId(project, Structure.ITEM), tableOf(project, Structure.ITEM), Map.of());
        listed.put("columnValues", List.of(sent));
        Entries.record(Api.asAdmin(), project, listed).then().statusCode(400);
    }

    @Test(description = "A column renamed to nothing is refused, and a choice it has none of is not found", testName = "42960d5c-e96a-4c48-b919-a67ae76e1e3b", priority = 35, groups = "UC-013")
    public void aColumnRenamedToNothingIsRefusedAndAChoiceItHasNoneOfIsNotFound() {
        final @NotNull String columns = "/projects/" + Projects.approved() + "/columns";
        final @NotNull String name = "Grade " + People.tag();
        final @NotNull String grade = given(Api.asAdmin()).body(Map.of("name", name, "holds", "list", "showInReports", false, "choices", List.of("A"))).post(columns).then()
                .statusCode(201).extract().path("id");
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "  ", "showInReports", false)).put(columns + "/" + grade), 400, "invalidName");
        given(Api.asAdmin()).body(Map.of("name", "B")).put(columns + "/" + grade + "/choices/" + UUID.randomUUID()).then().statusCode(404);
        assertTrue(given(Api.asAdmin()).get(columns).then().statusCode(200).extract().jsonPath().getList("name").contains(name));
    }

    @Test(description = "A table requiring the supplier and the file refuses an entry missing either, and takes one giving both", testName = "885177ce-a8cd-4841-bf70-05b539852f27", priority = 36, groups = "UC-013")
    public void aTableRequiringTheSupplierAndTheFileRefusesAnEntryMissingEitherAndTakesOneGivingBoth() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull List<String> required = List.of(Structure.columnId(project, "المورد"), Structure.columnId(project, "المرفق"));
        final @NotNull List<Map<String, Object>> asked = new ArrayList<>();
        for (final @NotNull String id : Structure.tickedIds(project, Structure.PURCHASE_COLUMNS)) {
            asked.add(Map.of("columnId", id, "isRequired", required.contains(id)));
        }
        Structure.editTable(Api.asAdmin(), project, item, tableOf(project, Structure.ITEM), Map.of("name", Structure.ITEM, "columns", asked)).then().statusCode(200);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, item);
        body.put("submit", true);
        refusedAs(Entries.record(Api.asAdmin(), project, body), 400, "requiredColumnMissing");
        body.put("supplierId", Suppliers.add(project, "شركة النخيل"));
        refusedAs(Entries.record(Api.asAdmin(), project, body), 400, "requiredColumnMissing");
        body.put("attachmentId", Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "invoice.png", Files.png(2048), "image/png").then().statusCode(201)
                .extract().<String>path("id"));
        Entries.record(Api.asAdmin(), project, body).then().statusCode(201);
    }

    @Test(description = "A project waiting for approval takes no column and approval gives it the starting columns", testName = "182058d3-a52d-438c-847d-b51f66909915", priority = 37, groups = "UC-013")
    public void aProjectWaitingForApprovalTakesNoColumnAndApprovalGivesItTheStartingColumns() {
        final @NotNull String project = Projects.start(Api.asAdmin(), Projects.start("Waiting " + UUID.randomUUID().toString().substring(0, 8), List.of("A1")).build()).then()
                .statusCode(201).extract().path("id");
        send("POST", columns(project), column("Day", "entryDate")).then().statusCode(403);
        Projects.approve(project);
        assertEquals(given(Api.asAdmin()).get(columns(project)).then().statusCode(200).extract().path("name"), List.of("التاريخ", "الوصف", "نوع الحركة", "الحساب", "المبلغ"));
    }

    @Test(description = "A column that is no list given choices keeps none", testName = "94e6a34b-02cf-4a7a-bb80-da791282c0b1", priority = 38, groups = "UC-013")
    public void aColumnThatIsNoListGivenChoicesKeepsNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = column("Size", "text");
        body.put("choices", List.of("S", "M"));
        send("POST", columns(project), body).then().statusCode(201);
        assertEquals(columnNamed(project, "Size").getList("choices"), List.of());
    }
}
