// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class IssueANumberedPeriodicReportTest {
    /** A table row's line as a PDF's text reads it, right to left: its last cells the entry's day and number. */
    private static final @NotNull Pattern ROW = Pattern.compile("\\d{2}\\.\\d{2}\\.\\d{4} (\\d+)$", Pattern.MULTILINE);

    /** The address of the project's periodic reports. */
    private static @NotNull String reports(final @NotNull String projectId) {
        return "/projects/" + projectId + "/periodic-reports";
    }

    /** Issues the next periodic report as the admin; its number. */
    private static int issued(final @NotNull String projectId) {
        return given(Api.asAdmin()).post(reports(projectId)).then().statusCode(200).extract().path("number");
    }

    private static @NotNull JsonPath read(final @NotNull RequestSpecification as, final @NotNull String path) {
        return given(as).get(path).then().statusCode(200).extract().jsonPath();
    }

    /** What a report says of its expenses: the previous report's, its own, their difference, and its surplus. */
    private static @NotNull List<Double> expensesOf(final @NotNull JsonPath report) {
        return List.of(report.getDouble("previousExpenses"), report.getDouble("expenses"), report.getDouble("expensesDifference"), report.getDouble("surplus"));
    }

    /** What waits, as the summary and the next report say it: the expenses' count and amount, the revenue's count and amount. */
    private static @NotNull List<Double> waitingOf(final @NotNull JsonPath said) {
        return List.of(said.getDouble("waiting.expensesCount"), said.getDouble("waiting.expensesAmount"), said.getDouble("waiting.revenueCount"), said.getDouble("waiting.revenueAmount"),
                said.getDouble("waiting.partnersCount"), said.getDouble("waiting.partnersAmount"));
    }

    @Test(description = "Reports are numbered with no gaps and the next says what waits", testName = "c438cf98-e22f-490d-91f0-ad4f85fae883", priority = 1, groups = "UC-053")
    public void reportsAreNumberedWithNoGapsAndTheNextSaysWhatWaits() {
        final @NotNull String project = Projects.approved();
        Entries.waiting(project, Map.of("amount", 70));
        final @NotNull JsonPath next = read(Api.asAdmin(), reports(project) + "/next");
        assertEquals(next.getInt("number"), 1);
        assertEquals(waitingOf(next), List.of(1.0, 70.0, 0.0, 0.0, 0.0, 0.0));
        assertEquals(List.of(issued(project), issued(project)), List.of(1, 2));
        final @NotNull JsonPath listed = read(Api.asAdmin(), reports(project));
        assertEquals(listed.getList("number"), List.of(2, 1));
        assertEquals(listed.getList("expenses", Double.class), List.of(0.0, 0.0));
        for (final @NotNull String file : List.of("", "/pdf", "/xlsx")) {
            given(Api.asAdmin()).get(reports(project) + "/3" + file).then().statusCode(404);
        }
    }

    @Test(description = "An entry approved later leaves the issued report as it was and is new in the next", testName = "c8577794-12f6-4535-9fee-9894cc957150", priority = 2, groups = "UC-053")
    public void anEntryApprovedLaterLeavesTheIssuedReportAsItWasAndIsNewInTheNext() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100));
        final int first = issued(project);
        Entries.approved(project, Map.of("amount", 40));
        final int second = issued(project);
        final @NotNull String rows = "items.find { it.itemName == '" + Structure.ITEM + "' }.tables[0].rows.isNew";
        final @NotNull JsonPath one = read(Api.asAdmin(), reports(project) + "/" + first);
        assertEquals(expensesOf(one), List.of(0.0, 100.0, 100.0, -100.0));
        assertEquals(one.getList(rows), List.of(true));
        final @NotNull JsonPath two = read(Api.asAdmin(), reports(project) + "/" + second);
        assertEquals(expensesOf(two), List.of(100.0, 140.0, 40.0, -140.0));
        assertEquals(two.getList(rows), List.of(false, true));
    }

    @Test(description = "A reports summary adds up as the statement does", testName = "24c7bd35-cee5-4c4d-9563-7c8ddddbbf41", priority = 3, groups = "UC-053")
    public void aReportsSummaryAddsUpAsTheStatementDoes() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 300));
        Entries.waiting(project, Map.of("amount", 5));
        final @NotNull JsonPath report = read(Api.asAdmin(), reports(project) + "/" + issued(project));
        assertEquals(List.of(report.getDouble("revenue"), report.getDouble("capital"), report.getDouble("netProfit"), report.getDouble("expenses"), report.getDouble("surplus"),
                report.getDouble("pendingCount"), report.getDouble("pendingAmount")), List.of(0.0, 1000.0, -300.0, 300.0, 700.0, 1.0, 5.0));
        assertEquals(report.getDouble("categories.find { it.name == 'العظم' }.total"), 300.0);
    }

    @Test(description = "What waits is expenses and revenue with partners money apart and the summary the next and the issued report agree", testName = "ebfa8b2d-9949-4d8b-bf55-0b9602f5c5be", priority = 4, groups = "UC-053")
    public void whatWaitsIsExpensesAndRevenueWithPartnersMoneyApartAndTheSummaryTheNextAndTheIssuedReportAgree() {
        final @NotNull String project = Projects.approved();
        Entries.waitingOnBothSides(project);
        final @NotNull List<Double> waiting = List.of(1.0, 5.0, 1.0, 70.0, 2.0, 200.0);
        assertEquals(waitingOf(read(Api.asAdmin(), "/projects/" + project + "/summary")), waiting);
        assertEquals(waitingOf(read(Api.asAdmin(), reports(project) + "/next")), waiting);
        final @NotNull JsonPath report = read(Api.asAdmin(), reports(project) + "/" + issued(project));
        assertEquals(List.of(report.getDouble("pendingCount"), report.getDouble("pendingAmount"), report.getDouble("pendingRevenueCount"), report.getDouble("pendingRevenueAmount"),
                report.getDouble("pendingPartnersCount"), report.getDouble("pendingPartnersAmount")), waiting);
    }

    @Test(description = "The report screens open for whoever sees reports and for no one else", testName = "a297a99d-3a15-45c8-a695-239a0b0a953c", priority = 5, groups = "UC-053")
    public void theReportScreensOpenForWhoeverSeesReportsAndForNoOneElse() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115));
        issued(project);
        final @NotNull RequestSpecification reader = People.in(project, "seeReports", "seeItemReports").asked();
        final @NotNull RequestSpecification other = People.in(project, "recordEntries", "recordRevenue", "transferMoney").asked();
        for (final @NotNull String route : List.of(reports(project), reports(project) + "/next", reports(project) + "/1", "/projects/" + project + "/reports/items/" + Structure.itemId(project, Structure.ITEM))) {
            given(reader).get(route).then().statusCode(200);
            given(other).get(route).then().statusCode(403);
        }
    }

    @Test(description = "Issuing needs generate reports and every file its see and download permissions", testName = "15bf2c0c-62d9-42ec-aab6-52da0d8e54b4", priority = 6, groups = "UC-053")
    public void issuingNeedsGenerateReportsAndEveryFileItsSeeAndDownloadPermissions() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.ITEM);
        Entries.approved(project, Map.of("amount", 115));
        final @NotNull String contract = Contracts.add(project, item, "مؤسسة الإتقان");
        final @NotNull String payment = Entries.payment(project, item, contract, 100, false);
        Entries.submit(project, payment);
        Entries.approve(project, payment);
        issued(project);
        final @NotNull RequestSpecification generator = People.in(project, "generateReports", "seeReports", "seeItemReports", "seeContractReports", "seeVat", "downloadReports",
                "downloadVatStatement").asked();
        final @NotNull RequestSpecification other = People.in(project, "seeReports", "transferMoney").asked();
        final @NotNull RequestSpecification downloader = People.in(project, "downloadReports", "downloadVatStatement").asked();
        final @NotNull String reports = "/projects/" + project + "/reports/";
        final @NotNull Map<String, String> begins = Map.of(reports(project) + "/1/pdf", "%PDF", reports(project) + "/1/xlsx", "PK", reports + "items/" + item + "/pdf", "%PDF",
                reports + "items/" + item + "/xlsx", "PK", reports + "contracts/" + contract + "/pdf", "%PDF", reports + "contracts/" + contract + "/xlsx", "PK",
                "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter(), "PK");
        begins.forEach((route, begin) -> {
            final byte @NotNull [] file = given(generator).get(route).then().statusCode(200).extract().asByteArray();
            assertEquals(new String(file, 0, begin.length(), StandardCharsets.ISO_8859_1), begin, route);
            given(other).get(route).then().statusCode(403);
            given(downloader).get(route).then().statusCode(403);
        });
        given(other).post(reports(project)).then().statusCode(403);
        assertEquals(given(generator).post(reports(project)).then().statusCode(200).extract().<Integer>path("number"), 2);
    }

    @Test(description = "An issued report keeps the columns it was issued with when a column is renamed", testName = "0238357f-4bb1-4907-a4be-4bcad87ef533", priority = 7, groups = "UC-053")
    public void anIssuedReportKeepsTheColumnsItWasIssuedWithWhenAColumnIsRenamed() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100));
        final @NotNull String first = reports(project) + "/" + issued(project);
        final @NotNull String columns = "items.find { it.itemName == '" + Structure.ITEM + "' }.tables[0].columns.name";
        final @NotNull List<String> before = read(Api.asAdmin(), first).getList(columns);
        assertTrue(before.contains("المورد"), before.toString());
        given(Api.asAdmin()).body(Map.of("name", "Vendor", "showInReports", true)).put("/projects/" + project + "/columns/" + Structure.columnId(project, "المورد")).then().statusCode(200);
        assertTrue(Structure.columns(project).getList("name").contains("Vendor"));
        assertEquals(read(Api.asAdmin(), first).getList(columns), before);
    }

    @Test(description = "A report issued with entries waiting on both sides is made as a PDF", testName = "17cb890f-9988-416e-b623-77f8edd8d858", priority = 8, groups = "UC-053")
    public void aReportIssuedWithEntriesWaitingOnBothSidesIsMadeAsAPdf() {
        final @NotNull String project = Projects.approved();
        Entries.waitingOnBothSides(project);
        assertEquals(waitingOf(read(Api.asAdmin(), reports(project) + "/next")), List.of(1.0, 5.0, 1.0, 70.0, 2.0, 200.0));
        final int number = issued(project);
        final byte @NotNull [] pdf = given(Api.asAdmin()).get(reports(project) + "/" + number + "/pdf").then().statusCode(200).extract().asByteArray();
        assertEquals(new String(pdf, 0, 4, StandardCharsets.ISO_8859_1), "%PDF");
    }

    @Test(description = "The next report carries the latest count of the accounts, as the latest reconciliation reads it", testName = "276b1fe6-1a02-43e9-a2fb-a0a22cae881e", priority = 9, groups = "UC-053")
    public void theNextReportCarriesTheLatestCountOfTheAccounts() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100));
        Accounts.count(project, Map.of(Accounts.bank(project), 150)).then().statusCode(200);
        final @NotNull JsonPath next = read(Api.asAdmin(), reports(project) + "/next");
        final @NotNull JsonPath latest = read(Api.asAdmin(), "/projects/" + project + "/reconciliations/latest");
        assertEquals(next.getString("reconciliation.at"), latest.getString("at"));
        assertEquals(List.of(next.getDouble("reconciliation.actualTotal"), next.getDouble("reconciliation.surplus"), next.getDouble("reconciliation.difference")), List.of(150.0, -100.0, 250.0));
    }

    @Test(description = "The next report of a project never counted carries no count, at the zero moment", testName = "7886c6a6-5bbb-4c91-84bf-885d266c577b", priority = 10, groups = "UC-053")
    public void theNextReportOfAProjectNeverCountedCarriesNoCountAtTheZeroMoment() {
        final @NotNull JsonPath next = read(Api.asAdmin(), reports(Projects.approved()) + "/next");
        assertEquals(next.getString("reconciliation.at"), "0001-01-01T00:00:00Z");
        assertEquals(next.getDouble("reconciliation.actualTotal"), 0.0);
        assertEquals(next.getList("reconciliation.balances.findAll { it.wasChecked }"), List.of());
    }

    @Test(description = "An issued reports PDF is the same file on every download, and another reports PDF is its own", testName = "6e0deafe-add7-4957-81d2-5c766ef00ec5",
            priority = 11, groups = "UC-053")
    public void anIssuedReportsPdfIsTheSameFileOnEveryDownloadAndAnotherReportsPdfIsItsOwn() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100));
        final int first = issued(project);
        Entries.approved(project, Map.of("amount", 250));
        final int second = issued(project);
        final byte @NotNull [] firstPdf = pdf(project, first);
        final byte @NotNull [] secondPdf = pdf(project, second);
        assertEquals(new String(secondPdf, 0, 4, StandardCharsets.ISO_8859_1), "%PDF");
        assertEquals(pdf(project, first), firstPdf, "the report's PDF, kept once made, is the file every download reads");
        assertFalse(Arrays.equals(firstPdf, secondPdf), "each report's PDF is kept apart from every other's");
    }

    @Test(description = "A report of 2,500 entries, laid out two hundred rows at a time, is one PDF holding every row once and in order, its parts cut at a page boundary so no page of the item is short but its last",
            testName = "7b1c6a1e-e26f-4f22-b0bd-7fff3d9fb44f", priority = 17, groups = "UC-053")
    public void aReportOf2500EntriesHoldsEveryRowOnceInOrderAndNoShortPageBetweenItsParts() {
        final @NotNull String project = Projects.approved();
        Entries.many(project, 2500);
        final @NotNull List<List<Integer>> pages = rowsOnEachPage(pdf(project, issued(project))).stream().filter(rows -> !rows.isEmpty()).toList();
        assertEquals(pages.stream().flatMap(List::stream).toList(), IntStream.rangeClosed(1, 2500).boxed().toList(), "every entry's row once, in order");
        final @NotNull List<Integer> counts = pages.stream().map(List::size).toList();
        assertTrue(counts.subList(1, counts.size() - 1).stream().allMatch(count -> count.equals(Collections.max(counts))),
                "every page of the item between its first, under its title, and its last holds as many rows as a page holds: " + counts);
    }

    @Test(description = "Five PDFs asked at the same moment, beyond the three the server makes together, wait their turn and each arrives whole: none is refused",
            testName = "3aaa0d9a-d532-4b3d-ab0f-39bac9b0318a", priority = 18, groups = "UC-053")
    public void fivePdfsAskedAtOnceWaitTheirTurnAndEachArrivesWhole() throws Exception {
        final @NotNull String project = Projects.approved();
        final @NotNull List<Integer> numbers = new ArrayList<>();
        for (int report = 1; report <= 5; report++) {
            Entries.approved(project, Map.of("amount", 100 * report));
            numbers.add(issued(project));
        }
        final @NotNull CountDownLatch ready = new CountDownLatch(1);
        final @NotNull List<Future<byte[]>> answers = new ArrayList<>();
        try (final @NotNull ExecutorService five = Executors.newFixedThreadPool(5)) {
            for (final int number : numbers) {
                answers.add(five.submit(() -> {
                    ready.await();
                    return pdf(project, number);
                }));
            }
            ready.countDown();
            final @NotNull List<byte[]> files = new ArrayList<>();
            for (final @NotNull Future<byte[]> answer : answers) {
                files.add(answer.get());
            }
            for (final byte @NotNull [] file : files) {
                assertEquals(new String(file, 0, 4, StandardCharsets.ISO_8859_1), "%PDF", "each PDF arrives whole");
            }
            assertEquals(files.stream().map(Arrays::hashCode).distinct().count(), 5L, "each report's own PDF");
        }
    }

    /** The entry numbers of the table rows on each page of a report's PDF, in order: a row's line ends with its day and then its number. */
    private static @NotNull List<List<Integer>> rowsOnEachPage(final byte @NotNull [] pdf) {
        try (final PDDocument document = Loader.loadPDF(pdf)) {
            final @NotNull PDFTextStripper text = new PDFTextStripper();
            text.setSortByPosition(true);
            final @NotNull List<List<Integer>> pages = new ArrayList<>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                text.setStartPage(page);
                text.setEndPage(page);
                pages.add(ROW.matcher(text.getText(document)).results().map(row -> Integer.parseInt(row.group(1))).toList());
            }
            return pages;
        } catch (final IOException e) {
            throw new UncheckedIOException("the report's PDF cannot be read", e);
        }
    }

    /** The PDF of projectId's report numbered number, as the admin downloads it. */
    private static byte @NotNull [] pdf(final @NotNull String projectId, final int number) {
        return given(Api.asAdmin()).get(reports(projectId) + "/" + number + "/pdf").then().statusCode(200).extract().asByteArray();
    }

    @Test(description = "A report carries each account as the approved entries say and the difference the latest count found on its day", testName = "45551884-81b6-49dc-b508-51fcb5169c7d", priority = 12, groups = "UC-053")
    public void aReportCarriesEachAccountAsTheApprovedEntriesSayAndTheDifferenceTheLatestCountFoundOnItsDay() {
        final @NotNull String project = Projects.approved();
        final @NotNull String partner = partnerOf(project);
        Entries.moved(project, partner, false, 1000);
        final @NotNull String bank = Accounts.bank(project);
        Accounts.transfer(Api.asAdmin(), project, bank, Accounts.named(project, "كاش"), 300, "").then().statusCode(200);
        final @NotNull String countedAt = Accounts.count(project, Map.of(bank, 650.50)).then().statusCode(200).extract().path("at");
        Entries.moved(project, partner, false, 500);
        final @NotNull JsonPath report = read(Api.asAdmin(), reports(project) + "/" + issued(project));
        assertEquals(List.of(balanceOn(report, Accounts.BANK), balanceOn(report, "كاش"), report.getDouble("accountsTotal"), report.getDouble("reconciliationDifference")),
                List.of(1200.0, 300.0, 1500.0, -49.5));
        assertEquals(report.getString("reconciledAt"), countedAt);
    }

    @Test(description = "An entry approved after a count that already saw its money is counted once on the report", testName = "a6e5a950-52ad-4b09-8194-f535acba35f9", priority = 13, groups = "UC-053")
    public void anEntryApprovedAfterACountThatAlreadySawItsMoneyIsCountedOnceOnTheReport() {
        final @NotNull String project = Projects.approved();
        final @NotNull String partner = partnerOf(project);
        Entries.moved(project, partner, false, 1000);
        final @NotNull String late = Entries.capital(project, partner, Api.asAdmin(), false, 500);
        Entries.submit(project, late);
        Accounts.count(project, Map.of(Accounts.bank(project), 1500)).then().statusCode(200);
        Entries.approve(project, late);
        final @NotNull JsonPath report = read(Api.asAdmin(), reports(project) + "/" + issued(project));
        assertEquals(List.of(balanceOn(report, Accounts.BANK), report.getDouble("accountsTotal"), report.getDouble("reconciliationDifference")), List.of(1500.0, 1500.0, 500.0));
    }

    @Test(description = "Approving a payout and issuing again lowers its accounts line by it and leaves the difference where the count put it",
            testName = "0594ef16-39c5-47ea-bcb4-d51e00c22c3a", priority = 14, groups = "UC-053")
    public void approvingAPayoutAndIssuingAgainLowersItsAccountsLineByItAndLeavesTheDifferenceWhereTheCountPutIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull String partner = partnerOf(project);
        Entries.moved(project, partner, false, 1000);
        Accounts.count(project, Map.of(Accounts.bank(project), 990)).then().statusCode(200);
        final @NotNull JsonPath before = read(Api.asAdmin(), reports(project) + "/" + issued(project));
        Entries.distributed(project, Structure.addDistribution(project, "شريك", partner), 300);
        final @NotNull JsonPath after = read(Api.asAdmin(), reports(project) + "/" + issued(project));
        assertEquals(List.of(balanceOn(before, Accounts.BANK), before.getDouble("reconciliationDifference")), List.of(1000.0, -10.0));
        assertEquals(List.of(balanceOn(after, Accounts.BANK), after.getDouble("reconciliationDifference")), List.of(700.0, -10.0));
    }

    /** The table of the partner شريك added to projectId's رأس المال. */
    private static @NotNull String partnerOf(final @NotNull String projectId) {
        Structure.addCapital(projectId, "شريك");
        return Structure.tableId(projectId, Structure.CAPITAL, "شريك");
    }

    /** The balance report carries for the account named name. */
    private static double balanceOn(final @NotNull JsonPath report, final @NotNull String name) {
        return report.getDouble("accounts.find { it.name == '" + name + "' }.balance");
    }

    @Test(description = "Findings row 685: an issue sent again with the number it showed issues one report", testName = "ca389962-a6e6-4741-8a2a-65e32bd35b0f", priority = 15, groups = "UC-053")
    public void anIssueSentAgainWithTheNumberItShowedIssuesOneReport() {
        final @NotNull String project = Projects.approved();
        final int shown = read(Api.asAdmin(), reports(project) + "/next").getInt("number");
        final int first = given(Api.asAdmin()).post(reports(project) + "?number=" + shown).then().statusCode(200).extract().path("number");
        final int again = given(Api.asAdmin()).post(reports(project) + "?number=" + shown).then().statusCode(200).extract().path("number");
        assertEquals(List.of(first, again), List.of(shown, shown));
        assertEquals(read(Api.asAdmin(), reports(project)).getList("$").size(), 1);
    }

    @Test(description = "Findings row 685: an issue naming the number after the latest issues it", testName = "c0b38a4f-35d5-4697-a818-0562d6153b9a", priority = 16, groups = "UC-053")
    public void anIssueNamingTheNumberAfterTheLatestIssuesIt() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).post(reports(project) + "?number=1").then().statusCode(200);
        assertEquals((int) given(Api.asAdmin()).post(reports(project) + "?number=2").then().statusCode(200).extract().path("number"), 2);
        assertEquals(read(Api.asAdmin(), reports(project)).getList("$").size(), 2);
    }
}
