// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.auth.Session;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Files;
import redix.support.History;
import redix.support.Paging;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;

public class ReadTheHistoryTest {
    private static @NotNull Response addUnit(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String name) {
        return given(as).body(Map.of("name", name)).post("/projects/" + projectId + "/units");
    }

    /** The entry's number, as its lines name it. */
    private static @NotNull String numberOf(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/" + entryId).then().statusCode(200).extract().jsonPath().getString("entry.number");
    }

    @Test(description = "The project history opens by its permission which a projects starter holds", testName = "89728dbb-6005-43ea-8c57-9cf8827da606", priority = 1, groups = "UC-069")
    public void theProjectHistoryOpensByItsPermissionWhichAProjectsStarterHolds() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).get("/projects/" + project + "/history").then().statusCode(200);
        given(People.in(project).asked()).get("/projects/" + project + "/history").then().statusCode(403);
    }

    @Test(description = "One request is one line of the record it acted on", testName = "a613f2fd-80c2-40ab-baee-3ba0d6982cb5", priority = 2, groups = "UC-069")
    public void oneRequestIsOneLineOfTheRecordItActedOn() {
        final @NotNull String started = Projects.started();
        final @NotNull String name = given(Api.asAdmin()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + started + "' }.name");
        assertEquals(History.said(Api.asAdmin(), started, ""), List.of("approved project " + name, "registered project " + name));
        final @NotNull String project = Projects.approved();
        Structure.addItem(Api.asAdmin(), project, "", "بلاط", "expenses").then().statusCode(201);
        final @NotNull List<String> lines = History.said(Api.asAdmin(), project, "");
        assertEquals(lines.get(0), "created item بلاط");
        assertFalse(lines.get(1).startsWith("created table"), lines.toString());
        final @NotNull String draft = Entries.draft(project);
        assertEquals(History.said(Api.asAdmin(), project, "").get(0), "drafted entry " + numberOf(project, draft));
    }

    @Test(description = "A line shows only to whoever may see its record", testName = "7a035d2d-6a2b-40f9-8490-247903cc4326", priority = 3, groups = "UC-069")
    public void aLineShowsOnlyToWhoeverMaySeeItsRecord() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person sara = People.in(project, "seeProjectHistory");
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + sara.id() + "/permissions/approveEntries").then().statusCode(200);
        final @NotNull String capital = Structure.addCapital(project, "سعد");
        People.seeTables(project, sara.id(), false, Structure.addTable(project, capital, "زيد")).then().statusCode(200);
        final @NotNull String draft = Entries.draft(project);
        final @NotNull List<String> hidden = List.of("created table زيد", "given permission approveEntries", "drafted entry " + numberOf(project, draft));
        final @NotNull List<String> manager = History.said(Api.asAdmin(), project, "");
        final @NotNull List<String> others = History.said(sara.asked(), project, "");
        assertTrue(manager.containsAll(hidden), manager.toString());
        assertFalse(others.stream().anyMatch(hidden::contains), others.toString());
        assertTrue(others.contains("created table سعد"), others.toString());
    }

    @Test(description = "A line names its record even after it is deleted", testName = "ecdf93a4-3394-4b92-a137-b4d50aabc917", priority = 4, groups = "UC-069")
    public void aLineNamesItsRecordEvenAfterItIsDeleted() {
        final @NotNull String project = Projects.approved();
        final @NotNull String unit = addUnit(Api.asAdmin(), project, "B3").then().statusCode(200).extract().path("units.find { it.name == 'B3' }.id");
        given(Api.asAdmin()).body(Map.of("name", "B4")).put("/projects/" + project + "/units/" + unit).then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/units/" + unit).then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "").subList(0, 3), List.of("deleted unit B4", "changed unit B4", "created unit B3"));
        assertEquals(History.of(Api.asAdmin(), project, "").get(1).get("nameWas"), "B3");
    }

    @Test(description = "A rejection says its reason and a deleted entry shows only to its recorder", testName = "d78a4841-39ed-4c6f-a4b8-24d74e63135a", priority = 5, groups = "UC-069")
    public void aRejectionSaysItsReasonAndADeletedEntryShowsOnlyToItsRecorder() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person sara = People.in(project, "seeProjectHistory");
        final @NotNull String entry = Entries.draft(project);
        final @NotNull String named = "entry " + numberOf(project, entry);
        Entries.submit(project, entry);
        given(Api.asAdmin()).body(Map.of("reason", "الفاتورة غير واضحة")).post("/projects/" + project + "/entries/" + entry + "/reject").then().statusCode(200);
        final @NotNull Map<String, Object> rejection = History.of(Api.asAdmin(), project, "").get(0);
        assertEquals(List.of(rejection.get("action"), rejection.get("about")), List.of("rejected", "الفاتورة غير واضحة"));
        assertTrue(History.said(sara.asked(), project, "").contains("rejected " + named));
        given(Api.asAdmin()).delete("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "").get(0), "deleted " + named);
        assertFalse(History.said(sara.asked(), project, "").stream().anyMatch(line -> line.endsWith(named)), History.said(sara.asked(), project, "").toString());
    }

    @Test(description = "A history is filtered by kind and person and searched", testName = "314ec6e0-102c-4d65-bcdb-3c3107d0bbf8", priority = 6, groups = "UC-069")
    public void aHistoryIsFilteredByKindAndPersonAndSearched() {
        final @NotNull String project = Projects.approved();
        Accounts.bank(project);
        final @NotNull Person sara = People.in(project, "seeProjectHistory", "addUnits");
        addUnit(sara.asked(), project, "Z5").then().statusCode(200);
        final @NotNull List<Map<String, Object>> accounts = History.of(Api.asAdmin(), project, "?area=accounts");
        assertFalse(accounts.isEmpty());
        assertTrue(accounts.stream().allMatch(line -> List.of("account", "paymentMethod").contains(line.get("thing"))), accounts.toString());
        assertEquals(History.said(Api.asAdmin(), project, "?by=" + sara.id()), List.of("created unit Z5"));
        assertEquals(History.said(Api.asAdmin(), project, "?text=Z5"), List.of("created unit Z5"));
        assertEquals(History.said(Api.asAdmin(), project, "?area=anything"), History.said(Api.asAdmin(), project, ""));
    }

    @Test(description = "My history is my own logins lines alone", testName = "01d75d4b-e671-4b14-bb80-36a10fcdd154", priority = 7, groups = "UC-069")
    public void myHistoryIsMyOwnLoginsLinesAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person sara = People.in(project);
        final @NotNull String name = History.nameOf(project, sara.id());
        final @NotNull String email = "moved" + People.tag() + "@redix.test";
        given(Api.asAdmin()).body(Map.of("displayName", name, "mobile", "", "email", email)).put("/users/" + sara.id()).then().statusCode(200);
        final @NotNull Session session = People.signIn(email);
        given(Api.as(session.accessToken())).body(Map.of("on", true)).post("/auth/biometrics").then().statusCode(200);
        final @NotNull List<String> kinds = History.mine(Api.as(session.accessToken())).stream().map(line -> line.get("kind") + " by " + line.get("by")).toList();
        assertEquals(kinds.subList(0, 2), List.of("biometricsOn by " + name, "signIn by " + name));
        assertTrue(kinds.get(2).startsWith("changed by ") && !kinds.get(2).equals("changed by " + name), kinds.toString());
        final @NotNull String admin = kinds.get(2).substring("changed by ".length());
        assertEquals(given(Api.as(session.accessToken())).get("/me/history?area=signIn").then().statusCode(200).extract().jsonPath().getList("kind"), List.of("signIn", "signIn"));
        final @NotNull List<Map<String, Object>> typed = given(Api.as(session.accessToken())).get("/me/history?text=" + admin).then().statusCode(200).extract().jsonPath().get("$");
        assertTrue(typed.stream().allMatch(line -> admin.equals(line.get("by"))) && typed.stream().anyMatch(line -> line.get("kind").equals("changed")), typed.toString());
        assertFalse(History.of(Api.asAdmin(), project, "").stream().anyMatch(line -> History.said(line).contains("sign")));
        assertFalse(History.mine(Api.asAdmin()).stream().anyMatch(line -> name.equals(line.get("by"))));
        final @NotNull String written = History.mineAsWritten(Api.as(session.accessToken()));
        assertFalse(written.contains("Hash") || written.contains("$"), written);
    }

    @Test(description = "Every request is its own line and answers its trace id", testName = "3e2e4e6d-3b68-4fae-87cb-0e708a68acbe", priority = 8, groups = "UC-069")
    public void everyRequestIsItsOwnLineAndAnswersItsTraceId() {
        final @NotNull String project = Projects.approved();
        final @NotNull String trace = given(Api.asAdmin()).header("traceparent", "00-11111111111111111111111111111111-2222222222222222-01").body(Map.of("name", "B6"))
                .post("/projects/" + project + "/units").then().statusCode(200).extract().header("X-Trace-Id");
        assertTrue(trace.startsWith("00-11111111111111111111111111111111-"), trace);
        addUnit(Api.asAdmin(), project, "B7").then().statusCode(200);
        addUnit(Api.asAdmin(), project, "B8").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "").subList(0, 2), List.of("created unit B8", "created unit B7"));
    }

    @Test(description = "A save that changes nothing writes no line", testName = "72697b2c-ed67-46ec-935c-3517d7869a1a", priority = 9, groups = "UC-069")
    public void aSaveThatChangesNothingWritesNoLine() {
        final @NotNull String project = Projects.approved();
        final @NotNull String account = Accounts.bank(project);
        final @NotNull String entry = Entries.approved(project);
        given(Api.asAdmin()).body(Map.of("name", "Contract Z", "itemId", Structure.itemId(project, Structure.EMPTY_ITEM), "value", 10000))
                .post("/projects/" + project + "/contracts").then().statusCode(200);
        final @NotNull String contract = given(Api.asAdmin()).get("/projects/" + project + "/contracts").then().statusCode(200).extract()
                .path("find { it.name == 'Contract Z' }.id");
        for (final @NotNull Runnable save : List.<Runnable>of(
                () -> given(Api.asAdmin()).post("/projects/" + project + "/accounts/" + account + "/disable").then().statusCode(200),
                () -> given(Api.asAdmin()).body(Map.of("description", "Z")).put("/projects/" + project + "/entries/" + entry + "/description").then().statusCode(200),
                () -> given(Api.asAdmin()).body(Map.of("name", "Contract Z", "value", 15000)).put("/projects/" + project + "/contracts/" + contract).then().statusCode(200))) {
            final @NotNull Object before = newestLine(project);
            save.run();
            final @NotNull Object changed = newestLine(project);
            assertNotEquals(changed, before);
            save.run();
            assertEquals(newestLine(project), changed);
        }
    }

    /** The id of projectId's newest History line. */
    private static @NotNull Object newestLine(final @NotNull String projectId) {
        return History.of(Api.asAdmin(), projectId, "").get(0).get("id");
    }

    @Test(description = "A choice added to a list column is a line of its own a column's choice", testName = "6dab19ca-36cd-42f8-91e5-fce44b3ea9fe", priority = 10, groups = "UC-069")
    public void aChoiceAddedToAListColumnIsALineOfItsOwnAColumnsChoice() {
        final @NotNull String project = Projects.approved();
        final @NotNull String column = given(Api.asAdmin()).body(Map.of("name", "Grade", "holds", "list", "showInReports", false, "choices", List.of("A")))
                .post("/projects/" + project + "/columns").then().statusCode(201).extract().path("id");
        assertEquals(History.of(Api.asAdmin(), project, "").get(0).get("thing"), "column");
        given(Api.asAdmin()).body(Map.of("name", "B")).post("/projects/" + project + "/columns/" + column + "/choices").then().statusCode(200);
        final @NotNull Map<String, Object> line = History.of(Api.asAdmin(), project, "").get(0);
        assertEquals(List.of(line.get("action"), line.get("thing")), List.of("created", "columnChoice"));
    }

    @Test(description = "An entrys description saved again as it is writes no line", testName = "d4c2fb20-61c9-435c-b6b0-452ce473ac9d", priority = 11, groups = "UC-069")
    public void anEntrysDescriptionSavedAgainAsItIsWritesNoLine() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = new HashMap<>(Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM)));
        Entries.record(Api.asAdmin(), project, body).then().statusCode(201);
        final @NotNull String described = "/projects/" + project + "/entries/" + body.get("id") + "/description";
        final @NotNull Object before = newestLine(project);
        given(Api.asAdmin()).body(Map.of("description", "Second batch")).put(described).then().statusCode(200);
        final @NotNull Object changed = newestLine(project);
        assertNotEquals(changed, before);
        given(Api.asAdmin()).body(Map.of("description", "Second batch")).put(described).then().statusCode(200);
        assertEquals(newestLine(project), changed);
    }

    @Test(description = "A moved tables line names the item it left and the item it went to and a renamed one names none", testName = "4fea8f85-6df8-4a54-a950-7cd942f6a1d9", priority = 12, groups = "UC-069")
    public void aMovedTablesLineNamesTheItemItLeftAndTheItemItWentToAndARenamedOneNamesNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String from = Structure.itemId(project, Structure.OTHER_ITEM), to = Structure.itemId(project, Structure.ITEM);
        final @NotNull String table = Structure.addTable(project, from, "Villa 1");
        final @NotNull List<Object> ticked = Structure.tablesOf(project, from).getList("find { it.id == '" + table + "' }.columns");
        Structure.editTable(Api.asAdmin(), project, from, table, Map.of("name", "Villa 1", "columns", ticked, "itemId", to)).then().statusCode(200);
        final @NotNull Map<String, Object> moved = History.of(Api.asAdmin(), project, "?area=structure").getFirst();
        assertEquals(List.of(History.said(moved), moved.get("from"), moved.get("to")), List.of("changed table Villa 1", Structure.OTHER_ITEM, Structure.ITEM));
        Structure.renameTable(Api.asAdmin(), project, to, table, "Villa 2").then().statusCode(200);
        final @NotNull Map<String, Object> renamed = History.of(Api.asAdmin(), project, "?area=structure").getFirst();
        assertEquals(List.of(History.said(renamed), renamed.get("from"), renamed.get("to")), List.of("changed table Villa 2", "", ""));
    }

    @Test(description = "A changed location is a line of its own kind and a changed description stays a change of the project", testName = "bdd4b1f8-d36c-41d7-9c59-59f5a6d48314", priority = 13, groups = "UC-069")
    public void aChangedLocationIsALineOfItsOwnKindAndAChangedDescriptionStaysAChangeOfTheProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull String name = given(Api.asAdmin()).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + project + "' }.name");
        given(Api.asAdmin()).body(Map.of("location", "https://maps.app.goo.gl/" + People.tag())).put("/projects/" + project + "/location").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=project").getFirst(), "changed projectLocation " + name);
        given(Api.asAdmin()).body(Map.of("description", "Phase two")).put("/projects/" + project + "/description").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=project").getFirst(), "changed project " + name);
    }

    @Test(description = "An entry saved again through Edit as it is writes no line", testName = "b2398b1d-861b-4fcb-91a3-ee20ab199389", priority = 14, groups = "UC-069")
    public void anEntrySavedAgainThroughEditAsItIsWritesNoLine() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = new HashMap<>(Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM)));
        body.put("attachmentId", Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "invoice.png", Files.png(2048), "image/png").then().statusCode(201).extract().path("id"));
        final @NotNull String id = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        body.put("lastChange", Entries.lastChange(project, id));
        final @NotNull Object before = newestLine(project);
        given(Api.asAdmin()).body(body).put("/projects/" + project + "/entries/" + id).then().statusCode(200);
        assertEquals(newestLine(project), before);
    }

    @Test(description = "An entry whose account alone is changed through Edit writes its line", testName = "903576e7-4d44-462a-beb1-79589e0ecc9d", priority = 15, groups = "UC-069")
    public void anEntryWhoseAccountAloneIsChangedThroughEditWritesItsLine() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = new HashMap<>(Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM)));
        final @NotNull String id = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        body.putAll(Map.of("accountId", Accounts.named(project, "Second bank"), "lastChange", Entries.lastChange(project, id)));
        final @NotNull Object before = newestLine(project);
        given(Api.asAdmin()).body(body).put("/projects/" + project + "/entries/" + id).then().statusCode(200);
        assertNotEquals(newestLine(project), before);
    }

    @Test(description = "A file attached to an entry, a contract's document, a periodic report issued and a role name are each a line of the project history", testName = "f6e14c3f-226f-4e4f-9e45-64429bd85c55", priority = 16, groups = "UC-069")
    public void aFileAttachedToAnEntryAContractsDocumentAPeriodicReportIssuedAndARoleNameAreEachALineOfTheProjectHistory() {
        final @NotNull String project = Projects.approved();
        final @NotNull String path = "/projects/" + project;
        final @NotNull String entry = Entries.purchase(project, Map.of("submit", true));
        final @NotNull String receipt = Files.upload(Api.asAdmin(), path + "/attachments", "receipt.png", Files.png(2048), "image/png").then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).body(Map.of("attachmentId", receipt)).post(path + "/entries/" + entry + "/invoice").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=entries").getFirst(), "created file receipt.png");
        final @NotNull String terms = Files.upload(Api.asAdmin(), path + "/attachments", "terms.pdf", Files.pdf(2048), "application/pdf").then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> contract = new HashMap<>(Map.of("name", "Contract " + People.tag(), "itemId", Structure.itemId(project, Structure.EMPTY_ITEM), "value", 10000));
        given(Api.asAdmin()).body(contract).post(path + "/contracts").then().statusCode(200);
        final @NotNull String contractId = given(Api.asAdmin()).get(path + "/contracts").then().statusCode(200).extract().path("find { it.name == '" + contract.get("name") + "' }.id");
        contract.put("attachmentIds", List.of(terms));
        given(Api.asAdmin()).body(contract).put(path + "/contracts/" + contractId).then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=suppliers").getFirst(), "attached contractDocument");
        given(Api.asAdmin()).post(path + "/periodic-reports").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=project").getFirst(), "issued periodicReport 1");
        final @NotNull Person person = People.in(project);
        given(Api.asAdmin()).body(Map.of("roleName", "Site engineer")).put(path + "/users/" + person.id() + "/role-name").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=people").getFirst(), "created roleName Site engineer");
    }

    @Test(description = "A permission and a table given and taken read given and taken, as «منح» and «سحب» say", testName = "dfc4dee9-45d3-49f7-8def-7006c2f59218", priority = 17, groups = "UC-069")
    public void aPermissionAndATableGivenAndTakenReadGivenAndTaken() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person sara = People.in(project);
        final @NotNull String permission = "/projects/" + project + "/users/" + sara.id() + "/permissions/approveEntries";
        given(Api.asAdmin()).post(permission).then().statusCode(200);
        given(Api.asAdmin()).delete(permission).then().statusCode(200);
        final @NotNull String table = Structure.addTable(project, Structure.addCapital(project, "سعد"), "زيد");
        People.seeTables(project, sara.id(), false, table).then().statusCode(200);
        People.seeTables(project, sara.id(), true, table).then().statusCode(200);
        final @NotNull List<Map<String, Object>> lines = History.of(Api.asAdmin(), project, "?area=people").subList(0, 4);
        assertEquals(lines.stream().map(line -> line.get("action") + " " + line.get("thing")).toList(),
                List.of("given tableSight", "taken tableSight", "taken permission", "given permission"));
    }

    @Test(description = "Taking a permission the person does not hold writes no line", testName = "d619b775-93fa-46c3-b2fa-0fabe59c64e3", priority = 18, groups = "UC-069")
    public void takingAPermissionThePersonDoesNotHoldWritesNoLine() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person sara = People.in(project);
        final @NotNull Object before = newestLine(project);
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + sara.id() + "/permissions/approveEntries").then().statusCode(200);
        assertEquals(newestLine(project), before);
    }

    /** The action and name of every entry line of «سجل المشروع» of projectId, read a page at a time to its end, newest first. */
    private static @NotNull List<String> entryLines(final @NotNull String projectId) {
        final @NotNull List<String> names = new ArrayList<>();
        for (List<Map<String, Object>> page = History.of(Api.asAdmin(), projectId, "?area=entries"); !page.isEmpty();
             page = History.of(Api.asAdmin(), projectId, "?area=entries&before=" + page.getLast().get("id"))) {
            page.stream().filter(line -> "entry".equals(line.get("thing"))).forEach(line -> names.add(line.get("action") + " " + line.get("name")));
        }
        return names;
    }

    @Test(description = "A project files load longer than a page is one line for each entry it sent and each it approved, across the pages, and none for their parts", testName = "883afaad-af38-48d1-bafd-60d4c99ef5e1", priority = 19, groups = "UC-069")
    public void aProjectFilesLoadLongerThanAPageIsOneLineForEachEntryItSentAndEachItApprovedAcrossThePages() {
        final @NotNull String project = Projects.approved();
        final int before = entryLines(project).size();
        final int loaded = 5 * Paging.configured().size() / 2;
        Entries.many(project, loaded);
        final @NotNull List<String> lines = entryLines(project);
        assertEquals(lines.size(), before + 2 * loaded, lines.toString());
        assertEquals(new HashSet<>(lines).size(), lines.size(), lines.toString());
    }
}
