// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.users.NewPerson;
import redix.support.Api;
import redix.support.Channels;
import redix.support.Emails;
import redix.support.People;
import redix.support.Projects;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

/** Which way a mobile's code goes in each of the two runs, Telegram on or off, and WhatsApp, which no run has (redix-api #215 R3, R4, R17, D3, D11). */
public class ChannelsTest {
    @Test(description = "Config says whether Telegram is on and names no WhatsApp", testName = "0f77c012-3959-439b-b264-643251aed574", priority = 1,
            groups = {Channels.TELEGRAM, Channels.NONE, "UC-002"})
    public void configSaysWhetherTelegramIsOnAndNamesNoWhatsApp() {
        given(Api.anonymous()).get("/config").then().statusCode(200).body("telegramSignIn", equalTo(Channels.telegram() ? "1" : "0"))
                .body("$", not(hasKey("whatsAppSignIn")));
    }

    @Test(description = "Without Telegram a mobile's code goes to its account's email", testName = "7e63de76-ba53-4bc5-a382-c19c02fd92eb", priority = 2,
            groups = {Channels.NONE, "UC-002"})
    public void withoutTelegramAMobilesCodeGoesToItsAccountsEmail() {
        final @NotNull NewPerson typed = People.request().build();
        final @NotNull String id = People.in(Projects.approved(), typed).id();
        final @NotNull String last = Emails.last();
        People.askForCode(typed.getMobile()).then().statusCode(202);
        final @NotNull String code = Emails.codeIn(Emails.next(typed.getEmail(), last));
        People.finish(typed.getMobile(), code).then().statusCode(200).body("userId", equalTo(id));
    }

    @Test(description = "Without Telegram its link is not found", testName = "fa24d0e6-d34a-4c02-9690-e6098994ac80", priority = 3, groups = {Channels.NONE, "UC-002"})
    public void withoutTelegramItsLinkIsNotFound() {
        given(Api.anonymous()).redirects().follow(false).get("/auth/telegram").then().statusCode(404);
    }

    @Test(description = "WhatsApp's link and Meta's address are not found", testName = "5b21455f-50aa-43e9-ae87-772027b2dc4f", priority = 4,
            groups = {Channels.TELEGRAM, Channels.NONE, "UC-002"})
    public void whatsAppsLinkAndMetasAddressAreNotFound() {
        given(Api.anonymous()).redirects().follow(false).get("/auth/whatsapp").then().statusCode(404);
        given().baseUri(Api.WEB).get("/whatsapp").then().statusCode(404);
        given().baseUri(Api.WEB).contentType("application/json").body("{}").post("/whatsapp").then().statusCode(404);
    }
}
