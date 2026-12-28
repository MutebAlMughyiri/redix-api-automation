// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.Response;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Accounts;
import redix.support.Api;
import redix.support.Entries;
import redix.support.People;
import redix.support.Projects;
import redix.support.Structure;
import redix.support.Words;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static redix.support.Api.refusedAs;

/** The partners' equity built into every project (redix-api #226): «رأس المال» and «توزيعات الأرباح», each partner's share and what is due to them. */
public class KeepThePartnersEquityTest {
    private static final @NotNull JsonPathConfig EXACT = new JsonPathConfig(JsonPathConfig.NumberReturnType.BIG_DECIMAL);

    private static @NotNull JsonPath read(final @NotNull String path) {
        return given(Api.asAdmin()).get(path).then().statusCode(200).extract().jsonPath().using(EXACT);
    }

    /** What path answers the admin asking in language, as the app asks in its own (findings row 660). */
    private static @NotNull JsonPath readIn(final @NotNull String language, final @NotNull String path) {
        return given(Api.asAdmin()).header("Accept-Language", language).get(path).then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull JsonPath summaryOf(final @NotNull String projectId) {
        return read("/projects/" + projectId + "/summary");
    }

    /** The report of توزيعات الأرباح, each table with its partner's lines. */
    private static @NotNull JsonPath distributionsOf(final @NotNull String projectId) {
        return read("/projects/" + projectId + "/reports/items/" + Structure.itemId(projectId, Structure.DISTRIBUTIONS));
    }

    /** The figure json holds at path, exactly as the API wrote it, a whole number or one of up to ten decimals alike. */
    private static @NotNull BigDecimal exact(final @NotNull JsonPath json, final @NotNull String path) {
        return new BigDecimal(String.valueOf(json.<Object>get(path)));
    }

    /** The figures json holds at paths, each written plainly with no trailing zero, as they are compared. */
    private static @NotNull List<String> figures(final @NotNull JsonPath json, final @NotNull String... paths) {
        return Stream.of(paths).map(path -> exact(json, path).stripTrailingZeros().toPlainString()).toList();
    }

    /** The project's tables in رأس المال of the partners named, each holding capital approved, and a table of each in توزيعات الأرباح; their ids, by partner. */
    private static @NotNull Map<String, String> partnersOf(final @NotNull String projectId, final int capital, final @NotNull String... partners) {
        Structure.addCapital(projectId, partners);
        final @NotNull Map<String, String> distributions = new HashMap<>();
        for (final @NotNull String partner : partners) {
            final @NotNull String table = Structure.tableId(projectId, Structure.CAPITAL, partner);
            Entries.moved(projectId, table, false, capital);
            distributions.put(partner, Structure.addDistribution(projectId, partner, table));
        }
        return distributions;
    }

    @Test(description = "Each partner's share, profit and what is due come from the whole capital to ten decimals", testName = "54062b05-d7e4-4e3c-99b6-8d52ed24949f", priority = 1, groups = "UC-016")
    public void eachPartnersShareProfitAndWhatIsDueComeFromTheWholeCapitalToTenDecimals() {
        final @NotNull String project = Projects.approved();
        partnersOf(project, 1_000_000, "A", "B", "C");
        Entries.sold(project, 1_000_000);
        final @NotNull JsonPath report = distributionsOf(project);
        assertEquals(report.getList("tables.name"), List.of("A", "B", "C"));
        for (final @NotNull String partner : List.of("A", "B", "C")) {
            final @NotNull String of = "tables.find { it.name == '" + partner + "' }.partner.";
            assertEquals(figures(report, of + "capital", of + "share", of + "rate", of + "profit", of + "due", of + "remaining"),
                    List.of("1000000", "33.3333333333", "33.3333333333", "333333.33", "1333333.33", "1333333.33"), partner);
        }
        final @NotNull BigDecimal profits = Stream.of(0, 1, 2).map(at -> exact(report, "tables[" + at + "].partner.profit")).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertTrue(profits.subtract(exact(summaryOf(project), "netProfit")).abs().compareTo(new BigDecimal("0.015")) <= 0, profits + " is not the net profit within half a halala for each of the three");
    }

    @Test(description = "The surplus is the capital and the net profit and the distributions and the revenue holds none of them", testName = "6cb6c3fe-7ba5-4c58-bba5-04ea0150a92a", priority = 2, groups = "UC-016")
    public void theSurplusIsTheCapitalAndTheNetProfitAndTheDistributionsAndTheRevenueHoldsNoneOfThem() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, String> distributions = partnersOf(project, 1000, "A");
        Entries.sold(project, 500);
        Entries.approved(project, Map.of("amount", 200));
        Entries.distributed(project, distributions.get("A"), 100);
        final @NotNull JsonPath summary = summaryOf(project);
        assertEquals(figures(summary, "revenue", "expenses", "netProfit", "capital", "distributions", "surplus"), List.of("500", "200", "300", "1000", "100", "1200"));
        assertEquals(figures(summary, "completionPercent"), List.of("14.29"), "expenses over expenses and the surplus, 200 / 1,400");
        assertFalse(summary.getList("revenueCategories.collectMany { it.items }.name").contains(Structure.CAPITAL), "capital is never revenue");
    }

    @Test(description = "What remains is what is due and what was taken and below zero it is overdrawn yet the entry saves", testName = "8b848664-6660-4477-bad6-37813c669a3b", priority = 3, groups = "UC-016")
    public void whatRemainsIsWhatIsDueAndWhatWasTakenAndBelowZeroItIsOverdrawnYetTheEntrySaves() {
        final @NotNull String project = Projects.approved();
        final @NotNull String table = partnersOf(project, 1000, "A").get("A");
        Entries.distributed(project, table, 400);
        assertEquals(Accounts.balanceOf(project, Accounts.bank(project)), 600.0, "400 «سحب مبلغ» taken out of the 1,000 put in");
        final @NotNull JsonPath before = distributionsOf(project);
        assertEquals(figures(before, "tables[0].partner.remaining"), List.of("600"));
        assertFalse(before.getBoolean("tables[0].partner.isOverdrawn"), "600 remains");
        Entries.distributed(project, table, 1100);
        final @NotNull JsonPath report = distributionsOf(project);
        assertEquals(figures(report, "tables[0].total", "tables[0].partner.remaining"), List.of("1500", "-500"));
        assertEquals(Accounts.balanceOf(project, Accounts.bank(project)), -500.0, "1,500 taken out of 1,000");
        assertTrue(report.getBoolean("tables[0].partner.isOverdrawn"), "1,500 taken of 1,000 due");
    }

    @Test(description = "Taking what is due as it shows leaves nothing and a riyal more is overdrawn", testName = "83d7f6c8-ce8f-4769-a38c-47f0d10c8728", priority = 19, groups = "UC-016")
    public void takingWhatIsDueAsItShowsLeavesNothingAndARiyalMoreIsOverdrawn() {
        final @NotNull String project = Projects.approved();
        partnersOf(project, 1, "B");
        final @NotNull String table = partnersOf(project, 299, "A").get("A");
        Entries.sold(project, 301);
        assertEquals(figures(distributionsOf(project), "tables.find { it.name == 'A' }.partner.profit", "tables.find { it.name == 'A' }.partner.due"), List.of("300", "599"),
                "299 × 301 ÷ 300 is 299.99666…, rounded once to the halala, never kept as 299.9967");
        Entries.distributed(project, table, 599);
        final @NotNull JsonPath taken = distributionsOf(project);
        assertEquals(figures(taken, "tables.find { it.name == 'A' }.partner.remaining"), List.of("0"), "the due taken as it shows");
        assertFalse(taken.getBoolean("tables.find { it.name == 'A' }.partner.isOverdrawn"), "599 taken of 599 due is not overdrawn");
        Entries.distributed(project, table, 1);
        final @NotNull JsonPath more = distributionsOf(project);
        assertEquals(figures(more, "tables.find { it.name == 'A' }.partner.remaining"), List.of("-1"));
        assertTrue(more.getBoolean("tables.find { it.name == 'A' }.partner.isOverdrawn"), "600 taken of 599 due");
        assertEquals(figures(more, "tables.find { it.name == 'B' }.partner.due"), List.of("2"), "B's 1.00333… rounds to 1.00");
    }

    @Test(description = "A partners distribution table names one capital table and that table is taken by one", testName = "89841a28-7cbc-4ea6-afa9-94e9298c23ee", priority = 4, groups = "UC-016")
    public void aPartnersDistributionTableNamesOneCapitalTableAndThatTableIsTakenByOne() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "A");
        final @NotNull String capital = Structure.tableId(project, Structure.CAPITAL, "A");
        refusedAs(Structure.askForDistribution(Api.asAdmin(), project, "A", ""), 400, "invalidCapitalTable");
        refusedAs(Structure.askForDistribution(Api.asAdmin(), project, "A", Structure.firstTableId(project, Structure.itemId(project, Structure.ITEM))), 400, "invalidCapitalTable");
        Structure.addDistribution(project, "A", capital);
        refusedAs(Structure.askForDistribution(Api.asAdmin(), project, "A again", capital), 409, "capitalTableTaken");
        final @NotNull String sale = Structure.itemId(project, Structure.SALE);
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "Other", "columns", List.of(), "capitalTableId", capital)).post("/projects/" + project + "/items/" + sale + "/tables"), 400,
                "invalidCapitalTable");
        assertEquals(Structure.tablesOf(project, Structure.itemId(project, Structure.DISTRIBUTIONS)).getList("collect { it.name + ' ' + (it.capitalTableId == '" + capital + "') }"),
                List.of("A true"));
    }

    @Test(description = "A capital table a distribution table names is never removed", testName = "f2318a9f-b764-4e40-96d0-895ad3060c3c", priority = 5, groups = "UC-016")
    public void aCapitalTableADistributionTableNamesIsNeverRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String capitalItem = Structure.addCapital(project, "A");
        final @NotNull String capital = Structure.tableId(project, Structure.CAPITAL, "A");
        final @NotNull String distribution = Structure.addDistribution(project, "A", capital);
        final @NotNull String tables = "/projects/" + project + "/items/";
        refusedAs(given(Api.asAdmin()).delete(tables + capitalItem + "/tables/" + capital), 409, "capitalTableNamed");
        given(Api.asAdmin()).delete(tables + Structure.itemId(project, Structure.DISTRIBUTIONS) + "/tables/" + distribution).then().statusCode(200);
        given(Api.asAdmin()).delete(tables + capitalItem + "/tables/" + capital).then().statusCode(200);
    }

    @Test(description = "No built-in item is renamed moved disabled or put on a side and the partners side takes nothing else", testName = "796da0f9-0b08-4a73-a6b2-9df336be347f", priority = 6, groups = "UC-016")
    public void noBuiltInItemIsRenamedMovedDisabledOrPutOnASideAndThePartnersSideTakesNothingElse() {
        final @NotNull String project = Projects.approved();
        final @NotNull String items = "/projects/" + project + "/items/";
        final @NotNull String category = Structure.categoryId(project, "إيرادات أخرى");
        for (final @NotNull String name : Structure.BUILT_INS) {
            final @NotNull String item = Structure.itemId(project, name);
            refusedAs(given(Api.asAdmin()).body(Map.of("name", "Renamed")).put(items + item), 409, "builtInItem");
            refusedAs(given(Api.asAdmin()).post(items + item + "/disable"), 409, "builtInItem");
            refusedAs(given(Api.asAdmin()).body(Map.of("categoryId", category)).put(items + item + "/category"), 409, "builtInItem");
            refusedAs(given(Api.asAdmin()).body(Map.of("side", "expenses")).put(items + item + "/side"), 409, "builtInItem");
        }
        refusedAs(given(Api.asAdmin()).body(Map.of("name", "Partners", "side", "partnersEquity")).post("/projects/" + project + "/categories"), 400, "partnersEquitySide");
        refusedAs(Structure.addItem(Api.asAdmin(), project, "", "Third", "partnersEquity", List.of()), 400, "partnersEquitySide");
        assertEquals(Structure.of(project).getList("findAll { it.side == 'partnersEquity' }.name"), Structure.PARTNERS_BUILT_INS);
    }

    @Test(description = "The capital share of a reader who sees one partner is still of the whole capital", testName = "55aa7f51-5f6b-46a1-a3f1-4c830a45ac2e", priority = 7, groups = "UC-016")
    public void theCapitalShareOfAReaderWhoSeesOnePartnerIsStillOfTheWholeCapital() {
        final @NotNull String project = Projects.approved();
        final @NotNull String capital = Structure.addCapital(project, "A", "B");
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "A"), false, 600);
        Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "B"), false, 400);
        final @NotNull People.Person reader = People.in(project, "seeItemReports");
        People.seeTables(project, reader.id(), false, Structure.tableId(project, Structure.CAPITAL, "A")).then().statusCode(200);
        final @NotNull JsonPath report = given(reader.asked()).get("/projects/" + project + "/reports/items/" + capital).then().statusCode(200).extract().jsonPath().using(EXACT);
        assertEquals(report.getList("tables.name"), List.of("B"));
        assertEquals(figures(report, "tables[0].share"), List.of("40"));
    }

    @Test(description = "Distributions are recorded only by whoever records the partners equity", testName = "b79d610c-904c-44f1-a8a3-3b7d33aec051", priority = 8, groups = "UC-016")
    public void distributionsAreRecordedOnlyByWhoeverRecordsThePartnersEquity() {
        final @NotNull String project = Projects.approved();
        final @NotNull String table = partnersOf(project, 1000, "A").get("A");
        final @NotNull Map<String, Object> body = Entries.purchaseOf(project, Structure.itemId(project, Structure.DISTRIBUTIONS));
        body.putAll(Map.of("tableId", table, "movement", "minus"));
        body.remove("paymentMethodId");
        refusedAs(Entries.record(People.in(project, "recordRevenue", "chargeAnyAccount").asked(), project, body), 400, "unknownTable");
        Entries.record(People.in(project, "recordPartnersEquity", "chargeAnyAccount").asked(), project, body).then().statusCode(201);
    }

    @Test(description = "Add entrys table list names the built-in items in the callers language and says which item is built in", testName = "60aa775b-294d-4817-9f5e-9c4c35ca9e99", priority = 9, groups = "UC-016")
    public void addEntrysTableListNamesTheBuiltInItemsInTheCallersLanguageAndSaysWhichItemIsBuiltIn() {
        final @NotNull String project = Projects.approved();
        partnersOf(project, 1000, "A");
        final @NotNull JsonPath tables = read("/projects/" + project + "/entry-tables");
        assertEquals(tables.getList("collectMany { it.items }.findAll { it.side == 'partnersEquity' }.collect { it.name }"), List.of(Structure.CAPITAL, Structure.DISTRIBUTIONS));
        assertEquals(tables.getList("collectMany { it.items }.findAll { it.side == 'partnersEquity' }.collect { it.builtIn }"), List.of("capital", "distributions"));
        assertEquals(tables.getList("collectMany { it.items }.findAll { it.side != 'partnersEquity' }.collect { it.builtIn }.unique()"), List.of("none"));
    }
    @Test(description = "A partners distribution table names another capital table on its Edit and what remains follows it", testName = "24b5f372-9b91-4034-8c85-3b8f61d70883", priority = 10, groups = "UC-016")
    public void aPartnersDistributionTableNamesAnotherCapitalTableOnItsEditAndWhatRemainsFollowsIt() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "A", "B");
        final @NotNull String capitalA = Structure.tableId(project, Structure.CAPITAL, "A"), capitalB = Structure.tableId(project, Structure.CAPITAL, "B");
        Entries.moved(project, capitalA, false, 1000);
        Entries.moved(project, capitalB, false, 3000);
        final @NotNull String table = Structure.addDistribution(project, "A", capitalA);
        Entries.distributed(project, table, 100);
        assertEquals(figures(distributionsOf(project), "tables[0].partner.remaining"), List.of("900"));
        final @NotNull String item = Structure.itemId(project, Structure.DISTRIBUTIONS);
        final @NotNull List<Object> ticked = Structure.tablesOf(project, item).getList("[0].columns");
        Structure.editTable(Api.asAdmin(), project, item, table, Map.of("name", "A", "columns", ticked, "capitalTableId", capitalB)).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getString("[0].capitalTableId"), capitalB);
        assertEquals(figures(distributionsOf(project), "tables[0].partner.remaining"), List.of("2900"));
    }

    @Test(description = "A distribution tables Edit is refused a capital table another names or one not of capital and none keeps its own", testName = "3168447a-4056-4cc1-b79c-ec8eb6495c7a", priority = 11,
            groups = "UC-016")
    public void aDistributionTablesEditIsRefusedACapitalTableAnotherNamesOrOneNotOfCapitalAndNoneKeepsItsOwn() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "A", "B");
        final @NotNull String capitalA = Structure.tableId(project, Structure.CAPITAL, "A"), capitalB = Structure.tableId(project, Structure.CAPITAL, "B");
        final @NotNull String table = Structure.addDistribution(project, "A", capitalA);
        Structure.addDistribution(project, "B", capitalB);
        final @NotNull String item = Structure.itemId(project, Structure.DISTRIBUTIONS);
        final @NotNull List<Object> ticked = Structure.tablesOf(project, item).getList("[0].columns");
        refusedAs(Structure.editTable(Api.asAdmin(), project, item, table, Map.of("name", "A", "columns", ticked, "capitalTableId", capitalB)), 409, "capitalTableTaken");
        final @NotNull String iron = Structure.itemId(project, Structure.ITEM);
        refusedAs(Structure.editTable(Api.asAdmin(), project, item, table, Map.of("name", "A", "columns", ticked, "capitalTableId", Structure.firstTableId(project, iron))), 400,
                "invalidCapitalTable");
        refusedAs(Structure.editTable(Api.asAdmin(), project, iron, Structure.firstTableId(project, iron), Map.of("columns", Structure.tablesOf(project, iron).getList("[0].columns"),
                "capitalTableId", capitalA)), 400, "invalidCapitalTable");
        Structure.editTable(Api.asAdmin(), project, item, table, Map.of("name", "A 2", "columns", ticked)).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getList("collect { it.name + ' ' + it.capitalTableId }"), List.of("A 2 " + capitalA, "B " + capitalB));
    }
    @Test(description = "A built-in item is named in the readers language in the entries the approvals their history the History and its report", testName = "f1855dd9-993d-4da5-8c48-4f820f5238e6",
            priority = 12, groups = "UC-016")
    public void aBuiltInItemIsNamedInTheReadersLanguageInTheEntriesTheApprovalsTheirHistoryTheHistoryAndItsReport() {
        final @NotNull String project = Projects.approved(), path = "/projects/" + project;
        Structure.addCapital(project, "A");
        final @NotNull String table = Structure.tableId(project, Structure.CAPITAL, "A");
        Entries.moved(project, table, false, 1000);
        Entries.submit(project, Entries.capital(project, table, Api.asAdmin(), false, 300));
        for (final @NotNull String language : List.of("ar", "en")) {
            final @NotNull String capital = Words.of(language, "items.capital"), named = "A (" + capital + ")";
            assertEquals(readIn(language, path + "/entries").getList("tableName"), List.of(named, named), language);
            assertEquals(readIn(language, path + "/entries/pending").getList("tableName"), List.of(named), language);
            assertEquals(readIn(language, path + "/approvals/history").getList("table"), List.of(named), language);
            assertTrue(readIn(language, path + "/history").getList("about").contains(capital), "History says table A is of " + capital);
            assertEquals(readIn(language, path + "/reports/items/" + Structure.itemId(project, Structure.CAPITAL)).getString("itemName"), capital, language);
        }
    }

    @Test(description = "An item the owner made keeps its own name for an English reader and a language REDIX lacks reads Arabic", testName = "815f0c6c-4814-4bcd-9dfa-6e0490373449",
            priority = 13, groups = "UC-016")
    public void anItemTheOwnerMadeKeepsItsOwnNameForAnEnglishReaderAndALanguageRedixLacksReadsArabic() {
        final @NotNull String project = Projects.approved(), path = "/projects/" + project + "/entries";
        Structure.addCapital(project, "A");
        final @NotNull String moved = Entries.moved(project, Structure.tableId(project, Structure.CAPITAL, "A"), false, 1000), sold = Entries.sold(project, 50);
        assertEquals(readIn("en", path).getString("find { it.id == '" + sold + "' }.tableName"), Structure.SALE);
        assertEquals(readIn("fr", path).getString("find { it.id == '" + moved + "' }.tableName"), "A (" + Structure.CAPITAL + ")");
    }

    @Test(description = "Add entrys tables the categories and the table ticks name a built-in item in the readers language", testName = "589fd141-4542-4958-bd48-ad2a8fd6b7fe",
            priority = 14, groups = "UC-016")
    public void addEntrysTablesTheCategoriesAndTheTableTicksNameABuiltInItemInTheReadersLanguage() {
        final @NotNull String project = Projects.approved(), path = "/projects/" + project;
        partnersOf(project, 1000, "A");
        final @NotNull String builtIns = "collectMany { it.items }.findAll { it.side == 'partnersEquity' }.name";
        for (final @NotNull String language : List.of("ar", "en")) {
            final @NotNull List<String> named = List.of(Words.of(language, "items.capital"), Words.of(language, "items.distributions"));
            assertEquals(readIn(language, path + "/entry-tables").getList(builtIns), named, language);
            assertEquals(readIn(language, path + "/categories").getList(builtIns), named, language);
            assertEquals(readIn(language, path + "/tables").getList(builtIns), named, language);
        }
    }

    @Test(description = "An item the owner made keeps its own name for an English reader in Add entrys tables the categories and the table ticks", testName = "9f19f671-0f31-476c-b412-50fb42788aa6",
            priority = 15, groups = "UC-016")
    public void anItemTheOwnerMadeKeepsItsOwnNameForAnEnglishReaderInAddEntrysTablesTheCategoriesAndTheTableTicks() {
        final @NotNull String path = "/projects/" + Projects.approved();
        final @NotNull String made = "collectMany { it.items }.findAll { it.side != 'partnersEquity' }.name";
        for (final @NotNull String route : List.of("/entry-tables", "/categories", "/tables")) {
            assertTrue(readIn("en", path + route).getList(made).contains(Structure.ITEM), route);
        }
    }

    @Test(description = "The designs five stages give the lines under every partners table and the summarys from the first sale to the last payout", testName = "87ac92a9-0f60-4e55-bf5f-82a54c80635d",
            priority = 18, groups = "UC-016")
    public void theDesignsFiveStagesGiveTheLinesUnderEveryPartnersTableAndTheSummarysFromTheFirstSaleToTheLastPayout() {
        final @NotNull String project = Projects.approved();
        final @NotNull Map<String, Integer> capitals = Map.of("A", 500_000, "B", 300_000, "C", 150_000, "D", 50_000);
        final @NotNull Map<String, String> payouts = new HashMap<>();
        Structure.addCapital(project, STAGED.toArray(String[]::new));
        for (final @NotNull String partner : STAGED) {
            final @NotNull String table = Structure.tableId(project, Structure.CAPITAL, partner);
            Entries.moved(project, table, false, capitals.get(partner));
            payouts.put(partner, Structure.addDistribution(project, partner, table));
        }
        Entries.approve(project, Entries.revenue(project, Structure.TAX_REFUND, 30_000));
        unitSold(project, 5_000, 445_000, 10_000);
        Entries.approved(project, Map.of("amount", 1_100_000));
        atStage(project, 1, List.of(List.of("500000", "50", "-63", "-315000", "185000", "0", "185000"), List.of("300000", "30", "-63", "-189000", "111000", "0", "111000"),
                List.of("150000", "15", "-63", "-94500", "55500", "0", "55500"), List.of("50000", "5", "-63", "-31500", "18500", "0", "18500")), List.of("-630000", "0", "370000"));
        unitSold(project, 5_000, 445_000, 10_000);
        unitSold(project, 0, 420_000, 0);
        unitSold(project, 0, 430_000, 10_000);
        atStage(project, 2, List.of(List.of("500000", "50", "65", "325000", "825000", "0", "825000"), List.of("300000", "30", "65", "195000", "495000", "0", "495000"),
                List.of("150000", "15", "65", "97500", "247500", "0", "247500"), List.of("50000", "5", "65", "32500", "82500", "0", "82500")), List.of("650000", "0", "1650000"));
        Entries.distributed(project, payouts.get("A"), 400_000);
        Entries.distributed(project, payouts.get("A"), 200_000);
        Entries.distributed(project, payouts.get("B"), 360_000);
        Entries.distributed(project, payouts.get("C"), 180_000);
        Entries.distributed(project, payouts.get("D"), 60_000);
        atStage(project, 3, List.of(List.of("500000", "50", "65", "325000", "825000", "600000", "225000"), List.of("300000", "30", "65", "195000", "495000", "360000", "135000"),
                List.of("150000", "15", "65", "97500", "247500", "180000", "67500"), List.of("50000", "5", "65", "32500", "82500", "60000", "22500")), List.of("650000", "1200000", "450000"));
        Entries.approved(project, Map.of("amount", 20_000));
        atStage(project, 4, List.of(List.of("500000", "50", "63", "315000", "815000", "600000", "215000"), List.of("300000", "30", "63", "189000", "489000", "360000", "129000"),
                List.of("150000", "15", "63", "94500", "244500", "180000", "64500"), List.of("50000", "5", "63", "31500", "81500", "60000", "21500")), List.of("630000", "1200000", "430000"));
        Entries.distributed(project, payouts.get("A"), 215_000);
        Entries.distributed(project, payouts.get("B"), 129_000);
        Entries.distributed(project, payouts.get("C"), 64_500);
        Entries.distributed(project, payouts.get("D"), 21_500);
        atStage(project, 5, List.of(List.of("500000", "50", "63", "315000", "815000", "815000", "0"), List.of("300000", "30", "63", "189000", "489000", "489000", "0"),
                List.of("150000", "15", "63", "94500", "244500", "244500", "0"), List.of("50000", "5", "63", "31500", "81500", "81500", "0")), List.of("630000", "1630000", "0"));
        assertEquals(Accounts.balanceOf(project, Accounts.bank(project)), 0.0, "the last payout empties the account");
    }

    /** The partners of the design's five stages, in the order their tables were added (redix-api #226 A5). */
    private static final @NotNull List<String> STAGED = List.of("A", "B", "C", "D");

    /**
     * A unit of the design's sold on البيع, each part sent and approved: its deposit, none when 0, its cheque, and the broker's commission passed on
     * out of it, none when 0, as «سحب مبلغ» in the same table (redix-api #226 A5).
     */
    private static void unitSold(final @NotNull String projectId, final int deposit, final int cheque, final int commission) {
        for (final @NotNull Map.Entry<Integer, String> part : List.of(Map.entry(deposit, "plus"), Map.entry(cheque, "plus"), Map.entry(commission, "minus"))) {
            if (part.getKey() > 0) {
                final @NotNull Map<String, Object> body = Entries.purchaseOf(projectId, Structure.itemId(projectId, Structure.SALE));
                body.remove("paymentMethodId");
                body.putAll(Map.of("amount", part.getKey(), "movement", part.getValue(), "submit", true));
                Entries.approve(projectId, Entries.record(Api.asAdmin(), projectId, body).then().statusCode(201).extract().path("id"));
            }
        }
    }

    /**
     * What the report of توزيعات الأرباح says under each of STAGED's tables at the design's stage, its capital, share, profit rate, profit, what is
     * due, what was taken and what is left, and what the summary says of the net profit, the distributions and the surplus (redix-api #226 A5).
     */
    private static void atStage(final @NotNull String projectId, final int stage, final @NotNull List<List<String>> lines, final @NotNull List<String> summary) {
        final @NotNull JsonPath report = distributionsOf(projectId);
        for (int at = 0; at < STAGED.size(); at++) {
            final @NotNull String of = "tables.find { it.name == '" + STAGED.get(at) + "' }.";
            assertEquals(figures(report, of + "partner.capital", of + "partner.share", of + "partner.rate", of + "partner.profit", of + "partner.due", of + "total",
                    of + "partner.remaining"), lines.get(at), "stage " + stage + ", " + STAGED.get(at));
        }
        assertEquals(figures(summaryOf(projectId), "netProfit", "distributions", "surplus"), summary, "stage " + stage);
    }

    /** A payout of amount the admin recorded in the distribution table tableId, which asks no «نوع الحركة», «مرتجع» under returnedKey ticked or not, sent and approved. */
    private static @NotNull String paidOut(final @NotNull String projectId, final @NotNull String tableId, final @NotNull String returnedKey, final boolean returned, final int amount) {
        final @NotNull String entryId = Entries.record(Api.asAdmin(), projectId, Map.of("id", UUID.randomUUID().toString(), "tableId", tableId, "itemId",
                Structure.itemId(projectId, Structure.DISTRIBUTIONS), "accountId", Accounts.bank(projectId), "date", Projects.today().toString(), "description", "Payout", "amount", amount,
                "columnValues", returned ? Map.of(returnedKey, "true") : Map.of())).then().statusCode(201).extract().path("id");
        Entries.submit(projectId, entryId);
        Entries.approve(projectId, entryId);
        return entryId;
    }

    /** The partner's table «A» of توزيعات الأرباح, for their capital table capitalTableId, saved ticking ticks as its minus column; what it answers. */
    private static @NotNull Response savedTicking(final @NotNull String projectId, final @NotNull String tableId, final @NotNull String capitalTableId,
            final @NotNull List<Map<String, Object>> ticks) {
        return Structure.editTable(Api.asAdmin(), projectId, Structure.itemId(projectId, Structure.DISTRIBUTIONS), tableId, Map.of("name", "A", "columns", ticks, "capitalTableId",
                capitalTableId));
    }

    /** The payout's amount, its movement type and what it keeps under key. */
    private static @NotNull List<Object> kept(final @NotNull String projectId, final @NotNull String entryId, final @NotNull String key) {
        final @NotNull JsonPath read = Entries.read(projectId, entryId);
        return List.of(read.getDouble("entry.amount"), read.getString("entry.movement"), String.valueOf(new JsonPath(read.getString("entry.columnValues")).getString(key)));
    }

    @Test(description = "A payout is taken out of its account with no movement type and ticked returned it comes back", testName = "ca5a3111-5af2-40dd-8279-29a9d229a38f", priority = 16, groups = "UC-016")
    public void aPayoutIsTakenOutOfItsAccountWithNoMovementTypeAndTickedReturnedItComesBack() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "A");
        final @NotNull String capital = Structure.tableId(project, Structure.CAPITAL, "A");
        Entries.moved(project, capital, false, 1000);
        final @NotNull String returnedId = Structure.newColumn(project, "مرتجع", "toggle");
        final @NotNull String table = given(Api.asAdmin()).body(Map.of("name", "A", "columns", List.of(Map.of("columnId", returnedId, "isRequired", false)), "capitalTableId", capital))
                .post("/projects/" + project + "/items/" + Structure.itemId(project, Structure.DISTRIBUTIONS) + "/tables").then().statusCode(201).extract().path("id");
        final @NotNull String returnedKey = Structure.key(project, "مرتجع");
        paidOut(project, table, returnedKey, false, 300);
        assertEquals(Accounts.balanceOf(project, Accounts.bank(project)), 700.0, "300 paid out of 1,000");
        paidOut(project, table, returnedKey, true, 100);
        assertEquals(Accounts.balanceOf(project, Accounts.bank(project)), 800.0, "100 of it came back");
        assertEquals(figures(summaryOf(project), "capital", "distributions", "surplus"), List.of("1000", "200", "800"));
        assertEquals(figures(distributionsOf(project), "tables[0].rows[0].amount", "tables[0].rows[1].amount", "tables[0].total", "tables[0].partner.remaining"),
                List.of("300", "-100", "200", "800"));
    }

    @Test(description = "A distribution tables swap hands a payout that came back over as a deposit and back again and no balance moves", testName = "764220f2-6d84-43cd-bce7-7f78ad4d6d36", priority = 17,
            groups = "UC-016")
    public void aDistributionTablesSwapHandsAPayoutThatCameBackOverAsADepositAndBackAgainAndNoBalanceMoves() {
        final @NotNull String project = Projects.approved();
        Structure.addCapital(project, "A");
        final @NotNull String capital = Structure.tableId(project, Structure.CAPITAL, "A");
        Entries.moved(project, capital, false, 1000);
        final @NotNull String returnedId = Structure.newColumn(project, "مرتجع", "toggle"), movementId = Structure.columnId(project, Structure.MOVEMENT_TYPE);
        final @NotNull String table = given(Api.asAdmin()).body(Map.of("name", "A", "columns", List.of(Map.of("columnId", returnedId, "isRequired", false)), "capitalTableId", capital))
                .post("/projects/" + project + "/items/" + Structure.itemId(project, Structure.DISTRIBUTIONS) + "/tables").then().statusCode(201).extract().path("id");
        final @NotNull String key = Structure.key(project, "مرتجع");
        final @NotNull String out = paidOut(project, table, key, false, 300), back = paidOut(project, table, key, true, 100);
        savedTicking(project, table, capital, List.of(Map.of("columnId", movementId, "isRequired", false))).then().statusCode(200);
        assertEquals(kept(project, back, key), List.of(-100.0, "plus", "null"), "came back, so «إضافة مبلغ»");
        assertEquals(kept(project, out, key), List.of(300.0, "none", "null"), "a payout with no movement is kept as typed");
        assertEquals(Accounts.balanceOf(project, Accounts.bank(project)), 800.0);
        refusedAs(savedTicking(project, table, capital, List.of()), 409, "minusCounted");
        savedTicking(project, table, capital, List.of(Map.of("columnId", returnedId, "isRequired", false))).then().statusCode(200);
        assertEquals(kept(project, back, key), List.of(-100.0, "none", "true"), "«إضافة مبلغ» goes back as «مرتجع» ticked");
        assertEquals(kept(project, out, key), List.of(300.0, "none", "null"));
        assertEquals(Accounts.balanceOf(project, Accounts.bank(project)), 800.0);
    }
}
