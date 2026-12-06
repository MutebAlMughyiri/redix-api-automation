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
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class RecordAPurchaseExpenseTest {
    private static @NotNull Map<String, Object> purchase(final @NotNull String projectId) {
        return Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
    }

    private static @NotNull Map<String, Object> columns(final @NotNull Map<String, Object> body) {
        final @NotNull Map<String, Object> values = new HashMap<>();
        ((Map<?, ?>) body.get("columnValues")).forEach((key, value) -> values.put((String) key, value));
        body.put("columnValues", values);
        return values;
    }

    private static @NotNull Response record(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return Entries.record(Api.asAdmin(), projectId, body);
    }

    private static @NotNull JsonPath read(final @NotNull String projectId, final @NotNull String entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries/" + entryId).then().statusCode(200).extract().jsonPath();
    }

    private static void refusedAs(final @NotNull Response answer, final int status, final @NotNull String code) {
        answer.then().statusCode(status).body("code", equalTo(code));
    }

    private static void refusedOver(final @NotNull Response answer, final @NotNull String code, final @NotNull String columnKey) {
        answer.then().statusCode(400).body("code", equalTo(code)).body("columnKey", equalTo(columnKey));
    }

    private static @NotNull String column(final @NotNull String projectId, final @NotNull String name, final @NotNull String holds, final boolean required) {
        return Structure.addColumn(projectId, Structure.PURCHASES_SET, name, holds, required);
    }

    private static @NotNull String upload(final @NotNull String projectId, final byte @NotNull [] file) {
        return Files.upload(Api.asAdmin(), "/projects/" + projectId + "/attachments", "invoice.png", file, "image/png").then().statusCode(anyOf(equalTo(200), equalTo(201))).extract().path("id");
    }

    private static @NotNull Person custodianIn(final @NotNull String projectId, final @NotNull String... permissions) {
        final @NotNull Person person = People.in(projectId, permissions);
        given(Api.asAdmin()).body(Map.of("type", "cashCustody", "name", "Custody " + person.email(), "custodianId", person.id())).post("/projects/" + projectId + "/accounts")
                .then().statusCode(200);
        return person;
    }

    private static @NotNull String accountOf(final @NotNull String projectId, final @NotNull String name) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/accounts").then().statusCode(200).extract().path("find { it.name == '" + name + "' }.id");
    }

    @Test(description = "An expense is sent with its item supplier date total account and method and no file", testName = "a083c2b2-146b-47ed-b322-625e76e5dede", priority = 1)
    public void anExpenseIsSentWithItsItemSupplierDateTotalAccountAndMethodAndNoFile() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String supplier = Suppliers.add(project, "Cement Co");
        body.putAll(Map.of("supplierId", supplier, "submit", true));
        final @NotNull String id = record(project, body).then().statusCode(201).body("status", equalTo("pendingApproval")).body("amount", equalTo(200)).extract().path("id");
        final @NotNull JsonPath entry = read(project, id);
        assertEquals(entry.getString("itemId"), body.get("itemId"));
        assertEquals(entry.getString("entry.supplierId"), supplier);
        assertEquals(entry.getString("entry.paymentMethodId"), body.get("paymentMethodId"));
        assertEquals(entry.getString("entry.accountId"), body.get("accountId"));
        assertEquals(entry.getString("entry.entryDate"), body.get("date"));
        assertEquals(entry.getList("attachments"), List.of());
    }

    @Test(description = "An expense is its total on its one date", testName = "99e6fb57-a4e9-47b5-afb5-2d8412501c3d", priority = 2)
    public void anExpenseIsItsTotalOnItsOneDate() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull JsonPath entry = read(project, record(project, body).then().statusCode(201).extract().path("id"));
        assertEquals(entry.getDouble("entry.amount"), 200.0);
        assertEquals(entry.getString("entry.entryDate"), body.get("date"));
    }

    @Test(description = "A draft with no file is sent later with no file", testName = "0fba9a3b-180a-4bcd-988b-125303852a79", priority = 3)
    public void aDraftWithNoFileIsSentLaterWithNoFile() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = record(project, purchase(project)).then().statusCode(201).body("status", equalTo("draft")).extract().path("id");
        Entries.submit(project, id);
        assertEquals(read(project, id).getString("entry.status"), "pendingApproval");
        assertEquals(read(project, id).getList("attachments"), List.of());
    }

    @Test(description = "A deduction says why in its notes", testName = "fa7dee0d-04d4-46cd-a469-1c0886694371", priority = 4)
    public void aDeductionSaysWhyInItsNotes() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.putAll(Map.of("amount", 50, "movement", "minus", "description", ""));
        refusedAs(record(project, body), 400, "deductionNeedsDescription");
        body.put("description", "   ");
        refusedAs(record(project, body), 400, "deductionNeedsDescription");
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "description", "Discount on the cement"));
        record(project, body).then().statusCode(201).body("amount", equalTo(-50));
    }

    @Test(description = "A contracts table is refused a column of its items purchases", testName = "ef836b23-a9df-45fd-b88c-83661ccfb3cc", priority = 5)
    public void aContractsTableIsRefusedAColumnOfItsItemsPurchases() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull String price = Structure.key(project, Structure.PURCHASES_SET, "سعر الحبة");
        final @NotNull Map<String, Object> body = Entries.paymentOf(project, item, Contracts.add(project, item, "Contractor Co"), 3000);
        body.put("columnValues", Map.of(price, "100"));
        refusedOver(record(project, body), "unknownColumn", price);
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "columnValues", Map.of()));
        record(project, body).then().statusCode(201).body("amount", equalTo(3000));
    }

    @Test(description = "What was typed is refused when it cannot be kept", testName = "ea4d45c7-6d13-4331-8222-c0d7dce1bd9c", priority = 6)
    public void whatWasTypedIsRefusedWhenItCannotBeKept() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String quantity = Structure.key(project, Structure.PURCHASES_SET, "العدد");
        columns(body).put(quantity, "two");
        refusedOver(record(project, body), "invalidColumnValue", quantity);
        columns(body).put(quantity, "2");
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "description", "d".repeat(2001)));
        refusedAs(record(project, body), 400, "invalidDescription");
    }

    @Test(description = "Description for every entry_a product and its notes become one description and the columns take the workbooks words", testName = "12308480-a6d3-4dc4-8497-aa701fd63ad2", priority = 7, enabled = false)
    public void descriptionForEveryEntryAProductAndItsNotesBecomeOneDescriptionAndTheColumnsTakeTheWorkbooksWords() {
        throw new AssertionError("about the migration that joined a purchase's product and notes into its description, inside the server; Go's internal/db tests prove it");
    }

    @Test(description = "Column values on the entry_every value the product the price and the quantity move to the entry unchanged and the supplier is optional", testName = "fa9cc27b-adf9-4e0d-9337-6a351f4522a8", priority = 8, enabled = false)
    public void columnValuesOnTheEntryEveryValueTheProductThePriceAndTheQuantityMoveToTheEntryUnchangedAndTheSupplierIsOptional() {
        throw new AssertionError("about the migration that moved every value onto the entry, inside the server; Go's internal/db tests prove it");
    }

    @Test(description = "The purchases supplier is optional so one with none is sent and holds no supplier row", testName = "f8095045-8df8-407c-8cf9-3f35348f7b48", priority = 9)
    public void thePurchasesSupplierIsOptionalSoOneWithNoneIsSentAndHoldsNoSupplierRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("submit", true);
        final @NotNull String id = record(project, body).then().statusCode(201).body("status", equalTo("pendingApproval")).extract().path("id");
        assertEquals(read(project, id).getString("entry.supplierId"), null);
    }

    @Test(description = "A purchase that names a supplier keeps its row", testName = "7bc6eeca-3174-40c9-bd69-72142250beeb", priority = 10)
    public void aPurchaseThatNamesASupplierKeepsItsRow() {
        final @NotNull String project = Projects.approved();
        final @NotNull String supplier = Suppliers.add(project, "Cement Co");
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("supplierId", supplier);
        final @NotNull String id = record(project, body).then().statusCode(201).extract().path("id");
        assertEquals(read(project, id).getString("entry.supplierId"), supplier);
        given(Api.asAdmin()).get("/projects/" + project + "/entries").then().body("find { it.id == '" + id + "' }.supplierName", equalTo("Cement Co"));
    }

    @Test(description = "A purchase with no supplier is on the VAT statement with no party and no VAT number", testName = "cf4d1bac-5159-4cc3-b466-b115d7185ebd", priority = 11, enabled = false)
    public void aPurchaseWithNoSupplierIsOnTheVatStatementWithNoPartyAndNoVatNumber() {
        throw new AssertionError("read from the VAT statement's workbook, which no JSON route answers; Go's internal/reports tests read it cell by cell");
    }

    @Test(description = "A supplier not in the register is refused", testName = "1a66df66-e9a4-41be-8153-6b78c8d18317", priority = 12)
    public void aSupplierNotInTheRegisterIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("supplierId", UUID.randomUUID().toString());
        refusedAs(record(project, body), 400, "unknownSupplier");
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "supplierId", Suppliers.add(Projects.approved(), "Elsewhere Co")));
        refusedAs(record(project, body), 400, "unknownSupplier");
    }

    @Test(description = "A disabled supplier is refused", testName = "24a55d1a-016d-4dc0-b7ab-cdf4444ad5ce", priority = 13)
    public void aDisabledSupplierIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String supplier = Suppliers.add(project, "Cement Co");
        given(Api.asAdmin()).post("/projects/" + project + "/suppliers/" + supplier + "/disable").then().statusCode(200);
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("supplierId", supplier);
        refusedAs(record(project, body), 400, "unknownSupplier");
    }

    @Test(description = "Field uses their own pending supplier and not anothers", testName = "49d4aac0-c22d-4aa5-82fb-631c60ad6704", priority = 14)
    public void fieldUsesTheirOwnPendingSupplierAndNotAnothers() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries", "addSupplier", "chargeAnyAccount");
        final @NotNull Person other = People.in(project, "recordEntries", "addSupplier");
        final @NotNull String mine = given(field.asked()).body(Map.of("name", "Mine Co")).post("/projects/" + project + "/suppliers").then().statusCode(201).extract().path("id");
        final @NotNull String theirs = given(other.asked()).body(Map.of("name", "Theirs Co")).post("/projects/" + project + "/suppliers").then().statusCode(201).extract().path("id");
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("supplierId", mine);
        Entries.record(field.asked(), project, body).then().statusCode(201);
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "supplierId", theirs));
        refusedAs(Entries.record(field.asked(), project, body), 400, "unknownSupplier");
    }

    @Test(description = "Open question4_field charges an account they are a custodian of", testName = "577970b9-1a76-4995-bb0e-254e49dd6b3c", priority = 15)
    public void openQuestion4FieldChargesAnAccountTheyAreACustodianOf() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = custodianIn(project, "recordEntries");
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("accountId", accountOf(project, "Custody " + field.email()));
        Entries.record(field.asked(), project, body).then().statusCode(201);
    }

    @Test(description = "Open question4_field cannot charge an account they are not a custodian of", testName = "99ca9e77-ed72-4329-8eea-262fbe409eb0", priority = 16)
    public void openQuestion4FieldCannotChargeAnAccountTheyAreNotACustodianOf() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull Person field = custodianIn(project, "recordEntries");
        body.put("accountId", accountOf(project, "Bank"));
        refusedAs(Entries.record(field.asked(), project, body), 400, "accountNotOffered");
    }

    @Test(description = "Charge any account lets finance charge any active account and not a disabled one", testName = "24729d2d-5a9b-4c5e-8687-617ece8488ad", priority = 17)
    public void chargeAnyAccountLetsFinanceChargeAnyActiveAccountAndNotADisabledOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person finance = People.in(project, "recordEntries", "chargeAnyAccount");
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull Person custodian = custodianIn(project, "recordEntries");
        body.put("accountId", accountOf(project, "Custody " + custodian.email()));
        Entries.record(finance.asked(), project, body).then().statusCode(201);
        given(Api.asAdmin()).post("/projects/" + project + "/accounts/" + body.get("accountId") + "/disable").then().statusCode(200);
        body.put("id", UUID.randomUUID().toString());
        refusedAs(Entries.record(finance.asked(), project, body), 400, "accountNotOffered");
    }

    @Test(description = "An item that takes no purchases or is disabled or of another project is refused", testName = "90f5a584-2956-49d2-b461-260159396c3a", priority = 18)
    public void anItemThatTakesNoPurchasesOrIsDisabledOrOfAnotherProjectIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> payments = purchase(project);
        payments.put("itemId", Structure.itemId(project, Structure.EMPTY_ITEM));
        refusedAs(record(project, payments), 400, "unknownTable");
        final @NotNull Map<String, Object> disabled = purchase(project);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + disabled.get("itemId") + "/disable").then().statusCode(200);
        refusedAs(record(project, disabled), 400, "unknownTable");
        final @NotNull String other = Projects.approved();
        final @NotNull Map<String, Object> theirs = purchase(Projects.approved());
        final @NotNull Map<String, Object> body = Entries.purchaseOf(other, Structure.itemId(other, Structure.OTHER_ITEM));
        body.putAll(Map.of("itemId", theirs.get("itemId"), "tableId", theirs.get("tableId")));
        refusedAs(record(other, body), 400, "unknownTable");
    }

    @Test(description = "A disabled payment method is refused", testName = "0835866a-c43b-4397-9f71-8edddf8f7ad3", priority = 19)
    public void aDisabledPaymentMethodIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        given(Api.asAdmin()).post("/projects/" + project + "/payment-methods/" + body.get("paymentMethodId") + "/disable").then().statusCode(200);
        refusedAs(record(project, body), 400, "unknownPaymentMethod");
    }

    @Test(description = "A required column is asked of every item of its set when sending", testName = "32c25c4f-082a-4c13-a043-505dc8e21ee1", priority = 20)
    public void aRequiredColumnIsAskedOfEveryItemOfItsSetWhenSending() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String key = column(project, "Truck number", "text", true);
        body.put("submit", true);
        refusedOver(record(project, body), "requiredColumnMissing", key);
        final @NotNull Map<String, Object> sameSet = Entries.purchaseOf(project, Structure.itemId(project, "الخرسانة"));
        sameSet.put("submit", true);
        refusedOver(record(project, sameSet), "requiredColumnMissing", key);
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull Map<String, Object> payment = Entries.paymentOf(project, item, Contracts.add(project, item, "Contractor Co"), 3000);
        payment.put("submit", true);
        record(project, payment).then().statusCode(201);
    }

    @Test(description = "A draft can wait for a required column", testName = "2dbe94f0-a27a-4ee1-990c-ea352730b0ad", priority = 21)
    public void aDraftCanWaitForARequiredColumn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        column(project, "Truck number", "text", true);
        record(project, body).then().statusCode(201).body("status", equalTo("draft"));
    }

    @Test(description = "A column that is made required is asked when sending", testName = "6394fb7e-4d0e-4043-84f4-25b154b1fea0", priority = 22)
    public void aColumnThatIsMadeRequiredIsAskedWhenSending() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String columns = Structure.columnsOf(project, Structure.PURCHASES_SET);
        final @NotNull String quantity = given(Api.asAdmin()).get(columns).then().extract().path("find { it.name == 'العدد' }.id");
        given(Api.asAdmin()).body(Map.of("name", "العدد", "isRequired", true, "showInReports", true)).put(columns + "/" + quantity).then().statusCode(200);
        body.put("submit", true);
        refusedOver(record(project, body), "requiredColumnMissing", Structure.key(project, Structure.PURCHASES_SET, "العدد"));
    }

    @Test(description = "Custom values are stored with the entry and an empty one is no value", testName = "b44b32c4-463d-4210-9378-90df171fff25", priority = 23)
    public void customValuesAreStoredWithTheEntryAndAnEmptyOneIsNoValue() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String truck = column(project, "Truck number", "text", false);
        final @NotNull String driver = column(project, "Driver", "text", false);
        columns(body).putAll(Map.of(truck, "Truck 7", driver, ""));
        final @NotNull String kept = read(project, record(project, body).then().statusCode(201).extract().path("id")).getString("entry.columnValues");
        assertTrue(kept.contains("Truck 7"), kept);
        assertFalse(kept.contains(driver), "an empty value is no value: " + kept);
    }

    @Test(description = "A value that does not fit its column is refused naming it", testName = "1005010f-4214-4959-94e6-a4727a2a895d", priority = 24)
    public void aValueThatDoesNotFitItsColumnIsRefusedNamingIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String weight = column(project, "Weight", "number", false);
        columns(body).put(weight, "heavy");
        refusedOver(record(project, body), "invalidColumnValue", weight);
    }

    @Test(description = "A value that fits its column is kept", testName = "b6e476c4-24ca-454b-96e0-c93b0c19255b", priority = 25)
    public void aValueThatFitsItsColumnIsKept() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String weight = column(project, "Weight", "number", false);
        final @NotNull String delivered = column(project, "Delivered", "date", false);
        columns(body).putAll(Map.of(weight, "12.5", delivered, "2026-11-01"));
        final @NotNull String kept = read(project, record(project, body).then().statusCode(201).extract().path("id")).getString("entry.columnValues");
        assertTrue(kept.contains("12.5") && kept.contains("2026-11-01"), kept);
    }

    @Test(description = "A value for a column the items set does not hold is refused", testName = "bdc86e8e-335c-4561-8316-067d88f756d2", priority = 26)
    public void aValueForAColumnTheItemsSetDoesNotHoldIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String elsewhere = Structure.addColumn(project, Structure.PAYMENTS_SET, "Stage", "text", false);
        columns(body).put(elsewhere, "Foundations");
        refusedOver(record(project, body), "unknownColumn", elsewhere);
    }

    @Test(description = "A removed column is no longer asked", testName = "6207c5de-7285-41e4-9481-4d32646c8e26", priority = 27)
    public void aRemovedColumnIsNoLongerAsked() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String columns = Structure.columnsOf(project, Structure.PURCHASES_SET);
        final @NotNull String key = column(project, "Truck number", "text", true);
        given(Api.asAdmin()).delete(columns + "/" + given(Api.asAdmin()).get(columns).then().extract().path("find { it.key == '" + key + "' }.id")).then().statusCode(200);
        body.put("submit", true);
        record(project, body).then().statusCode(201);
    }

    @Test(description = "The file of an invoice is linked to its entry as its invoice", testName = "c06ff89a-c9c3-4738-b9b1-8c4db39cc8ac", priority = 28)
    public void theFileOfAnInvoiceIsLinkedToItsEntryAsItsInvoice() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = upload(project, Files.png(2048));
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("attachmentId", file);
        assertEquals(read(project, record(project, body).then().statusCode(201).extract().path("id")).getList("attachments.attachmentId"), List.of(file));
    }

    @Test(description = "The same file on a second expense is refused", testName = "dfd8d395-c135-4268-9f8d-9fee6e748ce9", priority = 29)
    public void theSameFileOnASecondExpenseIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = upload(project, Files.png(2048));
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("attachmentId", file);
        record(project, body).then().statusCode(201);
        body.put("id", UUID.randomUUID().toString());
        refusedAs(record(project, body), 409, "invoiceAlreadyAttached");
    }

    @Test(description = "The same file sent again is the same file and is refused", testName = "a9378681-7750-4e29-acdf-43551dd13ecd", priority = 30)
    public void theSameFileSentAgainIsTheSameFileAndIsRefused() {
        final @NotNull String project = Projects.approved();
        final byte[] picture = Files.png(2048);
        final @NotNull String file = upload(project, picture);
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("attachmentId", file);
        record(project, body).then().statusCode(201);
        final @NotNull String again = upload(project, picture);
        assertEquals(again, file, "the same bytes from the same person answer the file already kept");
        body.putAll(Map.of("id", UUID.randomUUID().toString(), "attachmentId", again));
        refusedAs(record(project, body), 409, "invoiceAlreadyAttached");
    }

    @Test(description = "A file kept and on no entry is free to use", testName = "33d7d1ad-7b31-4147-8c15-5a65694ef878", priority = 31)
    public void aFileKeptAndOnNoEntryIsFreeToUse() {
        final @NotNull String project = Projects.approved();
        final @NotNull String file = upload(project, Files.png(2048));
        final @NotNull Map<String, Object> body = purchase(project);
        body.putAll(Map.of("attachmentId", file, "submit", true));
        record(project, body).then().statusCode(201);
    }

    @Test(description = "A file of another project is refused on an entry", testName = "0348401c-e8af-4053-9156-5ce6d3bea0ca", priority = 32)
    public void aFileOfAnotherProjectIsRefusedOnAnEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("attachmentId", upload(Projects.approved(), Files.png(2048)));
        refusedAs(record(project, body), 400, "unknownAttachment");
    }

    @Test(description = "An account of another project is refused", testName = "83b44b56-8ff9-4db5-bb72-b464bbc24af1", priority = 33)
    public void anAccountOfAnotherProjectIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("accountId", purchase(Projects.approved()).get("accountId"));
        refusedAs(record(project, body), 400, "accountNotOffered");
    }

    @Test(description = "Someone outside the project cannot record in it", testName = "35852cb6-9231-4629-a981-e278dd476fde", priority = 34)
    public void someoneOutsideTheProjectCannotRecordInIt() {
        final @NotNull String project = Projects.approved();
        Entries.record(People.in(Projects.approved(), "recordEntries", "chargeAnyAccount").asked(), project, purchase(project)).then().statusCode(403);
    }

    @Test(description = "An upload sent again lands once and answers the entry", testName = "321e4d90-ba1f-4012-8613-41b1a7dc9b5c", priority = 35)
    public void anUploadSentAgainLandsOnceAndAnswersTheEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull JsonPath first = record(project, body).then().statusCode(201).extract().jsonPath();
        final @NotNull JsonPath again = record(project, body).then().statusCode(200).extract().jsonPath();
        assertEquals(again.getString("id"), first.getString("id"));
        assertEquals(again.getString("status"), first.getString("status"));
        given(Api.asAdmin()).get("/projects/" + project + "/entries").then().body("findAll { it.id == '" + body.get("id") + "' }.size()", equalTo(1));
    }

    @Test(description = "An ID someone else used is refused and tells them nothing of it", testName = "c0004e13-c416-4dfb-988c-41ccc35ce4ac", priority = 36)
    public void anIdSomeoneElseUsedIsRefusedAndTellsThemNothingOfIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        record(project, body).then().statusCode(201);
        final @NotNull RequestSpecification someone = People.in(project, "recordEntries", "chargeAnyAccount").asked();
        final @NotNull Response refused = Entries.record(someone, project, body);
        refusedAs(refused, 409, "entryExists");
        assertFalse(refused.asString().contains("Cement") || refused.asString().contains("\"number\""), refused.asString());
    }

    @Test(description = "An expense is in the history with who and its total", testName = "d58fc9f3-4604-496e-a3f9-ad1e210fd319", priority = 37)
    public void anExpenseIsInTheHistoryWithWhoAndItsTotal() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("submit", true);
        final double total = record(project, body).then().statusCode(201).extract().jsonPath().getDouble("amount");
        final @NotNull Map<String, Object> line = History.of(Api.asAdmin(), project, "?area=entries").get(0);
        assertEquals(line.get("action"), "sent");
        assertEquals(line.get("by"), History.nameOf(project, People.admin().userId()));
        assertEquals(((Number) line.get("amount")).doubleValue(), total);
    }

    @Test(description = "A draft is created in the history rather than submitted", testName = "414a92f8-a22a-465d-880d-0dca8cbbfe96", priority = 38)
    public void aDraftIsCreatedInTheHistoryRatherThanSubmitted() {
        final @NotNull String project = Projects.approved();
        record(project, purchase(project)).then().statusCode(201);
        assertEquals(History.of(Api.asAdmin(), project, "?area=entries").get(0).get("action"), "drafted");
    }

    @Test(description = "The search puts what the caller used most first and then by name", testName = "f62a1980-9583-401d-8c1c-9180868c4371", priority = 39)
    public void theSearchPutsWhatTheCallerUsedMostFirstAndThenByName() {
        final @NotNull String project = Projects.approved();
        final @NotNull String used = Suppliers.add(project, "Zinc Co");
        Suppliers.add(project, "Alpha Co");
        for (int i = 0; i < 3; i++) {
            final @NotNull Map<String, Object> body = purchase(project);
            body.put("supplierId", used);
            record(project, body).then().statusCode(201);
        }
        final @NotNull JsonPath found = given(Api.asAdmin()).queryParam("text", "Co").get("/projects/" + project + "/suppliers/search").then().statusCode(200).extract().jsonPath();
        assertEquals(found.getString("[0].name"), "Zinc Co");
        assertEquals(found.getInt("[0].timesUsed"), 3);
    }

    @Test(description = "Most used is the callers own not someone elses", testName = "f77f13f9-79b3-4039-98e9-ce766e7587d7", priority = 40)
    public void mostUsedIsTheCallersOwnNotSomeoneElses() {
        final @NotNull String project = Projects.approved();
        final @NotNull String used = Suppliers.add(project, "Zinc Co");
        Suppliers.add(project, "Alpha Co");
        for (int i = 0; i < 3; i++) {
            final @NotNull Map<String, Object> body = purchase(project);
            body.put("supplierId", used);
            record(project, body).then().statusCode(201);
        }
        final @NotNull List<String> names = given(People.in(project, "recordEntries").asked()).get("/projects/" + project + "/suppliers/search").then().statusCode(200).extract().path("name");
        assertTrue(names.indexOf("Alpha Co") < names.indexOf("Zinc Co"), "someone else's purchases do not rank " + names);
    }

    @Test(description = "A price and a quantity are values kept with the entry and reckon nothing", testName = "977b4c9e-a626-46a8-9b46-dfa8d7d34543", priority = 41)
    public void aPriceAndAQuantityAreValuesKeptWithTheEntryAndReckonNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String price = Structure.key(project, Structure.PURCHASES_SET, "سعر الحبة");
        final @NotNull String quantity = Structure.key(project, Structure.PURCHASES_SET, "العدد");
        columns(body).putAll(Map.of(price, "125.5", quantity, "4"));
        body.put("amount", 450);
        final @NotNull String id = record(project, body).then().statusCode(201).body("amount", equalTo(450)).extract().path("id");
        final @NotNull String kept = read(project, id).getString("entry.columnValues");
        assertTrue(kept.contains("125.5") && kept.contains("\"4\""), kept);
    }

    @Test(description = "An entry with no amount is refused", testName = "3d1ed7bc-d188-49c9-b78f-abb4da41101e", priority = 42)
    public void anEntryWithNoAmountIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        columns(body).putAll(Map.of(Structure.key(project, Structure.PURCHASES_SET, "سعر الحبة"), "100", Structure.key(project, Structure.PURCHASES_SET, "العدد"), "2"));
        body.remove("amount");
        refusedAs(record(project, body), 400, "invalidAmount");
    }

    @Test(description = "An entry with no movement type is refused", testName = "4b217354-9e38-59f6-992b-f814ecebe7e7", priority = 43)
    public void anEntryWithNoMovementTypeIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        for (final @NotNull Object movement : List.of("sideways", "", 3, "notChosen")) {
            body.put("movement", movement);
            refusedAs(record(project, body), 400, "movementNeeded");
        }
        body.put("movement", null);
        refusedAs(record(project, body), 400, "movementNeeded");
        body.remove("movement");
        refusedAs(record(project, body), 400, "movementNeeded");
    }

    @Test(description = "An expense keeps the id the phone made and its description with the spaces cut off", testName = "02e49682-1483-4996-9a68-3ce88b218d16", priority = 44)
    public void anExpenseKeepsTheIdThePhoneMadeAndItsDescriptionWithTheSpacesCutOff() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("description", "  Cement bags  ");
        record(project, body).then().statusCode(201).body("id", equalTo(body.get("id")));
        assertEquals(read(project, (String) body.get("id")).getString("entry.description"), "Cement bags");
    }

    @Test(description = "An amount that is nothing below zero too big or of more than two decimals is refused", testName = "f6d9bf90-60c3-4f32-bd76-d6c47bd8571f", priority = 46)
    public void anAmountThatIsNothingBelowZeroTooBigOrOfMoreThanTwoDecimalsIsRefused() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull Object amount : List.of(0, -5, 1.234, new BigDecimal("1000000000000000.99"), "كثير")) {
            final @NotNull Map<String, Object> body = purchase(project);
            body.put("amount", amount);
            refusedAs(record(project, body), 400, "invalidAmount");
        }
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("id", new UUID(0, 0).toString());
        refusedAs(record(project, body), 400, "invalidEntryId");
    }

    @Test(description = "Every value a column cannot hold is refused naming it", testName = "c431183a-a408-466a-b4f0-04611398cae5", priority = 47)
    public void everyValueAColumnCannotHoldIsRefusedNamingIt() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull String unknown : List.of("product", "column.nothing")) {
            final @NotNull Map<String, Object> body = purchase(project);
            columns(body).put(unknown, "1");
            refusedOver(record(project, body), "unknownColumn", unknown);
        }
        final @NotNull String price = Structure.key(project, Structure.PURCHASES_SET, "سعر الحبة");
        final @NotNull String quantity = Structure.key(project, Structure.PURCHASES_SET, "العدد");
        for (final @NotNull List<String> typed : List.of(List.of(price, "1.234"), List.of(price, "-5"), List.of(quantity, "كثير"), List.of(quantity, "-2"), List.of(quantity, "2.125"))) {
            final @NotNull Map<String, Object> body = purchase(project);
            columns(body).put(typed.get(0), typed.get(1));
            refusedOver(record(project, body), "invalidColumnValue", typed.get(0));
        }
    }

    @Test(description = "An entry is dated from its projects first day to its today", testName = "cbc9dfc8-d91e-4fce-8e9f-2ba3c9211237", priority = 48)
    public void anEntryIsDatedFromItsProjectsFirstDayToItsToday() {
        final @NotNull LocalDate today = Projects.today();
        final @NotNull String project = Projects.approvedFrom(today.minusDays(15));
        for (final @NotNull LocalDate day : List.of(today.minusDays(15), today)) {
            final @NotNull Map<String, Object> body = purchase(project);
            body.put("date", day.toString());
            record(project, body).then().statusCode(201);
        }
        for (final @NotNull LocalDate day : List.of(today.minusDays(16), today.plusDays(1), LocalDate.of(1, 1, 1))) {
            final @NotNull Map<String, Object> body = purchase(project);
            body.put("date", day.toString());
            refusedAs(record(project, body), 400, "invalidDate");
        }
    }

    @Test(description = "Someone who is not its custodian cannot charge a custody", testName = "2dc96404-5dcf-484a-85fd-c75ed0f68999", priority = 49)
    public void someoneWhoIsNotItsCustodianCannotChargeACustody() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull Person custodian = custodianIn(project, "recordEntries");
        final @NotNull Person someone = People.in(project, "recordEntries");
        body.put("accountId", accountOf(project, "Custody " + custodian.email()));
        refusedAs(Entries.record(someone.asked(), project, body), 400, "accountNotOffered");
        body.put("id", UUID.randomUUID().toString());
        record(project, body).then().statusCode(201);
    }

    @Test(description = "An expense goes on any table of its item", testName = "ba8c15a4-e7cb-4e7c-891c-764de64bfba6", priority = 50)
    public void anExpenseGoesOnAnyTableOfItsItem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        final @NotNull String second = Structure.addTable(project, (String) body.get("itemId"), "Rebar 12");
        body.put("tableId", second);
        final @NotNull String id = record(project, body).then().statusCode(201).extract().path("id");
        assertEquals(read(project, id).getString("tableId"), second);
    }

    @Test(description = "Someone who does not record entries is offered no table", testName = "b1da63aa-c1d0-4dd9-8342-0797c35a7908", priority = 51)
    public void someoneWhoDoesNotRecordEntriesIsOfferedNoTable() {
        final @NotNull String project = Projects.approved();
        for (final @NotNull Person person : List.of(People.in(project), People.in(project, "approveEntries", "seeReports", "moveMoney"))) {
            refusedAs(Entries.record(person.asked(), project, purchase(project)), 400, "unknownTable");
        }
    }

    @Test(description = "An item and a table of another item are refused together", testName = "32f7a6f6-d315-4045-a8e0-9c2c340333df", priority = 52)
    public void anItemAndATableOfAnotherItemAreRefusedTogether() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> other = Entries.purchaseOf(project, Structure.itemId(project, "الخرسانة"));
        final @NotNull Map<String, Object> body = purchase(project);
        body.put("itemId", other.get("itemId"));
        refusedAs(record(project, body), 400, "unknownTable");
        final @NotNull Map<String, Object> swapped = purchase(project);
        swapped.put("tableId", other.get("tableId"));
        refusedAs(record(project, swapped), 400, "unknownTable");
    }

    @Test(description = "A finished project records no expense", testName = "78d54b36-e885-461f-87da-533bd7ffe2c7", priority = 53)
    public void aFinishedProjectRecordsNoExpense() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        given(Api.asAdmin()).post("/projects/" + project + "/close").then().statusCode(200);
        refusedAs(record(project, body), 409, "projectFinished");
    }

    @Test(description = "An entrys today is its projects today in its zone", testName = "c186227a-e3f7-498e-968d-97bff1182c7e", priority = 54)
    public void anEntrysTodayIsItsProjectsTodayInItsZone() {
        for (final @NotNull String zone : List.of("Asia/Shanghai", "America/Los_Angeles")) {
            final @NotNull String project = Projects.approvedFrom(Projects.today().minusDays(2));
            given(Api.asAdmin()).body(Map.of("timeZone", zone)).put("/projects/" + project + "/time-zone").then().statusCode(200);
            final @NotNull LocalDate today = LocalDate.now(ZoneId.of(zone));
            final @NotNull Map<String, Object> tomorrow = purchase(project);
            tomorrow.put("date", today.plusDays(1).toString());
            refusedAs(record(project, tomorrow), 400, "invalidDate");
            final @NotNull Map<String, Object> body = purchase(project);
            body.put("date", today.toString());
            record(project, body).then().statusCode(201);
        }
    }

    @Test(description = "An entry is not sent without an account", testName = "20d6278e-8205-4ea2-bf69-52aab7d53c4f", priority = 55)
    public void anEntryIsNotSentWithoutAnAccount() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = purchase(project);
        body.putAll(Map.of("accountId", new UUID(0, 0).toString(), "submit", true));
        refusedAs(record(project, body), 400, "requiredColumnMissing");
        final @NotNull Map<String, Object> kept = purchase(project);
        kept.put("submit", true);
        record(project, kept).then().statusCode(201);
    }
}
