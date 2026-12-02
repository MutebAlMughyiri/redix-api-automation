// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.People;
import redix.support.Projects;
import redix.support.Projects.Registered;
import redix.support.Structure;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Keep private templates (UC-074, redix-api #111): a person's own copies of a structure, which their next projects start from. */
public class KeepPrivateTemplatesTest {
    /** Asks for a template named name, as asked. */
    private static @NotNull Response make(final @NotNull RequestSpecification asked, final @NotNull String name) {
        return given(asked).body(Map.of("name", name)).post("/templates");
    }

    /** A template named name, made by person: its id. */
    private static @NotNull String made(final @NotNull Registered person, final @NotNull String name) {
        return make(person.asked(), name).then().statusCode(201).extract().path("id");
    }

    /** The templates GET /templates answers person. */
    private static @NotNull JsonPath templatesOf(final @NotNull Registered person) {
        return given(person.asked()).get("/templates").then().statusCode(200).extract().jsonPath();
    }

    /** The names of the categories of the project or template projectId, read as asked gives. */
    private static @NotNull List<String> categoriesOf(final @NotNull Supplier<RequestSpecification> asked, final @NotNull String projectId) {
        return given(asked.get()).get("/projects/" + projectId + "/categories").then().statusCode(200).extract().path("name");
    }

    /** Asks for a new project whose structure starts from sourceId, as asked. */
    private static @NotNull Response startFrom(final @NotNull RequestSpecification asked, final @NotNull String sourceId) {
        return given(asked).body(Map.of("name", "Project " + UUID.randomUUID().toString().substring(0, 8), "startDate", LocalDate.now().toString(),
                "units", List.of("A1"), "partners", List.of(), "structureSourceId", sourceId)).post("/projects");
    }

    private static void refusedAs(final @NotNull Response answer, final int status, final @NotNull String code) {
        answer.then().statusCode(status).body("code", equalTo(code));
    }

    @Test(description = "Templates answers the default first, then the caller's own by name", testName = "9a52f13f-fbc6-4527-b7e0-d8d1cf11ca25", priority = 1)
    public void templatesAnswersTheDefaultFirstThenTheCallersOwnByName() {
        final @NotNull Registered person = Projects.registered();
        made(person, "Template B");
        made(person, "Template A");
        final @NotNull JsonPath listed = templatesOf(person);
        assertEquals(listed.getString("[0].id"), Structure.TEMPLATE);
        assertTrue(listed.getBoolean("[0].isDefault"));
        assertEquals(listed.getInt("[0].categories"), Structure.TEMPLATE_CATEGORIES.size());
        assertEquals(listed.getList("name").subList(1, 3), List.of("Template A", "Template B"));
    }

    @Test(description = "New template copies the default under a name of 1 to 100 letters", testName = "b636c80d-2d49-4454-948c-cec7b8cf9de5", priority = 2)
    public void newTemplateCopiesTheDefaultUnderANameOf1To100Letters() {
        final @NotNull Registered person = Projects.registered();
        refusedAs(make(person.asked(), "   "), 400, "invalidName");
        refusedAs(make(person.asked(), "t".repeat(101)), 400, "invalidName");
        final @NotNull String id = made(person, "t".repeat(100));
        assertEquals(categoriesOf(person::asked, id), Structure.TEMPLATE_CATEGORIES);
        refusedAs(make(person.asked(), "t".repeat(100)), 409, "templateNameTaken");
    }

    @Test(description = "Save as template copies the project's structure, with ManageStructure only", testName = "81d2aef0-fae9-463c-b781-d8ab901d120e", priority = 3)
    public void saveAsTemplateCopiesTheProjectsStructureWithManageStructureOnly() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).body(Map.of("name", "Landscaping")).post("/projects/" + project + "/categories").then().statusCode(201);
        final @NotNull String saveAs = "/projects/" + project + "/save-as-template";
        final @NotNull String id = given(Api.asAdmin()).body(Map.of("name", "Saved " + UUID.randomUUID())).post(saveAs).then().statusCode(201).extract().path("id");
        assertEquals(categoriesOf(Api::asAdmin, id), categoriesOf(Api::asAdmin, project));
        given(Api.asAdmin()).body(Map.of("name", "Landscaping 2")).post("/projects/" + project + "/categories").then().statusCode(201);
        assertFalse(categoriesOf(Api::asAdmin, id).contains("Landscaping 2"), "the template follows the project");
        given(People.in(project, "recordEntries").asked()).body(Map.of("name", "Theirs")).post(saveAs).then().statusCode(403);
    }

    @Test(description = "A template is its maker's alone", testName = "295c494a-1999-4a18-875a-b203472e24a2", priority = 4)
    public void aTemplateIsItsMakersAlone() {
        final @NotNull String id = made(Projects.registered(), "Mine");
        final @NotNull Registered other = Projects.registered();
        assertFalse(templatesOf(other).getList("id").contains(id));
        given(other.asked()).get("/projects/" + id + "/categories").then().statusCode(403);
        given(other.asked()).body(Map.of("name", "Theirs")).put("/templates/" + id).then().statusCode(404);
        given(other.asked()).delete("/templates/" + id).then().statusCode(404);
    }

    @Test(description = "Its maker renames and deletes a template", testName = "263166bd-b0fb-49bb-b21a-9a1d68849d80", priority = 5)
    public void itsMakerRenamesAndDeletesATemplate() {
        final @NotNull Registered person = Projects.registered();
        final @NotNull String id = made(person, "Old name");
        given(person.asked()).body(Map.of("name", "New name")).put("/templates/" + id).then().statusCode(200);
        assertEquals(templatesOf(person).getString("find { it.id == '" + id + "' }.name"), "New name");
        given(person.asked()).delete("/templates/" + id).then().statusCode(200);
        assertFalse(templatesOf(person).getList("id").contains(id));
    }

    @Test(description = "A template a waiting project starts from is kept until its approval", testName = "6a843d1b-17cb-4f8d-9f3a-1067f9ecae8e", priority = 6)
    public void aTemplateAWaitingProjectStartsFromIsKeptUntilItsApproval() {
        final @NotNull Registered person = Projects.registered();
        given(person.asked()).body(Map.of("name", "Landscaping")).post("/projects/" + person.id() + "/categories").then().statusCode(201);
        final @NotNull String id = given(person.asked()).body(Map.of("name", "Kept")).post("/projects/" + person.id() + "/save-as-template").then().statusCode(201)
                .extract().path("id");
        final @NotNull String waiting = startFrom(person.asked(), id).then().statusCode(201).extract().path("id");
        refusedAs(given(person.asked()).delete("/templates/" + id), 409, "templateInUse");
        given(Api.asAdmin()).post("/projects/" + waiting + "/approve").then().statusCode(200);
        assertEquals(categoriesOf(person::asked, waiting), categoriesOf(person::asked, id));
        given(person.asked()).delete("/templates/" + id).then().statusCode(200);
    }

    @Test(description = "A new project starts from the default or its maker's template only", testName = "3b02beea-bd1b-4c66-a872-0324d605820a", priority = 7)
    public void aNewProjectStartsFromTheDefaultOrItsMakersTemplateOnly() {
        final @NotNull Registered person = Projects.registered();
        final @NotNull String theirs = made(Projects.registered(), "Theirs");
        refusedAs(startFrom(person.asked(), person.id()), 400, "unknownSource");
        refusedAs(startFrom(person.asked(), theirs), 400, "unknownSource");
        startFrom(person.asked(), made(person, "Mine")).then().statusCode(201);
        startFrom(person.asked(), Structure.TEMPLATE).then().statusCode(201);
    }

    @Test(description = "Everyone reads the default template and no manager shapes it", testName = "d4eaf7c5-c6e9-4e61-85c0-a6bdb1d53e8c", priority = 8)
    public void everyoneReadsTheDefaultTemplateAndNoManagerShapesIt() {
        final @NotNull Registered person = Projects.registered();
        assertEquals(categoriesOf(person::asked, Structure.TEMPLATE), Structure.TEMPLATE_CATEGORIES);
        given(person.asked()).body(Map.of("name", "Theirs")).post("/projects/" + Structure.TEMPLATE + "/categories").then().statusCode(403);
        given(person.asked()).get("/projects").then().statusCode(200).body("id", not(hasItem(Structure.TEMPLATE)));
    }
}
