// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import java.util.Map;

import static io.restassured.RestAssured.given;

/** Contracts a test needs (UC-020). */
public final class Contracts {
    private Contracts() {
    }

    /** A contract of 10,000 the admin made on the item with a new supplier named contractor, answering its id. */
    public static @NotNull String add(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String contractor) {
        return add(projectId, itemId, contractor, 10000);
    }

    /** A contract of value, or an open one for a value of 0, the admin made on the item with a new supplier named contractor as Add table makes one, its
     *  table ticking a contract's columns; its id (redix-api #193 R24, #196 R3). */
    public static @NotNull String add(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String contractor, final int value) {
        final @NotNull Map<String, Object> table = Map.of("name", "", "columns", Structure.ticks(projectId, Structure.CONTRACT_COLUMNS), "isContract", true, "supplierId",
                Suppliers.add(projectId, contractor), "value", value, "isOpenValue", value == 0);
        return given(Api.asAdmin()).body(table).post("/projects/" + projectId + "/items/" + itemId + "/tables").then().statusCode(201).extract().path("id");
    }
}
