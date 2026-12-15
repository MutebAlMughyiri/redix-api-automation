// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.util.Optional;

/**
 * Whether this run's dev sends a mobile's code by Telegram beside the email (redix-api #215 D11), or its mails through Resend's stand-in in place of the folder
 * (#141), read from the settings dev-api.ps1 -Channels gave it. Each
 * channel case belongs to the TestNG groups named for the runs it holds in: api-tests.ps1 -Channels runs one group, and every other run leaves them
 * all out.
 */
public final class Channels {
    /** The run with Telegram on. */
    public static final @NotNull String TELEGRAM = "telegram";

    /** The run with it off. */
    public static final @NotNull String NONE = "none";
    /** The run whose mails go through Resend's API, to its stand-in. */
    public static final @NotNull String RESEND = "resend";

    private Channels() {
    }

    /** Whether this run's dev has its Telegram bot. */
    public static boolean telegram() {
        return System.getenv("REDIX_Telegram__Token") != null;
    }

    /** The setting key dev-api.ps1 gave this run's dev, such as Telegram__Bot. */
    public static @NotNull String setting(final @NotNull String key) {
        return Optional.ofNullable(System.getenv("REDIX_" + key)).orElseThrow(() -> new AssertionError("REDIX_" + key + " is not set: run api-tests.ps1 -Channels"));
    }

    /** The port of the stand-in the setting key's address names, such as Telegram__Url. */
    static int portOf(final @NotNull String key) {
        return URI.create(setting(key)).getPort();
    }
}
