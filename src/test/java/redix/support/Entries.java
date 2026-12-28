// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasItem;

/** Entries a test needs in a project: a purchase of 200 into its first table, paid by its first method from a bank account (UC-022). */
public final class Entries {
    private Entries() {
    }

    /** A purchase the admin recorded and kept as a draft. */
    public static @NotNull String draft(final @NotNull String projectId) {
        return record(projectId, Api.asAdmin(), false);
    }

    /** A purchase recordedBy recorded and kept as a draft: someone holding RecordEntries, and ChargeAnyAccount to pay from the project's bank. */
    public static @NotNull String draft(final @NotNull String projectId, final @NotNull RequestSpecification recordedBy) {
        return record(projectId, recordedBy, false);
    }

    /** A purchase the admin recorded into one table of an item and kept as a draft. */
    public static @NotNull String draftIn(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId) {
        return draftIn(projectId, itemId, tableId, Map.of()).then().statusCode(201).extract().path("id");
    }

    /** What recording a purchase into one table of an item answers, holding the values columns names. */
    public static @NotNull Response draftIn(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull Map<String, Object> columns) {
        return send(projectId, Api.asAdmin(), false, itemId, tableId, columns);
    }

    /**
     * A movement recordedBy kept as a draft in a partner's table of the project's رأس المال (redix-api #193 R33): amount put in from the project's bank, or
     * taken out when takeOut. recordedBy records revenue and charges any account.
     */
    public static @NotNull String capital(final @NotNull String projectId, final @NotNull String tableId, final @NotNull RequestSpecification recordedBy, final boolean takeOut, final int amount) {
        return partners(projectId, Structure.CAPITAL, tableId, recordedBy, takeOut, amount);
    }

    /** A movement recordedBy kept as a draft in a partner's table of the built-in item named item, as capital keeps one (redix-api #226). */
    public static @NotNull String partners(final @NotNull String projectId, final @NotNull String item, final @NotNull String tableId, final @NotNull RequestSpecification recordedBy, final boolean takeOut, final int amount) {
        return given(recordedBy).body(Map.of("id", UUID.randomUUID().toString(), "tableId", tableId, "itemId", Structure.itemId(projectId, item), "accountId", Accounts.bank(projectId),
                "date", Projects.today().toString(), "description", "Capital", "amount", amount, "movement", takeOut ? "minus" : "plus")).post("/projects/" + projectId + "/entries")
                .then().statusCode(201).extract().path("id");
    }

    /** What the partner whose table in توزيعات الأرباح is tableId took out, amount, the admin recorded, sent and approved (redix-api #226 D4). */
    public static @NotNull String distributed(final @NotNull String projectId, final @NotNull String tableId, final int amount) {
        final @NotNull String entryId = partners(projectId, Structure.DISTRIBUTIONS, tableId, Api.asAdmin(), true, amount);
        submit(projectId, entryId);
        approve(projectId, entryId);
        return entryId;
    }

    /**
     * A contractor payment of amount the admin recorded on a contract (UC-027), paid by the project's first method from its bank, kept as a draft:
     * inside the contract, or outside it when outside.
     */
    public static @NotNull String payment(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String contractId, final int amount, final boolean outside) {
        final @NotNull Map<String, Object> body = paymentOf(projectId, itemId, contractId, amount);
        body.put("isOutsideContract", outside);
        return record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
    }

    /** A contractor payment's body of amount on a contract, as a purchase's is with no payment method, a column the contract's table may not tick (redix-api #196
     *  G10); a draft inside the contract. */
    public static @NotNull Map<String, Object> paymentOf(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String contractId, final int amount) {
        final @NotNull Map<String, Object> body = purchaseInto(projectId, itemId, contractId, Map.of());
        body.putAll(Map.of("amount", amount, "description", "Payment"));
        body.remove("paymentMethodId");
        return body;
    }

    /** Loads count approved purchases of 100, dated today, into the table of Structure.ITEM through a project file (UC-052), as a project's history arrives. */
    public static void many(final @NotNull String projectId, final int count) {
        final @NotNull String row = "{\"الوصف\": \"\", \"التاريخ\": \"" + Projects.today() + "\", \"نوع الحركة\": \"إضافة مبلغ\", \"نوع القيد\": \"شراء\", \"الحساب\": \""
                + Accounts.BANK + "\", \"طريقة الدفع\": \"" + Projects.PAYMENT_METHODS.get(0) + "\", \"المبلغ\": 100}";
        final @NotNull String file = "{\"format\": \"redix.project\", \"version\": 6, \"accounts\": [{\"name\": \"" + Accounts.BANK + "\", \"type\": \"bank\"}], \"categories\": [{\"name\": \"العظم\", "
                + "\"isRevenue\": false, \"items\": [{\"name\": \"" + Structure.ITEM + "\", \"side\": \"expenses\", \"tables\": [{\"name\": \"" + Structure.ITEM + "\", "
                + "\"columns\": [{\"name\": \"نوع الحركة\"}, {\"name\": \"نوع القيد\"}, {\"name\": \"طريقة الدفع\"}], \"rows\": [" + String.join(", ", Collections.nCopies(count, row)) + "]}]}]}]}";
        Files.upload(Api.asAdmin(), "/projects/" + projectId + "/project-file", "project.json", file.getBytes(StandardCharsets.UTF_8), "application/json").then().statusCode(200);
    }

    /** A sale of amount into the project's first account, approved; its id. */
    public static @NotNull String sold(final @NotNull String projectId, final int amount) {
        final @NotNull String id = revenue(projectId, Structure.SALE, amount);
        approve(projectId, id);
        return id;
    }

    /** Revenue of amount on the revenue item named item the admin recorded and sent for approval; its id. */
    public static @NotNull String revenue(final @NotNull String projectId, final @NotNull String item, final int amount) {
        final @NotNull Map<String, Object> body = purchaseOf(projectId, Structure.itemId(projectId, item));
        body.remove("paymentMethodId");
        body.putAll(Map.of("amount", amount, "submit", true));
        return record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
    }

    /** The entry entryId of the project as as reads it. */
    public static @NotNull JsonPath read(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId) {
        return given(as).get("/projects/" + projectId + "/entries/" + entryId).then().statusCode(200).extract().jsonPath();
    }

    /** The entry entryId of the project as the admin reads it. */
    public static @NotNull JsonPath read(final @NotNull String projectId, final @NotNull String entryId) {
        return read(Api.asAdmin(), projectId, entryId);
    }

    /** The last change of the entry entryId as as reads it, which a change of it sends back (the owner, 28 Dec 2026). */
    public static long lastChange(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String entryId) {
        return read(as, projectId, entryId).getLong("lastChange");
    }

    /** The last change of the entry entryId as the admin reads it. */
    public static long lastChange(final @NotNull String projectId, final @NotNull String entryId) {
        return lastChange(Api.asAdmin(), projectId, entryId);
    }

    /** Sends the admin's draft for approval. */
    public static void submit(final @NotNull String projectId, final @NotNull String entryId) {
        given(Api.asAdmin()).post("/projects/" + projectId + "/entries/" + entryId + "/submit").then().statusCode(200);
    }

    /** Approves an entry waiting for approval, as the admin. */
    public static void approve(final @NotNull String projectId, final @NotNull String entryId) {
        given(Api.asAdmin()).body(Map.of("entryIds", new String[] {entryId})).post("/projects/" + projectId + "/entries/approve").then().statusCode(200)
                .body("approved", hasItem(entryId));
    }

    /** A purchase the admin recorded and sent for approval (UC-028). */
    public static @NotNull String waiting(final @NotNull String projectId) {
        return record(projectId, Api.asAdmin(), true);
    }

    /** A purchase on Structure.ITEM the admin recorded with what changes sets: its amount, its account, its table, whether it is sent; a draft unless sent; its id. */
    public static @NotNull String purchase(final @NotNull String projectId, final @NotNull Map<String, Object> changes) {
        final @NotNull Map<String, Object> body = purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        body.putAll(changes);
        return record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
    }

    /** A purchase on Structure.ITEM the admin recorded and sent for approval, with what changes sets: its amount, its supplier, its movement; its id. */
    public static @NotNull String waiting(final @NotNull String projectId, final @NotNull Map<String, Object> changes) {
        final @NotNull Map<String, Object> sent = new HashMap<>(changes);
        sent.put("submit", true);
        return purchase(projectId, sent);
    }

    /** A purchase on Structure.ITEM the admin recorded, sent and approved, with what changes sets; its id. */
    public static @NotNull String approved(final @NotNull String projectId, final @NotNull Map<String, Object> changes) {
        final @NotNull String entryId = waiting(projectId, changes);
        approve(projectId, entryId);
        return entryId;
    }

    /** A movement of amount the admin made in a partner's table of رأس المال, put in or taken out when takeOut, sent and approved; its id. */
    public static @NotNull String moved(final @NotNull String projectId, final @NotNull String tableId, final boolean takeOut, final int amount) {
        final @NotNull String entryId = capital(projectId, tableId, Api.asAdmin(), takeOut, amount);
        submit(projectId, entryId);
        approve(projectId, entryId);
        return entryId;
    }

    /**
     * What waits for approval on all three sides beside 1000 approved into رأس المال's table of شريك: an expense of 5, revenue of 70 into استرجاع
     * الضرائب, and partners' equity of 200 - 300 put into رأس المال and 100 taken out of it (findings row 147, redix-api #226 A10).
     */
    public static void waitingOnBothSides(final @NotNull String projectId) {
        Structure.addCapital(projectId, "شريك");
        final @NotNull String partner = Structure.tableId(projectId, Structure.CAPITAL, "شريك");
        moved(projectId, partner, false, 1000);
        waiting(projectId, Map.of("amount", 5));
        submit(projectId, capital(projectId, partner, Api.asAdmin(), false, 300));
        submit(projectId, capital(projectId, partner, Api.asAdmin(), true, 100));
        revenue(projectId, Structure.TAX_REFUND, 70);
    }

    /** A purchase the admin recorded, sent and approved (UC-032). */
    public static @NotNull String approved(final @NotNull String projectId) {
        final @NotNull String entryId = waiting(projectId);
        approve(projectId, entryId);
        return entryId;
    }

    /** A purchase the admin recorded, sent and rejected (UC-032). */
    public static @NotNull String rejected(final @NotNull String projectId) {
        final @NotNull String entryId = waiting(projectId);
        given(Api.asAdmin()).body(Map.of("reason", "Wrong supplier")).post("/projects/" + projectId + "/entries/" + entryId + "/reject").then().statusCode(200);
        return entryId;
    }

    private static @NotNull String record(final @NotNull String projectId, final @NotNull RequestSpecification recordedBy, final boolean submit) {
        final @NotNull JsonPath tables = given(Api.asAdmin()).get("/projects/" + projectId + "/entry-tables").then().statusCode(200).extract().jsonPath();
        return send(projectId, recordedBy, submit, tables.getString("[0].items[0].id"), tables.getString("[0].items[0].tables[0].id"), Map.of()).then().statusCode(201).extract().path("id");
    }

    /**
     * A purchase of 200 added, as recordedBy would send it into the first named table of itemId: paid by the project's first method from its first
     * account, a bank made for it when it has none; a draft, with no supplier and no file. A test changes what it is about.
     */
    public static @NotNull Map<String, Object> purchaseOf(final @NotNull String projectId, final @NotNull String itemId) {
        final @NotNull String tableId = given(Api.asAdmin()).get("/projects/" + projectId + "/items/" + itemId + "/tables").then().statusCode(200).extract()
                .path("find { it.kind == 'table' }.id");
        return purchaseInto(projectId, itemId, tableId, Map.of());
    }

    /** Sends an entry's body as as. */
    public static @NotNull Response record(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return given(as).body(body).post("/projects/" + projectId + "/entries");
    }

    /** A purchase's body, a draft of 200 into the table tableId of the item itemId, paid from the bank, holding the values columns names. */
    public static @NotNull Map<String, Object> purchaseInto(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull Map<String, Object> columns) {
        final @NotNull String project = "/projects/" + projectId;
        final @NotNull String accountId = Accounts.bank(projectId);
        if (given(Api.asAdmin()).get(project + "/payment-methods").then().statusCode(200).extract().jsonPath().getList("$").isEmpty()) {
            given(Api.asAdmin()).body(Map.of("name", "Transfer")).post(project + "/payment-methods").then().statusCode(200);
        }
        final @NotNull String paymentMethodId = given(Api.asAdmin()).get(project + "/payment-methods").then().statusCode(200).extract().path("[0].id");
        final @NotNull Map<String, Object> body = new HashMap<>(Map.of("id", UUID.randomUUID().toString(), "tableId", tableId, "itemId", itemId, "paymentMethodId", paymentMethodId, "accountId", accountId,
                "date", Projects.today().toString(), "description", "Cement", "amount", 200, "columnValues", columns, "submit", false));
        body.put("movement", "plus");
        return body;
    }

    private static @NotNull Response send(final @NotNull String projectId, final @NotNull RequestSpecification recordedBy, final boolean submit, final @NotNull String itemId, final @NotNull String tableId, final @NotNull Map<String, Object> columns) {
        final @NotNull Map<String, Object> body = purchaseInto(projectId, itemId, tableId, columns);
        body.put("submit", submit);
        return record(recordedBy, projectId, body);
    }
}
