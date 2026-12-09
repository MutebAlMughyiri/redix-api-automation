// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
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
    @Test(description = "The statement lists the approved purchases per quarter", testName = "41aac227-a5c1-4b8b-8493-9518a941f7d9", priority = 1)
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
        assertEquals(List.of(book.row(sheet, 3).subList(0, 5), book.row(sheet, 4).subList(0, 5), book.row(sheet, 5).subList(0, 5)), List.of(
                List.of(day, "شركة النخيل", "بلاط", "325856719869553", "100.01"), List.of(day, "", Structure.ITEM, "", "50"), List.of(day, "", "مرتجع", "", "-15")));
        assertEquals(book.row(sheet, 6).get(0), "الإجمالي");
        refusedAs(given(Api.asAdmin()).get("/projects/" + project + "/vat-statement/xlsx?from=" + today + "&to=" + today.minusDays(1)), 400, "invalidPeriod");
        given(Api.anonymous()).get("/translations/en").then().body("'reports.invalidPeriod'", equalTo("The period ends before it starts."));
        given(Api.anonymous()).get("/translations/ar").then().body("'reports.invalidPeriod'", equalTo("تنتهي الفترة قبل أن تبدأ."));
    }

    @Test(description = "A purchase with no supplier is on the VAT statement with no party and no VAT number", testName = "3cadb2e7-ff46-4062-840b-5fc8f4711ca5", priority = 2)
    public void aPurchaseWithNoSupplierIsOnTheVatStatementWithNoPartyAndNoVatNumber() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 115, "description", ""));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), "/projects/" + project + "/vat-statement/xlsx" + Projects.quarter());
        assertEquals(book.row(book.sheets().get(0), 3).subList(0, 5), List.of(String.valueOf(Workbook.day(Projects.today())), "", Structure.ITEM, "", "115"));
    }
}
