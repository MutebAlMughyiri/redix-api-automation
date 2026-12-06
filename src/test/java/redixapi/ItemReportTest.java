// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;

public class ItemReportTest {
    /** A purchase of amount into the table tableId of the item itemId, sent for approval; its id. */
    private static @NotNull String sent(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final int amount) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, itemId);
        body.putAll(Map.of("tableId", tableId, "amount", amount, "submit", true));
        return Entries.record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
    }

    @Test(description = "An items tables and its contracts among them add up to its total", testName = "d0ec9674-4566-4a12-b7a2-88c1dac30dbe", priority = 1)
    public void anItemsTablesAndItsContractsAmongThemAddUpToItsTotal() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        final @NotNull JsonPath tables = Structure.tablesOf(project, item);
        final @NotNull String table = tables.getString("[0].id");
        final @NotNull String contract = Contracts.add(project, item, "شركة النخيل " + People.tag());
        for (final @NotNull String id : List.of(sent(project, item, table, 115), sent(project, item, table, 50), sent(project, item, contract, 300))) {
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

    @Test(description = "An item of another project is not found", testName = "ff934308-60cb-405e-8146-8ccaeaaa7c50", priority = 2)
    public void anItemOfAnotherProjectIsNotFound() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + Structure.itemId(other, Structure.ITEM)).then().statusCode(404);
    }
}
