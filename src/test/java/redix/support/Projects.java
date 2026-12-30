// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import redix.model.auth.Session;
import redix.model.projects.Start;
import redix.model.projects.View;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static io.restassured.RestAssured.given;

/** The projects a test works in: each its own, so no test sees another's rows. */
public final class Projects {
    private Projects() {
    }

    /** The payment methods every test's project is given after its approval, which its entries pay with: a project starts with none
     *  (redix-api #193 R12). */
    public static final @NotNull List<String> PAYMENT_METHODS = List.of("شبكة", "تحويل", "كاش");

    /** A project the admin made and approved, with one unit, the tables of projectfiles/tables.json and PAYMENT_METHODS; the admin manages it. */
    public static @NotNull String approved() {
        return approvedFrom(today());
    }

    /** A project as approved() makes it, whose first day is first: its money may be dated from that day to its today (BR-12). */
    public static @NotNull String approvedFrom(final @NotNull LocalDate first) {
        final @NotNull String id = startedFrom(first);
        Structure.importTables(id, Api.asAdmin());
        givePaymentMethods(id, Api::asAdmin);
        return id;
    }

    /** A project the admin made and approved, holding what a new project does: the four fixed columns, the movement type and no item (redix-api #193 R34, #196 R7). */
    public static @NotNull String started() {
        return startedFrom(today());
    }

    private static @NotNull String startedFrom(final @NotNull LocalDate first) {
        final @NotNull String id = start(Api.asAdmin(), start(name(), List.of("A1")).startDate(first.toString()).build()).then().statusCode(201).extract().as(View.class).id();
        approve(id);
        return id;
    }

    /** Approves the waiting project as the admin. */
    public static void approve(final @NotNull String projectId) {
        given(Api.asAdmin()).post("/projects/" + projectId + "/approve").then().statusCode(200);
    }

    /** Closes the project as the admin: it is finished, and nothing in it changes again (UC-006). */
    public static void close(final @NotNull String projectId) {
        given(Api.asAdmin()).post("/projects/" + projectId + "/close").then().statusCode(200);
    }

    /** The query of the quarter today is in, from its first day to its last, as the VAT statement reads a period (UC-056). */
    public static @NotNull String quarter() {
        final @NotNull LocalDate first = today().withDayOfMonth(1).withMonth((today().getMonthValue() - 1) / 3 * 3 + 1);
        return "?from=" + first + "&to=" + first.plusMonths(3).minusDays(1);
    }

    /** Today in a project's time zone, Riyadh's unless it names another: the last day its money may be dated (BR-12, redix-app #107). */
    public static @NotNull LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Riyadh"));
    }

    /** Adds PAYMENT_METHODS to the project id, each asked as asked gives. */
    private static void givePaymentMethods(final @NotNull String id, final @NotNull Supplier<RequestSpecification> asked) {
        for (final @NotNull String name : PAYMENT_METHODS) {
            given(asked.get()).body(Map.of("name", name)).post("/projects/" + id + "/payment-methods").then().statusCode(200);
        }
    }

    /** A project someone whose first code made their account started, and the admin approved; they manage it alone (UC-066, redix-api #190 R19). */
    public record Registered(@NotNull String id, @NotNull String userId, @NotNull String email, @NotNull String token) {
        /** A request as the one who started it. */
        public @NotNull RequestSpecification asked() {
            return Api.as(token);
        }
    }

    /** Someone with an account of their own and no project: their first code made it, and they gave their name and mobile. */
    public static @NotNull Registered newcomer() {
        final @NotNull String tag = People.tag();
        final @NotNull Session session = People.signIn("manager" + tag + "@redix.test");
        given(Api.as(session.accessToken())).body(Map.of("displayName", "Manager " + tag, "mobile", "05" + tag)).put("/me").then().statusCode(204);
        return new Registered("", session.userId(), session.email(), session.accessToken());
    }

    /** A project as someone starts it, named name with units, its start today. */
    public static @NotNull Start.StartBuilder start(final @NotNull String name, final @NotNull List<String> units) {
        return Start.builder().name(name).startDate(today().toString()).units(units).description("");
    }

    /** Starts a project as asked, whatever the API answers. */
    public static @NotNull Response start(final @NotNull RequestSpecification asked, final @NotNull Start project) {
        return given(asked).body(project).post("/projects");
    }

    /** A project a newcomer started with one unit, still waiting for the admin. */
    public static @NotNull Registered waiting() {
        final @NotNull Registered person = newcomer();
        final @NotNull String id = start(person.asked(), start(name(), List.of("A1")).build()).then().statusCode(201).extract().as(View.class).id();
        return new Registered(id, person.userId(), person.email(), person.token());
    }

    /** The project id as the admin's list of projects waiting for a decision shows it, read a page at a time until it shows, each page after the last
     *  project read (UC-066, redix-api #235 D2); empty when it never does. */
    public static @NotNull Map<String, Object> waitingRow(final @NotNull String id) {
        for (List<Map<String, Object>> page = waitingPage(""); !page.isEmpty(); page = waitingPage("?before=" + page.getLast().get("id"))) {
            for (final @NotNull Map<String, Object> project : page) {
                if (project.get("id").equals(id)) {
                    return project;
                }
            }
        }
        return Map.of();
    }

    private static @NotNull List<Map<String, Object>> waitingPage(final @NotNull String query) {
        return given(Api.asAdmin()).get("/projects/registered" + query).then().statusCode(200).extract().jsonPath().getList("$");
    }

    /** A project a newcomer started with one unit, approved, and given the tables of projectfiles/tables.json and PAYMENT_METHODS. */
    public static @NotNull Registered registered() {
        final @NotNull Registered registered = waiting();
        approve(registered.id());
        Structure.importTables(registered.id(), registered.asked());
        givePaymentMethods(registered.id(), registered::asked);
        return registered;
    }

    /** A project the admin made, still waiting for approval. */
    public static @NotNull String pending() {
        return start(Api.asAdmin(), start(name(), List.of("A1")).build()).then().statusCode(201).extract().as(View.class).id();
    }

    private static @NotNull String name() {
        return "Project " + UUID.randomUUID().toString().substring(0, 8);
    }
}
