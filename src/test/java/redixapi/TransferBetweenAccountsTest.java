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
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;

public class TransferBetweenAccountsTest {
    /** A project holding amount sold into its bank and an empty treasury. */
    private record Funded(@NotNull String project, @NotNull String bank, @NotNull String treasury) {
        static @NotNull Funded with(final int amount) {
            final @NotNull String project = Projects.approved();
            final @NotNull String bank = Accounts.bank(project);
            Entries.sold(project, amount);
            return new Funded(project, bank, Accounts.named(project, "الخزنة"));
        }

        @NotNull Response transfer(final @NotNull Object amount, final @NotNull String notes) {
            return Accounts.transfer(Api.asAdmin(), project, bank, treasury, amount, notes);
        }

        @NotNull List<Double> balances() {
            return List.of(Accounts.balanceOf(project, bank), Accounts.balanceOf(project, treasury));
        }
    }

    /** A purchase of amount from the account accountId, sent for approval when submit; its id. */
    private static @NotNull String bought(final @NotNull String projectId, final @NotNull String accountId, final int amount, final boolean submit) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        body.putAll(Map.of("accountId", accountId, "amount", amount, "submit", submit));
        return Entries.record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
    }

    private static @NotNull Person field(final @NotNull String projectId) {
        return People.in(projectId, "addSupplier", "recordEntries", "deleteEntries", "attachFiles", "seeReports", "chargeAnyAccount");
    }

    /** How much the account of the waiting entry entryId is short of what waits on it, as the inbox says. */
    private static double shortBy(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/pending").then().statusCode(200).extract().jsonPath()
                .getDouble("find { it.id == '" + entryId + "' }.accountShortBy");
    }

    @Test(description = "A transfer moves money between two accounts at once and never the surplus", testName = "373a9a1c-a408-41ef-a55d-cced593b67f2", priority = 1)
    public void aTransferMovesMoneyBetweenTwoAccountsAtOnceAndNeverTheSurplus() {
        final @NotNull Funded funded = Funded.with(5000);
        final double surplus = given(Api.asAdmin()).get("/projects/" + funded.project() + "/summary").then().statusCode(200).extract().jsonPath().getDouble("surplus");
        funded.transfer(100, "").then().statusCode(200);
        assertEquals(funded.balances(), List.of(4900.0, 100.0));
        assertEquals(given(Api.asAdmin()).get("/projects/" + funded.project() + "/summary").then().statusCode(200).extract().jsonPath().getDouble("surplus"), surplus);
    }

    @Test(description = "A transfer is refused where it may not move and nothing moves", testName = "c1d2d51a-dacd-455f-a5fc-1807e4aa0b07", priority = 2)
    public void aTransferIsRefusedWhereItMayNotMoveAndNothingMoves() {
        final @NotNull Funded funded = Funded.with(5000);
        final @NotNull String idle = Accounts.named(funded.project(), "حساب موقوف");
        given(Api.asAdmin()).post("/projects/" + funded.project() + "/accounts/" + idle + "/disable").then().statusCode(200);
        final @NotNull String elsewhere = Accounts.bank(Projects.approved());
        final @NotNull List<List<Object>> refused = List.of(List.of(funded.bank(), funded.treasury(), 0, "", "invalidAmount"),
                List.of(funded.bank(), funded.treasury(), -5, "", "invalidAmount"), List.of(funded.bank(), funded.treasury(), 1.234, "", "invalidAmount"), List.of(funded.bank(), funded.treasury(), "abc", "", "invalidAmount"),
                List.of(funded.bank(), funded.treasury(), 1000000000000000.99, "", "invalidAmount"), List.of(funded.bank(), funded.bank(), 10, "", "sameAccount"),
                List.of(funded.bank(), idle, 10, "", "accountDisabled"), List.of(idle, funded.bank(), 10, "", "accountDisabled"),
                List.of(funded.bank(), elsewhere, 10, "", "unknownAccount"), List.of(funded.bank(), funded.treasury(), 5000.01, "", "insufficientBalance"),
                List.of(funded.bank(), funded.treasury(), 10, "م".repeat(1001), "invalidNotes"));
        for (final @NotNull List<Object> transfer : refused) {
            Accounts.transfer(Api.asAdmin(), funded.project(), (String) transfer.get(0), (String) transfer.get(1), transfer.get(2), (String) transfer.get(3)).then().statusCode(400)
                    .body("code", equalTo(transfer.get(4)));
        }
        Accounts.transfer(field(funded.project()).asked(), funded.project(), funded.bank(), funded.treasury(), 10, "").then().statusCode(403);
        assertEquals(funded.balances(), List.of(5000.0, 0.0));
        funded.transfer(5000, "م".repeat(1000)).then().statusCode(200);
    }

    @Test(description = "An account is deleted only when nothing names it", testName = "d09e52d6-48f5-44ab-8a9f-f7c370f57733", priority = 3)
    public void anAccountIsDeletedOnlyWhenNothingNamesIt() {
        final @NotNull Funded funded = Funded.with(5000);
        funded.transfer(100, "").then().statusCode(200);
        final @NotNull String checked = Accounts.named(funded.project(), "حساب مطابق");
        Accounts.count(funded.project(), Map.of(checked, 0, funded.bank(), 4900, funded.treasury(), 100)).then().statusCode(200);
        final @NotNull String drafted = Accounts.named(funded.project(), "حساب المسودة");
        bought(funded.project(), drafted, 50, false);
        for (final @NotNull String used : List.of(funded.treasury(), checked, drafted)) {
            given(Api.asAdmin()).delete("/projects/" + funded.project() + "/accounts/" + used).then().statusCode(409).body("code", equalTo("accountInUse"));
        }
        final @NotNull String unused = Accounts.named(funded.project(), "حساب غير مستعمل");
        given(field(funded.project()).asked()).delete("/projects/" + funded.project() + "/accounts/" + unused).then().statusCode(403);
        given(Api.asAdmin()).delete("/projects/" + funded.project() + "/accounts/" + unused).then().statusCode(200);
        assertEquals(Accounts.said(Api.asAdmin(), funded.project(), "?text=" + "غير").subList(0, 2), List.of("accountDeleted حساب غير مستعمل", "accountCreated حساب غير مستعمل"));
    }

    @Test(description = "Transfers and account changes are in the history", testName = "26e0e222-df55-499d-9729-81416cdf2ada", priority = 4)
    public void transfersAndAccountChangesAreInTheHistory() {
        final @NotNull Funded funded = Funded.with(5000);
        funded.transfer(100, "").then().statusCode(200);
        assertEquals(Accounts.said(Api.asAdmin(), funded.project(), "").getFirst(), "transfer " + given(Api.asAdmin()).get("/projects/" + funded.project() + "/accounts").then()
                .extract().path("find { it.id == '" + funded.bank() + "' }.name") + " الخزنة 100");
        for (final @NotNull String action : List.of("disable", "enable")) {
            given(Api.asAdmin()).post("/projects/" + funded.project() + "/accounts/" + funded.treasury() + "/" + action).then().statusCode(200);
        }
        given(Api.asAdmin()).body(Map.of("name", "عهدة الموقع", "type", "cashCustody", "custodianId", People.in(funded.project()).id())).post("/projects/" + funded.project() + "/accounts")
                .then().statusCode(200);
        final @NotNull List<Map<String, Object>> lines = History.of(Api.asAdmin(), funded.project(), "?area=accounts");
        assertEquals(lines.stream().filter(line -> "الخزنة".equals(line.get("name"))).count(), 3L, lines.toString());
        assertEquals(lines.stream().filter(line -> "عهدة الموقع".equals(line.get("name"))).count(), 1L, lines.toString());
    }

    @Test(description = "A balance moves only with approved entries and may go below zero", testName = "3bb6d1f4-db4d-4071-95e0-2418b33ca406", priority = 5)
    public void aBalanceMovesOnlyWithApprovedEntriesAndMayGoBelowZero() {
        final @NotNull Funded funded = Funded.with(1000);
        bought(funded.project(), funded.bank(), 300, true);
        bought(funded.project(), funded.bank(), 70, false);
        assertEquals(Accounts.balanceOf(funded.project(), funded.bank()), 1000.0);
        Entries.approve(funded.project(), bought(funded.project(), funded.bank(), 1500, true));
        assertEquals(Accounts.balanceOf(funded.project(), funded.bank()), -500.0);
    }

    @Test(description = "The inbox says by how much what waits is short of its account", testName = "08794fd2-12a4-4eb0-9e92-01452e23d451", priority = 6)
    public void theInboxSaysByHowMuchWhatWaitsIsShortOfItsAccount() {
        final @NotNull Funded funded = Funded.with(1000);
        final @NotNull Map<String, Object> intoTreasury = Entries.purchaseOf(funded.project(), Structure.itemId(funded.project(), Structure.SALE));
        intoTreasury.remove("paymentMethodId");
        intoTreasury.putAll(Map.of("accountId", funded.treasury(), "amount", 500, "submit", true));
        Entries.approve(funded.project(), Entries.record(Api.asAdmin(), funded.project(), intoTreasury).then().statusCode(201).extract().path("id"));
        final @NotNull String covered = bought(funded.project(), funded.bank(), 400, true);
        assertEquals(shortBy(funded.project(), covered), 0.0);
        final @NotNull String first = bought(funded.project(), funded.bank(), 300, true);
        final @NotNull String second = bought(funded.project(), funded.bank(), 600, true);
        final @NotNull Map<String, Object> sale = Entries.purchaseOf(funded.project(), Structure.itemId(funded.project(), Structure.SALE));
        sale.remove("paymentMethodId");
        sale.putAll(Map.of("amount", 9000, "submit", true));
        final @NotNull String coming = Entries.record(Api.asAdmin(), funded.project(), sale).then().statusCode(201).extract().path("id");
        final @NotNull String elsewhere = bought(funded.project(), funded.treasury(), 50, true);
        final @NotNull Map<String, Double> want = Map.of(covered, 300.0, first, 300.0, second, 300.0, coming, 0.0, elsewhere, 0.0);
        want.forEach((id, shortfall) -> assertEquals(shortBy(funded.project(), id), shortfall, id));
        Accounts.transfer(Api.asAdmin(), funded.project(), funded.treasury(), funded.bank(), 300, "").then().statusCode(200);
        for (final @NotNull String id : List.of(covered, first, second)) {
            assertEquals(shortBy(funded.project(), id), 0.0, id);
            Entries.approve(funded.project(), id);
        }
        assertEquals(funded.balances(), List.of(0.0, 200.0));
    }

    @Test(description = "The entries list carries the shortfall a draft counts itself and approval forgets it", testName = "a2e6c65d-83fa-4fd8-b1d3-2fc378a9f88b", priority = 7)
    public void theEntriesListCarriesTheShortfallADraftCountsItselfAndApprovalForgetsIt() {
        final @NotNull Funded funded = Funded.with(100);
        final @NotNull String waiting = bought(funded.project(), funded.bank(), 150, true);
        final @NotNull String draft = bought(funded.project(), funded.bank(), 20, false);
        final @NotNull JsonPath listed = given(Api.asAdmin()).get("/projects/" + funded.project() + "/entries").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(listed.getDouble("find { it.id == '" + waiting + "' }.accountShortBy"), listed.getDouble("find { it.id == '" + draft + "' }.accountShortBy")),
                List.of(50.0, 70.0));
        Entries.approve(funded.project(), waiting);
        final @NotNull JsonPath approved = given(Api.asAdmin()).get("/projects/" + funded.project() + "/entries").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(approved.getDouble("find { it.id == '" + waiting + "' }.accountShortBy"), approved.getDouble("find { it.id == '" + draft + "' }.accountShortBy")),
                List.of(0.0, 70.0));
    }

    @Test(description = "A transfer is dated within its project as an entry is", testName = "c1b5e9c9-6502-471e-8025-bfd7a918480b", priority = 8)
    public void aTransferIsDatedWithinItsProjectAsAnEntryIs() {
        final @NotNull LocalDate today = Projects.today();
        final @NotNull String project = Projects.approvedFrom(today.minusDays(15));
        final @NotNull String bank = Accounts.bank(project);
        Entries.sold(project, 1000);
        final @NotNull String treasury = Accounts.named(project, "الخزنة");
        for (final @NotNull LocalDate day : List.of(today.minusDays(16), today.plusDays(1), LocalDate.of(1, 1, 1))) {
            Accounts.transferOn(Api.asAdmin(), project, bank, treasury, 100, day.toString(), "").then().statusCode(400).body("code", equalTo("invalidDate"));
        }
        assertEquals(Accounts.balanceOf(project, treasury), 0.0);
        for (final @NotNull LocalDate day : List.of(today.minusDays(15), today)) {
            Accounts.transferOn(Api.asAdmin(), project, bank, treasury, 100, day.toString(), "").then().statusCode(200);
        }
        assertEquals(Accounts.balanceOf(project, treasury), 200.0);
    }
}
