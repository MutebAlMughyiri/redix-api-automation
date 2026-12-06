// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Workbook;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ExportThePeriodicReportToExcelTest {
    /** The address of the project's periodic reports. */
    private static @NotNull String reports(final @NotNull String projectId) {
        return "/projects/" + projectId + "/periodic-reports";
    }

    /** Issues the next periodic report as the admin; its number. */
    private static int issued(final @NotNull String projectId) {
        return given(Api.asAdmin()).post(reports(projectId)).then().statusCode(200).extract().path("number");
    }

    /** The workbook of the next report, issued as the admin. */
    private static @NotNull Workbook book(final @NotNull String projectId) {
        return Workbook.at(Api.asAdmin(), reports(projectId) + "/" + issued(projectId) + "/xlsx");
    }

    @Test(description = "The issued report holds every figure as worked out by hand", testName = "0f38513c-f8cc-4fca-b98c-858c53d83a4f", priority = 1)
    public void theIssuedReportHoldsEveryFigureAsWorkedOutByHand() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 1250.5));
        Entries.approved(project, Map.of("amount", 749.5));
        Entries.approved(project, Map.of("amount", 200, "movement", "minus", "description", "مرتجع"));
        Entries.approve(project, Entries.revenue(project, Structure.TAX_REFUND, 300));
        Structure.addCapital(project, "سالم", "خالد");
        final @NotNull String salem = Structure.tableId(project, Structure.CAPITAL, "سالم");
        Entries.moved(project, salem, false, 6000);
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "خالد"), false, 4000);
        Entries.moved(project, salem, true, 1000);
        final int number = issued(project);
        final @NotNull Map<String, Object> report = given(Api.asAdmin()).get(reports(project) + "/" + number).then().statusCode(200).extract().jsonPath().getMap("$");
        assertEquals(List.of(report.get("expenses"), report.get("revenue"), report.get("surplus")).toString(), List.of(1800.0, 9300.0, 7500.0).toString());
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), reports(project) + "/" + number + "/xlsx");
        Map.of("رأس المال", "9000", "استرجاع ضرائب", "300", "مجموع الايرادات", "9300", "مجموع المصروفات", "1800", "مصروفات التقرير الحالي", "1800", "فرق المصروفات", "1800",
                "الفائض\n( المبلغ المفروض بالحساب)", "7500").forEach((label, figure) -> {
            final @NotNull String cell = book.beside("الخلاصة", label);
            assertEquals(book.value("الخلاصة", cell), figure, label);
            assertFalse(book.formula("الخلاصة", cell).isEmpty(), label + " is no formula");
        });
        Map.of("A1", "سالم", "G5", "5000", "A8", "خالد", "G11", "4000", "G14", "9000", "G15", "1").forEach((cell, shown) -> assertEquals(book.value(Structure.CAPITAL, cell), shown, cell));
        Map.of("L3", "1250.5", "L4", "749.5", "L5", "-200", "L6", "1800").forEach((cell, shown) -> assertEquals(book.value(Structure.ITEM, cell), shown, cell));
    }

    @Test(description = "The workbook is laid out as the statement and every total is live", testName = "ffe5a087-645f-452e-83ac-6b27c7a64626", priority = 2)
    public void theWorkbookIsLaidOutAsTheStatementAndEveryTotalIsLive() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 115, "description", "P1"));
        final @NotNull Workbook book = book(project);
        assertEquals(book.sheets(), List.of("الخلاصة", Structure.CAPITAL, Structure.ITEM, "القوائم"));
        final @NotNull String name = given(Api.asAdmin()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + project + "' }.name");
        final @NotNull String today = String.valueOf(Workbook.day(Projects.today()));
        Map.of("A1", name, "B2", "1", "B3", today, "B5", "0", "A9", "ايرادات", "D9", "مصروفات", "D2", Accounts.BANK)
                .forEach((cell, shown) -> assertEquals(book.value("الخلاصة", cell), shown, cell));
        Map.of(Structure.CAPITAL, "'رأس المال'!G4", "فرق المصروفات", "B6-B5", "مجموع الايرادات", "SUM(B10:B13)", "مجموع المصروفات", "SUM(E10:E14)", "العظم", "'الحديد'!L4")
                .forEach((label, formula) -> assertEquals(book.formula("الخلاصة", book.beside("الخلاصة", label)), formula, label));
        assertEquals(book.row(Structure.CAPITAL, 3), List.of("1", "إضافة مبلغ", "Capital", today, Accounts.BANK, "", "1000"));
        assertEquals(book.row(Structure.ITEM, 3).get(1), "P1");
        assertEquals(book.formula(Structure.ITEM, "L4"), "SUM(L3:L3)");
    }

    @Test(description = "A credit note prints as its own minus row in the statements format", testName = "9f9dc60c-e97f-43ab-aea5-ce3a139a8281", priority = 3)
    public void aCreditNotePrintsAsItsOwnMinusRowInTheStatementsFormat() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 1150));
        Entries.approved(project, Map.of("amount", 320, "movement", "minus", "description", "مرتجع"));
        final @NotNull Workbook book = book(project);
        final @NotNull List<String> row = book.row(Structure.ITEM, 4);
        assertEquals(List.of(row.get(0), row.get(4), row.get(11)), List.of("2", "سحب مبلغ", "-320"));
        assertEquals(book.value(Structure.ITEM, "L5"), "830");
    }

    @Test(description = "The workbook shows waiting expenses beside their difference and waiting revenue under the surplus", testName = "930a0615-5acc-4192-a436-42f8094ce939", priority = 4)
    public void theWorkbookShowsWaitingExpensesBesideTheirDifferenceAndWaitingRevenueUnderTheSurplus() {
        final @NotNull String project = Projects.approved();
        Entries.waitingOnBothSides(project);
        final @NotNull Workbook book = book(project);
        assertEquals(List.of(book.value("الخلاصة", "A8"), book.value("الخلاصة", "B8")), List.of("مصروفات بانتظار الاعتماد (1)", "5"));
        assertTrue(book.value("الخلاصة", "A17").endsWith("(3)"), book.value("الخلاصة", "A17"));
        assertEquals(book.value("الخلاصة", "B17"), "270");
    }

    @Test(description = "Every list cell reads its block on the hidden lists sheet the supplier left empty if none", testName = "9c1eb18c-ed21-4931-b73f-65685336307f", priority = 5)
    public void everyListCellReadsItsBlockOnTheHiddenListsSheetTheSupplierLeftEmptyIfNone() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 320));
        final @NotNull Workbook book = book(project);
        final @NotNull List<String> titles = book.column("القوائم", "A");
        final @NotNull List<List<Object>> lists = List.of(List.of(Structure.CAPITAL, "B3", Structure.MOVEMENT_TYPE, false, List.of("إضافة مبلغ", "سحب مبلغ")),
                List.of(Structure.ITEM, "C3", "المورد", true, List.of()), List.of(Structure.ITEM, "I3", "الحساب", false, List.of()),
                List.of(Structure.ITEM, "J3", "طريقة الدفع", true, List.of()));
        for (final @NotNull List<Object> list : lists) {
            final int first = titles.indexOf((String) list.get(2)) + 3;
            final @NotNull Workbook.Choice choice = book.choice((String) list.get(0), (String) list.get(1));
            assertTrue(choice.source().startsWith("'القوائم'!$A$" + first + ":"), list.get(2) + " chooses from " + choice.source());
            assertEquals(choice.allowsBlank(), list.get(3), list.get(2) + " may stay empty");
            final @NotNull List<String> choices = new ArrayList<>();
            for (int at = 0; at < ((List<?>) list.get(4)).size(); at++) {
                choices.add(String.join(" ", book.row("القوائم", first + at)));
            }
            assertEquals(choices, list.get(4));
        }
    }
}
