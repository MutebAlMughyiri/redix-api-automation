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
import redix.support.Paging;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Routes;
import redix.support.Structure;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ManageAccountsAndCashCustodiesTest {
    private static final @NotNull String RETIRED = "accounts have no opening balance since 10 Nov 2026 (redix-api 0073f6f, redix-app #89): money enters an account only through "
            + "entries and transfers";

    private static @NotNull String accounts(final @NotNull String projectId) {
        return "/projects/" + projectId + "/accounts";
    }

    private static @NotNull Response add(final @NotNull String projectId, final @NotNull String type, final @NotNull String name, final @NotNull String custodianId) {
        final @NotNull Map<String, Object> body = new HashMap<>(Map.of("type", type, "name", name));
        if (!custodianId.isEmpty()) {
            body.put("custodianId", custodianId);
        }
        return given(Api.asAdmin()).body(body).post(accounts(projectId));
    }

    private static @NotNull JsonPath listed(final @NotNull String projectId) {
        return given(Api.asAdmin()).get(accounts(projectId)).then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull String added(final @NotNull String projectId, final @NotNull String type, final @NotNull String name, final @NotNull String custodianId) {
        add(projectId, type, name, custodianId).then().statusCode(200);
        return listed(projectId).getString("find { it.name == '" + name + "' }.id");
    }

    private static @NotNull Response edit(final @NotNull String projectId, final @NotNull String accountId, final @NotNull String name, final @NotNull String custodianId) {
        final @NotNull Map<String, Object> body = new HashMap<>(Map.of("name", name));
        if (!custodianId.isEmpty()) {
            body.put("custodianId", custodianId);
        }
        return given(Api.asAdmin()).body(body).put(accounts(projectId) + "/" + accountId);
    }

    private static @NotNull List<String> offeredTo(final @NotNull Person person, final @NotNull String projectId) {
        return given(person.asked()).get(accounts(projectId) + "/offered").then().statusCode(200).extract().path("name");
    }

    private static final @NotNull String BANK = "حساب المؤسسة", TREASURY = "الخزنة";

    /** Every line moneyMoved writes, newest first. */
    private static final @NotNull List<String> EVERY_KIND = List.of("check 700", "entryOut " + BANK + " 300", "transfer " + BANK + " " + TREASURY + " 400",
            "accountCreated " + TREASURY, "entryIn " + BANK + " 1000", "accountCreated " + BANK);

    /** A project whose first account is the bank حساب المؤسسة; its id. */
    private static @NotNull String banked() {
        final @NotNull String project = Projects.approved();
        Accounts.named(project, BANK);
        return project;
    }

    /** Every kind of line of money in projectId: 1000 sold into its bank, the treasury added and 400 moved to it, a purchase of 300 paid from the bank, and a
     * count of what both held. The treasury's id. */
    private static @NotNull String moneyMoved(final @NotNull String projectId) {
        Entries.sold(projectId, 1000);
        final @NotNull String treasury = Accounts.named(projectId, TREASURY);
        Accounts.transfer(Api.asAdmin(), projectId, Accounts.bank(projectId), treasury, 400, "").then().statusCode(200);
        Entries.approved(projectId, Map.of("amount", 300));
        Accounts.count(projectId, Map.of(Accounts.bank(projectId), 300, treasury, 400)).then().statusCode(200);
        return treasury;
    }

    private static @NotNull List<Object> lineIds(final @NotNull Person person, final @NotNull String projectId, final @NotNull String query) {
        return Accounts.history(person.asked(), projectId, query).stream().map(line -> line.get("id")).toList();
    }

    @Test(description = "Finance adds a bank account with its opening balance", testName = "60b84ca4-2ff6-47d7-a5f6-e8e9dff7757e", priority = 1, groups = "UC-015")
    public void financeAddsABankAccountWithItsOpeningBalance() {
        final @NotNull String project = Projects.approved();
        add(project, "bank", "  Bank A  ", "").then().statusCode(200);
        final @NotNull JsonPath bank = listed(project).setRootPath("find { it.name == 'Bank A' }");
        assertEquals(bank.getString("type"), "bank");
        assertEquals(bank.getDouble("balance"), 0.0, "an account holds nothing until money moves into it");
        assertEquals(bank.getString("custodianId"), "");
        assertTrue(bank.getBoolean("isActive"));
        assertFalse(bank.getBoolean("isUsed"), "an account nothing names is not used");
    }

    @Test(description = "Finance adds a cash custody held by someone in the project", testName = "f926d554-b580-4616-80d9-42b113bf5e28", priority = 2, groups = "UC-015")
    public void financeAddsACashCustodyHeldBySomeoneInTheProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person custodian = People.in(project);
        added(project, "cashCustody", "Site cash", custodian.id());
        final @NotNull JsonPath custody = listed(project).setRootPath("find { it.name == 'Site cash' }");
        assertEquals(custody.getString("type"), "cashCustody");
        assertEquals(custody.getString("custodianId"), custodian.id());
        assertFalse(custody.getString("custodianName").isEmpty());
    }

    @Test(description = "A bank account may have a custodian", testName = "5aad66ae-b2ca-4230-a1d8-3e68b4f7a235", priority = 3, groups = "UC-015")
    public void aBankAccountMayHaveACustodian() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person custodian = People.in(project);
        added(project, "bank", "Bank A", custodian.id());
        assertEquals(listed(project).getString("find { it.name == 'Bank A' }.custodianId"), custodian.id());
    }

    @Test(description = "An overdrawn account may open below zero", testName = "8f840cad-c9ce-4e22-be72-1405d7f98e4c", priority = 4, enabled = false, groups = "UC-015")
    public void anOverdrawnAccountMayOpenBelowZero() {
        throw new AssertionError(RETIRED);
    }

    @Test(description = "A cash custody needs a custodian", testName = "104dc725-fd06-4bc3-b9e7-15f5bfdc65dd", priority = 5, groups = "UC-015")
    public void aCashCustodyNeedsACustodian() {
        final @NotNull String project = Projects.approved();
        refusedAs(add(project, "cashCustody", "Site cash", ""), 400, "custodianRequired");
        assertEquals(listed(project).getList("name"), List.of());
    }

    @Test(description = "An edit cannot leave a cash custody with nobody", testName = "6abdeb7d-0185-4b08-930e-87d90bd3b3b5", priority = 6, groups = "UC-015")
    public void anEditCannotLeaveACashCustodyWithNobody() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person custodian = People.in(project);
        final @NotNull String custody = added(project, "cashCustody", "Site cash", custodian.id());
        refusedAs(edit(project, custody, "Site cash", ""), 400, "custodianRequired");
        assertEquals(listed(project).getString("find { it.id == '" + custody + "' }.custodianId"), custodian.id());
    }

    @Test(description = "A custodian must be in the project", testName = "e6bf7092-60e5-4492-901c-2e77f2e1c8c4", priority = 7, groups = "UC-015")
    public void aCustodianMustBeInTheProject() {
        final @NotNull String project = Projects.approved();
        refusedAs(add(project, "cashCustody", "Site cash", People.in(Projects.approved()).id()), 400, "unknownCustodian");
        final @NotNull String bank = added(project, "bank", "Bank A", "");
        refusedAs(edit(project, bank, "Bank A", People.in(Projects.approved()).id()), 400, "unknownCustodian");
    }

    @Test(description = "An account needs a name of at most100 characters", testName = "5d22d102-34db-40d8-bf77-15c9a9c3db56", priority = 8, groups = "UC-015")
    public void anAccountNeedsANameOfAtMost100Characters() {
        final @NotNull String project = Projects.approved();
        refusedAs(add(project, "bank", "a".repeat(101), ""), 400, "invalidName");
        refusedAs(add(project, "bank", "  ", ""), 400, "invalidName");
        final @NotNull String bank = added(project, "bank", "a".repeat(100), "");
        refusedAs(edit(project, bank, "", ""), 400, "invalidName");
        refusedAs(edit(project, bank, "   ", ""), 400, "invalidName");
        refusedAs(edit(project, bank, "a".repeat(101), ""), 400, "invalidName");
        assertEquals(listed(project).getString("find { it.id == '" + bank + "' }.name"), "a".repeat(100));
    }

    @Test(description = "An opening balance has two decimals and a limit", testName = "6046e2fd-3070-4306-b970-a10642f04ce3", priority = 9, enabled = false, groups = "UC-015")
    public void anOpeningBalanceHasTwoDecimalsAndALimit() {
        throw new AssertionError(RETIRED);
    }

    @Test(description = "An edit changes the name the opening balance and the custodian", testName = "4f823c2b-f305-46f8-9192-9418f326f7aa", priority = 10, enabled = false, groups = "UC-015")
    public void anEditChangesTheNameTheOpeningBalanceAndTheCustodian() {
        throw new AssertionError(RETIRED + "; an edit of the name and the custodian is the 11th test, the type's staying the 3rd");
    }

    @Test(description = "An edit can leave a bank account with nobody", testName = "e5c90d3b-fb51-4f56-8972-dcb1001fea87", priority = 11, groups = "UC-015")
    public void anEditCanLeaveABankAccountWithNobody() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = added(project, "bank", "Bank A", People.in(project).id());
        edit(project, bank, "Bank A Main", "").then().statusCode(200);
        final @NotNull JsonPath edited = listed(project).setRootPath("find { it.id == '" + bank + "' }");
        assertEquals(edited.getString("name"), "Bank A Main");
        assertEquals(edited.getString("custodianId"), "");
        assertEquals(edited.getString("type"), "bank");
    }

    @Test(description = "A changed opening balance is in the history old and new", testName = "d929184e-4c6b-4994-a5af-b0b10737412e", priority = 12, enabled = false, groups = "UC-015")
    public void aChangedOpeningBalanceIsInTheHistoryOldAndNew() {
        throw new AssertionError(RETIRED);
    }

    @Test(description = "An opening balance cannot change once the account has an entry", testName = "197ff5d5-697f-4a76-b483-c80363a313f4", priority = 13, enabled = false, groups = "UC-015")
    public void anOpeningBalanceCannotChangeOnceTheAccountHasAnEntry() {
        throw new AssertionError(RETIRED);
    }

    @Test(description = "An account with an entry still changes its name", testName = "8d2cedd3-ad6e-4fc6-b830-30e98878f43e", priority = 14, groups = "UC-015")
    public void anAccountWithAnEntryStillChangesItsName() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        final @NotNull String bank = listed(project).getString("[0].id");
        edit(project, bank, "Renamed bank", "").then().statusCode(200);
        assertEquals(listed(project).getString("find { it.id == '" + bank + "' }.name"), "Renamed bank");
    }

    @Test(description = "A disabled account leaves entry and stays on the list", testName = "fe6c8def-a6fb-410a-a575-8d311e999826", priority = 15, groups = "UC-015")
    public void aDisabledAccountLeavesEntryAndStaysOnTheList() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person finance = People.in(project, "recordEntries", "chargeAnyAccount");
        final @NotNull String bank = added(project, "bank", "Bank A", "");
        given(Api.asAdmin()).post(accounts(project) + "/" + bank + "/disable").then().statusCode(200);
        assertFalse(offeredTo(finance, project).contains("Bank A"));
        assertEquals(listed(project).getString("find { it.id == '" + bank + "' }.isActive"), "false");
    }

    @Test(description = "Enabling brings an account back into entry", testName = "87ab739a-9794-4a89-a89c-eccf149f4529", priority = 16, groups = "UC-015")
    public void enablingBringsAnAccountBackIntoEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person finance = People.in(project, "recordEntries", "chargeAnyAccount");
        final @NotNull String bank = added(project, "bank", "Bank A", "");
        given(Api.asAdmin()).post(accounts(project) + "/" + bank + "/disable").then().statusCode(200);
        given(Api.asAdmin()).post(accounts(project) + "/" + bank + "/enable").then().statusCode(200);
        assertTrue(offeredTo(finance, project).contains("Bank A"));
    }

    @Test(description = "Banks come first then in the order they were added", testName = "fbe62904-c704-4887-930e-a7f1e29cbfe4", priority = 17, groups = "UC-015")
    public void banksComeFirstThenInTheOrderTheyWereAdded() {
        final @NotNull String project = Projects.approved();
        final @NotNull String custodian = People.in(project).id();
        added(project, "cashCustody", "Cash one", custodian);
        added(project, "bank", "Bank one", "");
        added(project, "cashCustody", "Cash two", custodian);
        added(project, "bank", "Bank two", "");
        assertEquals(listed(project).getList("name"), List.of("Bank one", "Bank two", "Cash one", "Cash two"));
    }

    @Test(description = "A custodian sees their custody and every other account without changing them", testName = "b1f0d897-deb9-447e-9bd6-941ec1085882", priority = 18, groups = "UC-015")
    public void aCustodianSeesTheirCustodyAndEveryOtherAccountWithoutChangingThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person custodian = People.in(project, "recordEntries");
        final @NotNull String custody = added(project, "cashCustody", "Site cash", custodian.id());
        added(project, "bank", "Bank A", "");
        final @NotNull JsonPath seen = given(custodian.asked()).get(accounts(project)).then().statusCode(200).extract().jsonPath();
        assertEquals(seen.getList("name"), List.of("Bank A", "Site cash"));
        assertTrue(seen.getBoolean("find { it.id == '" + custody + "' }.isMine"));
        assertFalse(seen.getBoolean("find { it.name == 'Bank A' }.isMine"));
        given(custodian.asked()).body(Map.of("name", "Mine")).put(accounts(project) + "/" + custody).then().statusCode(403);
        given(custodian.asked()).post(accounts(project) + "/" + custody + "/disable").then().statusCode(403);
    }

    @Test(description = "Field is offered only the accounts they hold", testName = "de546f5b-46b4-4eaf-a149-7b9a666e8a06", priority = 19, groups = "UC-015")
    public void fieldIsOfferedOnlyTheAccountsTheyHold() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries");
        added(project, "cashCustody", "Site cash", field.id());
        added(project, "bank", "Bank A", "");
        assertEquals(offeredTo(field, project), List.of("Site cash"));
    }

    @Test(description = "Field holding nothing is offered nothing", testName = "b8bf4cc2-a8d3-4a70-afc6-1c9d843c578e", priority = 20, groups = "UC-015")
    public void fieldHoldingNothingIsOfferedNothing() {
        final @NotNull String project = Projects.approved();
        added(project, "bank", "Bank A", "");
        assertEquals(offeredTo(People.in(project, "recordEntries"), project), List.of());
    }

    @Test(description = "Field is not offered a disabled account they hold", testName = "07252876-0ff9-4dbc-8d3a-b21fb006f4e2", priority = 21, groups = "UC-015")
    public void fieldIsNotOfferedADisabledAccountTheyHold() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries");
        final @NotNull String custody = added(project, "cashCustody", "Site cash", field.id());
        given(Api.asAdmin()).post(accounts(project) + "/" + custody + "/disable").then().statusCode(200);
        assertEquals(offeredTo(field, project), List.of());
    }

    @Test(description = "Finance is offered every active account", testName = "7537216d-22cb-42ea-931e-b3737160cad8", priority = 22, groups = "UC-015")
    public void financeIsOfferedEveryActiveAccount() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person finance = People.in(project, "recordEntries", "chargeAnyAccount");
        added(project, "cashCustody", "Site cash", People.in(project).id());
        added(project, "bank", "Bank A", "");
        final @NotNull String gone = added(project, "bank", "Closed bank", "");
        given(Api.asAdmin()).post(accounts(project) + "/" + gone + "/disable").then().statusCode(200);
        assertEquals(offeredTo(finance, project), List.of("Bank A", "Site cash"));
        assertTrue(Routes.of("GET", "/projects/{projectId}/accounts/offered").description().contains("its rule also checks ChargeAnyAccount"));
    }

    @Test(description = "One projects accounts are never anothers", testName = "9c1ef0bd-e29c-4e11-803a-58332f6291a2", priority = 23, groups = "UC-015")
    public void oneProjectsAccountsAreNeverAnothers() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirs = added(other, "bank", "Their bank", "");
        assertEquals(listed(project).getList("name"), List.of());
        edit(project, theirs, "Taken", "").then().statusCode(404);
        given(Api.asAdmin()).post(accounts(project) + "/" + theirs + "/disable").then().statusCode(404);
        given(Api.asAdmin()).delete(accounts(project) + "/" + theirs).then().statusCode(404);
        assertEquals(listed(other).getList("name"), List.of("Their bank"));
    }

    @Test(description = "A finished project refuses every change and stays readable", testName = "3a7e588e-7b29-4326-ab78-ab2ddafab341", priority = 24, groups = "UC-015")
    public void aFinishedProjectRefusesEveryChangeAndStaysReadable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = added(project, "bank", "Bank A", "");
        Projects.close(project);
        refusedAs(add(project, "bank", "Second bank", ""), 409, "projectFinished");
        refusedAs(edit(project, bank, "Renamed", ""), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).post(accounts(project) + "/" + bank + "/disable"), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).delete(accounts(project) + "/" + bank), 409, "projectFinished");
        assertEquals(listed(project).getList("name"), List.of("Bank A"));
    }

    @Test(description = "Everyone with access reads accounts and only finance changes them", testName = "c7fd4902-89ef-46b6-a78e-d4278a70d8ef", priority = 25, groups = "UC-015")
    public void everyoneWithAccessReadsAccountsAndOnlyFinanceChangesThem() {
        final @NotNull String project = Projects.approved();
        added(project, "bank", "Bank A", "");
        final @NotNull Person reader = People.in(project);
        given(reader.asked()).get(accounts(project)).then().statusCode(200).body("name", equalTo(List.of("Bank A")));
        given(reader.asked()).body(Map.of("type", "bank", "name", "Mine")).post(accounts(project)).then().statusCode(403);
        given(People.in(project, "addAccounts").asked()).body(Map.of("type", "bank", "name", "Ours")).post(accounts(project)).then().statusCode(200);
        given(People.in(Projects.approved()).asked()).get(accounts(project)).then().statusCode(403);
    }

    @Test(description = "The members list names each active person once with nothing else", testName = "b503ea49-b087-43d3-b865-c519e7df54a9", priority = 26, groups = "UC-015")
    public void theMembersListNamesEachActivePersonOnceWithNothingElse() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person active = People.in(project, "recordEntries", "attachInvoices");
        final @NotNull Person inactive = People.in(project);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + inactive.id() + "/disable").then().statusCode(200);
        final @NotNull JsonPath members = given(Api.asAdmin()).get("/projects/" + project + "/members").then().statusCode(200).extract().jsonPath();
        final @NotNull List<String> ids = members.getList("id");
        assertTrue(ids.contains(active.id()) && !ids.contains(inactive.id()));
        assertEquals(ids.stream().distinct().count(), (long) ids.size());
        assertEquals(members.getMap("[0]").keySet(), Set.of("id", "displayName"));
    }

    @Test(description = "Everyone with access reads the members and nobody else", testName = "1bc1aa06-6807-4bbf-a537-46ee73d5e0e4", priority = 27, groups = "UC-015")
    public void everyoneWithAccessReadsTheMembersAndNobodyElse() {
        final @NotNull String project = Projects.approved();
        given(People.in(project).asked()).get("/projects/" + project + "/members").then().statusCode(200);
        given(People.in(Projects.approved()).asked()).get("/projects/" + project + "/members").then().statusCode(403);
        given(Api.anonymous()).get("/projects/" + project + "/members").then().statusCode(401);
    }

    @Test(description = "A member reads every kind of account line with who and when newest first", testName = "3f966af0-8625-41f7-959f-9ea5170a06b0", priority = 28, groups = "UC-015")
    public void aMemberReadsEveryKindOfAccountLineWithWhoAndWhenNewestFirst() {
        final @NotNull String project = banked();
        moneyMoved(project);
        final @NotNull Person reader = People.in(project, "seeReports");
        assertEquals(Accounts.said(reader.asked(), project, ""), EVERY_KIND);
        final @NotNull List<Map<String, Object>> lines = Accounts.history(reader.asked(), project, "");
        final @NotNull Object admin = lines.getFirst().get("by");
        for (int i = 0; i < lines.size(); i++) {
            final @NotNull Map<String, Object> line = lines.get(i);
            assertEquals(line.get("by"), admin, line.toString());
            assertTrue(Duration.between(Instant.parse(line.get("at").toString()), Instant.now()).abs().toMinutes() < 5, line.toString());
            assertTrue(i == 0 || ((Number) line.get("id")).longValue() < ((Number) lines.get(i - 1).get("id")).longValue(), line.toString());
        }
    }

    @Test(description = "Each project reads only its own account lines", testName = "523b9221-282f-4e0b-a21f-d2d4e5191bf8", priority = 29, groups = "UC-015")
    public void eachProjectReadsOnlyItsOwnAccountLines() {
        final @NotNull String first = banked();
        moneyMoved(first);
        final @NotNull String second = banked();
        moneyMoved(second);
        final @NotNull Person both = People.in(first);
        People.addExisting(second, both.email()).then().statusCode(201);
        final @NotNull List<Object> ours = lineIds(both, first, "");
        final @NotNull List<Object> theirs = lineIds(both, second, "");
        assertFalse(ours.stream().anyMatch(theirs::contains), ours + " " + theirs);
        assertEquals(Accounts.said(both.asked(), first, ""), EVERY_KIND);
        assertEquals(Accounts.said(both.asked(), second, ""), EVERY_KIND);
        assertEquals(lineIds(both, first, "?before=" + theirs.getFirst()), ours);
    }

    @Test(description = "Someone outside is refused and another projects account is unknown", testName = "d2c8d0d2-2700-4ec1-971f-a51973e37e2b", priority = 30, groups = "UC-015")
    public void someoneOutsideIsRefusedAndAnotherProjectsAccountIsUnknown() {
        final @NotNull String project = banked();
        final @NotNull String other = banked();
        given(People.in(other).asked()).get(accounts(project) + "/history").then().statusCode(403);
        refusedAs(given(Api.asAdmin()).get(accounts(project) + "/history?account=" + Accounts.bank(other)), 400, "unknownAccount");
        final @NotNull Person removed = People.in(project);
        given(removed.asked()).get(accounts(project) + "/history").then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + removed.id() + "/permissions/readProject").then().statusCode(200);
        given(removed.asked()).get(accounts(project) + "/history").then().statusCode(403);
    }

    @Test(description = "A deleted accounts lines stay in its project with its name", testName = "5c4b0d01-125c-499d-be42-eaa2270a6b9d", priority = 31, groups = "UC-015")
    public void aDeletedAccountsLinesStayInItsProjectWithItsName() {
        final @NotNull String project = banked();
        final @NotNull String other = banked();
        given(Api.asAdmin()).delete(accounts(project) + "/" + Accounts.named(project, "احتياطي")).then().statusCode(200);
        assertEquals(Accounts.said(Api.asAdmin(), project, ""), List.of("accountDeleted احتياطي", "accountCreated احتياطي", "accountCreated " + BANK));
        assertEquals(Accounts.said(Api.asAdmin(), other, ""), List.of("accountCreated " + BANK));
    }

    @Test(description = "Drafts sends and rejections are not account lines", testName = "b2e09fec-2b17-4e9b-b4d9-f7eed78393c6", priority = 32, groups = "UC-015")
    public void draftsSendsAndRejectionsAreNotAccountLines() {
        final @NotNull String project = banked();
        Entries.draft(project);
        Entries.waiting(project);
        Entries.rejected(project);
        assertEquals(Accounts.said(Api.asAdmin(), project, ""), List.of("accountCreated " + BANK));
    }

    @Test(description = "One accounts history keeps its own lines", testName = "6850d742-b9d6-4b3d-9b4b-939b0d1b305c", priority = 33, groups = "UC-015")
    public void oneAccountsHistoryKeepsItsOwnLines() {
        final @NotNull String project = banked();
        final @NotNull String treasury = moneyMoved(project);
        assertEquals(Accounts.said(Api.asAdmin(), project, "?account=" + treasury), List.of("check 700", "transfer " + BANK + " " + TREASURY + " 400", "accountCreated " + TREASURY));
    }

    @Test(description = "By narrows the account history to one persons lines", testName = "123252b9-05bf-4ca9-9070-f39e725e6e40", priority = 34, groups = "UC-015")
    public void byNarrowsTheAccountHistoryToOnePersonsLines() {
        final @NotNull String project = banked();
        Entries.sold(project, 1000);
        final @NotNull String treasury = Accounts.named(project, TREASURY);
        final @NotNull Person mover = People.in(project, "transferMoney");
        Accounts.transfer(mover.asked(), project, Accounts.bank(project), treasury, 100, "").then().statusCode(200);
        assertEquals(Accounts.said(Api.asAdmin(), project, "?by=" + mover.id()), List.of("transfer " + BANK + " " + TREASURY + " 100"));
    }

    @Test(description = "A page holds the caller's number of rows and a search reads Arabic alike", testName = "75cd10d7-987a-4aea-a149-84899d509c3a", priority = 35, groups = "UC-015")
    public void aPageHoldsTheCallersNumberOfRowsAndASearchReadsArabicAlike() {
        final @NotNull String project = banked();
        final @NotNull String bank = Accounts.bank(project);
        final int size = Paging.configured().size();
        final int toggles = size / 2 + 2;
        // The bank's own line, and two for each time it is disabled and enabled again.
        final int lines = 1 + 2 * toggles;
        for (int i = 0; i < toggles; i++) {
            for (final @NotNull String action : List.of("disable", "enable")) {
                given(Api.asAdmin()).post(accounts(project) + "/" + bank + "/" + action).then().statusCode(200);
            }
        }
        for (final @NotNull String text : List.of("", "المؤسسه")) {
            final @NotNull List<Map<String, Object>> first = Accounts.history(Api.asAdmin(), project, "?text=" + text);
            final @NotNull List<Map<String, Object>> next = Accounts.history(Api.asAdmin(), project, "?text=" + text + "&before=" + first.getLast().get("id"));
            assertEquals(List.of(first.size(), next.size()), List.of(size, lines - size), text);
        }
        Entries.sold(project, 1000);
        final @NotNull String cash = Accounts.named(project, TREASURY);
        given(Api.asAdmin()).body(Map.of("name", "كاش مع مدير المشروع")).put(accounts(project) + "/" + cash).then().statusCode(200);
        assertTrue(Accounts.said(Api.asAdmin(), project, "?text=" + "مُدير").getFirst().contains("كاش مع مدير المشروع"));
        assertEquals(Accounts.said(Api.asAdmin(), project, "?text=" + "1,000"), List.of("entryIn " + BANK + " 1000"));
    }

    @Test(description = "An entrys money is a line only for whoever sees its table", testName = "ef561ad0-5731-4105-bb4d-dde9f3d8ece4", priority = 36, groups = "UC-015")
    public void anEntrysMoneyIsALineOnlyForWhoeverSeesItsTable() {
        final @NotNull String project = banked();
        Structure.addCapital(project, "خالد");
        final @NotNull String table = Structure.tableId(project, Structure.CAPITAL, "خالد");
        final @NotNull String moved = Entries.capital(project, table, Api.asAdmin(), false, 5000);
        Entries.submit(project, moved);
        Entries.approve(project, moved);
        final @NotNull Person narrowed = People.in(project);
        People.seeTables(project, narrowed.id(), false, table).then().statusCode(200);
        assertFalse(Accounts.said(narrowed.asked(), project, "").contains("entryIn " + BANK + " 5000"));
        assertTrue(Accounts.said(People.in(project).asked(), project, "").contains("entryIn " + BANK + " 5000"));
    }

    @Test(description = "An edit changes the name and the custodian and is in the history", testName = "38cf018d-d296-4af4-9e13-fb317ed5797d", priority = 37, groups = "UC-015")
    public void anEditChangesTheNameAndTheCustodianAndIsInTheHistory() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person first = People.in(project);
        final @NotNull Person second = People.in(project);
        final @NotNull String custody = added(project, "cashCustody", "كاش مع B", first.id());
        final @NotNull String card = added(project, "bank", "البطاقة", first.id());
        edit(project, custody, "كاش مع D", second.id()).then().statusCode(200);
        edit(project, card, "البطاقة", "").then().statusCode(200);
        final @NotNull JsonPath listed = listed(project);
        assertEquals(List.of(listed.getString("find { it.id == '" + custody + "' }.custodianId"), listed.getString("find { it.id == '" + custody + "' }.type"),
                listed.getString("find { it.id == '" + card + "' }.custodianId")), List.of(second.id(), "cashCustody", ""));
        final @NotNull Map<String, Object> renamed = History.of(Api.asAdmin(), project, "").stream().filter(line -> "كاش مع D".equals(line.get("name"))).findFirst().orElseThrow();
        assertEquals(List.of(renamed.get("action"), renamed.get("nameWas")), List.of("changed", "كاش مع B"));
    }

    @Test(description = "An edit is PUT and a POST to it is refused", testName = "30b93b3c-071e-42f9-a9cd-48d9b07f11d1", priority = 38, groups = "UC-015")
    public void anEditIsPutAndAPostToItIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = added(project, "bank", "حساب المؤسسة", "");
        given(Api.asAdmin()).body(Map.of("name", "الحساب الجديد")).post("/projects/" + project + "/accounts/" + bank).then().statusCode(405);
        assertEquals(listed(project).getString("find { it.id == '" + bank + "' }.name"), "حساب المؤسسة");
        edit(project, bank, "الحساب الجديد", "").then().statusCode(200);
        assertEquals(listed(project).getString("find { it.id == '" + bank + "' }.name"), "الحساب الجديد");
    }

    @Test(description = "A delete is DELETE and the old delete route is gone", testName = "e47ec7a8-8d7b-4043-9835-12b8660989bf", priority = 39, groups = "UC-015")
    public void aDeleteIsDeleteAndTheOldDeleteRouteIsGone() {
        final @NotNull String project = Projects.approved();
        added(project, "bank", "حساب المؤسسة", "");
        final @NotNull String spare = added(project, "bank", "احتياطي", "");
        given(Api.asAdmin()).post("/projects/" + project + "/accounts/" + spare + "/delete").then().statusCode(404);
        assertTrue(listed(project).getList("id").contains(spare), "the old route deleted the account");
        given(Api.asAdmin()).delete("/projects/" + project + "/accounts/" + spare).then().statusCode(200);
        assertFalse(listed(project).getList("id").contains(spare), "the DELETE left the account");
    }

    @Test(description = "Whoever reads the project reads the accounts revenue may come into", testName = "441ba2c3-c936-4076-a5d7-02ec36ea28d1", priority = 40, groups = "UC-015")
    public void whoeverReadsTheProjectReadsTheAccountsRevenueMayComeInto() {
        final @NotNull String project = Projects.approved();
        added(project, "cashCustody", "Site cash", People.in(project).id());
        added(project, "bank", "Bank A", "");
        final @NotNull String gone = added(project, "bank", "Closed bank", "");
        given(Api.asAdmin()).post(accounts(project) + "/" + gone + "/disable").then().statusCode(200);
        final @NotNull Person recorder = People.bare(project, "recordRevenue");
        given(recorder.asked()).get(accounts(project)).then().statusCode(403);
        assertEquals(given(recorder.asked()).get(accounts(project) + "/offered/revenue").then().statusCode(200).extract().path("name"), List.of("Bank A", "Site cash"));
    }

    @Test(description = "Findings row 727: only an entry's line of the account history carries its entry's kind", testName = "0bead08c-95ab-4a73-905b-7bc7aa24904b", priority = 41, groups = "UC-015")
    public void onlyAnEntrysLineOfTheAccountHistoryCarriesItsEntrysKind() {
        final @NotNull String project = banked();
        moneyMoved(project);
        assertEquals(Accounts.history(Api.asAdmin(), project, "").stream().map(line -> line.get("kind") + " " + line.getOrDefault("entryKind", "none")).toList(),
                List.of("check none", "entryOut purchase", "transfer none", "accountCreated none", "entryIn revenue", "accountCreated none"));
    }
}
