// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class RegisterAProjectAndApproveItTest {
    private static @NotNull String uniqueName() {
        return "Registered " + UUID.randomUUID().toString().substring(0, 8);
    }

    private static @NotNull JsonPath listedTo(final @NotNull String token, final @NotNull String projectId) {
        return new JsonPath(given(Api.as(token)).get("/projects").then().statusCode(200).extract().asString()).setRootPath("find { it.id == '" + projectId + "' }");
    }

    @Test(description = "A newcomer signs in registers a project and manages it", testName = "1b177f9e-ae16-48cc-845c-457a6fcc5ee9", priority = 1)
    public void aNewcomerSignsInRegistersAProjectAndManagesIt() {
        final @NotNull Registered newcomer = Projects.newcomer();
        final @NotNull String project = Projects.start(newcomer.asked(), Projects.start(uniqueName(), List.of("A1", "B2")).build()).then().statusCode(201)
                .body("status", equalTo("pendingApproval")).extract().path("id");
        final @NotNull JsonPath listed = listedTo(newcomer.token(), project);
        assertEquals(listed.getString("status"), "pendingApproval");
        assertEquals(listed.getList("units.name"), List.of("A1", "B2"));
    }

    @Test(description = "A bad field creates nothing", testName = "515bb9d4-acf4-43af-8846-927b4b02aac6", priority = 2)
    public void aBadFieldCreatesNothing() {
        final @NotNull Registered newcomer = Projects.newcomer();
        Projects.start(newcomer.asked(), Projects.start(" ", List.of("A1")).build()).then().statusCode(400).body("code", equalTo("invalidName"));
        Projects.start(newcomer.asked(), Projects.start(uniqueName(), List.of("A1", " ")).build()).then().statusCode(400);
        given(newcomer.asked()).get("/projects").then().statusCode(200).body("size()", equalTo(0));
    }

    @Test(description = "The declared partners are kept in their order and a blank one creates nothing", testName = "36c90ba8-9feb-41bf-b78f-6994a12f7d5e", priority = 3)
    public void theDeclaredPartnersAreKeptInTheirOrderAndABlankOneCreatesNothing() {
        final @NotNull Registered newcomer = Projects.newcomer();
        final @NotNull String project = Projects.start(newcomer.asked(), Projects.start(uniqueName(), List.of("A1")).partners(List.of("Zaid", "Abdullah")).build()).then()
                .statusCode(201).extract().path("id");
        given(Api.asAdmin()).post("/projects/" + project + "/approve").then().statusCode(200);
        assertEquals(given(newcomer.asked()).get("/projects/" + project + "/partners").then().statusCode(200).extract().path("name"), List.of("Zaid", "Abdullah"));
        Projects.start(newcomer.asked(), Projects.start(uniqueName(), List.of("A1")).partners(List.of("Zaid", " ")).build()).then().statusCode(400).body("code", equalTo("invalidName"));
        given(newcomer.asked()).get("/projects").then().statusCode(200).body("size()", equalTo(1));
    }

    @Test(description = "Someone signed in registers with their own login", testName = "003fa9c0-4104-4571-9144-101184ce3a0d", priority = 4)
    public void someoneSignedInRegistersWithTheirOwnLogin() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String project = given(person.asked()).body(Map.of("name", uniqueName(), "startDate", LocalDate.now().toString(), "units", List.of("A1"), "partners", List.of()))
                .post("/projects").then().statusCode(201).extract().path("id");
        given(Api.asAdmin()).post("/projects/" + project + "/approve").then().statusCode(200);
        assertTrue(listedTo(person.token(), project).getList("permissions").contains("manageProject"));
    }

    @Test(description = "A waiting project gives no permission", testName = "91b3a644-bcd9-42f4-b47e-0a970b035b16", priority = 5)
    public void aWaitingProjectGivesNoPermission() {
        final @NotNull Registered waiting = Projects.waiting();
        assertEquals(listedTo(waiting.token(), waiting.id()).getList("permissions"), List.of());
        given(waiting.asked()).get("/projects/" + waiting.id() + "/accounts").then().statusCode(403);
        given(waiting.asked()).body(Map.of("name", "B2")).post("/projects/" + waiting.id() + "/units").then().statusCode(403);
    }

    @Test(description = "Only the admin approves", testName = "4a7e7bdd-29ba-45de-b2c7-e3669e45b896", priority = 6)
    public void onlyTheAdminApproves() {
        final @NotNull Registered waiting = Projects.waiting();
        given(waiting.asked()).post("/projects/" + waiting.id() + "/approve").then().statusCode(403);
        given(People.in(Projects.approved(), "manageProject").asked()).post("/projects/" + waiting.id() + "/approve").then().statusCode(403);
        given(Api.asAdmin()).post("/projects/" + waiting.id() + "/approve").then().statusCode(200);
    }

    @Test(description = "The admin sees what is needed to decide", testName = "9f406204-4ffb-4a1f-830d-2576c2b9f9c7", priority = 7)
    public void theAdminSeesWhatIsNeededToDecide() {
        final @NotNull Registered newcomer = Projects.newcomer();
        final @NotNull String name = uniqueName();
        final @NotNull String project = Projects.start(newcomer.asked(), Projects.start(name, List.of("A1", "B2")).description("Four villas").build()).then().statusCode(201)
                .extract().path("id");
        final @NotNull JsonPath waiting = new JsonPath(given(Api.asAdmin()).get("/projects/registered").then().statusCode(200).extract().asString())
                .setRootPath("find { it.id == '" + project + "' }");
        assertEquals(waiting.getString("name"), name);
        assertTrue(waiting.getString("managerName").startsWith("Manager "), waiting.getString("managerName"));
        assertEquals(waiting.getString("managerEmail"), newcomer.email());
        assertTrue(waiting.getString("managerMobile").startsWith("05"), waiting.getString("managerMobile"));
        assertEquals(waiting.getList("units"), List.of("A1", "B2"));
        assertEquals(waiting.getString("description"), "Four villas");
        given(People.in(Projects.approved(), "manageProject").asked()).get("/projects/registered").then().statusCode(403);
    }

    @Test(description = "The admin sees nothing inside a project", testName = "9f517241-d3d2-4d6b-b0c5-d711007991c5", priority = 8)
    public void theAdminSeesNothingInsideAProject() {
        final @NotNull Registered registered = Projects.registered();
        given(Api.asAdmin()).get("/projects/" + registered.id() + "/accounts").then().statusCode(403);
        given(Api.asAdmin()).get("/projects/" + registered.id() + "/entries").then().statusCode(403);
        assertTrue(given(Api.asAdmin()).get("/projects").then().extract().jsonPath().getList("findAll { it.id == '" + registered.id() + "' }").isEmpty());
    }

    @Test(description = "A rejection says why", testName = "0dac4d94-0960-4e83-b6ce-812c789bdaa3", priority = 9)
    public void aRejectionSaysWhy() {
        final @NotNull Registered waiting = Projects.waiting();
        final @NotNull String project = waiting.id();
        given(Api.asAdmin()).body(Map.of("reason", " ")).post("/projects/" + project + "/reject").then().statusCode(400).body("code", equalTo("reasonRequired"));
        given(Api.asAdmin()).body(Map.of("reason", "x".repeat(501))).post("/projects/" + project + "/reject").then().statusCode(400).body("code", equalTo("invalidReason"));
        given(Api.asAdmin()).body(Map.of("reason", "No land deed attached")).post("/projects/" + project + "/reject").then().statusCode(200);
        final @NotNull JsonPath listed = listedTo(waiting.token(), project);
        assertEquals(listed.getString("status"), "rejected");
        assertEquals(listed.getString("rejectionReason"), "No land deed attached");
    }

    @Test(description = "A project is decided once", testName = "3a3a6d50-9099-4b79-91c1-10bc1e5739d7", priority = 10)
    public void aProjectIsDecidedOnce() {
        final @NotNull String approved = Projects.registered().id();
        given(Api.asAdmin()).post("/projects/" + approved + "/approve").then().statusCode(409).body("code", equalTo("notPending"));
        given(Api.asAdmin()).body(Map.of("reason", "Too late")).post("/projects/" + approved + "/reject").then().statusCode(409).body("code", equalTo("notPending"));
        final @NotNull String rejected = Projects.pending();
        given(Api.asAdmin()).body(Map.of("reason", "No deed")).post("/projects/" + rejected + "/reject").then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + rejected + "/approve").then().statusCode(409).body("code", equalTo("notPending"));
    }

    @Test(description = "A manager cannot take over the admin", testName = "3fe20ad8-a60c-437d-b4a3-f70992ff6a45", priority = 11)
    public void aManagerCannotTakeOverTheAdmin() {
        final @NotNull Registered registered = Projects.registered();
        final @NotNull String adminId = People.admin().userId();
        given(registered.asked()).body(Map.of("displayName", "Taken", "mobile", "", "email", "taken@redix.test")).put("/users/" + adminId).then().statusCode(403);
        given(registered.asked()).body(Map.of("email", System.getenv("REDIX_ADMIN_EMAIL"))).post("/projects/" + registered.id() + "/users").then().statusCode(409)
                .body("code", equalTo("adminNotAdded"));
    }

    @Test(description = "Every decision is in the history", testName = "199dd480-1a67-49ae-bf03-f94eb06dd4f8", priority = 12)
    public void everyDecisionIsInTheHistory() {
        final @NotNull Registered registered = Projects.registered();
        final @NotNull List<String> said = History.said(registered.asked(), registered.id(), "?area=project");
        assertTrue(said.stream().anyMatch(line -> line.startsWith("registered project ")), said.toString());
        assertTrue(said.stream().anyMatch(line -> line.startsWith("approved project ")), said.toString());
    }

    @Test(description = "With no session nobody registers", testName = "1e2e9d35-779b-40f2-af72-d4f6ee6cc10b", priority = 13)
    public void withNoSessionNobodyRegisters() {
        Projects.start(Api.anonymous(), Projects.start(uniqueName(), List.of("A1")).build()).then().statusCode(401);
    }
}
