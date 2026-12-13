// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;

import static org.hamcrest.Matchers.equalTo;

/**
 * The REDIX API every test calls: its address, the JSON it speaks, and who calls it. Every request and its answer are written into the
 * test's page of the report, and every refusal is checked against the API document (Routes.Listed).
 */
public final class Api {
    /** The API's address: REDIX_API_URL, or the Dev server on this machine, never qa. */
    public static final @NotNull String URL = System.getenv().getOrDefault("REDIX_API_URL", "http://127.0.0.1:5010");

    /** The web door's address: REDIX_WEB_URL, or the Dev server's on this machine, where Meta posts what people write to WhatsApp (redix-api #215 D6). */
    public static final @NotNull String WEB = System.getenv().getOrDefault("REDIX_WEB_URL", "http://127.0.0.1:5020");

    private Api() {
    }

    /** A request as nobody: signing in, registering a project, the public routes. */
    public static @NotNull RequestSpecification anonymous() {
        return new RequestSpecBuilder().setBaseUri(URL).setContentType(ContentType.JSON).addFilter(new Routes.Listed()).addFilter(new Report.Exchange()).build();
    }

    /** A request as the admin, whose session Admin keeps signed in for the whole run. */
    public static @NotNull RequestSpecification asAdmin() {
        return as(Admin.token());
    }

    /** A request with token, the access token of a session. */
    public static @NotNull RequestSpecification as(final @NotNull String token) {
        return new RequestSpecBuilder().addRequestSpecification(anonymous()).addHeader("Authorization", "Bearer " + token).build();
    }

    /** answer is the API's refusal: status, and code, the word that names it. */
    public static void refusedAs(final @NotNull Response answer, final int status, final @NotNull String code) {
        answer.then().statusCode(status).body("code", equalTo(code));
    }
}
