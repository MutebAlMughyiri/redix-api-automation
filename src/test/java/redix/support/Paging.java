// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import static io.restassured.RestAssured.given;

/** How many rows a page of the admin's lists holds when none is asked, size: their number of rows (redix-api #235 R9); and the most one read may ask, most:
 *  the config value pageMost, as GET /config answers it (redix-api #212 R6). */
public record Paging(int size, int most) {
    /** The admin's paging now. */
    public static @NotNull Paging configured() {
        return new Paging(Admin.numberOfRows(), Integer.parseInt(given(Api.anonymous()).get("/config").then().statusCode(200).extract().jsonPath().getString("pageMost")));
    }
}
