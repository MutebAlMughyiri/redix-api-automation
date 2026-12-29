// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

// written by pi agent (redix-api code review follow-up).
package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.model.auth.Session;
import redix.support.Api;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.ServerClock;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class KeepAPhoneWithFingerprintOrFaceSignedInTest {
    private static @NotNull JsonPath biometrics(final @NotNull String token, final boolean on) {
        return given(Api.as(token)).body(Map.of("on", on)).post("/auth/biometrics").then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull Response renew(final @NotNull String refreshToken) {
        return given(Api.anonymous()).body(Map.of("refreshToken", refreshToken)).post("/auth/refresh");
    }

    @Test(description = "An unused phone with biometrics never times out", testName = "5327000f-3250-408c-ae6e-cf47e1c1b937", priority = 1, groups = {"UC-011", "clock"})
    public void anUnusedPhoneWithBiometricsNeverTimesOut() {
        final @NotNull String refreshToken = biometrics(People.in(Projects.approved()).token(), true).getString("refreshToken");
        ServerClock.whileAhead(Duration.ofDays(30), () -> renew(refreshToken).then().statusCode(200).body("usesBiometrics", equalTo(true)));
    }

    @Test(description = "Turning biometrics off brings back the12 hours", testName = "78b4db70-c8a8-44eb-af03-e6ca25d887f4", priority = 2, groups = {"UC-011", "clock"})
    public void turningBiometricsOffBringsBackThe12Hours() {
        final @NotNull JsonPath on = biometrics(People.in(Projects.approved()).token(), true);
        final @NotNull String refreshToken = biometrics(on.getString("accessToken"), false).getString("refreshToken");
        ServerClock.whileAhead(Duration.ofHours(12).plusMinutes(1), () -> renew(refreshToken).then().statusCode(401));
    }

    @Test(description = "Biometrics do not outlive a revoked phone", testName = "2cdd53ee-53f0-4c67-83c1-d17aab66ef9f", priority = 3, groups = "UC-011")
    public void biometricsDoNotOutliveARevokedPhone() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull JsonPath signedOut = biometrics(People.signIn(person.email()).accessToken(), true);
        given(Api.as(signedOut.getString("accessToken"))).post("/auth/sign-out").then().statusCode(204);
        renew(signedOut.getString("refreshToken")).then().statusCode(401);
    }

    @Test(description = "Biometrics belong to one phone", testName = "6e858bbb-9be6-4bb0-ae88-89a8b75ca533", priority = 4, groups = "UC-011")
    public void biometricsBelongToOnePhone() {
        final @NotNull Person person = People.in(Projects.approved());
        biometrics(person.token(), true);
        final @NotNull Session otherPhone = People.signIn(person.email());
        assertFalse(otherPhone.usesBiometrics());
        renew(otherPhone.refreshToken()).then().statusCode(200).body("usesBiometrics", equalTo(false));
    }

    @Test(description = "A new sign in starts with biometrics off", testName = "53624ee7-b833-4295-826f-35d89d60845e", priority = 5, groups = "UC-011")
    public void aNewSignInStartsWithBiometricsOff() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull JsonPath on = biometrics(person.token(), true);
        given(Api.as(on.getString("accessToken"))).post("/auth/sign-out").then().statusCode(204);
        assertFalse(People.signIn(person.email()).usesBiometrics());
    }

    @Test(description = "Turning biometrics on is answered", testName = "0b2feacf-b39f-4b1a-926e-5421f774949b", priority = 6, groups = "UC-011")
    public void turningBiometricsOnIsAnswered() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull JsonPath on = biometrics(person.token(), true);
        assertTrue(on.getBoolean("usesBiometrics"));
        assertFalse(on.getString("accessToken").isEmpty() || on.getString("refreshToken").isEmpty());
        renew(on.getString("refreshToken")).then().statusCode(200).body("usesBiometrics", equalTo(true));
        final @NotNull JsonPath off = biometrics(on.getString("accessToken"), false);
        assertFalse(off.getBoolean("usesBiometrics"));
        renew(off.getString("refreshToken")).then().statusCode(200).body("usesBiometrics", equalTo(false));
    }

    @Test(description = "Turning biometrics on and off is in history", testName = "0b45b195-52ec-4410-af6f-54ccda7ac05d", priority = 7, groups = "UC-011")
    public void turningBiometricsOnAndOffIsInHistory() {
        final @NotNull Person person = People.in(Projects.approved());
        biometrics(person.token(), true);
        biometrics(person.token(), false);
        assertEquals(History.kindsOf(person.asked()).subList(0, 2), List.of("biometricsOff", "biometricsOn"));
    }

    @Test(description = "A biometric device renewed past its idle window is in the history", testName = "93b86666-35e9-43d9-8400-04c0b0786f11", priority = 8, groups = {"UC-011", "clock"})
    public void aBiometricDeviceRenewedPastItsIdleWindowIsInTheHistory() {
        final @NotNull Person person = People.in(Projects.approved());
        final @NotNull String refreshToken = biometrics(person.token(), true).getString("refreshToken");
        ServerClock.whileAhead(Duration.ofHours(12).plusMinutes(1), () -> renew(refreshToken).then().statusCode(200));
        assertEquals(History.kindsOf(person.asked()).get(0), "fingerprint");
    }
}
