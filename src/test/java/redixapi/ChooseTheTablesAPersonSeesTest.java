// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.users.NewPerson;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.Files;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ChooseTheTablesAPersonSeesTest {
    /**
     * A project whose purchases item has its first table and «الأعمدة», with an approved purchase in each, and a person who records, approves,
     * sees, issues and downloads the periodic reports and downloads the VAT statement there (redix-api #106).
     */
    private record Sighted(@NotNull String project, @NotNull String item, @NotNull String own, @NotNull String group, @NotNull String seenEntry,
                           @NotNull String unseenEntry, @NotNull Person person) {
        static @NotNull Sighted made() {
            final @NotNull String project = Projects.approved();
            final @NotNull String item = Structure.itemId(project, Structure.ITEM);
            final @NotNull String own = Structure.firstTableId(project, item);
            final @NotNull String group = Structure.addTable(project, item, "الأعمدة");
            final @NotNull Person person = People.in(project, "recordEntries", "describeEntries", "approveEntries", "seeApprovals", "seeReports", "generateReports", "downloadReports", "seeItemReports", "seeContractReports", "seeVat", "downloadVatStatement", "chargeAnyAccount");
            return new Sighted(project, item, own, group, approvedIn(project, item, own), approvedIn(project, item, group), person);
        }

        /** Unticks table for the person, as their manager. */
        void untick(final @NotNull String table) {
            People.seeTables(project, person.id(), false, table).then().statusCode(200);
        }

        /** Ticks table again for the person, as their manager. */
        void tick(final @NotNull String table) {
            People.seeTables(project, person.id(), true, table).then().statusCode(200);
        }

        /** The ids of the entries «القيود» shows the person. */
        @NotNull List<String> listed() {
            return given(person.asked()).get("/projects/" + project + "/entries").then().statusCode(200).extract().jsonPath().getList("id");
        }

        /** The ids of the tables of the item the person is offered. */
        @NotNull List<String> offered() {
            return given(person.asked()).get("/projects/" + project + "/items/" + item + "/tables").then().statusCode(200).extract().jsonPath().getList("id");
        }
    }

    /** A purchase the admin recorded into table, sent and approved. */
    private static @NotNull String approvedIn(final @NotNull String project, final @NotNull String item, final @NotNull String table) {
        final @NotNull String entry = Entries.draftIn(project, item, table);
        Entries.submit(project, entry);
        Entries.approve(project, entry);
        return entry;
    }

    @Test(description = "An unticked tables entries are neither listed nor found", testName = "adb7d931-6807-4044-a0e5-3b0bc850e4f7", priority = 1, groups = "UC-009")
    public void anUntickedTablesEntriesAreNeitherListedNorFound() {
        final @NotNull Sighted sighted = Sighted.made();
        assertTrue(sighted.listed().containsAll(List.of(sighted.seenEntry(), sighted.unseenEntry())), "before any unticking the person does not see both");

        sighted.untick(sighted.group());

        assertTrue(sighted.listed().contains(sighted.seenEntry()) && !sighted.listed().contains(sighted.unseenEntry()), "the person's entries: " + sighted.listed());
        final @NotNull String unseen = "/projects/" + sighted.project() + "/entries/" + sighted.unseenEntry();
        given(sighted.person().asked()).get(unseen).then().statusCode(404);
        given(sighted.person().asked()).get(unseen + "/row").then().statusCode(404);
        given(sighted.person().asked()).get("/projects/" + sighted.project() + "/entries/" + sighted.seenEntry()).then().statusCode(200);
        given(sighted.person().asked()).body(Map.of("description", "x")).put(unseen + "/description").then().statusCode(404);
        given(sighted.person().asked()).delete(unseen).then().statusCode(404);
        given(Api.asAdmin()).get(unseen).then().statusCode(200);
    }

    @Test(description = "The summary the balances and the item report count only the tables one sees", testName = "70aa007f-b61a-4d8c-bc45-6e267ba453e7", priority = 2, groups = "UC-009")
    public void theSummaryTheBalancesAndTheItemReportCountOnlyTheTablesOneSees() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull String project = "/projects/" + sighted.project();
        final double amount = given(Api.asAdmin()).get(project + "/entries/" + sighted.unseenEntry()).then().statusCode(200).extract().jsonPath().getDouble("entry.amount");

        sighted.untick(sighted.group());

        final double managers = given(Api.asAdmin()).get(project + "/summary").then().statusCode(200).extract().jsonPath().getDouble("expenses");
        final double persons = given(sighted.person().asked()).get(project + "/summary").then().statusCode(200).extract().jsonPath().getDouble("expenses");
        assertEquals(managers - persons, amount, 0.001, "the summary's expenses");
        final double managersBalance = given(Api.asAdmin()).get(project + "/accounts").then().statusCode(200).extract().jsonPath().getDouble("[0].balance");
        final double personsBalance = given(sighted.person().asked()).get(project + "/accounts").then().statusCode(200).extract().jsonPath().getDouble("[0].balance");
        assertEquals(personsBalance - managersBalance, amount, 0.001, "the account's balance");
        final @NotNull JsonPath report = given(sighted.person().asked()).get(project + "/reports/items/" + sighted.item()).then().statusCode(200).extract().jsonPath();
        final @NotNull List<String> tables = report.getList("tables.id");
        assertTrue(tables.contains(sighted.own()) && !tables.contains(sighted.group()), "the item report's tables: " + tables);
        final double itemTotal = given(Api.asAdmin()).get(project + "/reports/items/" + sighted.item()).then().statusCode(200).extract().jsonPath().getDouble("total");
        assertEquals(itemTotal - report.getDouble("total"), amount, 0.001, "the item report's total");
    }

    @Test(description = "The VAT statement is for whoever sees every table", testName = "22682c6a-752c-4489-993e-e171efca968f", priority = 3, groups = "UC-009")
    public void theVatStatementIsForWhoeverSeesEveryTable() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull List<String> paths = Stream.of("", "/xlsx", "/zip").map(file -> "/projects/" + sighted.project() + "/vat-statement" + file + Projects.quarter()).toList();
        for (final @NotNull String path : paths) {
            assertNotEquals(given(sighted.person().asked()).get(path).statusCode(), 403, "refused while every table is seen: " + path);
        }

        sighted.untick(sighted.group());

        for (final @NotNull String path : paths) {
            given(sighted.person().asked()).get(path).then().statusCode(403);
        }
    }

    @Test(description = "The periodic report is read, issued and downloaded by whoever holds each permission whatever tables they see",
            testName = "a5ed83f1-7ccd-4e09-838f-2f3a6d35faea", priority = 3, groups = "UC-009")
    public void thePeriodicReportIsReadIssuedAndDownloadedByWhoeverHoldsEachPermissionWhateverTablesTheySee() {
        final @NotNull Sighted sighted = Sighted.made();
        sighted.untick(sighted.group());
        final @NotNull String reports = "/projects/" + sighted.project() + "/periodic-reports";

        assertEquals(given(sighted.person().asked()).post(reports).then().statusCode(200).extract().<Integer>path("number"), 1);
        for (final String path : List.of("", "/next", "/1", "/1/pdf", "/1/xlsx")) {
            given(sighted.person().asked()).get(reports + path).then().statusCode(200);
        }
        final @NotNull List<String> sheet = given(Api.asAdmin()).get(reports + "/1").then().statusCode(200).extract().jsonPath()
                .getList("items.find { it.itemId == '" + sighted.item() + "' }.tables.id");
        assertTrue(sheet.containsAll(List.of(sighted.own(), sighted.group())), "the issued item sheet left out a table its issuer does not see: " + sheet);
    }

    @Test(description = "A table is offered until unticked and a tick brings it back", testName = "7499d941-7b7f-42df-b17e-2c18ce0b6927", priority = 4, groups = "UC-009")
    public void aTableIsOfferedUntilUntickedAndATickBringsItBack() {
        final @NotNull Sighted sighted = Sighted.made();
        assertTrue(sighted.offered().contains(sighted.group()), "the group is not offered before unticking");

        sighted.untick(sighted.group());

        assertFalse(sighted.offered().contains(sighted.group()), "an unticked group is offered");
        final @NotNull Map<String, Object> body = Entries.purchaseOf(sighted.project(), sighted.item());
        body.put("tableId", sighted.group());
        refusedAs(Entries.record(sighted.person().asked(), sighted.project(), body), 400, "unknownTable");
        sighted.untick(sighted.group());
        sighted.tick(sighted.group());
        assertTrue(sighted.offered().contains(sighted.group()) && sighted.listed().contains(sighted.unseenEntry()), "ticking again did not bring the group back");
        People.seeTables(sighted.project(), sighted.person().id(), false, UUID.randomUUID().toString()).then().statusCode(404);
    }

    @Test(description = "Only those who see an entrys table are told of it", testName = "35dd35a4-f8ba-4e68-a2aa-e879d8174f35", priority = 5, groups = "UC-009")
    public void onlyThoseWhoSeeAnEntrysTableAreToldOfIt() {
        final @NotNull Sighted sighted = Sighted.made();
        sighted.untick(sighted.group());
        final int told = told(sighted.person());

        final @NotNull String intoGroup = Entries.draftIn(sighted.project(), sighted.item(), sighted.group());
        Entries.submit(sighted.project(), intoGroup);
        assertEquals(told(sighted.person()), told, "the person was told of an entry of a table they do not see");

        final @NotNull String intoGeneral = Entries.draftIn(sighted.project(), sighted.item(), sighted.own());
        Entries.submit(sighted.project(), intoGeneral);
        assertEquals(told(sighted.person()), told + 1, "the person was not told of an entry they see");
        assertEquals(given(sighted.person().asked()).get("/projects/" + sighted.project() + "/entries/pending").then().statusCode(200).extract().jsonPath().getList("id"),
                List.of(intoGeneral));
    }

    private static int told(final @NotNull Person person) {
        return given(person.asked()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("$").size();
    }

    @Test(description = "A new person starts unticked from what the form left unticked", testName = "edc20de5-1966-4dfc-b285-d0e4d525ec0f", priority = 6, groups = "UC-009")
    public void aNewPersonStartsUntickedFromWhatTheFormLeftUnticked() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull String users = "/projects/" + sighted.project() + "/users";

        refusedAs(given(Api.asAdmin()).body(newPerson(UUID.randomUUID().toString())).post(users), 400, "unknownTable");
        final @NotNull String added = given(Api.asAdmin()).body(newPerson(sighted.group())).post(users).then().statusCode(201).extract().path("id");

        final @NotNull JsonPath listed = given(Api.asAdmin()).get(users).then().statusCode(200).extract().jsonPath();
        assertEquals(listed.getList("find { it.id == '" + added + "' }.projects[0].unseenTables"), List.of(sighted.group()));
        sighted.untick(sighted.group());
        sighted.tick(sighted.group());
        final @NotNull List<String> said = History.said(Api.asAdmin(), sighted.project(), "");
        assertTrue(said.contains("taken tableSight الأعمدة") && said.contains("given tableSight الأعمدة"), "«سجل المشروع»: " + said);
    }

    /** A new person's form, holding RecordEntries and unticked from unseen. */
    private static @NotNull NewPerson newPerson(final @NotNull String unseen) {
        return People.request("recordEntries").unseenTableIds(List.of(unseen)).build();
    }

    @Test(description = "The tables list holds every table for a manager and the seen ones for anyone else", testName = "7aba3afe-56ff-4e8c-bb3a-46bb92e1c041", priority = 7, groups = "UC-009")
    public void theTablesListHoldsEveryTableForAManagerAndTheSeenOnesForAnyoneElse() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull String project = "/projects/" + sighted.project();
        sighted.untick(sighted.group());
        final @NotNull String manager = given(Api.asAdmin()).get(project + "/users").then().statusCode(200).extract()
                .path("find { it.projects[0].permissions.contains('tickTables') }.id");

        People.seeTables(sighted.project(), manager, false, sighted.group()).then().statusCode(200);

        final @NotNull List<String> persons = given(sighted.person().asked()).get(project + "/tables").then().statusCode(200).extract().jsonPath()
                .getList("collectMany { it.items }.collectMany { it.tables }.id");
        final @NotNull List<String> managers = given(Api.asAdmin()).get(project + "/tables").then().statusCode(200).extract().jsonPath()
                .getList("collectMany { it.items }.collectMany { it.tables }.id");
        assertTrue(persons.contains(sighted.own()) && !persons.contains(sighted.group()), "the person's tables list an unseen group");
        assertTrue(managers.containsAll(List.of(sighted.own(), sighted.group())), "a manager unticked from the group no longer lists it");
        assertEquals(given(sighted.person().asked()).get("/projects").then().statusCode(200).extract()
                .path("find { it.id == '" + sighted.project() + "' }.unseenTables"), List.of(sighted.group()));
    }

    @Test(description = "A contractors payment is its contracts to see", testName = "9f6f7e01-ad49-4499-a118-c3a7798e2045", priority = 8, groups = "UC-009")
    public void aContractorsPaymentIsItsContractsToSee() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull String item = Structure.itemId(sighted.project(), Structure.EMPTY_ITEM);
        final @NotNull String contract = Contracts.add(sighted.project(), item, "Contractor " + UUID.randomUUID().toString().substring(0, 8));
        final @NotNull String payment = Entries.payment(sighted.project(), item, contract, 300, false);
        Entries.submit(sighted.project(), payment);
        Entries.approve(sighted.project(), payment);
        final @NotNull String report = "/projects/" + sighted.project() + "/reports/contracts/" + contract;

        sighted.untick(contract);

        assertFalse(sighted.listed().contains(payment), "the person lists the payment of a contract they do not see");
        given(sighted.person().asked()).get(report).then().statusCode(404);
        sighted.tick(contract);
        assertTrue(sighted.listed().contains(payment), "ticked again, the person does not list the payment");
        given(sighted.person().asked()).get(report).then().statusCode(200);
    }

    @Test(description = "An unticked tables files are not found", testName = "db14a5c7-9192-4dfd-b77a-0135a36c4a73", priority = 9, groups = "UC-009")
    public void anUntickedTablesFilesAreNotFound() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull String seenInvoice = invoiceOn(sighted.project(), sighted.seenEntry());
        final @NotNull String unseenInvoice = invoiceOn(sighted.project(), sighted.unseenEntry());
        final @NotNull String document = uploaded(sighted.project(), Files.pdf(2048), "application/pdf");
        final @NotNull String name = "Contract " + UUID.randomUUID().toString().substring(0, 8);
        given(Api.asAdmin()).body(Map.of("name", name, "itemId", Structure.itemId(sighted.project(), Structure.EMPTY_ITEM), "value", 10000, "attachmentIds",
                List.of(document))).post("/projects/" + sighted.project() + "/contracts").then().statusCode(200);
        final @NotNull String contract = given(Api.asAdmin()).get("/projects/" + sighted.project() + "/contracts").then().statusCode(200).extract()
                .path("find { it.name == '" + name + "' }.id");

        sighted.untick(sighted.group());
        sighted.untick(contract);

        final @NotNull String files = "/projects/" + sighted.project() + "/attachments/";
        given(sighted.person().asked()).get(files + unseenInvoice).then().statusCode(404);
        given(sighted.person().asked()).get(files + document).then().statusCode(404);
        given(sighted.person().asked()).get(files + seenInvoice).then().statusCode(200);
        given(Api.asAdmin()).get(files + unseenInvoice).then().statusCode(200);
        sighted.tick(contract);
        given(sighted.person().asked()).get(files + document).then().statusCode(200);
    }

    /** A file the admin uploaded to the project; its id. */
    private static @NotNull String uploaded(final @NotNull String project, final byte @NotNull [] file, final @NotNull String type) {
        return Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "file", file, type).then().statusCode(201).extract().path("id");
    }

    /** A picture the admin attached to entry as its invoice; its id. */
    private static @NotNull String invoiceOn(final @NotNull String project, final @NotNull String entry) {
        final @NotNull String invoice = uploaded(project, Files.png(2048), "image/png");
        given(Api.asAdmin()).body(Map.of("attachmentId", invoice)).post("/projects/" + project + "/entries/" + entry + "/invoice").then().statusCode(200);
        return invoice;
    }

    @Test(description = "The actual balances are recorded only by whoever sees every table", testName = "3f8e9502-80c1-423b-ae2c-78e68a9deb7a", priority = 10, groups = "UC-009")
    public void theActualBalancesAreRecordedOnlyByWhoeverSeesEveryTable() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull Person checker = People.in(sighted.project(), "reconcileAccounts");
        final @NotNull String bank = Accounts.bank(sighted.project());
        Accounts.count(checker.asked(), sighted.project(), Map.of(bank, 100)).then().statusCode(200);
        People.seeTables(sighted.project(), checker.id(), false, sighted.group()).then().statusCode(200);
        Accounts.count(checker.asked(), sighted.project(), Map.of(bank, 100)).then().statusCode(403);
    }

    /** A person in the project who reads its entries, its account history and its approval history, every table seen until one is unticked for them. */
    private static @NotNull Person readerIn(final @NotNull String project) {
        return People.in(project, "seeOthersEntries", "seeAccountHistory", "seeApprovalHistory");
    }

    /** How many lines of the project's account history asked says an approved entry took out of an account. */
    private static int entriesTakenOut(final @NotNull RequestSpecification asked, final @NotNull String project) {
        return given(asked).get("/projects/" + project + "/accounts/history").then().statusCode(200).extract().jsonPath().getList("findAll { it.kind == 'entryOut' }").size();
    }

    @Test(description = "redix-api #232 R11: the account history leaves out an entry of a table the person was unticked from", testName = "5b03f0ad-2d11-4046-84d0-effe2b754d93", priority = 11, groups = "UC-009")
    public void theAccountHistoryLeavesOutAnEntryOfATableThePersonWasUntickedFrom() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull Person reader = readerIn(sighted.project());
        final int every = entriesTakenOut(Api.asAdmin(), sighted.project());
        assertEquals(entriesTakenOut(reader.asked(), sighted.project()), every, "before any unticking the reader does not see every entry's line");

        People.seeTables(sighted.project(), reader.id(), false, sighted.group()).then().statusCode(200);

        assertEquals(entriesTakenOut(reader.asked(), sighted.project()), every - 1, "the unticked table's entry is in the reader's account history");
        assertEquals(entriesTakenOut(Api.asAdmin(), sighted.project()), every, "the manager's account history lost a line");
    }

    /** The tables the project's approval history names to asked, a line each, as it writes them: a table beside its item. */
    private static @NotNull List<String> decidedTables(final @NotNull RequestSpecification asked, final @NotNull String project) {
        return given(asked).get("/projects/" + project + "/approvals/history").then().statusCode(200).extract().jsonPath().getList("table");
    }

    @Test(description = "redix-api #232 R11: the approval history leaves out an entry of a table the person was unticked from", testName = "ea0834f9-2b4f-4e30-9c12-1eead999b1c8", priority = 12, groups = "UC-009")
    public void theApprovalHistoryLeavesOutAnEntryOfATableThePersonWasUntickedFrom() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull Person reader = readerIn(sighted.project());
        final @NotNull String group = Structure.tableName(sighted.project(), sighted.item(), sighted.group());
        final @NotNull List<String> every = decidedTables(Api.asAdmin(), sighted.project());
        final @NotNull List<String> seen = every.stream().filter(table -> !table.contains(group)).toList();
        assertEquals(seen.size(), every.size() - 1, "the manager's approval history names " + group + " once: " + every);
        assertEquals(decidedTables(reader.asked(), sighted.project()), every, "before any unticking the reader does not see every decision");

        People.seeTables(sighted.project(), reader.id(), false, sighted.group()).then().statusCode(200);

        assertEquals(decidedTables(reader.asked(), sighted.project()), seen, "the reader's approval history still names " + group);
        assertEquals(decidedTables(Api.asAdmin(), sighted.project()), every, "the manager's approval history lost a decision");
    }

    /** How many entries of the project asked sees, by the count under the entries' filters. */
    private static int entriesSeen(final @NotNull RequestSpecification asked, final @NotNull String project) {
        return given(asked).get("/projects/" + project + "/entries/count").then().statusCode(200).extract().path("seen");
    }

    @Test(description = "redix-api #232 R11: the entries count leaves out the entries of a table the person was unticked from", testName = "0e87d079-d15b-4782-841e-3c549e26a88b", priority = 13, groups = "UC-009")
    public void theEntriesCountLeavesOutTheEntriesOfATableThePersonWasUntickedFrom() {
        final @NotNull Sighted sighted = Sighted.made();
        final @NotNull Person reader = readerIn(sighted.project());
        final int every = entriesSeen(Api.asAdmin(), sighted.project());
        assertEquals(entriesSeen(reader.asked(), sighted.project()), every, "before any unticking the reader does not count every entry");

        People.seeTables(sighted.project(), reader.id(), false, sighted.group()).then().statusCode(200);

        assertEquals(entriesSeen(reader.asked(), sighted.project()), every - 1, "the unticked table's entry is in the reader's count");
        assertEquals(entriesSeen(Api.asAdmin(), sighted.project()), every, "the manager's count lost an entry");
    }
}
