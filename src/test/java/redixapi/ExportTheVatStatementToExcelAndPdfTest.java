// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;
import redix.support.Workbook;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;

public class ExportTheVatStatementToExcelAndPdfTest {
    @Test(description = "The VAT workbook works VAT out of each total at the configured rate", testName = "96f05a8f-3b6f-45d4-b962-8afc55c608dd", priority = 1, groups = "UC-057")
    public void theVatWorkbookWorksVatOutOfEachTotalAtTheConfiguredRate() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115, "supplierId", Suppliers.add(project, "شركة النخيل", "325856719869553"), "description", ""));
        Entries.approved(project, Map.of("amount", 230));
        final @NotNull String rate = given(Api.anonymous()).get("/config").then().statusCode(200).extract().path("vatRatePercent");
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        final @NotNull String sheet = book.sheets().get(0);
        assertEquals(book.row(sheet, 2), List.of("التاريخ", "اسم الشركة", "البيان", "الرقم الضريبي", "إجمالي قيمة الفاتورة", "الضريبة", "أصل المبلغ قبل الضريبة"));
        assertEquals(book.row(sheet, 3).subList(0, 5), List.of(String.valueOf(Workbook.day(Projects.today())), "شركة النخيل", Structure.ITEM, "325856719869553", "115"));
        assertEquals(book.formula(sheet, "F3"), "E3*" + rate + "/(100+" + rate + ")");
        final double percent = Double.parseDouble(rate);
        Map.of("F3", 115.0, "F4", 230.0, "F5", 345.0, "F7", 345.0).forEach((cell, total) -> assertEquals(Double.parseDouble(book.value(sheet, cell)), total * percent / (100 + percent), 0.001, cell));
        Map.of("G3", 115.0, "G4", 230.0, "G5", 345.0).forEach((cell, total) -> assertEquals(Double.parseDouble(book.value(sheet, cell)), total * 100 / (100 + percent), 0.001, cell));
        assertEquals(book.value(sheet, "E5"), "345");
        for (final @NotNull String cell : List.of("F3", "G3", "F4", "G4", "E5", "F5", "G5", "F7")) {
            assertFalse(book.formula(sheet, cell).isEmpty(), cell + " is no formula");
        }
    }

    @Test(description = "The VAT workbook is in Excels own look Calibri 11 with no page setup", testName = "c9131228-9ddb-4951-b82d-288732e694db", priority = 2, groups = "UC-057")
    public void theVatWorkbookIsInExcelsOwnLookCalibri11WithNoPageSetup() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115, "description", ""));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        final @NotNull String sheet = book.sheets().getFirst();
        assertEquals(book.font(sheet, "A1"), "Calibri 11");
        assertFalse(book.fitsToPage(sheet), "the VAT workbook is fitted to a page");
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
        assertEquals(List.of(book.value(sheet, "E3"), book.value(sheet, "E4"), book.value(sheet, "E5")), List.of("115", "230", "345"));
    }

    @Test(description = "Every sheet of the VAT workbook works at the rate in force and names it in its title, an older quarter's too", testName = "b8e09899-a7d0-45b7-909a-c65ae5bc2d3c",
            priority = 4, groups = "UC-057")
    public void everySheetOfTheVatWorkbookWorksAtTheRateInForceAndNamesItInItsTitleAnOlderQuartersToo() {
        final @NotNull LocalDate thisQuarter = Projects.today().withDayOfMonth(1).withMonth((Projects.today().getMonthValue() - 1) / 3 * 3 + 1);
        final @NotNull LocalDate olderQuarter = thisQuarter.minusMonths(3);
        final @NotNull String project = Projects.approvedFrom(olderQuarter);
        Entries.approved(project, Map.of("amount", 115, "date", olderQuarter.toString()));
        Entries.approved(project, Map.of("amount", 230));
        final @NotNull String rate = given(Api.anonymous()).get("/config").then().statusCode(200).extract().path("vatRatePercent");
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx?from=" + olderQuarter + "&to=" + thisQuarter.plusMonths(3).minusDays(1));
        final @NotNull List<String> ordinals = List.of("الأول", "الثاني", "الثالث", "الرابع");
        final @NotNull List<LocalDate> quarters = List.of(olderQuarter, thisQuarter);
        assertEquals(book.sheets().size(), quarters.size());
        for (int index = 0; index < quarters.size(); index++) {
            final @NotNull LocalDate quarter = quarters.get(index);
            final @NotNull String sheet = book.sheets().get(index);
            assertEquals(book.value(sheet, "A1"), "ضريبة المشتريات عن الربع " + ordinals.get((quarter.getMonthValue() - 1) / 3) + " سنة " + quarter.getYear() + " بنسبة " + rate + "%");
            assertEquals(book.formula(sheet, "F3"), "E3*" + rate + "/(100+" + rate + ")");
        }
    }
}
