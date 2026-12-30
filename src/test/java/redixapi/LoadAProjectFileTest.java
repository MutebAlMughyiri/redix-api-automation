// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

// written by pi agent (redix-api code review follow-up).
package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.SpecificationQuerier;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.People;
import redix.support.People.Person;
import redix.support.ProjectWorkbook;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;
import redix.support.Workbook;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class LoadAProjectFileTest {
    private static final @NotNull String BANK = "حساب المؤسسة";

    /** An approved project started on 1 Nov 2026, before the files' rows, holding the files' bank and one of their suppliers, which the admin manages. */
    private static @NotNull String project() {
        final @NotNull String id = Projects.start(Api.asAdmin(), Projects.start("Loaded " + UUID.randomUUID().toString().substring(0, 8), List.of("A1")).startDate("2026-11-01").build()).then().statusCode(201).extract().path("id");
        Projects.approve(id);
        given(Api.asAdmin()).body(Map.of("type", "bank", "name", BANK)).post("/projects/" + id + "/accounts").then().statusCode(200);
        Suppliers.add(id, "شركة النخيل");
        return id;
    }

    private static @NotNull Response load(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String text) {
        return Files.upload(as, "/projects/" + projectId + "/project-file", "project.json", text.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    private static @NotNull JsonPath loaded(final @NotNull String projectId, final @NotNull String text) {
        return load(Api.asAdmin(), projectId, text).then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull JsonPath entries(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries").then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull JsonPath reports(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/periodic-reports").then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull JsonPath refused(final @NotNull String projectId, final @NotNull String text) {
        return load(Api.asAdmin(), projectId, text).then().statusCode(400).body("code", equalTo("rowsRefused")).extract().jsonPath();
    }

    private static void nothingSaved(final @NotNull String projectId) {
        assertEquals(entries(projectId).getList("$"), List.of(), "an entry was saved");
        assertEquals(reports(projectId).getList("$"), List.of(), "a report was issued");
    }

    /** The whole file with every from in it as to, which it must hold. */
    private static @NotNull String changed(final @NotNull String from, final @NotNull String to) {
        final @NotNull String text = Files.kept("full");
        assertTrue(text.contains(from), from);
        return text.replace(from, to);
    }

    /** What each refused row says: its owner and its code. */
    private static @NotNull List<String> codes(final @NotNull JsonPath rows) {
        return rows.getList("rows.collect { it.owner + ' ' + it.code }");
    }

    @Test(description = "A loaded files rows are numbered by their date then the files order not the order of its tables", testName = "836f72ca-a01c-401b-97c9-83de1334878b", priority = 1, groups = "UC-071")
    public void aLoadedFilesRowsAreNumberedByTheirDateThenTheFilesOrderNotTheOrderOfItsTables() {
        final @NotNull String project = project();
        loaded(project, Files.kept("full").replaceFirst("(?s)(\"صنف\".*?)2026-11-02", "$12026-11-01"));
        final @NotNull JsonPath listed = entries(project);
        final int first = listed.getInt("min { it.number }.number");
        assertEquals(listed.getString("find { it.number == " + first + " }.description"), "صنف", "the earliest date is numbered first");
        assertEquals(listed.getString("find { it.number == " + (first + 1) + " }.description"), "بلاط أرضي", "then the file's order");
        assertEquals(listed.getString("find { it.number == " + (first + 2) + " }.description"), "بلاط مرتجع");
    }

    @Test(description = "A file that is not a redix project file or is of an older version is refused and nothing is read", testName = "e6458fd6-3c88-44a8-afe0-9b9bae40ffda", priority = 2, groups = "UC-071")
    public void aFileThatIsNotARedixProjectFileOrIsOfAnOlderVersionIsRefusedAndNothingIsRead() {
        final @NotNull String project = project();
        for (final String text : List.of("{ \"format\": \"another.app\", \"version\": 6 }", "not a file at all", "{ \"format\": \"redix.project\", \"version\": 6, \"columns\": 5 }",
                "{ \"format\": \"redix.project\", \"version\": 6, \"report\": { \"number\": 7, \"date\": \"2026-11-10\", \"time\": \"9\" } }")) {
            refusedAs(load(Api.asAdmin(), project, text), 400, "notAProjectFile");
        }
        for (int version = 1; version < 6; version++) {
            refusedAs(load(Api.asAdmin(), project, "{ \"format\": \"redix.project\", \"version\": " + version + ", \"lists\": 5 }"), 400, "projectFileTooOld");
        }
        nothingSaved(project);
    }

    @Test(description = "A file of a newer version is refused before its shape is read", testName = "1da235f7-ec5a-462a-a3fb-c26543672f0e", priority = 3, groups = "UC-071")
    public void aFileOfANewerVersionIsRefusedBeforeItsShapeIsRead() {
        final @NotNull String project = project();
        load(Api.asAdmin(), project, "{ \"format\": \"redix.project\", \"version\": 7, \"categories\": \"nothing like a list\" }").then().statusCode(400)
                .body("code", equalTo("newerVersion"));
    }

    @Test(description = "A project file brings its missing parts and says how many of each", testName = "44ccc79a-933c-42f2-b756-00483a537f05", priority = 4, groups = "UC-071")
    public void aProjectFileBringsItsMissingPartsAndSaysHowManyOfEach() {
        final @NotNull JsonPath answer = loaded(project(), Files.kept("full"));
        assertEquals(answer.getInt("entries"), 8);
        assertEquals(answer.getInt("tables"), 6);
        assertEquals(answer.getInt("report"), 7);
        assertTrue(answer.getList("adds.collect { it.part + ' ' + it.count }").containsAll(List.of("categories 3", "items 3", "tables 6", "columns 7", "choices 2", "suppliers 1")),
                answer.prettify());
    }

    @Test(description = "A preview says what the import would add and saves nothing", testName = "4c861dd7-bd79-4d20-a43c-4fe8ae9116db", priority = 5, groups = "UC-071")
    public void aPreviewSaysWhatTheImportWouldAddAndSavesNothing() {
        final @NotNull String project = project();
        final @NotNull JsonPath preview = Files.upload(Api.asAdmin(), "/projects/" + project + "/project-file?preview=true", "project.json",
                Files.kept("full").getBytes(StandardCharsets.UTF_8), "application/json").then().statusCode(200).extract().jsonPath();
        assertEquals(preview.getInt("entries"), 8);
        assertEquals(Structure.of(project).getList("name"), Structure.BUILT_INS);
        nothingSaved(project);
        assertEquals(loaded(project, Files.kept("full")).prettify(), preview.prettify(), "the import answers what its preview did");
    }

    @Test(description = "An entry recorded for a project file tells no decider while add entry tells them", testName = "fc905ba7-c73e-4ae5-9e49-a8c8668c9c69", priority = 6, groups = "UC-071")
    public void anEntryRecordedForAProjectFileTellsNoDeciderWhileAddEntryTellsThem() {
        final @NotNull String project = project();
        final @NotNull Person decider = People.in(project, "approveEntries");
        loaded(project, Files.kept("full"));
        assertEquals(given(decider.asked()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.kind != 'addedToProject' }"), List.of());
        Entries.waiting(project);
        assertEquals(given(decider.asked()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.kind != 'addedToProject' }.kind"), List.of("entrySubmitted"));
    }

    @Test(description = "A report is issued with the number and the time it is given and the next one follows it", testName = "adb2fc1e-eca9-4470-b314-a6a993ecbf51", priority = 7, groups = "UC-071")
    public void aReportIsIssuedWithTheNumberAndTheTimeItIsGivenAndTheNextOneFollowsIt() {
        final @NotNull String project = project();
        loaded(project, Files.kept("full"));
        assertEquals(reports(project).getInt("[0].number"), 7);
        assertEquals(reports(project).getString("[0].issuedAt"), "2026-11-10T06:30:00Z", "09:30 in Saudi Arabia");
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/periodic-reports/next").then().statusCode(200).extract().jsonPath().getInt("number"), 8);
    }

    @Test(description = "A file loads its missing structure and every row approved in the managers name telling no decider", testName = "0cb82292-9a3b-469c-bf21-c79c1e63916a", priority = 8, groups = "UC-071")
    public void aFileLoadsItsMissingStructureAndEveryRowApprovedInTheManagersNameTellingNoDecider() {
        final @NotNull String project = project();
        final @NotNull Person decider = People.in(project, "approveEntries");
        loaded(project, Files.kept("full"));
        final @NotNull JsonPath structure = Structure.of(project);
        assertEquals(structure.getList("find { it.name == 'فئة الاختبار' }.items.name"), List.of("بند الاختبار"));
        assertEquals(Structure.tablesOf(project, Structure.itemId(project, "بلاط")).getList("name"), List.of("بلاط", "مواد الاختبار", "دفعات مقاول الاختبار"));
        assertEquals(Structure.tablesOf(project, Structure.itemId(project, Structure.CAPITAL)).getList("name"), List.of("شريك الاختبار"));
        final @NotNull List<String> suppliers = given(Api.asAdmin()).get("/projects/" + project + "/suppliers").then().extract().jsonPath().getList("name");
        assertTrue(suppliers.containsAll(List.of("شركة النخيل", "مورد الاختبار")));
        assertFalse(suppliers.contains("دفعات مقاول الاختبار"), "a contract adds no supplier (redix-api #197 R7)");
        assertTrue(given(Api.asAdmin()).get("/projects/" + project + "/payment-methods").then().extract().jsonPath().getList("name").contains("طريقة الاختبار"));
        final @NotNull JsonPath listed = entries(project);
        assertEquals(listed.getList("status").stream().distinct().toList(), List.of("approved"));
        assertEquals(listed.getList("authorName").stream().distinct().toList(), List.of(People.admin().displayName()));
        assertEquals(given(decider.asked()).get("/notifications").then().extract().jsonPath().getList("findAll { it.kind != 'addedToProject' }"), List.of());
    }

    @Test(description = "After the load the summary its revenue its capital its expenses and its surplus equal the files", testName = "0a97bdbd-3630-43ba-85ff-bb691c036288", priority = 9, groups = "UC-071")
    public void afterTheLoadTheSummaryItsRevenueItsCapitalItsExpensesAndItsSurplusEqualTheFiles() {
        final @NotNull String project = project();
        loaded(project, Files.kept("full"));
        final @NotNull JsonPath summary = given(Api.asAdmin()).get("/projects/" + project + "/summary").then().statusCode(200).extract().jsonPath();
        assertEquals(summary.getDouble("revenue"), 15.0);
        assertEquals(summary.getDouble("capital"), 800.0);
        assertEquals(summary.getDouble("expenses"), 469.75);
        assertEquals(summary.getDouble("surplus"), 345.25);
    }

    @Test(description = "The files report is issued with its number and time and its actual balances are the latest reconciliation", testName = "a3772988-42fd-4972-9c9c-5e701377cbc7", priority = 10, groups = "UC-071")
    public void theFilesReportIsIssuedWithItsNumberAndTimeAndItsActualBalancesAreTheLatestReconciliation() {
        final @NotNull String project = project();
        loaded(project, Files.kept("full"));
        assertEquals(reports(project).getDouble("[0].expenses"), 469.75);
        final @NotNull JsonPath latest = given(Api.asAdmin()).get("/projects/" + project + "/reconciliations/latest").then().statusCode(200).extract().jsonPath();
        assertEquals(latest.getString("balances[0].accountName"), BANK);
        assertEquals(latest.getDouble("balances[0].actualBalance"), 345.25);
        assertEquals(latest.getDouble("difference"), 0.0);
    }

    @Test(description = "A file of tables alone needs the files permission alone and comes into a project holding entries", testName = "52569409-ddd7-478b-a527-c64137237e0d", priority = 11, groups = "UC-071")
    public void aFileOfTablesAloneNeedsTheFilesPermissionAloneAndComesIntoAProjectHoldingEntries() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        load(People.in(project, "importProjectFile").asked(), project, Files.kept("tables")).then().statusCode(200);
        assertEquals(entries(project).getList("$").size(), 1);
    }

    @Test(description = "No loaded entry shows as new while one approved after the load does", testName = "2173a068-0a9e-4184-9f15-0f771fe93abb", priority = 12, groups = "UC-071")
    public void noLoadedEntryShowsAsNewWhileOneApprovedAfterTheLoadDoes() {
        final @NotNull String project = project();
        loaded(project, Files.kept("full"));
        final @NotNull String tiles = Structure.itemId(project, "بلاط");
        final @NotNull String report = "/projects/" + project + "/reports/items/" + tiles;
        assertFalse(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getList("tables.rows.flatten().isNew").contains(true));
        final @NotNull String later = Entries.draftIn(project, tiles, Structure.tablesOf(project, tiles).getString("find { it.name == 'بلاط' }.id"));
        Entries.submit(project, later);
        Entries.approve(project, later);
        assertTrue(given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().getList("tables.rows.flatten().isNew").contains(true));
    }

    @Test(description = "Without import project file the route answers 403 and nothing is saved", testName = "db601258-72c7-4eff-aefc-56923ea4a155", priority = 13, groups = "UC-071")
    public void withoutImportProjectFileTheRouteAnswers403AndNothingIsSaved() {
        final @NotNull String project = project();
        load(People.in(project, "exportProjectFile", "addAccounts", "addCategories").asked(), project, Files.kept("full")).then().statusCode(403);
        nothingSaved(project);
    }

    @Test(description = "A file that carries entries is refused into a project holding one", testName = "4641e6ea-080a-4dc3-b487-9d673ceb0911", priority = 14, groups = "UC-071")
    public void aFileThatCarriesEntriesIsRefusedIntoAProjectHoldingOne() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        refusedAs(load(Api.asAdmin(), project, Files.kept("full")), 409, "projectHasEntries");
    }

    @Test(description = "A row add entry refuses keeps its code every refused row is listed and nothing is saved", testName = "4800a69c-ff04-45c6-82da-a1a399b80d59", priority = 15, groups = "UC-071")
    public void aRowAddEntryRefusesKeepsItsCodeEveryRefusedRowIsListedAndNothingIsSaved() {
        final @NotNull String project = project();
        final @NotNull JsonPath rows = refused(project, Files.kept("full").replaceFirst("(?s)(\"صنف\".*?)2026-11-02", "$12026-10-01").replaceFirst("(?s)(\"إيداع\",)", "$1\"المرفق\":\"فتح المرفق\","));
        assertEquals(codes(rows), List.of("entry invalidDate", "file attachmentNotInFile"), rows.prettify());
        assertEquals(rows.getString("rows[0].category") + "/" + rows.getString("rows[0].item") + "/" + rows.getString("rows[0].table"), "فئة الاختبار/بند الاختبار/بند الاختبار");
        nothingSaved(project);
    }

    @Test(description = "A choice a supplier a method or an agreement nobody has is an unknown choice naming its column", testName = "b5834a62-fca6-4cbe-b555-ff32d4d28300", priority = 16, groups = "UC-071")
    public void aChoiceASupplierAMethodOrAnAgreementNobodyHasIsAnUnknownChoiceNamingItsColumn() {
        final @NotNull String project = project();
        final @NotNull JsonPath rows = refused(project, changed("\"نوع القيد\": \"مرتجع\"", "\"نوع القيد\": \"تبادل\"").replace("\"داخل الاتفاق\"", "\"ربما\"").replaceFirst("إضافة مبلغ(?=.*\\R.*إيداع)", "تحويل"));
        assertEquals(codes(rows).stream().distinct().toList(), List.of("file unknownChoice"), rows.prettify());
        assertTrue(rows.getList("rows.column").containsAll(List.of("نوع القيد", "الاتفاق", "نوع الحركة")), rows.prettify());
        nothingSaved(project);
    }

    @Test(description = "A part its owner refuses is listed with its owners code and nothing is saved", testName = "1b5cba16-a912-4e98-83fa-981318d1d4de", priority = 17, groups = "UC-071")
    public void aPartItsOwnerRefusesIsListedWithItsOwnersCodeAndNothingIsSaved() {
        final @NotNull String project = project();
        final @NotNull JsonPath rows = refused(project, changed("\"name\": \"استرجاع الضرائب\",\n     \"side\": \"revenue\"", "\"name\": \"مصروف في الإيرادات\",\n     \"side\": \"expenses\""));
        assertTrue(codes(rows).contains("structure itemOfOtherSide"), rows.prettify());
        nothingSaved(project);
        assertFalse(Structure.of(project).getList("collectMany { it.items }.name").contains("مصروف في الإيرادات"));
    }

    @Test(description = "An account of the actual balances the project lacks is refused and nothing is saved", testName = "22357970-0fa6-4811-bd33-16966d5161e1", priority = 18, groups = "UC-071")
    public void anAccountOfTheActualBalancesTheProjectLacksIsRefusedAndNothingIsSaved() {
        final @NotNull String project = project();
        final @NotNull JsonPath rows = refused(project, changed("\"type\": \"bank\"", "\"type\": \"cashCustody\"").replaceFirst("(?s)(\"accounts\".*?)حساب المؤسسة", "$1عهدة غائبة"));
        assertEquals(codes(rows), List.of("file accountNotInProject"));
        assertEquals(rows.getString("rows[0].value"), "عهدة غائبة");
        nothingSaved(project);
    }

    @Test(description = "A file whose report the project already issued is refused before anything is saved", testName = "457fea48-dd1b-4d96-a1ce-e370920133a1", priority = 19, groups = "UC-071")
    public void aFileWhoseReportTheProjectAlreadyIssuedIsRefusedBeforeAnythingIsSaved() {
        final @NotNull String project = project();
        given(Api.asAdmin()).post("/projects/" + project + "/periodic-reports").then().statusCode(200);
        final @NotNull JsonPath rows = refused(project, changed("\"number\": 7", "\"number\": 1"));
        assertEquals(rows.getString("rows[0].code"), "reportAlreadyIssued");
        assertEquals(rows.getString("rows[0].value"), "1");
        assertEquals(entries(project).getList("$"), List.of());
        assertEquals(reports(project).getList("number"), List.of(1));
    }

    @Test(description = "A file whose report number the project has not issued loads beside the reports before it", testName = "1cbb82a4-02f2-46df-bc20-d162b3c12d78", priority = 20, groups = "UC-071")
    public void aFileWhoseReportNumberTheProjectHasNotIssuedLoadsBesideTheReportsBeforeIt() {
        final @NotNull String project = project();
        given(Api.asAdmin()).post("/projects/" + project + "/periodic-reports").then().statusCode(200);
        loaded(project, Files.kept("full"));
        assertTrue(reports(project).getList("number").containsAll(List.of(1, 7)), "reports " + reports(project).prettify());
    }

    @Test(description = "Loading a project file needs what the file does in their name beside importing project files", testName = "91bec7dc-18b1-43a7-a883-5e55da9c2d61", priority = 21, groups = "UC-071")
    public void loadingAProjectFileNeedsWhatTheFileDoesInTheirNameBesideImportingProjectFiles() {
        final @NotNull String project = project();
        load(People.in(project, "importProjectFile").asked(), project, Files.kept("full")).then().statusCode(403);
        load(People.in(project, "importProjectFile", "approveEntries", "recordRevenue", "reconcileAccounts", "generateReports").asked(), project, Files.kept("full"))
                .then().statusCode(403);
        nothingSaved(project);
        load(People.in(project, "importProjectFile", "recordEntries", "recordRevenue", "chargeAnyAccount", "approveEntries", "reconcileAccounts", "generateReports").asked(),
                project, Files.kept("full"))
                .then().statusCode(403);
        nothingSaved(project);
        load(People.in(project, "importProjectFile", "recordEntries", "recordRevenue", "recordPartnersEquity", "chargeAnyAccount", "approveEntries", "reconcileAccounts",
                "generateReports").asked(), project, Files.kept("full"))
                .then().statusCode(200);
    }

    @Test(description = "A projects exported tables imported elsewhere are the same and add nothing the second time", testName = "b163b8c0-55af-421b-95bc-431ba015f7b0", priority = 22, groups = "UC-071")
    public void aProjectsExportedTablesImportedElsewhereAreTheSameAndAddNothingTheSecondTime() {
        final @NotNull String from = project();
        loaded(from, Files.kept("full"));
        final @NotNull String exported = given(Api.asAdmin()).get("/projects/" + from + "/project-file/json").then().statusCode(200).extract().asString();
        assertEquals(new JsonPath(exported).getInt("version"), 6);
        for (final @NotNull String left : List.of("\"contract\"", "2026-11-02", "345.25", "\"rows\"")) {
            assertFalse(exported.contains(left), "the export holds " + left);
        }
        final @NotNull String to = Projects.started();
        loaded(to, exported);
        assertEquals(given(Api.asAdmin()).get("/projects/" + to + "/project-file/json").then().statusCode(200).extract().jsonPath().getList("categories"),
                new JsonPath(exported).getList("categories"));
        assertEquals(loaded(to, exported).getList("adds"), List.of(), "the second import adds nothing");
    }

    @Test(description = "An actual balance that is not an amount or of more than two decimals is refused naming its account and nothing is saved", testName = "02b02c3c-d08f-4fc2-9d44-e0ae20f5fbef", priority = 23, groups = "UC-071")
    public void anActualBalanceThatIsNotAnAmountOrOfMoreThanTwoDecimalsIsRefusedNamingItsAccountAndNothingIsSaved() {
        final @NotNull String project = project();
        for (final @NotNull String balance : List.of("\"ten\"", "10.555")) {
            final @NotNull JsonPath rows = refused(project, changed("\"actualBalance\": 345.25", "\"actualBalance\": " + balance));
            assertEquals(codes(rows), List.of("reconciliation invalidAmount"), balance);
            assertEquals(rows.getString("rows[0].value"), "حساب المؤسسة", balance);
        }
        nothingSaved(project);
        loaded(project, changed("\"actualBalance\": 345.25", "\"actualBalance\": 10.5"));
        given(Api.asAdmin()).get("/projects/" + project + "/reconciliations/latest").then().statusCode(200);
    }

    @Test(description = "A file naming a fact of the entry otherwise loads it into the projects own column", testName = "a9abe138-4a61-4114-9d10-7f9dabaf0e3d", priority = 24, groups = "UC-071")
    public void aFileNamingAFactOfTheEntryOtherwiseLoadsItIntoTheProjectsOwnColumn() {
        final @NotNull String project = project();
        final @NotNull List<String> before = Structure.columns(project).getList("name");
        final @NotNull String file = "{\"format\": \"redix.project\", \"version\": 6, \"columns\": [{\"name\": \"التكلفة\", \"holds\": \"entryAmount\", \"showInReports\": true}], "
                + "\"categories\": [{\"name\": \"\", \"isRevenue\": false, \"items\": [{\"name\": \"الحراسة\", \"side\": \"expenses\", \"tables\": [{\"name\": \"الحراسة\", "
                + "\"columns\": [{\"name\": \"التكلفة\"}], \"rows\": [{\"التاريخ\": \"2026-11-02\", \"الوصف\": \"حراسة ليلية\", \"الحساب\": \"" + BANK + "\", \"التكلفة\": 75}]}]}]}]}";
        assertEquals(loaded(project, file).getInt("entries"), 1);
        assertEquals(Structure.columns(project).getList("name"), before);
        assertEquals(entries(project).getFloat("find { it.description == 'حراسة ليلية' }.amount"), 75f);
        final @NotNull String lacking = file.replace("[{\"name\": \"التكلفة\"}]", "[{\"name\": \"الكلفة\"}]");
        final @NotNull String other = project();
        final @NotNull JsonPath rows = refused(other, lacking);
        assertTrue(codes(rows).contains("file unknownColumn"), rows.prettify());
        nothingSaved(other);
    }

    @Test(description = "A column of the file that holds something else in the project is refused and nothing is saved", testName = "4592115d-c22f-4e1c-ac39-adc942abc585", priority = 25, groups = "UC-071")
    public void aColumnOfTheFileThatHoldsSomethingElseInTheProjectIsRefusedAndNothingIsSaved() {
        final @NotNull String project = project();
        given(Api.asAdmin()).body(Map.of("name", "Grade", "holds", "text", "showInReports", false)).post("/projects/" + project + "/columns").then().statusCode(201);
        final @NotNull String file = "{\"format\": \"redix.project\", \"version\": 6, \"columns\": [{\"name\": \"Grade\", \"holds\": \"list\", \"showInReports\": false, \"choices\": "
                + "[{\"name\": \"A\"}]}], \"categories\": []}";
        final @NotNull JsonPath rows = refused(project, file);
        assertEquals(codes(rows), List.of("file columnHoldsOther"));
        assertEquals(rows.getString("rows[0].value"), "Grade");
        assertEquals(Structure.columns(project).getString("find { it.name == 'Grade' }.holds"), "text");
        nothingSaved(project);
    }

    @Test(description = "An import adds what the project lacks and renames and removes nothing", testName = "722a5458-2b1a-4863-90a5-007a4b657672", priority = 26, groups = "UC-071")
    public void anImportAddsWhatTheProjectLacksAndRenamesAndRemovesNothing() {
        final @NotNull String project = project();
        final @NotNull String guarding = Structure.addItem(Api.asAdmin(), project, "", "Guarding", "expenses", List.of(Map.of("name", "", "columns",
                Structure.ticks(project, Structure.FIXED_COLUMNS)))).then().statusCode(201).extract().path("id");
        Structure.newColumn(project, "Grade", "text");
        final @NotNull List<String> columns = Structure.columns(project).getList("name");
        loaded(project, Files.kept("full"));
        assertTrue(Structure.columns(project).getList("name").containsAll(columns));
        assertEquals(Structure.columns(project).getString("find { it.name == 'Grade' }.holds"), "text");
        assertEquals(Structure.itemId(project, "Guarding"), guarding);
    }

    @Test(description = "The export carries the bank accounts the payment methods with their accounts and the suppliers but no cash custody", testName = "9253609d-2bec-4674-87bf-72b917b30327", priority = 27, groups = "UC-071")
    public void theExportCarriesTheBankAccountsThePaymentMethodsWithTheirAccountsAndTheSuppliersButNoCashCustody() {
        final @NotNull String project = project();
        final @NotNull String path = "/projects/" + project;
        final @NotNull String bank = given(Api.asAdmin()).get(path + "/accounts").then().statusCode(200).extract().path("find { it.name == '" + BANK + "' }.id");
        given(Api.asAdmin()).body(Map.of("type", "cashCustody", "name", "Site cash", "custodianId", People.in(project).id())).post(path + "/accounts").then().statusCode(200);
        given(Api.asAdmin()).body(Map.of("name", "Transfer", "accountIds", List.of(bank))).post(path + "/payment-methods").then().statusCode(200);
        final @NotNull JsonPath exported = given(Api.asAdmin()).get(path + "/project-file/json").then().statusCode(200).extract().jsonPath();
        assertEquals(exported.getList("accounts.name"), List.of(BANK));
        assertEquals(exported.getList("paymentMethods.find { it.name == 'Transfer' }.paysFrom"), List.of(BANK));
        assertTrue(exported.getList("suppliers.name").contains("شركة النخيل"));
    }

    /** The entrySubmitted notifications of the notifications as holds them. */
    private static @NotNull List<String> deciderNotifications(final @NotNull Person decider) {
        return given(decider.asked()).get("/notifications").then().statusCode(200).extract().jsonPath().getList("findAll { it.kind == 'entrySubmitted' }.kind");
    }

    @Test(description = "Recording an entry from a project-file load tells no deciders", testName = "0233457e-0476-46d4-9098-fb9a9eaa5640", priority = 28, groups = "UC-071")
    public void recordingAnEntryFromAProjectFileLoadTellsNoDeciders() {
        final @NotNull String project = project();
        final @NotNull Person decider = People.in(project, "approveEntries");
        load(Api.asAdmin(), project, Files.kept("full")).then().statusCode(200);
        assertFalse(entries(project).getList("$").isEmpty(), "the load kept no entry");
        assertEquals(deciderNotifications(decider), List.of(), "a decider was told of entries the load recorded");
    }

    private static @NotNull Response loadWorkbook(final @NotNull String projectId, final byte @NotNull [] workbook) {
        return Files.upload(Api.asAdmin(), "/projects/" + projectId + "/project-file", "project.xlsx", workbook, ProjectWorkbook.TYPE);
    }

    private static @NotNull JsonPath summary(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/summary").then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull List<Object> exportedCategories(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/project-file/json").then().statusCode(200).extract().jsonPath().getList("categories");
    }

    /** The address of the first cell under the header at address, on the first row: F2 under F1. */
    private static @NotNull String underHeader(final @NotNull String address) {
        return address.replace("1", "2");
    }

    /** Each refused row of a workbook with its place: category, item, table, «#», owner, code, value and column. */
    private static @NotNull List<String> places(final @NotNull JsonPath rows) {
        return rows.getList("rows.collect { [it.category, it.item, it.table, it.row, it.owner, it.code, it.value, it.column].join(' / ') }");
    }

    @Test(description = "A workbook brings its rows its balances and its report as the project file does", testName = "84fcbedf-70b3-423d-be44-e892f35c640f", priority = 29, groups = "UC-071")
    public void aWorkbookBringsItsRowsItsBalancesAndItsReportAsTheProjectFileDoes() {
        final @NotNull String text = Files.kept("full");
        final @NotNull String byFile = project();
        final @NotNull String byWorkbook = project();
        final @NotNull JsonPath fromFile = loaded(byFile, text);
        final @NotNull JsonPath fromWorkbook = loadWorkbook(byWorkbook, ProjectWorkbook.from(text).withNotes("ملاحظات", "يتجاهلها الاستيراد").bytes()).then().statusCode(200).extract().jsonPath();
        assertEquals(fromWorkbook.getMap("$"), fromFile.getMap("$"), "the workbook brings what the file brings");
        for (final @NotNull String figure : List.of("revenue", "expenses", "surplus")) {
            assertEquals(summary(byWorkbook).getDouble(figure), summary(byFile).getDouble(figure), figure);
        }
        assertEquals(summary(byWorkbook).getDouble("surplus"), 345.25);
        assertEquals(reports(byWorkbook).getList("number"), List.of(7));
        assertEquals(exportedCategories(byWorkbook), exportedCategories(byFile), "the workbook built the structure the file built");
    }

    @Test(description = "A projects tables exported as a workbook imported elsewhere are the same and add nothing the second time", testName = "c18542d6-1f7b-4f8b-a0d4-a65e926bc5af", priority = 30, groups = "UC-071")
    public void aProjectsTablesExportedAsAWorkbookImportedElsewhereAreTheSameAndAddNothingTheSecondTime() {
        final @NotNull String from = project();
        loaded(from, Files.kept("full"));
        final @NotNull String path = "/projects/" + from + "/project-file/xlsx";
        given(Api.asAdmin()).get(path).then().statusCode(200).contentType(ProjectWorkbook.TYPE);
        final @NotNull Workbook shown = Workbook.at(Api.asAdmin(), path);
        assertEquals(shown.sheets().subList(0, 6), List.of("البنود", "الأعمدة", "الحسابات", "طرق الدفع", "الموردون", "التقرير"));
        assertTrue(shown.sheets().contains("بلاط"), "a sheet per table");
        assertFalse(shown.sheets().contains("دفعات مقاول الاختبار"), "the export holds a contract");
        assertTrue(shown.isHidden("القوائم"), "the lists the drop-downs read are hidden");
        assertTrue(shown.shows("بلاط", "نوع القيد"), "a table's sheet is headed by the columns it ticks");
        assertTrue(shown.choice("بلاط", underHeader(shown.find("بلاط", "نوع القيد"))).source().contains("القوائم"), "a list column chooses from its choices");
        final byte @NotNull [] exported = given(Api.asAdmin()).get(path).then().statusCode(200).extract().asByteArray();
        final @NotNull String to = Projects.started();
        loadWorkbook(to, exported).then().statusCode(200);
        assertEquals(exportedCategories(to), exportedCategories(from), "the tables are the same there");
        assertEquals(loadWorkbook(to, exported).then().statusCode(200).extract().jsonPath().getList("adds"), List.of(), "the second import adds nothing");
    }

    @Test(description = "A workbook not laid out as a project workbook is refused and nothing is read", testName = "2bc5a3c1-0ee8-4462-9c49-76ee54f26be1", priority = 31, groups = "UC-071")
    public void aWorkbookNotLaidOutAsAProjectWorkbookIsRefusedAndNothingIsRead() {
        final @NotNull String project = project();
        final @NotNull String text = Files.kept("full");
        for (final byte @NotNull [] workbook : List.of(ProjectWorkbook.from(text).renameSheet("البنود", "Sheet1").bytes(),
                ProjectWorkbook.from(text).renameHeader("الحسابات", "الرصيد الفعلي", "الرصيد").bytes(), ProjectWorkbook.from(text).set("البنود", 1, "الجانب", "جانب آخر").bytes(),
                "PK\u0003\u0004 not a zip".getBytes(StandardCharsets.UTF_8))) {
            loadWorkbook(project, workbook).then().statusCode(400).body("code", equalTo("notAProjectFile"));
        }
        nothingSaved(project);
        loadWorkbook(project, ProjectWorkbook.from(text).bytes()).then().statusCode(200);
    }

    @Test(description = "A refused row of a workbook names its table its row and its column", testName = "6f2c88de-1ee3-46ea-926b-61302b344aa4", priority = 32, groups = "UC-071")
    public void aRefusedRowOfAWorkbookNamesItsTableItsRowAndItsColumn() {
        final @NotNull String project = project();
        final @NotNull JsonPath rows = loadWorkbook(project, ProjectWorkbook.from(Files.kept("full")).set("بلاط", 1, "العدد", "كثير").set("بلاط", 2, "التاريخ", "2/11/2026").bytes()).then().statusCode(400)
                .body("code", equalTo("rowsRefused")).extract().jsonPath();
        assertEquals(places(rows), List.of("التشطيب / بلاط / بلاط / 1 / entry / invalidColumnValue /  / العدد", "التشطيب / بلاط / بلاط / 2 / entry / invalidDate /  / "));
        nothingSaved(project);
    }

    @Test(description = "A missing sheet or a column headed twice is listed and nothing is saved", testName = "f8d23ffc-6596-49e0-881a-221f262f45ff", priority = 33, groups = "UC-071")
    public void aMissingSheetOrAColumnHeadedTwiceIsListedAndNothingIsSaved() {
        final @NotNull String project = project();
        final @NotNull String text = Files.kept("full");
        final @NotNull JsonPath missing = loadWorkbook(project, ProjectWorkbook.from(text).renameSheet("مواد الاختبار", "مواد").bytes()).then().statusCode(400)
                .body("code", equalTo("rowsRefused")).extract().jsonPath();
        assertEquals(places(missing), List.of("التشطيب / بلاط / مواد الاختبار / 0 / file / sheetMissing / مواد الاختبار / "));
        final @NotNull JsonPath twice = loadWorkbook(project, ProjectWorkbook.from(text).renameHeader("بلاط", "العدد", "المورد").bytes()).then().statusCode(400)
                .body("code", equalTo("rowsRefused")).extract().jsonPath();
        assertEquals(places(twice), List.of("التشطيب / بلاط / بلاط / 0 / file / columnTwice /  / المورد"));
        nothingSaved(project);
    }

    @Test(description = "A workbook past the unzipped limit is refused before any sheet is read", testName = "aa528788-b034-4c5c-9b8d-74fba43f30e0", priority = 34, groups = "UC-071")
    public void aWorkbookPastTheUnzippedLimitIsRefusedBeforeAnySheetIsRead() {
        final @NotNull String project = project();
        final @NotNull ProjectWorkbook workbook = ProjectWorkbook.from(Files.kept("full"));
        loadWorkbook(project, workbook.paddedTo(65 << 20)).then().statusCode(400).body("code", equalTo("notAProjectFile"));
        nothingSaved(project);
        loadWorkbook(project, workbook.paddedTo(1 << 20)).then().statusCode(200);
    }

    @Test(description = "Parts the file marks disabled arrive disabled and a contract whose value is no number arrives with no value set", testName = "69ef2b70-ab91-4e52-ad07-1c70f6237042",
            priority = 35, groups = "UC-071")
    public void partsTheFileMarksDisabledArriveDisabledAndAContractWhoseValueIsNoNumberArrivesWithNoValueSet() {
        final @NotNull String project = Projects.started();
        final @NotNull String file = """
                {"format": "redix.project", "version": 6,
                 "columns": [{"name": "Grade", "holds": "list", "showInReports": false, "choices": [{"name": "A"}, {"name": "B", "isDisabled": true}]}],
                 "categories": [{"name": "Stopped", "isRevenue": false, "isDisabled": true, "items": [{"name": "Old work", "side": "expenses", "isDisabled": true,
                   "tables": [{"name": "Old work", "columns": [{"name": "Grade"}]}]}]},
                   {"name": "Running", "isRevenue": false, "items": [{"name": "Live work", "side": "expenses",
                   "tables": [{"name": "Old deal", "kind": "contract", "columns": [], "contractAmount": "abc"}]}]}],
                 "accounts": [{"name": "Old bank", "type": "bank", "isDisabled": true}],
                 "paymentMethods": [{"name": "Cheque", "paysFrom": [], "isDisabled": true}],
                 "suppliers": [{"name": "Closed Co", "isDisabled": true}]}""";
        loaded(project, file);
        final @NotNull JsonPath exported = given(Api.asAdmin()).get("/projects/" + project + "/project-file/json").then().statusCode(200).extract().jsonPath();
        for (final @NotNull String part : List.of("categories.find { it.name == 'Stopped' }", "categories.find { it.name == 'Stopped' }.items[0]", "accounts.find { it.name == 'Old bank' }",
                "paymentMethods.find { it.name == 'Cheque' }", "suppliers.find { it.name == 'Closed Co' }", "columns.find { it.name == 'Grade' }.choices.find { it.name == 'B' }")) {
            assertEquals(exported.getString(part + ".isDisabled"), "true", part);
        }
        assertEquals(exported.getString("columns.find { it.name == 'Grade' }.choices.find { it.name == 'A' }.isDisabled"), null, "A is not stopped");
        final @NotNull JsonPath contracts = given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().statusCode(200).extract().jsonPath();
        assertTrue(contracts.getBoolean("find { it.name == 'Old deal' }.hasNoValue"));
    }

    @Test(description = "A blank name of a column a main category an item or a table is refused naming its place and nothing is saved", testName = "e1ab3894-f0b1-4c33-b58e-93d55a01124a",
            priority = 36, groups = "UC-071")
    public void aBlankNameOfAColumnAMainCategoryAnItemOrATableIsRefusedNamingItsPlaceAndNothingIsSaved() {
        final @NotNull String project = Projects.started();
        final @NotNull String file = """
                {"format": "redix.project", "version": 6,
                 "columns": [{"name": " ", "holds": "text", "showInReports": false}],
                 "categories": [{"name": " ", "isRevenue": false, "items": [{"name": "Kept", "side": "expenses", "tables": []}]},
                   {"name": "Blanks", "isRevenue": false, "items": [{"name": " ", "side": "expenses", "tables": []}, {"name": "Named", "side": "expenses", "tables": [{"name": " ", "columns": []}]}]}]}""";
        final @NotNull JsonPath rows = refused(project, file);
        assertEquals(codes(rows), List.of("column invalidName", "structure invalidName", "structure invalidName", "structure invalidName"));
        assertFalse(Structure.of(project).getList("name").contains("Blanks"), "a main category was saved");
        nothingSaved(project);
    }

    @Test(description = "A row of a stopped table a column no table has and an amount that is no number are each refused and nothing is saved", testName = "9afa3c07-9ae0-4f0d-a1a9-bd51080f215d", priority = 37, groups = "UC-071")
    public void aRowOfAStoppedTableAColumnNoTableHasAndAnAmountThatIsNoNumberAreEachRefusedAndNothingIsSaved() {
        final @NotNull String project = project();
        final @NotNull String file = changed("\"name\": \"فئة الاختبار\",", "\"name\": \"فئة الاختبار\", \"isDisabled\": true,")
                .replaceFirst("\"المبلغ\": 100(?=\\s)", "\"المبلغ\": \"مئة\"").replaceFirst("\"المبلغ\": 20.25(?=\\s)", "\"المبلغ\": 20.25, \"اللون\": \"أبيض\"")
                .replaceFirst("\"المبلغ\": 15(?=\\s)", "\"المبلغ\": true");
        final @NotNull JsonPath rows = refused(project, file);
        assertEquals(codes(rows).stream().sorted().toList(), List.of("entry invalidAmount", "entry invalidAmount", "entry unknownColumn", "entry unknownTable"), rows.prettify());
        assertTrue(rows.getList("rows.column").contains("اللون"), rows.prettify());
        nothingSaved(project);
    }

    @Test(description = "A load sending no file is refused and nothing is read", testName = "b074548d-86c1-4508-93aa-55d6ce6ec239", priority = 38, groups = "UC-071")
    public void aLoadSendingNoFileIsRefusedAndNothingIsRead() {
        final @NotNull String project = project();
        given(Api.asAdmin()).contentType("multipart/form-data").multiPart("note", "no file").post("/projects/" + project + "/project-file").then().statusCode(400).body("code", equalTo("fileRequired"));
        nothingSaved(project);
    }

    @Test(description = "An item with no table and a table ticking no column go through the workbook and back", testName = "21f5ecb8-7bb1-4d4c-a2ad-4bc57b68fd7e", priority = 39, groups = "UC-071")
    public void anItemWithNoTableAndATableTickingNoColumnGoThroughTheWorkbookAndBack() {
        final @NotNull String from = Projects.started();
        loaded(from, """
                {"format": "redix.project", "version": 6,
                 "categories": [{"name": "Bare", "isRevenue": false, "items": [{"name": "No tables", "side": "expenses", "tables": []},
                   {"name": "Plain", "side": "expenses", "tables": [{"name": "No columns", "columns": []}]}]}]}""");
        final byte @NotNull [] exported = given(Api.asAdmin()).get("/projects/" + from + "/project-file/xlsx").then().statusCode(200).extract().asByteArray();
        final @NotNull String to = Projects.started();
        loadWorkbook(to, exported).then().statusCode(200);
        assertEquals(exportedCategories(to), exportedCategories(from), "the tables are the same there");
    }

    @Test(description = "A workbook row holding only its number is passed over", testName = "5f3c23ea-f307-451c-befa-c631ce07fccb", priority = 40, groups = "UC-071")
    public void aWorkbookRowHoldingOnlyItsNumberIsPassedOver() {
        final @NotNull String text = Files.kept("full");
        final @NotNull String byFile = project();
        final @NotNull String byWorkbook = project();
        final @NotNull JsonPath fromFile = loaded(byFile, text);
        final @NotNull JsonPath fromWorkbook = loadWorkbook(byWorkbook, ProjectWorkbook.from(text).set("بلاط", 3, "#", 3).bytes()).then().statusCode(200).extract().jsonPath();
        assertEquals(fromWorkbook.getMap("$"), fromFile.getMap("$"), "the numbered row brings nothing");
    }

    @Test(description = "A partners table in the distributions comes back linked to the same partners table in the capital when its project file is loaded elsewhere",
            testName = "59d2a9f4-6857-47ed-bef3-471bcde0a296", priority = 41, groups = "UC-071")
    public void aPartnersTableInTheDistributionsComesBackLinkedToTheSamePartnersTableInTheCapitalWhenItsProjectFileIsLoadedElsewhere() {
        final @NotNull String from = Projects.approved();
        Structure.addCapital(from, "A", "B");
        Structure.addDistribution(from, "A", Structure.tableId(from, Structure.CAPITAL, "B"));
        final @NotNull String exported = given(Api.asAdmin()).get("/projects/" + from + "/project-file/json").then().statusCode(200).extract().asString();
        final @NotNull String to = Projects.started();
        loaded(to, exported);
        assertEquals(Structure.tablesOf(to, Structure.itemId(to, Structure.DISTRIBUTIONS)).getString("find { it.name == 'A' }.capitalTableId"),
                Structure.tableId(to, Structure.CAPITAL, "B"));
    }

    @Test(description = "Two imports asked at the same moment run one after the other and both finish: the second waits its turn and is never refused",
            testName = "08f98314-257a-4c01-b05d-abcd4911ce7e", priority = 42, groups = "UC-071")
    public void twoImportsAskedAtOnceEachRunInTurnAndBothFinish() throws Exception {
        final @NotNull List<String> projects = List.of(project(), project());
        final @NotNull String text = Files.kept("full");
        final @NotNull CountDownLatch ready = new CountDownLatch(1);
        final @NotNull List<Future<Integer>> answers = new ArrayList<>();
        try (final @NotNull ExecutorService two = Executors.newFixedThreadPool(2)) {
            for (final @NotNull String projectId : projects) {
                answers.add(two.submit(() -> {
                    ready.await();
                    return load(Api.asAdmin(), projectId, text).statusCode();
                }));
            }
            ready.countDown();
            for (final @NotNull Future<Integer> answer : answers) {
                assertEquals(answer.get().intValue(), 200, "each import finishes");
            }
        }
        for (final @NotNull String projectId : projects) {
            assertFalse(entries(projectId).getList("$").isEmpty(), "each project holds its file's entries");
        }
    }

    @Test(description = "redix-api #232: a project file sent gzipped imports as the same file sent plain", testName = "d109bea8-c908-40f1-bb95-b8851abdf2ab", priority = 43, groups = "UC-071")
    public void aProjectFileSentGzippedImportsAsTheSameFileSentPlain() throws IOException, InterruptedException {
        final @NotNull String text = Files.kept("full");
        final @NotNull JsonPath plain = loaded(project(), text);
        final @NotNull String project = project();
        final @NotNull String boundary = "redix-" + UUID.randomUUID();
        final byte @NotNull [] form = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"project.json\"\r\nContent-Type: application/json\r\n\r\n" + text
                + "\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        try (final @NotNull HttpClient client = HttpClient.newHttpClient()) {
            final @NotNull HttpResponse<String> answer = client.send(HttpRequest.newBuilder(URI.create(Api.URL + "/projects/" + project + "/project-file"))
                    .header("Authorization", SpecificationQuerier.query(Api.asAdmin()).getHeaders().getValue("Authorization")).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .header("Content-Encoding", "gzip").POST(HttpRequest.BodyPublishers.ofByteArray(SetUpTheEnvironmentAndBaseCodeTest.gzipped(form))).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(answer.statusCode(), 200, answer.body());
            assertEquals(JsonPath.from(answer.body()).getMap("$"), plain.getMap("$"), "the same answer as the file sent plain");
        }
        assertFalse(entries(project).getList("$").isEmpty(), "the file sent gzipped recorded its entries");
    }
}
