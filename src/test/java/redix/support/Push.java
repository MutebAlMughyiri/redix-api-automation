// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Firebase Cloud Messaging and Huawei Push Kit as the dev reaches them, a stand-in on the JDK's own HttpServer at Push__Url (redix-api #53 R18), with
 * the made-up Firebase project and Huawei app dev-api.ps1 and ci/dev-server.sh give every dev. It hands the server an access token for a service
 * account's signed request or an app's secret, as Google and Huawei do, and keeps each push it is asked to send, by its phone's token. A token that
 * starts with GONE is one its service no longer knows, as after the app is removed, answered as each service answers it.
 */
public final class Push {
    /** The start of a token its service no longer knows. */
    public static final @NotNull String GONE = "gone-";

    private static final int PORT = 5033;

    private static final @NotNull String FIREBASE_PROJECT = "redix-dev", SERVICE_ACCOUNT = "push@redix-dev.test";

    private static final @NotNull String HUAWEI_APP = "100000001", HUAWEI_SECRET = "dev-stand-in";

    private static final @NotNull String GOOGLE_ACCESS = "google-stand-in-access", HUAWEI_ACCESS = "huawei-stand-in-access";

    private static final @NotNull ObjectMapper JSON = new ObjectMapper();

    private static final @NotNull Map<String, BlockingQueue<Pushed>> PUSHED = new ConcurrentHashMap<>();

    private static final @NotNull Map<String, AtomicInteger> ASKED = new ConcurrentHashMap<>();

    static {
        try {
            final @NotNull HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            server.createContext("/token", Push::googleToken);
            server.createContext("/v1/projects/" + FIREBASE_PROJECT + "/messages:send", Push::firebase);
            server.createContext("/oauth2/v3/token", Push::huaweiToken);
            server.createContext("/v1/" + HUAWEI_APP + "/messages:send", Push::huawei);
            server.createContext("/", exchange -> reply(exchange, 404, Map.of("error", "Not Found")));
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
        } catch (final IOException starting) {
            throw new UncheckedIOException(starting);
        }
    }

    private Push() {
    }

    /** A push a service was asked to send: through which, firebase or huawei; its title and text; the bell row it carries; and the message whole, as REDIX built it. */
    public record Pushed(@NotNull String service, @NotNull String title, @NotNull String text, @NotNull Map<String, Object> row, @NotNull Map<String, Object> message) {
    }

    /** A new phone's token, as its service hands it. */
    public static @NotNull String token() {
        return "stand-in-" + UUID.randomUUID();
    }

    /** A new phone's token its service will call gone. */
    public static @NotNull String goneToken() {
        return GONE + UUID.randomUUID();
    }

    /** The next push sent to token of a row told after the bell row told, waited for up to 15 seconds: the server sends once the change that told it commits. */
    public static @NotNull Pushed next(final @NotNull String token, final @NotNull String told) {
        return poll(token, told, 15).orElseThrow(() -> new AssertionError("nothing was pushed to " + token));
    }

    /** Whether nothing told after the bell row told was pushed to token within 3 seconds. */
    public static boolean nothingTo(final @NotNull String token, final @NotNull String told) {
        return poll(token, told, 3).isEmpty();
    }

    /** How many times a service was asked to push to token, a gone one included. */
    public static int askedFor(final @NotNull String token) {
        return ASKED.computeIfAbsent(token, ignored -> new AtomicInteger()).get();
    }

    /** The next push to token of a row told after told, those told before passed over: the server reads a person's phones as it sends, so a row told before a phone was
     *  kept, such as the welcome of a person just added, can still reach it. A bell row's id is a UUIDv7, so a later one is greater. */
    private static @NotNull Optional<Pushed> poll(final @NotNull String token, final @NotNull String told, final int seconds) {
        try {
            for (Pushed pushed = queueOf(token).poll(seconds, TimeUnit.SECONDS); pushed != null; pushed = queueOf(token).poll(seconds, TimeUnit.SECONDS)) {
                if (String.valueOf(pushed.row().get("id")).compareTo(told) > 0) {
                    return Optional.of(pushed);
                }
            }
            return Optional.empty();
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private static @NotNull BlockingQueue<Pushed> queueOf(final @NotNull String token) {
        return PUSHED.computeIfAbsent(token, ignored -> new LinkedBlockingQueue<>());
    }

    /** Google's token endpoint: an access token for a JWT the dev's service account signed, asking to send pushes. */
    private static void googleToken(final @NotNull HttpExchange exchange) throws IOException {
        final @NotNull Map<String, String> form = formOf(exchange);
        final @NotNull String[] parts = form.getOrDefault("assertion", "").split("\\.");
        final @NotNull Map<String, Object> claims = parts.length == 3 ? JSON.readValue(Base64.getUrlDecoder().decode(parts[1]), new TypeReference<>() {}) : Map.of();
        if (!"urn:ietf:params:oauth:grant-type:jwt-bearer".equals(form.get("grant_type")) || !SERVICE_ACCOUNT.equals(claims.get("iss"))
                || !"https://www.googleapis.com/auth/firebase.messaging".equals(claims.get("scope"))) {
            reply(exchange, 400, Map.of("error", "invalid_grant"));
            return;
        }
        reply(exchange, 200, Map.of("access_token", GOOGLE_ACCESS, "expires_in", 3600, "token_type", "Bearer"));
    }

    /** Firebase's messages:send: kept, or 404 UNREGISTERED for a gone token. */
    private static void firebase(final @NotNull HttpExchange exchange) throws IOException {
        if (!("Bearer " + GOOGLE_ACCESS).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            reply(exchange, 401, Map.of("error", Map.of("status", "UNAUTHENTICATED")));
            return;
        }
        final @NotNull Map<String, Object> message = JSON.convertValue(JSON.readValue(exchange.getRequestBody(), new TypeReference<Map<String, Object>>() {}).get("message"),
                new TypeReference<>() {});
        final @NotNull String token = String.valueOf(message.get("fid"));
        ASKED.computeIfAbsent(token, ignored -> new AtomicInteger()).incrementAndGet();
        if (token.startsWith(GONE)) {
            reply(exchange, 404, Map.of("error", Map.of("status", "NOT_FOUND", "details", new Object[] {Map.of("errorCode", "UNREGISTERED")})));
            return;
        }
        final @NotNull Map<String, String> shown = JSON.convertValue(message.get("notification"), new TypeReference<>() {});
        queueOf(token).add(new Pushed("firebase", shown.get("title"), shown.get("body"), rowOf(JSON.convertValue(message.get("data"), new TypeReference<>() {})), message));
        reply(exchange, 200, Map.of("name", "projects/" + FIREBASE_PROJECT + "/messages/" + UUID.randomUUID()));
    }

    /** Huawei's token endpoint: an access token for the dev's app id and secret. */
    private static void huaweiToken(final @NotNull HttpExchange exchange) throws IOException {
        final @NotNull Map<String, String> form = formOf(exchange);
        if (!"client_credentials".equals(form.get("grant_type")) || !HUAWEI_APP.equals(form.get("client_id")) || !HUAWEI_SECRET.equals(form.get("client_secret"))) {
            reply(exchange, 400, Map.of("error", 1101, "error_description", "invalid client"));
            return;
        }
        reply(exchange, 200, Map.of("access_token", HUAWEI_ACCESS, "expires_in", 3600, "token_type", "Bearer"));
    }

    /** Push Kit's messages:send: kept with code 80000000, or 80300007 for a gone token, both answered 200 as Push Kit does. */
    private static void huawei(final @NotNull HttpExchange exchange) throws IOException {
        if (!("Bearer " + HUAWEI_ACCESS).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            reply(exchange, 401, Map.of("code", "80200003", "msg", "OAuth token expired"));
            return;
        }
        final @NotNull Map<String, Object> message = JSON.convertValue(JSON.readValue(exchange.getRequestBody(), new TypeReference<Map<String, Object>>() {}).get("message"),
                new TypeReference<>() {});
        final @NotNull String token = String.valueOf(((List<?>) message.get("token")).getFirst());
        ASKED.computeIfAbsent(token, ignored -> new AtomicInteger()).incrementAndGet();
        if (token.startsWith(GONE)) {
            reply(exchange, 200, Map.of("code", "80300007", "msg", "All the tokens are invalid"));
            return;
        }
        final @NotNull Map<String, Object> android = JSON.convertValue(message.get("android"), new TypeReference<>() {});
        final @NotNull Map<String, Object> shown = JSON.convertValue(android.get("notification"), new TypeReference<>() {});
        queueOf(token).add(new Pushed("huawei", String.valueOf(shown.get("title")), String.valueOf(shown.get("body")),
                rowOf(JSON.readValue(String.valueOf(message.get("data")), new TypeReference<>() {})), message));
        reply(exchange, 200, Map.of("code", "80000000", "msg", "Success"));
    }

    /** The bell row a push carries under row, the same through either service. */
    private static @NotNull Map<String, Object> rowOf(final @NotNull Map<String, String> data) throws IOException {
        return JSON.readValue(data.get("row"), new TypeReference<>() {});
    }

    private static @NotNull Map<String, String> formOf(final @NotNull HttpExchange exchange) throws IOException {
        return Arrays.stream(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")).map(pair -> pair.split("=", 2))
                .filter(pair -> pair.length == 2)
                .collect(Collectors.toMap(pair -> pair[0], pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8), (first, second) -> first));
    }

    private static void reply(final @NotNull HttpExchange exchange, final int status, final @NotNull Object body) throws IOException {
        final byte @NotNull [] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
