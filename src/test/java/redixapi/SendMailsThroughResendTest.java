// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Channels;
import redix.support.People;
import redix.support.Resend;

import java.util.List;
import java.util.Set;

import static org.testng.Assert.assertEquals;

/**
 * A mail an instance with a Resend key sends, handed to Resend's API as one of its templates, as qa and prod send theirs (redix-api #191 D7): the run
 * api-tests.ps1 -Channels resend starts, against the stand-in on 5034 (#141). The mails of every other run are kept in the folder.
 */
public class SendMailsThroughResendTest {
    @Test(description = "A sign-in code goes to Resend as its template holding the code with the logo inside from REDIX and signs the newcomer in", testName = "2d011f54-3539-42fd-8d75-620f50f9674b",
            priority = 1, groups = {Channels.RESEND, "UC-002"})
    public void aSignInCodeGoesToResendAsItsTemplateHoldingTheCodeWithTheLogoInsideFromRedixAndSignsTheNewcomerIn() {
        final @NotNull String address = Resend.address();
        People.askForCode(address).then().statusCode(202);
        final @NotNull Resend.Mail mail = Resend.next(address);
        assertEquals(mail.from(), "REDIX <" + Channels.setting("Email__From") + ">");
        assertEquals(mail.template(), "sign-in-ar");
        assertEquals(mail.variables().keySet(), Set.of("CODE"));
        assertEquals(mail.pictures(), List.of("redix-logo"));
        People.finish(address, mail.variables().get("CODE")).then().statusCode(200);
    }

    @Test(description = "A mail Resend refuses reaches no one and asking for the code answers as it does for any address", testName = "49e73765-5cde-4270-b7c4-b14fec167834", priority = 2,
            groups = {Channels.RESEND, "UC-002"})
    public void aMailResendRefusesReachesNoOneAndAskingForTheCodeAnswersAsItDoesForAnyAddress() {
        final @NotNull String address = Resend.address();
        Resend.refuse(address);
        People.askForCode(address).then().statusCode(202);
        assertEquals(Resend.next(address).template(), "sign-in-ar");
    }
}
