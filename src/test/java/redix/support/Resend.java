// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Resend's API as the PC's dev reaches it with -Channels resend: a stand-in on the JDK's own HttpServer at Email__ResendUrl (redix-api #141). It keeps each
 * mail REDIX hands it, by address, and answers as Resend does: 401 for any key but the run's own, 422 for an address a case made it refuse, and the mail's
 * id otherwise. No mail reaches Resend or anyone's inbox.
 */
public final class Resend {
    private static final @NotNull ObjectMapper JSON = new ObjectMapper();
    private static final @NotNull Map<String, BlockingQueue<Mail>> SENT = new ConcurrentHashMap<>();
    private static final @NotNull Set<String> REFUSED = ConcurrentHashMap.newKeySet();

    static {
        try {
            final @NotNull HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Channels.portOf("Email__ResendUrl")), 0);
            server.createContext("/emails", Resend::answer);
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
        } catch (final IOException starting) {
            throw new UncheckedIOException(starting);
        }
    }

    private Resend() {
    }

    /** A mail REDIX handed Resend: who it comes from, its template, the template's variables, and the content ids of the pictures it carries inside. */
    public record Mail(@NotNull String from, @NotNull String template, @NotNull Map<String, String> variables, @NotNull List<String> pictures) {
    }

    /** An address no one holds yet, whose mails this stand-in keeps: asking for it first starts the stand-in before REDIX hands it anything. */
    public static @NotNull String address() {
        return "resend-" + UUID.randomUUID().toString().substring(0, 8) + "@redix.test";
    }

    /** Makes Resend refuse every mail to address, as it refuses one it cannot deliver. */
    public static void refuse(final @NotNull String address) {
        REFUSED.add(address);
    }

    /** The next mail REDIX handed Resend for address, refused or not. */
    public static @NotNull Mail next(final @NotNull String address) {
        try {
            return Optional.ofNullable(queueOf(address).poll(15, TimeUnit.SECONDS)).orElseThrow(() -> new AssertionError("REDIX handed Resend no mail for " + address));
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private static @NotNull BlockingQueue<Mail> queueOf(final @NotNull String address) {
        return SENT.computeIfAbsent(address, any -> new LinkedBlockingQueue<>());
    }

    private static void answer(final @NotNull HttpExchange exchange) throws IOException {
        if (!("Bearer " + Channels.setting("Email__ResendKey")).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            reply(exchange, 401, Map.of("name", "missing_api_key"));
            return;
        }
        final @NotNull JsonNode mail = JSON.readTree(exchange.getRequestBody());
        final @NotNull String to = mail.path("to").path(0).asText();
        final @NotNull Map<String, String> variables = JSON.convertValue(mail.path("template").path("variables"),
                JSON.getTypeFactory().constructMapType(Map.class, String.class, String.class));
        queueOf(to).add(new Mail(mail.path("from").asText(), mail.path("template").path("id").asText(), variables, mail.path("attachments").findValuesAsText("content_id")));
        if (REFUSED.contains(to)) {
            reply(exchange, 422, Map.of("name", "validation_error"));
            return;
        }
        reply(exchange, 200, Map.of("id", UUID.randomUUID().toString()));
    }

    private static void reply(final @NotNull HttpExchange exchange, final int status, final @NotNull Object body) throws IOException {
        final byte @NotNull [] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
