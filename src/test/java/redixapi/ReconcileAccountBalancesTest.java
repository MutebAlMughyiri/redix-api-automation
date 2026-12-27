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
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ReconcileAccountBalancesTest {
    private static @NotNull JsonPath latest(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/reconciliations/latest").then().statusCode(200).extract().jsonPath();
    }

    /** A project whose bank holds 700 and whose custody «كاش» 300 by their books, the custody disabled when disabled: its id, then the bank's. */
    private static @NotNull List<String> heldInTwoAccounts(final boolean disabled) {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        final @NotNull String capital = Entries.capital(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), Api.asAdmin(), false, 1000);
        Entries.submit(project, capital);
        Entries.approve(project, capital);
        final @NotNull String bank = Accounts.bank(project);
        final @NotNull String cash = Accounts.named(project, "كاش");
        Accounts.transfer(Api.asAdmin(), project, bank, cash, 300, "").then().statusCode(200);
        if (disabled) {
            given(Api.asAdmin()).post("/projects/" + project + "/accounts/" + cash + "/disable").then().statusCode(200);
        }
        return List.of(project, bank);
    }

    /** The surplus, the counted total and the difference the latest reconciliation answers, and the difference the summary shows. */
    private static @NotNull List<Double> figures(final @NotNull String projectId) {
        final @NotNull JsonPath checked = latest(projectId);
        final double summary = given(Api.asAdmin()).get("/projects/" + projectId + "/summary").then().statusCode(200).extract().jsonPath().getDouble("reconciliationDifference");
        return List.of(checked.getDouble("surplus"), checked.getDouble("actualTotal"), checked.getDouble("difference"), summary);
    }

    @Test(description = "The difference is the actual balances less the surplus", testName = "a2e53409-bbb0-480f-a851-5f013bb8d7a2", priority = 1, groups = "UC-041")
    public void theDifferenceIsTheActualBalancesLessTheSurplus() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        final @NotNull String bank = Entries.capital(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), Api.asAdmin(), false, 1000);
        assertEquals(latest(project).getList("balances.findAll { it.wasChecked }"), List.of());
        Entries.submit(project, bank);
        Entries.approve(project, bank);
        final @NotNull String first = Accounts.bank(project);
        final @NotNull String cash = Accounts.named(project, "كاش");
        final @NotNull JsonPath counted = given(Api.asAdmin()).body(Map.of("balances", List.of(Map.of("accountId", first, "actualBalance", 700.25), Map.of("accountId", cash,
                "actualBalance", 200.50)))).post("/projects/" + project + "/reconciliations").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(counted.getDouble("surplus"), counted.getDouble("actualTotal"), counted.getDouble("difference")), List.of(1000.0, 900.75, -99.25));
        final @NotNull String later = Accounts.named(project, "احتياطي");
        final @NotNull JsonPath checked = latest(project);
        assertEquals(checked.getList("balances.findAll { it.wasChecked }.accountId"), List.of(first, cash));
        assertEquals(checked.getList("balances.findAll { !it.wasChecked }.accountId"), List.of(later));
    }

    @Test(description = "An account the count leaves out, a disabled one too, counts at its books balance and adds nothing to the difference", testName = "6ed04a76-9adb-44ff-8b37-14ebbd8969bc", priority = 6, groups = "UC-041")
    public void anAccountTheCountLeavesOutADisabledOneTooCountsAtItsBooksBalanceAndAddsNothingToTheDifference() {
        for (final boolean disabled : List.of(false, true)) {
            final @NotNull List<String> held = heldInTwoAccounts(disabled);
            Accounts.count(held.get(0), Map.of(held.get(1), 700)).then().statusCode(200);
            assertEquals(figures(held.get(0)), List.of(1000.0, 1000.0, 0.0, 0.0), "disabled " + disabled);
        }
    }

    @Test(description = "A counted account holding less than its books shows the shortfall as the difference, whatever was left out", testName = "dad450b4-c18d-4de0-b440-0d3b93ca118c", priority = 7, groups = "UC-041")
    public void aCountedAccountHoldingLessThanItsBooksShowsTheShortfallAsTheDifferenceWhateverWasLeftOut() {
        final @NotNull List<String> held = heldInTwoAccounts(false);
        Accounts.count(held.get(0), Map.of(held.get(1), 650.50)).then().statusCode(200);
        assertEquals(figures(held.get(0)), List.of(1000.0, 950.5, -49.5, -49.5));
    }

    @Test(description = "A balance that is no number is refused as an amount", testName = "ee69c644-0209-4220-94f2-d15dffea0002", priority = 2, groups = "UC-041")
    public void aBalanceThatIsNoNumberIsRefusedAsAnAmount() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = Accounts.bank(project);
        refusedAs(Accounts.count(project, Map.of(bank, "x")), 400, "invalidAmount");
        assertEquals(latest(project).getList("balances.findAll { it.wasChecked }"), List.of());
        Accounts.count(project, Map.of(bank, 25)).then().statusCode(200);
        assertEquals(latest(project).getList("balances.findAll { it.wasChecked }.accountId"), List.of(bank));
    }

    @Test(description = "A count may leave accounts out but not every one and none of another project", testName = "7061e985-22ca-4eff-84ef-2af480438bba", priority = 3, groups = "UC-041")
    public void aCountMayLeaveAccountsOutButNotEveryOneAndNoneOfAnotherProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull String counted = Accounts.named(project, "حساب المؤسسة");
        final @NotNull String spare = Accounts.named(project, "حساب احتياطي");
        final @NotNull String foreign = Accounts.named(Projects.approved(), "حساب آخر");
        refusedAs(given(Api.asAdmin()).body(Map.of("balances", List.of())).post("/projects/" + project + "/reconciliations"), 400, "nothingCounted");
        refusedAs(Accounts.count(project, Map.of(counted, 120, foreign, 120)), 400, "unknownAccount");
        Accounts.count(project, Map.of(counted, 120)).then().statusCode(200);
        final @NotNull JsonPath checked = latest(project);
        assertEquals(checked.getList("balances.findAll { it.wasChecked }.accountId"), List.of(counted));
        assertEquals(checked.getList("balances.findAll { !it.wasChecked }.accountId"), List.of(spare));
    }

    @Test(description = "A project never reconciled reads its latest reconciliation at the zero moment, in UTC", testName = "fa3918ab-7523-4016-8b21-9b080623edb3", priority = 4, groups = "UC-041")
    public void aProjectNeverReconciledReadsItsLatestReconciliationAtTheZeroMomentInUtc() {
        final @NotNull String project = Projects.approved();
        assertEquals(latest(project).getString("at"), "0001-01-01T00:00:00Z");
        Accounts.count(project, Map.of(Accounts.bank(project), 25)).then().statusCode(200);
        final @NotNull String counted = latest(project).getString("at");
        assertNotEquals(counted, "0001-01-01T00:00:00Z");
        assertTrue(counted.endsWith("Z"), counted);
    }

    @Test(description = "An actual balance with more than two decimal places is refused", testName = "533d9203-b6c1-485b-89bf-853a4272ef7c", priority = 5, groups = "UC-041")
    public void anActualBalanceWithMoreThanTwoDecimalPlacesIsRefused() {
        final @NotNull String project = Projects.approved();
        refusedAs(given(Api.asAdmin()).body(Map.of("balances", List.of(Map.of("accountId", Accounts.bank(project), "actualBalance", 700.255))))
                .post("/projects/" + project + "/reconciliations"), 400, "invalidAmount");
    }

    @Test(description = "An entry approved after a count leaves the total it counted and the difference it found", testName = "a1a109cb-676d-415e-ba41-b5f39858db95", priority = 8, groups = "UC-041")
    public void anEntryApprovedAfterACountLeavesTheTotalItCountedAndTheDifferenceItFound() {
        final @NotNull List<String> held = heldInTwoAccounts(false);
        Accounts.count(held.get(0), Map.of(held.get(1), 650.50)).then().statusCode(200);
        Entries.moved(held.get(0), Structure.tableId(held.get(0), Structure.CAPITAL, "شريك"), false, 500);
        assertEquals(figures(held.get(0)), List.of(1500.0, 950.5, -49.5, -49.5));
    }
}
