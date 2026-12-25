// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ConfigurableValuesAndHowLongTheAppWaitsTest {
    @Test(description = "The app reads how long to wait before anyone signs in", testName = "e5ec7217-7d2c-46a4-8b96-c1169cf5f41b", priority = 1, groups = "UC-070")
    public void theAppReadsHowLongToWaitBeforeAnyoneSignsIn() {
        final @NotNull Map<String, String> values = given(Api.anonymous()).get("/config").then().statusCode(200).extract().jsonPath().getMap("$");
        assertFalse(values.isEmpty(), "the values the app waits by");
        assertFalse(values.entrySet().stream().anyMatch(value -> value.getValue().isBlank() && !value.getKey().equals("appUpdateLink")), "a value with nothing in it: " + values);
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
        keys.addAll(List.of("appMinimumBuild", "appUpdateLink", "everyMember", "fileLimitBytes", "fileTimeoutSeconds", "googleSignIn", "pageMost", "pageSize", "pictureLimitBytes",
                "quickRejectionReasons", "requestSizeMegabytes", "requestTimeoutSeconds", "telegramSignIn", "vatRatePercent"));
        assertEquals(values.keySet(), keys);
    }

    @Test(description = "The app reads the permissions every member holds and the quick rejection reasons", testName = "c984aac8-3fb9-49c4-9900-73e9cb4f4eaf", priority = 4, groups = "UC-070")
    public void theAppReadsThePermissionsEveryMemberHoldsAndTheQuickRejectionReasons() {
        final @NotNull Map<String, String> values = given(Api.anonymous()).get("/config").then().statusCode(200).extract().jsonPath().getMap("$");
        assertEquals(values.get("everyMember"), "seeSummary,seeOthersEntries,seeAccounts,seeAccountHistory,seeSuppliers,seeContracts,seeDocuments");
        assertEquals(values.get("quickRejectionReasons"), "approvals.reasonUnclear,approvals.reasonAmount,approvals.reasonItem,approvals.reasonDuplicate");
    }
}
