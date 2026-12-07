// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;

/** Every route of the API, as its OpenAPI document names them, which Dev and QA serve at /openapi/v1.json (redix-api #142). */
public final class Routes {
    private static final @NotNull Pattern NEEDS = Pattern.compile("Access: needs the (\\w+) permission");
    private static final @NotNull String REFUSED = "Refused: ";
    private static final @NotNull String REFUSED_PER_ROW = "OK. Refused per row: ";

    /**
     * The codes any route may answer and none lists as its own: a bare status's, problem.statusCodes in the API, and a finished project's, which
     * the gate answers for every change to it (redix-api #179 R2).
     */
    private static final @NotNull Set<String> SHARED = Set.of("badRequest", "signInRequired", "forbidden", "notFound", "unsupportedMediaType",
            "tooManyRequests", "unexpected", "unavailable", "failed", "projectFinished");

    private Routes() {
    }

    /**
     * One route: its method, its path with {values}, what it needs, the codes it lists under each status it refuses with, a 200's for the rows it
     * could not do among them, and the names of its query it reads as lists.
     */
    public record Route(@NotNull String method, @NotNull String path, @NotNull String description, boolean open, @NotNull Map<String, List<String>> refused,
                        @NotNull List<String> queryLists) {
        /** The permission its gate needs, as the API names it - "manageSettings" - or "" for a route that needs none. */
        public @NotNull String permission() {
            final @NotNull Matcher needs = NEEDS.matcher(description);
            return needs.find() ? Character.toLowerCase(needs.group(1).charAt(0)) + needs.group(1).substring(1) : "";
        }

        /** The path with projectId as its project, a new UUID for every other id and 1 for a number, as a request names it. */
        public @NotNull String in(final @NotNull String projectId) {
            return path.replace("{projectId}", projectId).replaceAll("\\{(number|language|link|permission)}", "1").replaceAll("\\{\\w+}", UUID.randomUUID().toString());
        }

        /** Whether the document lists code among the refusals it answers with status. */
        public boolean lists(final int status, final @NotNull String code) {
            return refused.getOrDefault(String.valueOf(status), List.of()).contains(code);
        }

        /** Whether a request of requestMethod to requestPath reaches it, each {value} of its path one part of the request's. */
        boolean reaches(final @NotNull String requestMethod, final @NotNull String requestPath) {
            return method.equals(requestMethod) && requestPath.matches(path.replaceAll("\\{\\w+}", "[^/]+"));
        }

        /** How many {values} its path has: of two routes a request reaches, the one with fewer names it, /tables/new before /tables/{tableId}. */
        long values() {
            return path.chars().filter(character -> character == '{').count();
        }

        @Override
        public @NotNull String toString() {
            return method + " " + path;
        }
    }

    /** The route the document writes as method and path. */
    public static @NotNull Route of(final @NotNull String method, final @NotNull String path) {
        return every().stream().filter(route -> route.method().equals(method) && route.path().equals(path)).findFirst().orElseThrow();
    }

    /** Every route the document describes, read once a run. */
    public static @NotNull List<Route> every() {
        return Document.ROUTES;
    }

    /**
     * Fails a test whose request the API refuses with a code its route does not list under that status (findings row 299): the document is
     * generated from the API's code, and every refusal a test meets proves it lists them all. A shared code, and a path no route has, are not its.
     */
    static final class Listed implements Filter {
        @Override
        public @NotNull Response filter(final @NotNull FilterableRequestSpecification request, final @NotNull FilterableResponseSpecification response, final @NotNull FilterContext context) {
            final @NotNull Response answer = context.next(request, response);
            final int status = answer.getStatusCode();
            if (status < 400 || status >= 500 || !answer.getContentType().contains("json")) {
                return answer;
            }
            final @NotNull String code = Objects.requireNonNullElse(answer.jsonPath().getString("code"), "");
            final @NotNull Optional<Route> route = reached(request.getMethod(), URI.create(request.getURI()).getPath());
            if (!SHARED.contains(code) && route.isPresent() && !route.get().lists(status, code)) {
                throw new AssertionError(route.get() + " answers " + status + " " + code + ", which the API document does not list for it (findings row 299)");
            }
            return answer;
        }
    }

    /** The route a request of method to path reaches, if any. */
    private static @NotNull Optional<Route> reached(final @NotNull String method, final @NotNull String path) {
        return every().stream().filter(route -> route.reaches(method, path)).min(Comparator.comparingLong(Route::values));
    }

    /** The document, read the first time a route is asked for. */
    private static final class Document {
        private static final @NotNull List<Route> ROUTES = read();

        private static @NotNull List<Route> read() {
            final @NotNull JsonPath document = given(Api.anonymous()).get("/openapi/v1.json").then().statusCode(200).extract().jsonPath();
            final @NotNull List<Route> routes = new ArrayList<>();
            document.<String, Map<String, Map<String, Object>>>getMap("paths").forEach((path, operations) -> operations.forEach((method, operation) ->
                    routes.add(new Route(method.toUpperCase(), path, String.valueOf(operation.get("description")), List.of().equals(operation.get("security")),
                            refusedIn(operation), queryListsIn(operation)))));
            return List.copyOf(routes);
        }

        /** The codes operation lists under each status it refuses with: "Refused: a, b." is a and b, and a 200's "OK. Refused per row: a, b." too. */
        private static @NotNull Map<String, List<String>> refusedIn(final @NotNull Map<String, Object> operation) {
            final @NotNull Map<String, List<String>> refused = new HashMap<>();
            if (operation.get("responses") instanceof final Map<?, ?> answers) {
                answers.forEach((status, answer) -> {
                    final @NotNull String description = answer instanceof final Map<?, ?> fields ? String.valueOf(fields.get("description")) : "";
                    for (final @NotNull String prefix : List.of(REFUSED, REFUSED_PER_ROW)) {
                        if (description.startsWith(prefix)) {
                            refused.put(String.valueOf(status), List.of(description.substring(prefix.length(), description.length() - 1).split(", ")));
                        }
                    }
                });
            }
            return Map.copyOf(refused);
        }

        /** The names of operation's query whose values are a list, as kinds=purchase&kinds=revenue. */
        private static @NotNull List<String> queryListsIn(final @NotNull Map<String, Object> operation) {
            final @NotNull List<String> lists = new ArrayList<>();
            if (operation.get("parameters") instanceof final List<?> parameters) {
                for (final Object parameter : parameters) {
                    if (parameter instanceof final Map<?, ?> fields && fields.get("schema") instanceof final Map<?, ?> schema && "array".equals(schema.get("type"))) {
                        lists.add(String.valueOf(fields.get("name")));
                    }
                }
            }
            return List.copyOf(lists);
        }
    }
}
