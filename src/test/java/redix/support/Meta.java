// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;

/**
 * Meta as the PC's dev meets it with -Channels whatsApp or both (redix-api #215 D10): a stand-in for the WhatsApp Cloud API on the JDK's own HttpServer
 * at WhatsApp__Url, which keeps the replies REDIX sends by number, and Meta's side of the webhook, which posts a message a test writes to REDIX's web door
 * signed with the app's secret (R13). It answers only REDIX's own token, as Meta does, so no test messages a real number (R12).
 */
public final class Meta {
    private static final @NotNull ObjectMapper JSON = new ObjectMapper();

    private static final @NotNull Map<String, BlockingQueue<String>> REPLIES = new ConcurrentHashMap<>();

    static {
        try {
            final @NotNull HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Channels.portOf("WhatsApp__Url")), 0);
            server.createContext("/" + Channels.setting("WhatsApp__PhoneNumberId") + "/messages", Meta::keep);
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
        } catch (final IOException starting) {
            throw new UncheckedIOException(starting);
        }
    }

    private Meta() {
    }

    /** What Meta answers when number, in WhatsApp's form without its plus, writes to REDIX's number: a post to the web door signed as Meta signs it. */
    public static @NotNull Response write(final @NotNull String number) {
        final @NotNull String body = messageFrom(number);
        return post(body, signatureOf(body, Channels.setting("WhatsApp__AppSecret")));
    }

    /** What the web door answers a post of body carrying signature as its X-Hub-Signature-256. */
    public static @NotNull Response post(final @NotNull String body, final @NotNull String signature) {
        return given().baseUri(Api.WEB).contentType("application/json").header("X-Hub-Signature-256", signature).body(body).post("/whatsapp");
    }

    /** A post Meta makes when number writes to REDIX's number, as JSON. */
    public static @NotNull String messageFrom(final @NotNull String number) {
        final @NotNull Map<String, Object> message = Map.of("from", number, "id", "wamid.stand-in", "type", "text", "text", Map.of("body", "REDIX"));
        final @NotNull Map<String, Object> value = Map.of("messaging_product", "whatsapp", "messages", List.of(message));
        try {
            return JSON.writeValueAsString(Map.of("object", "whatsapp_business_account", "entry", List.of(Map.of("changes", List.of(Map.of("field", "messages",
                    "value", value))))));
        } catch (final IOException writing) {
            throw new UncheckedIOException(writing);
        }
    }

    /** body's signature with secret, as Meta writes it: sha256= and the HMAC in hex. */
    public static @NotNull String signatureOf(final @NotNull String body, final @NotNull String secret) {
        try {
            final @NotNull Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (final GeneralSecurityException signing) {
            throw new AssertionError(signing);
        }
    }

    /** The next reply REDIX sent number, waited for up to 10 seconds. */
    public static @NotNull String reply(final @NotNull String number) {
        return poll(number, 10).orElseThrow(() -> new AssertionError("REDIX replied nothing to " + number));
    }

    /** Whether REDIX replied nothing more to number within 3 seconds. */
    public static boolean repliedNothing(final @NotNull String number) {
        return poll(number, 3).isEmpty();
    }

    private static @NotNull Optional<String> poll(final @NotNull String number, final int seconds) {
        try {
            return Optional.ofNullable(queueOf(number).poll(seconds, TimeUnit.SECONDS));
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private static @NotNull BlockingQueue<String> queueOf(final @NotNull String number) {
        return REPLIES.computeIfAbsent(number, ignored -> new LinkedBlockingQueue<>());
    }

    /** A reply REDIX sends, kept for its number when it carries REDIX's own token; 401 without it, as Meta refuses one. */
    private static void keep(final @NotNull HttpExchange exchange) throws IOException {
        final boolean ours = ("Bearer " + Channels.setting("WhatsApp__Token")).equals(exchange.getRequestHeaders().getFirst("Authorization"));
        if (ours) {
            final @NotNull JsonNode reply = JSON.readTree(exchange.getRequestBody());
            queueOf(reply.path("to").asText()).add(reply.path("text").path("body").asText());
        }
        final byte @NotNull [] bytes = JSON.writeValueAsBytes(ours ? Map.of("messages", List.of(Map.of("id", "wamid.stand-in"))) : Map.of("error",
                Map.of("message", "Invalid OAuth access token")));
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(ours ? 200 : 401, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
