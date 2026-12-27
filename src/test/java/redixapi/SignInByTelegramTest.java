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
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Telegram;
import redix.support.Words;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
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

    /** Links user's Telegram to member's account: user shares member's number as their own, and the bot answers with a sign-in code, which is
     * the code (findings row 565). */
    private static @NotNull String link(final @NotNull Member member, final Telegram.@NotNull User user) {
        user.share(member.asTelegramGivesIt());
        final Telegram.@NotNull Sent sent = user.next();
        assertEquals(sent.text(), Words.of(user.language(), "signIn.codeMessage").replace("{0}", sent.code()));
        return sent.code();
    }

    /** Asks for the code of login in language. */
    private static @NotNull Response askForCode(final @NotNull String login, final @NotNull String language) {
        return given(Api.anonymous()).header("Accept-Language", language).body(AskRequest.builder().login(login).build()).post("/auth/sign-in-code");
    }

    /** The code the bot sent user once login's code was asked for. */
    private static @NotNull String codeSent(final Telegram.@NotNull User user, final @NotNull String login) {
        askForCode(login, user.language()).then().statusCode(202);
        return user.next().code();
    }

    @Test(description = "A linked mobile gets its code in Telegram in the language it was asked in", testName = "3e72f09d-ef91-4749-9ed3-62b5a1f078bd", priority = 1,
            groups = {Channels.TELEGRAM, "UC-002"})
    public void aLinkedMobileGetsItsCodeInTelegramInTheLanguageItWasAskedIn() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        link(member, user);
        askForCode(member.mobile(), "en").then().statusCode(202);
        final Telegram.@NotNull Sent sent = user.next();
        assertEquals(sent.text(), Words.of("en", "signIn.codeMessage").replace("{0}", sent.code()));
        People.finish(member.mobile(), sent.code()).then().statusCode(200).body("userId", equalTo(member.person().id()));
    }

    @Test(description = "The bot asks for the number with Telegram's own button in the sender's language", testName = "6d6a332b-ba3f-45f6-af9d-9080b77f4b67", priority = 2,
            groups = {Channels.TELEGRAM, "UC-002"})
    public void theBotAsksForTheNumberWithTelegramsOwnButtonInTheSendersLanguage() {
        final Telegram.@NotNull User user = Telegram.user("ar");
        user.write("/start");
        final Telegram.@NotNull Sent asked = user.next();
        assertEquals(asked.text(), Words.of("ar", "telegram.start"));
        assertTrue(asked.asksForTheNumber(), asked.buttons().toString());
    }

    @Test(description = "A number shared that is not the sharer's own links nothing", testName = "a45ce95a-ba94-43c8-aa9e-a4aada2850e7", priority = 3, groups = {Channels.TELEGRAM, "UC-002"})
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

    @Test(description = "A number no account holds links nothing", testName = "c520f90e-8e46-401f-bbaf-3fd7af3a513a", priority = 4, groups = {Channels.TELEGRAM, "UC-002"})
    public void aNumberNoAccountHoldsLinksNothing() {
        final Telegram.@NotNull User user = Telegram.user("en");
        user.share("9665" + People.tag());
        assertEquals(user.next().text(), Words.of("en", "signIn.noAccountForNumber"));
    }

    @Test(description = "A local and an international number are one mobile", testName = "4a8bcd79-d483-4b40-a7f7-cf1ec60477a4", priority = 5, groups = {Channels.TELEGRAM, "UC-002"})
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
            groups = {Channels.TELEGRAM, "UC-002"})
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
            groups = {Channels.TELEGRAM, "UC-002"})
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

    @Test(description = "An unknown mobile gets the same answer as a linked one", testName = "e6cac08b-81b0-4c38-b64e-0e7bdcc4007d", priority = 8, groups = {Channels.TELEGRAM, "UC-002"})
    public void anUnknownMobileGetsTheSameAnswerAsALinkedOne() {
        final @NotNull Member member = member();
        link(member, Telegram.user("en"));
        final @NotNull String linked = askForCode(member.mobile(), "en").then().statusCode(202).extract().asString();
        assertEquals(askForCode("05" + People.tag(), "en").then().statusCode(202).extract().asString(), linked);
    }

    @Test(description = "A mobile not linked yet is sent nothing, not even an email", testName = "b1ac9973-43aa-4fce-885f-b57f63a5ce90", priority = 9, groups = {Channels.TELEGRAM, "UC-002"})
    public void aMobileNotLinkedYetIsSentNothingNotEvenAnEmail() {
        final @NotNull Member member = member();
        final int before = Emails.codes();
        askForCode(member.mobile(), "en").then().statusCode(202);
        Emails.settle();
        assertEquals(Emails.codes(), before, "with Telegram on, a mobile's code went to an email");
    }

    @Test(description = "A number shared with the bot is answered with a sign-in code at once, which signs its account in", testName = "7c4cbc7b-403c-4156-9313-f39a42eccb04", priority = 12,
            groups = {Channels.TELEGRAM, "UC-002"})
    public void aNumberSharedIsAnsweredWithACodeThatSignsIn() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("ar");
        user.share(member.asTelegramGivesIt());
        final Telegram.@NotNull Sent sent = user.next();

        assertEquals(sent.text(), Words.of("ar", "signIn.codeMessage").replace("{0}", sent.code()));
        assertFalse(sent.asksForTheNumber(), "a linked chat is no longer asked for its number");
        People.finish(member.mobile(), sent.code()).then().statusCode(200).body("userId", equalTo(member.person().id()));
    }

    @Test(description = "A chat that sends /stop is unlinked: told so, asked for the number again, and sent no more codes", testName = "49f8bd4a-6b9d-4ab6-af06-f931c9aa4f2b", priority = 13,
            groups = {Channels.TELEGRAM, "UC-002"})
    public void aChatThatSendsStopIsUnlinkedAndGetsNoMoreCodes() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        link(member, user);
        user.write("/stop");
        final Telegram.@NotNull Sent stopped = user.next();

        assertEquals(stopped.text(), Words.of("en", "telegram.stopped"));
        assertTrue(stopped.asksForTheNumber(), "an unlinked chat is asked for its number again");
        askForCode(member.mobile(), "en").then().statusCode(202);
        assertTrue(user.sentNothing(), "an unlinked chat got a code");
    }

    @Test(description = "An email login still gets its code by email", testName = "16937f25-2907-40f8-82d1-f4c42f217769", priority = 10, groups = {Channels.TELEGRAM, "UC-002"})
    public void anEmailLoginStillGetsItsCodeByEmail() {
        final @NotNull Member member = member();
        assertEquals(People.signIn(member.person().email()).userId(), member.person().id());
    }

    @Test(description = "The bot's link opens REDIX's bot in Telegram", testName = "5b4ad41d-7e41-4626-a117-5f87cc911367", priority = 11, groups = {Channels.TELEGRAM, "UC-002"})
    public void theBotsLinkOpensRedixsBotInTelegram() {
        given(Api.anonymous()).redirects().follow(false).get("/auth/telegram").then().statusCode(302)
                .header("Location", "https://t.me/" + Channels.setting("Telegram__Bot"));
    }

    @Test(description = "A code sent before the account left its mobile signs nobody in", testName = "814d2451-944a-4c96-a351-a3a21dcc7cb6", priority = 14,
            groups = {Channels.TELEGRAM, "UC-002"})
    public void aCodeSentBeforeTheAccountLeftItsMobileSignsNobodyIn() {
        final @NotNull Member member = member();
        final Telegram.@NotNull User user = Telegram.user("en");
        link(member, user);
        final @NotNull String code = codeSent(user, member.mobile());
        given(member.person().asked()).body(Map.of("displayName", "Renamed", "mobile", "05" + People.tag())).put("/me").then().statusCode(204);
        refusedAs(People.finish(member.mobile(), code), 400, "codeWrong");
    }

    @Test(description = "A linked decider is told of an entry waiting in REDIX alone not in Telegram", testName = "e7446b1d-c282-4b48-b0db-94c476fae495", priority = 15,
            groups = {Channels.TELEGRAM, "UC-002"})
    public void aLinkedDeciderIsToldOfAnEntryWaitingInRedixAloneNotInTelegram() {
        final @NotNull NewPerson typed = People.request("approveEntries").build();
        final @NotNull String project = Projects.approved();
        final @NotNull Member decider = new Member(People.in(project, typed), typed.getMobile());
        final Telegram.@NotNull User user = Telegram.user("en");
        link(decider, user);
        Entries.waiting(project);
        assertTrue(user.sentNothing(), "an entry waiting for a decision reached Telegram");
    }
}
