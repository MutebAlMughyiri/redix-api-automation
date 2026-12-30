// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertTrue;

/** The Dev server's metrics page (redix-api #151), whose figures the cases read: what the server holds, and how often each named query ran (redix-api #232, step 6). */
public final class Metrics {
    /** Where the Dev server under test keeps its metrics page, REDIX_Dev_Metrics__Address, as CI's dev-server.sh starts it on dev's port of the server (redix-api #151, the owner, 28 Dec 2026). */
    public static final @NotNull String URL = System.getenv().getOrDefault("REDIX_METRICS_URL", "http://127.0.0.1:9472");

    private Metrics() {
    }

    /** The metrics page as it stands now. */
    public static @NotNull String page() {
        return given().get(URL + "/metrics").then().statusCode(200).extract().asString();
    }

    /** The value of the metrics page's line that names figure, failing when the page holds none. */
    public static double figureOf(final @NotNull String page, final @NotNull String figure) {
        final @NotNull Matcher line = Pattern.compile("(?m)^" + Pattern.quote(figure) + " (\\S+)$").matcher(page);
        assertTrue(line.find(), "The metrics page holds " + figure + ":\n" + page);
        return Double.parseDouble(line.group(1));
    }
}
