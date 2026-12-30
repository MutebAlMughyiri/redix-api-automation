// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Entries;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Files;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Suppliers;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

public class ArchiveAndRetrieveAProjectTest {
    private static final @NotNull ObjectMapper JSON = new ObjectMapper();

    /** The archive of projectId as as takes it, «أرشفة المشروع». */
    private static @NotNull String archive(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/archive/json").then().statusCode(200).extract().asString();
    }

    /** archived sent to projectId's «استرجاع المشروع» as as, a preview when preview is true. */
    private static @NotNull Response retrieve(final @NotNull RequestSpecification as, final @NotNull String projectId, final @NotNull String archived, final boolean preview) {
        return Files.upload(as, "/projects/" + projectId + "/retrieve" + (preview ? "?preview=true" : ""), "archive.json", archived.getBytes(StandardCharsets.UTF_8),
                "application/json");
    }

    /** archived with change made to it, as a file someone edited by hand. */
    private static @NotNull String edited(final @NotNull String archived, final @NotNull Consumer<ObjectNode> change) {
        try {
            final @NotNull ObjectNode file = (ObjectNode) JSON.readTree(archived);
            change.accept(file);
            return JSON.writeValueAsString(file);
        } catch (final JsonProcessingException reading) {
            throw new AssertionError("the archive is not JSON", reading);
        }
    }

    private static @NotNull List<String> suppliers(final @NotNull String projectId) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/suppliers").then().statusCode(200).extract().jsonPath().getList("name");
    }

    /** What each History line archived keeps about a permission given to or taken from userId names it by, as the archive holds the line. */
    private static @NotNull List<Object> permissionsInHistory(final @NotNull String archived, final @NotNull String userId) {
        final @NotNull List<Map<String, Object>> lines = JsonPath.from(archived).getList("tables.history.findAll { it.table_name == 'ProjectPermissions' }");
        return lines.stream().flatMap(line -> Stream.of(line.get("before"), line.get("after"))).map(kept -> JsonPath.from((String) kept))
                .filter(kept -> userId.equals(kept.get("UserId"))).map(kept -> kept.get("Permission")).toList();
    }

    private static @NotNull String newSupplier(final @NotNull String projectId) {
        final @NotNull String name = "Supplier " + UUID.randomUUID().toString().substring(0, 8);
        Suppliers.add(projectId, name);
        return name;
    }

    @Test(description = "An archive holds every row of the project and names who took it", testName = "6862390e-c99f-49c9-bb07-268c6cab18a5", priority = 1, groups = "UC-073")
    public void anArchiveHoldsEveryRowOfTheProjectAndNamesWhoTookIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull String supplier = newSupplier(project);

        final @NotNull JsonPath archived = JsonPath.from(archive(Api.asAdmin(), project));

        assertEquals(archived.getString("format"), "redix.archive");
        assertEquals(archived.getString("project.id"), project);
        assertTrue(archived.getInt("release") > 0, "the archive names no release");
        assertFalse(archived.getString("archivedBy.name").isEmpty(), "the archive names nobody who took it");
        assertEquals(archived.getList("tables.projects").size(), 1, "the archive holds another project's row");
        assertTrue(archived.getList("tables.suppliers.name").contains(supplier), "the archive lacks the project's supplier");
        assertTrue(History.said(Api.asAdmin(), project, "").getFirst().startsWith("archived project"), "«سجل المشروع» does not say it was archived");
    }

    @Test(description = "A preview counts what the project holds now and after and changes nothing", testName = "dc166e2a-5ccf-4c39-bd7f-79ae95c0793b", priority = 2, groups = "UC-073")
    public void aPreviewCountsWhatTheProjectHoldsNowAndAfterAndChangesNothing() {
        final @NotNull String project = Projects.approved();
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull String added = newSupplier(project);

        final @NotNull JsonPath preview = retrieve(Api.asAdmin(), project, archived, true).then().statusCode(200).extract().jsonPath();

        assertEquals(preview.getInt("now.suppliers"), preview.getInt("after.suppliers") + 1);
        assertEquals(preview.getString("archivedAt"), JsonPath.from(archived).getString("archivedAt"));
        assertFalse(preview.getString("archivedBy").isEmpty(), "the preview names nobody who took the archive");
        assertTrue(suppliers(project).contains(added), "the preview changed the project");
    }

    @Test(description = "A retrieve makes the project its archive again", testName = "37d1d436-a2b8-4d8c-a6a1-d76db7cf3703", priority = 3, groups = "UC-073")
    public void aRetrieveMakesTheProjectItsArchiveAgain() {
        final @NotNull String project = Projects.approved();
        final @NotNull String kept = newSupplier(project);
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull String added = newSupplier(project);

        retrieve(Api.asAdmin(), project, archived, false).then().statusCode(200);

        assertTrue(suppliers(project).contains(kept), "the archive's supplier is gone");
        assertFalse(suppliers(project).contains(added), "a supplier added after the archive stayed");
        assertTrue(History.said(Api.asAdmin(), project, "").getFirst().startsWith("retrieved project"), "«سجل المشروع» does not say it was retrieved");
    }

    @Test(description = "A retrieve keeps the history the issued reports and the members", testName = "7d70019b-26f6-431b-bcf0-4a5b15c42964", priority = 4, groups = "UC-073")
    public void aRetrieveKeepsTheHistoryTheIssuedReportsAndTheMembers() {
        final @NotNull String project = Projects.started();
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull Person joined = People.in(project);
        final int lines = History.all(Api.asAdmin(), project, "").size();

        retrieve(Api.asAdmin(), project, archived, false).then().statusCode(200);

        assertTrue(given(Api.asAdmin()).get("/projects/" + project + "/users").then().statusCode(200).extract().jsonPath().getList("id").contains(joined.id()),
                "a person added after the archive left the project");
        assertEquals(History.all(Api.asAdmin(), project, "").size(), lines + 1, "the retrieve took History lines away, or wrote more than its own");
    }

    @Test(description = "A file that is no archive or of a newer release is refused and nothing is saved", testName = "9051daac-8b57-4b10-848b-1aba33dd14af", priority = 5, groups = "UC-073")
    public void aFileThatIsNoArchiveOrOfANewerReleaseIsRefusedAndNothingIsSaved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull String added = newSupplier(project);

        refusedAs(retrieve(Api.asAdmin(), project, "{ \"format\": \"another.app\" }", false), 400, "notAnArchive");
        refusedAs(retrieve(Api.asAdmin(), project, edited(archived, file -> file.put("release", 9999)), false), 400, "newerArchive");

        assertTrue(suppliers(project).contains(added), "a refused file changed the project");
    }

    @Test(description = "Another projects archive is refused naming that project", testName = "fac0ba76-c70b-43e7-b6f1-5e00f83bb2ea", priority = 6, groups = "UC-073")
    public void anotherProjectsArchiveIsRefusedNamingThatProject() {
        final @NotNull String other = Projects.approved();
        final @NotNull String archived = archive(Api.asAdmin(), other);
        final @NotNull String project = Projects.approved();

        retrieve(Api.asAdmin(), project, archived, true).then().statusCode(409).body("code", equalTo("archiveOfAnotherProject"))
                .body("project", equalTo(JsonPath.from(archived).getString("project.name")));
    }

    @Test(description = "A finished project is archived but never retrieved", testName = "0367907e-5c87-4711-b49c-5b580ea78d40", priority = 7, groups = "UC-073")
    public void aFinishedProjectIsArchivedButNeverRetrieved() {
        final @NotNull String project = Projects.approved();
        Projects.close(project);

        final @NotNull String archived = archive(Api.asAdmin(), project);

        refusedAs(retrieve(Api.asAdmin(), project, archived, true), 409, "projectFinished");
    }


    @Test(description = "An archive of a release before the projects own columns does not fit and nothing is saved", testName = "c82e419d-4a45-4e3e-9546-6ea060a67fc5", priority = 8, groups = "UC-073")
    public void anArchiveOfAReleaseBeforeTheProjectsOwnColumnsDoesNotFitAndNothingIsSaved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String earlier = edited(archive(Api.asAdmin(), project), file -> file.put("release", 40));
        final @NotNull String added = newSupplier(project);

        refusedAs(retrieve(Api.asAdmin(), project, earlier, false), 409, "archiveDoesNotFit");

        assertTrue(suppliers(project).contains(added), "a refused file changed the project");
    }

    @Test(description = "Without their permissions neither the archive nor the retrieve answers", testName = "9cacd05f-6366-43ab-95d0-388a2d1fd22c", priority = 9, groups = "UC-073")
    public void withoutTheirPermissionsNeitherTheArchiveNorTheRetrieveAnswers() {
        final @NotNull String project = Projects.approved();
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull Person reader = People.in(project);

        given(reader.asked()).get("/projects/" + project + "/archive/json").then().statusCode(403);
        retrieve(reader.asked(), project, archived, true).then().statusCode(403);
    }

    @Test(description = "History keeps a permission given or taken by its name", testName = "8c09a6cf-8d4a-40e1-b00d-0cc61dbea6c7", priority = 10, groups = "UC-073")
    public void historyKeepsAPermissionGivenOrTakenByItsName() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person person = People.bare(project);
        given(Api.asAdmin()).post("/projects/" + project + "/users/" + person.id() + "/permissions/approveEntries").then().statusCode(200);
        given(Api.asAdmin()).delete("/projects/" + project + "/users/" + person.id() + "/permissions/approveEntries").then().statusCode(200);

        final @NotNull List<Object> named = permissionsInHistory(archive(Api.asAdmin(), project), person.id());

        assertEquals(named.stream().filter("ApproveEntries"::equals).count(), 2L, "the giving and the taking do not both keep the name: " + named);
        assertTrue(named.stream().allMatch(String.class::isInstance), "a History line keeps a permission by a number: " + named);
    }

    @Test(description = "An archive whose tables columns or values its release does not hold is refused as no archive", testName = "8c417e76-c685-499f-bf39-58e50c4a55fa", priority = 11, groups = "UC-073")
    public void anArchiveWhoseTablesColumnsOrValuesItsReleaseDoesNotHoldIsRefusedAsNoArchive() {
        final @NotNull String project = Projects.approved();
        Accounts.bank(project);
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull String added = newSupplier(project);
        final @NotNull List<Consumer<ObjectNode>> edits = List.of(
                file -> file.withObject("tables").putArray("no_such_table"),
                file -> file.withObject("tables").putArray("users"),
                file -> ((ObjectNode) file.withObject("tables").withArray("accounts").get(0)).put("no_such_column", "x"),
                file -> ((ObjectNode) file.withObject("tables").withArray("accounts").get(0)).put("type", "bank"),
                file -> ((ObjectNode) file.withObject("tables").withArray("accounts").get(0)).put("name", 5),
                file -> ((ObjectNode) file.withObject("tables").withArray("accounts").get(0)).putNull("name"),
                file -> file.withObject("tables").withArray("accounts").addObject(),
                file -> file.withObject("tables").withArray("accounts").add(file.withObject("tables").withArray("accounts").get(0).deepCopy()));
        for (final @NotNull Consumer<ObjectNode> edit : edits) {
            refusedAs(retrieve(Api.asAdmin(), project, edited(archived, edit), true), 400, "notAnArchive");
        }
        assertTrue(suppliers(project).contains(added), "a refused file changed the project");
    }

    @Test(description = "Someone with a table unticked neither takes the archive nor retrieves one", testName = "60494c22-96a0-41db-abdd-84b10251e7c1", priority = 12, groups = "UC-073")
    public void someoneWithATableUntickedNeitherTakesTheArchiveNorRetrievesOne() {
        final @NotNull String project = Projects.approved();
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull Person person = People.in(project, "archiveProject", "retrieveProject");
        archive(person.asked(), project);
        final @NotNull String table = Structure.firstTableId(project, Structure.itemId(project, Structure.ITEM));
        People.seeTables(project, person.id(), false, table).then().statusCode(200);

        given(person.asked()).get("/projects/" + project + "/archive/json").then().statusCode(403);
        retrieve(person.asked(), project, archived, true).then().statusCode(403);
        retrieve(person.asked(), project, archived, false).then().statusCode(403);
    }

    @Test(description = "Findings row 696: an archive edited to point at another project's account is refused and nothing is saved", testName = "3990dc1d-4532-4b73-b1ae-e5f72cd9427c", priority = 13, groups = "UC-073")
    public void anArchiveEditedToPointAtAnotherProjectsAccountIsRefusedAndNothingIsSaved() {
        final @NotNull String project = Projects.approved();
        Entries.approved(project);
        final @NotNull String archived = archive(Api.asAdmin(), project);
        final @NotNull String added = newSupplier(project);
        final @NotNull String elsewhere = Accounts.bank(Projects.approved());

        final @NotNull String edited = edited(archived, file -> ((ObjectNode) file.withObject("tables").withArray("entry_accounts").get(0)).put("account_id", elsewhere));
        refusedAs(retrieve(Api.asAdmin(), project, edited, true), 400, "notAnArchive");
        refusedAs(retrieve(Api.asAdmin(), project, edited, false), 400, "notAnArchive");
        assertTrue(suppliers(project).contains(added), "a refused file changed the project");
    }
}
