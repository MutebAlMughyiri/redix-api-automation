// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.Files;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;
import redix.support.Workbook;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class RecordAContractorPaymentTest {
    private static @NotNull String item(final @NotNull String projectId) {
        return Structure.itemId(projectId, Structure.EMPTY_ITEM);
    }

    /** A contract of value on an item, or an open one for a value of 0. */
    private static @NotNull String contract(final @NotNull String projectId, final @NotNull String itemId, final int value) {
        return Contracts.add(projectId, itemId, "Contractor " + UUID.randomUUID().toString().substring(0, 6), value);
    }

    private static @NotNull Response record(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return Entries.record(Api.asAdmin(), projectId, body);
    }

    private static @NotNull String approved(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        final @NotNull String id = record(projectId, body).then().statusCode(201).extract().path("id");
        Entries.submit(projectId, id);
        Entries.approve(projectId, id);
        return id;
    }

    private static @NotNull String waiting(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        final @NotNull String id = record(projectId, body).then().statusCode(201).extract().path("id");
        Entries.submit(projectId, id);
        return id;
    }

    private static @NotNull JsonPath contractOf(final @NotNull String projectId, final @NotNull String contractId) {
        return new JsonPath(given(Api.asAdmin()).get("/projects/" + projectId + "/contracts").then().statusCode(200).extract().asString())
                .setRootPath("find { it.id == '" + contractId + "' }");
    }

    private static double itemTotal(final @NotNull String projectId, final @NotNull String itemId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/reports/items/" + itemId).then().statusCode(200).extract().jsonPath().getDouble("total");
    }

    /** How the contract stands: paid, pending, the remaining named remaining, and whether it is overrun. */
    private static @NotNull List<Object> stands(final @NotNull JsonPath answer, final @NotNull String remaining) {
        return List.of(answer.getDouble("paid"), answer.getDouble("pending"), answer.getDouble(remaining), answer.getBoolean("isOverrun"));
    }

    /** The cell under the header named header, of the row numbered row, in the sheet of the item's report workbook. */
    private static @NotNull String under(final @NotNull Workbook book, final @NotNull String sheet, final @NotNull String header, final int row) {
        return book.row(sheet, row).get(book.row(sheet, 2).indexOf(header));
    }

    @Test(description = "A payment goes into its contracts table even when the item has others", testName = "e0f45690-43cc-4a7a-aa66-881d9d64b7f6", priority = 1, groups = "UC-027")
    public void aPaymentGoesIntoItsContractsTableEvenWhenTheItemHasOthers() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        Structure.addTable(project, item, "Villa 1");
        final @NotNull String contract = contract(project, item, 10000);
        final @NotNull String payment = record(project, Entries.paymentOf(project, item, contract, 1000)).then().statusCode(201).extract().path("id");
        assertEquals(Entries.read(project, payment).getString("tableId"), contract);
    }

    @Test(description = "The payment takes its item from the contract", testName = "022c0c7f-771f-46b8-b4ee-fff0b7235f97", priority = 2, groups = "UC-027")
    public void thePaymentTakesItsItemFromTheContract() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        final @NotNull JsonPath entry = Entries.read(project, record(project, Entries.paymentOf(project, item(project), contract, 1000)).then().statusCode(201).extract().path("id"));
        assertEquals(entry.getString("itemId"), item(project));
        assertEquals(entry.getString("tableId"), contract);
    }

    @Test(description = "The payments of A34000 contract leave its remaining and one more overruns it with an alert and is saved", testName = "15ef742f-c0dd-4813-a350-465eba9fb80f", priority = 3, groups = "UC-027")
    public void thePaymentsOfA34000ContractLeaveItsRemainingAndOneMoreOverrunsItWithAnAlertAndIsSaved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 34000);
        approved(project, Entries.paymentOf(project, item(project), contract, 30000));
        assertEquals(contractOf(project, contract).getDouble("remaining"), 4000.0);
        approved(project, Entries.paymentOf(project, item(project), contract, 5000));
        assertEquals(contractOf(project, contract).getDouble("remaining"), -1000.0);
        assertTrue(contractOf(project, contract).getBoolean("isOverrun"));
    }

    @Test(description = "A contract with no value adds up with no remaining and no alert", testName = "066600e8-84c7-4566-85cf-d318465fbafc", priority = 4, groups = "UC-027")
    public void aContractWithNoValueAddsUpWithNoRemainingAndNoAlert() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 0);
        approved(project, Entries.paymentOf(project, item(project), contract, 30000));
        approved(project, Entries.paymentOf(project, item(project), contract, 5000));
        assertEquals(contractOf(project, contract).getDouble("paid"), 35000.0);
        assertEquals(contractOf(project, contract).getDouble("remaining"), 0.0);
        assertEquals(contractOf(project, contract).getBoolean("isOverrun"), false);
    }

    @Test(description = "Only an approved payment is paid and a pending one waits beside it", testName = "68411d5a-683f-4a3a-aba9-5a6f37c43320", priority = 5, groups = "UC-027")
    public void onlyAnApprovedPaymentIsPaidAndAPendingOneWaitsBesideIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        approved(project, Entries.paymentOf(project, item(project), contract, 1000));
        waiting(project, Entries.paymentOf(project, item(project), contract, 2000));
        assertEquals(contractOf(project, contract).getDouble("paid"), 1000.0);
        assertEquals(contractOf(project, contract).getDouble("pending"), 2000.0);
        assertEquals(contractOf(project, contract).getDouble("remaining"), 9000.0);
    }

    @Test(description = "A draft and a rejected payment count for nothing", testName = "8c514f1f-d501-4834-bf04-80a7e5921157", priority = 6, groups = "UC-027")
    public void aDraftAndARejectedPaymentCountForNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        record(project, Entries.paymentOf(project, item(project), contract, 1000)).then().statusCode(201);
        final @NotNull String rejected = waiting(project, Entries.paymentOf(project, item(project), contract, 2000));
        given(Api.asAdmin()).body(Map.of("reason", "Wrong contract")).post("/projects/" + project + "/entries/" + rejected + "/reject").then().statusCode(200);
        assertEquals(contractOf(project, contract).getDouble("paid"), 0.0);
        assertEquals(contractOf(project, contract).getDouble("pending"), 0.0);
        assertEquals(contractOf(project, contract).getDouble("remaining"), 10000.0);
    }

    @Test(description = "The alert while entering counts what waits so two pending payments cannot overrun unseen", testName = "791e7bf0-bdb0-4dd3-b084-b8ab5417b259", priority = 7, groups = "UC-027")
    public void theAlertWhileEnteringCountsWhatWaitsSoTwoPendingPaymentsCannotOverrunUnseen() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        waiting(project, Entries.paymentOf(project, item(project), contract, 6000));
        waiting(project, Entries.paymentOf(project, item(project), contract, 6000));
        final @NotNull JsonPath seen = contractOf(project, contract);
        assertEquals(seen.getDouble("pending"), 12000.0);
        assertTrue(seen.getDouble("remaining") - seen.getDouble("pending") < 0, "what waits goes beyond what remains: " + seen.prettify());
    }

    @Test(description = "A payment outside the contract enters the item total and leaves the remaining alone", testName = "72ee73b5-eadd-462d-8286-3929471b1720", priority = 8, groups = "UC-027")
    public void aPaymentOutsideTheContractEntersTheItemTotalAndLeavesTheRemainingAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        final @NotNull Map<String, Object> outside = Entries.paymentOf(project, item(project), contract, 1500);
        outside.put("isOutsideContract", true);
        approved(project, outside);
        assertEquals(contractOf(project, contract).getDouble("remaining"), 10000.0);
        assertEquals(itemTotal(project, item(project)), 1500.0);
    }

    @Test(description = "A deduction of136 reduces the item total and the paid on the contract", testName = "9faf26bf-491a-4793-82f4-8fb9f206d9ba", priority = 9, groups = "UC-027")
    public void aDeductionOf136ReducesTheItemTotalAndThePaidOnTheContract() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        approved(project, Entries.paymentOf(project, item(project), contract, 1000));
        final @NotNull Map<String, Object> deduction = Entries.paymentOf(project, item(project), contract, 136);
        deduction.putAll(Map.of("movement", "minus", "description", "Late delivery penalty"));
        approved(project, deduction);
        assertEquals(contractOf(project, contract).getDouble("paid"), 864.0);
        assertEquals(itemTotal(project, item(project)), 864.0);
    }

    @Test(description = "A payment is sent with no receipt", testName = "dc6608eb-c31e-4699-bfcf-b7e4f31c52db", priority = 11, groups = "UC-027")
    public void aPaymentIsSentWithNoReceipt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract(project, item(project), 10000), 1000);
        body.put("submit", true);
        record(project, body).then().statusCode(201).body("status", equalTo("pendingApproval"));
    }

    @Test(description = "A payment writes no invoice row", testName = "67d325c4-f464-4acc-a47f-fc1b1f4b5e7b", priority = 12, groups = "UC-027")
    public void aPaymentWritesNoInvoiceRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = record(project, Entries.paymentOf(project, item(project), contract(project, item(project), 10000), 1000)).then().statusCode(201).extract()
                .path("id");
        assertEquals(Entries.read(project, id).getList("attachments"), List.of());
    }

    @Test(description = "The receipt is linked as a receipt and a file already on an entry is refused", testName = "79c5bda2-9a04-404f-b954-883e29fcda08", priority = 13, groups = "UC-027")
    public void theReceiptIsLinkedAsAReceiptAndAFileAlreadyOnAnEntryIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        final @NotNull String file = Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "receipt.png", Files.png(2048), "image/png").then().statusCode(201)
                .extract().path("id");
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract, 1000);
        body.put("attachmentId", file);
        final @NotNull JsonPath entry = Entries.read(project, record(project, body).then().statusCode(201).extract().path("id"));
        assertEquals(entry.getList("attachments.attachmentId"), List.of(file));
        assertEquals(entry.getString("attachments[0].role"), "receipt");
        body.put("id", UUID.randomUUID().toString());
        refusedAs(record(project, body), 409, "invoiceAlreadyAttached");
    }

    @Test(description = "A contract whose item is disabled takes no payment", testName = "bab70bb8-d386-4657-ae0f-fb635981bebe", priority = 14, groups = "UC-027")
    public void aContractWhoseItemIsDisabledTakesNoPayment() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract(project, item(project), 10000), 1000);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item(project) + "/disable").then().statusCode(200);
        refusedAs(record(project, body), 400, "unknownTable");
    }

    @Test(description = "Open question4_field charges an account they hold and no other", testName = "3deaf546-756c-45e0-9afa-d7f6a0fa7ac0", priority = 15, groups = "UC-027")
    public void openQuestion4FieldChargesAnAccountTheyHoldAndNoOther() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries");
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract(project, item(project), 10000), 1000);
        given(Api.asAdmin()).body(Map.of("type", "cashCustody", "name", "Site cash", "custodianId", field.id())).post("/projects/" + project + "/accounts").then().statusCode(200);
        refusedAs(Entries.record(field.asked(), project, body), 400, "accountNotOffered");
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "accountId", given(Api.asAdmin()).get("/projects/" + project + "/accounts").then().extract()
                .path("find { it.name == 'Site cash' }.id")));
        Entries.record(field.asked(), project, body).then().statusCode(201);
    }

    @Test(description = "A required custom column is asked of a payment when sending", testName = "6d60f54e-ad74-4c59-8371-74f77020d6d8", priority = 16, groups = "UC-027")
    public void aRequiredCustomColumnIsAskedOfAPaymentWhenSending() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        final @NotNull String key = Structure.addColumn(project, item(project), contract, "Stage", "text", true);
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract, 1000);
        body.put("submit", true);
        record(project, body).then().statusCode(400).body("code", equalTo("requiredColumnMissing")).body("columnKey", equalTo(key));
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "columnValues", Map.of(key, "Foundations")));
        record(project, body).then().statusCode(201);
    }

    @Test(description = "What only a purchase holds is never asked of a payment", testName = "baa865a7-3560-4611-8176-925308194c57", priority = 17, groups = "UC-027")
    public void whatOnlyAPurchaseHoldsIsNeverAskedOfAPayment() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        Structure.addColumn(project, "Truck number", "text", true);
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item, contract(project, item, 10000), 1000);
        body.put("submit", true);
        record(project, body).then().statusCode(201);
    }

    @Test(description = "What was typed is refused when it cannot be kept", testName = "5906c5f7-789c-4d7d-8e58-9eb338e81908", priority = 18, groups = "UC-027")
    public void whatWasTypedIsRefusedWhenItCannotBeKept() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        refusedAs(record(project, Entries.paymentOf(project, item(project), contract, 0)), 400, "invalidAmount");
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract, 1000);
        body.put("description", "d".repeat(2001));
        refusedAs(record(project, body), 400, "invalidDescription");
        final @NotNull Map<String, Object> fraction = Entries.paymentOf(project, item(project), contract, 1000);
        fraction.put("amount", 1.234);
        refusedAs(record(project, fraction), 400, "invalidAmount");
        for (final @NotNull LocalDate date : List.of(Projects.today().minusDays(1), Projects.today().plusDays(1))) {
            final @NotNull Map<String, Object> dated = Entries.paymentOf(project, item(project), contract, 1000);
            dated.put("date", date.toString());
            refusedAs(record(project, dated), 400, "invalidDate");
        }
    }

    @Test(description = "A disabled contract or one of another project is refused", testName = "4cec6292-3af8-4c38-a88a-aa1951f9a61d", priority = 19, groups = "UC-027")
    public void aDisabledContractOrOneOfAnotherProjectIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        given(Api.asAdmin()).post("/projects/" + project + "/contracts/" + contract + "/disable").then().statusCode(200);
        refusedAs(record(project, Entries.paymentOf(project, item(project), contract, 1000)), 400, "unknownTable");
        final @NotNull String other = Projects.approved();
        refusedAs(record(project, Entries.paymentOf(project, item(project), contract(other, item(other), 10000), 1000)), 400, "unknownTable");
    }

    @Test(description = "An empty ID is refused", testName = "e8ceaf0b-3bca-4fce-88aa-caffaa7e4fba", priority = 20, groups = "UC-027")
    public void anEmptyIdIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract(project, item(project), 10000), 1000);
        body.put("id", "00000000-0000-0000-0000-000000000000");
        refusedAs(record(project, body), 400, "invalidEntryId");
    }

    @Test(description = "A finished project records no payment", testName = "a28736f0-73f9-4f44-a214-cc844868aa13", priority = 21, groups = "UC-027")
    public void aFinishedProjectRecordsNoPayment() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract(project, item(project), 10000), 1000);
        Projects.close(project);
        refusedAs(record(project, body), 409, "projectFinished");
    }

    @Test(description = "A payment is in the history", testName = "7a55a2ba-b655-4236-ab61-63cc15062e09", priority = 22, groups = "UC-027")
    public void aPaymentIsInTheHistory() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = item(project);
        Entries.payment(project, item, contract(project, item, 10000), 500, false);
        final @NotNull Map<String, Object> line = History.of(Api.asAdmin(), project, "?area=entries").get(0);
        assertEquals(History.said(line).substring(0, "drafted entry".length()), "drafted entry");
        assertEquals(((Number) line.get("amount")).doubleValue(), 500.0);
    }

    @Test(description = "A payment sent again lands once", testName = "2341617c-8ce5-4de5-a6ba-a64ea6fbd42b", priority = 23, groups = "UC-027")
    public void aPaymentSentAgainLandsOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract(project, item(project), 10000), 1000);
        final @NotNull JsonPath first = record(project, body).then().statusCode(201).extract().jsonPath();
        final @NotNull JsonPath again = record(project, body).then().statusCode(200).body("id", equalTo(body.get("id"))).extract().jsonPath();
        assertEquals(List.of(again.getInt("number"), again.getString("status"), again.getDouble("amount")),
                List.of(first.getInt("number"), first.getString("status"), first.getDouble("amount")));
        given(Api.asAdmin()).get("/projects/" + project + "/entries").then().body("findAll { it.id == '" + body.get("id") + "' }.size()", equalTo(1));
    }

    @Test(description = "Editing a waiting payment counts it once keeps the others and answers ok", testName = "047efbe2-df69-496b-8b9d-77817d3792ec", priority = 24, groups = "UC-027")
    public void editingAWaitingPaymentCountsItOnceKeepsTheOthersAndAnswersOk() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 10000);
        waiting(project, Entries.paymentOf(project, item(project), contract, 1000));
        final @NotNull Map<String, Object> edited = Entries.paymentOf(project, item(project), contract, 2000);
        final @NotNull String id = waiting(project, edited);
        final @NotNull Map<String, Object> change = new HashMap<>(edited);
        change.put("amount", 2500);
        change.remove("submit");
        change.put("lastChange", Entries.lastChange(project, id));
        given(Api.asAdmin()).body(change).put("/projects/" + project + "/entries/" + id).then().statusCode(200);
        assertEquals(contractOf(project, contract).getDouble("pending"), 3500.0);
    }

    @Test(description = "Recording a payment answers how the contract stands once it is counted", testName = "67a09f76-d7a3-4f20-b72e-1d01cf45e3cf", priority = 25, groups = "UC-027")
    public void recordingAPaymentAnswersHowTheContractStandsOnceItIsCounted() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 34000);
        final @NotNull Map<String, Object> first = Entries.paymentOf(project, item(project), contract, 30000);
        first.put("submit", true);
        assertEquals(stands(record(project, first).then().statusCode(201).extract().jsonPath(), "remainingAfter"), List.of(0.0, 0.0, 4000.0, false));
        assertEquals(stands(contractOf(project, contract), "remaining"), List.of(0.0, 30000.0, 34000.0, false));
        assertEquals(stands(record(project, Entries.paymentOf(project, item(project), contract, 5000)).then().statusCode(201).extract().jsonPath(), "remainingAfter"),
                List.of(0.0, 30000.0, -1000.0, true));
        Entries.approve(project, (String) first.get("id"));
        assertEquals(stands(contractOf(project, contract), "remaining"), List.of(30000.0, 0.0, 4000.0, false));
        final @NotNull Map<String, Object> second = Entries.paymentOf(project, item(project), contract, 5000);
        second.put("submit", true);
        assertEquals(stands(record(project, second).then().statusCode(201).extract().jsonPath(), "remainingAfter"), List.of(30000.0, 0.0, -1000.0, true));
        Entries.approve(project, (String) second.get("id"));
        assertEquals(stands(contractOf(project, contract), "remaining"), List.of(35000.0, 0.0, -1000.0, true));
    }

    @Test(description = "The item report and its workbook print each payments place in the contract", testName = "34f0f0e3-3bf5-4a2a-bc57-eb0d4866f2ce", priority = 26, groups = "UC-027")
    public void theItemReportAndItsWorkbookPrintEachPaymentsPlaceInTheContract() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 34000);
        approved(project, Entries.paymentOf(project, item(project), contract, 1000));
        final @NotNull Map<String, Object> outside = Entries.paymentOf(project, item(project), contract, 2000);
        outside.put("isOutsideContract", true);
        approved(project, outside);
        assertEquals(contractOf(project, contract).getDouble("remaining"), 33000.0);
        final @NotNull String report = "/projects/" + project + "/reports/items/" + item(project);
        final @NotNull JsonPath read = given(Api.asAdmin()).get(report).then().statusCode(200).extract().jsonPath().setRootPath("tables.find { it.id == '" + contract + "' }");
        assertEquals(List.of(read.getDouble("paid"), read.getDouble("total")), List.of(1000.0, 3000.0));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), report + "/xlsx");
        assertEquals(List.of(under(book, Structure.EMPTY_ITEM, "الاتفاق", 3), under(book, Structure.EMPTY_ITEM, "المبلغ", 3)), List.of("داخل الاتفاق", "1000"));
        assertEquals(List.of(under(book, Structure.EMPTY_ITEM, "الاتفاق", 4), under(book, Structure.EMPTY_ITEM, "المبلغ", 4)), List.of("خارج الاتفاق", "2000"));
    }

    @Test(description = "A contracts report and its files hold its own payments alone", testName = "7a702f78-8189-4aaf-8c41-7e0947e4315e", priority = 27, groups = "UC-027")
    public void aContractsReportAndItsFilesHoldItsOwnPaymentsAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 34000);
        final @NotNull String paid = approved(project, Entries.paymentOf(project, item(project), contract, 3000));
        approved(project, Entries.paymentOf(project, item(project), contract(project, item(project), 5000), 777));
        final @NotNull String route = "/projects/" + project + "/reports/contracts/" + contract;
        final @NotNull JsonPath report = given(Api.asAdmin()).get(route).then().statusCode(200).extract().jsonPath();
        assertEquals(report.getList("tables.id"), List.of(contract));
        assertEquals(List.of(report.getDouble("tables[0].total"), report.getDouble("total")), List.of(3000.0, 3000.0));
        final @NotNull Workbook book = Workbook.at(Api.asAdmin(), route + "/xlsx");
        assertEquals(book.column(Structure.EMPTY_ITEM, "A").subList(1, 6), List.of("رقم القيد", Entries.read(project, paid).getString("entry.number"), "الاجمالي", "قيمة العقد", "المتبقي"));
        assertEquals(List.of(under(book, Structure.EMPTY_ITEM, "المبلغ", 3), under(book, Structure.EMPTY_ITEM, "المبلغ", 4), under(book, Structure.EMPTY_ITEM, "المبلغ", 5),
                under(book, Structure.EMPTY_ITEM, "المبلغ", 6)), List.of("3000", "3000", "34000", "31000"));
        assertTrue(given(Api.asAdmin()).get(route + "/pdf").then().statusCode(200).extract().asString().startsWith("%PDF"));
    }

    @Test(description = "Another projects contract has no report", testName = "3a4b6d59-0103-4bf9-8298-1eb69106d1f0", priority = 28, groups = "UC-027")
    public void anotherProjectsContractHasNoReport() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 34000);
        final @NotNull String other = Projects.approved();
        for (final @NotNull String file : List.of("", "/pdf", "/xlsx")) {
            given(Api.asAdmin()).get("/projects/" + other + "/reports/contracts/" + contract + file).then().statusCode(404);
        }
    }

    @Test(description = "A payment into a contract table carries no supplier even when the table ticks it", testName = "5fbcb69c-e790-4af9-ade3-dadfa15fed03", priority = 29, groups = "UC-027")
    public void aPaymentIntoAContractTableCarriesNoSupplierEvenWhenTheTableTicksIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> columns = new ArrayList<>(Structure.CONTRACT_COLUMNS);
        columns.add("المورد");
        final @NotNull String contract = given(Api.asAdmin()).body(Map.of("name", "Contractor Z", "columns", Structure.ticks(project, columns), "isContract", true,
                "value", 10000)).post("/projects/" + project + "/items/" + item(project) + "/tables").then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item(project), contract, 1000);
        final @NotNull Map<String, Object> withSupplier = new HashMap<>(body);
        withSupplier.put("supplierId", Suppliers.add(project, "Steel Co"));
        refusedAs(record(project, withSupplier), 400, "unknownColumn");
        final @NotNull String payment = record(project, body).then().statusCode(201).extract().path("id");
        assertNull(given(Api.asAdmin()).get("/projects/" + project + "/entries/" + payment).then().statusCode(200).extract().path("entry.supplierId"));
    }

    @Test(description = "A contract of no value prints its total and nothing remaining", testName = "b9993683-8a99-406a-9f35-59aa76675ea2", priority = 30, groups = "UC-027")
    public void aContractOfNoValuePrintsItsTotalAndNothingRemaining() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 0);
        approved(project, Entries.paymentOf(project, item(project), contract, 3000));
        final @NotNull String route = "/projects/" + project + "/reports/contracts/" + contract;
        final @NotNull List<String> lines = Workbook.at(Api.asAdmin(), route + "/xlsx").column(Structure.EMPTY_ITEM, "A");
        assertTrue(lines.contains("الاجمالي"), lines.toString());
        assertFalse(lines.contains("المتبقي"), lines.toString());
        assertTrue(given(Api.asAdmin()).get(route + "/pdf").then().statusCode(200).extract().asString().startsWith("%PDF"));
    }

    @Test(description = "A contract with no value and no payment yet has its own report, holding its table", testName = "da11ff2b-e355-4f70-8a3a-51059503ce58", priority = 31, groups = "UC-027")
    public void aContractWithNoValueAndNoPaymentYetHasItsOwnReportHoldingItsTable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = contract(project, item(project), 0);
        final @NotNull String route = "/projects/" + project + "/reports/contracts/" + contract;
        final @NotNull JsonPath report = given(Api.asAdmin()).get(route).then().statusCode(200).extract().jsonPath();
        assertEquals(report.getList("tables.id"), List.of(contract));
        assertTrue(report.getBoolean("tables[0].hasNoValue"));
        assertEquals(List.of(report.getList("tables[0].rows").size(), report.getDouble("tables[0].total")), List.of(0, 0.0));
        given(Api.asAdmin()).get(route + "/xlsx").then().statusCode(200);
        assertTrue(given(Api.asAdmin()).get(route + "/pdf").then().statusCode(200).extract().asString().startsWith("%PDF"));
    }

    @Test(description = "An item's report leaves out a contract with no value and no payment yet", testName = "df0985a3-30dd-4364-94db-043e90d98f70", priority = 32, groups = "UC-027")
    public void anItemsReportLeavesOutAContractWithNoValueAndNoPaymentYet() {
        final @NotNull String project = Projects.approved();
        final @NotNull String empty = contract(project, item(project), 0);
        final @NotNull String valued = contract(project, item(project), 5000);
        final @NotNull List<String> tables = given(Api.asAdmin()).get("/projects/" + project + "/reports/items/" + item(project)).then().statusCode(200).extract().jsonPath().getList("tables.id");
        assertTrue(tables.contains(valued), tables.toString());
        assertFalse(tables.contains(empty), tables.toString());
    }
}
