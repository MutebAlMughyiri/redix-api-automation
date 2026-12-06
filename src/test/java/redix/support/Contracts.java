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

    /** A contract of 10,000 named name the admin made on the item, answering its id. */
    public static @NotNull String add(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String name) {
        return add(projectId, itemId, name, 10000);
    }

    /** A contract named name of value, none set for 0, the admin made on the item as Add table makes one, its table ticking a contract's columns; its id
     *  (redix-api #193 R24, #196 R3, #197). */
    public static @NotNull String add(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String name, final int value) {
        final @NotNull Map<String, Object> table = Map.of("name", name, "columns", Structure.ticks(projectId, Structure.CONTRACT_COLUMNS), "isContract", true, "value",
                value);
        return given(Api.asAdmin()).body(table).post("/projects/" + projectId + "/items/" + itemId + "/tables").then().statusCode(201).extract().path("id");
    }
}
