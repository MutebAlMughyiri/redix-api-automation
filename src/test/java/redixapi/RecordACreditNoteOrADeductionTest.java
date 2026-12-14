// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class RecordACreditNoteOrADeductionTest {
    /** A purchase of amount into the item of purchases, money added, or taken out for a credit note or a deduction (redix-api findings row 517 R3). */
    private static @NotNull Map<String, Object> typed(final @NotNull String projectId, final int amount, final boolean takeOut) {
        final @NotNull String item = Structure.itemId(projectId, Structure.ITEM);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, item);
        body.putAll(Map.of("amount", amount, "movement", takeOut ? "minus" : "plus"));
        return body;
    }

    private static @NotNull Response record(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return Entries.record(Api.asAdmin(), projectId, body);
    }

    private static @NotNull String approved(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        final @NotNull String id = record(projectId, body).then().statusCode(201).extract().path("id");
        Entries.submit(projectId, id);
        Entries.approve(projectId, id);
        return id;
    }

    private static double itemTotal(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/reports/items/" + Structure.itemId(projectId, Structure.ITEM)).then().statusCode(200).extract()
                .jsonPath().getDouble("total");
    }

    private static double amountOf(final @NotNull Response answer) {
        return answer.then().statusCode(201).extract().jsonPath().getDouble("amount");
    }

    @Test(description = "A credit note is a negative total of its own that takes from the item", testName = "c81ad3fa-f897-4e6d-9930-f3be3b670831", priority = 1, groups = "UC-026")
    public void aCreditNoteIsANegativeTotalOfItsOwnThatTakesFromTheItem() {
        final @NotNull String project = Projects.approved();
        approved(project, typed(project, 1000, false));
        final @NotNull String credit = approved(project, typed(project, 200, true));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/entries/" + credit).then().extract().jsonPath().getDouble("entry.amount"), -200.0);
        assertEquals(itemTotal(project), 800.0);
    }

    @Test(description = "The movement type is a column a table ticks or not with no list of its own", testName = "88b1ac1b-2ec2-4518-ab01-c7b8208a1f3e", priority = 2, groups = "UC-026")
    public void theMovementTypeIsAColumnATableTicksOrNotWithNoListOfItsOwn() {
        final @NotNull String project = Projects.approved();
        final @NotNull JsonPath columns = Structure.columns(project);
        final @NotNull String movement = "find { it.name == '" + Structure.MOVEMENT_TYPE + "' }";
        assertEquals(columns.getString(movement + ".holds"), "movement");
        assertFalse(columns.getBoolean(movement + ".isRequired"));
        assertTrue(columns.getBoolean(movement + ".showInReports"));
        assertEquals(columns.getList(movement + ".choices"), List.of());
        for (final @NotNull String item : List.of(Structure.ITEM, Structure.SALE, Structure.TAX_REFUND)) {
            assertTrue(Structure.tablesOf(project, Structure.itemId(project, item)).getList("[0].columns.columnId").contains(columns.getString(movement + ".id")), item);
        }
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = given(Api.asAdmin()).body(Map.of("name", "Without a movement type", "columns", List.of())).post("/projects/" + project + "/items/" + item + "/tables")
                .then().statusCode(201).extract().path("id");
        assertFalse(Structure.tablesOf(project, item).getList("find { it.id == '" + table + "' }.columns.columnId").contains(columns.getString(movement + ".id")));
    }

    @Test(description = "The movement type decides the totals direction", testName = "d50c1bf5-06b2-4288-9ca3-3692675543af", priority = 3, groups = "UC-026")
    public void theMovementTypeDecidesTheTotalsDirection() {
        final @NotNull String project = Projects.approved();
        assertEquals(amountOf(record(project, typed(project, 200, false))), 200.0);
        assertEquals(amountOf(record(project, typed(project, 200, true))), -200.0);
    }

    @Test(description = "A choice not of the list is refused", testName = "f3b67662-2b4d-4ba9-9222-bdda09c8243f", priority = 4, groups = "UC-026")
    public void aChoiceNotOfTheListIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = typed(project, 200, false);
        final @NotNull String key = Structure.key(project, Structure.ENTRY_TYPE);
        body.put("columnValues", Map.of(key, UUID.randomUUID().toString()));
        record(project, body).then().statusCode(400).body("code", equalTo("invalidColumnValue")).body("columnKey", equalTo(key));
    }

    @Test(description = "Entry type and movement type lists_every entry keeps its figure and takes the choice its sign says", testName = "4305b125-739e-4a78-8c73-38dde8268c4b", priority = 5, enabled = false, groups = "UC-026")
    public void entryTypeAndMovementTypeListsEveryEntryKeepsItsFigureAndTakesTheChoiceItsSignSays() {
        throw new AssertionError("about the migration that gave every purchase kept before the list its choice, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "A credit note needs no bill and is not held to what any bill counted", testName = "798efda8-f756-4e89-b019-16dbfe70846e", priority = 6, groups = "UC-026")
    public void aCreditNoteNeedsNoBillAndIsNotHeldToWhatAnyBillCounted() {
        final @NotNull String project = Projects.approved();
        approved(project, typed(project, 5000, true));
        assertEquals(itemTotal(project), -5000.0);
    }

    @Test(description = "A credit note is approved alone wherever its bill stands", testName = "f4510b08-ff2b-4134-9b41-6d7f59096337", priority = 7, groups = "UC-026")
    public void aCreditNoteIsApprovedAloneWhereverItsBillStands() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bill = record(project, typed(project, 1000, false)).then().statusCode(201).extract().path("id");
        approved(project, typed(project, 300, true));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/entries/" + bill).then().extract().path("entry.status"), "draft");
        assertEquals(itemTotal(project), -300.0);
    }

    @Test(description = "What a credit note could return is no longer asked", testName = "22cb7f96-11c3-4b70-a1ac-ebc5807388fc", priority = 8, groups = "UC-026")
    public void whatACreditNoteCouldReturnIsNoLongerAsked() {
        final @NotNull String project = Projects.approved();
        approved(project, typed(project, 100, false));
        approved(project, typed(project, 900, true));
        assertEquals(itemTotal(project), -800.0);
        given(Api.asAdmin()).get("/projects/" + project + "/expenses/creditable").then().statusCode(404);
    }

    @Test(description = "A credit note is typed as a plain amount above zero", testName = "8c510c74-17f7-41b1-ac6e-8bc6e2ccd0c4", priority = 9, groups = "UC-026")
    public void aCreditNoteIsTypedAsAPlainAmountAboveZero() {
        final @NotNull String project = Projects.approved();
        assertEquals(amountOf(record(project, typed(project, 250, true))), -250.0);
        refusedAs(record(project, typed(project, -250, true)), 400, "invalidAmount");
    }

    @Test(description = "A deduction of136 reduces the item total", testName = "1de2e5a0-fefa-48d4-8ffa-9891030647eb", priority = 10, groups = "UC-026")
    public void aDeductionOf136ReducesTheItemTotal() {
        final @NotNull String project = Projects.approved();
        approved(project, typed(project, 1000, false));
        final @NotNull Map<String, Object> deduction = typed(project, 136, true);
        deduction.put("description", "Late delivery penalty");
        approved(project, deduction);
        assertEquals(itemTotal(project), 864.0);
    }

    @Test(description = "A finished project records no credit note", testName = "5bdbdae0-b979-4458-98d3-6bbcfdcb4cf3", priority = 11, groups = "UC-026")
    public void aFinishedProjectRecordsNoCreditNote() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> credit = typed(project, 200, true);
        Projects.close(project);
        refusedAs(record(project, credit), 409, "projectFinished");
    }
}
