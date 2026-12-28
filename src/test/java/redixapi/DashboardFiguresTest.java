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
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class DashboardFiguresTest {
    private static @NotNull JsonPath summary(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/summary").then().statusCode(200).extract().jsonPath();
    }

    @Test(description = "An approval shows at once in the surplus the pending and the categories", testName = "02e12c95-a9b4-4de0-b2a0-cc8d00b26765", priority = 1, groups = "UC-049")
    public void anApprovalShowsAtOnceInTheSurplusThePendingAndTheCategories() {
        final @NotNull String project = Projects.approved();
        final @NotNull String expense = Entries.waiting(project, Map.of("amount", 300));
        final @NotNull JsonPath waiting = summary(Api.asAdmin(), project);
        assertEquals(List.of(waiting.getDouble("expenses"), waiting.getDouble("waiting.expensesCount"), waiting.getDouble("waiting.expensesAmount"),
                waiting.getDouble("categories.find { it.name == 'العظم' }.total")), List.of(0.0, 1.0, 300.0, 0.0));
        Entries.approve(project, expense);
        final @NotNull JsonPath approved = summary(Api.asAdmin(), project);
        assertEquals(List.of(approved.getDouble("expenses"), approved.getDouble("surplus"), approved.getDouble("waiting.expensesCount"),
                approved.getDouble("categories.find { it.name == 'العظم' }.total")), List.of(300.0, -300.0, 0.0, 300.0));
    }

    @Test(description = "The summary carries the reconciliation difference once there is one", testName = "4dc973e4-9615-43bf-995d-7b3f2ab28c9e", priority = 2, groups = "UC-049")
    public void theSummaryCarriesTheReconciliationDifferenceOnceThereIsOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = Accounts.bank(project);
        final @NotNull JsonPath before = summary(Api.asAdmin(), project);
        assertEquals(List.of(before.getBoolean("wasReconciled"), before.getDouble("reconciliationDifference")), List.of(false, 0.0));
        Accounts.count(project, Map.of(bank, 25)).then().statusCode(200);
        final @NotNull JsonPath after = summary(Api.asAdmin(), project);
        assertEquals(List.of(after.getBoolean("wasReconciled"), after.getDouble("reconciliationDifference")), List.of(true, 25.0));
    }

    @Test(description = "Completion is expenses as a percentage of revenue everyone sees it and nobody types it", testName = "c6879e11-f0d5-4c1b-a797-fefb3369888e", priority = 3, groups = "UC-049")
    public void completionIsExpensesAsAPercentageOfRevenueEveryoneSeesItAndNobodyTypesIt() {
        final @NotNull String project = Projects.approved();
        Entries.sold(project, 1000);
        Entries.approve(project, Entries.waiting(project, Map.of("amount", 250)));
        final @NotNull JsonPath read = summary(People.in(project).asked(), project);
        assertEquals(List.of(read.getDouble("completionPercent"), read.getDouble("expenses"), read.getDouble("revenue")), List.of(25.0, 250.0, 1000.0));
        given(Api.asAdmin()).body(Map.of("percent", 50)).post("/projects/" + project + "/completion").then().statusCode(404);
    }

    /** Disables, as the admin, every item of project's line called line. */
    private static void disableItemsOf(final @NotNull String project, final @NotNull String line) {
        for (final @NotNull String item : Structure.of(project).<String>getList("find { it.name == '" + line + "' }.items.id")) {
            given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/disable").then().statusCode(200);
        }
    }

    @Test(description = "A disabled item holding no approved entry leaves the summary and a line left showing nothing leaves with it",
            testName = "d7ce0623-653e-4c6c-ad34-b7309ce5e0e2", priority = 4, groups = "UC-049")
    public void aDisabledItemHoldingNoApprovedEntryLeavesTheSummaryAndALineLeftShowingNothingLeavesWithIt() {
        final @NotNull String project = Projects.approved();
        disableItemsOf(project, "إيرادات أخرى");
        disableItemsOf(project, "فلوس البيع المودعة بالحساب");
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + Structure.itemId(project, Structure.EMPTY_ITEM) + "/disable").then().statusCode(200);
        final @NotNull JsonPath read = summary(Api.asAdmin(), project);
        final @NotNull List<String> revenueLines = read.getList("revenueCategories.name");
        assertFalse(revenueLines.contains("إيرادات أخرى"), "a line whose items are all disabled and empty leaves");
        assertFalse(revenueLines.contains("فلوس البيع المودعة بالحساب"));
        assertTrue(read.<String>getList("categories.name").contains("العظم"), "a line keeping an active item stays");
        assertFalse(read.<String>getList("categories.find { it.name == 'العظم' }.items.name").contains(Structure.EMPTY_ITEM));
    }

    @Test(description = "A disabled item holding approved money stays in the summary", testName = "d81f7e93-d9ff-45f7-b609-d161f2f25f90", priority = 5, groups = "UC-049")
    public void aDisabledItemHoldingApprovedMoneyStaysInTheSummary() {
        final @NotNull String project = Projects.approved();
        Entries.sold(project, 1000);
        disableItemsOf(project, "فلوس البيع المودعة بالحساب");
        final @NotNull JsonPath read = summary(Api.asAdmin(), project);
        assertEquals(List.of(read.getDouble("revenue"), read.getDouble("revenueCategories.find { it.name == 'فلوس البيع المودعة بالحساب' }.total")),
                List.of(1000.0, 1000.0));
        assertTrue(read.<String>getList("revenueCategories.find { it.name == 'فلوس البيع المودعة بالحساب' }.items.name").contains(Structure.SALE));
    }

    @Test(description = "Completion at a midpoint rounds half away from zero", testName = "4b40355a-46c0-4b7a-8795-00e6607d4b56", priority = 6, groups = "UC-049")
    public void completionAtAMidpointRoundsHalfAwayFromZero() {
        final @NotNull String project = Projects.approved();
        Entries.sold(project, 800);
        Entries.approve(project, Entries.waiting(project, Map.of("amount", 1)));
        assertEquals(summary(Api.asAdmin(), project).getDouble("completionPercent"), 0.13);
    }

    @Test(description = "Without seeExpenses or seeRevenue the summary names each category with its total but none of its items", testName = "db028f86-f30a-42de-b471-740316b0c246", priority = 7, groups = "UC-049")
    public void withoutSeeExpensesOrSeeRevenueTheSummaryNamesEachCategoryWithItsTotalButNoneOfItsItems() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 300));
        final @NotNull JsonPath read = summary(People.in(project).asked(), project);
        assertEquals(read.getDouble("categories.find { it.name == 'العظم' }.total"), 300.0);
        assertEquals(read.getList("categories.collectMany { it.items }"), List.of());
        assertEquals(read.getList("revenueCategories.collectMany { it.items }"), List.of());
    }

    @Test(description = "Each side's categories hold their items for whoever holds that side's see permission alone", testName = "428b1a03-86b5-4858-ac83-d18c6ddd8eb4", priority = 8, groups = "UC-049")
    public void eachSidesCategoriesHoldTheirItemsForWhoeverHoldsThatSidesSeePermissionAlone() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 300));
        final @NotNull JsonPath expenses = summary(People.in(project, "seeExpenses").asked(), project);
        assertEquals(expenses.getDouble("categories.find { it.name == 'العظم' }.items.find { it.name == '" + Structure.ITEM + "' }.total"), 300.0);
        assertEquals(expenses.getList("revenueCategories.collectMany { it.items }"), List.of());
        final @NotNull JsonPath revenue = summary(People.in(project, "seeRevenue").asked(), project);
        assertFalse(revenue.getList("revenueCategories.collectMany { it.items }").isEmpty(), "no revenue item for a holder of seeRevenue");
        assertEquals(revenue.getList("categories.collectMany { it.items }"), List.of());
    }

    @Test(description = "Whoever sees the approvals reads what waits without See summary", testName = "2996b674-89f8-4f26-99cb-4336b47997e0", priority = 9, groups = "UC-049")
    public void whoeverSeesTheApprovalsReadsWhatWaitsWithoutSeeSummary() {
        final @NotNull String project = Projects.approved();
        Entries.waitingOnBothSides(project);
        final @NotNull RequestSpecification approver = People.bare(project, "seeApprovals").asked();
        given(approver).get("/projects/" + project + "/summary").then().statusCode(403);
        final @NotNull JsonPath waiting = given(approver).get("/projects/" + project + "/waiting").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(waiting.getDouble("expensesCount"), waiting.getDouble("expensesAmount"), waiting.getDouble("revenueCount"), waiting.getDouble("revenueAmount"),
                waiting.getDouble("partnersCount"), waiting.getDouble("partnersAmount")), List.of(1.0, 5.0, 1.0, 70.0, 2.0, 200.0));
        given(People.bare(project).asked()).get("/projects/" + project + "/waiting").then().statusCode(403);
    }

    @Test(description = "A sale counts in the sales and never in the revenue, and the summary works out the net cost, the profit and its percent from them",
            testName = "97bbac3c-a048-4753-b1aa-0674f63ca0e3", priority = 10, groups = "UC-049")
    public void aSaleCountsInTheSalesAndNeverInTheRevenueAndTheSummaryWorksOutTheNetCostTheProfitAndItsPercent() {
        final @NotNull String project = Projects.approved();
        Structure.addTable(project, Structure.itemId(project, Structure.SALES), "Villa 1");
        Entries.approved(project, Map.of("amount", 1000));
        Entries.approve(project, Entries.revenue(project, Structure.TAX_REFUND, 200));
        Entries.approve(project, Entries.revenue(project, Structure.SALES, 1200));
        Entries.revenue(project, Structure.SALES, 50);
        final @NotNull JsonPath read = summary(Api.asAdmin(), project);
        assertEquals(List.of(read.getDouble("revenue"), read.getDouble("sales"), read.getDouble("expenses"), read.getDouble("netCost"), read.getDouble("netProfit"),
                read.getDouble("profitPercent"), read.getDouble("surplus")), List.of(200.0, 1200.0, 1000.0, 800.0, 400.0, 50.0, 400.0));
        assertFalse(read.getList("revenueCategories.name").contains(Structure.SALES), read.prettify());
        assertEquals(List.of(read.getDouble("waiting.revenueCount"), read.getDouble("waiting.revenueAmount")), List.of(1.0, 50.0));
    }

    @Test(description = "The profit percent is 0 while the net cost is 0, never a division by it", testName = "4c372810-98da-4a11-b9e7-395f73f7bdd9", priority = 11, groups = "UC-049")
    public void theProfitPercentIsZeroWhileTheNetCostIsZero() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 300));
        Entries.approve(project, Entries.revenue(project, Structure.TAX_REFUND, 300));
        final @NotNull JsonPath read = summary(Api.asAdmin(), project);
        assertEquals(List.of(read.getDouble("netCost"), read.getDouble("netProfit"), read.getDouble("profitPercent")), List.of(0.0, 0.0, 0.0));
    }

    @Test(description = "The profit percent is kept to ten decimals, as a partner's share is", testName = "a71b8e99-062d-41db-b5fd-5925a2b86f40", priority = 12, groups = "UC-049")
    public void theProfitPercentIsKeptToTenDecimals() {
        final @NotNull String project = Projects.approved();
        Structure.addTable(project, Structure.itemId(project, Structure.SALES), "Villa 1");
        Entries.approved(project, Map.of("amount", 300));
        Entries.approve(project, Entries.revenue(project, Structure.SALES, 400));
        final @NotNull String written = given(Api.asAdmin()).get("/projects/" + project + "/summary").then().statusCode(200).extract().asString();
        assertTrue(written.contains("\"profitPercent\":33.3333333333,") || written.contains("\"profitPercent\":33.3333333333}"), written);
    }
}
