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

    /** A project the admin made and approved, with one unit, its partners, the tables of projectfiles/tables.json and PAYMENT_METHODS; the admin manages it. */
    public static @NotNull String approved(final @NotNull String... partners) {
        final @NotNull String id = started(partners);
        Structure.importTables(id, Api.asAdmin());
        givePaymentMethods(id, Api::asAdmin);
        return id;
    }

    /** A project the admin made and approved, holding its partners and what a new project does: رأس المال alone (redix-api #193 R12). */
    public static @NotNull String started(final @NotNull String... partners) {
        final @NotNull String id = start(Api.asAdmin(), start(name(), List.of("A1")).partners(List.of(partners)).build()).then().statusCode(201).extract().as(View.class).id();
        given(Api.asAdmin()).post("/projects/" + id + "/approve").then().statusCode(200);
        return id;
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
        return Start.builder().name(name).startDate(LocalDate.now().toString()).units(units).description("").partners(List.of());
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

    /** A project a newcomer started with one unit, approved, and given the tables of projectfiles/tables.json and PAYMENT_METHODS. */
    public static @NotNull Registered registered() {
        final @NotNull Registered registered = waiting();
        given(Api.asAdmin()).post("/projects/" + registered.id() + "/approve").then().statusCode(200);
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
