// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;

/** A project's accounts as the admin keeps them: added, their balances, the money moved between them and their history. */
public final class Accounts {
    /** The name of the bank bank() adds to a project holding no account. */
    public static final @NotNull String BANK = "Bank";

    private Accounts() {
    }

    private static @NotNull String of(final @NotNull String projectId) {
        return "/projects/" + projectId + "/accounts";
    }

    /** The project's first account, a bank named Bank added when it has none. */
    public static @NotNull String bank(final @NotNull String projectId) {
        if (given(Api.asAdmin()).get(of(projectId)).then().statusCode(200).extract().jsonPath().getList("$").isEmpty()) {
            named(projectId, BANK);
        }
        return given(Api.asAdmin()).get(of(projectId)).then().statusCode(200).extract().path("[0].id");
    }

    /** A bank account named name added to projectId; its id. */
    public static @NotNull String named(final @NotNull String projectId, final @NotNull String name) {
        given(Api.asAdmin()).body(Map.of("name", name, "type", "bank")).post(of(projectId)).then().statusCode(200);
        return given(Api.asAdmin()).get(of(projectId)).then().statusCode(200).extract().path("find { it.name == '" + name + "' }.id");
    }

    /** The balance of the account accountId as the admin sees it. */
    public static double balanceOf(final @NotNull String projectId, final @NotNull Object accountId) {
        return given(Api.asAdmin()).get(of(projectId)).then().statusCode(200).extract().jsonPath().getDouble("find { it.id == '" + accountId + "' }.balance");
    }

    /** What moving amount from one account to another today, with notes, answers as. */
    public static @NotNull Response transfer(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String from, final @NotNull String to, final @NotNull Object amount, final @NotNull String notes) {
        return transferOn(as, projectId, from, to, amount, Projects.today().toString(), notes);
    }

    /** What moving amount from the account from to the account to, dated date, with notes, answers as. */
    public static @NotNull Response transferOn(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String from, final @NotNull String to, final @NotNull Object amount, final @NotNull String date, final @NotNull String notes) {
        return given(as).body(Map.of("fromAccountId", from, "toAccountId", to, "amount", amount, "date", date, "notes", notes)).post("/projects/" + projectId + "/transfers");
    }

    /** What counting each account's actual balance, by its id, answers the admin. */
    public static @NotNull Response count(final @NotNull String projectId, final @NotNull Map<String, Object> actualBalances) {
        return count(Api.asAdmin(), projectId, actualBalances);
    }

    /** Records actualBalances, each account's id and what it really holds, in projectId's actual balances, as as. */
    public static @NotNull Response count(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull Map<String, Object> actualBalances) {
        final @NotNull List<Map<String, Object>> balances = actualBalances.entrySet().stream().map(each -> Map.of("accountId", each.getKey(), "actualBalance", each.getValue())).toList();
        return given(as).body(Map.of("balances", balances)).post("/projects/" + projectId + "/reconciliations");
    }

    /** The lines of the account history of projectId as reads it, asked with query, newest first. */
    public static @NotNull List<Map<String, Object>> history(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String query) {
        return given(as).get(of(projectId) + "/history" + query).then().statusCode(200).extract().jsonPath().get("$");
    }

    /** Each line of the account history as said(line) says it. */
    public static @NotNull List<String> said(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String query) {
        return history(as, projectId, query).stream().map(Accounts::said).toList();
    }

    /** A line's kind, then its account, the other account and its amount where it has them: "transfer Bank Cash 400". */
    public static @NotNull String said(final @NotNull Map<String, Object> line) {
        final @NotNull List<String> words = new ArrayList<>(List.of(line.get("kind").toString()));
        for (final @NotNull String part : List.of("account", "otherAccount")) {
            if (!line.get(part).toString().isEmpty()) {
                words.add(line.get(part).toString());
            }
        }
        final @NotNull BigDecimal amount = new BigDecimal(line.get("amount").toString());
        if (amount.signum() != 0) {
            words.add(amount.stripTrailingZeros().toPlainString());
        }
        return String.join(" ", words);
    }
}
