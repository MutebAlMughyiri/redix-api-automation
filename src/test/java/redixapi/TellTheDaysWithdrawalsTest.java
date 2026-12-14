// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/**
 * UC-076, redix-api #121: each person is told, at the minute they chose in each project's zone, of the day's withdrawals there. Every case that
 * waits for a minute is arranged for one minute before any test runs, which then waits for it once (G6).
 */
public class TellTheDaysWithdrawalsTest {
    private static final @NotNull ZoneId RIYADH = ZoneId.of("Asia/Riyadh"), SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final @NotNull DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final @NotNull Comparator<List<String>> BY_PROJECT = Comparator.comparing(told -> told.get(0));

    /** The minute every case is told at: ten seconds to a minute and ten away once the entries are in, before the times are set. */
    private static Instant at;
    private static String first, second, far, revenueOnly, othersOnly, turnedOffIn, draft, revenue;
    private static Person supervisor, farAway, revenuePerson, ownOnly, turnedOff;

    /** What as was told of the day's withdrawals: the project of each, then its day. */
    private static @NotNull List<List<String>> toldOfDays(final @NotNull RequestSpecification as) {
        final @NotNull JsonPath told = given(as).get("/notifications").then().statusCode(200).extract().jsonPath();
        final @NotNull List<String> projects = told.getList("findAll { it.kind == 'dayWithdrawals' }.projectId");
        final @NotNull List<String> days = told.getList("findAll { it.kind == 'dayWithdrawals' }.day");
        return IntStream.range(0, projects.size()).mapToObj(i -> List.of(projects.get(i), days.get(i))).sorted(BY_PROJECT).toList();
    }

    /** The day a notice told at at is about in zone: the day of the minute before it (UC-076 R2). */
    private static @NotNull String dayIn(final @NotNull ZoneId zone) {
        return LocalDate.ofInstant(at.minus(1, ChronoUnit.MINUTES), zone).toString();
    }

    /** Sets person's notice on, at at in zone. */
    private static void toldAt(final @NotNull Person person, final @NotNull ZoneId zone, final boolean isOn) {
        given(person.asked()).body(Map.of("isOn", isOn, "at", CLOCK.format(at.atZone(zone)))).put("/me/daily-notice").then().statusCode(204);
    }

    /** A person in projectId who records and pays their own entries, holding nothing that decides (R3). */
    private static @NotNull Person recorder(final @NotNull String projectId) {
        return People.in(projectId, "recordEntries", "chargeAnyAccount");
    }

    @BeforeClass(alwaysRun = true)
    public void arrangeEveryCaseForOneMinuteAndWaitForIt() throws InterruptedException {
        first = Projects.approved();
        second = Projects.approved();
        supervisor = recorder(first);
        People.addExisting(second, supervisor.email()).then().statusCode(201);
        draft = Entries.draft(first, supervisor.asked());
        revenue = Entries.revenue(first, Structure.SALE, 100);
        Entries.waiting(second);

        far = Projects.approved();
        given(Api.asAdmin()).body(Map.of("timeZone", SHANGHAI.getId())).put("/projects/" + far + "/time-zone").then().statusCode(200);
        farAway = recorder(far);
        Entries.draft(far, farAway.asked());

        revenueOnly = Projects.approved();
        revenuePerson = recorder(revenueOnly);
        Entries.revenue(revenueOnly, Structure.SALE, 100);

        othersOnly = Projects.approved();
        ownOnly = People.bare(othersOnly, "recordEntries");
        Entries.waiting(othersOnly);

        turnedOffIn = Projects.approved();
        turnedOff = recorder(turnedOffIn);
        Entries.draft(turnedOffIn, turnedOff.asked());

        at = Instant.now().plusSeconds(70).truncatedTo(ChronoUnit.MINUTES);
        toldAt(supervisor, RIYADH, true);
        toldAt(farAway, SHANGHAI, true);
        toldAt(revenuePerson, RIYADH, true);
        toldAt(ownOnly, RIYADH, true);
        toldAt(turnedOff, RIYADH, false);
        final @NotNull Instant deadline = at.plusSeconds(30);
        while (Instant.now().isBefore(deadline) && (toldOfDays(supervisor.asked()).size() < 2 || toldOfDays(farAway.asked()).isEmpty())) {
            Thread.sleep(1000);
        }
    }

    @Test(description = "UC-076 R1, R2, R3, R10: at the minute a person chose, each of their projects tells its day once, in its own zone, to someone who records alone", testName = "5c1f6e2a-8d4b-4f0e-9a51-3e7b2c9d1a40", priority = 1, groups = "UC-076")
    public void theDaysWithdrawalsAreToldAtThePersonsTimeOncePerProject() {
        assertEquals(toldOfDays(supervisor.asked()), Stream.of(List.of(first, dayIn(RIYADH)), List.of(second, dayIn(RIYADH))).sorted(BY_PROJECT).toList());
        assertEquals(toldOfDays(farAway.asked()), List.of(List.of(far, dayIn(SHANGHAI))));
    }

    @Test(description = "UC-076 R3, R5, R11: the notice opens the expense kinds' entries entered on its day, and the count under the filters says as many", testName = "9e3d7b14-2a6c-4f85-b0d9-7c1e4a8f2b63", priority = 2, groups = "UC-076")
    public void theNoticeOpensTheEntriesEnteredThatDayAndCountsAsTheListDoes() {
        final @NotNull String opens = "?enteredFrom=" + dayIn(RIYADH) + "&enteredTo=" + dayIn(RIYADH) + "&kinds=purchase&kinds=contractorPayment";
        final @NotNull List<String> listed = given(supervisor.asked()).get("/projects/" + first + "/entries" + opens).then().statusCode(200).extract().jsonPath().getList("id");
        assertTrue(listed.contains(draft), "the person's own draft of that day is in the list");
        assertTrue(!listed.contains(revenue), "revenue brings money in: no withdrawal");
        given(supervisor.asked()).get("/projects/" + first + "/entries/count" + opens).then().statusCode(200).body("shown", equalTo(listed.size()));
    }

    @Test(description = "UC-076 R3, BR-31: a day with no withdrawal a person may see tells nothing: revenue alone, or others' entries to someone who sees only their own", testName = "2b8f6c90-4d1e-47a3-8f25-6a9e0c3d7b18", priority = 3, groups = "UC-076")
    public void aDayWithNoWithdrawalsTheyMaySeeTellsNothing() {
        assertEquals(toldOfDays(revenuePerson.asked()), List.of());
        assertEquals(toldOfDays(ownOnly.asked()), List.of());
    }

    @Test(description = "UC-076 R4: a person who turned the notice off is told nothing", testName = "7d4a1e38-5f2b-4c96-a3e0-1b8d6f9c2e75", priority = 4, groups = "UC-076")
    public void aPersonWhoTurnedTheNoticeOffIsToldNothing() {
        assertEquals(toldOfDays(turnedOff.asked()), List.of());
    }

    @Test(description = "UC-076 R6: the setting is the person's own, on at midnight until they choose, and a time that is not HH:mm is refused invalidTime", testName = "4f9c2d71-8b3e-4a06-9d5f-2e7a1c8b6d39", priority = 5, groups = "UC-076")
    public void theDailyNoticeSettingIsKeptPerPersonAndAnInvalidTimeIsRefused() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person one = People.in(project), other = People.in(project);
        given(one.asked()).get("/me/daily-notice").then().statusCode(200).body("isOn", equalTo(true)).body("at", equalTo("00:00"));

        given(one.asked()).body(Map.of("isOn", false, "at", "07:30")).put("/me/daily-notice").then().statusCode(204);

        given(one.asked()).get("/me/daily-notice").then().statusCode(200).body("isOn", equalTo(false)).body("at", equalTo("07:30"));
        given(other.asked()).get("/me/daily-notice").then().statusCode(200).body("isOn", equalTo(true)).body("at", equalTo("00:00"));
        for (final @NotNull String wrong : List.of("24:00", "7:30", "07:60", "seven")) {
            refusedAs(given(one.asked()).body(Map.of("isOn", true, "at", wrong)).put("/me/daily-notice"), 400, "invalidTime");
        }
        given(one.asked()).get("/me/daily-notice").then().statusCode(200).body("at", equalTo("07:30"));
    }

    @Test(description = "UC-076 R7: the Entries search finds an entry by the day it was entered, beside its own date", testName = "8a2e5f17-3c9d-4b60-a7e4-9f1b2d6c3a85", priority = 6, groups = "UC-076")
    public void entriesAreFoundByTheDayTheyWereEnteredBesideTheirOwnDate() {
        final @NotNull LocalDate today = Projects.today(), lastMonth = today.minusDays(35);
        final @NotNull String project = Projects.approvedFrom(today.minusDays(40));
        final @NotNull String dated = Entries.purchase(project, Map.of("date", lastMonth.toString()));
        final @NotNull String entries = "/projects/" + project + "/entries";

        assertEquals(given(Api.asAdmin()).get(entries + "?enteredFrom=" + today + "&enteredTo=" + today).then().statusCode(200).extract().jsonPath().getList("id"), List.of(dated));
        assertEquals(given(Api.asAdmin()).get(entries + "?from=" + today + "&to=" + today).then().statusCode(200).extract().jsonPath().getList("id"), List.of());
        assertEquals(given(Api.asAdmin()).get(entries + "?from=" + lastMonth + "&to=" + lastMonth).then().statusCode(200).extract().jsonPath().getList("id"), List.of(dated));
        assertEquals(given(Api.asAdmin()).get(entries + "?enteredFrom=" + lastMonth + "&enteredTo=" + lastMonth).then().statusCode(200).extract().jsonPath().getList("id"), List.of());
    }
}
