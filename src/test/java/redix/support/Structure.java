// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;

/** A project's main categories and items as the admin reads them (UC-012), found by their names, which projectfiles/tables.json gives every project. */
public final class Structure {
    /** The main categories of projectfiles/tables.json and رأس المال, which stands alone, in the order of the report: the expenses, then the revenue. */
    public static final @NotNull List<String> LINES = List.of("تكلفة الأراضي", "الرسوم والفواتير", "العظم", "التشطيب", "الإشراف", "رأس المال",
            "استرجاع ضرائب", "إيرادات أخرى", "فلوس البيع المودعة بالحساب");

    /** An item of purchases, of contractor payments, of both, the one رأس المال, and of sales, in projectfiles/tables.json. */
    public static final @NotNull String PURCHASES = "الحديد", CONTRACTOR_PAYMENTS = "دفعات العظم", BOTH = "الحفر", CAPITAL = "رأس المال", SALE = "البيع";

    /** The column sets of projectfiles/tables.json, and the one a new project has for its capital (redix-api #193 R11, R12). */
    public static final @NotNull String PURCHASES_SET = "أعمدة المشتريات", PAYMENTS_SET = "أعمدة العقود", REVENUE_SET = "أعمدة الإيرادات",
            CAPITAL_SET = "أعمدة رأس المال";

    /** The list of projectfiles/tables.json, with its column of purchases, and the list a new project has for its capital (redix-api #193 R9). */
    public static final @NotNull String ENTRY_TYPE = "نوع القيد", MOVEMENT_TYPE = "نوع الحركة";

    private Structure() {
    }

    /** Imports projectfiles/tables.json into the project, as asked (UC-071): every set, list, category and item the tests record in. */
    static void importTables(final @NotNull String projectId, final @NotNull RequestSpecification asked) {
        Files.upload(asked, "/projects/" + projectId + "/project-file", "tables.json", Files.kept("tables").getBytes(StandardCharsets.UTF_8), "application/json").then()
                .statusCode(200);
    }

    /** The id of the column set named name. */
    public static @NotNull String setId(final @NotNull String projectId, final @NotNull String name) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/column-sets").then().statusCode(200).extract().path("find { it.name == '" + name + "' }.id");
    }

    /** The address of the columns of the set named name. */
    public static @NotNull String columnsOf(final @NotNull String projectId, final @NotNull String name) {
        return "/projects/" + projectId + "/column-sets/" + setId(projectId, name) + "/columns";
    }

    /** The columns of the set named name, in order. */
    public static @NotNull JsonPath columns(final @NotNull String projectId, final @NotNull String name) {
        return given(Api.asAdmin()).get(columnsOf(projectId, name)).then().statusCode(200).extract().jsonPath();
    }

    /** The key an entry keeps the value of the column named column under, of the set named name. */
    public static @NotNull String key(final @NotNull String projectId, final @NotNull String name, final @NotNull String column) {
        return columns(projectId, name).getString("find { it.name == '" + column + "' }.key");
    }

    /** Adds a column holding holds to the set named name, and answers its key. */
    public static @NotNull String addColumn(final @NotNull String projectId, final @NotNull String name, final @NotNull String column, final @NotNull String holds, final boolean required) {
        given(Api.asAdmin()).body(Map.of("name", column, "holds", holds, "isRequired", required, "showInReports", false)).post(columnsOf(projectId, name)).then().statusCode(200);
        return key(projectId, name, column);
    }

    /** What an entry keeps for choosing choice in the column named column of the set named name: its key and the choice's id. */
    public static @NotNull Map<String, Object> chosen(final @NotNull String projectId, final @NotNull String name, final @NotNull String column, final @NotNull String choice) {
        final @NotNull String found = "find { it.name == '" + column + "' }";
        final @NotNull JsonPath columns = columns(projectId, name);
        return Map.of(columns.getString(found + ".key"), columns.getString(found + ".choices.find { it.name == '" + choice + "' }.id"));
    }

    /** Asks for the item name of type in categoryId, "" to stand alone, with the column sets of projectfiles/tables.json its type needs, as asked. */
    public static @NotNull Response addItem(final @NotNull RequestSpecification asked, final @NotNull String projectId, final @NotNull String categoryId, final @NotNull String name, final @NotNull String type) {
        final boolean isRevenue = List.of("sale", "vatRefund", "otherRevenue", "capital").contains(type);
        final @NotNull Map<String, Object> body = new HashMap<>(Map.of("name", name, "type", type, "setId", setId(projectId, isRevenue ? REVENUE_SET : PURCHASES_SET),
                "contractsSetId", setId(projectId, PAYMENTS_SET)));
        if (!categoryId.isEmpty()) {
            body.put("categoryId", categoryId);
        }
        return given(asked).body(body).post("/projects/" + projectId + "/items");
    }

    /** Every category and item of the project, disabled ones included. */
    public static @NotNull JsonPath of(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/categories").then().statusCode(200).extract().jsonPath();
    }

    /** The id of the first category named name. */
    public static @NotNull String categoryId(final @NotNull String projectId, final @NotNull String name) {
        return of(projectId).getString("find { it.name == '" + name + "' }.id");
    }

    /** The first item named name, as the categories hold it. */
    public static @NotNull Map<String, Object> item(final @NotNull String projectId, final @NotNull String name) {
        return of(projectId).getMap("collectMany { it.items }.find { it.name == '" + name + "' }");
    }

    /** The id of the first item named name. */
    public static @NotNull String itemId(final @NotNull String projectId, final @NotNull String name) {
        return (String) item(projectId, name).get("id");
    }

    /** The item's tables in its sheet's order: its general one, each subgroup, each contract. */
    public static @NotNull JsonPath tablesOf(final @NotNull String projectId, final @NotNull String itemId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/items/" + itemId + "/tables").then().statusCode(200).extract().jsonPath();
    }

    /** Adds a subgroup to the item and answers its id. */
    public static @NotNull String addSubgroup(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String name) {
        given(Api.asAdmin()).body(Map.of("name", name)).post("/projects/" + projectId + "/items/" + itemId + "/subgroups").then().statusCode(200);
        return of(projectId).getString("collectMany { it.items }.find { it.id == '" + itemId + "' }.subgroups.find { it.name == '" + name + "' }.id");
    }
}
