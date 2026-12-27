// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.auth.SignInRequest;
import redix.model.users.NewPerson;
import redix.support.Api;
import redix.support.Channels;
import redix.support.Emails;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Telegram;
import redix.support.Words;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/**
 * The welcome to a project on Telegram, beside its email (redix-api #219 R2, R5, R7, R8, R13): to a person whose Telegram is linked, in the
 * language they last signed in with, with the web's button and a button for each store dev gives, Google Play alone. Run where dev has its bot,
 * -Channels telegram, and without it, -Channels none.
 */
public class WelcomeOnTelegramTest {
    private static final @NotNull ObjectMapper JSON = new ObjectMapper();

    /** A person in a project of their own, whose Telegram user links by sharing the person's number as Telegram gives it. */
    private static @NotNull Person linked(final Telegram.@NotNull User user) {
        final @NotNull NewPerson typed = People.request().build();
        final @NotNull Person person = People.in(Projects.approved(), typed);
        user.share(People.kept(typed.getMobile()).substring(1));
        user.next();
        return person;
    }

    /** The welcome person was told about projectId, as GET /notifications answers it. */
    private static @NotNull Map<String, Object> welcomeTo(final @NotNull Person person, final @NotNull String projectId) {
        return given(person.asked()).get("/notifications").then().statusCode(200).extract().jsonPath()
                .getMap("find { it.kind == 'addedToProject' && it.projectId == '" + projectId + "' }");
    }

    /** Signs person in again, asking in language: their messages' language from then on (R8). */
    private static @NotNull Person signedInIn(final @NotNull Person person, final @NotNull String language) {
        final @NotNull String code = People.codeFor(person.email());
        final @NotNull String token = given(Api.anonymous()).header("Accept-Language", language)
                .body(SignInRequest.builder().login(person.email()).install(People.INSTALL).code(code).build()).post("/auth/sign-in-code/finish")
                .then().statusCode(200).extract().path("accessToken");
        return new Person(person.id(), person.email(), token);
    }

    /** The rows of buttons under a message, each button its words and its link. */
    private static @NotNull List<List<Map<String, Object>>> rowsOf(final Telegram.@NotNull Sent sent) {
        return JSON.convertValue(sent.buttons().get("inline_keyboard"), new TypeReference<>() {});
    }

    @Test(description = "UC-077 R8: a person whose Telegram is linked gets the welcome there too, naming the project, with the web's button and Google Play's", testName = "76f696ef-2d64-49f3-81f7-fb779f6a33ca", priority = 1,
            groups = {Channels.TELEGRAM, "UC-077"})
    public void aPersonWithALinkedTelegramGetsTheWelcomeThere() {
        final Telegram.@NotNull User user = Telegram.user("ar");
        final @NotNull Person person = linked(user);
        final @NotNull String project = Projects.approved();
        People.addExisting(project, person.email()).then().statusCode(201);
        final Telegram.@NotNull Sent sent = user.next();

        final @NotNull Map<String, Object> told = welcomeTo(person, project);
        assertEquals(sent.text(), Words.of("ar", "notifications.addedToProjectTelegram").replace("{0}", String.valueOf(told.get("projectName"))) + "\n"
                + Words.of("ar", "notifications.buttonsBelow"));
        final @NotNull List<List<Map<String, Object>>> rows = rowsOf(sent);
        assertEquals(rows.size(), 2, String.valueOf(rows));
        assertEquals(rows.getFirst().getFirst().get("text"), Words.of("ar", "notifications.openOnWeb"));
        assertTrue(String.valueOf(rows.getFirst().getFirst().get("url")).endsWith("/notification/" + told.get("id") + "/open"), String.valueOf(rows));
        assertEquals(rows.get(1).size(), 1, "dev gives Google Play alone, so the iPhone's and Huawei's buttons are left out: " + rows);
        assertEquals(rows.get(1).getFirst().get("text"), Words.of("ar", "notifications.androidApp"));
        assertTrue(String.valueOf(rows.get(1).getFirst().get("url")).startsWith("https://play.google.com/"), String.valueOf(rows));
    }

    @Test(description = "UC-077 R8: the welcome on Telegram is in the language its person last signed in with", testName = "ad4331a0-ca8a-4f93-a51a-59f1e8dcba49", priority = 2,
            groups = {Channels.TELEGRAM, "UC-077"})
    public void theMessageIsInThePersonsLanguage() {
        final Telegram.@NotNull User user = Telegram.user("ar");
        final @NotNull Person person = signedInIn(linked(user), "en");
        final @NotNull String project = Projects.approved();
        People.addExisting(project, person.email()).then().statusCode(201);
        final Telegram.@NotNull Sent sent = user.next();

        assertEquals(sent.text(), Words.of("en", "notifications.addedToProjectTelegram").replace("{0}", String.valueOf(welcomeTo(person, project).get("projectName")))
                + "\n" + Words.of("en", "notifications.buttonsBelow"));
        assertEquals(rowsOf(sent).getFirst().getFirst().get("text"), Words.of("en", "notifications.openOnWeb"));
    }

    @Test(description = "UC-077 R1: a New user refused sends nothing on Telegram", testName = "0d4fd07b-5a1c-4f67-b4b1-8cc3426563f0", priority = 3, groups = {Channels.TELEGRAM, "UC-077"})
    public void aRefusedNewUserSendsNothing() {
        final Telegram.@NotNull User user = Telegram.user("ar");
        final @NotNull Person person = linked(user);
        final @NotNull String project = Projects.approved();
        People.addExisting(project, person.email()).then().statusCode(201);
        user.next();

        refusedAs(People.addExisting(project, person.email()), 409, "alreadyInProject");
        assertTrue(user.sentNothing(), "a refused New user wrote nothing");
    }

    @Test(description = "UC-077 R9: an instance without the bot still mails the welcome", testName = "faedba2c-7fac-42af-ad1d-5e15eb71f614", priority = 4, groups = {Channels.NONE, "UC-077"})
    public void anInstanceWithoutTheBotSendsTheEmailAlone() {
        final @NotNull NewPerson typed = People.request().build();
        final @NotNull String last = Emails.last();
        given(Api.asAdmin()).body(typed).post("/projects/" + Projects.approved() + "/users").then().statusCode(201);

        assertEquals(Emails.templateOf(Emails.nextNotice(typed.getEmail(), last)), "welcome-ar");
    }
}
