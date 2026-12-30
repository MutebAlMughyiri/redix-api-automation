// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.auth.Session;
import redix.model.users.NewPerson;
import redix.model.users.View;
import redix.support.Api;
import redix.support.Metrics;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.ServerClock;
import redix.support.Structure;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;

/**
 * What the server keeps of each person's access (redix-api #120 D1, R6, D8): read on their first request, read again only once what they may do
 * has changed, theirs alone, and let go once they asked nothing for an access token's lifetime. Each read shows on the metrics page as one run of
 * HeldInProjects (redix-api #232, step 6).
 */
public class KeepEachPersonsAccessTest {
    /** How many times the server has read someone's access since it started. */
    private static long accessReads() {
        return Math.round(Metrics.figureOf(Metrics.page(), "redix_query_runs_total{query=\"HeldInProjects\"}"));
    }

    /** One request through the gate as asked: the project list. */
    private static void ask(final @NotNull RequestSpecification asked) {
        given(asked).get("/projects").then().statusCode(200);
    }

    /** What renewing session with its refresh token answers. */
    private static @NotNull Response renew(final @NotNull Session session) {
        return given(Api.anonymous()).body(Map.of("refreshToken", session.refreshToken())).post("/auth/refresh");
    }

    /** Someone the admin adds to project, signed in. */
    private static @NotNull Session signedIn(final @NotNull String project) {
        final @NotNull NewPerson request = People.request().build();
        given(Api.asAdmin()).body(request).post("/projects/" + project + "/users").then().statusCode(201);
        return People.signIn(request.getEmail());
    }

    @Test(description = "redix-api #120 D1: a write that changes what nobody may do reads nobody's access again: a project renamed, a number of rows kept",
            testName = "90a01c3c-ab80-4749-87fc-e87965b36a26", priority = 1, groups = "UC-009")
    public void aWriteThatChangesWhatNobodyMayDoReadsNobodysAccessAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person editor = People.in(project, "editProject"), member = People.in(project);
        ask(editor.asked());
        ask(member.asked());
        final long before = accessReads();
        given(editor.asked()).body(Map.of("name", "Renamed " + People.tag())).put("/projects/" + project).then().statusCode(200);
        given(member.asked()).body(Map.of("numberOfRows", 20)).put("/me/number-of-rows").then().statusCode(204);
        ask(editor.asked());
        ask(member.asked());
        assertEquals(accessReads() - before, 0, "Nobody's access is read again");
    }

    @Test(description = "redix-api #120 R6: each change to what a person may do reads their access again on their next request, and nobody else's: a permission ticked or taken, made inactive or active again, a table unticked or ticked again",
            testName = "5df0cdb6-bec7-4e35-8278-9733a5d8a468", priority = 2, groups = "UC-009")
    public void eachChangeToWhatAPersonMayDoReadsTheirAccessAgainOnTheirNextRequestAndNobodyElses() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person changed = People.in(project), other = People.in(project);
        final @NotNull String person = "/projects/" + project + "/users/" + changed.id();
        final @NotNull String table = Structure.firstTableId(project, Structure.itemId(project, Structure.ITEM));
        final @NotNull Map<String, Runnable> changes = new LinkedHashMap<>();
        changes.put("A permission ticked", () -> given(Api.asAdmin()).post(person + "/permissions/seeItemReports").then().statusCode(200));
        changes.put("A permission taken", () -> given(Api.asAdmin()).delete(person + "/permissions/seeItemReports").then().statusCode(200));
        changes.put("Made inactive", () -> given(Api.asAdmin()).post(person + "/disable").then().statusCode(200));
        changes.put("Made active again", () -> given(Api.asAdmin()).post(person + "/enable").then().statusCode(200));
        changes.put("A table unticked", () -> People.seeTables(project, changed.id(), false, table).then().statusCode(200));
        changes.put("A table ticked again", () -> People.seeTables(project, changed.id(), true, table).then().statusCode(200));
        changes.forEach((change, made) -> {
            ask(changed.asked());
            ask(other.asked());
            made.run();
            final long before = accessReads();
            ask(other.asked());
            assertEquals(accessReads() - before, 0, change + ": nobody else's access is read again");
            ask(changed.asked());
            assertEquals(accessReads() - before, 1, change + ": theirs is read again on their next request");
        });
    }

    @Test(description = "redix-api #120 R6, BR-34: approving a project reads its starter's access again on their next request, and nobody else's",
            testName = "4405b1b0-cfa6-4b9d-b94b-aa6ead438168", priority = 3, groups = "UC-009")
    public void approvingAProjectReadsItsStartersAccessAgainAndNobodyElses() {
        final @NotNull Person other = People.in(Projects.approved());
        final @NotNull Registered waiting = Projects.waiting();
        ask(waiting.asked());
        ask(other.asked());
        Projects.approve(waiting.id());
        final long before = accessReads();
        ask(other.asked());
        assertEquals(accessReads() - before, 0, "Nobody else's access is read again");
        ask(waiting.asked());
        assertEquals(accessReads() - before, 1, "The starter's is read again on their next request");
    }

    @Test(description = "redix-api #120 D8: a person is read on their first request, and a change to what they may do before it reads nothing",
            testName = "fd29ad49-7bc5-4ab7-9cb7-df6392a34e7a", priority = 4, groups = "UC-009")
    public void aPersonIsReadOnTheirFirstRequestAndAChangeToThemBeforeItReadsNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull NewPerson request = People.request().build();
        final @NotNull String id = given(Api.asAdmin()).body(request).post("/projects/" + project + "/users").then().statusCode(201).extract().as(View.class).id();
        ask(Api.asAdmin());
        final long beforeTick = accessReads();
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + id + "/permissions/seeItemReports").then().statusCode(200);
        assertEquals(accessReads() - beforeTick, 0, "A change to someone not signed in reads nobody's access");
        final long beforeSignIn = accessReads();
        final @NotNull Session session = People.signIn(request.getEmail());
        assertEquals(accessReads() - beforeSignIn, 1, "Their first request reads their access");
        ask(Api.as(session.accessToken()));
        assertEquals(accessReads() - beforeSignIn, 1, "Their next request reads it no more");
    }

    @Test(description = "redix-api #120 D8: a person who asked nothing for an access token's lifetime is let go, and read again on their next request; one who asked within it is not",
            testName = "1a45b3de-1023-47f0-8031-cea767e49725", priority = 5, groups = {"UC-009", "clock"})
    public void aPersonWhoAskedNothingForAnAccessTokensLifetimeIsReadAgainOnTheirNextRequest() {
        final @NotNull String project = Projects.approved();
        final @NotNull Session within = signedIn(project), idle = signedIn(project);
        final long beforeWithin = accessReads();
        ServerClock.whileAhead(Duration.ofMinutes(14), () -> renew(within).then().statusCode(200));
        assertEquals(accessReads() - beforeWithin, 0, "Asked within an access token's lifetime: still kept");
        final long beforeIdle = accessReads();
        ServerClock.whileAhead(Duration.ofMinutes(15).plusSeconds(5), () -> renew(idle).then().statusCode(200));
        assertEquals(accessReads() - beforeIdle, 1, "Asked nothing for an access token's lifetime: let go, and read again");
    }
}
