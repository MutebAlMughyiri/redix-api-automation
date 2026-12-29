// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.Map;
import java.util.function.Supplier;

import static io.restassured.RestAssured.given;

/**
 * The server's clock, which a case of the clock group runs ahead, on a server started to let it move (redix-api #232 R6): a rule that waits, a
 * token's 15 minutes or a session's 12 hours, is proved without waiting. The group runs alone, so no other case meets a moved clock.
 */
public final class ServerClock {
    private ServerClock() {
    }

    /**
     * What check answers with the server's clock ahead of the computer's time by ahead, the clock taken back once check ends, however it ends. Arrange
     * people and projects before: the admin's session ends for as long as the clock is ahead.
     */
    public static <T> T whileAhead(final @NotNull Duration ahead, final @NotNull Supplier<T> check) {
        runAhead(ahead);
        try {
            return check.get();
        } finally {
            runAhead(Duration.ZERO);
        }
    }

    private static void runAhead(final @NotNull Duration ahead) {
        given(Api.anonymous()).body(Map.of("aheadSeconds", ahead.toSeconds())).put("/test/clock").then().statusCode(204);
    }
}
