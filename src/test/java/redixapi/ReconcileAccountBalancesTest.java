// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;

public class ReconcileAccountBalancesTest {
    /** A new bank account named name in projectId; its id. */
    private static @NotNull String account(final @NotNull String projectId, final @NotNull String name) {
        given(Api.asAdmin()).body(Map.of("name", name, "type", "bank")).post("/projects/" + projectId + "/accounts").then().statusCode(200);
        return given(Api.asAdmin()).get("/projects/" + projectId + "/accounts").then().statusCode(200).extract().path("find { it.name == '" + name + "' }.id");
    }

    private static @NotNull JsonPath latest(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/reconciliations/latest").then().statusCode(200).extract().jsonPath();
    }

    @Test(description = "The difference is the actual balances less the surplus", testName = "a2e53409-bbb0-480f-a851-5f013bb8d7a2", priority = 1)
    public void theDifferenceIsTheActualBalancesLessTheSurplus() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        final @NotNull String bank = Entries.capital(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), Api.asAdmin(), false, 1000);
        assertEquals(latest(project).getList("balances.findAll { it.wasChecked }"), List.of());
        Entries.submit(project, bank);
        Entries.approve(project, bank);
        final @NotNull String first = Accounts.bank(project);
        final @NotNull String cash = account(project, "كاش");
        final @NotNull JsonPath counted = given(Api.asAdmin()).body(Map.of("balances", List.of(Map.of("accountId", first, "actualBalance", 700.25), Map.of("accountId", cash,
                "actualBalance", 200.50)))).post("/projects/" + project + "/reconciliations").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(counted.getDouble("surplus"), counted.getDouble("actualTotal"), counted.getDouble("difference")), List.of(1000.0, 900.75, -99.25));
        final @NotNull String later = account(project, "احتياطي");
        final @NotNull JsonPath checked = latest(project);
        assertEquals(checked.getList("balances.findAll { it.wasChecked }.accountId"), List.of(first, cash));
        assertEquals(checked.getList("balances.findAll { !it.wasChecked }.accountId"), List.of(later));
    }
}
