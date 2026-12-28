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

public class ManageContractsTest {
    private static @NotNull String contracts(final @NotNull String projectId) {
        return "/projects/" + projectId + "/contracts";
    }

    /** A contract's terms: a new name and a value of 10,000 on an item of expenses (redix-api #197). */
    private static @NotNull Map<String, Object> terms(final @NotNull String projectId) {
        return new HashMap<>(Map.of("name", "Contract " + UUID.randomUUID().toString().substring(0, 6), "itemId", Structure.itemId(projectId, Structure.EMPTY_ITEM),
                "value", 10000));
    }

    /** body with these terms changed, as an amendment sends a contract's terms whole. */
    private static @NotNull Map<String, Object> with(final @NotNull Map<String, Object> body, final @NotNull Map<String, Object> changed) {
        final @NotNull Map<String, Object> amended = new HashMap<>(body);
        amended.remove("itemId");
        amended.putAll(changed);
        return amended;
    }

    private static @NotNull Response add(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return given(Api.asAdmin()).body(body).post(contracts(projectId));
    }

    private static @NotNull String added(final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        add(projectId, body).then().statusCode(200);
        return listed(projectId).getString("find { it.name == '" + body.get("name") + "' }.id");
    }

    private static @NotNull Response amend(final @NotNull String projectId, final @NotNull String contractId, final @NotNull Map<String, Object> body) {
        return given(Api.asAdmin()).body(body).put(contracts(projectId) + "/" + contractId);
    }

    private static @NotNull JsonPath listed(final @NotNull String projectId) {
        return given(Api.asAdmin()).get(contracts(projectId)).then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull JsonPath one(final @NotNull String projectId, final @NotNull String contractId) {
        return listed(projectId).setRootPath("find { it.id == '" + contractId + "' }");
    }

    /** Records a payment of amount into contractId, a contract added on Contracts, whose table ticks the fixed columns alone, the movement type not
     *  among them (redix-api #196 G10, #211 D7); its id. */
    private static @NotNull String payment(final @NotNull String projectId, final @NotNull String contractId, final int amount, final boolean outside) {
        final @NotNull Map<String, Object> body = Entries.paymentOf(projectId, Structure.itemId(projectId, Structure.EMPTY_ITEM), contractId, amount);
        body.remove("movement");
        body.put("isOutsideContract", outside);
        return Entries.record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
    }

    private static void paid(final @NotNull String projectId, final @NotNull String contractId, final int amount, final boolean outside) {
        final @NotNull String entry = payment(projectId, contractId, amount, outside);
        Entries.submit(projectId, entry);
        Entries.approve(projectId, entry);
    }

    @Test(description = "Finance adds a contract with its name item and value", testName = "5e7a8583-fd35-42cf-9e66-c4ffe5ccf4a2", priority = 1, groups = "UC-020")
    public void financeAddsAContractWithItsNameItemAndValue() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.putAll(Map.of("unitPrice", 250, "quantity", 40, "notes", "Excavation of the plot"));
        final @NotNull JsonPath contract = one(project, added(project, body));
        assertEquals(contract.getString("itemName"), Structure.EMPTY_ITEM);
        assertEquals(contract.getString("name"), body.get("name"));
        assertNull(contract.getString("supplierId"), "a contract asks no contractor");
        assertEquals(contract.getDouble("value"), 10000.0);
        assertEquals(contract.getDouble("unitPrice"), 250.0);
        assertEquals(contract.getDouble("quantity"), 40.0);
        assertEquals(contract.getString("notes"), "Excavation of the plot");
        assertTrue(contract.getBoolean("isActive"));
    }

    @Test(description = "A new contract has its whole value remaining", testName = "76daa69a-5ee9-41af-841a-2ca0c3e88dca", priority = 2, groups = "UC-020")
    public void aNewContractHasItsWholeValueRemaining() {
        final @NotNull String project = Projects.approved();
        final @NotNull JsonPath contract = one(project, added(project, terms(project)));
        assertEquals(contract.getDouble("paid"), 0.0);
        assertEquals(contract.getDouble("remaining"), 10000.0);
        assertFalse(contract.getBoolean("isOverrun"));
    }

    @Test(description = "The remaining is the value less what was paid inside the contract", testName = "df1b79fd-aed1-460d-923a-4ea125116c94", priority = 3, groups = "UC-020")
    public void theRemainingIsTheValueLessWhatWasPaidInsideTheContract() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = Contracts.add(project, Structure.itemId(project, Structure.EMPTY_ITEM), "Contractor Co");
        paid(project, contract, 3000, false);
        paid(project, contract, 1500, true);
        assertEquals(one(project, contract).getDouble("paid"), 3000.0);
        assertEquals(one(project, contract).getDouble("remaining"), 7000.0);
    }

    @Test(description = "A payment beyond the value leaves a negative remaining with an alert", testName = "f6240638-feca-433b-8304-b70642a4aa73", priority = 4, groups = "UC-020")
    public void aPaymentBeyondTheValueLeavesANegativeRemainingWithAnAlert() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = added(project, terms(project));
        paid(project, contract, 12000, false);
        assertEquals(one(project, contract).getDouble("remaining"), -2000.0);
        assertTrue(one(project, contract).getBoolean("isOverrun"));
    }

    @Test(description = "A contract with no value adds up with no remaining and no alert", testName = "7256496b-53c2-4d19-ab06-e4a91e6baa73", priority = 5, groups = "UC-020")
    public void aContractWithNoValueAddsUpWithNoRemainingAndNoAlert() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.remove("value");
        final @NotNull String contract = added(project, body);
        paid(project, contract, 12000, false);
        final @NotNull JsonPath open = one(project, contract);
        assertEquals(open.getDouble("paid"), 12000.0);
        assertEquals(open.getDouble("remaining"), 0.0);
        assertFalse(open.getBoolean("isOverrun"));
    }

    @Test(description = "A contract whose value is left empty or 0 has none set", testName = "6d61a6e7-3f1f-4ff6-b452-6b7e2098ce5b", priority = 6, groups = "UC-020")
    public void aContractWhoseValueIsLeftEmptyOr0HasNoneSet() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> empty = terms(project);
        empty.remove("value");
        final @NotNull Map<String, Object> zero = terms(project);
        zero.put("value", 0);
        for (final @NotNull JsonPath contract : List.of(one(project, added(project, empty)), one(project, added(project, zero)))) {
            assertEquals(contract.getDouble("value"), 0.0);
            assertTrue(contract.getBoolean("hasNoValue"));
        }
        assertFalse(one(project, added(project, terms(project))).getBoolean("hasNoValue"));
    }

    @Test(description = "A value typed is not below zero with at most two decimals", testName = "40fcafb0-8f76-4830-892a-06d70f9c19db", priority = 7, groups = "UC-020")
    public void aValueTypedIsNotBelowZeroWithAtMostTwoDecimals() {
        final @NotNull String project = Projects.approved();
        for (final Object value : List.of(-5, 100.123, "x")) {
            final @NotNull Map<String, Object> body = terms(project);
            body.put("value", value);
            refusedAs(add(project, body), 400, "invalidValue");
        }
        final @NotNull Map<String, Object> body = terms(project);
        body.put("value", 100.25);
        assertEquals(one(project, added(project, body)).getDouble("value"), 100.25);
    }

    @Test(description = "A unit price and a quantity are not below zero with at most two decimals", testName = "f2bef77e-44ef-4a17-9bb2-f1244d7fe409", priority = 8, groups = "UC-020")
    public void aUnitPriceAndAQuantityAreNotBelowZeroWithAtMostTwoDecimals() {
        final @NotNull String project = Projects.approved();
        for (final Map.Entry<String, String> wrong : List.of(Map.entry("unitPrice", "invalidUnitPrice"), Map.entry("quantity", "invalidQuantity"))) {
            for (final Object value : List.of(-1, 1.005, "x")) {
                final @NotNull Map<String, Object> body = terms(project);
                body.put(wrong.getKey(), value);
                refusedAs(add(project, body), 400, wrong.getValue());
            }
        }
        final @NotNull Map<String, Object> body = terms(project);
        body.putAll(Map.of("unitPrice", 0, "quantity", 2.5));
        added(project, body);
    }

    @Test(description = "Notes have at most1000 characters", testName = "12cc0bf1-b548-40b3-8f66-08bb148d2192", priority = 9, groups = "UC-020")
    public void notesHaveAtMost1000Characters() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.put("notes", "n".repeat(1001));
        refusedAs(add(project, body), 400, "invalidNotes");
        body.put("notes", "n".repeat(1000));
        add(project, body).then().statusCode(200);
    }

    @Test(description = "A contract is named by its table and never as another table of the item", testName = "8c47c896-d598-4bd5-9a55-503642074ef2", priority = 10, groups = "UC-020")
    public void aContractIsNamedByItsTableAndNeverAsAnotherTableOfTheItem() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull Map<String, Object> body = terms(project);
        body.put("itemId", item);
        final @NotNull String contract = added(project, body);
        assertEquals(Structure.tablesOf(project, item).getString("find { it.id == '" + contract + "' }.name"), body.get("name"));
        refusedAs(add(project, body), 409, "tableNameTaken");
        body.put("name", "");
        refusedAs(add(project, body), 409, "tableNameTaken");
        body.put("name", "n".repeat(101));
        refusedAs(add(project, body), 400, "invalidName");
    }

    @Test(description = "An item of expenses takes contracts and one of revenue takes none", testName = "438b80e1-f487-4311-8f46-9d22f408198b", priority = 11, groups = "UC-020")
    public void anItemOfExpensesTakesContractsAndOneOfRevenueTakesNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.put("itemId", Structure.itemId(project, Structure.SALE));
        refusedAs(add(project, body), 400, "itemNotOffered");
        body.put("itemId", Structure.itemId(project, Structure.ITEM));
        add(project, body).then().statusCode(200);
    }

    @Test(description = "A disabled item takes no new contract", testName = "ee7b6532-78fb-4abd-9b41-8aadce525e6f", priority = 12, groups = "UC-020")
    public void aDisabledItemTakesNoNewContract() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + Structure.itemId(project, Structure.EMPTY_ITEM) + "/disable").then().statusCode(200);
        refusedAs(add(project, terms(project)), 400, "itemNotOffered");
    }

    @Test(description = "An amendment changes the terms and the name", testName = "da2dd624-4591-4dc6-86ae-ea36189ce8f6", priority = 13, groups = "UC-020")
    public void anAmendmentChangesTheTermsAndTheName() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        amend(project, contract, Map.of("name", "Fencing", "value", 15000, "unitPrice", 300, "quantity", 50, "notes", "Amended")).then().statusCode(200);
        final @NotNull JsonPath amended = one(project, contract);
        assertEquals(amended.getDouble("value"), 15000.0);
        assertEquals(amended.getString("notes"), "Amended");
        assertEquals(amended.getString("name"), "Fencing");
        assertEquals(amended.getString("itemId"), body.get("itemId"));
    }

    @Test(description = "An amendment with the value left empty leaves the contract with none", testName = "657761e0-b894-4fc0-9f6c-9c473f87e621", priority = 14, groups = "UC-020")
    public void anAmendmentWithTheValueLeftEmptyLeavesTheContractWithNone() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        final @NotNull Map<String, Object> empty = with(body, Map.of());
        empty.remove("value");
        amend(project, contract, empty).then().statusCode(200);
        assertTrue(one(project, contract).getBoolean("hasNoValue"));
        assertEquals(one(project, contract).getDouble("value"), 0.0);
    }

    @Test(description = "An amendment answers as adding does", testName = "48541e2f-1ef8-468f-bacb-98bf6379ee2e", priority = 15, groups = "UC-020")
    public void anAmendmentAnswersAsAddingDoes() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        refusedAs(amend(project, contract, with(body, Map.of("value", -1))), 400, "invalidValue");
        refusedAs(amend(project, contract, with(body, Map.of("notes", "n".repeat(1001)))), 400, "invalidNotes");
        refusedAs(amend(project, contract, with(body, Map.of("name", "n".repeat(101)))), 400, "invalidName");
        assertEquals(one(project, contract).getDouble("value"), 10000.0);
    }

    @Test(description = "A contract answers its name and item", testName = "c24a6cf5-286b-47f4-a9c4-601dcd33a9c1", priority = 16, groups = "UC-020")
    public void aContractAnswersItsNameAndItem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull JsonPath contract = one(project, added(project, body));
        assertEquals(contract.getString("name"), body.get("name"));
        assertEquals(contract.getString("itemId"), body.get("itemId"));
    }

    @Test(description = "A contracts item changes while it has no payments", testName = "9b3bb22f-e0c5-4724-b7ed-36eeea161160", priority = 17, groups = "UC-020")
    public void aContractsItemChangesWhileItHasNoPayments() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        final @NotNull String item = Structure.itemId(project, Structure.OTHER_ITEM);
        amend(project, contract, with(body, Map.of("itemId", item))).then().statusCode(200);
        assertEquals(one(project, contract).getString("itemId"), item);
        assertEquals(Structure.tablesOf(project, item).getString("last().id"), contract);
    }

    @Test(description = "A new item answers as adding does", testName = "9c3a94f9-6f37-4942-b4b0-61001b2c31f5", priority = 18, groups = "UC-020")
    public void aNewItemAnswersAsAddingDoes() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        refusedAs(amend(project, contract, with(body, Map.of("itemId", Structure.itemId(project, Structure.SALE)))), 400, "itemNotOffered");
        assertEquals(one(project, contract).getString("itemId"), body.get("itemId"));
    }

    @Test(description = "A contract with payments moves to another item with them", testName = "b7fe778b-d7ea-4f35-b985-4d0d293117e0", priority = 19, groups = "UC-020")
    public void aContractWithPaymentsMovesToAnotherItemWithThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        paid(project, contract, 1000, false);
        final @NotNull String other = Structure.itemId(project, Structure.OTHER_ITEM);
        amend(project, contract, with(body, Map.of("value", 20000, "itemId", other))).then().statusCode(200);
        assertEquals(one(project, contract).getString("itemId"), other);
        assertEquals(one(project, contract).getDouble("paid"), 1000.0, "its payments went with it");
        assertEquals(one(project, contract).getDouble("value"), 20000.0);
    }

    @Test(description = "A contract with a payment still changes its terms", testName = "cdd8f952-f4f3-47d1-8104-ac270a982c44", priority = 20, groups = "UC-020")
    public void aContractWithAPaymentStillChangesItsTerms() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        paid(project, contract, 1000, false);
        amend(project, contract, with(body, Map.of("value", 20000))).then().statusCode(200);
        assertEquals(one(project, contract).getDouble("remaining"), 19000.0);
    }

    @Test(description = "Every change of a contract is in the history", testName = "b97a2413-6aca-4b90-bcbd-1530e7a116b7", priority = 21, groups = "UC-020")
    public void everyChangeOfAContractIsInTheHistory() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        body.put("value", 12000);
        amend(project, contract, body).then().statusCode(200);
        given(Api.asAdmin()).post(contracts(project) + "/" + contract + "/disable").then().statusCode(200);
        final @NotNull List<String> actions = History.of(Api.asAdmin(), project, "?area=suppliers").stream().filter(line -> line.get("thing").equals("contract"))
                .map(line -> line.get("action").toString()).toList();
        assertEquals(actions, List.of("disabled", "changed", "created"));
    }

    @Test(description = "A disabled contract stays on the list and can be enabled", testName = "761320a9-8b3b-41bf-8edd-68f0d8f2dbcf", priority = 22, groups = "UC-020")
    public void aDisabledContractStaysOnTheListAndCanBeEnabled() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = added(project, terms(project));
        given(Api.asAdmin()).post(contracts(project) + "/" + contract + "/disable").then().statusCode(200);
        assertEquals(one(project, contract).getString("isActive"), "false");
        given(Api.asAdmin()).post(contracts(project) + "/" + contract + "/enable").then().statusCode(200);
        assertEquals(one(project, contract).getString("isActive"), "true");
        given(Api.asAdmin()).delete(contracts(project) + "/" + contract).then().statusCode(405);
    }

    @Test(description = "Contracts show in the order they were added", testName = "e86b24e1-38a1-4a1c-ad3d-abeb92e50a43", priority = 23, groups = "UC-020")
    public void contractsShowInTheOrderTheyWereAdded() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = List.of(added(project, terms(project)), added(project, terms(project)), added(project, terms(project)));
        assertEquals(listed(project).getList("id"), ids);
    }

    @Test(description = "Everyone with access reads contracts and only finance changes them", testName = "f79c6fa5-f860-41e6-aa00-b32ac07e1404", priority = 24, groups = "UC-020")
    public void everyoneWithAccessReadsContractsAndOnlyFinanceChangesThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = added(project, terms(project));
        final @NotNull Person reader = People.in(project, "recordEntries");
        given(reader.asked()).get(contracts(project)).then().statusCode(200).body("size()", equalTo(1));
        given(reader.asked()).body(terms(project)).post(contracts(project)).then().statusCode(403);
        given(reader.asked()).body(Map.of("value", 1)).put(contracts(project) + "/" + contract).then().statusCode(403);
        given(People.in(project, "addContracts").asked()).body(terms(project)).post(contracts(project)).then().statusCode(200);
    }

    @Test(description = "One projects contracts are never anothers", testName = "3228616f-241c-41ed-95a6-f02a11fbe2d9", priority = 25, groups = "UC-020")
    public void oneProjectsContractsAreNeverAnothers() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirs = added(other, terms(other));
        assertEquals(listed(project).getList("$"), List.of());
        amend(project, theirs, Map.of("value", 1)).then().statusCode(404);
        given(Api.asAdmin()).post(contracts(project) + "/" + theirs + "/disable").then().statusCode(404);
    }

    @Test(description = "A finished project refuses every change and stays readable", testName = "f46b4498-8370-4b1d-9dfd-154135aaf5ba", priority = 26, groups = "UC-020")
    public void aFinishedProjectRefusesEveryChangeAndStaysReadable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = added(project, terms(project));
        final @NotNull Map<String, Object> another = terms(project);
        Projects.close(project);
        refusedAs(add(project, another), 409, "projectFinished");
        refusedAs(amend(project, contract, Map.of("value", 1)), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).post(contracts(project) + "/" + contract + "/disable"), 409, "projectFinished");
        assertEquals(listed(project).getList("id"), List.of(contract));
    }

    @Test(description = "A contract answers what remains once its waiting payments are approved", testName = "f77e52e6-7e46-47cd-83ea-e8e7875dd207", priority = 27, groups = "UC-020")
    public void aContractAnswersWhatRemainsOnceItsWaitingPaymentsAreApproved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = added(project, terms(project));
        paid(project, contract, 3000, false);
        Entries.submit(project, payment(project, contract, 1500, false));
        final @NotNull JsonPath counted = one(project, contract);
        assertEquals(counted.getDouble("pending"), 1500.0);
        assertEquals(counted.getDouble("remainingAfterApproval"), 5500.0);
    }

    @Test(description = "A contract answers the word of how it stands", testName = "f8550576-f527-4fbb-a52d-e1c30ccc7b37", priority = 28, groups = "UC-020")
    public void aContractAnswersTheWordOfHowItStands() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = added(project, terms(project));
        assertEquals(one(project, contract).getString("standingWordKey"), "contracts.notStarted");
        paid(project, contract, 3000, false);
        assertEquals(one(project, contract).getString("standingWordKey"), "contracts.running");
        paid(project, contract, 9000, false);
        assertEquals(one(project, contract).getString("standingWordKey"), "contracts.overrun");
        given(Api.asAdmin()).post(contracts(project) + "/" + contract + "/disable").then().statusCode(200);
        assertEquals(one(project, contract).getString("standingWordKey"), "contracts.disabled");
        final @NotNull Map<String, Object> open = terms(project);
        open.put("value", 0);
        assertEquals(one(project, added(project, open)).getString("standingWordKey"), "contracts.noValue");
    }

    @Test(description = "A contract holds its documents each once and goes where its item is moved", testName = "52db5aea-e2b3-4e99-8baf-c95d5861d7ff", priority = 29, groups = "UC-020")
    public void aContractHoldsItsDocumentsEachOnceAndGoesWhereItsItemIsMoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> files = new ArrayList<>();
        for (final @NotNull String name : List.of("first.pdf", "second.pdf")) {
            files.add(Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", name, Files.pdf(2048), "application/pdf").then().statusCode(201).extract().path("id"));
        }
        final @NotNull Map<String, Object> body = terms(project);
        body.put("attachmentIds", files.subList(0, 1));
        final @NotNull String contract = added(project, body);
        assertEquals(one(project, contract).getList("documents").size(), 1);
        refusedAs(amend(project, contract, with(body, Map.of("attachmentIds", List.of(UUID.randomUUID().toString())))), 400, "unknownAttachment");
        final @NotNull String other = Structure.itemId(project, Structure.ITEM);
        amend(project, contract, with(body, Map.of("attachmentIds", files, "itemId", other))).then().statusCode(200);
        final @NotNull JsonPath amended = one(project, contract);
        assertEquals(List.of(amended.getList("documents").size(), amended.getString("itemId")), List.of(2, other));
    }

    @Test(description = "A contract's table form keeps it a contract, renamed, with its new value and the columns ticked", testName = "5a3657a8-b6a9-445f-b41f-60db0b562db5", priority = 30, groups = "UC-020")
    public void aContractsTableFormKeepsItAContractRenamedWithItsNewValueAndTheColumnsTicked() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull String supplier = given(Api.asAdmin()).get("/projects/" + project + "/columns").then().statusCode(200).extract().path("find { it.holds == 'supplier' }.id");
        Structure.editTable(Api.asAdmin(), project, item, contract, Map.of("name", "Earthworks", "isContract", true, "value", 12000,
                "columns", List.of(Map.of("columnId", supplier, "isRequired", false)))).then().statusCode(200);
        final @NotNull JsonPath amended = one(project, contract);
        assertEquals(List.of(amended.getString("name"), amended.getDouble("value"), amended.getString("itemId")), List.of("Earthworks", 12000.0, item));
        assertTrue(Structure.tablesOf(project, item).getList("find { it.id == '" + contract + "' }.columns.columnId").contains(supplier));
    }

    @Test(description = "A contract turned back into a table takes its documents with it", testName = "9686b98c-8806-438d-a012-9bb7f38f0916", priority = 31, groups = "UC-020")
    public void aContractTurnedBackIntoATableTakesItsDocumentsWithIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.put("attachmentIds", List.of(Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "terms.pdf", Files.pdf(2048), "application/pdf").then()
                .statusCode(201).extract().<String>path("id")));
        final @NotNull String contract = added(project, body);
        assertEquals(one(project, contract).getList("documents").size(), 1);
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull List<Object> ticked = Structure.tablesOf(project, item).getList("find { it.id == '" + contract + "' }.columns");
        Structure.editTable(Api.asAdmin(), project, item, contract, Map.of("name", body.get("name"), "isContract", false, "columns", ticked)).then().statusCode(200);
        assertFalse(listed(project).getList("id").contains(contract));
        assertEquals(Structure.tablesOf(project, item).getString("find { it.id == '" + contract + "' }.kind"), "table");
    }

    @Test(description = "A contract's table form moves it to another item with its payments", testName = "5b9f395d-36b4-4dca-9569-0049df19e9cd", priority = 32, groups = "UC-020")
    public void aContractsTableFormMovesItToAnotherItemWithItsPayments() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        final @NotNull String contract = added(project, body);
        paid(project, contract, 1000, false);
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull String other = Structure.itemId(project, Structure.OTHER_ITEM);
        final @NotNull List<Object> ticked = Structure.tablesOf(project, item).getList("find { it.id == '" + contract + "' }.columns");
        Structure.editTable(Api.asAdmin(), project, item, contract, Map.of("name", body.get("name"), "isContract", true, "value", body.get("value"), "itemId", other,
                "columns", ticked)).then().statusCode(200);
        assertEquals(one(project, contract).getString("itemId"), other);
        assertEquals(one(project, contract).getDouble("paid"), 1000.0, "its payments went with it");
        assertTrue(Structure.tablesOf(project, other).getList("id").contains(contract));
        assertFalse(Structure.tablesOf(project, item).getList("id").contains(contract));
    }

    @Test(description = "Whoever reads the project reads the figures of the contracts they see without their documents", testName = "affe55f8-d8a4-487a-bad2-45bddd5b2602", priority = 33, groups = "UC-020")
    public void whoeverReadsTheProjectReadsTheFiguresOfTheContractsTheySeeWithoutTheirDocuments() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.put("attachmentIds", List.of(Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "terms.pdf", Files.pdf(2048), "application/pdf").then()
                .statusCode(201).extract().<String>path("id")));
        final @NotNull String seen = added(project, body);
        final @NotNull String unseen = Contracts.add(project, Structure.itemId(project, Structure.EMPTY_ITEM), "Unseen Co");
        paid(project, seen, 3000, false);
        final @NotNull Person recorder = People.bare(project, "recordEntries");
        People.seeTables(project, recorder.id(), false, unseen).then().statusCode(200);
        given(recorder.asked()).get(contracts(project)).then().statusCode(403);
        final @NotNull JsonPath standing = given(recorder.asked()).get(contracts(project) + "/standing").then().statusCode(200).extract().jsonPath();
        assertEquals(standing.getList("id"), List.of(seen));
        assertEquals(List.of(standing.getDouble("[0].paid"), standing.getDouble("[0].remaining")), List.of(3000.0, 7000.0));
        assertEquals(standing.getList("[0].documents"), List.of());
        assertEquals(one(project, seen).getList("documents").size(), 1);
    }

    @Test(description = "Contracts leaves out a contract in a table unticked for the reader, its documents with it", testName = "c4b2f2df-919b-4204-a248-ebec9907a927", priority = 34, groups = "UC-020")
    public void contractsLeavesOutAContractInATableUntickedForTheReaderItsDocumentsWithIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.put("attachmentIds", List.of(Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "terms.pdf", Files.pdf(2048), "application/pdf").then()
                .statusCode(201).extract().<String>path("id")));
        final @NotNull String hidden = added(project, body);
        final @NotNull String seen = Contracts.add(project, Structure.itemId(project, Structure.EMPTY_ITEM), "Seen Co");
        final @NotNull Person reader = People.in(project, "seeContracts");
        People.seeTables(project, reader.id(), false, hidden).then().statusCode(200);
        assertEquals(given(reader.asked()).get(contracts(project)).then().statusCode(200).extract().jsonPath().getList("id"), List.of(seen));
        assertEquals(given(reader.asked()).get(contracts(project) + "/standing").then().statusCode(200).extract().jsonPath().getList("id"), List.of(seen));
    }

    @Test(description = "Contracts lists a contract again once its table is ticked for the reader", testName = "3da013d8-7ea4-46e6-b9fc-adcf51f672d1", priority = 35, groups = "UC-020")
    public void contractsListsAContractAgainOnceItsTableIsTickedForTheReader() {
        final @NotNull String project = Projects.approved();
        final @NotNull String contract = added(project, terms(project));
        final @NotNull Person reader = People.in(project, "seeContracts");
        People.seeTables(project, reader.id(), false, contract).then().statusCode(200);
        People.seeTables(project, reader.id(), true, contract).then().statusCode(200);
        final @NotNull JsonPath listed = given(reader.asked()).get(contracts(project)).then().statusCode(200).extract().jsonPath();
        assertEquals(listed.getList("id"), List.of(contract));
        assertEquals(listed.getList("[0].documents"), List.of());
    }

    @Test(description = "Findings row 701: a contract with no item chosen is refused as no item offered", testName = "00ba7b72-47b1-4580-8aae-86a58c143850", priority = 36, groups = "UC-020")
    public void aContractWithNoItemChosenIsRefusedAsNoItemOffered() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = terms(project);
        body.remove("itemId");
        refusedAs(add(project, body), 400, "itemNotOffered");
    }
}
