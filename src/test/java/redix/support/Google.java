// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;

/**
 * Google as dev reaches it at Google__Url, which CI's dev-server.sh and the PC's dev-api.ps1 always set: a stand-in on the JDK's own HttpServer answering
 * Google's page, its token and its userinfo (redix-api #141 D10). Its page answers at once as a case told it to: the account chosen, the person cancelling,
 * or an email Google has not verified. A code trades for a token only with the client's secret, the return address it was handed to and the verifier of the
 * challenge it began with, as Google's own does; nothing reaches Google.
 */
public final class Google {
    private static final int PORT = 5035;

    /** Where dev reaches this stand-in, its Google__Url. */
    public static final @NotNull String ADDRESS = "http://127.0.0.1:" + PORT;
    private static final @NotNull ObjectMapper JSON = new ObjectMapper();
    private static final @NotNull Queue<Choice> NEXT = new ConcurrentLinkedQueue<>();
    private static final @NotNull Map<String, Grant> CODES = new ConcurrentHashMap<>();
    private static final @NotNull Map<String, Choice> TOKENS = new ConcurrentHashMap<>();

    static {
        try {
            final @NotNull HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            server.createContext("/o/oauth2/v2/auth", Google::page);
            server.createContext("/token", Google::token);
            server.createContext("/v1/userinfo", Google::userInfo);
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
        } catch (final IOException starting) {
            throw new UncheckedIOException(starting);
        }
    }

    private Google() {
    }

    /** What Google's page does with the next sign-in: the account it signs in with, and whether Google verified its email; no email is a cancel. */
    private record Choice(@NotNull String email, boolean verified) {
    }

    /** A code Google's page handed back: who chose, where it was handed, and the challenge the trade must answer. */
    private record Grant(@NotNull Choice choice, @NotNull String returnAddress, @NotNull String challenge) {
    }

    /** Google's page signs the next sign-in in as email, which Google verified. */
    public static void chooses(final @NotNull String email) {
        NEXT.add(new Choice(email, true));
    }

    /** Google's page signs the next sign-in in as email, which Google has not verified. */
    public static void choosesUnverified(final @NotNull String email) {
        NEXT.add(new Choice(email, false));
    }

    /** The person cancels the next sign-in on Google's page. */
    public static void cancels() {
        NEXT.add(new Choice("", false));
    }

    /** Google's page: back to the return address with a code for the account chosen, or with access_denied for a cancel, and the state it was given. */
    private static void page(final @NotNull HttpExchange exchange) throws IOException {
        final @NotNull Map<String, String> asked = valuesOf(exchange.getRequestURI().getRawQuery());
        final @NotNull Choice choice = NEXT.remove();
        if (!Channels.setting("Google__ClientId").equals(asked.get("client_id"))) {
            reply(exchange, 400, Map.of("error", "invalid_client"));
            return;
        }
        final @NotNull String returned = choice.email().isEmpty() ? "error=access_denied" : "code=" + handed(choice, asked);
        exchange.getResponseHeaders().set("Location", asked.get("redirect_uri") + "?" + returned + "&state=" + encoded(asked.get("state")));
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    private static @NotNull String handed(final @NotNull Choice choice, final @NotNull Map<String, String> asked) {
        final @NotNull String code = UUID.randomUUID().toString();
        CODES.put(code, new Grant(choice, asked.get("redirect_uri"), asked.get("code_challenge")));
        return code;
    }

    /** Google's token: a code trades once, with the client's secret, the return address it was handed to and the verifier of its challenge. */
    private static void token(final @NotNull HttpExchange exchange) throws IOException {
        final @NotNull Map<String, String> traded = valuesOf(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        final @NotNull Optional<Grant> grant = Optional.ofNullable(CODES.remove(traded.getOrDefault("code", "")))
            .filter(held -> Channels.setting("Google__ClientSecret").equals(traded.get("client_secret")) && held.returnAddress().equals(traded.get("redirect_uri"))
                && held.challenge().equals(challengeOf(traded.getOrDefault("code_verifier", ""))));
        if (grant.isEmpty()) {
            reply(exchange, 400, Map.of("error", "invalid_grant"));
            return;
        }
        final @NotNull String token = UUID.randomUUID().toString();
        TOKENS.put(token, grant.get().choice());
        reply(exchange, 200, Map.of("access_token", token, "token_type", "Bearer"));
    }

    /** Google's userinfo: the email of the token's account, and whether Google verified it. */
    private static void userInfo(final @NotNull HttpExchange exchange) throws IOException {
        final @NotNull Optional<Choice> choice = Optional.ofNullable(exchange.getRequestHeaders().getFirst("Authorization"))
            .map(bearer -> TOKENS.get(bearer.replaceFirst("^Bearer ", "")));
        if (choice.isEmpty()) {
            reply(exchange, 401, Map.of("error", "invalid_token"));
            return;
        }
        reply(exchange, 200, Map.of("email", choice.get().email(), "email_verified", choice.get().verified()));
    }

    /** The PKCE challenge of verifier: its SHA-256, base64url without padding (RFC 7636, S256). */
    public static @NotNull String challengeOf(final @NotNull String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The query of address, each name with its decoded value. */
    public static @NotNull Map<String, String> queryOf(final @NotNull String address) {
        return valuesOf(Optional.ofNullable(URI.create(address).getRawQuery()).orElse(""));
    }

    /** The names and decoded values of query, a URL's query or a form's body. */
    private static @NotNull Map<String, String> valuesOf(final @NotNull String query) {
        final @NotNull Map<String, String> values = new HashMap<>();
        for (final @NotNull String pair : query.split("&")) {
            final @NotNull String[] parts = pair.split("=", 2);
            values.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8), parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
        }
        return values;
    }

    private static @NotNull String encoded(final @NotNull String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static void reply(final @NotNull HttpExchange exchange, final int status, final @NotNull Object body) throws IOException {
        final byte @NotNull [] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
