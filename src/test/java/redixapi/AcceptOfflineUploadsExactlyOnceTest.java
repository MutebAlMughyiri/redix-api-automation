// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.Files;
import redix.support.History;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class AcceptOfflineUploadsExactlyOnceTest {
    private static int countOf(final @NotNull String projectId, final @NotNull Object entryId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries").then().statusCode(200).extract().jsonPath().getList("findAll { it.id == '" + entryId + "' }").size();
    }

    /** Records a purchase the phone says was entered at enteredAt, none when empty, and answers when the server says it was entered and when its history line was written. */
    private static @NotNull List<Instant> entered(final @NotNull String projectId, final @NotNull String enteredAt) {
        final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.ITEM));
        if (!enteredAt.isEmpty()) {
            body.put("enteredAt", enteredAt);
        }
        final @NotNull String id = Entries.record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id");
        final @NotNull String createdAt = given(Api.asAdmin()).get("/projects/" + projectId + "/entries/" + id).then().statusCode(200).extract().path("entry.createdAt");
        return List.of(Instant.parse(createdAt), Instant.parse((String) History.of(Api.asAdmin(), projectId, "?area=entries").get(0).get("at")));
    }

    /** Fails unless at lies between from and until, give or take two seconds. */
    private static void arrivedBetween(final @NotNull Instant at, final @NotNull Instant from, final @NotNull Instant until) {
        assertTrue(!at.isBefore(from.minusSeconds(2)) && !at.isAfter(until.plusSeconds(2)), at + " not between " + from + " and " + until);
    }

    @Test(description = "An upload sent again lands once and answers the entry", testName = "1e5ad396-3336-4a19-836a-ee4ce10c6fff", priority = 1, groups = "UC-029")
    public void anUploadSentAgainLandsOnceAndAnswersTheEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        body.put("submit", true);
        final @NotNull String id = Entries.record(Api.asAdmin(), project, body).then().statusCode(201).extract().path("id");
        Entries.record(Api.asAdmin(), project, body).then().statusCode(200).body("id", equalTo(id)).body("status", equalTo("pendingApproval"));
        assertEquals(countOf(project, id), 1);
    }

    @Test(description = "A payment sent again lands once", testName = "bb1a359d-acda-4ac2-97fa-b222182fb47a", priority = 2, groups = "UC-029")
    public void aPaymentSentAgainLandsOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.EMPTY_ITEM);
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.OTHER_ITEM));
        body.putAll(Map.of("itemId", item, "tableId", Contracts.add(project, item, "Contractor Co"), "amount", 3000, "columnValues", Map.of()));
        Entries.record(Api.asAdmin(), project, body).then().statusCode(201);
        Entries.record(Api.asAdmin(), project, body).then().statusCode(200).body("id", equalTo(body.get("id")));
        assertEquals(countOf(project, body.get("id")), 1);
    }

    @Test(description = "An ID someone else used is refused and tells them nothing of it", testName = "4fb8189e-96fb-4380-b6f6-03c206fbf7e5", priority = 3, groups = "UC-029")
    public void anIdSomeoneElseUsedIsRefusedAndTellsThemNothingOfIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        Entries.record(Api.asAdmin(), project, body).then().statusCode(201);
        final @NotNull String refused = Entries.record(People.in(project, "recordEntries", "chargeAnyAccount").asked(), project, body).then().statusCode(409)
                .body("code", equalTo("entryExists")).extract().asString();
        assertFalse(refused.contains("Cement") || refused.contains("pendingApproval") || refused.contains("draft"), refused);
    }

    @Test(description = "The same file sent again is kept once", testName = "784c2079-0dd7-4526-8253-f7e7b01cda8b", priority = 4, groups = "UC-029")
    public void theSameFileSentAgainIsKeptOnce() {
        final @NotNull String project = Projects.approved();
        final byte[] picture = Files.png(4096);
        final @NotNull String first = Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "invoice.png", picture, "image/png").then().statusCode(201).extract()
                .path("id");
        Files.upload(Api.asAdmin(), "/projects/" + project + "/attachments", "invoice.png", picture, "image/png").then().statusCode(200).body("id", equalTo(first));
    }

    @Test(description = "An entry kept offline is entered when it was typed and the history says when it arrived", testName = "a85e7161-0951-4885-adda-1212a08e85e8", priority = 5, groups = "UC-029")
    public void anEntryKeptOfflineIsEnteredWhenItWasTypedAndTheHistorySaysWhenItArrived() {
        final @NotNull String project = Projects.approved();
        final @NotNull Instant typed = Instant.now().minus(8, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        final @NotNull Instant before = Instant.now();
        final @NotNull List<Instant> offline = entered(project, typed.toString());
        final @NotNull List<Instant> ahead = entered(project, Instant.now().plus(1, ChronoUnit.HOURS).toString());
        final @NotNull List<Instant> asTyped = entered(project, "");
        final @NotNull Instant after = Instant.now();
        assertEquals(offline.get(0), typed);
        arrivedBetween(ahead.get(0), before, after);
        arrivedBetween(asTyped.get(0), before, after);
        for (final @NotNull List<Instant> each : List.of(offline, ahead, asTyped)) {
            arrivedBetween(each.get(1), before, after);
        }
    }
}
