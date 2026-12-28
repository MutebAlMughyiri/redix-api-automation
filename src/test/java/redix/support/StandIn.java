// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/** What every stand-in on the JDK's own HttpServer answers the same way - Google, Push, Resend and Telegram: its JSON reply (redix-api #230 C3). */
public final class StandIn {
    private static final @NotNull ObjectMapper JSON = new ObjectMapper();

    private StandIn() {
    }

    /** Answers exchange with status and body as JSON, then closes it. Throws what writing it throws, to the HttpHandler whose handle declares it. */
    public static void reply(final @NotNull HttpExchange exchange, final int status, final @NotNull Object body) throws IOException {
        final byte @NotNull [] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
