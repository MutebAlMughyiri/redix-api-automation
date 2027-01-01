// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.OldDatabase;
import redixapi.SetUpTheEnvironmentAndBaseCodeTest.Ended;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redixapi.SetUpTheEnvironmentAndBaseCodeTest.SERVER;
import static redixapi.SetUpTheEnvironmentAndBaseCodeTest.afterStoring;
import static redixapi.SetUpTheEnvironmentAndBaseCodeTest.ran;

public class ConfigurableValuesAndHowLongTheAppWaitsTest {
    /** REDIX's page in each store as a start case's settings file names it, one line each (redix-app #139 R1). */
    private static final @NotNull String STORE_LINKS = "REDIX_Stores__AppStore=https://apps.example.test/redix\nREDIX_Stores__GooglePlay=https://play.example.test/redix\n"
            + "REDIX_Stores__AppGallery=https://gallery.example.test/redix\n";

    @Test(description = "The app reads how long to wait before anyone signs in", testName = "e5ec7217-7d2c-46a4-8b96-c1169cf5f41b", priority = 1, groups = "UC-070")
    public void theAppReadsHowLongToWaitBeforeAnyoneSignsIn() {
        final @NotNull Map<String, String> values = given(Api.anonymous()).get("/config").then().statusCode(200).extract().jsonPath().getMap("$");
        assertFalse(values.isEmpty(), "the values the app waits by");
        assertFalse(values.entrySet().stream().anyMatch(value -> value.getValue().isBlank() && !value.getKey().startsWith("Stores__")), "a value with nothing in it: " + values);
        for (final @NotNull String wait : List.of("requestTimeoutSeconds", "fileTimeoutSeconds")) {
            assertTrue(values.getOrDefault(wait, "").matches("[1-9][0-9]*"), wait + " is no whole number of seconds: " + values.get(wait));
        }
    }

    @Test(description = "A value changed in the database is read at the next request", testName = "7533125c-88bf-4a40-8891-dbe81a5e3bbd", priority = 2, enabled = false, groups = "UC-070")
    public void aValueChangedInTheDatabaseIsReadAtTheNextRequest() {
        throw new AssertionError("no route changes a configured value, which is kept in the database; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "The app reads the fixed limits the checks hold to and the public settings alone", testName = "4898144e-f5f2-4344-a5ff-7473c4c3cb51", priority = 3, groups = "UC-070")
    public void theAppReadsTheFixedLimitsTheChecksHoldToAndThePublicSettingsAlone() {
        final @NotNull Map<String, String> values = given(Api.anonymous()).get("/config").then().statusCode(200).extract().jsonPath().getMap("$");
        final @NotNull Map<String, String> limits = Map.ofEntries(Map.entry("entryDescriptionMaxLength", "2000"), Map.entry("nameMaxLength", "100"),
                Map.entry("transferNotesMaxLength", "1000"), Map.entry("personNameMaxLength", "100"), Map.entry("mobileMaxLength", "20"), Map.entry("emailMaxLength", "254"),
                Map.entry("roleNameMaxLength", "50"), Map.entry("permissionReasonMaxLength", "500"), Map.entry("codeDigits", "4"), Map.entry("codeLifetimeMinutes", "2"),
                Map.entry("projectDescriptionMaxLength", "2000"), Map.entry("projectReasonMaxLength", "500"), Map.entry("projectLocationMaxLength", "2000"), Map.entry("approvalReasonMaxLength", "500"),
                Map.entry("contractNotesMaxLength", "1000"), Map.entry("vatNumberMaxLength", "20"), Map.entry("documentNameMaxLength", "200"),
                Map.entry("documentGroupMaxLength", "100"), Map.entry("columnValueMaxLength", "1000"));
        limits.forEach((key, limit) -> assertEquals(values.get(key), limit, key));
        final @NotNull Set<String> keys = new HashSet<>(limits.keySet());
        keys.addAll(List.of("appMinimumBuild", "Stores__AppStore", "Stores__GooglePlay", "Stores__AppGallery", "everyMember", "fileLimitBytes", "fileTimeoutSeconds", "googleSignIn", "pageMost", "pictureLimitBytes",
                "quickRejectionReasons", "requestSizeMegabytes", "requestTimeoutSeconds", "telegramSignIn", "vatRatePercent"));
        assertEquals(values.keySet(), keys);
    }

    @Test(description = "The app reads the permissions every member holds and the quick rejection reasons", testName = "c984aac8-3fb9-49c4-9900-73e9cb4f4eaf", priority = 4, groups = "UC-070")
    public void theAppReadsThePermissionsEveryMemberHoldsAndTheQuickRejectionReasons() {
        final @NotNull Map<String, String> values = given(Api.anonymous()).get("/config").then().statusCode(200).extract().jsonPath().getMap("$");
        assertEquals(values.get("everyMember"), "seeSummary,seeOthersEntries,seeAccounts,seeAccountHistory,seeSuppliers,seeContracts,seeDocuments");
        assertEquals(values.get("quickRejectionReasons"), "approvals.reasonUnclear,approvals.reasonAmount,approvals.reasonItem,approvals.reasonDuplicate");
    }

    @Test(description = "redix-app #139 R4: settings import refuses a minimum build above 0 while a store's link is empty, naming each empty one, and keeps nothing it named",
            testName = "723ed3b3-d9b1-48c0-965f-9ef882475e61", priority = 5, groups = "UC-070")
    public void aMinimumBuildIsRefusedWhileAStoresLinkIsEmptyAndKeepsNothing() throws IOException, InterruptedException {
        assertFalse(SERVER.isEmpty(), "Set REDIX_SERVER_PROGRAM: the built server the start cases run");
        final @NotNull Path folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "server-starts")), "links");
        final @NotNull Map<String, String> settings = Map.of("REDIX_Environment", "Dev", "REDIX_Database__Path", folder.resolve("redix.db").toString(),
                "REDIX_Jwt__SigningKey", Base64.getEncoder().encodeToString(new byte[32]));
        final @NotNull Ended refused = ran(folder, settings, "REDIX_appMinimumBuild=7\nREDIX_Stores__AppStore=https://apps.example.test/redix\n", "settings", "import");
        assertEquals(refused.code(), 1, refused.said());
        assertTrue(refused.said().contains("these are empty: REDIX_Stores__GooglePlay, REDIX_Stores__AppGallery"), refused.said());
        final @NotNull String kept = ran(folder, settings, "", "settings", "export").said();
        assertTrue(kept.contains("REDIX_appMinimumBuild=0\n") && kept.contains("REDIX_Stores__AppStore=\n"), "Nothing the refused file named is kept: " + kept);

        final @NotNull Ended linked = ran(folder, settings, STORE_LINKS + "REDIX_appMinimumBuild=7\n", "settings", "import");
        assertEquals(linked.code(), 0, linked.said());
        final @NotNull Ended emptied = ran(folder, settings, "REDIX_Stores__AppGallery=\n", "settings", "import");
        assertEquals(emptied.code(), 1, emptied.said());
        assertTrue(emptied.said().contains("these are empty: REDIX_Stores__AppGallery"), emptied.said());
        assertTrue(ran(folder, settings, "", "settings", "export").said().contains("REDIX_Stores__AppGallery=https://gallery.example.test/redix\n"), "A link the minimum needs stays");
    }

    @Test(description = "redix-app #139 R1, R4: with every store's link set a minimum build above 0 is kept, and the app reads it with each store's link",
            testName = "5ebc6a08-e619-4414-a1ad-0e16c9243a89", priority = 6, groups = "UC-070")
    public void withEveryStoresLinkSetTheMinimumRisesAndTheAppReadsTheLinks() throws IOException, InterruptedException {
        final @NotNull Map<String, String> values = afterStoring(STORE_LINKS + "REDIX_appMinimumBuild=7",
                server -> given().baseUri("http://127.0.0.1:5171").get("/config").then().statusCode(200).extract().jsonPath().getMap("$"));
        assertEquals(values.get("appMinimumBuild"), "7");
        assertEquals(values.get("Stores__AppStore"), "https://apps.example.test/redix");
        assertEquals(values.get("Stores__GooglePlay"), "https://play.example.test/redix");
        assertEquals(values.get("Stores__AppGallery"), "https://gallery.example.test/redix");
    }

    @Test(description = "redix-app #139: a database holding the one update link, upgraded by migrate, holds it in each store's empty link, keeps a link already set, and answers the three",
            testName = "f90d2cf7-5e95-4040-85fd-4a056b258fbf", priority = 7, groups = "UC-070")
    public void aDatabaseHoldingTheOneUpdateLinkUpgradedHoldsItInEachEmptyStoresLink() throws IOException, InterruptedException, SQLException {
        assertFalse(SERVER.isEmpty(), "Set REDIX_SERVER_PROGRAM: the built server the start cases run");
        final @NotNull Path folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "server-starts")), "upgrade");
        final @NotNull Path file = folder.resolve("redix.db");
        try (final @NotNull Connection old = OldDatabase.at(file, 127); final @NotNull Statement statement = old.createStatement()) {
            statement.executeUpdate("UPDATE config_values SET value = 'https://old.example.test/update' WHERE key = 'appUpdateLink'");
            statement.executeUpdate("INSERT INTO config_values (id, key, value) VALUES ('link-g', 'Stores__GooglePlay', 'https://play.example.test/redix')");
        }
        final @NotNull Ended migrated = ran(folder, Map.of("REDIX_Environment", "Dev", "REDIX_Database__Path", file.toString(),
                "REDIX_Jwt__SigningKey", Base64.getEncoder().encodeToString(new byte[32])), "", "migrate");
        assertEquals(migrated.code(), 0, migrated.said());
        final @NotNull List<String> upgraded = new ArrayList<>();
        try (final @NotNull Connection database = OldDatabase.open(file); final @NotNull Statement statement = database.createStatement();
             final @NotNull ResultSet rows = statement.executeQuery("SELECT key, value, is_public FROM config_values WHERE key LIKE 'Stores%' OR key = 'appUpdateLink' ORDER BY key")) {
            while (rows.next()) {
                upgraded.add(rows.getString("key") + "|" + rows.getString("value") + "|" + rows.getInt("is_public"));
            }
        }
        assertEquals(upgraded, List.of("Stores__AppGallery|https://old.example.test/update|1", "Stores__AppStore|https://old.example.test/update|1",
                "Stores__GooglePlay|https://play.example.test/redix|1"));
    }
}
