// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.People;
import redix.support.Projects;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static redix.support.Api.refusedAs;

/** The VAT refund page's files: one ZIP of every file of the period's approved expenses (the owner, 28 Dec 2026, redix-app #113). */
public class DownloadTheVatStatementsFilesAsOneZipTest {
    /** A PNG named name the admin uploaded into projectId, holding file; its id. */
    private static @NotNull String uploaded(final @NotNull String projectId, final @NotNull String name, final byte @NotNull [] file) {
        return Files.upload(Api.asAdmin(), "/projects/" + projectId + "/attachments", name, file, "image/png").then().statusCode(201).extract().path("id");
    }

    /** The address of the ZIP of today's VAT statement of projectId. */
    private static @NotNull String today(final @NotNull String projectId) {
        return "/projects/" + projectId + "/vat-statement/zip?from=" + Projects.today() + "&to=" + Projects.today();
    }

    /** The number of the entry entryId. */
    private static int number(final @NotNull String projectId, final @NotNull String entryId) {
        return Entries.read(projectId, entryId).getInt("entry.number");
    }

    @Test(description = "redix-app #113: the ZIP holds every file of the listed expenses as it was kept, each name starting with its entry's number and unique",
            testName = "05b7d4ec-0539-4d0d-912d-2395fed2e3a3", priority = 1, groups = "UC-056")
    public void theZipHoldsEveryFileOfTheListedExpensesAsItWasKeptEachNameStartingWithItsEntrysNumberAndUnique() {
        final @NotNull String project = Projects.approved();
        final byte[] first = Files.png(2048);
        final byte[] second = Files.png(3072);
        final byte[] other = Files.png(1024);
        final @NotNull String entry = Entries.purchase(project, Map.of("amount", 100, "attachmentId", uploaded(project, "bill.png", first)));
        given(Api.asAdmin()).body(Map.of("attachmentId", uploaded(project, "BILL.png", second))).post("/projects/" + project + "/entries/" + entry + "/invoice").then().statusCode(200);
        Entries.submit(project, entry);
        Entries.approve(project, entry);
        final @NotNull String another = Entries.approved(project, Map.of("amount", 200, "attachmentId", uploaded(project, "bill.png", other)));
        Entries.approved(project, Map.of("amount", 300));
        Entries.waiting(project, Map.of("amount", 400, "attachmentId", uploaded(project, "waiting.png", Files.png(512))));
        final byte[] zip = given(Api.asAdmin()).get(today(project)).then().statusCode(200).contentType("application/zip")
                .header("Content-Disposition", equalTo("attachment; filename=vat-" + Projects.today() + "-" + Projects.today() + ".zip; filename*=UTF-8''vat-" + Projects.today() + "-"
                        + Projects.today() + ".zip")).extract().asByteArray();
        final @NotNull Map<String, byte[]> files = Files.unzipped(zip);
        final int number = number(project, entry);
        assertEquals(List.copyOf(files.keySet()), List.of(number + "-bill.png", number + "-BILL (2).png", number(project, another) + "-bill.png"));
        final @NotNull List<byte[]> kept = List.copyOf(files.values());
        assertEquals(kept.get(0), first);
        assertEquals(kept.get(1), second);
        assertEquals(kept.get(2), other);
    }

    @Test(description = "redix-app #113: a file's name in the ZIP holds no letter a system refuses in a name", testName = "0da33aac-c0b6-4304-8658-e88ea9bbc573", priority = 2, groups = "UC-056")
    public void aFilesNameInTheZipHoldsNoLetterASystemRefusesInAName() {
        final @NotNull String project = Projects.approved();
        final @NotNull String entry = Entries.approved(project, Map.of("amount", 100, "attachmentId", uploaded(project, "bill|1*<2>?.png", Files.png(2048))));
        assertEquals(List.copyOf(Files.unzipped(given(Api.asAdmin()).get(today(project)).then().statusCode(200).extract().asByteArray()).keySet()),
                List.of(number(project, entry) + "-bill_1__2__.png"));
    }

    @Test(description = "redix-app #113: a kept file that is missing refuses the ZIP naming its entry, rather than leaving it out", testName = "38e9ed35-a368-4e32-8f2a-283f65bec550", priority = 3,
            groups = "UC-056")
    public void aKeptFileThatIsMissingRefusesTheZipNamingItsEntryRatherThanLeavingItOut() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = uploaded(project, "bill.png", Files.png(2048));
        final @NotNull String entry = Entries.approved(project, Map.of("amount", 100, "attachmentId", file));
        Files.lose(project, file);
        refusedAs(given(Api.asAdmin()).get(today(project)), 409, "attachmentMissing");
        given(Api.asAdmin()).get(today(project)).then().body("entryNumber", equalTo(number(project, entry)));
        given(Api.anonymous()).get("/translations/en").then().body("'vat.attachmentMissing'", equalTo("The attachment of entry {0} is missing, so the attachments are not downloaded."));
        given(Api.anonymous()).get("/translations/ar").then().body("'vat.attachmentMissing'", equalTo("مرفق القيد رقم {0} غير موجود، فلا يُنزَّل ملف المرفقات."));
    }

    @Test(description = "redix-app #113: the ZIP asks SeeVat and DownloadVatStatement, and seeing every table, as the workbook does", testName = "ec5c7925-454d-4f2c-b9cb-daf641717fae", priority = 4,
            groups = "UC-056")
    public void theZipAsksSeeVatAndDownloadVatStatementAndSeeingEveryTableAsTheWorkbookDoes() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100));
        given(People.in(project, "downloadVatStatement").asked()).get(today(project)).then().statusCode(403);
        final @NotNull RequestSpecification both = People.in(project, "downloadVatStatement", "seeVat").asked();
        assertEquals(Files.unzipped(given(both).get(today(project)).then().statusCode(200).extract().asByteArray()), Map.of());
    }

    /** The address of today's VAT statement of projectId, as its page lists it. */
    private static @NotNull String listed(final @NotNull String projectId) {
        return "/projects/" + projectId + "/vat-statement?from=" + Projects.today() + "&to=" + Projects.today();
    }

    @Test(description = "redix-app #113: while every file of the listed expenses is kept, the statement names no entry missing a file, so its page offers the ZIP",
            testName = "628bdf1b-b119-4446-a33e-f6520cc4893e", priority = 5, groups = "UC-056")
    public void whileEveryFileOfTheListedExpensesIsKeptTheStatementNamesNoEntryMissingAFile() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100, "attachmentId", uploaded(project, "bill.png", Files.png(2048))));
        given(Api.asAdmin()).get(listed(project)).then().statusCode(200).body("entryMissingAFile", equalTo(0));
    }

    @Test(description = "redix-app #113: a kept file that is missing is named by its entry in the statement, so its page grays the ZIP with the entry the ZIP refuses with",
            testName = "13931120-d6a3-4c9a-a00d-89e9f720b977", priority = 6, groups = "UC-056")
    public void aKeptFileThatIsMissingIsNamedByItsEntryInTheStatementAsTheZipRefusesWithIt() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project, Map.of("amount", 100, "attachmentId", uploaded(project, "kept.png", Files.png(1024))));
        final @NotNull String file = uploaded(project, "bill.png", Files.png(2048));
        final @NotNull String entry = Entries.approved(project, Map.of("amount", 200, "attachmentId", file));
        Files.lose(project, file);
        given(Api.asAdmin()).get(listed(project)).then().statusCode(200).body("entryMissingAFile", equalTo(number(project, entry)));
    }
}
