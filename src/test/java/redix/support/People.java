// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import redix.model.auth.AskRequest;
import redix.model.auth.Session;
import redix.model.auth.SignInRequest;
import redix.model.users.NewPerson;
import redix.model.users.View;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;

/** The people a test signs in as: each made fresh in a project by its manager, the admin, so no test leans on another's login (UC-007). */
public final class People {
    /** The install every test signs in on, unless it is about installs (redix-api #190 D14). */
    public static final @NotNull String INSTALL = "api-automation";

    private People() {
    }

    /** A person made in a project, signed in. */
    public record Person(@NotNull String id, @NotNull String email, @NotNull String token) {
        /** A request as this person. */
        public @NotNull RequestSpecification asked() {
            return Api.as(token);
        }
    }

    /** Eight digits no other person of the run has, to make a name, an email and a mobile of. */
    public static @NotNull String tag() {
        return String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
    }

    /** A mobile as REDIX keeps it: a local 05XXXXXXXX in its international form, +9665XXXXXXXX (redix-api #215 R15, D12). */
    public static @NotNull String kept(final @NotNull String mobile) {
        return mobile.startsWith("05") ? "+966" + mobile.substring(1) : mobile;
    }

    /** The seven features every member holds, which the form adding a person ticks (redix-api #208 R5, Q3). */
    public static final @NotNull List<String> EVERY_MEMBER = List.of("seeSummary", "seeOthersEntries", "seeAccounts", "seeAccountHistory", "seeSuppliers",
            "seeContracts", "seeDocuments");

    /** A new person as the manager types them, holding ReadProject, what every member holds, and permissions: every field unique. */
    public static @NotNull NewPerson.NewPersonBuilder request(final @NotNull String... permissions) {
        return bareRequest(Stream.concat(EVERY_MEMBER.stream(), Stream.of(permissions)).toArray(String[]::new));
    }

    /** A new person as the manager types them, holding ReadProject and permissions alone, none of what every member holds: every field unique. */
    public static @NotNull NewPerson.NewPersonBuilder bareRequest(final @NotNull String... permissions) {
        final @NotNull String tag = tag();
        return NewPerson.builder().displayName("Person " + tag).mobile("05" + tag()).email("person" + tag + "@redix.test").permissions(List.of(permissions)).roleName("");
    }

    /**
     * What ticking tables for userId in projectId, when seen, or unticking them answers the admin, all in one request (findings row 280).
     */
    public static @NotNull Response seeTables(final @NotNull String projectId, final @NotNull String userId, final boolean seen, final @NotNull String... tableIds) {
        return given(Api.asAdmin()).body(Map.of("seen", seen, "tableIds", List.of(tableIds))).post("/projects/" + projectId + "/users/" + userId + "/tables");
    }

    /** A person made in projectId as request says, signed in. */
    public static @NotNull Person in(final @NotNull String projectId, final @NotNull NewPerson request) {
        final @NotNull String id = given(Api.asAdmin()).body(request).post("/projects/" + projectId + "/users").then().statusCode(201).extract().as(View.class).id();
        return new Person(id, request.getEmail(), signIn(request.getEmail()).accessToken());
    }

    /** A person in projectId holding ReadProject, what every member holds, and permissions, signed in. */
    public static @NotNull Person in(final @NotNull String projectId, final @NotNull String... permissions) {
        return in(projectId, request(permissions).build());
    }

    /** A person in projectId holding ReadProject and permissions alone, none of what every member holds, signed in (redix-api #208 R4). */
    public static @NotNull Person bare(final @NotNull String projectId, final @NotNull String... permissions) {
        return in(projectId, bareRequest(permissions).build());
    }

    /** Adds someone already in REDIX to projectId by their email, as the admin, whatever the API answers (UC-008). */
    public static @NotNull Response addExisting(final @NotNull String projectId, final @NotNull String email) {
        return given(Api.asAdmin()).body(Map.of("email", email, "permissions", EVERY_MEMBER)).post("/projects/" + projectId + "/users");
    }

    /** The admin, signed in on a device of their own. */
    public static @NotNull Session admin() {
        return signIn(Admin.email());
    }

    /** Asks for the code of login, as anyone may. */
    public static @NotNull Response askForCode(final @NotNull String login) {
        return given(Api.anonymous()).body(AskRequest.builder().login(login).build()).post("/auth/sign-in-code");
    }

    /** The code mailed to email once it is asked for, as its login. */
    public static @NotNull String codeFor(final @NotNull String email) {
        final @NotNull String last = Emails.last();
        askForCode(email).then().statusCode(202);
        return Emails.codeIn(Emails.next(email, last));
    }

    /** Signs login in with code on INSTALL, whatever the API answers. */
    public static @NotNull Response finish(final @NotNull String login, final @NotNull String code) {
        return finish(given(Api.anonymous()), login, code);
    }

    /** Signs login in with code on INSTALL through asked, whatever the API answers. */
    private static @NotNull Response finish(final @NotNull RequestSpecification asked, final @NotNull String login, final @NotNull String code) {
        return asked.body(SignInRequest.builder().login(login).install(INSTALL).code(code).build()).post("/auth/sign-in-code/finish");
    }

    /** Signs email in with the code mailed to it, making its account when none holds it (redix-api #190 R19). */
    public static @NotNull Session signIn(final @NotNull String email) {
        return finish(email, codeFor(email)).then().statusCode(200).extract().as(Session.class);
    }

    /** Signs person in again, asking in language: the language of their emails and messages from then on (UC-077 R5, R8); them, with the new session. */
    public static @NotNull Person signIn(final @NotNull Person person, final @NotNull String language) {
        final @NotNull String code = codeFor(person.email());
        final @NotNull Session session = finish(given(Api.anonymous()).header("Accept-Language", language), person.email(), code).then().statusCode(200).extract().as(Session.class);
        return new Person(person.id(), person.email(), session.accessToken());
    }
}
