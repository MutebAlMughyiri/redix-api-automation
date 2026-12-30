// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;
import redix.model.auth.Session;

import java.time.Duration;
import java.time.Instant;

/**
 * The admin the API was started with, REDIX_ADMIN_EMAIL, the server's REDIX_Admin__Email: signed in with the code mailed to it (redix-api #190 R1) at
 * the first test that asks, and again before the API's access token runs out (credentials.Lifetime, 15 minutes), so a run of any length keeps its admin.
 */
public final class Admin {
    private static final @NotNull Duration RENEWED_AFTER = Duration.ofMinutes(10);

    private static @NotNull String token = "";

    private static int numberOfRows;

    private static @NotNull Instant signedInAt = Instant.EPOCH;

    private Admin() {
    }

    /** The admin's email: a run without it cannot begin. */
    public static @NotNull String email() {
        final @NotNull String email = System.getenv().getOrDefault("REDIX_ADMIN_EMAIL", "");
        if (email.isBlank()) {
            throw new IllegalStateException("REDIX_ADMIN_EMAIL is not set: the admin the API was started with signs every admin request in");
        }
        return email;
    }

    /** The admin's access token: the first sign-in's, then a new one each RENEWED_AFTER. */
    static synchronized @NotNull String token() {
        if (Duration.between(signedInAt, Instant.now()).compareTo(RENEWED_AFTER) >= 0) {
            final @NotNull Session session = People.signIn(email());
            token = session.accessToken();
            numberOfRows = session.numberOfRows();
            signedInAt = Instant.now();
        }
        return token;
    }

    /** The admin's number of rows, as their session says it: how many rows each of their lists answers when no take is sent (redix-api #235 R9). */
    static synchronized int numberOfRows() {
        token();
        return numberOfRows;
    }
}
