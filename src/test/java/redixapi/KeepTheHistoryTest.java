// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Routes;
import redix.support.Routes.Route;

import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;

public class KeepTheHistoryTest {
    @Test(description = "A sign in is in the history with the user and the time", testName = "1f616e4a-4ed2-4752-9ba2-b4ab0d46260c", priority = 1, enabled = false, groups = "UC-005")
    public void aSignInIsInTheHistoryWithTheUserAndTheTime() {
        throw new AssertionError("History has no route that reads a sign-in over HTTP; no test proves it since redix-api's Go tests were removed");
    }

    @Test(description = "No record of the trail can be changed or deleted by anyone", testName = "ea3196ca-a944-41dd-87f7-47e0fc3cd9c2", priority = 2, groups = "UC-005")
    public void noRecordOfTheTrailCanBeChangedOrDeletedByAnyone() {
        final @NotNull List<Route> routes = Routes.every();
        final @NotNull List<Route> history = routes.stream().filter(route -> route.path().contains("history")).toList();
        assertFalse(history.isEmpty(), "the document names no history route among " + routes.size());
        assertEquals(history.stream().filter(route -> !route.method().equals("GET")).toList(), List.of(), "a route changes the history");
    }
}
