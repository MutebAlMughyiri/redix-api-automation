// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.common.mapper.TypeRef;
import io.restassured.path.json.JsonPath;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static io.restassured.RestAssured.given;

/**
 * A project workbook (redix-api #199): a JSON project file written as the sheets its published layout names, sheet by sheet and column by column,
 * as a person fills one by hand, in the API's Arabic words; then changed cell by cell, and sent as its bytes.
 */
public final class ProjectWorkbook {
    /** What a workbook is, as an upload says it. */
    public static final @NotNull String TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static final @NotNull List<String> ITEMS = List.of("category", "isRevenue", "categoryDisabled", "item", "side", "showsTablePercentages", "itemDisabled", "table", "kind",
            "contractAmount", "column", "isRequired", "sheet");
    private static final @NotNull List<String> COLUMNS = List.of("column", "holds", "showInReports", "choice", "choiceDisabled");
    private static final @NotNull List<String> ACCOUNTS = List.of("account", "accountType", "disabled", "actualBalance");
    private static final @NotNull List<String> METHODS = List.of("paymentMethod", "methodDisabled", "paysFrom");
    private static final @NotNull List<String> SUPPLIERS = List.of("supplier", "vatNumber", "mobile", "disabled");
    private static final @NotNull List<String> REPORT = List.of("reportNumber", "date", "time");

    private final @NotNull XSSFWorkbook book;
    private final @NotNull Map<String, String> words;

    private ProjectWorkbook(final @NotNull XSSFWorkbook book) {
        this.book = book;
        this.words = given(Api.anonymous()).get("/translations/ar").then().statusCode(200).extract().as(new TypeRef<>() {});
    }

    /** The workbook bytes hold. */
    public static @NotNull ProjectWorkbook of(final byte @NotNull [] bytes) {
        try {
            return new ProjectWorkbook(new XSSFWorkbook(new ByteArrayInputStream(bytes)));
        } catch (final IOException e) {
            throw new UncheckedIOException("not a workbook", e);
        }
    }

    /** The project file text written as a project workbook: every list sheet, «البنود» with a row for each column a table ticks, a sheet per table named for it. */
    public static @NotNull ProjectWorkbook from(final @NotNull String text) {
        final @NotNull ProjectWorkbook written = new ProjectWorkbook(new XSSFWorkbook());
        final @NotNull Map<String, Object> file = new JsonPath(text).getMap("$");
        final @NotNull Sheet columns = written.sheet("columns", COLUMNS);
        for (final @NotNull Map<String, Object> column : listIn(file, "columns")) {
            final Object @NotNull [] line = {column.get("name"), written.word("columns.type", column.get("holds")), written.yes(column.get("showInReports"))};
            if (listIn(column, "choices").isEmpty()) {
                append(columns, line);
            }
            for (final @NotNull Map<String, Object> choice : listIn(column, "choices")) {
                append(columns, and(line, choice.get("name"), written.yes(choice.get("isDisabled"))));
            }
        }
        final @NotNull Sheet accounts = written.sheet("accounts", ACCOUNTS);
        for (final @NotNull Map<String, Object> account : listIn(file, "accounts")) {
            append(accounts, account.get("name"), written.word("accounts.type", account.getOrDefault("type", "bank")), written.yes(account.get("isDisabled")), account.getOrDefault("actualBalance", ""));
        }
        final @NotNull Sheet methods = written.sheet("paymentMethods", METHODS);
        for (final @NotNull Map<String, Object> method : listIn(file, "paymentMethods")) {
            final @NotNull List<Object> paysFrom = listOf(method.get("paysFrom"));
            if (paysFrom.isEmpty()) {
                append(methods, method.get("name"), written.yes(method.get("isDisabled")));
            }
            for (final @NotNull Object account : paysFrom) {
                append(methods, method.get("name"), written.yes(method.get("isDisabled")), account);
            }
        }
        final @NotNull Sheet suppliers = written.sheet("suppliers", SUPPLIERS);
        for (final @NotNull Map<String, Object> supplier : listIn(file, "suppliers")) {
            append(suppliers, supplier.get("name"), supplier.getOrDefault("vatNumber", ""), supplier.getOrDefault("mobile", ""), written.yes(supplier.get("isDisabled")));
        }
        final @NotNull Sheet report = written.sheet("report", REPORT);
        if (file.get("report") instanceof final Map<?, ?> issued) {
            append(report, issued.get("number"), issued.get("date"), issued.get("time"));
        }
        final @NotNull Sheet items = written.sheet("items", ITEMS);
        for (final @NotNull Map<String, Object> category : listIn(file, "categories")) {
            final Object @NotNull [] line = {category.get("name"), written.yes(category.get("isRevenue")), written.yes(category.get("isDisabled"))};
            for (final @NotNull Map<String, Object> item : listIn(category, "items")) {
                final Object @NotNull [] itemLine = and(line, item.get("name"), written.word("categories.side", item.get("side")), written.yes(item.get("showsTablePercentages")),
                        written.yes(item.get("isDisabled")));
                for (final @NotNull Map<String, Object> table : listIn(item, "tables")) {
                    final @NotNull String name = String.valueOf(table.get("name"));
                    final Object @NotNull [] tableLine = and(itemLine, name, written.word("tables.kind", table.getOrDefault("kind", "table")), table.getOrDefault("contractAmount", ""));
                    for (final @NotNull Map<String, Object> tick : listIn(table, "columns")) {
                        append(items, and(tableLine, tick.get("name"), written.yes(tick.get("isRequired")), name));
                    }
                    written.tableSheet(name, table);
                }
            }
        }
        return written;
    }

    /** The sheet of a table: «#», then every name its rows give a value under and every column it ticks, then a row for each of its rows. */
    private void tableSheet(final @NotNull String name, final @NotNull Map<String, Object> table) {
        final @NotNull Set<String> headers = new LinkedHashSet<>(List.of("#"));
        for (final @NotNull Map<String, Object> row : listIn(table, "rows")) {
            headers.addAll(row.keySet());
        }
        for (final @NotNull Map<String, Object> tick : listIn(table, "columns")) {
            headers.add(String.valueOf(tick.get("name")));
        }
        final @NotNull Sheet sheet = book.createSheet(name);
        append(sheet, headers.toArray());
        int number = 0;
        for (final @NotNull Map<String, Object> row : listIn(table, "rows")) {
            final @NotNull List<Object> values = new ArrayList<>();
            number++;
            for (final @NotNull String header : headers) {
                values.add(header.equals("#") ? number : row.getOrDefault(header, ""));
            }
            append(sheet, values.toArray());
        }
    }

    /** Writes value under header on the sheet's row, counted from 1 under its headers; a number as a figure, anything else as text. */
    public @NotNull ProjectWorkbook set(final @NotNull String sheet, final int row, final @NotNull String header, final @NotNull Object value) {
        final @NotNull Sheet named = book.getSheet(sheet);
        final @NotNull Row line = named.getRow(row) == null ? named.createRow(row) : named.getRow(row);
        write(line.createCell(columnOf(named, header)), value);
        return this;
    }

    /** Renames the sheet from to. */
    public @NotNull ProjectWorkbook renameSheet(final @NotNull String from, final @NotNull String to) {
        book.setSheetName(book.getSheetIndex(from), to);
        return this;
    }

    /** Writes to over the sheet's header from. */
    public @NotNull ProjectWorkbook renameHeader(final @NotNull String sheet, final @NotNull String from, final @NotNull String to) {
        final @NotNull Sheet named = book.getSheet(sheet);
        named.getRow(0).getCell(columnOf(named, from)).setCellValue(to);
        return this;
    }

    /** Adds a sheet the layout does not name, holding text, as a person keeps notes in a workbook. */
    public @NotNull ProjectWorkbook withNotes(final @NotNull String sheet, final @NotNull String text) {
        book.createSheet(sheet).createRow(0).createCell(0).setCellValue(text);
        return this;
    }

    /** The workbook as a file. */
    public byte @NotNull [] bytes() {
        try (final ByteArrayOutputStream written = new ByteArrayOutputStream()) {
            book.write(written);
            return written.toByteArray();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The workbook as a file holding one more part of size zero bytes, which unzips to size and zips to almost nothing. */
    public byte @NotNull [] paddedTo(final int size) {
        try (final ByteArrayOutputStream written = new ByteArrayOutputStream(); final ZipOutputStream zip = new ZipOutputStream(written);
             final ZipInputStream parts = new ZipInputStream(new ByteArrayInputStream(bytes()))) {
            for (ZipEntry part = parts.getNextEntry(); part != null; part = parts.getNextEntry()) {
                zip.putNextEntry(new ZipEntry(part.getName()));
                parts.transferTo(zip);
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("xl/media/padding.bin"));
            zip.write(new byte[size]);
            zip.closeEntry();
            zip.finish();
            return written.toByteArray();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private @NotNull Sheet sheet(final @NotNull String key, final @NotNull List<String> headers) {
        final @NotNull Sheet sheet = book.createSheet(words.get("projectWorkbook.sheet." + key));
        append(sheet, headers.stream().map(header -> words.get("projectWorkbook." + header)).toArray());
        return sheet;
    }

    /** The word of the value named name under prefix: columns.typeText for text; "" for none. */
    private @NotNull String word(final @NotNull String prefix, final Object name) {
        final @NotNull String named = String.valueOf(name);
        return name == null ? "" : words.get(prefix + Character.toUpperCase(named.charAt(0)) + named.substring(1));
    }

    /** «نعم» for a yes, "" for anything else. */
    private @NotNull String yes(final Object value) {
        return Boolean.TRUE.equals(value) ? words.get("toggle.on") : "";
    }

    private static int columnOf(final @NotNull Sheet sheet, final @NotNull String header) {
        for (final @NotNull Cell cell : sheet.getRow(0)) {
            if (cell.getStringCellValue().equals(header)) {
                return cell.getColumnIndex();
            }
        }
        throw new AssertionError(sheet.getSheetName() + " has no header «" + header + "»");
    }

    private static void append(final @NotNull Sheet sheet, final Object @NotNull ... values) {
        final @NotNull Row row = sheet.createRow(sheet.getPhysicalNumberOfRows());
        for (int column = 0; column < values.length; column++) {
            if (values[column] != null && !"".equals(values[column])) {
                write(row.createCell(column), values[column]);
            }
        }
    }

    private static void write(final @NotNull Cell cell, final @NotNull Object value) {
        if (value instanceof final Number number) {
            cell.setCellValue(number.doubleValue());
        } else {
            cell.setCellValue(String.valueOf(value));
        }
    }

    private static Object @NotNull [] and(final Object @NotNull [] line, final Object @NotNull ... more) {
        final @NotNull List<Object> joined = new ArrayList<>(Arrays.asList(line));
        joined.addAll(Arrays.asList(more));
        return joined.toArray();
    }

    /** The members of the list part holds under name, each by its fields' names; none when it holds no list. */
    private static @NotNull List<Map<String, Object>> listIn(final @NotNull Map<String, Object> part, final @NotNull String name) {
        final @NotNull List<Map<String, Object>> members = new ArrayList<>();
        for (final Object member : listOf(part.get(name))) {
            if (member instanceof final Map<?, ?> fields) {
                final @NotNull Map<String, Object> named = new LinkedHashMap<>();
                fields.forEach((field, value) -> named.put(String.valueOf(field), value));
                members.add(named);
            }
        }
        return members;
    }

    private static @NotNull List<Object> listOf(final Object value) {
        return value instanceof final List<?> list ? new ArrayList<>(list) : List.of();
    }
}
