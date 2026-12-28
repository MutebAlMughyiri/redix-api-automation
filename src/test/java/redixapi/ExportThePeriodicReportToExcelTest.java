// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.apache.poi.ss.util.CellReference;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Workbook;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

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

    /** The address of the figure on the line of sheet that label names, the row's last filled cell, as a partner's lines write it. */
    private static @NotNull String figureOf(final @NotNull Workbook book, final @NotNull String sheet, final @NotNull String label) {
        final int row = new CellReference(book.find(sheet, label)).getRow() + 1;
        return CellReference.convertNumToColString(book.row(sheet, row).size() - 1) + row;
    }

    /** The workbook of the next report, issued as the admin. */
    private static @NotNull Workbook book(final @NotNull String projectId) {
        return Workbook.at(Api.asAdmin(), reports(projectId) + "/" + issued(projectId) + "/xlsx");
    }

    @Test(description = "The issued report holds every figure as worked out by hand", testName = "0f38513c-f8cc-4fca-b98c-858c53d83a4f", priority = 1, groups = "UC-055")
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
        assertEquals(List.of(report.get("expenses"), report.get("revenue"), report.get("capital"), report.get("netProfit"), report.get("surplus")).toString(),
                List.of(1800.0, 300.0, 9000.0, -1500.0, 7500.0).toString());
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), reports(project) + "/" + number + "/xlsx");
        Map.of("رأس المال", "9000", "استرجاع ضرائب", "300", "مجموع الايرادات", "300", "التكلفة (المصروفات - الإيرادات)", "1500", "المبيعات", "0", "الربح", "-1500", "مجموع المصروفات", "1800",
                "فرق المصروفات", "1800", "الفائض\n( المبلغ المفروض بالحساب)", "7500").forEach((label, figure) -> {
            final @NotNull String cell = book.beside("الخلاصة", label);
            assertEquals(book.value("الخلاصة", cell), figure, label);
            assertFalse(book.formula("الخلاصة", cell).isEmpty(), label + " is no formula");
        });
        Map.of("A1", "سالم", "G5", "5000", "A8", "خالد", "G11", "4000", "G14", "9000", "G15", "1").forEach((cell, shown) -> assertEquals(book.value(Structure.CAPITAL, cell), shown, cell));
        Map.of("L3", "1250.5", "L4", "749.5", "L5", "-200", "L6", "1800").forEach((cell, shown) -> assertEquals(book.value(Structure.ITEM, cell), shown, cell));
    }

    @Test(description = "The workbook is laid out as the statement and every total is live", testName = "ffe5a087-645f-452e-83ac-6b27c7a64626", priority = 2, groups = "UC-055")
    public void theWorkbookIsLaidOutAsTheStatementAndEveryTotalIsLive() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 115, "description", "P1"));
        final @NotNull Workbook book = book(project);
        assertEquals(book.sheets(), List.of("الخلاصة", Structure.CAPITAL, Structure.ITEM, "القوائم"));
        final @NotNull String name = given(Api.asAdmin()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + project + "' }.name");
        final @NotNull String today = String.valueOf(Workbook.day(Projects.today()));
        assertEquals(book.value("الخلاصة", "A1"), name);
        assertEquals(book.value("الخلاصة", book.beside("الخلاصة", "مصروفات التقرير السابق")), "0");
        Map.of(Structure.CAPITAL, "'رأس المال'!G4", "فرق المصروفات", "E13-E14", "مجموع الايرادات", "SUM(B11:B13)", "التكلفة (المصروفات - الإيرادات)", "E13-B14", "الربح", "B16-B17", "نسبة الربح من التكلفة",
                "IF(B17=0,0,B18/B17)", "الفائض\n( المبلغ المفروض بالحساب)", "B18+B8-B20", "مجموع المصروفات", "SUM(E8:E12)", "العظم", "'الحديد'!L4")
                .forEach((label, formula) -> assertEquals(book.formula("الخلاصة", book.beside("الخلاصة", label)), formula, label));
        assertEquals(book.row(Structure.CAPITAL, 3), List.of("1", today, "Capital", "إضافة مبلغ", Accounts.BANK, "", "1000"));
        assertEquals(book.row(Structure.ITEM, 3).get(2), "P1");
        assertEquals(book.formula(Structure.ITEM, "L4"), "SUM(L3:L3)");
    }

    @Test(description = "A credit note prints as its own minus row in the statements format", testName = "9f9dc60c-e97f-43ab-aea5-ce3a139a8281", priority = 3, groups = "UC-055")
    public void aCreditNotePrintsAsItsOwnMinusRowInTheStatementsFormat() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 1150));
        Entries.approved(project, Map.of("amount", 320, "movement", "minus", "description", "مرتجع"));
        final @NotNull Workbook book = book(project);
        final @NotNull List<String> row = book.row(Structure.ITEM, 4);
        assertEquals(List.of(row.get(0), row.get(3), row.get(11)), List.of("2", "سحب مبلغ", "-320"));
        assertEquals(book.value(Structure.ITEM, "L5"), "830");
    }

    @Test(description = "The workbook shows what waits, the expenses, the revenue and the partners equity, in a box of its own under the sales and profit",
            testName = "930a0615-5acc-4192-a436-42f8094ce939", priority = 4, groups = "UC-055")
    public void theWorkbookShowsWhatWaitsTheExpensesTheRevenueAndThePartnersEquityInABoxOfItsOwnUnderTheSalesAndProfit() {
        final @NotNull String project = Projects.approved();
        Entries.waitingOnBothSides(project);
        final @NotNull Workbook book = book(project);
        assertEquals(book.value("الخلاصة", "A20"), Structure.DISTRIBUTIONS);
        assertEquals(List.of(book.row("الخلاصة", 22).subList(0, 2), book.row("الخلاصة", 24).subList(0, 2)), List.of(List.of("مصروفات بانتظار الاعتماد (1)", "5"),
                List.of("رأس المال والتوزيعات بانتظار الاعتماد (2)", "200")));
        assertTrue(book.value("الخلاصة", "A23").endsWith("(1)"), book.value("الخلاصة", "A23"));
        assertEquals(book.value("الخلاصة", "B23"), "70");
    }

    @Test(description = "The summary holds the surplus the capital the revenue the sales and profit and what waits on the right and the accounts and the expenses on the left",
            testName = "9c3c1892-b9ef-47a1-8f02-ee1960b16d5f", priority = 16, groups = "UC-055")
    public void theSummaryHoldsTheSurplusTheCapitalTheRevenueTheSalesAndProfitAndWhatWaitsOnTheRightAndTheAccountsAndTheExpensesOnTheLeft() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115));
        Entries.waitingOnBothSides(project);
        final @NotNull Workbook book = book(project);
        final @NotNull List<String> right = List.of("الفائض\n( المبلغ المفروض بالحساب)", "الفرق (الحسابات - الفائض)", "المطابقة", Structure.CAPITAL, "ايرادات", "مجموع الايرادات",
                Structure.SALES, "التكلفة (المصروفات - الإيرادات)", "الربح", "نسبة الربح من التكلفة", Structure.DISTRIBUTIONS, "مصروفات بانتظار الاعتماد (1)");
        final @NotNull List<String> left = List.of(Accounts.BANK, "إجمالي الحسابات", "مصروفات", "العظم", "مجموع المصروفات", "مصروفات التقرير السابق", "فرق المصروفات");
        assertEquals(book.column("الخلاصة", "A").stream().filter(right::contains).toList(), right);
        assertEquals(book.column("الخلاصة", "D").stream().filter(left::contains).toList(), left);
        assertTrue(book.value("الخلاصة", "A2").startsWith("رقم التقرير: 1 · تاريخ التقرير: " + Projects.today().format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) + " · وقت التقرير: "),
                book.value("الخلاصة", "A2"));
        assertFalse(book.shows("الخلاصة", "مصروفات التقرير الحالي"), "the current report's expenses stand once, as the expenses total");
    }

    @Test(description = "The surplus box says in words whether the accounts match the surplus", testName = "c166b549-035a-4031-a6db-588c872badd3", priority = 17, groups = "UC-055")
    public void theSurplusBoxSaysInWordsWhetherTheAccountsMatchTheSurplus() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115));
        final @NotNull Workbook book = book(project);
        final @NotNull String match = book.beside("الخلاصة", "المطابقة"), surplus = book.beside("الخلاصة", "الفائض\n( المبلغ المفروض بالحساب)");
        assertEquals(book.value("الخلاصة", match), "مطابق");
        assertEquals(book.formula("الخلاصة", match), "IF(ROUND(" + book.beside("الخلاصة", "إجمالي الحسابات") + ",2)=ROUND(" + surplus + ",2),\"مطابق\",\"غير مطابق\")");
        assertFalse(book.shows("الخلاصة", "TRUE"), "the match reads TRUE");
    }

    @Test(description = "With nothing waiting the workbook draws no line of what waits", testName = "53827795-5d45-45a9-a65b-19434563d22c", priority = 15, groups = "UC-055")
    public void withNothingWaitingTheWorkbookDrawsNoLineOfWhatWaits() {
        final @NotNull Workbook book = book(Projects.approved());
        assertEquals(book.value("الخلاصة", "A20"), Structure.DISTRIBUTIONS);
        for (final @NotNull String waiting : List.of("مصروفات بانتظار الاعتماد", "بانتظار الاعتماد")) {
            assertFalse(book.shows("الخلاصة", waiting), waiting);
        }
        assertEquals(book.value("الخلاصة", "A22"), "");
    }

    @Test(description = "Every list cell reads its block on the hidden lists sheet the supplier left empty if none", testName = "9c1eb18c-ed21-4931-b73f-65685336307f", priority = 5, groups = "UC-055")
    public void everyListCellReadsItsBlockOnTheHiddenListsSheetTheSupplierLeftEmptyIfNone() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 320));
        final @NotNull Workbook book = book(project);
        final @NotNull List<String> titles = book.column("القوائم", "A");
        final @NotNull List<List<Object>> lists = List.of(List.of(Structure.CAPITAL, "D3", Structure.MOVEMENT_TYPE, true, List.of("إضافة مبلغ", "سحب مبلغ")),
                List.of(Structure.ITEM, "F3", "المورد", true, List.of()), List.of(Structure.ITEM, "E3", "الحساب", false, List.of()),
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

    @Test(description = "The sheets follow the summarys reading order and the hidden lists sheet is last", testName = "64968090-afa8-4a44-8f2b-96c30379936a", priority = 6, groups = "UC-055")
    public void theSheetsFollowTheSummarysReadingOrderAndTheHiddenListsSheetIsLast() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 320));
        final @NotNull Workbook book = book(project);
        assertEquals(book.sheets(), List.of("الخلاصة", Structure.CAPITAL, Structure.ITEM, "القوائم"));
        assertEquals(book.sheets().stream().map(book::isHidden).toList(), List.of(false, false, false, true));
    }

    @Test(description = "No summary lines name opens a sheet and no sheet links back", testName = "3859fd59-9785-48ff-90d4-2d5f11f4dc51", priority = 7, groups = "UC-055")
    public void noSummaryLinesNameOpensASheetAndNoSheetLinksBack() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 320));
        final @NotNull Workbook book = book(project);
        for (final @NotNull String line : List.of("العظم", Structure.CAPITAL, Structure.SALES, Structure.DISTRIBUTIONS)) {
            assertEquals(book.link("الخلاصة", book.find("الخلاصة", line)), "", line + " opens a sheet");
        }
        for (final @NotNull String sheet : book.sheets()) {
            assertFalse(book.shows(sheet, "← الخلاصة"), sheet + " links back");
        }
    }

    @Test(description = "Every sheet prints on A4 one wide with the project and report number at its foot and across the page from eight columns", testName = "1ddda7ee-0cdb-495f-95d5-256a21d8eebb", priority = 8, groups = "UC-055")
    public void everySheetPrintsOnA4OneWideWithTheProjectAndReportNumberAtItsFootAndAcrossThePageFromEightColumns() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "شريك"), false, 1000);
        Entries.approved(project, Map.of("amount", 320));
        final @NotNull Workbook book = book(project);
        final @NotNull String name = given(Api.asAdmin()).get("/projects").then().extract().path("find { it.id == '" + project + "' }.name");
        final @NotNull String foot = " | &A | &P / &N | " + name + " · التقرير 1";
        assertEquals(book.printed(Structure.ITEM), "A4 1 wide 0 tall landscape" + foot);
        assertEquals(book.printed(Structure.CAPITAL), "A4 1 wide 0 tall portrait" + foot);
        assertEquals(book.printed("الخلاصة").substring(0, "A4 1 wide 0 tall".length()), "A4 1 wide 0 tall");
    }

    @Test(description = "The built-in capital shows each tables share under its total and the whole under the grand total and an item of the owners none", testName = "7403dedb-45cc-464f-b06c-18a2f505d911", priority = 9, groups = "UC-055")
    public void theBuiltInCapitalShowsEachTablesShareUnderItsTotalAndTheWholeUnderTheGrandTotalAndAnItemOfTheOwnersNone() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "سالم", "خالد");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "سالم"), false, 150);
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "خالد"), false, 50);
        Entries.approved(project, Map.of("amount", 300));
        final @NotNull Workbook book = book(project);
        assertEquals(book.column(Structure.CAPITAL, "A").stream().filter(List.of("الاجمالي", "النسبة", "اجمالي الكل", "نسبة الكل")::contains).toList(),
                List.of("الاجمالي", "النسبة", "الاجمالي", "النسبة", "اجمالي الكل", "نسبة الكل"));
        for (final @NotNull String label : List.of("النسبة", "اجمالي الكل", "نسبة الكل")) {
            assertFalse(book.shows(Structure.ITEM, label), "a sheet of one table shows " + label);
        }
    }

    @Test(description = "Every column fits its content and text past forty five characters wraps", testName = "79461e13-92e8-4fd1-b27a-de1ab769dd5f", priority = 10, groups = "UC-055")
    public void everyColumnFitsItsContentAndTextPastFortyFiveCharactersWraps() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 500000, "description", "دفعات المكتب الهندسي ".repeat(6).strip()));
        final @NotNull Workbook book = book(project);
        final @NotNull String description = book.find(Structure.ITEM, "الوصف").replaceAll("[0-9]", "");
        assertEquals(book.width(Structure.ITEM, description), 45);
        assertTrue(book.wraps(Structure.ITEM, description + "3"), "a long text does not wrap");
        for (final @NotNull String header : List.of("التاريخ", "المبلغ")) {
            assertTrue(book.width(Structure.ITEM, book.find(Structure.ITEM, header).replaceAll("[0-9]", "")) >= 10, header + " does not show whole");
        }
        assertFalse(book.holdsARowHeight(Structure.ITEM), "a row keeps a height of its own");
    }

    @Test(description = "The summary shows a main category as one line without its sheets and no figure without the sale", testName = "7781a012-ba55-4477-8dca-b8e28512b47c", priority = 11, groups = "UC-055")
    public void theSummaryShowsAMainCategoryAsOneLineWithoutItsSheetsAndNoFigureWithoutTheSale() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك");
        Entries.approved(project, Map.of("amount", 115));
        final @NotNull Workbook book = book(project);
        assertTrue(book.shows("الخلاصة", "العظم"));
        assertFalse(book.shows("الخلاصة", Structure.ITEM));
        assertTrue(book.shows("الخلاصة", Structure.CAPITAL));
        for (final @NotNull String gone : List.of("مجموع الايرادات بدون البيع", "الفائض بدون البيع")) {
            assertFalse(book.shows("الخلاصة", gone), gone);
        }
    }

    @Test(description = "Items of one name in two categories each name their category on their sheet", testName = "7b7fa67d-1f0f-42f1-adae-671f20009489", priority = 12, groups = "UC-055")
    public void itemsOfOneNameInTwoCategoriesEachNameTheirCategoryOnTheirSheet() {
        final @NotNull String project = Projects.approved();
        final @NotNull String twin = Structure.addItem(Api.asAdmin(), project, Structure.categoryId(project, "التشطيب"), Structure.ITEM, "expenses").then().statusCode(201)
                .extract().path("id");
        Entries.approved(project, Map.of("amount", 320));
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, twin);
        body.put("submit", true);
        Entries.approve(project, Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id"));
        final @NotNull List<String> sheets = book(project).sheets();
        assertTrue(sheets.containsAll(List.of(Structure.ITEM + " · العظم", Structure.ITEM + " · التشطيب")), "the sheets: " + sheets);
        assertFalse(sheets.contains(Structure.ITEM), "a sheet is named for the item alone: " + sheets);
    }

    @Test(description = "A cash custody's line in the summary is green, and the bank's is not", testName = "bd0d9a0e-2777-4a2b-95b1-26d08f4dbfb5", priority = 13, groups = "UC-055")
    public void aCashCustodysLineInTheSummaryIsGreenAndTheBanksIsNot() {
        final @NotNull String project = Projects.approved();
        Accounts.bank(project);
        given(Api.asAdmin()).body(Map.of("type", "cashCustody", "name", "Site cash", "custodianId", People.in(project).id())).post("/projects/" + project + "/accounts")
                .then().statusCode(200);
        final @NotNull Workbook book = book(project);
        assertEquals(book.fill("الخلاصة", book.find("الخلاصة", "Site cash")), "B6D7A8");
        assertEquals(book.fill("الخلاصة", book.find("الخلاصة", Accounts.BANK)), "");
    }

    @Test(description = "A partners lines are formulas reading the capital sheet and the summary and what remains is what is due less what was taken",
            testName = "bc8b5577-9140-43f4-8269-8c7ea599d20d", priority = 14, groups = "UC-055")
    public void aPartnersLinesAreFormulasReadingTheCapitalSheetAndTheSummaryAndWhatRemainsIsWhatIsDueLessWhatWasTaken() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "شريك", "آخر");
        final @NotNull String capital = Structure.tableId(project, Structure.CAPITAL, "شريك");
        Entries.moved(project, capital, false, 600);
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "آخر"), false, 400);
        Entries.sold(project, 500);
        Entries.distributed(project, Structure.addDistribution(project, "شريك", capital), 400);
        final @NotNull Workbook book = book(project);
        final @NotNull String sheet = Structure.DISTRIBUTIONS, of = "'" + Structure.CAPITAL + "'!";
        final @NotNull String partnerCapital = figureOf(book, sheet, "رأس المال"), share = figureOf(book, sheet, "نسبة الشريك");
        final @NotNull String rate = figureOf(book, sheet, "نسبة الربح"), profit = figureOf(book, sheet, "الربح"), due = figureOf(book, sheet, "المستحقات");
        final @NotNull String remaining = figureOf(book, sheet, "المتبقي");
        assertTrue(book.formula(sheet, partnerCapital).startsWith(of), book.formula(sheet, partnerCapital));
        assertTrue(book.formula(sheet, share).startsWith(partnerCapital + "/" + of), book.formula(sheet, share));
        assertTrue(book.formula(sheet, rate).startsWith("'الخلاصة'!B"), book.formula(sheet, rate));
        assertEquals(List.of(book.formula(sheet, profit), book.formula(sheet, due)), List.of("ROUND(" + partnerCapital + "*" + rate + ",2)", partnerCapital + "+" + profit));
        assertTrue(book.formula(sheet, remaining).startsWith(due + "-"), book.formula(sheet, remaining));
        assertEquals(Stream.of(partnerCapital, share, rate, profit, due, remaining).map(cell -> book.value(sheet, cell)).toList(), List.of("600", "0.6", "0.5", "300", "900", "500"),
                "600 of 1,000 capital, half of it the net profit of 500, and 400 taken");
        assertTrue(book.width(sheet, share.replaceAll("[0-9]", "")) >= "-100.0000000000%".length(), "a share's ten decimals fit, never #####");
        final @NotNull String surplus = book.beside("الخلاصة", "الفائض\n( المبلغ المفروض بالحساب)");
        assertTrue(book.formula("الخلاصة", surplus).endsWith("-" + book.beside("الخلاصة", Structure.DISTRIBUTIONS)), book.formula("الخلاصة", surplus));
        assertEquals(Stream.of(Structure.DISTRIBUTIONS, "الفائض\n( المبلغ المفروض بالحساب)", "إجمالي الحسابات", "الفرق (الحسابات - الفائض)", "المطابقة")
                .map(label -> book.value("الخلاصة", book.beside("الخلاصة", label))).toList(), List.of("400", "1100", "1100", "0", "مطابق"),
                "the payout above zero, taken off the surplus and out of the accounts, which match it");
    }
}
