// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.util.Optional;

/**
 * The ways beside the email this run's dev sends a mobile's code by (redix-api #215 D11), read from the settings dev-api.ps1 -Channels gave it. Each
 * channel case belongs to the TestNG groups named for the runs it holds in: api-tests.ps1 -Channels runs one group, and every other run leaves them
 * all out.
 */
public final class Channels {
    /** The run with Telegram alone on. */
    public static final @NotNull String TELEGRAM = "telegram";

    /** The run with WhatsApp alone on. */
    public static final @NotNull String WHATSAPP = "whatsApp";

    /** The run with both on. */
    public static final @NotNull String BOTH = "both";

    /** The run with neither on. */
    public static final @NotNull String NONE = "none";

    private Channels() {
    }

    /** Whether this run's dev has its Telegram bot. */
    public static boolean telegram() {
        return System.getenv("REDIX_Telegram__Token") != null;
    }

    /** Whether this run's dev has its WhatsApp number. */
    public static boolean whatsApp() {
        return System.getenv("REDIX_WhatsApp__Token") != null;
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
