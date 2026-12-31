// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.Files;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;
import redix.support.Workbook;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static redix.support.Api.refusedAs;

public class BuildTheVatStatementForAPeriodTest {
    @Test(description = "The statement lists the approved purchases per quarter", testName = "41aac227-a5c1-4b8b-8493-9518a941f7d9", priority = 1, groups = "UC-056")
    public void theStatementListsTheApprovedPurchasesPerQuarter() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100.01, "supplierId", Suppliers.add(project, "شركة النخيل", "325856719869553"), "description", "بلاط"));
        Entries.approved(project, Map.of("amount", 50, "description", ""));
        Entries.waiting(project, Map.of("amount", 30));
        Entries.approved(project, Map.of("amount", 15, "movement", "minus", "description", "مرتجع"));
        final @NotNull String removed = Entries.approved(project, Map.of("amount", 70));
        given(People.in(project, "seeReports", "removeApprovedEntries").asked()).delete("/projects/" + project + "/entries/" + removed).then().statusCode(200);
        final @NotNull LocalDate today = Projects.today();
        final @NotNull LocalDate lastQuarter = today.withDayOfMonth(15).withMonth((today.getMonthValue() - 1) / 3 * 3 + 1).minusMonths(3);
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx?from=" + lastQuarter + "&to=" + today);
        assertEquals(book.sheets().size(), 2);
        assertEquals(book.row(book.sheets().get(0), 3).get(0), "الإجمالي");
        final @NotNull String day = String.valueOf(Workbook.day(today));
        final @NotNull String sheet = book.sheets().get(1);
        assertEquals(List.of(book.cells(sheet, 3, "A", "B", "C", "D", "I"), book.cells(sheet, 4, "A", "B", "C", "D", "I"), book.cells(sheet, 5, "A", "B", "C", "D", "I")), List.of(
                List.of(day, "شركة النخيل", "بلاط", "325856719869553", "100.01"), List.of(day, "", Structure.ITEM, "", "50"), List.of(day, "", "مرتجع", "", "-15")));
        assertEquals(book.row(sheet, 6).get(0), "الإجمالي");
        refusedAs(given(Api.asAdmin()).get("/projects/" + project + "/vat-statement/xlsx?from=" + today + "&to=" + today.minusDays(1)), 400, "invalidPeriod");
        given(Api.anonymous()).get("/translations/en").then().body("'reports.invalidPeriod'", equalTo("The period ends before it starts, or runs longer than two years."));
        given(Api.anonymous()).get("/translations/ar").then().body("'reports.invalidPeriod'", equalTo("تنتهي الفترة قبل أن تبدأ، أو تزيد على سنتين."));
    }

    @Test(description = "A purchase with no supplier is on the VAT statement with no party and no VAT number", testName = "3cadb2e7-ff46-4062-840b-5fc8f4711ca5", priority = 2, groups = "UC-056")
    public void aPurchaseWithNoSupplierIsOnTheVatStatementWithNoPartyAndNoVatNumber() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115, "description", ""));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        assertEquals(book.cells(book.sheets().get(0), 3, "A", "B", "C", "D", "I"), List.of(String.valueOf(Workbook.day(Projects.today())), "", Structure.ITEM, "", "115"));
    }

    @Test(description = "redix-app #113: an approved payment into a contract is on the VAT statement beside the purchases", testName = "90f9bcbd-c49c-451c-bf68-ac1d889cd290", priority = 3,
            groups = "UC-056")
    public void anApprovedPaymentIntoAContractIsOnTheVatStatementBesideThePurchases() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull String payment = Entries.payment(project, item, Contracts.add(project, item, "Contractor Z"), 1000, false);
        Entries.submit(project, payment);
        Entries.approve(project, payment);
        Entries.approved(project, Map.of("amount", 115, "description", ""));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        final @NotNull String sheet = book.sheets().get(0);
        final @NotNull String day = String.valueOf(Workbook.day(Projects.today()));
        assertEquals(List.of(book.cells(sheet, 3, "A", "B", "C", "D", "I"), book.cells(sheet, 4, "A", "B", "C", "D", "I")), List.of(List.of(day, "", "Payment", "", "1000"), List.of(day, "", Structure.ITEM, "", "115")));
        assertEquals(book.row(sheet, 5).get(0), "الإجمالي");
    }

    @Test(description = "The VAT statements file asks seeVat beside downloadVatStatement", testName = "edb7252c-30dd-4674-a533-71a5c0dc5851", priority = 4, groups = "UC-056")
    public void theVatStatementsFileAsksSeeVatBesideDownloadVatStatement() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter();
        given(People.in(project, "downloadVatStatement").asked()).get(file).then().statusCode(403);
        given(People.in(project, "downloadVatStatement", "seeVat").asked()).get(file).then().statusCode(200);
    }

    @Test(description = "redix-app #113: the VAT refund page lists the approved expenses dated in the period, both its days included, the oldest first",
            testName = "0440f686-86b8-41b2-ae2b-710b5135a706", priority = 5, groups = "UC-056")
    public void theVatRefundPageListsTheApprovedExpensesDatedInThePeriodBothItsDaysIncludedTheOldestFirst() {
        final @NotNull LocalDate today = Projects.today();
        final @NotNull String project = Projects.approvedFrom(today.minusDays(3));
        Entries.approved(project, Map.of("amount", 10, "date", today.minusDays(3).toString()));
        final @NotNull String last = Entries.approved(project, Map.of("amount", 20, "date", today.minusDays(1).toString()));
        final @NotNull String first = Entries.approved(project, Map.of("amount", 30, "date", today.minusDays(2).toString()));
        Entries.approved(project, Map.of("amount", 40));
        final @NotNull JsonPath vat = listed(Api.asAdmin(), project, today.minusDays(2), today.minusDays(1)).then().statusCode(200).extract().jsonPath();
        assertEquals(vat.getList("expenses.number", Integer.class), List.of(number(project, first), number(project, last)));
        assertEquals(vat.getList("expenses.date"), List.of(today.minusDays(2).toString(), today.minusDays(1).toString()));
        assertEquals(vat.getInt("count"), 2);
        assertEquals(vat.getDouble("total"), 50, 0.001);
    }

    @Test(description = "redix-app #113: the VAT refund page holds no waiting, draft, rejected or removed entry, and no revenue, sale, capital or distribution",
            testName = "7ee54192-a961-4fc8-949d-f6ba4855a28c", priority = 6, groups = "UC-056")
    public void theVatRefundPageHoldsNoWaitingDraftRejectedOrRemovedEntryAndNoRevenueSaleCapitalOrDistribution() {
        final @NotNull String project = Projects.approved();
        final @NotNull String purchase = Entries.approved(project, Map.of("amount", 115));
        Entries.purchase(project, Map.of("amount", 50));
        Entries.waiting(project, Map.of("amount", 60));
        Entries.rejected(project);
        final @NotNull String removed = Entries.approved(project, Map.of("amount", 70));
        given(People.in(project, "seeReports", "removeApprovedEntries").asked()).delete("/projects/" + project + "/entries/" + removed).then().statusCode(200);
        Entries.approve(project, Entries.revenue(project, Structure.TAX_REFUND, 80));
        Entries.sold(project, 90);
        Structure.addCapital(project, "شريك");
        final @NotNull String capital = Structure.tableId(project, Structure.CAPITAL, "شريك");
        Entries.moved(project, capital, false, 1000);
        Entries.distributed(project, Structure.addDistribution(project, "شريك", capital), 100);
        final @NotNull JsonPath vat = listed(Api.asAdmin(), project, Projects.today(), Projects.today()).then().statusCode(200).extract().jsonPath();
        assertEquals(vat.getList("expenses.number", Integer.class), List.of(number(project, purchase)));
        assertEquals(vat.getDouble("total"), 115, 0.001);
    }

    @Test(description = "UC-026, redix-app #113: a credit note is on the VAT refund page below zero and takes its amount away from the total", testName = "fc99c114-de6a-4d39-9934-8b5297cd899c",
            priority = 7, groups = "UC-056")
    public void aCreditNoteIsOnTheVatRefundPageBelowZeroAndTakesItsAmountAwayFromTheTotal() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100));
        Entries.approved(project, Map.of("amount", 15, "movement", "minus", "description", "مرتجع"));
        final @NotNull JsonPath vat = listed(Api.asAdmin(), project, Projects.today(), Projects.today()).then().statusCode(200).extract().jsonPath();
        assertEquals(vat.getDouble("expenses[1].total"), -15, 0.001);
        assertEquals(vat.getDouble("total"), 85, 0.001);
    }

    @Test(description = "redix-app #113: the VAT refund page counts its expenses with each one's files and how many have none", testName = "9d254cca-0c9e-4a72-865b-c01ba22298c2", priority = 8,
            groups = "UC-056")
    public void theVatRefundPageCountsItsExpensesWithEachOnesFilesAndHowManyHaveNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "bill.png", Files.png(2048), "image/png").then().statusCode(201).extract().path("id");
        Entries.approved(project, Map.of("amount", 100, "attachmentId", file));
        Entries.approved(project, Map.of("amount", 200));
        final @NotNull JsonPath vat = listed(Api.asAdmin(), project, Projects.today(), Projects.today()).then().statusCode(200).extract().jsonPath();
        assertEquals(vat.getList("expenses.files", Integer.class), List.of(1, 0));
        assertEquals(List.of(vat.getInt("count"), vat.getInt("withoutFiles")), List.of(2, 1));
        assertEquals(listed(Api.asAdmin(), project, Projects.today().minusYears(1), Projects.today().minusYears(1)).then().statusCode(200).extract().jsonPath()
                .getList("expenses"), List.of());
    }

    @Test(description = "redix-app #113: the VAT refund page refuses a period that ends before it starts", testName = "bb95076c-d674-454d-8ed7-6c3973ae0cce", priority = 9, groups = "UC-056")
    public void theVatRefundPageRefusesAPeriodThatEndsBeforeItStarts() {
        final @NotNull String project = Projects.approved();
        refusedAs(listed(Api.asAdmin(), project, Projects.today(), Projects.today().minusDays(1)), 400, "invalidPeriod");
        given(Api.asAdmin()).get("/projects/" + project + "/vat-statement?from=today&to=" + Projects.today()).then().statusCode(400);
    }

    @Test(description = "The owner, 31 Dec 2026, redix-api #225 row 689: a VAT statement's period of two years less a day is built, and one of two years is refused",
            testName = "8a4e1f30-e267-4eb6-ba07-e9f8382f1e85", priority = 11, groups = "UC-056")
    public void aPeriodOfTwoYearsLessADayIsBuiltAndOneOfTwoYearsIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull LocalDate today = Projects.today();
        final @NotNull LocalDate from = today.minusYears(2).plusDays(1);
        listed(Api.asAdmin(), project, from, today).then().statusCode(200);
        given(Api.asAdmin()).get("/projects/" + project + "/vat-statement/xlsx?from=" + from + "&to=" + today).then().statusCode(200);
        refusedAs(listed(Api.asAdmin(), project, from.minusDays(1), today), 400, "invalidPeriod");
        refusedAs(given(Api.asAdmin()).get("/projects/" + project + "/vat-statement/xlsx?from=" + from.minusDays(1) + "&to=" + today), 400, "invalidPeriod");
    }

    @Test(description = "redix-app #113: the VAT refund page opens with SeeVat alone, and its workbook and its files ask DownloadVatStatement beside it",
            testName = "56c88901-447a-44d7-b064-b95f52324d36", priority = 10, groups = "UC-056")
    public void theVatRefundPageOpensWithSeeVatAloneAndItsWorkbookAndItsFilesAskDownloadVatStatementBesideIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull String period = Projects.quarter();
        final @NotNull RequestSpecification seeing = People.in(project, "seeVat").asked();
        given(People.in(project).asked()).get("/projects/" + project + "/vat-statement" + period).then().statusCode(403);
        given(seeing).get("/projects/" + project + "/vat-statement" + period).then().statusCode(200);
        given(seeing).get("/projects/" + project + "/vat-statement/xlsx" + period).then().statusCode(403);
        given(seeing).get("/projects/" + project + "/vat-statement/zip" + period).then().statusCode(403);
    }

    /** The VAT statement from first to last as as reads it on the VAT refund page. */
    private static @NotNull Response listed(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull LocalDate first, final @NotNull LocalDate last) {
        return given(as).get("/projects/" + projectId + "/vat-statement?from=" + first + "&to=" + last);
    }

    /** The number of the entry entryId. */
    private static int number(final @NotNull String projectId, final @NotNull String entryId) {
        return Entries.read(projectId, entryId).getInt("entry.number");
    }
}
