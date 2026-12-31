# REDIX API automation

The REDIX API's functional tests: Java 25, TestNG and RestAssured, with an Extent report (redix-api #117). They call the API over HTTP,
as the app does, and check what it answers.

## How the tests are written

The test cases are managed in [Testin](https://github.com/MutebAlMughyiri/test-in), in their own repository,
[redix-api-test-cases](https://github.com/MutebAlMughyiri/redix-api-test-cases). `testin.yml` links the two, so whoever opens this
project in IntelliJ with Testin lands on that test project.

| In Testin | Here |
| --- | --- |
| A test set | A class under `src/test/java`, which Testin writes |
| A test case | A `@Test` method in that class, which Testin writes with its `description`, `testName`, `groups` and `priority` |
| The steps | The method's body, which the tester writes |
| An API call's request and answer | Two types from Testin's **New → Testin API Model from JSON**: the request a Lombok class, the answer a record |

A request or an answer a test builds or reads as an object is a model in `redix.model`: one Java type per Go type, named as the API's OpenAPI
document names it, in the package of the Go package that owns it. [MODELS.md](MODELS.md) lists them.

A body uses `redix.support.Api`:

```java
given(Api.asAdmin()).body(request).post("/projects").then().statusCode(201);
```

## Running them

| Variable | What | Default |
| --- | --- | --- |
| `REDIX_API_URL` | The API the tests call | `http://127.0.0.1:5010`, the Dev server on this machine |
| `REDIX_ADMIN_EMAIL` | The admin's email, that server's `REDIX_Admin__Email` | required for any admin request |
| `REDIX_EMAIL_FOLDER` | The Dev server's email folder (its `REDIX_Email__Folder`), where the tests read the codes it would have sent | `emails` |
| `REDIX_SERVER_PROGRAM` | The built server the start cases run, each on a database of its own under `target/` with one wrong setting, to see it stop naming that setting (findings row 571) | required for those cases; redix-api's `ci/dev-server.sh` and the PC's `api-tests.ps1` set it |

Start the Dev server from redix-api (`go-backend`, `REDIX_Environment=Dev`), then run `mvn test`, or a test from Testin with `F5`. Only the permissions, three classes at once and every permission's sweep on threads of its own: `mvn test -Dsurefire.suiteXmlFiles=permissions.xml`. Never
point them at qa: they make projects, users and entries.

Each test case's Testin file lists its feature in `groups`, its module such as `UC-077`, and its `@Test` carries the same groups. After a change,
run only that feature's cases: `mvn test -Dgroups=UC-077 -DexcludedGroups=telegram,none,resend,clock`. The whole suite runs once at the day's end, and in CI every night at midnight
in Riyadh (the owner, 15 Dec 2026).

Each run keeps its record in `reports/<its start>/allure-results`, Allure's open results format: each case, named by its test case and carrying its UUID, each request as a step with the JSON it sent and was answered (a route under `/auth/` only as its line), and how it ended (redix-api #216). When the run ends, `redix.report.ReportPage` draws the page `REDIX_REPORT` names beside it: `extent` (the default), `reports/<run>/extent/index.html`, or `allure`, Allure's classic page in `reports/<run>/allure` by Allure 3's generator, which needs Node, with its analytics off; it opens through `npx allure@3.34.1 open reports/<run>/allure`. The last 10 runs are kept. The web suite and the app draw their pages with the same class, from a checkout of this repository beside them: `mvn -q -f ../redix-api-automation/pom.xml compile exec:java -Dexec.args=<their reports folder>`, which draws each run there that has no page yet. A whole suite's run, on CI and from the PC's scripts with no case named, sets `allure`: its Extent page holds every body and passed 200 MB for the API's 955 cases, while Allure's reads each case only when it is opened (findings row 570).
Requests under `/auth/` show only their method, path and status, since their bodies hold codes and tokens.

Every refusal a test meets is checked against the API's OpenAPI document (`Routes.Listed`): a test fails when the API refuses it with a code
its route does not list under that status, so the document, generated from the API's code, stays whole (redix-api findings row 299). The
codes every route shares - a bare status's and `projectFinished` - are left to the document's shared part.

CI (`.github/workflows/api-tests.yml`) builds the API from redix-api's branch of the same name, starts it on an empty database and runs every test, on
every push, nightly and on demand; the report is the run's artifact.
