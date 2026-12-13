// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.users.NewPerson;
import redix.support.Api;
import redix.support.Channels;
import redix.support.Emails;
import redix.support.Meta;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Words;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/** A mobile's sign-in code brought back by WhatsApp once the person writes to REDIX's number (redix-api #215 R2, R8, R13, D2, D6, D13), run where dev has
 * its number: -Channels whatsApp or both. */
public class SignInByWhatsAppTest {
    /** A person in a project with a mobile of their own, typed in its local form, 05XXXXXXXX. */
    private record Member(@NotNull Person person, @NotNull String mobile) {
        /** Their mobile as WhatsApp gives it: international, without its plus. */
        @NotNull String asWhatsAppGivesIt() {
            return People.kept(mobile).substring(1);
        }
    }

    private static @NotNull Member member() {
        final @NotNull NewPerson typed = People.request().build();
        return new Member(People.in(Projects.approved(), typed), typed.getMobile());
    }

    /** The reply REDIX sends for key, in Arabic and then English, code filled in (D9). */
    private static @NotNull String replyOf(final @NotNull String key, final @NotNull String code) {
        return Words.of("ar", key).replace("{0}", code) + "\n\n" + Words.of("en", key).replace("{0}", code);
    }

    /** The code REDIX replied once number wrote to it. */
    private static @NotNull String codeReplied(final @NotNull String number) {
        Meta.write(number).then().statusCode(200);
        return Emails.codeIn(Meta.reply(number));
    }

    @Test(description = "A message from the mobile gets its code back in Arabic and English", testName = "11a187f4-ef09-4275-9d9c-bf025c0fde35", priority = 1,
            groups = {Channels.WHATSAPP, Channels.BOTH})
    public void aMessageFromTheMobileGetsItsCodeBackInArabicAndEnglish() {
        final @NotNull Member member = member();
        Meta.write(member.asWhatsAppGivesIt()).then().statusCode(200);
        final @NotNull String reply = Meta.reply(member.asWhatsAppGivesIt());
        final @NotNull String code = Emails.codeIn(reply);
        assertEquals(reply, replyOf("signIn.codeMessage", code));
        People.finish(member.mobile(), code).then().statusCode(200).body("userId", equalTo(member.person().id()));
    }

    @Test(description = "A message without Meta's signature gets no code", testName = "1e5f9a91-30f3-421a-a885-525e6ec38cf2", priority = 2, groups = {Channels.WHATSAPP, Channels.BOTH})
    public void aMessageWithoutMetasSignatureGetsNoCode() {
        final @NotNull Member member = member();
        final @NotNull String body = Meta.messageFrom(member.asWhatsAppGivesIt());
        Meta.post(body, "").then().statusCode(401);
        Meta.post(body, Meta.signatureOf(body, "not-the-app-secret")).then().statusCode(401);
        assertTrue(Meta.repliedNothing(member.asWhatsAppGivesIt()), "an unsigned message got a reply");
    }

    @Test(description = "A number no account holds gets no code", testName = "6e23c035-e51c-4291-80d3-6cc95f9866ea", priority = 3, groups = {Channels.WHATSAPP, Channels.BOTH})
    public void aNumberNoAccountHoldsGetsNoCode() {
        final @NotNull String number = "9665" + People.tag();
        Meta.write(number).then().statusCode(200);
        assertEquals(Meta.reply(number), replyOf("signIn.noAccountForNumber", ""));
    }

    @Test(description = "Meta confirms the address with REDIX's verify token only", testName = "4d37dff2-54d6-417f-a415-5fd8bcbaa3f6", priority = 4, groups = {Channels.WHATSAPP, Channels.BOTH})
    public void metaConfirmsTheAddressWithRedixsVerifyTokenOnly() {
        final @NotNull String token = Channels.setting("WhatsApp__VerifyToken");
        given().baseUri(Api.WEB).queryParam("hub.mode", "subscribe").queryParam("hub.verify_token", token).queryParam("hub.challenge", "1158201444")
                .get("/whatsapp").then().statusCode(200).body(equalTo("1158201444"));
        given().baseUri(Api.WEB).queryParam("hub.mode", "subscribe").queryParam("hub.verify_token", "another").queryParam("hub.challenge", "1158201444")
                .get("/whatsapp").then().statusCode(403);
        given().baseUri(Api.WEB).queryParam("hub.mode", "unsubscribe").queryParam("hub.verify_token", token).queryParam("hub.challenge", "1158201444")
                .get("/whatsapp").then().statusCode(403);
    }

    @Test(description = "The WhatsApp link opens a chat with REDIX's number and the message written in the language asked", testName = "b5542213-9f15-4775-9848-b6f0776c7602", priority = 5,
            groups = {Channels.WHATSAPP, Channels.BOTH})
    public void theWhatsAppLinkOpensAChatWithRedixsNumberAndTheMessageWrittenInTheLanguageAsked() {
        final @NotNull String chat = "https://wa.me/" + Channels.setting("WhatsApp__Number").substring(1) + "?text=";
        for (final @NotNull String language : new String[] {"en", "ar"}) {
            given(Api.anonymous()).redirects().follow(false).queryParam("language", language).get("/auth/whatsapp").then().statusCode(302)
                    .header("Location", chat + URLEncoder.encode(Words.of(language, "signIn.whatsAppMessage"), StandardCharsets.UTF_8));
        }
    }

    @Test(description = "A WhatsApp code works once and a new message ends the one before", testName = "edd06346-393a-411e-97de-d815fb26e6d7", priority = 6,
            groups = {Channels.WHATSAPP, Channels.BOTH})
    public void aWhatsAppCodeWorksOnceAndANewMessageEndsTheOneBefore() {
        final @NotNull Member member = member();
        final @NotNull String first = codeReplied(member.asWhatsAppGivesIt());
        final @NotNull String second = codeReplied(member.asWhatsAppGivesIt());
        if (!first.equals(second)) {
            refusedAs(People.finish(member.mobile(), first), 400, "codeWrong");
        }
        People.finish(member.mobile(), second).then().statusCode(200);
        refusedAs(People.finish(member.mobile(), second), 400, "codeWrong");
    }
}
