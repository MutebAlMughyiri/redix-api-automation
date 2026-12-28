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

import java.util.UUID;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static redix.support.Api.refusedAs;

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

        /** The address of the project's transfers. */
        @NotNull String transfers() {
            return "/projects/" + project + "/transfers";
        }

        /** A transfer of amount from the bank to the treasury today, carrying the id its form gave it (findings row 685). */
        @NotNull Map<String, Object> withItsOwnId(final int amount) {
            return Map.of("id", UUID.randomUUID().toString(), "fromAccountId", bank, "toAccountId", treasury, "amount", amount, "date", Projects.today().toString(), "notes", "");
        }

        @NotNull List<Double> balances() {
            return List.of(Accounts.balanceOf(project, bank), Accounts.balanceOf(project, treasury));
        }
    }

    private static @NotNull Person field(final @NotNull String projectId) {
        return People.in(projectId, "addSupplier", "recordEntries", "deleteEntries", "attachInvoices", "seeReports", "chargeAnyAccount");
    }

    /** How much the account of the waiting entry entryId is short of what waits on it, as the inbox says. */
    private static double shortBy(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/pending").then().statusCode(200).extract().jsonPath()
                .getDouble("find { it.id == '" + entryId + "' }.accountShortBy");
    }

    @Test(description = "A transfer moves money between two accounts at once and never the surplus", testName = "373a9a1c-a408-41ef-a55d-cced593b67f2", priority = 1, groups = "UC-040")
    public void aTransferMovesMoneyBetweenTwoAccountsAtOnceAndNeverTheSurplus() {
        final @NotNull Funded funded = Funded.with(5000);
        final double surplus = given(Api.asAdmin()).get("/projects/" + funded.project() + "/summary").then().statusCode(200).extract().jsonPath().getDouble("surplus");
        funded.transfer(100, "").then().statusCode(200);
        assertEquals(funded.balances(), List.of(4900.0, 100.0));
        assertEquals(given(Api.asAdmin()).get("/projects/" + funded.project() + "/summary").then().statusCode(200).extract().jsonPath().getDouble("surplus"), surplus);
    }

    @Test(description = "A transfer is refused where it may not move and nothing moves", testName = "c1d2d51a-dacd-455f-a5fc-1807e4aa0b07", priority = 2, groups = "UC-040")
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

    @Test(description = "An account is deleted only when nothing names it", testName = "d09e52d6-48f5-44ab-8a9f-f7c370f57733", priority = 3, groups = "UC-040")
    public void anAccountIsDeletedOnlyWhenNothingNamesIt() {
        final @NotNull Funded funded = Funded.with(5000);
        funded.transfer(100, "").then().statusCode(200);
        final @NotNull String checked = Accounts.named(funded.project(), "حساب مطابق");
        Accounts.count(funded.project(), Map.of(checked, 0, funded.bank(), 4900, funded.treasury(), 100)).then().statusCode(200);
        final @NotNull String drafted = Accounts.named(funded.project(), "حساب المسودة");
        Entries.purchase(funded.project(), Map.of("accountId", drafted, "amount", 50));
        for (final @NotNull String used : List.of(funded.treasury(), checked, drafted)) {
            refusedAs(given(Api.asAdmin()).delete("/projects/" + funded.project() + "/accounts/" + used), 409, "accountInUse");
        }
        final @NotNull String unused = Accounts.named(funded.project(), "حساب غير مستعمل");
        given(field(funded.project()).asked()).delete("/projects/" + funded.project() + "/accounts/" + unused).then().statusCode(403);
        given(Api.asAdmin()).delete("/projects/" + funded.project() + "/accounts/" + unused).then().statusCode(200);
        assertEquals(Accounts.said(Api.asAdmin(), funded.project(), "?text=" + "غير").subList(0, 2), List.of("accountDeleted حساب غير مستعمل", "accountCreated حساب غير مستعمل"));
    }

    @Test(description = "Transfers and account changes are in the history", testName = "26e0e222-df55-499d-9729-81416cdf2ada", priority = 4, groups = "UC-040")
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

    @Test(description = "A balance moves only with approved entries and may go below zero", testName = "3bb6d1f4-db4d-4071-95e0-2418b33ca406", priority = 5, groups = "UC-040")
    public void aBalanceMovesOnlyWithApprovedEntriesAndMayGoBelowZero() {
        final @NotNull Funded funded = Funded.with(1000);
        Entries.waiting(funded.project(), Map.of("accountId", funded.bank(), "amount", 300));
        Entries.purchase(funded.project(), Map.of("accountId", funded.bank(), "amount", 70));
        assertEquals(Accounts.balanceOf(funded.project(), funded.bank()), 1000.0);
        Entries.approve(funded.project(), Entries.waiting(funded.project(), Map.of("accountId", funded.bank(), "amount", 1500)));
        assertEquals(Accounts.balanceOf(funded.project(), funded.bank()), -500.0);
    }

    @Test(description = "The inbox says by how much what waits is short of its account", testName = "08794fd2-12a4-4eb0-9e92-01452e23d451", priority = 6, groups = "UC-040")
    public void theInboxSaysByHowMuchWhatWaitsIsShortOfItsAccount() {
        final @NotNull Funded funded = Funded.with(1000);
        final @NotNull Map<String, Object> intoTreasury = Entries.purchaseOf(funded.project(), Structure.itemId(funded.project(), Structure.SALE));
        intoTreasury.remove("paymentMethodId");
        intoTreasury.putAll(Map.of("accountId", funded.treasury(), "amount", 500, "submit", true));
        Entries.approve(funded.project(), Entries.record(Api.asAdmin(), funded.project(), intoTreasury).then().statusCode(201).extract().path("id"));
        final @NotNull String covered = Entries.waiting(funded.project(), Map.of("accountId", funded.bank(), "amount", 400));
        assertEquals(shortBy(funded.project(), covered), 0.0);
        final @NotNull String first = Entries.waiting(funded.project(), Map.of("accountId", funded.bank(), "amount", 300));
        final @NotNull String second = Entries.waiting(funded.project(), Map.of("accountId", funded.bank(), "amount", 600));
        final @NotNull Map<String, Object> sale = Entries.purchaseOf(funded.project(), Structure.itemId(funded.project(), Structure.SALE));
        sale.remove("paymentMethodId");
        sale.putAll(Map.of("amount", 9000, "submit", true));
        final @NotNull String coming = Entries.record(Api.asAdmin(), funded.project(), sale).then().statusCode(201).extract().path("id");
        final @NotNull String elsewhere = Entries.waiting(funded.project(), Map.of("accountId", funded.treasury(), "amount", 50));
        final @NotNull Map<String, Double> want = Map.of(covered, 300.0, first, 300.0, second, 300.0, coming, 0.0, elsewhere, 0.0);
        want.forEach((id, shortfall) -> assertEquals(shortBy(funded.project(), id), shortfall, id));
        Accounts.transfer(Api.asAdmin(), funded.project(), funded.treasury(), funded.bank(), 300, "").then().statusCode(200);
        for (final @NotNull String id : List.of(covered, first, second)) {
            assertEquals(shortBy(funded.project(), id), 0.0, id);
            Entries.approve(funded.project(), id);
        }
        assertEquals(funded.balances(), List.of(0.0, 200.0));
    }

    @Test(description = "The entries list carries the shortfall a draft counts itself and approval forgets it", testName = "a2e6c65d-83fa-4fd8-b1d3-2fc378a9f88b", priority = 7, groups = "UC-040")
    public void theEntriesListCarriesTheShortfallADraftCountsItselfAndApprovalForgetsIt() {
        final @NotNull Funded funded = Funded.with(100);
        final @NotNull String waiting = Entries.waiting(funded.project(), Map.of("accountId", funded.bank(), "amount", 150));
        final @NotNull String draft = Entries.purchase(funded.project(), Map.of("accountId", funded.bank(), "amount", 20));
        final @NotNull JsonPath listed = given(Api.asAdmin()).get("/projects/" + funded.project() + "/entries").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(listed.getDouble("find { it.id == '" + waiting + "' }.accountShortBy"), listed.getDouble("find { it.id == '" + draft + "' }.accountShortBy")),
                List.of(50.0, 70.0));
        Entries.approve(funded.project(), waiting);
        final @NotNull JsonPath approved = given(Api.asAdmin()).get("/projects/" + funded.project() + "/entries").then().statusCode(200).extract().jsonPath();
        assertEquals(List.of(approved.getDouble("find { it.id == '" + waiting + "' }.accountShortBy"), approved.getDouble("find { it.id == '" + draft + "' }.accountShortBy")),
                List.of(0.0, 70.0));
    }

    @Test(description = "A transfer is dated within its project as an entry is", testName = "c1b5e9c9-6502-471e-8025-bfd7a918480b", priority = 8, groups = "UC-040")
    public void aTransferIsDatedWithinItsProjectAsAnEntryIs() {
        final @NotNull LocalDate today = Projects.today();
        final @NotNull String project = Projects.approvedFrom(today.minusDays(15));
        final @NotNull String bank = Accounts.bank(project);
        Entries.sold(project, 1000);
        final @NotNull String treasury = Accounts.named(project, "الخزنة");
        for (final @NotNull LocalDate day : List.of(today.minusDays(16), today.plusDays(1), LocalDate.of(1, 1, 1))) {
            refusedAs(Accounts.transferOn(Api.asAdmin(), project, bank, treasury, 100, day.toString(), ""), 400, "invalidDate");
        }
        assertEquals(Accounts.balanceOf(project, treasury), 0.0);
        for (final @NotNull LocalDate day : List.of(today.minusDays(15), today)) {
            Accounts.transferOn(Api.asAdmin(), project, bank, treasury, 100, day.toString(), "").then().statusCode(200);
        }
        assertEquals(Accounts.balanceOf(project, treasury), 200.0);
    }

    @Test(description = "Findings row 685: a transfer sent again with its own id moves the money once", testName = "bd13e398-d5c1-44f5-91f8-0db7e7c4bd69", priority = 9, groups = "UC-040")
    public void aTransferSentAgainWithItsOwnIdMovesTheMoneyOnce() {
        final @NotNull Funded funded = Funded.with(5000);
        final @NotNull Map<String, Object> transfer = funded.withItsOwnId(100);
        given(Api.asAdmin()).body(transfer).post(funded.transfers()).then().statusCode(200);
        given(Api.asAdmin()).body(transfer).post(funded.transfers()).then().statusCode(200);
        assertEquals(funded.balances(), List.of(4900.0, 100.0));
    }

    @Test(description = "Findings row 685: an id another person's transfer holds is refused and nothing moves again", testName = "a46c1fc1-4343-4f60-85cf-71104bd771ec", priority = 10, groups = "UC-040")
    public void anIdAnotherPersonsTransferHoldsIsRefusedAndNothingMovesAgain() {
        final @NotNull Funded funded = Funded.with(5000);
        final @NotNull Map<String, Object> transfer = funded.withItsOwnId(100);
        given(Api.asAdmin()).body(transfer).post(funded.transfers()).then().statusCode(200);
        refusedAs(given(People.in(funded.project(), "transferMoney").asked()).body(transfer).post(funded.transfers()), 409, "transferExists");
        assertEquals(funded.balances(), List.of(4900.0, 100.0));
    }
}
