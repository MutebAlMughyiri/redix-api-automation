// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What the Dev server would have sent: it keeps each email as a file in its folder instead (redix-api #127 D7), named in the order sent, each of
 * its template's variables on a line as NAME: value (redix-api #124 D9). A code's email carries CODE; a notice the bell told carries TITLE, TEXT and
 * LINK, and may arrive at any moment after the change that told it, so what reads codes reads only the emails carrying one.
 * REDIX_EMAIL_FOLDER is that folder, the server's REDIX_Email__Folder.
 */
public final class Emails {
    private static final @NotNull Pattern CODE = Pattern.compile("^CODE: (\\d{4})$", Pattern.MULTILINE);

    private static final @NotNull Path FOLDER = Path.of(System.getenv().getOrDefault("REDIX_EMAIL_FOLDER", "emails"));

    private Emails() {
    }

    /** The file name of the last email kept, which every later one's comes after, as the server names them in the order sent; "" for an empty folder. */
    public static @NotNull String last() {
        final @NotNull List<String> names = names();
        return names.isEmpty() ? "" : names.getLast();
    }

    /**
     * The first email carrying a code to address after the one named last, waited for up to ten seconds: the API answers before it makes and sends
     * a code (redix-api #190 R6), so the email arrives after the answer.
     */
    public static @NotNull String next(final @NotNull String address, final @NotNull String last) {
        return waitedFor(address, () -> codesTo(address, last));
    }

    /** The first notice to address after the one named last, waited for up to ten seconds: the API mails it once the change that told it commits (redix-api #124). */
    public static @NotNull String nextNotice(final @NotNull String address, final @NotNull String last) {
        return waitedFor(address, () -> noticesTo(address, last));
    }

    private static @NotNull String waitedFor(final @NotNull String address, final @NotNull Supplier<List<String>> kept) {
        final long until = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < until) {
            final @NotNull List<String> emails = kept.get();
            if (!emails.isEmpty()) {
                return emails.getFirst();
            }
            try {
                Thread.sleep(50);
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new AssertionError("no email reached " + address + " within ten seconds");
    }

    /** Every email carrying a code kept to address after the one named last, oldest first. */
    public static @NotNull List<String> codesTo(final @NotNull String address, final @NotNull String last) {
        return to(address, last).stream().filter(text -> CODE.matcher(text).find()).toList();
    }

    /** Every notice the bell told kept to address after the one named last, oldest first, the welcome among them (redix-api #124, #219). */
    public static @NotNull List<String> noticesTo(final @NotNull String address, final @NotNull String last) {
        return to(address, last).stream().filter(text -> templateOf(text).startsWith("notice-") || templateOf(text).startsWith("welcome-")).toList();
    }

    private static @NotNull List<String> to(final @NotNull String address, final @NotNull String last) {
        return names().stream().filter(name -> name.compareTo(last) > 0).map(name -> read(FOLDER.resolve(name))).filter(text -> text.startsWith("To: " + address + "\n")).toList();
    }

    private static @NotNull List<String> names() {
        try (final Stream<Path> files = Files.list(FOLDER)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        } catch (final IOException listing) {
            throw new UncheckedIOException(listing);
        }
    }

    /** How many emails carrying a code the folder holds, to anyone. */
    public static int codes() {
        return (int) names().stream().map(name -> read(FOLDER.resolve(name))).filter(text -> CODE.matcher(text).find()).count();
    }

    /** Waits a second: longer than an email the API sends after its answer takes to arrive, so one that has not arrived by then was not sent. */
    public static void settle() {
        try {
            Thread.sleep(1000);
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** The Resend template an email was sent as (redix-api #191). */
    public static @NotNull String templateOf(final @NotNull String email) {
        return email.split("\n")[1].substring("Template: ".length());
    }

    /** The pictures an email draws besides the logo, by their content ids, as the folder keeps them: "app-store, google-play" (redix-api #219). */
    public static @NotNull String picturesOf(final @NotNull String email) {
        return email.split("\n")[2].substring("Pictures: ".length());
    }

    /** The value of the variable name in email, such as a notice's TEXT; "" for none. */
    public static @NotNull String variable(final @NotNull String email, final @NotNull String name) {
        return email.lines().filter(line -> line.startsWith(name + ": ")).findFirst().map(line -> line.substring(name.length() + 2)).orElse("");
    }

    /** The four-digit code email carries. */
    public static @NotNull String codeIn(final @NotNull String email) {
        final @NotNull Matcher code = CODE.matcher(email);
        return Optional.of(code).filter(Matcher::find).map(found -> found.group(1)).orElseThrow(() -> new AssertionError("no code in " + email));
    }

    private static @NotNull String read(final @NotNull Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (final IOException reading) {
            throw new UncheckedIOException(reading);
        }
    }
}
