// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ManagePaymentMethodsTest {
    private static @NotNull String methods(final @NotNull String projectId) {
        return "/projects/" + projectId + "/payment-methods";
    }

    private static @NotNull JsonPath listed(final @NotNull String projectId) {
        return given(Api.asAdmin()).get(methods(projectId)).then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull List<String> offered(final @NotNull String projectId) {
        return given(Api.asAdmin()).get(methods(projectId) + "/offered").then().statusCode(200).extract().path("name");
    }

    private static @NotNull Response add(final @NotNull String projectId, final @NotNull String name) {
        return given(Api.asAdmin()).body(Map.of("name", name)).post(methods(projectId));
    }

    private static @NotNull String idOf(final @NotNull String projectId, final @NotNull String name) {
        return listed(projectId).getString("find { it.name == '" + name + "' }.id");
    }

    /** The accounts each payment method of projectId pays from, by the method's id, each list sorted. */
    private static @NotNull Map<String, List<String>> paysFrom(final @NotNull String projectId) {
        final @NotNull Map<String, List<String>> paying = new HashMap<>();
        for (final @NotNull Map<String, Object> method : listed(projectId).<Map<String, Object>>getList("$")) {
            paying.put((String) method.get("id"), ((List<?>) method.get("accountIds")).stream().map(Object::toString).sorted().toList());
        }
        return paying;
    }

    private static @NotNull Response added(final @NotNull String projectId, final @NotNull String name, final @NotNull String... accountIds) {
        return given(Api.asAdmin()).body(Map.of("name", name, "accountIds", List.of(accountIds))).post(methods(projectId));
    }

    private static @NotNull List<String> sorted(final @NotNull String... ids) {
        return Arrays.stream(ids).sorted().toList();
    }

    @Test(description = "Finance adds a method at the end of the list", testName = "871066b1-95fb-4804-850c-3ce34eeba1e7", priority = 4, groups = "UC-014")
    public void financeAddsAMethodAtTheEndOfTheList() {
        final @NotNull String project = Projects.approved();
        add(project, "  Cheque  ").then().statusCode(200);
        assertEquals(listed(project).getList("name").getLast(), "Cheque");
        assertTrue(offered(project).contains("Cheque"));
    }

    @Test(description = "Finance renames a method", testName = "b3f6464d-f553-43aa-b5ff-5702f7c8705e", priority = 5, groups = "UC-014")
    public void financeRenamesAMethod() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = idOf(project, "تحويل");
        given(Api.asAdmin()).body(Map.of("name", "Bank transfer")).put(methods(project) + "/" + id).then().statusCode(200);
        assertEquals(listed(project).getList("name"), List.of("شبكة", "Bank transfer", "كاش"));
        assertEquals(listed(project).getString("[1].id"), id);
    }

    @Test(description = "A method needs a name of at most100 characters", testName = "e2522e43-64e4-4325-9919-94fadb7f71f6", priority = 6, groups = "UC-014")
    public void aMethodNeedsANameOfAtMost100Characters() {
        final @NotNull String project = Projects.approved();
        refusedAs(add(project, "m".repeat(101)), 400, "invalidName");
        refusedAs(add(project, "   "), 400, "invalidName");
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "")).put(methods(project) + "/" + idOf(project, "شبكة")), 400, "invalidName");
        add(project, "m".repeat(100)).then().statusCode(200);
        assertEquals(listed(project).getList("name").size(), 4);
    }

    @Test(description = "A disabled method leaves entry and stays on the list", testName = "cc741e08-bbec-4ab6-87e3-5e55766976fd", priority = 7, groups = "UC-014")
    public void aDisabledMethodLeavesEntryAndStaysOnTheList() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).post(methods(project) + "/" + idOf(project, "كاش") + "/disable").then().statusCode(200);
        assertFalse(offered(project).contains("كاش"));
        assertEquals(listed(project).getString("find { it.name == 'كاش' }.isActive"), "false");
    }

    @Test(description = "Enabling brings a method back into entry", testName = "215f85e6-5d2c-4688-9929-c212e38db69d", priority = 8, groups = "UC-014")
    public void enablingBringsAMethodBackIntoEntry() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = idOf(project, "كاش");
        given(Api.asAdmin()).post(methods(project) + "/" + id + "/disable").then().statusCode(200);
        given(Api.asAdmin()).post(methods(project) + "/" + id + "/enable").then().statusCode(200);
        assertEquals(offered(project), Projects.PAYMENT_METHODS);
    }

    @Test(description = "Finance deletes a method no expense was paid with", testName = "db06567f-6685-4fbc-ac85-ef1b0dc92e4a", priority = 9, groups = "UC-014")
    public void financeDeletesAMethodNoExpenseWasPaidWith() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).delete(methods(project) + "/" + idOf(project, "كاش")).then().statusCode(200);
        assertEquals(listed(project).getList("name"), List.of("شبكة", "تحويل"));
    }

    @Test(description = "A method an expense was paid with is not deleted", testName = "19082cf7-a551-4995-bc79-ff73bb44354b", priority = 10, groups = "UC-014")
    public void aMethodAnExpenseWasPaidWithIsNotDeleted() {
        final @NotNull String project = Projects.approved();
        Entries.draft(project);
        refusedAs(given(Api.asAdmin()).delete(methods(project) + "/" + idOf(project, "شبكة")), 409, "paymentMethodUsed");
        given(Api.asAdmin()).post(methods(project) + "/" + idOf(project, "شبكة") + "/disable").then().statusCode(200);
        assertEquals(listed(project).getList("name"), Projects.PAYMENT_METHODS);
    }

    @Test(description = "A change in one project leaves the template and other projects alone", testName = "cdf64cc6-f2cd-4ca8-a2b7-6b87c4fe8e74", priority = 11, groups = "UC-014")
    public void aChangeInOneProjectLeavesTheTemplateAndOtherProjectsAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        add(project, "Cheque").then().statusCode(200);
        given(Api.asAdmin()).body(Map.of("name", "Card")).put(methods(project) + "/" + idOf(project, "شبكة")).then().statusCode(200);
        given(Api.asAdmin()).delete(methods(project) + "/" + idOf(project, "كاش")).then().statusCode(200);
        assertEquals(listed(other).getList("name"), Projects.PAYMENT_METHODS);
        assertEquals(listed(Projects.approved()).getList("name"), Projects.PAYMENT_METHODS);
    }

    @Test(description = "A route of one project never reaches anothers methods", testName = "113f6239-799d-45e4-af28-1b40fd3035de", priority = 12, groups = "UC-014")
    public void aRouteOfOneProjectNeverReachesAnothersMethods() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirs = idOf(other, "شبكة");
        given(Api.asAdmin()).body(Map.of("name", "Taken")).put(methods(project) + "/" + theirs).then().statusCode(404);
        given(Api.asAdmin()).post(methods(project) + "/" + theirs + "/disable").then().statusCode(404);
        given(Api.asAdmin()).delete(methods(project) + "/" + theirs).then().statusCode(404);
        assertEquals(listed(other).getList("name"), Projects.PAYMENT_METHODS);
    }

    @Test(description = "Everyone with access reads methods and only finance changes them", testName = "9da0ab60-96b6-40dc-8bb3-6b8ae883e3e7", priority = 13, groups = "UC-014")
    public void everyoneWithAccessReadsMethodsAndOnlyFinanceChangesThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person reader = People.in(project, "recordEntries");
        given(reader.asked()).get(methods(project)).then().statusCode(200).body("name", equalTo(Projects.PAYMENT_METHODS));
        given(reader.asked()).body(Map.of("name", "Cheque")).post(methods(project)).then().statusCode(403);
        given(reader.asked()).delete(methods(project) + "/" + idOf(project, "كاش")).then().statusCode(403);
        given(People.in(project, "addPaymentMethods").asked()).body(Map.of("name", "Cheque")).post(methods(project)).then().statusCode(200);
    }

    @Test(description = "A finished project refuses every change and stays readable", testName = "d35628bd-262d-40fb-b70b-caeea6a8f1ad", priority = 14, groups = "UC-014")
    public void aFinishedProjectRefusesEveryChangeAndStaysReadable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = idOf(project, "كاش");
        Projects.close(project);
        refusedAs(add(project, "Cheque"), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "Cash")).put(methods(project) + "/" + id), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).post(methods(project) + "/" + id + "/disable"), 409, "projectFinished");
        refusedAs(given(Api.asAdmin()).delete(methods(project) + "/" + id), 409, "projectFinished");
        assertEquals(listed(project).getList("name"), Projects.PAYMENT_METHODS);
    }

    @Test(description = "A method added after a delete goes last and no two methods share a place", testName = "6a54cfee-d658-4763-85a7-e79d23303419", priority = 15, groups = "UC-014")
    public void aMethodAddedAfterADeleteGoesLastAndNoTwoMethodsShareAPlace() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).delete(methods(project) + "/" + idOf(project, "شبكة")).then().statusCode(200);
        add(project, "Cheque").then().statusCode(200);
        add(project, "Card").then().statusCode(200);
        assertEquals(listed(project).getList("name"), List.of("تحويل", "كاش", "Cheque", "Card"));
    }

    @Test(description = "A method pays from the accounts its dialog ticks", testName = "b957dc6a-6da2-492e-97ee-f51e96531071", priority = 16, groups = "UC-014")
    public void aMethodPaysFromTheAccountsItsDialogTicks() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = Accounts.named(project, "حساب المؤسسة");
        final @NotNull String custody = Accounts.named(project, "عهدة A");
        added(project, "نقداً", custody).then().statusCode(200);
        final @NotNull String method = idOf(project, "نقداً");
        assertEquals(paysFrom(project).get(method), List.of(custody));
        given(Api.asAdmin()).body(Map.of("name", "نقداً", "accountIds", List.of(custody, bank))).put(methods(project) + "/" + method).then().statusCode(200);
        assertEquals(paysFrom(project).get(method), sorted(custody, bank));
        given(Api.asAdmin()).body(Map.of("name", "نقدي")).put(methods(project) + "/" + method).then().statusCode(200);
        assertEquals(paysFrom(project).get(method), sorted(custody, bank));
    }

    @Test(description = "Every method pays from every account until one is unticked", testName = "4f59aa80-b9df-4d1a-b44b-fa9a45ff7cac", priority = 17, groups = "UC-014")
    public void everyMethodPaysFromEveryAccountUntilOneIsUnticked() {
        final @NotNull String project = Projects.approved();
        final @NotNull String first = Accounts.named(project, "حساب المؤسسة");
        add(project, "تحويل بنكي").then().statusCode(200);
        final @NotNull String method = idOf(project, "تحويل بنكي");
        assertEquals(paysFrom(project).get(method), List.of(first));
        final @NotNull String second = Accounts.named(project, "حساب المشروع");
        paysFrom(project).forEach((id, accounts) -> assertEquals(accounts, sorted(first, second), "method " + id));
        given(Api.asAdmin()).delete("/projects/" + project + "/accounts/" + second).then().statusCode(200);
        assertEquals(paysFrom(project).get(method), List.of(first));
        given(Api.asAdmin()).delete(methods(project) + "/" + method).then().statusCode(200);
        assertFalse(paysFrom(project).containsKey(method), "the deleted method is still listed");
    }

    @Test(description = "A method pays from at least one of the projects accounts", testName = "3620aef8-79d2-4135-9332-a220e1feddc1", priority = 18, groups = "UC-014")
    public void aMethodPaysFromAtLeastOneOfTheProjectsAccounts() {
        final @NotNull String project = Projects.approved();
        added(project, "مدى").then().statusCode(200);
        final @NotNull String early = idOf(project, "مدى");
        assertEquals(paysFrom(project).get(early), List.of());
        final @NotNull String first = Accounts.named(project, "حساب المؤسسة");
        assertEquals(paysFrom(project).get(early), List.of(first));
        refusedAs(added(project, "نقداً"), 400, "paysFromNothing");
        refusedAs(added(project, "نقداً", UUID.randomUUID().toString()), 400, "unknownAccount");
    }

    @Test(description = "An expense goes only through an account its method pays from", testName = "bcedb9fc-613d-4668-a025-ca04ff98ab20", priority = 19, groups = "UC-014")
    public void anExpenseGoesOnlyThroughAnAccountItsMethodPaysFrom() {
        final @NotNull String project = Projects.approved();
        final @NotNull String bank = Accounts.named(project, "حساب المؤسسة");
        final @NotNull String custody = Accounts.named(project, "عهدة A");
        added(project, "نقداً", custody).then().statusCode(200);
        final @NotNull String method = idOf(project, "نقداً");
        final @NotNull Map<String, Object> expense = Entries.purchaseOf(project, Structure.itemId(project, Structure.ITEM));
        expense.putAll(Map.of("accountId", bank, "paymentMethodId", method));
        refusedAs(Entries.record(Api.asAdmin(), project, new HashMap<>(expense)), 400, "accountNotForMethod");
        given(Api.asAdmin()).body(Map.of("name", "نقداً", "accountIds", List.of(custody, bank))).put(methods(project) + "/" + method).then().statusCode(200);
        Entries.record(Api.asAdmin(), project, new HashMap<>(expense)).then().statusCode(201);
    }
}
