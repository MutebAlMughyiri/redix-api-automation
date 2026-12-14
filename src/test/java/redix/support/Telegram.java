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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Telegram's Bot API as the PC's dev reaches it with -Channels telegram or both: a stand-in on the JDK's own HttpServer at Telegram__Url (redix-api #215
 * D10). It hands REDIX's bot the messages a test writes to it, and keeps what the bot sends back, by chat. It answers only the bot's own token, as Telegram
 * does, so no test messages a real Telegram user (R12).
 */
public final class Telegram {
    private static final @NotNull ObjectMapper JSON = new ObjectMapper();

    private static final @NotNull BlockingQueue<Map<String, Object>> UPDATES = new LinkedBlockingQueue<>();

    private static final @NotNull Map<Long, BlockingQueue<Sent>> SENT = new ConcurrentHashMap<>();

    private static final @NotNull AtomicLong NEXT_UPDATE = new AtomicLong(1);

    private static final @NotNull Pattern CODE = Pattern.compile("\\b(\\d{4})\\b");

    static {
        try {
            final @NotNull HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Channels.portOf("Telegram__Url")), 0);
            server.createContext("/bot" + Channels.setting("Telegram__Token") + "/", Telegram::answer);
            server.createContext("/", exchange -> reply(exchange, 404, Map.of("ok", false, "description", "Not Found")));
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
        } catch (final IOException starting) {
            throw new UncheckedIOException(starting);
        }
    }

    private Telegram() {
    }

    /** A message REDIX's bot sent a chat: its text, and the buttons under it. */
    public record Sent(@NotNull String text, @NotNull Map<String, Object> buttons) {
        /** The sign-in code the message carries, its four digits. */
        public @NotNull String code() {
            final @NotNull Matcher code = CODE.matcher(text);
            if (!code.find()) {
                throw new AssertionError("no code in " + text);
            }
            return code.group(1);
        }

        /** Whether the buttons are Telegram's own button that shares the user's number. */
        public boolean asksForTheNumber() {
            return String.valueOf(buttons.get("keyboard")).contains("request_contact=true");
        }
    }

    /** Someone on Telegram, numbered id, whose Telegram is in language: their chat with REDIX's bot is numbered as they are. */
    public record User(long id, @NotNull String language) {
        /** Writes text to REDIX's bot. */
        public void write(final @NotNull String text) {
            send(Map.of("text", text));
        }

        /** Shares their own number, phone as Telegram gives it, with Telegram's own button. */
        public void share(final @NotNull String phone) {
            send(Map.of("contact", Map.of("phone_number", phone, "user_id", id)));
        }

        /** Shares someone else's contact, holding phone. */
        public void shareSomeoneElses(final @NotNull String phone) {
            send(Map.of("contact", Map.of("phone_number", phone, "user_id", id + 1)));
        }

        /** The next message REDIX's bot sent this chat, waited for up to 15 seconds: the bot reads its messages every few seconds. */
        public @NotNull Sent next() {
            return poll(15).orElseThrow(() -> new AssertionError("REDIX's bot sent chat " + id + " nothing"));
        }

        /** Whether REDIX's bot sent this chat nothing more within 3 seconds. */
        public boolean sentNothing() {
            return poll(3).isEmpty();
        }

        private @NotNull Optional<Sent> poll(final int seconds) {
            try {
                return Optional.ofNullable(queueOf(id).poll(seconds, TimeUnit.SECONDS));
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            }
        }

        private void send(final @NotNull Map<String, Object> content) {
            final @NotNull Map<String, Object> message = new HashMap<>(content);
            message.put("message_id", NEXT_UPDATE.get());
            message.put("from", Map.of("id", id, "language_code", language));
            message.put("chat", Map.of("id", id));
            UPDATES.add(Map.of("update_id", NEXT_UPDATE.getAndIncrement(), "message", message));
        }
    }

    /** Someone new on Telegram, whose Telegram is in language. */
    public static @NotNull User user(final @NotNull String language) {
        return new User(ThreadLocalRandom.current().nextLong(1_000_000_000L, 2_000_000_000L), language);
    }

    private static @NotNull BlockingQueue<Sent> queueOf(final long chat) {
        return SENT.computeIfAbsent(chat, ignored -> new LinkedBlockingQueue<>());
    }

    /** getUpdates, held up to 20 seconds until a test writes, as Telegram's long polling does; sendMessage, kept for its chat. */
    private static void answer(final @NotNull HttpExchange exchange) throws IOException {
        final @NotNull String method = exchange.getRequestURI().getPath().substring(exchange.getHttpContext().getPath().length());
        final @NotNull Map<String, Object> asked = JSON.readValue(exchange.getRequestBody(), new TypeReference<>() {});
        switch (method) {
            case "getUpdates" -> reply(exchange, 200, Map.of("ok", true, "result", updates()));
            case "sendMessage" -> {
                final @NotNull Map<String, Object> buttons = JSON.convertValue(asked.get("reply_markup"), new TypeReference<>() {});
                queueOf(((Number) asked.get("chat_id")).longValue()).add(new Sent(String.valueOf(asked.get("text")), buttons));
                reply(exchange, 200, Map.of("ok", true, "result", Map.of("message_id", 1)));
            }
            default -> reply(exchange, 404, Map.of("ok", false, "description", "Not Found: method " + method));
        }
    }

    private static @NotNull List<Map<String, Object>> updates() {
        final @NotNull List<Map<String, Object>> updates = new ArrayList<>();
        try {
            Optional.ofNullable(UPDATES.poll(20, TimeUnit.SECONDS)).ifPresent(updates::add);
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        UPDATES.drainTo(updates);
        return updates;
    }

    private static void reply(final @NotNull HttpExchange exchange, final int status, final @NotNull Object body) throws IOException {
        final byte @NotNull [] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
