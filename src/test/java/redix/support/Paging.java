// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.path.json.JsonPath;
import org.jetbrains.annotations.NotNull;

import static io.restassured.RestAssured.given;

/** How many rows a page of the entries or of a history holds when none is asked, size, and the most one read of the entries may ask, most: the config
 *  values pageSize and pageMost, as GET /config answers them (redix-api #212 R5, R6). */
public record Paging(int size, int most) {
    /** The paging the API's instance is configured with now. */
    public static @NotNull Paging configured() {
        final @NotNull JsonPath values = given(Api.anonymous()).get("/config").then().statusCode(200).extract().jsonPath();
        return new Paging(Integer.parseInt(values.getString("pageSize")), Integer.parseInt(values.getString("pageMost")));
    }
}
