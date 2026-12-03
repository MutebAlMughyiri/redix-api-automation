// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redixapi;

import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jetbrains.annotations.NotNull;
import org.testng.annotations.Test;
import redix.support.Api;
import redix.support.Contracts;
import redix.support.Entries;
import redix.support.History;
import redix.support.People;
import redix.support.People.Person;
import redix.support.Projects;
import redix.support.Structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class ManageCategoriesAndItemsTest {
    private static @NotNull Response asAdmin(final @NotNull String method, final @NotNull String path, final @NotNull Object body) {
        return given(Api.asAdmin()).body(body).request(method, path);
    }

    private static @NotNull Response changeType(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String type) {
        return asAdmin("PUT", "/projects/" + projectId + "/items/" + itemId + "/type", Map.of("type", type,
                "setId", Structure.setId(projectId, Structure.PURCHASES_SET), "contractsSetId", Structure.setId(projectId, Structure.PAYMENTS_SET)));
    }

    private static @NotNull String addItem(final @NotNull String projectId, final @NotNull String categoryId, final @NotNull String name, final @NotNull String type) {
        return Structure.addItem(Api.asAdmin(), projectId, categoryId, name, type).then().statusCode(201).extract().path("id");
    }

    private static @NotNull String addCategory(final @NotNull String projectId, final @NotNull String name) {
        return asAdmin("POST", "/projects/" + projectId + "/categories", Map.of("name", name, "isRevenue", false)).then().statusCode(201).extract().path("id");
    }

    private static @NotNull JsonPath entryTables(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return given(as).get("/projects/" + projectId + "/entry-tables").then().statusCode(200).extract().jsonPath();
    }

    private static @NotNull List<String> offeredItemNames(final @NotNull String projectId, final @NotNull String itemType) {
        return given(Api.asAdmin()).get("/projects/" + projectId + "/categories/offered?itemType=" + itemType).then().statusCode(200).extract().path("collectMany { it.items }.name");
    }

    private static @NotNull List<String> enteredItemIds(final @NotNull RequestSpecification as, final @NotNull String projectId) {
        return entryTables(as, projectId).getList("collectMany { it.items }.id");
    }

    private static @NotNull String generalOf(final @NotNull String projectId, final @NotNull String itemId) {
        return Structure.tablesOf(projectId, itemId).getString("find { it.kind == 'general' }.id");
    }

    private static void refusedAs(final @NotNull Response answer, final int status, final @NotNull String code) {
        answer.then().statusCode(status).body("code", equalTo(code));
    }

    private static @NotNull Response move(final @NotNull String projectId, final @NotNull String itemId, final @NotNull String categoryId) {
        return asAdmin("PUT", "/projects/" + projectId + "/items/" + itemId + "/category", categoryId.isEmpty() ? Map.of() : Map.of("categoryId", categoryId));
    }

    @Test(description = "An item a contract names keeps its type", testName = "4a606dd6-be2e-403e-8487-749fe3d3b7d2", priority = 1)
    public void anItemAContractNamesKeepsItsType() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.CONTRACTOR_PAYMENTS);
        Contracts.add(project, item, "Contractor Co");
        refusedAs(changeType(project, item, "purchases"), 409, "itemHasContract");
        assertEquals(Structure.item(project, Structure.CONTRACTOR_PAYMENTS).get("type"), "contractorPayments");
    }

    @Test(description = "A capital item stays one while partners are its tables and takes no sub table", testName = "7b212b86-c05a-448e-a888-d51b2da70898", priority = 2)
    public void aCapitalItemStaysOneWhilePartnersAreItsTablesAndTakesNoSubTable() {
        final @NotNull String project = Projects.approved("Partner One");
        final @NotNull String capital = Structure.itemId(project, Structure.CAPITAL);
        refusedAs(changeType(project, capital, "sale"), 409, "itemHasPartners");
        refusedAs(asAdmin("POST", "/projects/" + project + "/items/" + capital + "/subgroups", Map.of("name", "Extra")), 400, "itemTakesNoPurchases");
        assertEquals(Structure.tablesOf(project, capital).getList("kind"), List.of("partner"));
    }

    @Test(description = "A new project holds ras al mal alone standing by itself on the revenue side with a list and a set of its own", testName = "34c2ece3-c74b-4478-8c57-29ccb2ea52de", priority = 3)
    public void aNewProjectHoldsRasAlMalAloneStandingByItselfOnTheRevenueSideWithAListAndASetOfItsOwn() {
        final @NotNull String project = Projects.started();
        final @NotNull JsonPath lines = Structure.of(project);
        assertEquals(lines.getList("collect { it.name + ' ' + it.isRevenue + ' ' + it.standsAlone }"), List.of(Structure.CAPITAL + " true true"));
        assertEquals(lines.getList("collectMany { it.items }.type"), List.of("capital"));
        assertTrue(lines.getBoolean("[0].items[0].showsTablePercentages"), "its sheet gives each partner's share");
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/column-sets").then().statusCode(200).extract().path("name"), List.of(Structure.CAPITAL_SET));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/lists").then().statusCode(200).extract().path("collect { it.name + ' ' + it.choices.name }"),
                List.of(Structure.MOVEMENT_TYPE + " [إضافة مبلغ, سحب مبلغ]"));
        assertEquals(given(Api.asAdmin()).get("/projects/" + project + "/payment-methods").then().statusCode(200).extract().jsonPath().getList("$"), List.of());
    }

    @Test(description = "A project has one capital item so no second one shows one partners balance", testName = "20d4ff05-759e-4edc-a19d-038179dbf464", priority = 4)
    public void aProjectHasOneCapitalItemSoNoSecondOneShowsOnePartnersBalance() {
        final @NotNull String project = Projects.approved();
        refusedAs(Structure.addItem(Api.asAdmin(), project, "", "Second capital", "capital"), 409, "capitalItemExists");
        refusedAs(changeType(project, Structure.itemId(project, Structure.SALE), "capital"), 409, "capitalItemExists");
        assertEquals(Structure.of(project).getList("collectMany { it.items }.findAll { it.type == 'capital' }").size(), 1);
    }

    @Test(description = "Ras al mals tables show every partner to whoever manages users their own to a partner and to anyone else those ticked for them", testName = "3ce63de0-c0fb-4f7c-b453-be5e08e5ae70", priority = 5)
    public void rasAlMalsTablesShowEveryPartnerToWhoeverManagesUsersTheirOwnToAPartnerAndToAnyoneElseThoseTickedForThem() {
        final @NotNull String project = Projects.approved("Partner One", "Partner Two");
        final @NotNull String capital = Structure.itemId(project, Structure.CAPITAL);
        final @NotNull String partnerOne = Structure.tablesOf(project, capital).getString("find { it.name == 'Partner One' }.id");
        final @NotNull String partnerTwo = Structure.tablesOf(project, capital).getString("find { it.name == 'Partner Two' }.id");
        final @NotNull Person manager = People.in(project, "manageUsers");
        final @NotNull Person partner = People.in(project);
        final @NotNull Person reader = People.in(project);
        given(Api.asAdmin()).body(Map.of("name", "Partner One", "userId", partner.id())).put("/projects/" + project + "/partners/" + partnerOne).then().statusCode(200);
        final @NotNull String tables = "/projects/" + project + "/items/" + capital + "/tables";
        assertEquals(given(reader.asked()).get(tables).then().statusCode(200).extract().path("name"), List.of("Partner One", "Partner Two"));
        for (final @NotNull Person person : List.of(manager, partner, reader)) {
            People.seeTables(project, person.id(), false, partnerOne, partnerTwo).then().statusCode(200);
        }
        assertEquals(given(manager.asked()).get(tables).then().statusCode(200).extract().path("name"), List.of("Partner One", "Partner Two"));
        assertEquals(given(partner.asked()).get(tables).then().statusCode(200).extract().path("name"), List.of("Partner One"));
        assertEquals(given(reader.asked()).get(tables).then().statusCode(200).extract().path("name"), List.of());
    }

    @Test(description = "Revenue goes into every revenue item but ras al mal and a partner into nothing else", testName = "6c3f80a3-e421-4a2c-98ae-b1652a26ff6e", priority = 6)
    public void revenueGoesIntoEveryRevenueItemButRasAlMalAndAPartnerIntoNothingElse() {
        final @NotNull String project = Projects.approved("Partner One");
        final @NotNull List<String> revenue = offeredItemNames(project, "sale");
        assertTrue(revenue.containsAll(List.of("البيع", "استرجاع الضرائب", "إيرادات أخرى")) && !revenue.contains(Structure.CAPITAL), "revenue offers " + revenue);
        final @NotNull JsonPath entered = entryTables(Api.asAdmin(), project);
        assertEquals(entered.getList("collectMany { it.items }.find { it.name == '" + Structure.CAPITAL + "' }.tables.kind"), List.of("partner"));
        assertFalse(entered.getList("collectMany { it.items }.findAll { it.name != '" + Structure.CAPITAL + "' }.collectMany { it.tables }.kind").contains("partner"));
    }

    @Test(description = "Land cost can be recorded because its category holds one item of both types", testName = "c268fdce-dccb-4e3d-b317-73e0e58be5c3", priority = 7)
    public void landCostCanBeRecordedBecauseItsCategoryHoldsOneItemOfBothTypes() {
        final @NotNull String project = Projects.approved();
        final @NotNull JsonPath structure = Structure.of(project);
        assertEquals(structure.getList("find { it.name == 'تكلفة الأراضي' }.items.collect { it.name + ' ' + it.type }"), List.of("تكلفة الأرض both"));
        final @NotNull String land = structure.getString("find { it.name == 'تكلفة الأراضي' }.items[0].id");
        Entries.draftIn(project, land, generalOf(project, land));
    }

    @Test(description = "A subgroup no entry uses is removed", testName = "8d419d17-129c-4f0c-a7d5-5c6e927ae22b", priority = 8)
    public void aSubgroupNoEntryUsesIsRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        final @NotNull String subgroup = Structure.addSubgroup(project, item, "Villa 1");
        given(Api.asAdmin()).delete("/projects/" + project + "/items/" + item + "/subgroups/" + subgroup).then().statusCode(200);
        assertEquals(Structure.item(project, Structure.BOTH).get("subgroups").toString(), "[{id=" + Structure.tablesOf(project, item).getString("[0].id") + ", name=}]");
    }

    @Test(description = "A subgroup added after a removal still goes last", testName = "1f9676c4-cf82-4761-a8a6-04d2afbe4b17", priority = 9)
    public void aSubgroupAddedAfterARemovalStillGoesLast() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        final @NotNull String first = Structure.addSubgroup(project, item, "Villa 1");
        Structure.addSubgroup(project, item, "Villa 2");
        given(Api.asAdmin()).delete("/projects/" + project + "/items/" + item + "/subgroups/" + first).then().statusCode(200);
        Structure.addSubgroup(project, item, "Villa 1");
        assertEquals(Structure.tablesOf(project, item).getList("name"), List.of(Structure.BOTH, "Villa 2", "Villa 1"));
    }

    @Test(description = "A subgroup an entry uses is not removed", testName = "379252f5-42ad-4e5b-a45c-9f72c25b4f47", priority = 10)
    public void aSubgroupAnEntryUsesIsNotRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        final @NotNull String subgroup = Structure.addSubgroup(project, item, "Villa 1");
        Entries.draftIn(project, item, subgroup);
        refusedAs(given(Api.asAdmin()).delete("/projects/" + project + "/items/" + item + "/subgroups/" + subgroup), 409, "subgroupInUse");
    }

    @Test(description = "The general subgroup is never removed", testName = "3e30255c-034f-46cb-9624-07d2c77e7fa1", priority = 11)
    public void theGeneralSubgroupIsNeverRemoved() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        refusedAs(given(Api.asAdmin()).delete("/projects/" + project + "/items/" + item + "/subgroups/" + generalOf(project, item)), 409, "generalSubgroup");
    }

    @Test(description = "An items tables are reordered as one list the general one too", testName = "41750933-8228-4de6-a2e6-1382d4953abe", priority = 12)
    public void anItemsTablesAreReorderedAsOneListTheGeneralOneToo() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        final @NotNull String general = generalOf(project, item);
        final @NotNull String first = Structure.addSubgroup(project, item, "Villa 1");
        final @NotNull String contract = Contracts.add(project, item, "Contractor Co");
        final @NotNull List<String> order = List.of(contract, general, first);
        asAdmin("POST", "/projects/" + project + "/items/" + item + "/tables/reorder", Map.of("ids", order)).then().statusCode(200);
        assertEquals(Structure.tablesOf(project, item).getList("id"), order);
    }

    @Test(description = "An item lists its general table each subgroup and each contract with their entries and a new table goes last", testName = "afa28b04-88ab-4e14-9e51-7bb2149efc0d", priority = 13)
    public void anItemListsItsGeneralTableEachSubgroupAndEachContractWithTheirEntriesAndANewTableGoesLast() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        Structure.addSubgroup(project, item, "Villa 1");
        Contracts.add(project, item, "Contractor Co");
        Structure.addSubgroup(project, item, "Villa 2");
        final @NotNull JsonPath tables = Structure.tablesOf(project, item);
        assertEquals(tables.getList("name"), List.of(Structure.BOTH, "Villa 1", "Contractor Co", "Villa 2"));
        assertEquals(tables.getList("kind").getFirst(), "general");
        assertTrue(tables.getList("count").stream().allMatch(count -> ((Integer) count) == 0));
    }

    @Test(description = "An order of tables names every table exactly once", testName = "40e66a45-b514-4497-8538-f4940b25690e", priority = 14)
    public void anOrderOfTablesNamesEveryTableExactlyOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        final @NotNull String general = generalOf(project, item);
        final @NotNull String first = Structure.addSubgroup(project, item, "Villa 1");
        final @NotNull String reorder = "/projects/" + project + "/items/" + item + "/tables/reorder";
        refusedAs(asAdmin("POST", reorder, Map.of("ids", List.of(general))), 400, "invalidOrder");
        refusedAs(asAdmin("POST", reorder, Map.of("ids", List.of(general, first, first))), 400, "invalidOrder");
        refusedAs(asAdmin("POST", reorder, Map.of("ids", List.of(general, UUID.randomUUID().toString()))), 400, "invalidOrder");
        assertEquals(Structure.tablesOf(project, item).getList("id"), List.of(general, first));
    }

    @Test(description = "One projects routes never reach anothers subgroups", testName = "52371f77-163c-46a2-bb0c-956aaa3c7497", priority = 15)
    public void oneProjectsRoutesNeverReachAnothersSubgroups() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        final @NotNull String theirs = Structure.addSubgroup(other, Structure.itemId(other, Structure.BOTH), "Villa 1");
        asAdmin("PUT", "/projects/" + project + "/items/" + item + "/subgroups/" + theirs, Map.of("name", "Taken")).then().statusCode(404);
        given(Api.asAdmin()).delete("/projects/" + project + "/items/" + item + "/subgroups/" + theirs).then().statusCode(404);
        assertEquals(Structure.tablesOf(other, Structure.itemId(other, Structure.BOTH)).getList("name"), List.of(Structure.BOTH, "Villa 1"));
    }

    @Test(description = "Sub table_an item that takes no purchases has no sub table", testName = "6976695a-8d17-47b3-a786-5266ecaad691", priority = 16)
    public void subTableAnItemThatTakesNoPurchasesHasNoSubTable() {
        final @NotNull String project = Projects.approved();
        refusedAs(asAdmin("POST", "/projects/" + project + "/items/" + Structure.itemId(project, Structure.CONTRACTOR_PAYMENTS) + "/subgroups", Map.of("name", "Villa 1")), 400,
                "itemTakesNoPurchases");
        refusedAs(asAdmin("POST", "/projects/" + project + "/items/" + Structure.itemId(project, Structure.SALE) + "/subgroups", Map.of("name", "Villa 1")), 400, "itemTakesNoPurchases");
    }

    @Test(description = "Sub table_a sub table added is offered and takes a purchase", testName = "45534bbe-7eb9-4c2a-9680-deaa52d75c84", priority = 17)
    public void subTableASubTableAddedIsOfferedAndTakesAPurchase() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        final @NotNull String subgroup = Structure.addSubgroup(project, item, "Villa 1");
        assertTrue(entryTables(Api.asAdmin(), project).getList("collectMany { it.items }.find { it.id == '" + item + "' }.tables.id").contains(subgroup));
        Entries.draftIn(project, item, subgroup);
    }

    @Test(description = "Sub table_an item of contractor payments with a contract may become both", testName = "b4715913-2ed9-4173-aa7c-cb799cc51238", priority = 18)
    public void subTableAnItemOfContractorPaymentsWithAContractMayBecomeBoth() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.CONTRACTOR_PAYMENTS);
        Contracts.add(project, item, "Contractor Co");
        changeType(project, item, "both").then().statusCode(200);
        assertEquals(Structure.item(project, Structure.CONTRACTOR_PAYMENTS).get("type"), "both");
    }

    @Test(description = "Sub table_an item of purchases with an entry may become both", testName = "ef522e84-237b-4a20-a8b9-c6f3a9d9e343", priority = 19)
    public void subTableAnItemOfPurchasesWithAnEntryMayBecomeBoth() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        Entries.draftIn(project, item, generalOf(project, item));
        changeType(project, item, "both").then().statusCode(200);
        assertEquals(Structure.item(project, Structure.PURCHASES).get("type"), "both");
    }

    @Test(description = "An item offers an expense its general table each named one and each active contract in its sheets order", testName = "952c622a-ccbd-45da-a0f6-40aba46380a9", priority = 20)
    public void anItemOffersAnExpenseItsGeneralTableEachNamedOneAndEachActiveContractInItsSheetsOrder() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        final @NotNull String subgroup = Structure.addSubgroup(project, item, "Villa 1");
        final @NotNull String active = Contracts.add(project, item, "Contractor Co");
        final @NotNull String disabled = Contracts.add(project, item, "Gone Co");
        given(Api.asAdmin()).post("/projects/" + project + "/contracts/" + disabled + "/disable").then().statusCode(200);
        assertEquals(entryTables(Api.asAdmin(), project).getList("collectMany { it.items }.find { it.id == '" + item + "' }.tables.id"),
                List.of(generalOf(project, item), subgroup, active));
    }

    @Test(description = "No disabled item or category and no item without a table is offered", testName = "5825d823-7bbc-46e6-b48d-a8a5bdf71a13", priority = 21)
    public void noDisabledItemOrCategoryAndNoItemWithoutATableIsOffered() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        final @NotNull String category = Structure.categoryId(project, "الإشراف");
        final @NotNull List<String> categoryItems = Structure.of(project).getList("find { it.name == 'الإشراف' }.items.id");
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/disable").then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + project + "/categories/" + category + "/disable").then().statusCode(200);
        final @NotNull List<String> offered = enteredItemIds(Api.asAdmin(), project);
        assertFalse(offered.contains(item));
        assertTrue(categoryItems.stream().noneMatch(offered::contains));
        assertFalse(offered.contains(Structure.itemId(project, Structure.CONTRACTOR_PAYMENTS)), "an item of contractor payments with no contract has no table");
        final @NotNull List<String> revenue = List.of(Structure.itemId(project, Structure.SALE));
        assertTrue(enteredItemIds(People.in(project, "recordEntries").asked(), project).stream().noneMatch(revenue::contains));
        assertTrue(enteredItemIds(People.in(project, "recordEntries", "moveMoney").asked(), project).containsAll(revenue));
    }

    @Test(description = "An items type changes while it has no entries and is offered as its new type is", testName = "bf528b3a-49f0-4818-a28b-c70d38c2aee0", priority = 22)
    public void anItemsTypeChangesWhileItHasNoEntriesAndIsOfferedAsItsNewTypeIs() {
        final @NotNull String project = Projects.approved();
        changeType(project, Structure.itemId(project, Structure.PURCHASES), "contractorPayments").then().statusCode(200);
        assertTrue(offeredItemNames(project, "contractorPayments").contains(Structure.PURCHASES));
        assertFalse(offeredItemNames(project, "purchases").contains(Structure.PURCHASES));
    }

    @Test(description = "A changed type is in the history old and new", testName = "20a3d49e-d6ab-43b8-a927-527e9c947728", priority = 23)
    public void aChangedTypeIsInTheHistoryOldAndNew() {
        final @NotNull String project = Projects.approved();
        final @NotNull String name = "Item " + UUID.randomUUID().toString().substring(0, 6);
        final @NotNull String item = addItem(project, addCategory(project, "Category " + UUID.randomUUID().toString().substring(0, 6)), name, "purchases");
        changeType(project, item, "both").then().statusCode(200);
        assertEquals(History.said(Api.asAdmin(), project, "?area=structure").get(0), "changed item " + name);
    }

    @Test(description = "An item with an entry keeps its type", testName = "c942df83-48d7-4e0f-860c-baf0f5f7e9e9", priority = 24)
    public void anItemWithAnEntryKeepsItsType() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        Entries.draftIn(project, item, generalOf(project, item));
        refusedAs(changeType(project, item, "contractorPayments"), 409, "itemHasEntries");
        assertEquals(Structure.item(project, Structure.PURCHASES).get("type"), "purchases");
    }

    @Test(description = "Only finance changes a type and never another projects", testName = "ceb94af0-59d0-4bdf-9b36-2a0828e38895", priority = 25)
    public void onlyFinanceChangesATypeAndNeverAnotherProjects() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        given(People.in(project, "recordEntries").asked()).body(Map.of("type", "both")).put("/projects/" + project + "/items/" + item + "/type").then().statusCode(403);
        changeType(Projects.approved(), item, "both").then().statusCode(404);
        assertEquals(Structure.item(project, Structure.PURCHASES).get("type"), "purchases");
    }

    @Test(description = "A changed type keeps the sets the item has and takes those given for what it needs", testName = "cd0184d9-7bda-43fe-8756-5bd44bc7f0b8", priority = 26)
    public void aChangedTypeKeepsTheSetsTheItemHasAndTakesThoseGivenForWhatItNeeds() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        final @NotNull String own = Structure.setId(project, Structure.REVENUE_SET);
        asAdmin("PUT", "/projects/" + project + "/items/" + item + "/type", Map.of("type", "both", "setId", own)).then().statusCode(404);
        asAdmin("PUT", "/projects/" + project + "/items/" + item + "/type", Map.of("type", "both", "setId", own, "contractsSetId", own)).then().statusCode(200);
        assertEquals(Structure.item(project, Structure.PURCHASES).get("setId"), Structure.setId(project, Structure.PURCHASES_SET), "the set it had");
        assertEquals(Structure.item(project, Structure.PURCHASES).get("contractsSetId"), own, "the set given");
    }

    @Test(description = "Changing a type there and back leaves the item its set", testName = "47f4620a-4403-49fb-8da4-e92ff1bebe34", priority = 27)
    public void changingATypeThereAndBackLeavesTheItemItsSet() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        changeType(project, item, "both").then().statusCode(200);
        changeType(project, item, "purchases").then().statusCode(200);
        assertEquals(Structure.item(project, Structure.PURCHASES).get("setId"), Structure.setId(project, Structure.PURCHASES_SET));
    }

    @Test(description = "An item is added on its side and revenue entry offers every revenue item and no expense one", testName = "36f4c864-2dde-44b6-83d1-41155d6149f9", priority = 28)
    public void anItemIsAddedOnItsSideAndRevenueEntryOffersEveryRevenueItemAndNoExpenseOne() {
        final @NotNull String project = Projects.approved();
        addItem(project, Structure.categoryId(project, "إيرادات أخرى"), "Rent", "otherRevenue");
        final @NotNull List<String> revenue = offeredItemNames(project, "sale");
        assertTrue(revenue.contains("Rent"));
        final @NotNull List<String> expenses = Structure.of(project).getList("collectMany { it.items }.findAll { it.type in ['purchases', 'contractorPayments', 'both'] }.name");
        assertTrue(revenue.stream().noneMatch(expenses::contains), "revenue offers an expense item: " + revenue);
    }

    @Test(description = "Every item has a general subgroup", testName = "7f766d99-eb66-44f0-9100-0b390a64e2a4", priority = 29)
    public void everyItemHasAGeneralSubgroup() {
        final @NotNull List<List<String>> subgroupNames = Structure.of(Projects.approved()).getList("collectMany { it.items }.collect { it.subgroups.name }");
        assertTrue(subgroupNames.stream().allMatch(names -> names.equals(List.of(""))), "items' subgroups " + subgroupNames);
    }

    @Test(description = "An item is added with its type at the end of its category with its general group", testName = "07022213-5818-49b4-bd3f-add2f759ec88", priority = 30)
    public void anItemIsAddedWithItsTypeAtTheEndOfItsCategoryWithItsGeneralGroup() {
        final @NotNull String project = Projects.approved();
        Structure.addItem(Api.asAdmin(), project, Structure.categoryId(project, "الإشراف"), "  Safety  ", "purchases").then().statusCode(201).body("name", equalTo("Safety"))
                .body("type", equalTo("purchases")).body("subgroups.name", equalTo(List.of(""))).body("setId", equalTo(Structure.setId(project, Structure.PURCHASES_SET)));
        assertEquals(Structure.of(project).getList("find { it.name == 'الإشراف' }.items.name").getLast(), "Safety");
    }

    @Test(description = "A waiting or rejected project has no structure to read", testName = "ca7e32cc-2e58-416a-a7c9-c6520a3917b3", priority = 31)
    public void aWaitingOrRejectedProjectHasNoStructureToRead() {
        final @NotNull String waiting = Projects.pending();
        final @NotNull String rejected = Projects.pending();
        asAdmin("POST", "/projects/" + rejected + "/reject", Map.of("reason", "No land deed")).then().statusCode(200);
        given(Api.asAdmin()).get("/projects/" + waiting + "/categories").then().statusCode(403);
        given(Api.asAdmin()).get("/projects/" + rejected + "/categories").then().statusCode(403);
        given(Api.asAdmin()).post("/projects/" + waiting + "/approve").then().statusCode(200);
        assertEquals(Structure.of(waiting).getList("name"), List.of(Structure.CAPITAL));
    }

    @Test(description = "A change in one project leaves other projects alone", testName = "08e83dbd-eca2-4aa0-8b4a-a8aed569af8d", priority = 32)
    public void aChangeInOneProjectLeavesOtherProjectsAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        asAdmin("PUT", "/projects/" + project + "/categories/" + Structure.categoryId(project, "الإشراف"), Map.of("name", "Oversight")).then().statusCode(200);
        addCategory(project, "Custom works");
        assertEquals(Structure.of(other).getList("name"), Structure.LINES);
    }

    @Test(description = "A route of one project never reaches anothers rows", testName = "cddc0cde-8d23-4b95-8c46-b42358521910", priority = 33)
    public void aRouteOfOneProjectNeverReachesAnothersRows() {
        final @NotNull String project = Projects.approved();
        final @NotNull String other = Projects.approved();
        final @NotNull String theirCategory = Structure.categoryId(other, "الإشراف");
        final @NotNull String theirItem = Structure.itemId(other, Structure.PURCHASES);
        asAdmin("PUT", "/projects/" + project + "/categories/" + theirCategory, Map.of("name", "Taken")).then().statusCode(404);
        given(Api.asAdmin()).post("/projects/" + project + "/categories/" + theirCategory + "/disable").then().statusCode(404);
        asAdmin("PUT", "/projects/" + project + "/items/" + theirItem, Map.of("name", "Taken")).then().statusCode(404);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + theirItem + "/disable").then().statusCode(404);
        assertEquals(Structure.of(other).getList("name"), Structure.LINES);
    }

    @Test(description = "The order of categories is the order the report reads", testName = "8a0368a9-77e6-4575-aa6b-1361ea2824ab", priority = 34)
    public void theOrderOfCategoriesIsTheOrderTheReportReads() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = new ArrayList<>(Structure.of(project).getList("findAll { !it.isRevenue }.id"));
        Collections.reverse(ids);
        asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(Structure.of(project).getList("findAll { !it.isRevenue }.id"), ids);
    }

    @Test(description = "The order of items is the order the report reads", testName = "f3609143-e0b3-4fbb-8cc5-7968eb66ed52", priority = 35)
    public void theOrderOfItemsIsTheOrderTheReportReads() {
        final @NotNull String project = Projects.approved();
        final @NotNull String category = Structure.categoryId(project, "العظم");
        final @NotNull List<String> ids = new ArrayList<>(Structure.of(project).getList("find { it.name == 'العظم' }.items.id"));
        Collections.reverse(ids);
        asAdmin("POST", "/projects/" + project + "/categories/" + category + "/items/reorder", Map.of("ids", ids)).then().statusCode(200);
        assertEquals(Structure.of(project).getList("find { it.name == 'العظم' }.items.id"), ids);
    }

    @Test(description = "An order must name every row exactly once", testName = "1268e6dc-f30a-48c8-a4cc-814d4f168f12", priority = 36)
    public void anOrderMustNameEveryRowExactlyOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> ids = Structure.of(project).getList("findAll { !it.isRevenue }.id");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", ids.subList(1, ids.size()))), 400, "invalidOrder");
        final @NotNull List<String> twice = new ArrayList<>(ids);
        twice.add(ids.getFirst());
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", twice)), 400, "invalidOrder");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/reorder", Map.of("ids", Structure.of(project).getList("id"))), 400, "invalidOrder");
        final @NotNull String category = Structure.categoryId(project, "الإشراف");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories/" + category + "/items/reorder", Map.of("ids", List.of(UUID.randomUUID().toString()))), 400, "invalidOrder");
        assertEquals(Structure.of(project).getList("name"), Structure.LINES);
    }

    @Test(description = "A disabled item disappears from entry and stays listed", testName = "39cb2598-ad12-41f0-b475-727b0af2739c", priority = 37)
    public void aDisabledItemDisappearsFromEntryAndStaysListed() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/disable").then().statusCode(200);
        assertFalse(enteredItemIds(Api.asAdmin(), project).contains(item));
        assertEquals(Structure.item(project, Structure.PURCHASES).get("isActive"), false);
    }

    @Test(description = "No item is ever deleted", testName = "796448d9-5db2-4389-9db2-a15c8f4b0e51", priority = 38)
    public void noItemIsEverDeleted() {
        final @NotNull String project = Projects.approved();
        given(Api.asAdmin()).delete("/projects/" + project + "/items/" + Structure.itemId(project, Structure.PURCHASES)).then().statusCode(405);
        assertEquals(Structure.of(project).getList("name"), Structure.LINES);
    }

    @Test(description = "A disabled category takes its items out of entry and stays listed", testName = "fb5abc46-2bd1-4441-a3c4-95c6c7ba3446", priority = 39)
    public void aDisabledCategoryTakesItsItemsOutOfEntryAndStaysListed() {
        final @NotNull String project = Projects.approved();
        final @NotNull List<String> items = Structure.of(project).getList("find { it.name == 'العظم' }.items.id");
        given(Api.asAdmin()).post("/projects/" + project + "/categories/" + Structure.categoryId(project, "العظم") + "/disable").then().statusCode(200);
        assertTrue(items.stream().noneMatch(enteredItemIds(Api.asAdmin(), project)::contains));
        assertEquals(Structure.of(project).getString("find { it.name == 'العظم' }.isActive"), "false");
    }

    @Test(description = "A disabled item comes back when enabled", testName = "32850aba-f7ec-41d5-8c39-4f23dc17ae82", priority = 40)
    public void aDisabledItemComesBackWhenEnabled() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/disable").then().statusCode(200);
        given(Api.asAdmin()).post("/projects/" + project + "/items/" + item + "/enable").then().statusCode(200);
        assertTrue(enteredItemIds(Api.asAdmin(), project).contains(item));
        assertEquals(Structure.item(project, Structure.PURCHASES).get("isActive"), true);
    }

    @Test(description = "A purchases item is not offered for contractor payments", testName = "062c8c7d-f94f-4658-9af1-8c48bba6627c", priority = 41)
    public void aPurchasesItemIsNotOfferedForContractorPayments() {
        final @NotNull String project = Projects.approved();
        assertFalse(offeredItemNames(project, "contractorPayments").contains(Structure.PURCHASES));
        assertTrue(offeredItemNames(project, "purchases").contains(Structure.PURCHASES));
    }

    @Test(description = "A contractor payments item is not offered for purchases", testName = "ab91d5fc-b11d-449c-abce-85f50f3eda0b", priority = 42)
    public void aContractorPaymentsItemIsNotOfferedForPurchases() {
        final @NotNull String project = Projects.approved();
        assertFalse(offeredItemNames(project, "purchases").contains(Structure.CONTRACTOR_PAYMENTS));
        assertTrue(offeredItemNames(project, "contractorPayments").contains(Structure.CONTRACTOR_PAYMENTS));
        given(Api.asAdmin()).get("/projects/" + project + "/categories/offered?itemType=sideways").then().statusCode(400);
    }

    @Test(description = "A new item is offered to field at once", testName = "de7dc3b8-cd9b-4506-b7e2-1879315346f6", priority = 43)
    public void aNewItemIsOfferedToFieldAtOnce() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person field = People.in(project, "recordEntries");
        final @NotNull String item = addItem(project, Structure.categoryId(project, "الإشراف"), "Safety", "purchases");
        assertTrue(enteredItemIds(field.asked(), project).contains(item));
    }

    @Test(description = "A category an item or a subgroup needs a name of at most100 characters", testName = "ee865f9e-e950-40b5-ac2c-f2833899070d", priority = 44)
    public void aCategoryAnItemOrASubgroupNeedsANameOfAtMost100Characters() {
        final @NotNull String project = Projects.approved();
        final @NotNull String category = Structure.categoryId(project, "الإشراف");
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "  " + "c".repeat(100) + "  ", "isRevenue", false)).then().statusCode(201).body("name", equalTo("c".repeat(100)));
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "c".repeat(101), "isRevenue", false)), 400, "invalidName");
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "   ", "isRevenue", false)), 400, "invalidName");
        refusedAs(Structure.addItem(Api.asAdmin(), project, category, "i".repeat(101), "both"), 400, "invalidName");
        refusedAs(asAdmin("POST", "/projects/" + project + "/items/" + item + "/subgroups", Map.of("name", "s".repeat(101))), 400, "invalidName");
        refusedAs(asAdmin("PUT", "/projects/" + project + "/items/" + item, Map.of("name", "")), 400, "invalidName");
        Structure.addSubgroup(project, item, "s".repeat(100));
    }

    @Test(description = "The general subgroup has no name to change", testName = "685d6eaf-1830-4583-90da-152991819b06", priority = 45)
    public void theGeneralSubgroupHasNoNameToChange() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        refusedAs(asAdmin("PUT", "/projects/" + project + "/items/" + item + "/subgroups/" + generalOf(project, item), Map.of("name", "General")), 409, "generalSubgroup");
    }

    @Test(description = "Everyone with access reads the structure and only finance changes it", testName = "4c1ca8b1-c36b-4852-a5bb-0c9778d0bf13", priority = 46)
    public void everyoneWithAccessReadsTheStructureAndOnlyFinanceChangesIt() {
        final @NotNull String project = Projects.approved();
        final @NotNull Person reader = People.in(project);
        given(reader.asked()).get("/projects/" + project + "/categories").then().statusCode(200).body("name", equalTo(Structure.LINES));
        given(reader.asked()).body(Map.of("name", "Custom works", "isRevenue", false)).post("/projects/" + project + "/categories").then().statusCode(403);
        given(People.in(project, "manageStructure").asked()).body(Map.of("name", "Custom works", "isRevenue", false)).post("/projects/" + project + "/categories").then().statusCode(201);
        given(People.in(Projects.approved()).asked()).get("/projects/" + project + "/categories").then().statusCode(403);
    }

    @Test(description = "A finished project refuses every change and stays readable", testName = "257818a8-e014-4f01-b909-896671373ccb", priority = 47)
    public void aFinishedProjectRefusesEveryChangeAndStaysReadable() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.BOTH);
        given(Api.asAdmin()).post("/projects/" + project + "/close").then().statusCode(200);
        refusedAs(asAdmin("POST", "/projects/" + project + "/categories", Map.of("name", "Custom works", "isRevenue", false)), 409, "projectFinished");
        refusedAs(asAdmin("PUT", "/projects/" + project + "/items/" + item, Map.of("name", "Renamed")), 409, "projectFinished");
        refusedAs(asAdmin("POST", "/projects/" + project + "/items/" + item + "/subgroups", Map.of("name", "Villa 1")), 409, "projectFinished");
        refusedAs(changeType(project, item, "purchases"), 409, "projectFinished");
        assertEquals(Structure.of(project).getList("name"), Structure.LINES);
    }

    @Test(description = "The expenses are listed first and the revenue after each in its order", testName = "171c5689-4a33-41f3-b452-214d9e7106d2", priority = 48)
    public void theExpensesAreListedFirstAndTheRevenueAfterEachInItsOrder() {
        final @NotNull JsonPath structure = Structure.of(Projects.approved());
        assertEquals(structure.getList("name"), Structure.LINES);
        assertEquals(structure.getList("isRevenue"), List.of(false, false, false, false, false, true, true, true, true));
        assertEquals(structure.getList("collect { it.items.size() }"), List.of(1, 6, 9, 14, 2, 1, 1, 1, 1));
    }

    @Test(description = "An item added standing alone is a line of its side by itself", testName = "1387f9dc-25e7-40cc-b80c-cf7bf454d4af", priority = 49)
    public void anItemAddedStandingAloneIsALineOfItsSideByItself() {
        final @NotNull String project = Projects.approved();
        Structure.addItem(Api.asAdmin(), project, "", "Guarding", "purchases").then().statusCode(201);
        Structure.addItem(Api.asAdmin(), project, "", "Rent", "otherRevenue").then().statusCode(201);
        final @NotNull JsonPath lines = Structure.of(project);
        assertEquals(lines.getList("findAll { it.standsAlone }.collect { it.name + ' ' + it.isRevenue }"), List.of("Guarding false", Structure.CAPITAL + " true", "Rent true"));
        final @NotNull JsonPath summary = given(Api.asAdmin()).get("/projects/" + project + "/summary").then().statusCode(200).extract().jsonPath();
        assertTrue(summary.prettify().contains("Guarding") && summary.prettify().contains("Rent"), summary.prettify());
    }

    @Test(description = "An item goes to a category of its side alone", testName = "8cecba76-4acc-48cd-9437-c27e6c22b195", priority = 50)
    public void anItemGoesToACategoryOfItsSideAlone() {
        final @NotNull String project = Projects.approved();
        final @NotNull String expenses = Structure.categoryId(project, "الإشراف");
        final @NotNull String revenue = Structure.categoryId(project, "إيرادات أخرى");
        refusedAs(Structure.addItem(Api.asAdmin(), project, revenue, "Guarding", "purchases"), 409, "itemOfOtherSide");
        refusedAs(Structure.addItem(Api.asAdmin(), project, expenses, "Rent", "otherRevenue"), 409, "itemOfOtherSide");
        refusedAs(move(project, Structure.itemId(project, Structure.PURCHASES), revenue), 409, "itemOfOtherSide");
        refusedAs(changeType(project, Structure.itemId(project, "الخرسانة"), "sale"), 409, "itemOfOtherSide");
    }

    @Test(description = "An item moves into and out of a category of its side at any time", testName = "da3becfd-7e19-43a2-b03b-b5ea16b26a5c", priority = 51)
    public void anItemMovesIntoAndOutOfACategoryOfItsSideAtAnyTime() {
        final @NotNull String project = Projects.approved();
        final @NotNull String item = Structure.itemId(project, Structure.PURCHASES);
        Entries.draftIn(project, item, generalOf(project, item));
        move(project, item, Structure.categoryId(project, "الإشراف")).then().statusCode(200);
        assertEquals(Structure.of(project).getList("find { it.name == 'الإشراف' }.items.name").getLast(), Structure.PURCHASES);
        move(project, item, "").then().statusCode(200);
        assertTrue(Structure.of(project).getBoolean("find { it.name == '" + Structure.PURCHASES + "' }.standsAlone"));
        move(project, item, UUID.randomUUID().toString()).then().statusCode(404);
    }

    @Test(description = "A main category is added to a side renamed and deleted while it holds no item", testName = "e3126420-d5c8-4207-a5f8-7b714f8ab6b2", priority = 52)
    public void aMainCategoryIsAddedToASideRenamedAndDeletedWhileItHoldsNoItem() {
        final @NotNull String project = Projects.approved();
        final @NotNull String path = "/projects/" + project + "/categories";
        final @NotNull String category = asAdmin("POST", path, Map.of("name", "Land", "isRevenue", true)).then().statusCode(201).body("isRevenue", equalTo(true))
                .body("standsAlone", equalTo(false)).extract().path("id");
        assertEquals(Structure.of(project).getList("name").getLast(), "Land", "at the end of its side");
        asAdmin("PUT", path + "/" + category, Map.of("name", "Lands")).then().statusCode(200);
        final @NotNull String item = addItem(project, category, "Rent", "otherRevenue");
        refusedAs(given(Api.asAdmin()).delete(path + "/" + category), 409, "categoryHasItems");
        move(project, item, "").then().statusCode(200);
        given(Api.asAdmin()).delete(path + "/" + category).then().statusCode(200);
        assertFalse(Structure.of(project).getList("name").contains("Lands"));
    }
}
