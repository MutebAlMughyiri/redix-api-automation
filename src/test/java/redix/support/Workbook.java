// Copyright 2026 Tech Details. All rights reserved.
// Use of this file is governed by the LICENSE file at the root of this repository.

package redix.support;

import io.restassured.specification.RequestSpecification;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.ss.util.CellUtil;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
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
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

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

    /** Whether the sheet is hidden from its reader. */
    public boolean isHidden(final @NotNull String sheet) {
        return book.isSheetHidden(book.getSheetIndex(sheet));
    }

    /** The address of the one cell showing text, such as D12; an AssertionError when none or more than one shows it. */
    public @NotNull String find(final @NotNull String sheet, final @NotNull String text) {
        final @NotNull List<String> found = new ArrayList<>();
        for (final @NotNull Row row : sheet(sheet)) {
            for (final @NotNull Cell cell : row) {
                if (shown(cell).equals(text)) {
                    found.add(new CellReference(cell).formatAsString(false));
                }
            }
        }
        if (found.size() != 1) {
            throw new AssertionError(sheet + " shows «" + text + "» at " + found);
        }
        return found.getFirst();
    }

    /** Whether any cell of the sheet shows text. */
    public boolean shows(final @NotNull String sheet, final @NotNull String text) {
        for (final @NotNull Row row : sheet(sheet)) {
            for (final @NotNull Cell cell : row) {
                if (shown(cell).equals(text)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Where the cell at address links to, such as 'الخلاصة'!A1; "" for no link. */
    public @NotNull String link(final @NotNull String sheet, final @NotNull String address) {
        final Hyperlink link = cell(sheet, address).getHyperlink();
        return link == null ? "" : link.getAddress();
    }

    /** The range the sheet prints, such as 'الحديد'!$A$1:$L$4. */
    public @NotNull String printArea(final @NotNull String sheet) {
        return book.getPrintArea(book.getSheetIndex(sheet));
    }

    /** How the sheet prints: its paper, how many pages wide and tall it fits, whether it lies on its side, and its foot. */
    public @NotNull String printed(final @NotNull String sheet) {
        final @NotNull PrintSetup setup = sheet(sheet).getPrintSetup();
        return (setup.getPaperSize() == PrintSetup.A4_PAPERSIZE ? "A4" : "paper " + setup.getPaperSize()) + " " + setup.getFitWidth() + " wide " + setup.getFitHeight()
                + " tall " + (setup.getLandscape() ? "landscape" : "portrait") + " | " + sheet(sheet).getFooter().getLeft() + " | " + sheet(sheet).getFooter().getCenter()
                + " | " + sheet(sheet).getFooter().getRight();
    }

    /** Whether the sheet is fitted to a page when printed. */
    public boolean fitsToPage(final @NotNull String sheet) {
        return sheet(sheet).getFitToPage();
    }

    /** The font of the cell at address: its name and its size, such as "Calibri 11". */
    public @NotNull String font(final @NotNull String sheet, final @NotNull String address) {
        final @NotNull Font font = book.getFontAt(cell(sheet, address).getCellStyle().getFontIndex());
        return font.getFontName() + " " + font.getFontHeightInPoints();
    }

    /** The color the cell at address is filled with, as red, green and blue in hex such as B6D7A8; "" for none. */
    public @NotNull String fill(final @NotNull String sheet, final @NotNull String address) {
        return Optional.ofNullable(((XSSFCellStyle) cell(sheet, address).getCellStyle()).getFillForegroundXSSFColor()).map(color -> color.getARGBHex().substring(2)).orElse("");
    }

    /** How the cell at address looks: its font and size, bold, its words' color, its fill and its format, such as "Calibri 14 bold FF0000 on F8CBAD | General". */
    public @NotNull String look(final @NotNull String sheet, final @NotNull String address) {
        final @NotNull XSSFCellStyle style = (XSSFCellStyle) cell(sheet, address).getCellStyle();
        final @NotNull XSSFFont font = style.getFont();
        final @NotNull String color = Optional.ofNullable(font.getXSSFColor()).map(XSSFColor::getARGBHex).map(hex -> " " + hex.substring(2)).orElse("");
        return font.getFontName() + " " + font.getFontHeightInPoints() + (font.getBold() ? " bold" : "") + color + " on " + fill(sheet, address) + " | " + style.getDataFormatString();
    }

    /** How the sheet opens: right to left or left to right, at its zoom, such as "right to left 90%". */
    public @NotNull String view(final @NotNull String sheet) {
        final @NotNull XSSFSheet rows = (XSSFSheet) sheet(sheet);
        return (rows.isRightToLeft() ? "right to left " : "left to right ") + rows.getCTWorksheet().getSheetViews().getSheetViewArray(0).getZoomScale() + "%";
    }

    /** The ranges of the sheet merged into one cell, such as A1:J1. */
    public @NotNull Set<String> merged(final @NotNull String sheet) {
        return sheet(sheet).getMergedRegions().stream().map(CellRangeAddress::formatAsString).collect(Collectors.toSet());
    }

    /** How many points high the row numbered from 1 is. */
    public float height(final @NotNull String sheet, final int number) {
        return CellUtil.getRow(number - 1, sheet(sheet)).getHeightInPoints();
    }

    /** How many characters wide the column of letter is. */
    public int width(final @NotNull String sheet, final @NotNull String letter) {
        return Math.round(sheet(sheet).getColumnWidth(CellReference.convertColStringToIndex(letter)) / 256f);
    }

    /** Whether the cell at address wraps its text. */
    public boolean wraps(final @NotNull String sheet, final @NotNull String address) {
        return cell(sheet, address).getCellStyle().getWrapText();
    }

    /** Whether any row of the sheet keeps a height of its own. */
    public boolean holdsARowHeight(final @NotNull String sheet) {
        for (final @NotNull Row row : sheet(sheet)) {
            if (((XSSFRow) row).getCTRow().isSetCustomHeight() && ((XSSFRow) row).getCTRow().getCustomHeight()) {
                return true;
            }
        }
        return false;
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

    /** The text of the cells of the row numbered from 1 in the columns named by their letters, in that order. */
    public @NotNull List<String> cells(final @NotNull String sheet, final int number, final @NotNull String... letters) {
        final @NotNull List<String> cells = new ArrayList<>();
        for (final @NotNull String letter : letters) {
            cells.add(value(sheet, letter + number));
        }
        return cells;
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
