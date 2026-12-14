// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class QuickaddASupplierPendingApprovalTest {
    private static @NotNull Response add(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull Map<String, Object> body) {
        return given(as).body(body).post("/projects/" + projectId + "/suppliers");
    }

    private static @NotNull List<String> offeredTo(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/suppliers/search").then().statusCode(200).extract().path("name");
    }

    private static @NotNull Person field(final @NotNull String projectId) {
        return People.in(projectId, "recordEntries", "addSupplier");
    }

    @Test(description = "What field adds waits for approval", testName = "2645fdfc-2346-4b92-99fd-719f79fcd695", priority = 1, groups = "UC-019")
    public void whatFieldAddsWaitsForApproval() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = add(field(project).asked(), project, Map.of("name", "Sand Co")).then().statusCode(201).body("status", equalTo("pendingApproval"))
                .extract().path("id");
        given(Api.asAdmin()).get("/projects/" + project + "/suppliers").then().body("find { it.id == '" + id + "' }.status", equalTo("pendingApproval"));
    }

    @Test(description = "Finance adds a supplier with all its details", testName = "7af653e0-a28d-4f71-8151-4db1dab7f0b0", priority = 2, groups = "UC-019")
    public void financeAddsASupplierWithAllItsDetails() {
        final @NotNull String project = Projects.approved();
        add(Api.asAdmin(), project, Map.of("name", "Sand Co", "vatNumber", "300000000000003")).then().statusCode(201).body("status", equalTo("approved"));
        add(People.in(project, "addSupplier", "approveSuppliers").asked(), project, Map.of("name", "Gravel Co")).then().statusCode(201).body("status", equalTo("approved"));
    }

    @Test(description = "What field adds is validated as any supplier", testName = "fb9a78a3-176b-4cc0-a993-4b5e3913dded", priority = 3, groups = "UC-019")
    public void whatFieldAddsIsValidatedAsAnySupplier() {
        final @NotNull String project = Projects.approved();
        final @NotNull RequestSpecification field = field(project).asked();
        refusedAs(add(field, project, Map.of("name", "Sand Co", "vatNumber", "30000A")), 400, "invalidVatNumber");
        refusedAs(add(field, project, Map.of("name", " ")), 400, "invalidName");
        refusedAs(add(field, project, Map.of("name", "Sand Co", "mobile", "05-12")), 400, "invalidMobile");
    }

    @Test(description = "A pending supplier is offered to who added it and to finance only", testName = "070a52e3-2a29-4955-b4af-57d737703857", priority = 6, groups = "UC-019")
    public void aPendingSupplierIsOfferedToWhoAddedItAndToFinanceOnly() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person adder = field(project);
        add(adder.asked(), project, Map.of("name", "Sand Co")).then().statusCode(201);
        assertTrue(offeredTo(adder.asked(), project).contains("Sand Co"));
        assertTrue(offeredTo(Api.asAdmin(), project).contains("Sand Co"));
        assertFalse(offeredTo(field(project).asked(), project).contains("Sand Co"));
    }

    @Test(description = "Everyone with access sees a pending supplier in the register", testName = "858adf08-fedf-4751-a76b-e74bf685c76a", priority = 7, groups = "UC-019")
    public void everyoneWithAccessSeesAPendingSupplierInTheRegister() {
        final @NotNull String project = Projects.approved();
        final @NotNull String id = add(field(project).asked(), project, Map.of("name", "Sand Co")).then().statusCode(201).extract().path("id");
        given(People.in(project).asked()).get("/projects/" + project + "/suppliers").then().statusCode(200)
                .body("find { it.id == '" + id + "' }.status", equalTo("pendingApproval"));
    }

    @Test(description = "Only finance and field add suppliers", testName = "00474578-0335-443b-93bb-ad4f803f1942", priority = 8, groups = "UC-019")
    public void onlyFinanceAndFieldAddSuppliers() {
        final @NotNull String project = Projects.approved();
        add(People.in(project, "recordEntries").asked(), project, Map.of("name", "Sand Co")).then().statusCode(403);
        add(field(project).asked(), project, Map.of("name", "Sand Co")).then().statusCode(201);
    }

    @Test(description = "Only finance changes suppliers", testName = "8b4b293e-1650-4309-a6fe-67fbcafd1315", priority = 9, groups = "UC-019")
    public void onlyFinanceChangesSuppliers() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person adder = field(project);
        final @NotNull String id = add(adder.asked(), project, Map.of("name", "Sand Co")).then().statusCode(201).extract().path("id");
        given(adder.asked()).body(Map.of("name", "Taken")).put("/projects/" + project + "/suppliers/" + id).then().statusCode(403);
        given(adder.asked()).post("/projects/" + project + "/suppliers/" + id + "/disable").then().statusCode(403);
    }

    @Test(description = "A finished project refuses what field adds", testName = "4154f327-5da4-4bef-8dbb-793ba1a4e714", priority = 10, groups = "UC-019")
    public void aFinishedProjectRefusesWhatFieldAdds() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person adder = field(project);
        Projects.close(project);
        refusedAs(add(adder.asked(), project, Map.of("name", "Sand Co")), 409, "projectFinished");
    }
}
