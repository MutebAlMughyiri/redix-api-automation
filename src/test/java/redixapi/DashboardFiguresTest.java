// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;

public class DashboardFiguresTest {
    /** A purchase of amount into the table tableId of the item itemId, sent for approval; its id. */
    private static @NotNull String sent(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final int amount) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, itemId);
        body.putAll(Map.of("tableId", tableId, "amount", amount, "submit", true));
        return Entries.record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
    }

    private static @NotNull String purchase(final @NotNull String projectId, final int amount) {
        final @NotNull String item = Structure.itemId(projectId, Structure.ITEM);
        return sent(projectId, item, Structure.tablesOf(projectId, item).getString("[0].id"), amount);
    }

    private static @NotNull JsonPath summary(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/summary").then().statusCode(200).extract().jsonPath();
    }

    @Test(description = "An approval shows at once in the surplus the pending and the categories", testName = "02e12c95-a9b4-4de0-b2a0-cc8d00b26765", priority = 1)
    public void anApprovalShowsAtOnceInTheSurplusThePendingAndTheCategories() {
        final @NotNull String project = Projects.approved();
        final @NotNull String expense = purchase(project, 300);
        final @NotNull JsonPath waiting = summary(Api.asAdmin(), project);
        assertEquals(List.of(waiting.getDouble("expenses"), waiting.getDouble("waiting.expensesCount"), waiting.getDouble("waiting.expensesAmount"),
                waiting.getDouble("categories.find { it.name == 'العظم' }.total")), List.of(0.0, 1.0, 300.0, 0.0));
        Entries.approve(project, expense);
        final @NotNull JsonPath approved = summary(Api.asAdmin(), project);
        assertEquals(List.of(approved.getDouble("expenses"), approved.getDouble("surplus"), approved.getDouble("waiting.expensesCount"),
                approved.getDouble("categories.find { it.name == 'العظم' }.total")), List.of(300.0, -300.0, 0.0, 300.0));
    }

    @Test(description = "The summary carries the reconciliation difference once there is one", testName = "4dc973e4-9615-43bf-995d-7b3f2ab28c9e", priority = 2)
    public void theSummaryCarriesTheReconciliationDifferenceOnceThereIsOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = Accounts.bank(project);
        final @NotNull JsonPath before = summary(Api.asAdmin(), project);
        assertEquals(List.of(before.getBoolean("wasReconciled"), before.getDouble("reconciliationDifference")), List.of(false, 0.0));
        Accounts.count(project, Map.of(bank, 25)).then().statusCode(200);
        final @NotNull JsonPath after = summary(Api.asAdmin(), project);
        assertEquals(List.of(after.getBoolean("wasReconciled"), after.getDouble("reconciliationDifference")), List.of(true, 25.0));
    }

    @Test(description = "Completion is expenses as a percentage of revenue everyone sees it and nobody types it", testName = "c6879e11-f0d5-4c1b-a797-fefb3369888e", priority = 3)
    public void completionIsExpensesAsAPercentageOfRevenueEveryoneSeesItAndNobodyTypesIt() {
        final @NotNull String project = Projects.approved();
        Entries.sold(project, 1000);
        Entries.approve(project, purchase(project, 250));
        final @NotNull JsonPath read = summary(People.in(project).asked(), project);
        assertEquals(List.of(read.getDouble("completionPercent"), read.getDouble("expenses"), read.getDouble("revenue")), List.of(25.0, 250.0, 1000.0));
        given(Api.asAdmin()).body(Map.of("percent", 50)).post("/projects/" + project + "/completion").then().statusCode(404);
    }
}
