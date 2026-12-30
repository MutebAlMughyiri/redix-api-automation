// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;
import redix.support.Workbook;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;

public class ExportTheVatStatementToExcelAndPdfTest {
    private static final @NotNull List<String> TITLES = List.of("التاريخ", "اسم الشركة", "البيان", "الرقم الضريبي", "أصل المبلغ\nقبل الضريبة قبل الخصم", "خصم",
            "أصل المبلغ\nقبل الضريبة بعد الخصم", "الضريبة", "إجمالي قيمة\nالفاتورة", "رقم الفاتورة");
    private static final @NotNull List<String> ORDINALS = List.of("الأول", "الثاني", "الثالث", "الرابع");

    @Test(description = "The VAT workbook works VAT out of each total at the configured rate", testName = "96f05a8f-3b6f-45d4-b962-8afc55c608dd", priority = 1, groups = "UC-057")
    public void theVatWorkbookWorksVatOutOfEachTotalAtTheConfiguredRate() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115, "supplierId", Suppliers.add(project, "شركة النخيل", "325856719869553"), "description", ""));
        Entries.approved(project, Map.of("amount", 230));
        final @NotNull String rate = given(Api.anonymous()).get("/config").then().statusCode(200).extract().path("vatRatePercent");
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        final @NotNull String sheet = book.sheets().getFirst();
        assertEquals(book.row(sheet, 2), TITLES);
        assertEquals(book.cells(sheet, 3, "A", "B", "C", "D", "I"), List.of(String.valueOf(Workbook.day(Projects.today())), "شركة النخيل", Structure.ITEM, "325856719869553", "115"));
        assertEquals(book.formula(sheet, "G3"), "I3/(1+" + rate + "%)");
        assertEquals(book.formula(sheet, "H3"), "G3*" + rate + "%");
        final double percent = Double.parseDouble(rate);
        Map.of("G3", 115.0, "G4", 230.0, "G5", 345.0).forEach((cell, total) -> assertEquals(Double.parseDouble(book.value(sheet, cell)), total * 100 / (100 + percent), 0.001, cell));
        Map.of("H3", 115.0, "H4", 230.0, "H5", 345.0).forEach((cell, total) -> assertEquals(Double.parseDouble(book.value(sheet, cell)), total * percent / (100 + percent), 0.001, cell));
        assertEquals(book.cells(sheet, 5, "A", "E", "F", "I"), List.of("الإجمالي", "0", "0", "345"));
        for (final @NotNull String cell : List.of("G3", "H3", "G4", "H4", "E5", "F5", "G5", "H5", "I5")) {
            assertFalse(book.formula(sheet, cell).isEmpty(), cell + " is no formula");
        }
    }

    @Test(description = "The VAT workbook looks as the accountant's sample: its widths, heights, fonts, fills, formats and merged titles, right to left at 90%",
            testName = "c9131228-9ddb-4951-b82d-288732e694db", priority = 2, groups = "UC-057")
    public void theVatWorkbookLooksAsTheAccountantsSampleItsWidthsHeightsFontsFillsFormatsAndMergedTitlesRightToLeftAt90() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115, "description", ""));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        final @NotNull String sheet = book.sheets().getFirst();
        assertEquals(book.view(sheet), "right to left 90%");
        assertFalse(book.fitsToPage(sheet), "the VAT workbook is fitted to a page");
        assertEquals(book.merged(sheet), Set.of("A1:J1", "A6:J6", "A9:D9"));
        assertEquals(List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J").stream().map(letter -> book.width(sheet, letter)).toList(), List.of(11, 35, 56, 19, 23, 10, 20, 10, 15, 14));
        assertEquals(List.of(book.height(sheet, 1), book.height(sheet, 2), book.height(sheet, 4), book.height(sheet, 14)), List.of(18.75f, 30f, 15.75f, 18.75f));
        final @NotNull String accounting = "_-* #,##0.00_-;\\-* #,##0.00_-;_-* \"-\"??_-;_-@_-";
        Map.of("A1", "Calibri 14 bold FF0000 on F8CBAD | General",
                "A2", "Calibri 11 bold FFFF00 on 1F4E78 | General",
                "A3", "Calibri 11 bold on FFFFFF | yyyy-mm-dd",
                "E3", "Calibri 11 bold on FFFFFF | #,##0.00",
                "I3", "Calibri 11 bold on FFFFFF | " + accounting,
                "E4", "Calibri 12 bold FFFF00 on 1F4E78 | #,##0.00",
                "A6", "Calibri 11 bold FFFF00 on 3A3838 | General",
                "E9", "Calibri 12 FF0000 on 9BC2E6 | #,##0.00",
                "H9", "Calibri 12 bold FF0000 on F8CBAD | #,##0.00",
                "G14", "Calibri 14 bold on FF0000 | #,##0.00").forEach((cell, look) -> assertEquals(book.look(sheet, cell), look, cell));
    }

    @Test(description = "The VAT workbook lists only the approved purchases dated inside the period, in their order", testName = "55f029fc-496d-430a-b5f6-ca25c7f7ce53",
            priority = 3, groups = "UC-057")
    public void theVatWorkbookListsOnlyTheApprovedPurchasesDatedInsideThePeriodInTheirOrder() {
        final @NotNull LocalDate today = Projects.today();
        final @NotNull String project = Projects.approvedFrom(today.minusDays(1));
        Entries.approved(project, Map.of("amount", 115));
        Entries.approved(project, Map.of("amount", 230));
        Entries.approved(project, Map.of("amount", 40, "date", today.minusDays(1).toString()));
        Entries.purchase(project, Map.of("amount", 50));
        Entries.waiting(project, Map.of("amount", 60));
        Entries.rejected(project);
        Entries.sold(project, 90);
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx?from=" + today + "&to=" + today);
        final @NotNull String sheet = book.sheets().getFirst();
        assertEquals(List.of(book.value(sheet, "I3"), book.value(sheet, "I4"), book.value(sheet, "I5")), List.of("115", "230", "345"));
    }

    @Test(description = "Every sheet of the VAT workbook works at the rate in force and is titled with its quarter and year, an older quarter's too",
            testName = "b8e09899-a7d0-45b7-909a-c65ae5bc2d3c", priority = 4, groups = "UC-057")
    public void everySheetOfTheVatWorkbookWorksAtTheRateInForceAndIsTitledWithItsQuarterAndYearAnOlderQuartersToo() {
        final @NotNull LocalDate thisQuarter = Projects.today().withDayOfMonth(1).withMonth((Projects.today().getMonthValue() - 1) / 3 * 3 + 1);
        final @NotNull LocalDate olderQuarter = thisQuarter.minusMonths(3);
        final @NotNull String project = Projects.approvedFrom(olderQuarter);
        Entries.approved(project, Map.of("amount", 115, "date", olderQuarter.toString()));
        Entries.approved(project, Map.of("amount", 230));
        final @NotNull String rate = given(Api.anonymous()).get("/config").then().statusCode(200).extract().path("vatRatePercent");
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx?from=" + olderQuarter + "&to=" + thisQuarter.plusMonths(3).minusDays(1));
        final @NotNull List<LocalDate> quarters = List.of(olderQuarter, thisQuarter);
        assertEquals(book.sheets().size(), quarters.size());
        for (int index = 0; index < quarters.size(); index++) {
            final @NotNull LocalDate quarter = quarters.get(index);
            final @NotNull String sheet = book.sheets().get(index);
            assertEquals(book.value(sheet, "A1"), "ضريبة المشتريات عن الربع " + ORDINALS.get((quarter.getMonthValue() - 1) / 3) + " سنة " + quarter.getYear());
            assertEquals(book.formula(sheet, "H3"), "G3*" + rate + "%");
        }
    }

    @Test(description = "redix-app #113: the VAT workbook holds only the accountant's ten columns, no entry number and no file, and leaves the three REDIX does not keep empty",
            testName = "ef3369f3-293e-4a8b-8fef-e3c573ec07af", priority = 5, groups = "UC-057")
    public void theVatWorkbookHoldsOnlyTheAccountantsTenColumnsNoEntryNumberAndNoFileAndLeavesTheThreeRedixDoesNotKeepEmpty() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "bill.png", Files.png(2048), "image/png").then().statusCode(201).extract().path("id");
        final @NotNull String filed = Entries.approved(project, Map.of("amount", 115, "attachmentId", file));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        final @NotNull String sheet = book.sheets().getFirst();
        assertEquals(book.row(sheet, 2).size(), 10);
        assertEquals(book.row(sheet, 3).size(), 9, "the row runs past the bill's number: " + book.row(sheet, 3));
        assertEquals(book.cells(sheet, 3, "E", "F", "J"), List.of("", "", ""));
        assertFalse(book.shows(sheet, "bill.png"), "the workbook names the entry's file");
        assertFalse(book.row(sheet, 3).contains(String.valueOf(Entries.read(project, filed).getInt("entry.number"))), "the row holds its entry's number: " + book.row(sheet, 3));
        for (final @NotNull String letter : List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J")) {
            assertEquals(book.link(sheet, letter + "3"), "", letter + "3 links");
        }
    }

    @Test(description = "redix-app #113: each sheet of the VAT workbook closes with the sales VAT, the purchases VAT and the VAT due, its sales block left empty, a sale too",
            testName = "6a93d5f1-7cb4-4d7e-902d-be122473854d", priority = 6, groups = "UC-057")
    public void eachSheetOfTheVatWorkbookClosesWithTheSalesVatThePurchasesVatAndTheVatDueItsSalesBlockLeftEmptyASaleToo() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115));
        Entries.sold(project, 90);
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        final @NotNull String sheet = book.sheets().getFirst();
        final @NotNull LocalDate today = Projects.today();
        assertEquals(book.value(sheet, "A6"), "ضريبة المبيعات عن الربع " + ORDINALS.get((today.getMonthValue() - 1) / 3) + " سنة " + today.getYear());
        assertEquals(book.row(sheet, 7), TITLES);
        assertEquals(book.row(sheet, 8), List.of(), "the sales block holds a row");
        assertEquals(book.cells(sheet, 9, "A", "E", "F", "G", "H", "I"), List.of("الإجمالي", "0", "0", "0", "0", "0"));
        assertEquals(List.of(book.find(sheet, "إجمالي ضريبة المبيعات"), book.find(sheet, "إجمالي ضريبة المشتريات"), book.find(sheet, "فرق الضريبة المستحقة")), List.of("D12", "D13", "D14"));
        assertEquals(List.of(book.formula(sheet, "G12"), book.formula(sheet, "G13"), book.formula(sheet, "G14")), List.of("H9", "H4", "G12-G13"));
        assertEquals(Double.parseDouble(book.value(sheet, "G13")), Double.parseDouble(book.value(sheet, "H4")), 0.001);
        assertEquals(Double.parseDouble(book.value(sheet, "G14")), -Double.parseDouble(book.value(sheet, "H4")), 0.001);
        assertEquals(book.fill(sheet, "G14"), "FF0000");
    }
}
