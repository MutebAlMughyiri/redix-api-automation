// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;

public class ManageColumnSetsAndListsTest {
    private static @NotNull Response send(final @NotNull String method, final @NotNull String path, final @NotNull Object body) {
        return given(Api.asAdmin()).body(body).request(method, path);
    }

    private static @NotNull Map<String, Object> column(final @NotNull String name, final @NotNull String holds) {
        return new HashMap<>(Map.of("name", name, "holds", holds, "isRequired", false, "showInReports", false));
    }

    private static @NotNull String sets(final @NotNull String projectId) {
        return "/projects/" + projectId + "/column-sets";
    }

    private static @NotNull String lists(final @NotNull String projectId) {
        return "/projects/" + projectId + "/lists";
    }

    /** The address of the columns of the purchases' set. */
    private static @NotNull String purchases(final @NotNull String projectId) {
        return Structure.columnsOf(projectId, Structure.PURCHASES_SET);
    }

    private static @NotNull List<String> names(final @NotNull String projectId, final @NotNull String set) {
        return Structure.columns(projectId, set).getList("name");
    }

    /** The id of the column named name of the purchases' set. */
    private static @NotNull String columnId(final @NotNull String projectId, final @NotNull String name) {
        return Structure.columns(projectId, Structure.PURCHASES_SET).getString("find { it.name == '" + name + "' }.id");
    }

    /** Adds a list with choices, none giving a sign, and answers its id. */
    private static @NotNull String addList(final @NotNull String projectId, final @NotNull String name, final @NotNull String... choices) {
        final @NotNull String list = send("POST", lists(projectId), Map.of("name", name)).then().statusCode(201).extract().path("id");
        for (final @NotNull String choice : choices) {
            send("POST", lists(projectId) + "/" + list + "/choices", Map.of("name", choice, "sign", "none")).then().statusCode(200);
        }
        return list;
    }

    private static @NotNull JsonPath listOf(final @NotNull String projectId, final @NotNull String listId) {
        return new JsonPath(given(Api.asAdmin()).get(lists(projectId)).then().statusCode(200).extract().asString()).setRootPath("find { it.id == '" + listId + "' }");
    }

    /** Adds a column of the list named name to the purchases' set, and answers its key. */
    private static @NotNull String addListColumn(final @NotNull String projectId, final @NotNull String name, final @NotNull String listId) {
        final @NotNull Map<String, Object> body = column(name, "list");
        body.put("listId", listId);
        send("POST", purchases(projectId), body).then().statusCode(200);
        return Structure.key(projectId, Structure.PURCHASES_SET, name);
    }

    private static @NotNull Response draft(final @NotNull String projectId, final @NotNull String item, final @NotNull Map<String, Object> values) {
        final @NotNull String itemId = Structure.itemId(projectId, item);
        return Entries.draftIn(projectId, itemId, Structure.tablesOf(projectId, itemId).getString("find { it.kind == 'table' }.id"), values);
    }

    private static @NotNull String columnValuesOf(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/" + entryId).then().statusCode(200).extract().path("entry.columnValues");
    }

    private static void refusedAs(final @NotNull Response answer, final int status, final @NotNull String code) {
        answer.then().statusCode(status).body("code", equalTo(code));
    }

    @Test(description = "A new set holds the date and the amount and is renamed and deleted while no table uses it", testName = "b9bd9b81-dc05-4c5d-afa1-4478a0db9c80", priority = 1)
    public void aNewSetHoldsTheDateAndTheAmountAndIsRenamedAndDeletedWhileNoTableUsesIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull String set = send("POST", sets(project), Map.of("name", "Site work")).then().statusCode(201).extract().path("id");
        assertEquals(Structure.columns(project, "Site work").getList("holds"), List.of("entryDate", "entryAmount"));
        refusedAs(send("POST", sets(project), Map.of("name", "Site work")), 409, "setNameTaken");
        refusedAs(send("POST", sets(project), Map.of("name", " ")), 400, "invalidName");
        send("PUT", sets(project) + "/" + set, Map.of("name", "Field work")).then().statusCode(200);
        given(Api.asAdmin()).delete(sets(project) + "/" + set).then().statusCode(200);
        refusedAs(given(Api.asAdmin()).delete(sets(project) + "/" + Structure.setId(project, Structure.PURCHASES_SET)), 409, "setInUse");
        assertFalse(given(Api.asAdmin()).get(sets(project)).then().extract().jsonPath().getList("name").contains("Field work"));
    }

    @Test(description = "A set says how many columns it has how many tables use it and the sides it is offered first", testName = "34df6f25-214f-45f0-b802-7f4f80f53ae8", priority = 2)
    public void aSetSaysHowManyColumnsItHasHowManyTablesUseItAndTheSidesItIsOfferedFirst() {
        final @NotNull String project = Projects.approved();
        final @NotNull JsonPath listed = new JsonPath(given(Api.asAdmin()).get(sets(project)).then().statusCode(200).extract().asString())
                .setRootPath("find { it.name == '" + Structure.PURCHASES_SET + "' }");
        assertEquals(listed.getInt("columns"), 10);
        assertEquals(listed.getInt("tables"), Structure.of(project).getList("collectMany { it.items }.collectMany { it.tables }.findAll { it.setId == '" + Structure.setId(project, Structure.PURCHASES_SET) + "' }").size());
        assertEquals(listed.getList("forTables"), List.of("expenses"));
    }

    @Test(description = "A change to a set reaches every item using it and no other", testName = "418556c5-86e2-41c5-9357-e317915f966c", priority = 3)
    public void aChangeToASetReachesEveryItemUsingItAndNoOther() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, Structure.PURCHASES_SET, "Truck number", "text", false);
        for (final @NotNull String item : List.of(Structure.ITEM, "الخرسانة")) {
            draft(project, item, Map.of(key, "7")).then().statusCode(201);
        }
        assertFalse(names(project, Structure.PAYMENTS_SET).contains("Truck number"));
        assertFalse(names(project, Structure.REVENUE_SET).contains("Truck number"));
    }

    @Test(description = "A table given its own columns takes a copy of its set under its own name and no other table changes", testName = "c2053866-7091-48d1-be0e-7d982c92d34e", priority = 4)
    public void aTableGivenItsOwnColumnsTakesACopyOfItsSetUnderItsOwnNameAndNoOtherTableChanges() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        send("POST", "/projects/" + project + "/items/" + item + "/tables/" + Structure.tablesOf(project, item).getString("[0].id") + "/own-columns", Map.of()).then().statusCode(200);
        final @NotNull String own = Structure.tablesOf(project, item).getString("[0].setId");
        assertEquals(own, Structure.setId(project, Structure.ITEM), "a set named as the table");
        assertEquals(names(project, Structure.ITEM), names(project, Structure.PURCHASES_SET));
        Structure.addColumn(project, Structure.ITEM, "Truck number", "text", false);
        assertFalse(names(project, Structure.PURCHASES_SET).contains("Truck number"));
        assertEquals(Structure.tablesOf(project, Structure.itemId(project, "الخرسانة")).getString("[0].setId"), Structure.setId(project, Structure.PURCHASES_SET));
    }

    @Test(description = "A column needs a name of at most 100 characters that its set has not", testName = "6c6bf101-8fc9-403f-8838-48fa00ec3e46", priority = 5)
    public void aColumnNeedsANameOfAtMost100CharactersThatItsSetHasNot() {
        final @NotNull String project = Projects.approved();
        refusedAs(send("POST", purchases(project), column("n".repeat(101), "text")), 400, "invalidName");
        refusedAs(send("POST", purchases(project), column("  ", "text")), 400, "invalidName");
        refusedAs(send("POST", purchases(project), column("العدد", "text")), 409, "columnNameTaken");
        send("POST", purchases(project), column("n".repeat(100), "text")).then().statusCode(200);
    }

    @Test(description = "A list gains choices keeps its own in their order and is reordered", testName = "7f8c5ea8-2e5c-4200-a1ec-96c959e6c9b3", priority = 6)
    public void aListGainsChoicesKeepsItsOwnInTheirOrderAndIsReordered() {
        final @NotNull String project = Projects.approved();
        final @NotNull String list = addList(project, "Grade", "B", "A");
        final @NotNull String choices = lists(project) + "/" + list + "/choices";
        send("POST", choices, Map.of("name", "C", "sign", "none")).then().statusCode(200);
        refusedAs(send("POST", choices, Map.of("name", "C", "sign", "none")), 409, "choiceNameTaken");
        refusedAs(send("POST", choices, Map.of("name", "n".repeat(101), "sign", "none")), 400, "invalidName");
        assertEquals(listOf(project, list).getList("choices.name"), List.of("B", "A", "C"));
        final @NotNull List<String> ids = new ArrayList<>(listOf(project, list).getList("choices.id"));
        Collections.reverse(ids);
        send("POST", choices + "/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(listOf(project, list).getList("choices.name"), List.of("C", "A", "B"));
        refusedAs(send("POST", choices + "/reorder", Map.of("ids", ids.subList(1, 3))), 400, "invalidOrder");
    }

    @Test(description = "An entry can hold the choice a list gained", testName = "62455902-2ceb-4460-ac48-88bfb8357e5c", priority = 7)
    public void anEntryCanHoldTheChoiceAListGained() {
        final @NotNull String project = Projects.approved();
        final @NotNull String list = addList(project, "Grade", "A");
        final @NotNull String key = addListColumn(project, "Grade", list);
        send("POST", lists(project) + "/" + list + "/choices", Map.of("name", "C", "sign", "none")).then().statusCode(200);
        final @NotNull String gained = listOf(project, list).getString("choices.find { it.name == 'C' }.id");
        final @NotNull String entry = draft(project, Structure.ITEM, Map.of(key, gained)).then().statusCode(201).extract().path("id");
        assertTrue(columnValuesOf(project, entry).contains(gained));
    }

    @Test(description = "A set takes one list whose choices give a sign so the amounts direction has one answer", testName = "02d3096b-8fc1-4a30-b7e6-4d4c8c5431bc", priority = 8)
    public void aSetTakesOneListWhoseChoicesGiveASignSoTheAmountsDirectionHasOneAnswer() {
        final @NotNull String project = Projects.approved();
        final @NotNull String list = addList(project, "Direction", "In");
        send("PUT", lists(project) + "/" + list + "/choices/" + listOf(project, list).getString("choices[0].id"), Map.of("name", "In", "sign", "plus", "isOffered", true)).then()
                .statusCode(200);
        final @NotNull Map<String, Object> signed = column("Direction", "list");
        signed.put("listId", list);
        refusedAs(send("POST", purchases(project), signed), 400, "signedListExists");
        final @NotNull String grade = addList(project, "Grade", "A");
        addListColumn(project, "Grade", grade);
        refusedAs(send("POST", lists(project) + "/" + grade + "/choices", Map.of("name", "Out", "sign", "minus")), 400, "signedListExists");
    }

    @Test(description = "An entry keeps the ID of the choice chosen and is refused its name", testName = "ba46916f-67d8-48f5-b0d8-c10867f4df18", priority = 9)
    public void anEntryKeepsTheIdOfTheChoiceChosenAndIsRefusedItsName() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> returned = Structure.chosen(project, Structure.PURCHASES_SET, Structure.ENTRY_TYPE, "مرتجع");
        final @NotNull String entry = draft(project, Structure.ITEM, returned).then().statusCode(201).extract().path("id");
        final @NotNull String key = returned.keySet().iterator().next();
        assertTrue(columnValuesOf(project, entry).contains(returned.get(key).toString()));
        draft(project, Structure.ITEM, Map.of(key, "مرتجع")).then().statusCode(400).body("code", equalTo("invalidColumnValue")).body("columnKey", equalTo(key));
    }

    @Test(description = "A value that fits its column is kept", testName = "4521345b-3c37-4969-8774-f9e8406bb73c", priority = 10)
    public void aValueThatFitsItsColumnIsKept() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, Structure.PURCHASES_SET, "Weight", "number", false);
        final @NotNull String entry = draft(project, Structure.ITEM, Map.of(key, "12.5")).then().statusCode(201).extract().path("id");
        assertTrue(columnValuesOf(project, entry).contains("12.5"));
        draft(project, Structure.ITEM, Map.of(key, "heavy")).then().statusCode(400).body("code", equalTo("invalidColumnValue")).body("columnKey", equalTo(key));
    }

    @Test(description = "Every column is removed but the date and the amount", testName = "a54f7072-ecd9-4bf2-bdad-6205e64afd35", priority = 11)
    public void everyColumnIsRemovedButTheDateAndTheAmount() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String id : Structure.columns(project, Structure.PURCHASES_SET).<String>getList("findAll { !(it.holds in ['entryDate', 'entryAmount']) }.id")) {
            given(Api.asAdmin()).delete(purchases(project) + "/" + id).then().statusCode(200);
        }
        for (final @NotNull String id : Structure.columns(project, Structure.PURCHASES_SET).<String>getList("id")) {
            refusedAs(given(Api.asAdmin()).delete(purchases(project) + "/" + id), 409, "fixedColumn");
        }
        assertEquals(Structure.columns(project, Structure.PURCHASES_SET).getList("holds"), List.of("entryDate", "entryAmount"));
    }

    @Test(description = "The date and the amount are renamed and moved and change nothing else", testName = "13d74bf6-3fc1-4c5a-9513-65757b0d25ec", priority = 12)
    public void theDateAndTheAmountAreRenamedAndMovedAndChangeNothingElse() {
        final @NotNull String project = Projects.approved();
        final @NotNull String date = columnId(project, "التاريخ");
        send("PUT", purchases(project) + "/" + date, Map.of("name", "اليوم", "isRequired", true, "showInReports", true)).then().statusCode(200);
        refusedAs(send("PUT", purchases(project) + "/" + date, Map.of("name", "اليوم", "isRequired", false, "showInReports", true)), 409, "fixedColumn");
        refusedAs(send("PUT", purchases(project) + "/" + date, Map.of("name", "اليوم", "isRequired", true, "showInReports", false)), 409, "fixedColumn");
        final @NotNull List<String> ids = new ArrayList<>(Structure.columns(project, Structure.PURCHASES_SET).getList("id"));
        Collections.reverse(ids);
        send("POST", purchases(project) + "/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(Structure.columns(project, Structure.PURCHASES_SET).getList("id"), ids);
        assertEquals(Structure.columns(project, Structure.PURCHASES_SET).getString("find { it.id == '" + date + "' }.holds"), "entryDate");
    }

    @Test(description = "A column that is not the date or the amount changes what entry asks and what prints", testName = "3adc1c73-a051-468d-a33f-cb972109d299", priority = 13)
    public void aColumnThatIsNotTheDateOrTheAmountChangesWhatEntryAsksAndWhatPrints() {
        final @NotNull String project = Projects.approved();
        final @NotNull String supplier = columnId(project, "المورد");
        send("PUT", purchases(project) + "/" + supplier, Map.of("name", "الشركة", "isRequired", true, "showInReports", false)).then().statusCode(200);
        final @NotNull JsonPath changed = Structure.columns(project, Structure.PURCHASES_SET);
        assertEquals(changed.getString("find { it.id == '" + supplier + "' }.name"), "الشركة");
        assertTrue(changed.getBoolean("find { it.id == '" + supplier + "' }.isRequired"));
        assertFalse(changed.getBoolean("find { it.id == '" + supplier + "' }.showInReports"));
    }

    @Test(description = "Removing a column takes its values off the entries of every item using the set", testName = "51ed72a5-a22c-4965-8c2c-073057b44175", priority = 14)
    public void removingAColumnTakesItsValuesOffTheEntriesOfEveryItemUsingTheSet() {
        final @NotNull String project = Projects.approved();
        final @NotNull String key = Structure.addColumn(project, Structure.PURCHASES_SET, "Weight", "number", false);
        final @NotNull String first = draft(project, Structure.ITEM, Map.of(key, "12.5")).then().statusCode(201).extract().path("id");
        final @NotNull String second = draft(project, "الخرسانة", Map.of(key, "13.5")).then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).get(purchases(project) + "/" + columnId(project, "Weight") + "/use").then().statusCode(200).body("entries", equalTo(2));
        given(Api.asAdmin()).delete(purchases(project) + "/" + columnId(project, "Weight")).then().statusCode(200);
        assertFalse(names(project, Structure.PURCHASES_SET).contains("Weight"));
        assertFalse(columnValuesOf(project, first).contains("12.5") || columnValuesOf(project, second).contains("13.5"), "its value is still on an entry");
    }

    @Test(description = "A removed column can be removed or changed no more", testName = "79268d64-6b0d-4067-84bb-ff22ae064c2c", priority = 15)
    public void aRemovedColumnCanBeRemovedOrChangedNoMore() {
        final @NotNull String project = Projects.approved();
        Structure.addColumn(project, Structure.PURCHASES_SET, "Weight", "number", false);
        final @NotNull String weight = columnId(project, "Weight");
        given(Api.asAdmin()).delete(purchases(project) + "/" + weight).then().statusCode(200);
        given(Api.asAdmin()).delete(purchases(project) + "/" + weight).then().statusCode(404);
        given(Api.asAdmin()).get(purchases(project) + "/" + weight + "/use").then().statusCode(404);
        send("PUT", purchases(project) + "/" + weight, Map.of("name", "Weight", "isRequired", false, "showInReports", false)).then().statusCode(404);
    }

    @Test(description = "What a column holds never changes", testName = "8a365586-0b2d-498d-8bd9-c42560b35262", priority = 16)
    public void whatAColumnHoldsNeverChanges() {
        final @NotNull String project = Projects.approved();
        Structure.addColumn(project, Structure.PURCHASES_SET, "Weight", "number", false);
        final @NotNull Map<String, Object> body = column("Weight", "text");
        send("PUT", purchases(project) + "/" + columnId(project, "Weight"), body);
        assertEquals(Structure.columns(project, Structure.PURCHASES_SET).getString("find { it.name == 'Weight' }.holds"), "number");
    }

    @Test(description = "An order must name every column of the set exactly once", testName = "9c6a08e1-1937-4b61-86e3-e291e8439902", priority = 17)
    public void anOrderMustNameEveryColumnOfTheSetExactlyOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = Structure.columns(project, Structure.PURCHASES_SET).getList("id");
        refusedAs(send("POST", purchases(project) + "/reorder", Map.of("ids", ids.subList(1, ids.size()))), 400, "invalidOrder");
        final @NotNull List<String> twice = new ArrayList<>(ids);
        twice.add(ids.getFirst());
        refusedAs(send("POST", purchases(project) + "/reorder", Map.of("ids", twice)), 400, "invalidOrder");
        assertEquals(Structure.columns(project, Structure.PURCHASES_SET).getList("id"), ids);
    }

    @Test(description = "Everyone with access reads sets and lists and only whoever manages the structure changes them", testName = "8c3f63cf-3860-44e1-a28f-1b70784dc02a", priority = 18)
    public void everyoneWithAccessReadsSetsAndListsAndOnlyWhoeverManagesTheStructureChangesThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person reader = People.in(project);
        given(reader.asked()).get(sets(project)).then().statusCode(200);
        given(reader.asked()).get(lists(project)).then().statusCode(200);
        given(reader.asked()).get(purchases(project)).then().statusCode(200).body("size()", equalTo(10));
        given(reader.asked()).body(column("Weight", "number")).post(purchases(project)).then().statusCode(403);
        given(reader.asked()).body(Map.of("name", "Grade")).post(lists(project)).then().statusCode(403);
        given(reader.asked()).body(Map.of("name", "Site work")).post(sets(project)).then().statusCode(403);
        given(People.in(project, "manageStructure").asked()).body(column("Weight", "number")).post(purchases(project)).then().statusCode(200);
    }

    @Test(description = "A route of one project never reaches anothers sets lists and columns", testName = "8ffd3d9d-a9fe-4929-a8c2-863b9327b08d", priority = 19)
    public void aRouteOfOneProjectNeverReachesAnothersSetsListsAndColumns() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirSet = sets(project) + "/" + Structure.setId(other, Structure.PURCHASES_SET);
        final @NotNull String theirColumn = columnId(other, "العدد");
        given(Api.asAdmin()).get(theirSet + "/columns").then().statusCode(404);
        send("PUT", theirSet, Map.of("name", "Taken")).then().statusCode(404);
        given(Api.asAdmin()).delete(purchases(project) + "/" + theirColumn).then().statusCode(404);
        send("PUT", purchases(project) + "/" + theirColumn, Map.of("name", "Taken", "isRequired", false, "showInReports", false)).then().statusCode(404);
        send("PUT", lists(project) + "/" + addList(other, "Grade", "A"), Map.of("name", "Taken")).then().statusCode(404);
        assertTrue(names(other, Structure.PURCHASES_SET).contains("العدد"));
    }

    @Test(description = "A finished project refuses every change of its sets and lists and stays readable", testName = "e1dcb412-fa4a-42f9-8bcd-8f2dc0041094", priority = 20)
    public void aFinishedProjectRefusesEveryChangeOfItsSetsAndListsAndStaysReadable() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = Structure.columns(project, Structure.PURCHASES_SET).getList("id");
        given(Api.asAdmin()).post("/projects/" + project + "/close").then().statusCode(200);
        refusedAs(send("POST", purchases(project), column("Weight", "number")), 409, "projectFinished");
        refusedAs(send("POST", sets(project), Map.of("name", "Site work")), 409, "projectFinished");
        refusedAs(send("POST", lists(project), Map.of("name", "Grade")), 409, "projectFinished");
        refusedAs(send("POST", purchases(project) + "/reorder", Map.of("ids", ids)), 409, "projectFinished");
        assertEquals(Structure.columns(project, Structure.PURCHASES_SET).getList("id"), ids);
    }

    @Test(description = "Two tables of one item have columns of their own", testName = "9dec5f14-e4c9-4fb0-a67b-ee0308de1472", priority = 21)
    public void twoTablesOfOneItemHaveColumnsOfTheirOwn() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String other = Structure.addTable(project, item, "Other");
        send("POST", "/projects/" + project + "/items/" + item + "/tables/" + other + "/own-columns", Map.of()).then().statusCode(200);
        final @NotNull List<String> sets = Structure.tablesOf(project, item).getList("setId");
        assertNotEquals(sets.get(0), sets.get(1));
        final @NotNull String key = Structure.addColumn(project, "Other", "Truck number", "text", false);
        Entries.draftIn(project, item, other, Map.of(key, "7")).then().statusCode(201);
        Entries.draftIn(project, item, Structure.tablesOf(project, item).getString("[0].id"), Map.of(key, "7")).then().statusCode(400).body("code", equalTo("unknownColumn"));
    }

    @Test(description = "A set has one column of each fact of the entry and any number of values", testName = "c9d848c5-af56-4b69-8068-6a7211a21a15", priority = 22)
    public void aSetHasOneColumnOfEachFactOfTheEntryAndAnyNumberOfValues() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String fact : List.of("entryDate", "entryAmount", "description", "supplier", "account", "paymentMethod", "file")) {
            refusedAs(send("POST", purchases(project), column("Second " + fact, fact)), 409, "holdsTaken");
        }
        for (final @NotNull String value : List.of("text", "number", "money", "date")) {
            send("POST", purchases(project), column("First " + value, value)).then().statusCode(200);
            send("POST", purchases(project), column("Second " + value, value)).then().statusCode(200);
        }
        refusedAs(send("POST", purchases(project), column("Flag", "yesNo")), 400, "badRequest");
        refusedAs(send("POST", purchases(project), column("Grade", "list")), 400, "invalidHolds");
    }

    @Test(description = "What an entry keeps in its own place stays on it when its column is removed", testName = "dc0871b3-f3ec-40f6-aab2-ecd432ac8de2", priority = 23)
    public void whatAnEntryKeepsInItsOwnPlaceStaysOnItWhenItsColumnIsRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = draft(project, Structure.ITEM, Map.of()).then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).delete(purchases(project) + "/" + columnId(project, "الوصف")).then().statusCode(200);
        given(Api.asAdmin()).get("/projects/" + project + "/entries/" + entry).then().statusCode(200).body("entry.description", equalTo("Cement"));
    }

    @Test(description = "The account is optional like any other column", testName = "76b8290a-be35-4678-af67-68e5dad17fe8", priority = 24)
    public void theAccountIsOptionalLikeAnyOtherColumn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        given(Api.asAdmin()).delete(purchases(project) + "/" + columnId(project, "الحساب")).then().statusCode(200);
        Entries.record(Api.asAdmin(), project, body).then().statusCode(400).body("code", equalTo("unknownColumn"));
        body.remove("accountId");
        body.put("submit", true);
        final @NotNull String entry = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        Entries.approve(project, entry);
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/accounts").then().statusCode(200).extract().jsonPath().getDouble("[0].balance"), 0.0);
    }

    @Test(description = "A list and its choices are the projects", testName = "8df9c399-daa9-44c1-a16b-9eb32907719e", priority = 25)
    public void aListAndItsChoicesAreTheProjects() {
        final @NotNull String project = Projects.approved();
        final @NotNull String list = addList(project, "Grade", "B", "A");
        refusedAs(send("POST", lists(project), Map.of("name", "Grade")), 409, "listNameTaken");
        refusedAs(send("POST", lists(project), Map.of("name", "")), 400, "invalidName");
        send("PUT", lists(project) + "/" + list, Map.of("name", "Class")).then().statusCode(200);
        assertEquals(listOf(project, list).getString("name"), "Class");
        addListColumn(project, "Class", list);
        refusedAs(given(Api.asAdmin()).delete(lists(project) + "/" + list), 409, "listInUse");
        given(Api.asAdmin()).delete(purchases(project) + "/" + columnId(project, "Class")).then().statusCode(200);
        given(Api.asAdmin()).delete(lists(project) + "/" + list).then().statusCode(200);
        assertFalse(given(Api.asAdmin()).get(lists(project)).then().extract().jsonPath().getList("name").contains("Class"));
    }

    @Test(description = "A choice is renamed stopped and offered again and never deleted", testName = "06bb0fd9-16ad-4c2f-a494-1adc4902d9e5", priority = 26)
    public void aChoiceIsRenamedStoppedAndOfferedAgainAndNeverDeleted() {
        final @NotNull String project = Projects.approved();
        final @NotNull String list = addList(project, "Grade", "A", "B");
        final @NotNull String choice = lists(project) + "/" + list + "/choices/" + listOf(project, list).getString("choices[0].id");
        send("PUT", choice, Map.of("name", "First", "sign", "none", "isOffered", false)).then().statusCode(200);
        assertEquals(listOf(project, list).getList("choices.collect { it.name + ' ' + it.isOffered }"), List.of("First false", "B true"));
        send("PUT", choice, Map.of("name", "First", "sign", "none", "isOffered", true)).then().statusCode(200);
        given(Api.asAdmin()).delete(choice).then().statusCode(405);
        assertEquals(listOf(project, list).getList("choices.collect { it.name + ' ' + it.isOffered }"), List.of("First true", "B true"));
    }

    @Test(description = "A list of the projects own decides the direction of an amount", testName = "cd61c921-df42-4fb4-954c-232c71686db8", priority = 27)
    public void aListOfTheProjectsOwnDecidesTheDirectionOfAnAmount() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).delete(purchases(project) + "/" + columnId(project, Structure.ENTRY_TYPE)).then().statusCode(200);
        final @NotNull String list = addList(project, "Direction");
        send("POST", lists(project) + "/" + list + "/choices", Map.of("name", "Returned", "sign", "minus")).then().statusCode(200);
        final @NotNull String key = addListColumn(project, "Direction", list);
        draft(project, Structure.ITEM, Map.of(key, listOf(project, list).getString("choices[0].id"))).then().statusCode(201).body("amount", equalTo(-200));
    }

    @Test(description = "Every change of a set a column a list and a choice is in the history", testName = "a0e14822-b4f2-465e-be3d-24dfa11bfafb", priority = 28)
    public void everyChangeOfASetAColumnAListAndAChoiceIsInTheHistory() {
        final @NotNull String project = Projects.approved();
        final @NotNull String list = addList(project, "Grade", "A");
        addListColumn(project, "Grade column", list);
        send("POST", sets(project), Map.of("name", "Site work")).then().statusCode(201);
        final @NotNull List<String> said = History.said(Api.asAdmin(), project, "?area=structure");
        for (final @NotNull String name : List.of("Grade", "A", "Grade column", "Site work")) {
            assertTrue(said.stream().anyMatch(line -> line.startsWith("created ") && line.endsWith(" " + name)), name + " is not in " + said.subList(0, 8));
        }
    }
}
