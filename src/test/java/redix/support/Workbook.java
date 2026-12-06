// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.specification.RequestSpecification;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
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

    /** What the cell at address, such as I3, shows: its text, or its figure without trailing zeros. */
    public @NotNull String value(final @NotNull String sheet, final @NotNull String address) {
        final @NotNull CellReference reference = new CellReference(address);
        return shown(CellUtil.getCell(CellUtil.getRow(reference.getRow(), sheet(sheet)), reference.getCol()));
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
