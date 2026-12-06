// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.specification.RequestSpecification;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.ss.util.CellUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static io.restassured.RestAssured.given;

/** A workbook a report answered, read back cell by cell as a spreadsheet shows it: a figure as it is kept, a formula worked out. */
public final class Workbook {
    private final @NotNull XSSFWorkbook book;
    private final @NotNull FormulaEvaluator evaluator;

    private Workbook(final @NotNull XSSFWorkbook book) {
        this.book = book;
        this.evaluator = book.getCreationHelper().createFormulaEvaluator();
    }

    /** What a list cell chooses from, as its validation names it, and whether it may stay empty; an empty source when it takes anything. */
    public record Choice(@NotNull String source, boolean allowsBlank) {
    }

    /** The figure a workbook keeps the day as: the days since 30 December 1899. */
    public static long day(final @NotNull LocalDate day) {
        return ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), day);
    }

    /** The workbook GET path answers as; anything but 200 fails the test. */
    public static @NotNull Workbook at(final @NotNull RequestSpecification as, final @NotNull String path) {
        final byte @NotNull [] bytes = given(as).get(path).then().statusCode(200).extract().asByteArray();
        try {
            return new Workbook(new XSSFWorkbook(new ByteArrayInputStream(bytes)));
        } catch (final IOException e) {
            throw new UncheckedIOException(path + " is not a workbook", e);
        }
    }

    private @NotNull Sheet sheet(final @NotNull String name) {
        return book.getSheetAt(book.getSheetIndex(name));
    }

    /** The names of the sheets, in their order. */
    public @NotNull List<String> sheets() {
        final @NotNull List<String> names = new ArrayList<>();
        for (int index = 0; index < book.getNumberOfSheets(); index++) {
            names.add(book.getSheetName(index));
        }
        return names;
    }

    /** The formula of the cell at address, "" when it holds a value. */
    public @NotNull String formula(final @NotNull String sheet, final @NotNull String address) {
        final @NotNull Cell cell = cell(sheet, address);
        return cell.getCellType() == CellType.FORMULA ? cell.getCellFormula() : "";
    }

    /** The address of the cell one column after the one cell showing label, where the label's figure stands. */
    public @NotNull String beside(final @NotNull String sheet, final @NotNull String label) {
        final @NotNull List<String> found = new ArrayList<>();
        for (final @NotNull Row row : sheet(sheet)) {
            for (final @NotNull Cell cell : row) {
                if (shown(cell).equals(label)) {
                    found.add(new CellReference(cell.getRowIndex(), cell.getColumnIndex() + 1).formatAsString(false));
                }
            }
        }
        if (found.size() != 1) {
            throw new AssertionError(sheet + " shows «" + label + "» at " + found);
        }
        return found.getFirst();
    }

    /** What the cells from address down choose from. */
    public @NotNull Choice choice(final @NotNull String sheet, final @NotNull String address) {
        for (final @NotNull DataValidation validation : sheet(sheet).getDataValidations()) {
            final @NotNull String cells = validation.getRegions().getCellRangeAddresses()[0].formatAsString();
            if (cells.equals(address) || cells.startsWith(address + ":")) {
                return new Choice(validation.getValidationConstraint().getFormula1(), validation.getEmptyCellAllowed());
            }
        }
        return new Choice("", false);
    }

    private @NotNull Cell cell(final @NotNull String sheet, final @NotNull String address) {
        final @NotNull CellReference reference = new CellReference(address);
        return CellUtil.getCell(CellUtil.getRow(reference.getRow(), sheet(sheet)), reference.getCol());
    }

    /** What the cell at address, such as I3, shows: its text, or its figure without trailing zeros. */
    public @NotNull String value(final @NotNull String sheet, final @NotNull String address) {
        return shown(cell(sheet, address));
    }

    /** The text of each cell of the row numbered from 1, from the first column to its last filled one. */
    public @NotNull List<String> row(final @NotNull String sheet, final int number) {
        final @NotNull Row row = CellUtil.getRow(number - 1, sheet(sheet));
        final @NotNull List<String> cells = new ArrayList<>();
        for (int column = 0; column < row.getLastCellNum(); column++) {
            cells.add(shown(CellUtil.getCell(row, column)));
        }
        return trimmed(cells);
    }

    /** The text of each cell of the column named by its letter, from the first row to its last filled one. */
    public @NotNull List<String> column(final @NotNull String sheet, final @NotNull String letter) {
        final @NotNull Sheet rows = sheet(sheet);
        final int column = CellReference.convertColStringToIndex(letter);
        final @NotNull List<String> cells = new ArrayList<>();
        for (int number = 0; number <= rows.getLastRowNum(); number++) {
            cells.add(shown(CellUtil.getCell(CellUtil.getRow(number, rows), column)));
        }
        return trimmed(cells);
    }

    private @NotNull String shown(final @NotNull Cell cell) {
        if (cell.getCellType() == CellType.BLANK) {
            return "";
        }
        final @NotNull CellValue value = evaluator.evaluate(cell);
        return switch (value.getCellType()) {
            case NUMERIC -> BigDecimal.valueOf(value.getNumberValue()).stripTrailingZeros().toPlainString();
            case STRING -> value.getStringValue();
            default -> value.formatAsString();
        };
    }

    private static @NotNull List<String> trimmed(final @NotNull List<String> cells) {
        while (!cells.isEmpty() && cells.getLast().isEmpty()) {
            cells.removeLast();
        }
        return cells;
    }
}
