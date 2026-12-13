// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.auth.AskRequest;
import redix.model.users.NewPerson;
import redix.support.Api;
import redix.support.Channels;
import redix.support.Emails;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Telegram;
import redix.support.Words;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/** A mobile's sign-in code sent by REDIX's Telegram bot (redix-api #215 R1, R8, R14 to R18), run where dev has its bot: -Channels telegram or both. */
public class SignInByTelegramTest {
    /** A person in a project with a mobile of their own, typed in its local form, 05XXXXXXXX. */
    private record Member(@NotNull Person person, @NotNull String mobile) {
        /** Their mobile as Telegram gives it: international, without its plus. */
        @NotNull String asTelegramGivesIt() {
            return People.kept(mobile).substring(1);
        }
    }

    private static @NotNull Member member() {
        final @NotNull NewPerson typed = People.request().build();
        return new Member(People.in(Projects.approved(), typed), typed.getMobile());
    }

    /** Links user's Telegram to member's account: user shares member's number as their own, and the bot says it is linked. */
    private static void link(final @NotNull Member member, final Telegram.@NotNull User user) {
        user.share(member.asTelegramGivesIt());
        assertEquals(user.next().text(), Words.of(user.language(), "telegram.linked"));
    }

    /** Asks for the code of login in language. */
    private static @NotNull Response askForCode(final @NotNull String login, final @NotNull String language) {
        return given(Api.anonymous()).header("Accept-Language", language).body(AskRequest.builder().login(login).build()).post("/auth/email-code");
    }

    /** The code the bot sent user once login's code was asked for. */
    private static @NotNull String codeSent(final Telegram.@NotNull User user, final @NotNull String login) {
        askForCode(login, user.language()).then().statusCode(202);
        return Emails.codeIn(user.next().text());
    }

    @Test(description = "A linked mobile gets its code in Telegram in the language it was asked in", testName = "3e72f09d-ef91-4749-9ed3-62b5a1f078bd", priority = 1,
            groups = {Channels.TELEGRAM, Channels.BOTH})
    public void aLinkedMobileGetsItsCodeInTelegramInTheLanguageItWasAskedIn() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        link(member, user);
        askForCode(member.mobile(), "en").then().statusCode(202);
        final @NotNull String sent = user.next().text();
        final @NotNull String code = Emails.codeIn(sent);
        assertEquals(sent, Words.of("en", "signIn.codeMessage").replace("{0}", code));
        People.finish(member.mobile(), code).then().statusCode(200).body("userId", equalTo(member.person().id()));
    }

    @Test(description = "The bot asks for the number with Telegram's own button in the sender's language", testName = "6d6a332b-ba3f-45f6-af9d-9080b77f4b67", priority = 2,
            groups = {Channels.TELEGRAM, Channels.BOTH})
    public void theBotAsksForTheNumberWithTelegramsOwnButtonInTheSendersLanguage() {
        final Telegram.@NotNull User user = Telegram.user("ar");
        user.write("/start");
        final Telegram.@NotNull Sent asked = user.next();
        assertEquals(asked.text(), Words.of("ar", "telegram.start"));
        assertTrue(asked.asksForTheNumber(), asked.buttons().toString());
    }

    @Test(description = "A number shared that is not the sharer's own links nothing", testName = "a45ce95a-ba94-43c8-aa9e-a4aada2850e7", priority = 3, groups = {Channels.TELEGRAM, Channels.BOTH})
    public void aNumberSharedThatIsNotTheSharersOwnLinksNothing() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        user.shareSomeoneElses(member.asTelegramGivesIt());
        final Telegram.@NotNull Sent refused = user.next();
        assertEquals(refused.text(), Words.of("en", "telegram.shareYourOwn"));
        assertTrue(refused.asksForTheNumber(), refused.buttons().toString());
        askForCode(member.mobile(), "en").then().statusCode(202);
        assertTrue(user.sentNothing(), "a contact that is not the sharer's own linked their chat");
    }

    @Test(description = "A number no account holds links nothing", testName = "c520f90e-8e46-401f-bbaf-3fd7af3a513a", priority = 4, groups = {Channels.TELEGRAM, Channels.BOTH})
    public void aNumberNoAccountHoldsLinksNothing() {
        final Telegram.@NotNull User user = Telegram.user("en");
        user.share("9665" + People.tag());
        assertEquals(user.next().text(), Words.of("en", "signIn.noAccountForNumber"));
    }

    @Test(description = "A local and an international number are one mobile", testName = "4a8bcd79-d483-4b40-a7f7-cf1ec60477a4", priority = 5, groups = {Channels.TELEGRAM, Channels.BOTH})
    public void aLocalAndAnInternationalNumberAreOneMobile() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        link(member, user);
        final @NotNull String code = codeSent(user, People.kept(member.mobile()));
        People.finish(member.mobile(), code).then().statusCode(200).body("userId", equalTo(member.person().id())).body("mobile", equalTo(People.kept(member.mobile())));
        refusedAs(given(Api.asAdmin()).body(People.request().mobile(People.kept(member.mobile())).build()).post("/projects/" + Projects.approved() + "/users"), 409,
                "mobileTaken");
    }

    @Test(description = "Changing the mobile ends the Telegram link and keeping it keeps the link", testName = "cace6585-efb8-47be-9ba4-18c61001a425", priority = 6,
            groups = {Channels.TELEGRAM, Channels.BOTH})
    public void changingTheMobileEndsTheTelegramLinkAndKeepingItKeepsTheLink() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        link(member, user);
        given(member.person().asked()).body(Map.of("displayName", "Renamed", "mobile", member.mobile())).put("/me").then().statusCode(204);
        People.finish(member.mobile(), codeSent(user, member.mobile())).then().statusCode(200);
        final @NotNull String changed = "05" + People.tag();
        given(member.person().asked()).body(Map.of("displayName", "Renamed", "mobile", changed)).put("/me").then().statusCode(204);
        askForCode(changed, "en").then().statusCode(202);
        assertTrue(user.sentNothing(), "the old number's Telegram got the new number's code");
    }

    @Test(description = "A Telegram code works once and a new one ends the one before", testName = "e792917c-247c-495e-9dc4-01404790c46a", priority = 7,
            groups = {Channels.TELEGRAM, Channels.BOTH})
    public void aTelegramCodeWorksOnceAndANewOneEndsTheOneBefore() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        link(member, user);
        final @NotNull String first = codeSent(user, member.mobile());
        final @NotNull String second = codeSent(user, member.mobile());
        if (!first.equals(second)) {
            refusedAs(People.finish(member.mobile(), first), 400, "codeWrong");
        }
        People.finish(member.mobile(), second).then().statusCode(200);
        refusedAs(People.finish(member.mobile(), second), 400, "codeWrong");
    }

    @Test(description = "An unknown mobile gets the same answer as a linked one", testName = "e6cac08b-81b0-4c38-b64e-0e7bdcc4007d", priority = 8, groups = {Channels.TELEGRAM, Channels.BOTH})
    public void anUnknownMobileGetsTheSameAnswerAsALinkedOne() {
        final @NotNull Member member = member();
        link(member, Telegram.user("en"));
        final @NotNull String linked = askForCode(member.mobile(), "en").then().statusCode(202).extract().asString();
        assertEquals(askForCode("05" + People.tag(), "en").then().statusCode(202).extract().asString(), linked);
    }

    @Test(description = "A mobile not linked yet is sent nothing, not even an email", testName = "b1ac9973-43aa-4fce-885f-b57f63a5ce90", priority = 9, groups = {Channels.TELEGRAM, Channels.BOTH})
    public void aMobileNotLinkedYetIsSentNothingNotEvenAnEmail() {
        final @NotNull Member member = member();
        final int before = Emails.total();
        askForCode(member.mobile(), "en").then().statusCode(202);
        Emails.settle();
        assertEquals(Emails.total(), before, "with Telegram on, a mobile's code went to an email");
    }

    @Test(description = "An email login still gets its code by email", testName = "16937f25-2907-40f8-82d1-f4c42f217769", priority = 10, groups = {Channels.TELEGRAM, Channels.BOTH})
    public void anEmailLoginStillGetsItsCodeByEmail() {
        final @NotNull Member member = member();
        assertEquals(People.signIn(member.person().email()).userId(), member.person().id());
    }

    @Test(description = "The bot's link opens REDIX's bot in Telegram", testName = "5b4ad41d-7e41-4626-a117-5f87cc911367", priority = 11, groups = {Channels.TELEGRAM, Channels.BOTH})
    public void theBotsLinkOpensRedixsBotInTelegram() {
        given(Api.anonymous()).redirects().follow(false).get("/auth/telegram").then().statusCode(302)
                .header("Location", "https://t.me/" + Channels.setting("Telegram__Bot"));
    }
}
