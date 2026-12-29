// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

// written by pi agent (redix-api code review follow-up).
package redixapi;

import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.Routes;
import redix.support.Routes.Route;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class PermissionsTest {
    /** Every permission someone may hold in a project, in the order the API lists them. */
    private static final @NotNull List<String> IN_A_PROJECT = List.of("readProject", "addSupplier", "chargeAnyAccount", "recordEntries", "manageAnyEntry",
            "deleteEntries", "removeApprovedEntries", "approveEntries", "seeReports", "generateReports", "seeProjectHistory", "seeSummary", "seeOthersEntries",
            "recordRevenue", "sendEntries", "describeEntries", "attachInvoices", "restoreEntries", "seeApprovals", "rejectEntries", "seeApprovalHistory",
            "seeAccounts", "seeAccountHistory", "addAccounts", "editAccounts", "disableAccounts", "deleteAccounts", "transferMoney", "reconcileAccounts",
            "seeSuppliers", "editSuppliers", "disableSuppliers", "approveSuppliers", "seeContracts", "addContracts", "editContracts", "disableContracts",
            "attachContractDocuments", "seeExpenses", "seeRevenue", "seeItemReports", "seeContractReports", "downloadReports", "seeVat", "downloadVatStatement",
            "seeUsers", "addUsers", "editUsers", "grantPermissions", "tickTables", "nameRoles", "disableUsers", "seePermissionRequests",
            "approvePermissionRequests", "rejectPermissionRequests", "seeJoinRequests", "approveJoinRequests", "rejectJoinRequests", "seeStructure",
            "addCategories", "editCategories", "disableCategories", "deleteCategories", "addItems", "editItems", "disableItems", "addTables", "editTables",
            "deleteTables", "addColumns", "editColumns", "deleteColumns", "seePaymentMethods", "addPaymentMethods", "editPaymentMethods",
            "disablePaymentMethods", "deletePaymentMethods", "editProject", "addUnits", "editUnits", "deleteUnits", "closeProject", "seeDocuments",
            "addDocuments", "deleteDocuments", "exportProjectFile", "importProjectFile", "archiveProject", "retrieveProject", "recordPartnersEquity",
            "seePartnersEquity", "deleteItems", "deleteContracts", "removeUsers");

    /**
     * The routes that change something open to anyone: asking for a code, signing in with it, renewing, Google's last step, and running the clock of
     * a Dev server started to let the tests move it, the only server that has the route (redix-api #232 R6).
     */
    private static final @NotNull Set<String> OPEN_CHANGES = Set.of("POST /auth/sign-in-code", "POST /auth/sign-in-code/finish", "POST /auth/refresh", "POST /auth/google/finish",
            "PUT /test/clock");

    private static @NotNull List<String> permissionsOf(final @NotNull String token, final @NotNull String projectId) {
        return given(Api.as(token)).get("/projects").then().statusCode(200).extract().path("find { it.id == '" + projectId + "' }.permissions");
    }

    private static @NotNull Response tick(final @NotNull String projectId, final @NotNull String userId, final @NotNull String permission) {
        return given(Api.asAdmin()).post("/projects/" + projectId + "/users/" + userId + "/permissions/" + permission);
    }

    /** What the gate answered: "forbidden" for a caller lacking the route's permission, otherwise the route's own code or none. */
    private static @NotNull String gateOf(final @NotNull Response answer) {
        return answer.statusCode() == 403 && "forbidden".equals(answer.jsonPath().getString("code")) ? "forbidden" : "through";
    }

    @Test(description = "The admin holds every server-wide permission from the first start: approving projects, the VAT rate and the monitoring", testName = "bedcedf5-d112-4304-95ae-2ea3225d4e38",
            priority = 1, groups = "UC-009")
    public void theAdminHoldsEveryServerWidePermissionFromTheFirstStart() {
        assertTrue(People.admin().permissions().containsAll(List.of("approveProjects", "changeVatRate", "seeMonitoring")), "the admin holds " + People.admin().permissions());
        given(Api.asAdmin()).get("/projects/registered").then().statusCode(200);
    }

    @Test(description = "A new row gives a permission at the next request", testName = "a9020768-ebb1-45b4-836b-f70ef2823dbd", priority = 2, groups = "UC-009")
    public void aNewRowGivesAPermissionAtTheNextRequest() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project);
        final @NotNull String report = "/projects/" + project + "/reports/items/" + UUID.randomUUID();
        assertEquals(gateOf(given(person.asked()).get(report)), "forbidden");
        tick(project, person.id(), "seeItemReports").then().statusCode(200);
        assertEquals(gateOf(given(person.asked()).get(report)), "through");
    }

    @Test(description = "Every route of a project he is inactive in refuses him as for a project he is not in", testName = "72235917-baf4-4638-a96c-478c693f8977", priority = 3, groups = "UC-009")
    public void everyRouteOfAProjectHeIsInactiveInRefusesHimAsForAProjectHeIsNotIn() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person inactive = People.in(project, IN_A_PROJECT.stream().filter(name -> !name.equals("readProject")).toArray(String[]::new));
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + inactive.id() + "/disable").then().statusCode(200);
        final @NotNull List<String> through = Routes.every().stream().filter(route -> route.path().contains("{projectId}") && !route.permission().isEmpty()).toList()
                .parallelStream().filter(route -> !gateOf(given(inactive.asked()).body("{}").request(route.method(), route.in(project))).equals("forbidden"))
                .map(Route::toString).toList();
        assertEquals(through, List.of(), "routes letting through someone inactive in the project");
    }

    @Test(description = "A permission held everywhere reaches every project and an unknown one is not found", testName = "2769b8ae-de76-4d8b-95bc-5421ede728a9", priority = 4, groups = "UC-009")
    public void aPermissionHeldEverywhereReachesEveryProjectAndAnUnknownOneIsNotFound() {
        Projects.approve(Projects.pending());
        final @NotNull Registered registered = Projects.registered();
        refusedAs(given(Api.asAdmin()).post("/projects/" + registered.id() + "/approve"), 409, "notPending");
        given(Api.asAdmin()).post("/projects/" + UUID.randomUUID() + "/approve").then().statusCode(404);
    }

    @Test(description = "The database refuses a permission the code does not know and the admins in a project", testName = "d5136ff9-ee42-4846-88ee-c7c5769d8261", priority = 5, groups = "UC-009")
    public void theDatabaseRefusesAPermissionTheCodeDoesNotKnowAndTheAdminsInAProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project);
        refusedAs(tick(project, person.id(), "flyToTheMoon"), 400, "invalidPermission");
        refusedAs(tick(project, person.id(), "approveProjects"), 400, "invalidPermission");
        refusedAs(tick(project, person.id(), "changeVatRate"), 400, "invalidPermission");
        refusedAs(tick(project, person.id(), "seeMonitoring"), 400, "invalidPermission");
        assertEquals(permissionsOf(person.token(), project), List.of("readProject"));
    }

    @Test(description = "Every changing route names a policy", testName = "1b44f032-8f23-424b-a0f4-7912edb7662a", priority = 11, groups = "UC-009")
    public void everyChangingRouteNamesAPolicy() {
        final @NotNull List<String> unguarded = new ArrayList<>();
        for (final Route route : Routes.every()) {
            if (!route.method().equals("GET") && route.open() && !OPEN_CHANGES.contains(route.toString())) {
                unguarded.add(route.toString());
            }
        }
        assertEquals(unguarded, List.of(), "a route changes something with no gate: " + unguarded);
    }

    @Test(description = "Every route of a project names a permission", testName = "bcfb5143-3ed2-48fa-b3ce-785e2691b75a", priority = 12, groups = "UC-009")
    public void everyRouteOfAProjectNamesAPermission() {
        final @NotNull List<String> unnamed = Routes.every().stream().filter(route -> route.path().startsWith("/projects/{projectId}") && route.permission().isEmpty())
                .map(Route::toString).toList();
        assertEquals(unnamed, List.of(), "a route of a project names no permission");
    }

    /**
     * What sweeping theirs, the routes that need permission, says against it, in a project of its own with a person of its own: each route that
     * answers through before permission is ticked, or forbidden after.
     */
    private static @NotNull List<String> sweep(final @NotNull List<Route> theirs, final @NotNull String permission) {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = permission.equals("readProject") ? People.in(Projects.approved()) : People.bare(project);
        final @NotNull List<String> wrong = new ArrayList<>();
        for (final Route route : theirs) {
            if (!gateOf(given(person.asked()).body("{}").request(route.method(), route.in(project))).equals("forbidden")) {
                wrong.add(route + " without " + permission);
            }
        }
        if (permission.equals("readProject")) {
            People.addExisting(project, person.email()).then().statusCode(201);
        } else {
            tick(project, person.id(), permission).then().statusCode(200);
        }
        for (final Route route : theirs) {
            if (!gateOf(given(person.asked()).body("{}").request(route.method(), route.in(project))).equals("through")) {
                wrong.add(route + " with " + permission);
            }
        }
        return wrong;
    }

    @Test(description = "Every route refuses whoever lacks its permission and opens once it is ticked", testName = "046a14c5-ade5-412b-931a-ddeb8106664a", priority = 13, groups = "UC-009")
    public void everyRouteRefusesWhoeverLacksItsPermissionAndOpensOnceItIsTicked() {
        // Loading a project file needs approving entries, recording revenue, checking the balances and generating reports beside its own permission
        // (findings row 342), which LoadAProjectFileTest proves, and a document's file either of two (redix-api #208 D5), which KeepAProjectsDocumentsTest
        // proves; and a report's file its own see permission beside the download one, which the API document names as its rule also checking it
        // (findings row 527), and IssueANumberedPeriodicReportTest and BuildTheVatStatementForAPeriodTest prove; one tick cannot open them.
        final @NotNull List<Route> gated = Routes.every().stream().filter(route -> route.path().contains("{projectId}") && !route.permission().isEmpty()
                && !route.permission().equals("approveProjects") && !route.description().contains("also checks Download")
                && !route.toString().equals("POST /projects/{projectId}/project-file")
                && !route.toString().equals("POST /projects/{projectId}/attachments/document")).toList();
        assertTrue(gated.size() > 100, gated.size() + " routes need a permission of a project");
        final @NotNull List<String> wrong = gated.stream().map(Route::permission).distinct().toList().parallelStream()
                .flatMap(permission -> sweep(gated.stream().filter(route -> route.permission().equals(permission)).toList(), permission).stream()).toList();
        assertEquals(wrong, List.of(), "routes answering against their permission: " + wrong);
    }

    @Test(description = "Every route approving projects refuses whoever lacks it and opens for the admin", testName = "c7e80747-8d5f-4ae7-b73b-e898b0aee7af", priority = 14, groups = "UC-009")
    public void everyRouteApprovingProjectsRefusesWhoeverLacksItAndOpensForTheAdmin() {
        final @NotNull List<Route> approving = Routes.every().stream().filter(route -> route.permission().equals("approveProjects")).toList();
        assertEquals(approving.size(), 3, approving.toString());
        final @NotNull String project = Projects.approved();
        final @NotNull Person holder = People.in(project, IN_A_PROJECT.toArray(String[]::new));
        for (final Route route : approving) {
            assertEquals(gateOf(given(holder.asked()).body("{}").request(route.method(), route.in(project))), "forbidden", route + " held in the project only");
            assertEquals(gateOf(given(Api.asAdmin()).body("{}").request(route.method(), route.in(project))), "through", route + " held by the admin");
        }
    }

    @Test(description = "Another project is forbidden", testName = "792f125c-fddf-4dcf-b421-9890d799a9c5", priority = 15, groups = "UC-009")
    public void anotherProjectIsForbidden() {
        final @NotNull Person person = People.in(Projects.approved(), "addAccounts");
        final @NotNull String other = Projects.approved();
        given(person.asked()).get("/projects/" + other + "/accounts").then().statusCode(403);
        given(person.asked()).body(Map.of("name", "Bank", "type", "bank")).post("/projects/" + other + "/accounts").then().statusCode(403);
    }

    @Test(description = "Permissions follow what is ticked in each project", testName = "d4b2935a-f5fe-41eb-a3d2-69535930fc73", priority = 16, groups = "UC-009")
    public void permissionsFollowWhatIsTickedInEachProject() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull Person person = People.in(project, "addAccounts");
        People.addExisting(other, person.email()).then().statusCode(201);
        given(person.asked()).body(Map.of("name", "Bank", "type", "bank")).post("/projects/" + project + "/accounts").then().statusCode(200);
        given(person.asked()).body(Map.of("name", "Bank", "type", "bank")).post("/projects/" + other + "/accounts").then().statusCode(403);
    }

    @Test(description = "Field and reader cannot change a project", testName = "63a38ce0-92b2-4d5d-a159-8e07e3c24e0f", priority = 17, groups = "UC-009")
    public void fieldAndReaderCannotChangeAProject() {
        final @NotNull String project = Projects.approved();
        for (final Person person : List.of(People.in(project, "recordEntries", "attachInvoices"), People.in(project))) {
            given(person.asked()).body(Map.of("name", "Renamed")).put("/projects/" + project).then().statusCode(403);
            given(person.asked()).body(Map.of("name", "B2")).post("/projects/" + project + "/units").then().statusCode(403);
            given(person.asked()).body(Map.of("name", "Bank", "type", "bank")).post("/projects/" + project + "/accounts").then().statusCode(403);
            given(person.asked()).body(Map.of("name", "Works")).post("/projects/" + project + "/categories").then().statusCode(403);
            given(person.asked()).post("/projects/" + project + "/close").then().statusCode(403);
        }
    }

    @Test(description = "A sessionless request is unauthorized", testName = "3836ca2a-3168-4853-aeb0-eff73826bf03", priority = 18, groups = "UC-009")
    public void aSessionlessRequestIsUnauthorized() {
        final @NotNull String project = Projects.approved();
        for (final Route route : Routes.every().stream().filter(route -> !route.open()).toList()) {
            assertEquals(given(Api.anonymous()).body("{}").request(route.method(), route.in(project)).statusCode(), 401, route.toString());
        }
    }

    @Test(description = "Whoever starts a project manages it", testName = "f08d6974-6a3b-4921-b641-dca8df9cb43d", priority = 19, groups = "UC-009")
    public void whoeverStartsAProjectManagesIt() {
        final @NotNull Registered registered = Projects.registered();
        assertTrue(permissionsOf(registered.token(), registered.id()).containsAll(List.of("editProject", "grantPermissions", "addCategories", "addAccounts")));
        given(registered.asked()).body(Map.of("name", "B2")).post("/projects/" + registered.id() + "/units").then().statusCode(200);
        assertTrue(permissionsOf(People.admin().accessToken(), Projects.approved()).contains("editProject"), "the admin edits the project they start");
    }

    @Test(description = "Whoever registers a project holds every permission of a project in it but removing and restoring approved entries",
            testName = "0353b780-89e6-4517-9d99-bcd2a23e10c3", priority = 20, groups = "UC-009")
    public void whoeverRegistersAProjectHoldsEveryPermissionOfAProjectInItButRemovingAndRestoringApprovedEntries() {
        final @NotNull Registered registered = Projects.registered();
        assertEquals(permissionsOf(registered.token(), registered.id()),
                IN_A_PROJECT.stream().filter(name -> !List.of("removeApprovedEntries", "restoreEntries").contains(name)).toList());
    }

    @Test(description = "Deleting is its own permission", testName = "2e546995-7570-4aa6-98d9-7d99df618d50", priority = 21, groups = "UC-009")
    public void deletingIsItsOwnPermission() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.in(project, "recordEntries", "chargeAnyAccount");
        final @NotNull String entry = Entries.draft(project, person.asked());
        given(person.asked()).delete("/projects/" + project + "/entries/" + entry).then().statusCode(403);
        tick(project, person.id(), "deleteEntries").then().statusCode(200);
        given(person.asked()).delete("/projects/" + project + "/entries/" + entry).then().statusCode(200);
        given(person.asked()).get("/projects/" + project + "/entries").then().statusCode(200).body("id", not(hasItem(entry)));
    }

    @Test(description = "Report permissions_whoever reads a project sees its reports and whoever moved money or saw all capital generates them", testName = "1db9de15-b1c9-4275-9842-b1b5586e2a73", priority = 22, enabled = false, groups = "UC-009")
    public void reportPermissionsWhoeverReadsAProjectSeesItsReportsAndWhoeverMovedMoneyOrSawAllCapitalGeneratesThem() {
        throw new AssertionError("about the migration that ticked them on the rows it found, inside the server; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "No token is asked to sign in and a token that is not valid is named in the challenge", testName = "94bc1d36-d3c2-4e80-a1b6-9e5363fa0cb1", priority = 23, groups = "UC-009")
    public void noTokenIsAskedToSignInAndATokenThatIsNotValidIsNamedInTheChallenge() {
        final @NotNull String project = Projects.approved();
        given(Api.anonymous()).get("/projects/" + project + "/entries").then().statusCode(401).header("WWW-Authenticate", "Bearer").contentType("application/problem+json");
        given(Api.anonymous()).header("Authorization", "Bearer not-a-token").get("/projects/" + project + "/entries").then().statusCode(401)
                .header("WWW-Authenticate", "Bearer error=\"invalid_token\"");
    }

    @Test(description = "A route value that does not fit is not found before anyone is asked", testName = "7eccadf1-c407-4b25-a99a-541a551310aa", priority = 24, groups = "UC-009")
    public void aRouteValueThatDoesNotFitIsNotFoundBeforeAnyoneIsAsked() {
        given(Api.anonymous()).get("/projects/12/entries").then().statusCode(404);
    }

    @Test(description = "A database fault behind the gate answers 500, never 401", testName = "b0f0139d-610d-49dc-b9bd-9b5d89b5414b", priority = 25, enabled = false, groups = "UC-009")
    public void aDatabaseFaultBehindTheGateAnswers500Never401() {
        throw new AssertionError("needs a failing Querier in a Go test; the 500-versus-401 distinction cannot be made black-box (access gate ErrDatabase)");
    }
}
