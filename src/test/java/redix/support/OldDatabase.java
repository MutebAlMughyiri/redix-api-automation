// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Stream;

/**
 * A database as an older server left it, built from redix-api's own migrations in the checkout beside this one, as CI checks the two out:
 * a case puts rows in their old shape, has the server it tests upgrade the file with migrate, and reads what each row became (redix-api #232 R10).
 */
public final class OldDatabase {
    /** redix-api's migrations, each a goose file named for its version: 00098_give_and_take.sql. */
    private static final @NotNull Path MIGRATIONS = Path.of("..", "redix-api", "go-backend", "internal", "db", "migrations");

    private OldDatabase() {
    }

    /** A connection to the database file at, made as the server leaves it at version: each migration up to it run, and goose's record of them. */
    public static @NotNull Connection at(final @NotNull Path file, final int version) throws IOException, SQLException {
        final @NotNull Connection database = open(file);
        try (final @NotNull Statement statement = database.createStatement(); final @NotNull Stream<Path> listed = Files.list(MIGRATIONS)) {
            statement.executeUpdate("CREATE TABLE goose_db_version (id INTEGER PRIMARY KEY AUTOINCREMENT, version_id INTEGER NOT NULL, is_applied INTEGER NOT NULL, "
                    + "tstamp TIMESTAMP DEFAULT (datetime('now'))); INSERT INTO goose_db_version (version_id, is_applied) VALUES (0, 1)");
            final @NotNull List<Path> migrations = listed.filter(migration -> versionOf(migration) <= version).sorted().toList();
            for (final @NotNull Path migration : migrations) {
                statement.executeUpdate(upOf(Files.readString(migration)));
                statement.executeUpdate("INSERT INTO goose_db_version (version_id, is_applied) VALUES (" + versionOf(migration) + ", 1)");
            }
        }
        return database;
    }

    /** A connection to the database file, whatever version it is at. */
    public static @NotNull Connection open(final @NotNull Path file) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + file);
    }

    private static int versionOf(final @NotNull Path migration) {
        return Integer.parseInt(migration.getFileName().toString().substring(0, 5));
    }

    /** What a goose file does on the way up: everything under its Up mark and over its Down mark. */
    private static @NotNull String upOf(final @NotNull String migration) {
        final int down = migration.indexOf("-- +goose Down");
        return down < 0 ? migration : migration.substring(0, down);
    }
}
