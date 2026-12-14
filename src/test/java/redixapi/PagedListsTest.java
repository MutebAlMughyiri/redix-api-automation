// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.Paging;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** The lists read most answer a page, of the size the instance is configured with (redix-api #212). */
public class PagedListsTest {
    /** The ids of the entries the list at query gives the admin, in its order. */
    private static @NotNull List<String> ids(final @NotNull String projectId, final @NotNull String query) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/entries" + query).then().statusCode(200).extract().jsonPath().getList("id");
    }

    /** That the history at path answers as a page of size lines, newest first, and its before the page after it. */
    private static void pagesBy(final @NotNull RequestSpecification as, final @NotNull String path, final int size) {
        final @NotNull List<Long> first = given(as).get(path).then().statusCode(200).extract().jsonPath().getList("id", Long.class);
        assertEquals(first.size(), size, path);
        final @NotNull List<Long> next = given(as).get(path + "?before=" + first.getLast()).then().statusCode(200).extract().jsonPath().getList("id", Long.class);
        assertFalse(next.isEmpty(), path);
        assertTrue(next.getFirst() < first.getLast(), path);
    }

    @Test(description = "The entries answer a page of pageSize when no take is sent, and before reads the next", testName = "570ae50b-ae51-4d4b-b62d-4bc2e394d8e6", priority = 1, groups = "UC-031")
    public void theEntriesAnswerAPageOfPageSizeWhenNoTakeIsSentAndBeforeReadsTheNext() {
        final @NotNull Paging paging = Paging.configured();
        final @NotNull String project = Projects.approved();
        Entries.many(project, paging.size() + 1);
        final @NotNull List<String> first = ids(project, "");
        assertEquals(first.size(), paging.size());
        assertEquals(ids(project, "?before=" + first.getLast()).size(), 1);
    }

    @Test(description = "A take above pageMost is cut to it, and a take that is no number answers pageSize", testName = "b507ee87-71ce-455a-a793-b112511cb150", priority = 2, groups = "UC-031")
    public void aTakeAbovePageMostIsCutToItAndATakeThatIsNoNumberAnswersPageSize() {
        final @NotNull Paging paging = Paging.configured();
        final @NotNull String project = Projects.approved();
        Entries.many(project, paging.most() + 1);
        final @NotNull Map<String, Integer> answered = Map.of("?take=" + (paging.most() + 1), paging.most(), "?take=1000000", paging.most(), "?take=" + paging.most(), paging.most(),
                "?take=1", 1, "?take=0", paging.size(), "?take=-5", paging.size(), "?take=abc", paging.size());
        answered.forEach((query, count) -> assertEquals(ids(project, query).size(), (int) count, query));
    }

    @Test(description = "Each history answers a page of pageSize", testName = "5de2b762-c286-436d-b289-ce300e1dfca4", priority = 3, groups = "UC-069")
    public void eachHistoryAnswersAPageOfPageSize() {
        final @NotNull Paging paging = Paging.configured();
        final @NotNull String project = Projects.approved();
        final @NotNull String path = "/projects/" + project;
        final @NotNull String bank = Accounts.bank(project);
        final @NotNull List<String> waiting = new ArrayList<>();
        final @NotNull Person person = People.in(project);
        for (int k = 0; k <= paging.size(); k++) {
            given(Api.asAdmin()).body(Map.of("name", "U" + k)).post(path + "/units").then().statusCode(200);
            waiting.add(Entries.waiting(project));
            given(person.asked()).body(Map.of("displayName", "Renamed " + k, "mobile", "")).put("/me").then().statusCode(204);
        }
        given(Api.asAdmin()).body(Map.of("entryIds", waiting)).post(path + "/entries/approve").then().statusCode(200);
        for (int k = 0; k <= paging.size(); k++) {
            given(Api.asAdmin()).post(path + "/accounts/" + bank + "/" + (k % 2 == 0 ? "disable" : "enable")).then().statusCode(200);
        }
        for (final @NotNull String history : List.of("/history", "/accounts/history", "/approvals/history")) {
            pagesBy(Api.asAdmin(), path + history, paging.size());
        }
        pagesBy(person.asked(), "/me/history", paging.size());
    }
}
