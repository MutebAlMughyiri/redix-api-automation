// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;

/** A project's main categories and items as the admin reads them (UC-012), found by their names, which projectfiles/tables.json gives every project. */
public final class Structure {
    /** Two expense items of projectfiles/tables.json with one table each, one with none, its revenue item of sales, and the three items built into every project. */
    public static final @NotNull String ITEM = "الحديد", OTHER_ITEM = "الحفر", EMPTY_ITEM = "دفعات العظم", SALE = "البيع", CAPITAL = "رأس المال", TAX_REFUND = "استرجاع الضرائب",
            DISTRIBUTIONS = "توزيعات الأرباح", SALES = "المبيعات";

    /** The items built into every project, each standing alone, in the order a new project lists them: «المبيعات» on the revenue side, then the partners' equity's two
     * (redix-api #226 D0, D11, #229 D1). */
    public static final @NotNull List<String> BUILT_INS = List.of(SALES, CAPITAL, DISTRIBUTIONS);

    /** The two built-in items of the partners' equity side, the only lines it holds (redix-api #226 D0). */
    public static final @NotNull List<String> PARTNERS_BUILT_INS = List.of(CAPITAL, DISTRIBUTIONS);

    /** The main categories of projectfiles/tables.json, in the order of the report: the expenses, then the revenue, «المبيعات» first, then the partners' equity's two
     * built-in items. */
    public static final @NotNull List<String> LINES = List.of("تكلفة الأراضي", "الرسوم والفواتير", "العظم", "التشطيب", "الإشراف",
            SALES, "استرجاع ضرائب", "إيرادات أخرى", "فلوس البيع المودعة بالحساب", CAPITAL, DISTRIBUTIONS);

    /** The columns of projectfiles/tables.json a table of each kind ticks, beside the four fixed ones every table has (redix-api #196 R3, R7, #211 D7). */
    public static final @NotNull List<String> PURCHASE_COLUMNS = List.of("نوع الحركة", "المورد", "سعر الحبة", "العدد", "نوع القيد", "طريقة الدفع", "المرفق"),
            CONTRACT_COLUMNS = List.of("نوع الحركة", "الاتفاق", "طريقة الدفع", "المرفق"), REVENUE_COLUMNS = List.of("نوع الحركة", "المرفق");

    /** The four fixed columns an approved project starts with, in their order, which every table ticks (redix-api #196 R7, D7, #211 D7). */
    public static final @NotNull List<String> FIXED_COLUMNS = List.of("التاريخ", "الوصف", "الحساب", "المبلغ");

    /** The list column of projectfiles/tables.json, which purchases tick, and the movement type, which a project starts with and its tables tick (redix-api #211 D7). */
    public static final @NotNull String ENTRY_TYPE = "نوع القيد", MOVEMENT_TYPE = "نوع الحركة";

    private Structure() {
    }

    /** Imports projectfiles/tables.json into the project, as asked (UC-071): every column, category and item the tests record in. */
    static void importTables(final @NotNull String projectId, final @NotNull RequestSpecification asked) {
        Files.upload(asked, "/projects/" + projectId + "/project-file", "tables.json", Files.kept("tables").getBytes(StandardCharsets.UTF_8), "application/json").then()
                .statusCode(200);
    }

    /** The project's columns, in their one order (redix-api #196 R2). */
    public static @NotNull JsonPath columns(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/columns").then().statusCode(200).extract().jsonPath();
    }

    /** The id of the project's column named name. */
    public static @NotNull String columnId(final @NotNull String projectId, final @NotNull String name) {
        return columns(projectId).getString("find { it.name == '" + name + "' }.id");
    }

    /** The key an entry keeps the value of the project's column named name under. */
    public static @NotNull String key(final @NotNull String projectId, final @NotNull String name) {
        return columns(projectId).getString("find { it.name == '" + name + "' }.key");
    }

    /** What a table ticks for the project's columns named names, none of them required (redix-api #196 R3). */
    public static @NotNull List<Map<String, Object>> ticks(final @NotNull String projectId, final @NotNull List<String> names) {
        final @NotNull JsonPath columns = columns(projectId);
        return names.stream().map(name -> Map.<String, Object>of("columnId", columns.getString("find { it.name == '" + name + "' }.id"), "isRequired", false)).toList();
    }

    /** The ids of the columns a table ticking the columns named names holds, in the project's order: the four fixed ones and those named (redix-api #196 R3, R7). */
    public static @NotNull List<String> tickedIds(final @NotNull String projectId, final @NotNull List<String> names) {
        return columns(projectId).<Map<String, Object>>getList("$").stream().filter(column -> FIXED_COLUMNS.contains(column.get("name")) || names.contains(column.get("name")))
                .map(column -> (String) column.get("id")).toList();
    }

    /** Adds the column name holding holds to the project, ticks it in the table of Structure.ITEM, required or not, and answers its key (redix-api #196 R2, R8). */
    public static @NotNull String addColumn(final @NotNull String projectId, final @NotNull String name, final @NotNull String holds, final boolean required) {
        final @NotNull String itemId = itemId(projectId, ITEM);
        return addColumn(projectId, itemId, firstTableId(projectId, itemId), name, holds, required);
    }

    /** Adds the column name holding holds to the project, ticks it in the item's table tableId, required or not, and answers its key. */
    public static @NotNull String addColumn(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull String name, final @NotNull String holds, final boolean required) {
        tick(projectId, itemId, tableId, newColumn(projectId, name, holds), required);
        return key(projectId, name);
    }

    /** Adds the column name holding holds to the project, last, out of the reports and ticked by no table, and answers its id (redix-api #196 R2). */
    public static @NotNull String newColumn(final @NotNull String projectId, final @NotNull String name, final @NotNull String holds) {
        return given(Api.asAdmin()).body(Map.of("name", name, "holds", holds, "showInReports", false)).post("/projects/" + projectId + "/columns").then().statusCode(201).extract()
                .path("id");
    }

    /** Ticks the column columnId in the item's table tableId, required or not, keeping its name and what else it ticks (redix-api #196 R3, R8). */
    public static void tick(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull String columnId, final boolean required) {
        final @NotNull List<Map<String, Object>> ticked = new ArrayList<>(tablesOf(projectId, itemId).<Map<String, Object>>getList("find { it.id == '" + tableId + "' }.columns"));
        ticked.removeIf(tick -> columnId.equals(tick.get("columnId")));
        ticked.add(Map.of("columnId", columnId, "isRequired", required));
        editTable(Api.asAdmin(), projectId, itemId, tableId, Map.of("name", tableName(projectId, itemId, tableId), "columns", ticked)).then().statusCode(200);
    }

    /** What an entry keeps for choosing choice in the project's list column named column: its key and the choice's id. */
    public static @NotNull Map<String, Object> chosen(final @NotNull String projectId, final @NotNull String column, final @NotNull String choice) {
        final @NotNull String found = "find { it.name == '" + column + "' }";
        final @NotNull JsonPath columns = columns(projectId);
        return Map.of(columns.getString(found + ".key"), columns.getString(found + ".choices.find { it.name == '" + choice + "' }.id"));
    }

    /** Asks for the item name on the side, expenses or revenue, in categoryId, "" to stand alone, with one table that takes its name, as asked. */
    public static @NotNull Response addItem(final @NotNull RequestSpecification asked, final @NotNull String projectId, final @NotNull String categoryId, final @NotNull String name, final @NotNull String side) {
        return addItem(asked, projectId, categoryId, name, side, List.of(Map.of("name", "", "columns", ticks(projectId, side.equals("revenue") ? REVENUE_COLUMNS : PURCHASE_COLUMNS))));
    }

    /** Asks for the item name on the side in categoryId, "" to stand alone, with tables, as asked (redix-api #193 R21). */
    public static @NotNull Response addItem(final @NotNull RequestSpecification asked, final @NotNull String projectId, final @NotNull String categoryId, final @NotNull String name, final @NotNull String side, final @NotNull List<Map<String, Object>> tables) {
        final @NotNull Map<String, Object> body = new HashMap<>(Map.of("name", name, "side", side, "tables", tables));
        if (!categoryId.isEmpty()) {
            body.put("categoryId", categoryId);
        }
        return given(asked).body(body).post("/projects/" + projectId + "/items");
    }

    /** Adds a table for each partner to the project's built-in رأس المال, and answers its id (redix-api #193 R33, #226 D11). */
    public static @NotNull String addCapital(final @NotNull String projectId, final @NotNull String... partners) {
        final @NotNull String id = itemId(projectId, CAPITAL);
        final @NotNull List<Map<String, Object>> ticked = ticks(projectId, REVENUE_COLUMNS);
        for (final @NotNull String partner : partners) {
            given(Api.asAdmin()).body(Map.of("name", partner, "columns", ticked)).post("/projects/" + projectId + "/items/" + id + "/tables").then().statusCode(201);
        }
        return id;
    }

    /** What adding the partner's table name to توزيعات الأرباح for their table in رأس المال capitalTableId answers, ticking a revenue's columns (redix-api #226 D2). */
    public static @NotNull Response askForDistribution(final @NotNull RequestSpecification asked, final @NotNull String projectId, final @NotNull String name, final @NotNull String capitalTableId) {
        final @NotNull Map<String, Object> body = new HashMap<>(Map.of("name", name, "columns", ticks(projectId, REVENUE_COLUMNS)));
        if (!capitalTableId.isEmpty()) {
            body.put("capitalTableId", capitalTableId);
        }
        return given(asked).body(body).post("/projects/" + projectId + "/items/" + itemId(projectId, DISTRIBUTIONS) + "/tables");
    }

    /** Adds the partner's table name to توزيعات الأرباح for their table in رأس المال capitalTableId, and answers its id. */
    public static @NotNull String addDistribution(final @NotNull String projectId, final @NotNull String name, final @NotNull String capitalTableId) {
        return askForDistribution(Api.asAdmin(), projectId, name, capitalTableId).then().statusCode(201).extract().path("id");
    }

    /** The id of the table named name of the item named item. */
    public static @NotNull String tableId(final @NotNull String projectId, final @NotNull String item, final @NotNull String name) {
        return tablesOf(projectId, itemId(projectId, item)).getString("find { it.name == '" + name + "' }.id");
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

    /** The id of the item's first table. */
    public static @NotNull String firstTableId(final @NotNull String projectId, final @NotNull String itemId) {
        return tablesOf(projectId, itemId).getString("[0].id");
    }

    /** The item's tables in its sheet's order: named ones and contracts. */
    public static @NotNull JsonPath tablesOf(final @NotNull String projectId, final @NotNull String itemId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/items/" + itemId + "/tables").then().statusCode(200).extract().jsonPath();
    }

    /** Asks for the table name of the item, ticking a purchase's columns, as asked (redix-api #193 R22, #196 R3). */
    public static @NotNull Response askForTable(final @NotNull RequestSpecification asked, final @NotNull String projectId, final @NotNull String itemId, final @NotNull String name) {
        return given(asked).body(Map.of("name", name, "columns", ticks(projectId, PURCHASE_COLUMNS))).post("/projects/" + projectId + "/items/" + itemId + "/tables");
    }

    /** What making the item's table tableId as table asks, its name and the columns it ticks, answers as (redix-api #196 G1). */
    public static @NotNull Response editTable(final @NotNull RequestSpecification asked, final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull Map<String, Object> table) {
        return given(asked).body(table).put("/projects/" + projectId + "/items/" + itemId + "/tables/" + tableId);
    }

    /** What renaming the item's table to name, keeping the columns it ticks, answers as. */
    public static @NotNull Response renameTable(final @NotNull RequestSpecification asked, final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId, final @NotNull String name) {
        final @NotNull List<Object> ticked = tablesOf(projectId, itemId).getList("find { it.id == '" + tableId + "' }.columns");
        return editTable(asked, projectId, itemId, tableId, Map.of("name", name, "columns", ticked));
    }

    /** The name the item's table tableId shows. */
    public static @NotNull String tableName(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String tableId) {
        return tablesOf(projectId, itemId).getString("find { it.id == '" + tableId + "' }.name");
    }

    /** Adds a table to the item and answers its id. */
    public static @NotNull String addTable(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String name) {
        return askForTable(Api.asAdmin(), projectId, itemId, name).then().statusCode(201).extract().path("id");
    }
}
