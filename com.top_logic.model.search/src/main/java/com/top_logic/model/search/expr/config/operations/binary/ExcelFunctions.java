/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.config.operations.ResultType;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.Unfiltered;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions reading and writing Excel files.
 */
@ScriptPrefix("")
public class ExcelFunctions extends TLScriptFunctions {

	/**
	 * Creates an Excel file with the specified name and content. The function generates a complete
	 * Excel file (.xlsx format) with one or more worksheets, cell contents, formulas and formatting.
	 * The function returns the generated Excel file as a <code>BinaryData</code> object, which can
	 * be used for downloading or further processing.
	 *
	 * <p>
	 * A number becomes a number cell and a Boolean value a Boolean cell. A date (a date attribute or
	 * a value of a date function) becomes a date cell, with the format "yyyy-mm-dd", or "yyyy-mm-dd
	 * hh:mm" if it has a time, unless the style of the cell names a <code>numberFormat</code>. A
	 * date is written as the application shows it: a date without a time as its day, a point in time
	 * in the time zone of the user. Any other value becomes a text cell with the label of the value.
	 * </p>
	 *
	 * <p>
	 * <b>Simple Excel file with one worksheet</b>
	 * </p>
	 *
	 * <pre>excelFile(
	 *     name: "verkaufsbericht",
	 *     content: [
	 *       excelSheet(
	 *         name: "Q1 2024",
	 *         content: [
	 *           ["Produkt", "Januar", "Februar", "März"],
	 *           ["Widget A", 1000, 1500, 1200],
	 *           ["Widget B", 800, 900, 1100]
	 *         ]
	 *       )
	 *     ]
	 *   )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Excel file with one worksheet "Q1 2024" and sales data.
	 * </p>
	 *
	 * <p>
	 * <b>Excel file with multiple worksheets and cell formatting</b>
	 * </p>
	 *
	 * <pre>excelFile(
	 *     name: "komplexer_bericht",
	 *     content: [
	 *         excelSheet(
	 *             name: "Zusammenfassung",
	 *             content: [
	 *                 excelCell(row: 0, col: 0, content: "Monatsbericht",
	 *                     style: excelStyle(bold: true, fontSize: 16, background: "#2C3E50", color: "white")),
	 *                 excelCell(row: 2, col: 0, content: "Gesamtumsatz", style: excelStyle(bold: true)),
	 *                 excelCell(row: 2, col: 1, content: excelFormula("SUM(Details!B2:B4)"),
	 *                     style: excelStyle(numberFormat: "$#,##0.00", background: "#E8F6F3"))
	 *             ]
	 *         ),
	 *         excelSheet(
	 *             name: "Details",
	 *             content: [
	 *                 ["Monat", "Umsatz", "Kosten"],
	 *                 ["Januar", 50000, 35000],
	 *                 ["Februar", 55000, 38000],
	 *                 ["März", 60000, 40000]
	 *             ]
	 *         )
	 *     ]
	 *   )</pre>
	 *
	 * <p>
	 * <b>Output</b>: Excel file with two worksheets, formatted cells and formulas.
	 * </p>
	 *
	 * @param content
	 *        A list of worksheets to be created in the Excel file. Typically created with
	 *        <code>excelSheet()</code>. Type: List.
	 * @param name
	 *        The file name of the Excel file to be created (e.g. "report"). The extension
	 *        <code>.xlsx</code> is added when the name does not end with it. Type: Character string.
	 * @return The Excel file created as a <code>BinaryData</code> object that can be downloaded or further
	 *         processed.
	 */
	@Label("Excel creation")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static BinaryData excelFile(@Mandatory Object content, @StringDefault("data") Object name) {
		return new ExcelFile().create(content, asString(name));
	}

	/**
	 * Creates a worksheet for an Excel file. This function is used within <code>excelFile()</code>
	 * to define individual worksheets with names and contents.
	 *
	 * <p>
	 * A worksheet can either be in matrix format (a list of lists, where each inner list represents
	 * a row) or in cell format (a list of <code>excelCell()</code>).
	 * </p>
	 *
	 * <p>
	 * <b>Worksheet in matrix format</b>
	 * </p>
	 *
	 * <pre>excelSheet(
	 *     name: "Mitarbeiterdaten",
	 *     content: [
	 *       ["Name", "Position", "Gehalt", "Eintrittsdatum"],
	 *       ["Max Mustermann", "Entwickler", 65000, "2023-01-15"],
	 *       ["Anna Schmidt", "Designerin", 58000, "2023-03-20"],
	 *       ["Tom Weber", "Manager", 75000, "2022-11-10"]
	 *     ]
	 *   )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Worksheet with tabular data in a simple grid format.
	 * </p>
	 *
	 * <p>
	 * <b>Worksheet with cell formatting and formulas</b>
	 * </p>
	 *
	 * <pre>excelSheet(
	 *     name: "Berechnungen",
	 *     content: [
	 *       // Titelzeile
	 *       excelCell(row: 0, col: 0, content: "Budgetübersicht 2024",
	 *                 style: excelStyle(bold: true, fontSize: 14, background: "#4472C4", color: "white", colSpan: 3)),
	 *
	 *       // Spaltenüberschriften
	 *       excelCell(row: 2, col: 0, content: "Kategorie", style: excelStyle(bold: true, background: "#D9E1F2")),
	 *       excelCell(row: 2, col: 1, content: "Geplant", style: excelStyle(bold: true, background: "#D9E1F2")),
	 *       excelCell(row: 2, col: 2, content: "Tatsächlich", style: excelStyle(bold: true, background: "#D9E1F2")),
	 *
	 *       // Datenzeilen
	 *       excelCell(row: 3, col: 0, content: "Marketing"),
	 *       excelCell(row: 3, col: 1, content: 50000, style: excelStyle(numberFormat: "$#,##0")),
	 *       excelCell(row: 3, col: 2, content: 52000, style: excelStyle(numberFormat: "$#,##0")),
	 *
	 *       excelCell(row: 4, col: 0, content: "Entwicklung"),
	 *       excelCell(row: 4, col: 1, content: 80000, style: excelStyle(numberFormat: "$#,##0")),
	 *       excelCell(row: 4, col: 2, content: 75000, style: excelStyle(numberFormat: "$#,##0", color: "red")),
	 *
	 *       // Summenzeile
	 *       excelCell(row: 5, col: 0, content: "Gesamt", style: excelStyle(bold: true, borderTop: "double")),
	 *       excelCell(row: 5, col: 1, content: excelFormula("SUM(B4:B5)"), style: excelStyle(numberFormat: "$#,##0", bold: true)),
	 *       excelCell(row: 5, col: 2, content: excelFormula("SUM(C4:C5)"), style: excelStyle(numberFormat: "$#,##0", bold: true))
	 *     ]
	 * )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Worksheet with formatted cells, various data types and Excel formulas.
	 * </p>
	 *
	 * <p>
	 * <b>Worksheet with customized column widths and row heights</b>
	 * </p>
	 *
	 * <pre>excelSheet(
	 *     name: "Produktliste",
	 *     content: [
	 *       ["Produktname", "Beschreibung", "Preis", "Lagerbestand"],
	 *       ["Widget Pro", "Hochwertiges Widget", 299.99, 150],
	 *       ["Widget Basic", "Einfaches Widget", 99.99, 300],
	 *       ["Widget Premium", "Premium Widget mit allen Funktionen", 499.99, 75]
	 *     ],
	 *     colWidths: {
	 *       "0": 25,
	 *       "1": 40,
	 *       "2": 12,
	 *       "3": 15
	 *     },
	 *     rowHeights: {
	 *       "0": 30
	 *     }
	 *   )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Worksheet with customized column widths for better readability and raised
	 * header row.
	 * </p>
	 *
	 * <p>
	 * <b>Worksheet with automatic name generation</b>
	 * </p>
	 *
	 * <pre>excelSheet([
	 *       ["Daten", "Wert"],
	 *       ["Temperatur", 23.5],
	 *       ["Luftfeuchtigkeit", 65]
	 *     ]
	 *   )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Worksheet with automatically generated names such as "Sheet 1", "Sheet 2", etc.
	 * </p>
	 *
	 * @param content
	 *        The content of the worksheet. This can be a list of lists (matrix format) or a list of
	 *        <code>excelCell()</code>.
	 * @param name
	 *        The name of the worksheet that is displayed in the Excel tab. If the string is empty, a name
	 *        is automatically generated. Type: String. Default: "".
	 * @param colWidths
	 *        Map with column numbers as keys and column widths as values. The widths are specified in
	 *        characters (e.g. {"0": 15, "1": 20}). Type: Map.
	 * @param rowHeights
	 *        Map with row numbers as keys and row heights as values. The heights are specified in points
	 *        (e.g. {"0": 25, "1": 30}). Type: Map.
	 * @return A map object containing the worksheet information for processing by <code>excelFile()</code>.
	 */
	@Label("Excel Sheet")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static Map<String, Object> excelSheet(@Mandatory Object content, Object name, Object colWidths,
			Object rowHeights) {
		Map<String, Object> sheet = new HashMap<>();
		String sheetName = asString(name);
		if (sheetName.isEmpty()) {
			sheet.put(ExcelFile.PROP_AUTO_GENERATE_NAME, true);
		} else {
			sheet.put(ExcelFile.PROP_SHEET_NAME, sheetName);
		}
		sheet.put(ExcelFile.PROP_SHEET_CONTENT, asList(content));
		if (colWidths != null) {
			sheet.put(ExcelFile.PROP_COL_WIDTHS, asMap(CALL, colWidths));
		}
		if (rowHeights != null) {
			sheet.put(ExcelFile.PROP_ROW_HEIGHTS, asMap(CALL, rowHeights));
		}
		return sheet;
	}

	/**
	 * Creates a single cell with specific position, content and formatting. This function is used
	 * within <code>excelSheet()</code> to gain precise control over the placement and appearance of
	 * cells.
	 *
	 * <p>
	 * The function supports different content types (text, numbers, boolean, dates, formulas) and
	 * extensive formatting options such as fonts, colors, borders, alignment and number formats.
	 * </p>
	 *
	 * <p>
	 * <b>Simple cell with text content</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 0, col: 0, content: "Hello World")</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cell in row 0, column 0 with the text "Hello World". The current cursor
	 * position after this expression would be: <code>Row 0, Col 1.</code>
	 * </p>
	 *
	 * <p>
	 * <b>Cell with number formatting</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 1, col: 1, content: 1250.50,
	 *           style: excelStyle(numberFormat: "$#,##0.00", align: "right"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cell with currency format: "$1,250.50", right-aligned.
	 * </p>
	 *
	 * <p>
	 * <b>Cell with comprehensive formatting</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 3, col: 0, content: "Wichtiger Hinweis",
	 *     style: {
	 *         "bold": true,
	 *         "italic": true,
	 *         "color": "#DC3545",
	 *         "background": "#F8D7DA",
	 *         "fontSize": 12,
	 *         "borderTop": "medium",
	 *         "borderBottom": "medium",
	 *         "borderLeft": "medium",
	 *         "borderRight": "medium",
	 *         "align": "center",
	 *         "valign": "center"
	 *     })</pre>
	 *
	 * <p>
	 * <b>Output: </b>Red, bold italic font on a light red background with frame and centered
	 * alignment.
	 * </p>
	 *
	 * <p>
	 * <b>Cell with Excel formula</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 5, col: 2, content: excelFormula("SUM(A5:A10)"),
	 *           style: excelStyle(numberFormat: "$#,##0.00", bold: true, background: "#E8F5E8"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cell with Excel formula that calculates the sum of cells A5 to A10, with
	 * currency format and green background.
	 * </p>
	 *
	 * <p>
	 * <b>Reusable styles</b>
	 * </p>
	 *
	 * <pre>// Stildefinition
	 * headerStyle = excelStyle(
	 *   bold: true,
	 *   background: "#007BFF",
	 *   color: "white",
	 *   align: "center",
	 *   borderBottom: "thick"
	 * );
	 *
	 * // Anwendung des Stils
	 * excelCell(row: 0, col: 0, content: "Produkt", style: $headerStyle)
	 * excelCell(row: 0, col: 1, content: "Preis", style: $headerStyle)
	 * excelCell(row: 0, col: 2, content: "Bestand", style: $headerStyle)</pre>
	 *
	 * <p>
	 * <b>Output: </b>Three header cells with uniform blue header style.
	 * </p>
	 *
	 * <p>
	 * <b>Cells with cursor-based positioning</b>
	 * </p>
	 *
	 * <pre>// Zellen werden automatisch platziert (Cursor-Modus)
	 * excelCell(content: "Produkt")           // row: 0, col: 0
	 * excelCell(content: "Preis")             // row: 0, col: 1
	 * excelCell(content: "Bestand")           // row: 0, col: 2
	 *
	 * excelCell(content: "Widget A")          // row: 1, col: 0
	 * excelCell(content: 29.99)               // row: 1, col: 1
	 * excelCell(content: 150)                 // row: 1, col: 2
	 *
	 * // Manuelle Positionierung für Überschrift
	 * excelCell(row: 3, col: 0, content: "Gesamtsumme", style: excelStyle(bold: true))
	 * excelCell(row: 3, col: 1, content: excelFormula("SUM(B2:B4)"), style: excelStyle(numberFormat: "$#,##0.00"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Table with automatic placement for data cells and manual positioning for the
	 * totals row.
	 * </p>
	 *
	 * <p>
	 * <b>Nested tables (<code>excelCell</code> as content)</b>
	 * </p>
	 *
	 * <pre>// Hauptzelle mit verschachtelter Tabelle
	 * excelCell(
	 *   row: 0,
	 *   col: 0,
	 *   content: [
	 *     ["Detail A", "Detail B", "Detail C"],
	 *     [100, 200, 300],
	 *     [150, 250, 350]
	 *   ],
	 *   style: excelStyle(
	 *     borderTop: "thick",
	 *     borderBottom: "thick",
	 *     borderLeft: "thick",
	 *     borderRight: "thick"
	 *   )
	 * )
	 *
	 * // Zelle mit verschachtelten, formatierten Zellen
	 * excelCell(
	 *   row: 5,
	 *   col: 0,
	 *   content: [
	 *     excelCell(content: "Header", style: excelStyle(bold: true, background: "#E8F5E8")),
	 *     excelCell(content: "Value", style: excelStyle(numberFormat: "#,##0.00", align: "right"))
	 *   ]
	 * )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cells that contain even small tables or formatted cell groups.
	 * </p>
	 *
	 * @param content
	 *        The content of the cell. This can be text, numbers, Boolean values, dates, an Excel formula
	 *        (created with <code>excelFormula()</code>) or a nested list of cells.
	 * @param row
	 *        The row number of the cell (0-based). If not specified, the current cursor position is used.
	 *        Type: Number.
	 * @param col
	 *        The column number of the cell (0-based). If not specified, the current cursor position is
	 *        used. Type: number.
	 * @param style
	 *        A style object created with <code>excelStyle()</code>. Type: <code>ExcelStyle</code>.
	 * @return A Map object containing the cell information for processing by <code>excelSheet()</code>.
	 */
	@Label("Excel cell")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static Map<String, Object> excelCell(@Mandatory Object content, Object row, Object col, Object style) {
		Map<String, Object> cell = new HashMap<>();
		cell.put(ExcelFile.PROP_CELL_CONTENT, content);
		cell.put(ExcelFile.PROP_CELL_ROW, asInt(CALL, row, -1));
		cell.put(ExcelFile.PROP_CELL_COL, asInt(CALL, col, -1));
		if (style != null) {
			if (!(style instanceof Map<?, ?> properties)) {
				throw new TopLogicException(I18NConstants.ERROR_INVALID_STYLE_ATTRIBUTE);
			}
			properties.forEach((property, value) -> cell.put((String) property, value));
		}
		return cell;
	}

	/**
	 * Creates an Excel formula that can be used in a cell. The function takes an Excel formula as a
	 * string and wraps it in a special format that is recognized and processed by the Excel creator.
	 * Formulas enable the creation of dynamic and interactive Excel tables in which values are
	 * automatically calculated based on other cell contents.
	 *
	 * <p>
	 * <b>Notes on use</b>
	 * </p>
	 *
	 * <ul>
	 * <li><b>No equals sign:</b> The formula should be specified without a leading "=" (e.g.
	 * "SUM(A1:A10)" instead of "=SUM(A1:A10)")</li>
	 * <li><b>Excel syntax:</b> Use the standard Excel formula syntax with English function
	 * names</li>
	 * <li><b>Cell references:</b> Cell references are specified as usual in Excel (e.g. "A1",
	 * "B2:C5")</li>
	 * <li><b>Text in formulas:</b> Text values in formulas must be enclosed in double quotation
	 * marks (e.g. "Hello")</li>
	 * <li><b>Combination with styles:</b> Formulas can be combined with all available styles</li>
	 * </ul>
	 *
	 * <p>
	 * <b>Supported formula types</b>
	 * </p>
	 *
	 * <ul>
	 * <li><b>Mathematical functions:</b> SUM, AVERAGE, COUNT, MAX, MIN, ROUND, etc.</li>
	 * <li><b>Logical functions:</b> IF, AND, OR, NOT, etc.</li>
	 * <li><b>Text functions:</b> CONCATENATE, LEFT, RIGHT, MID, UPPER, LOWER, etc.</li>
	 * <li><b>Date and time functions:</b> TODAY, NOW, DATE, YEAR, MONTH, DAY, etc.</li>
	 * <li><b>Search and reference functions:</b> VLOOKUP, HLOOKUP, INDEX, MATCH, etc.</li>
	 * <li><b>Statistical functions:</b> AVERAGEIFS, COUNTIFS, SUMIFS, etc.</li>
	 * </ul>
	 *
	 * <p>
	 * <b>Simple summation formula</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 5, col: 3, content: excelFormula("SUM(B3:D3)"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cell with formula that calculates the sum of cells B3 to D3.
	 * </p>
	 *
	 * <p>
	 * <b>Conditional formula</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 2, col: 4, content:
	 *     excelFormula("IF(B2&gt;1000, \"Überschritten\", \"Im Rahmen\")"),
	 *     style: {"color": "blue"})</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cell with conditional formula that displays "Exceeded" if B2 &gt; 1000,
	 * otherwise "In range".
	 * </p>
	 *
	 * <p>
	 * <b>Complex calculations</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 10, col: 5, content:
	 *     excelFormula("AVERAGEIFS(D2:D100, B2:B100, \"&gt;=2024-01-01\", C2:C100, \"Marketing\")"),
	 *     style: excelStyle(numberFormat: "0.00"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Two cells with the current date and time, suitably formatted.
	 * </p>
	 *
	 * <p>
	 * <b>Statistical formulas</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 0, col: 0, content: excelFormula("TODAY()"),
	 *     style: excelStyle(numberFormat: "DD.MM.YYYY"))
	 *
	 * excelCell(row: 0, col: 1, content: excelFormula("NOW()"),
	 *     style: excelStyle(numberFormat: "DD.MM.YYYY HH:MM"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cell with conditional formula that displays "Exceeded" if B2 &gt; 1000,
	 * otherwise "Within range".
	 * </p>
	 *
	 * <p>
	 * <b>Complex calculations</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 10, col: 5, content:
	 *     excelFormula("AVERAGEIFS(D2:D100, B2:B100, \"&gt;=2024-01-01\", C2:C100, \"Marketing\")"),
	 *     style: excelStyle(numberFormat: "0.00"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Cell with complex calculation of the average value based on several conditions.
	 * </p>
	 *
	 * <p>
	 * <b>Statistical formulas</b>
	 * </p>
	 *
	 * <pre>excelCell(row: 15, col: 2, content: excelFormula("COUNTIF(A2:A100, \"&gt;1000\")"),
	 *     style: excelStyle(background: "#FFF3CD"))
	 *
	 * excelCell(row: 16, col: 2, content: excelFormula("MAX(C2:C50)"),
	 *     style: excelStyle(background: "#D4EDDA"))
	 *
	 * excelCell(row: 17, col: 2, content: excelFormula("MIN(C2:C50)"),
	 *     style: excelStyle(background: "#F8D7DA"))</pre>
	 *
	 * <p>
	 * <b>Output: </b>Three cells with statistical calculations (number, maximum, minimum) and color
	 * highlighting.
	 * </p>
	 *
	 * @param formula
	 *        The Excel formula as a string (without leading equals sign). Type: Character string.
	 * @return A special map object that contains the formula information for processing by
	 *         <code>excelCell()</code>.
	 */
	@Label("Excel formula")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static Map<String, Object> excelFormula(@Mandatory Object formula) {
		Map<String, Object> result = new HashMap<>();
		result.put(ExcelFile.PROP_CELL_FORMULA, asString(formula));
		return result;
	}

	/**
	 * Creates a style object that can be used to format Excel cells. This function makes it possible
	 * to define formatting and apply it to multiple cells. By using <code>excelStyle()</code>, you
	 * can define and reuse formatting centrally.
	 *
	 * <p>
	 * <b>Simple header style</b>
	 * </p>
	 *
	 * <pre>// Header-Stil definieren
	 * headerStyle = excelStyle(
	 *   bold: true,
	 *   background: "#4472C4",
	 *   color: "white",
	 *   align: "center",
	 *   borderBottom: "thick"
	 * )
	 *
	 * // Anwendung in Zellen
	 * excelCell(row: 0, col: 0, content: "Produkt", style: $headerStyle)
	 * excelCell(row: 0, col: 1, content: "Preis", style: $headerStyle)
	 * excelCell(row: 0, col: 2, content: "Bestand", style: $headerStyle)</pre>
	 *
	 * <p>
	 * <b>Output: </b>Three header cells with uniform blue header style and bold white font.
	 * </p>
	 *
	 * <p>
	 * <b>Currency format style</b>
	 * </p>
	 *
	 * <pre>// Währungsformat-Stil
	 * currencyStyle = excelStyle(
	 *   numberFormat: "$#,##0.00",
	 *   align: "right",
	 *   bold: true
	 * )
	 *
	 * // Anwendung
	 * excelCell(row: 5, col: 1, content: 1250.50, style: $currencyStyle)
	 * excelCell(row: 6, col: 1, content: 899.99, style: $currencyStyle)</pre>
	 *
	 * <p>
	 * <b>Output: </b>Two cells with currency format: "$1,250.50" and "$899.99", right-aligned and
	 * bold.
	 * </p>
	 *
	 * <p>
	 * <b>Complete table style</b>
	 * </p>
	 *
	 * <pre>// Definition verschiedener Stile für eine Tabelle
	 * headerStyle = excelStyle(
	 *   bold: true,
	 *   background: "#2C3E50",
	 *   color: "white",
	 *   align: "center",
	 *   borderBottom: "double",
	 *   borderTop: "double",
	 *   borderLeft: "thin",
	 *   borderRight: "thin"
	 * )
	 *
	 * dataStyle = excelStyle(
	 *   align: "right",
	 *   numberFormat: "#,##0.00",
	 *   borderLeft: "thin",
	 *   borderRight: "thin"
	 * )
	 *
	 * highlightStyle = excelStyle(
	 *   background: "#FFF3CD",
	 *   bold: true,
	 *   color: "#856404",
	 *   borderLeft: "thin",
	 *   borderRight: "thin"
	 * )
	 *
	 * // Anwendung in einer Tabelle
	 * excelCell(row: 0, col: 0, content: "Monat", style: $headerStyle)
	 * excelCell(row: 0, col: 1, content: "Umsatz", style: $headerStyle)
	 * excelCell(row: 0, col: 2, content: "Kosten", style: $headerStyle)
	 *
	 * excelCell(row: 1, col: 0, content: "Januar", style: $dataStyle)
	 * excelCell(row: 1, col: 1, content: 50000, style: $dataStyle)
	 * excelCell(row: 1, col: 2, content: 35000, style: $dataStyle)
	 *
	 * excelCell(row: 2, col: 0, content: "Februar", style: $dataStyle)
	 * excelCell(row: 2, col: 1, content: 55000, style: $highlightStyle)
	 * excelCell(row: 2, col: 2, content: 38000, style: $dataStyle)</pre>
	 *
	 * <p>
	 * <b>Output: </b>Fully formatted table with different styles for header, data and highlighted
	 * values.
	 * </p>
	 *
	 * @param color
	 *        Font color of the cell. Supports color names (e.g. "red", "blue") or hex codes (e.g.
	 *        "#FF0000"). Type: Character string.
	 * @param background
	 *        Background color of the cell. Supports color names or hex codes. Type: Character string.
	 * @param bold
	 *        Determines whether the text should be displayed in bold. Type: Boolean.
	 * @param italic
	 *        Determines whether the text should be displayed in italics. Type: Boolean.
	 * @param fontSize
	 *        Font size in points. Type: Number.
	 * @param fontFamily
	 *        Font name (e.g. "Arial", "Calibri", "Times New Roman"). Type: Character string.
	 * @param borderTop
	 *        Upper border style. Supports values such as "thin", "medium", "thick", "double", "dashed",
	 *        "dotted". Type: Character string.
	 * @param borderBottom
	 *        Bottom border style. Type: Character string.
	 * @param borderLeft
	 *        Left border style. Type: Character string.
	 * @param borderRight
	 *        Right border style. Type: Character string.
	 * @param align
	 *        Horizontal alignment. Supports "left", "center", "right", "fill", "justify". Type: Character
	 *        string.
	 * @param valign
	 *        Vertical alignment. Supports "top", "center", "bottom". Type: Character string.
	 * @param numberFormat
	 *        Number format for the cell (e.g. "$#,##0.00", "0.00%", "DD.MM.YYYY"). A date cell without a
	 *        number format shows "yyyy-mm-dd", or "yyyy-mm-dd hh:mm" if the date has a time. Type:
	 *        Character string.
	 * @param rowSpan
	 *        Number of rows over which the cell should span (cell merge). Type: Number.
	 * @param colSpan
	 *        Number of columns over which the cell should extend (cell merge). Type: number.
	 * @return A Map object containing the style information for use in <code>excelCell()</code>.
	 */
	@Label("Excel style")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static Map<String, Object> excelStyle(Object color, Object background, Object bold, Object italic,
			Object fontSize, Object fontFamily, Object borderTop, Object borderBottom, Object borderLeft,
			Object borderRight, Object align, Object valign, Object numberFormat, @IntDefault(-1) Object rowSpan,
			@IntDefault(-1) Object colSpan) {
		Map<String, Object> style = new HashMap<>();
		style.put(ExcelFile.PROP_COLOR, color);
		style.put(ExcelFile.PROP_BACKGROUND, background);
		style.put(ExcelFile.PROP_BOLD, bold);
		style.put(ExcelFile.PROP_ITALIC, italic);
		style.put(ExcelFile.PROP_FONT_SIZE, fontSize);
		style.put(ExcelFile.PROP_FONT_FAMILY, fontFamily);
		style.put(ExcelFile.PROP_BORDER_TOP, borderTop);
		style.put(ExcelFile.PROP_BORDER_BOTTOM, borderBottom);
		style.put(ExcelFile.PROP_BORDER_LEFT, borderLeft);
		style.put(ExcelFile.PROP_BORDER_RIGHT, borderRight);
		style.put(ExcelFile.PROP_ALIGN, align);
		style.put(ExcelFile.PROP_VALIGN, valign);
		style.put(ExcelFile.PROP_NUMBER_FORMAT, numberFormat);
		style.put(ExcelFile.PROP_ROW_SPAN, rowSpan);
		style.put(ExcelFile.PROP_COL_SPAN, colSpan);
		style.values().removeIf(Objects::isNull);
		return style;
	}

	/**
	 * Reads the Excel file entered and creates a data structure from it. The sheet name is used as
	 * the key for the map. The associated lists are derived from the contents of the sheet. The
	 * first sheet is imported by default, but you can also select all sheets, the active sheet or
	 * specific sheets by index or name.
	 *
	 * <p>
	 * <b>Notes on the behavior</b>
	 * </p>
	 *
	 * <p>
	 * The priority of the parameters is as follows:
	 * </p>
	 *
	 * <ol>
	 * <li>If <b><code>importAllSheets:true</code> </b>all available sheets are imported, regardless
	 * of the other parameters.</li>
	 * <li>If <b><code>importAllSheets:false</code> </b>and <b><code>importSheets</code> are </b>
	 * <b>not empty </b>, only the sheets specified in <b><code>importSheets</code> </b>are
	 * imported.</li>
	 * <li>If <b><code>importAllSheets:false</code></b>, <b><code>importSheets</code> is </b>
	 * <b>empty </b>and <b><code>importActiveSheet:true</code> </b>is empty, the active sheet is
	 * imported.</li>
	 * <li>If <b><code>importAllSheets:false</code></b>, <b><code>importSheets</code> is </b>
	 * <b>empty </b>and <b><code>importActiveSheet:false</code> </b>the first sheet is imported.</li>
	 * </ol>
	 *
	 * <p>
	 * The default case (without parameters) corresponds to case 4: The first sheet is imported.
	 * </p>
	 *
	 * <p>
	 * <b>Header specification:</b>
	 * </p>
	 *
	 * <p>
	 * The headers can be defined in various ways:
	 * </p>
	 *
	 * <ul>
	 * <li><b>Single cell</b>: e.g. "A1", "B2" - Imports the value at this position as header</li>
	 * <li><b>Cell range</b>: e.g. "A1:C1" - Imports all values in this range as header</li>
	 * <li><b>Parent header</b>: e.g. "A1-&gt;B2:C2" - Uses the value of A1 as the parent header for
	 * the values in B2 to C2</li>
	 * </ul>
	 *
	 * <p>
	 * The "all" key can be used to apply the header definitions to all sheets:
	 * </p>
	 *
	 * <pre>headers: {"all": ["B2:F2"]}</pre>
	 *
	 * <p>
	 * You can also specify the headers as a list. In this case, the header definitions are applied
	 * to all sheets:
	 * </p>
	 *
	 * <pre>headers: ["B2:F2"]</pre>
	 *
	 * <p>
	 * The advantage of using the "all" key is that you can define separate headers for the
	 * individual sheets:
	 * </p>
	 *
	 * <pre>headers: {
	 *   "all": ["A1", "B1:C1"], // für allen anderen Sheets
	 *   0: ["A2", "B2"] // für das Sheet mit Index 0
	 * }</pre>
	 *
	 * <p>
	 * You can also specify different header definitions for different sheets:
	 * </p>
	 *
	 * <pre>headers: {
	 *   "Sheet1": ["A1", "B1:C1"],
	 *   0: ["A2", "B2"] // für das Sheet mit Index 0
	 * }</pre>
	 *
	 * <p>
	 * The structure of an example Excel file is described below. The file has three sheets: "Test",
	 * "0" and "Comparison". Sheet "0" is the active sheet.
	 * </p>
	 *
	 * <p>
	 * <img/> <img/>
	 * </p>
	 *
	 * <p>
	 * <img/>
	 * </p>
	 *
	 * <p>
	 * It is also assumed that this file is already saved in a variable <code>importedData</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1: Standard import of the first sheet</b>
	 * </p>
	 *
	 * <pre>{
	 *     ...
	 *     $importedData.parseExcel();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <pre>{
	 *   "0": [
	 *     {
	 *       "A": "",
	 *       "B": "",
	 *       "C": "",
	 *       "D": "",
	 *       "E": "",
	 *       "F": "",
	 *       "G": "",
	 *       "H": "",
	 *       "I": "",
	 *       "J": "",
	 *       "K": "",
	 *       "L": ""
	 *     },
	 *     {
	 *       "A": "",
	 *       "B": "Date",
	 *       "C": "Integer",
	 *       "D": "Float",
	 *       "E": "Percent",
	 *       "F": "Währung",
	 *       "G": "",
	 *       "H": "",
	 *       "I": "I2",
	 *       "J": "",
	 *       "K": "",
	 *       "L": ""
	 *     },
	 *     {
	 *       "A": "",
	 *       "B": "Thu Aug 01 00:00:00 CEST 2024",
	 *       "C": 120.0,
	 *       "D": 12.85,
	 *       "E": 0.1070833,
	 *       "F": 5.35,
	 *       "G": "",
	 *       "H": "",
	 *       "I": "",
	 *       "J": "J3",
	 *       "K": "",
	 *       "L": ""
	 *     },
	 *     {
	 *       "A": "",
	 *       "B": "Fri Aug 02 00:00:00 CEST 2024",
	 *       "C": 200.0,
	 *       "D": 20.2,
	 *       "E": "0.101",
	 *       "F": 5.05,
	 *       "G": "",
	 *       "H": "",
	 *       "I": "",
	 *       "J": "",
	 *       "K": "K4",
	 *       "L": ""
	 *     },
	 *     {
	 *       "A": "",
	 *       "B": "Sat Aug 03 00:00:00 CEST 2024",
	 *       "C": 300.0,
	 *       "D": 66.6,
	 *       "E": 0.222,
	 *       "F": 11.1,
	 *       "G": "",
	 *       "H": "",
	 *       "I": "",
	 *       "J": "",
	 *       "K": "",
	 *       "L": "L5"
	 *     },
	 *     {
	 *       "A": "",
	 *       "B": "",
	 *       "C": "",
	 *       "D": "",
	 *       "E": "",
	 *       "F": "",
	 *       "G": "",
	 *       "H": "",
	 *       "I": "",
	 *       "J": "",
	 *       "K": "",
	 *       "L": ""
	 *     },
	 *     {
	 *       "A": "",
	 *       "B": "Summe",
	 *       "C": 620.0,
	 *       "D": 99.65,
	 *       "E": 0.4300833,
	 *       "F": 21.5,
	 *       "G": "",
	 *       "H": "",
	 *       "I": "I7",
	 *       "J": "J7",
	 *       "K": "K7",
	 *       "L": "L7"
	 *     }
	 *   ]
	 * }</pre>
	 *
	 * <p>
	 * When <code>$importedData.parseExcel()</code> is called, the first sheet of the Excel file is
	 * imported. A list of headers is generated first. The width of the columns corresponds to the
	 * longest column name. The entries from the columns are then mapped accordingly, with missing
	 * entries being filled with empty strings. For connected cells (here B1 - C1), the value for the
	 * smallest column name is entered. Since
	 * </p>
	 *
	 * <p>
	 * <b>Example 2: Importing a specific sheet by index</b>
	 * </p>
	 *
	 * <pre>{
	 *     ...
	 *     $importedData.parseExcel(importSheets: 1);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output: </b>
	 * </p>
	 *
	 * <pre>[
	 *   {
	 *     "A": "",
	 *     "B": "Verbundene Zellen",
	 *     "C": "",
	 *     "D": ""
	 *   },
	 *   {
	 *     "A": "A2",
	 *     "B": "B2",
	 *     "C": "C2",
	 *     "D": "D2"
	 *   },
	 *   {
	 *     "A": "A3",
	 *     "B": "B3",
	 *     "C": "C3",
	 *     "D": "D3"
	 *   },
	 *   {
	 *     "A": "A4",
	 *     "B": "B4",
	 *     "C": "C4",
	 *     "D": "D4"
	 *   }
	 * ]</pre>
	 *
	 * <p>
	 * <b>Example 3: Importing several sheets</b>
	 * </p>
	 *
	 * <pre>{
	 *     ...
	 *     $importedData.parseExcel(importSheets: [0, "0"]);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> {0=[...], "0"=[...]}
	 * </p>
	 *
	 * <p>
	 * Here, when <code>parseExcel()</code> is called, it is specified that the first sheet and the
	 * sheet with the name 0 are to be imported.
	 * </p>
	 *
	 * <p>
	 * <b>Example 4: Import with complex header definitions</b>
	 * </p>
	 *
	 * <pre>{
	 *     ...
	 *     $importedData.parseExcel(importSheets: "Vergleich",
	 *         headers:{"Vergleich": ["C3", "D3", "E3-&gt;E4:F4", "G3-&gt;G4:H4"]});
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <pre>{
	 *   "Vergleich": [
	 *     {
	 *       "Aktuelles Jahr": {
	 *         "Ausgaben": "W15",
	 *         "Einnahmen": "W14"
	 *       },
	 *       "Vorjahr": {
	 *         "Ausgaben": "W13_2",
	 *         "Einnahmen": "W13_1"
	 *       },
	 *       "H1": "W11",
	 *       "H2": "W12"
	 *     },
	 *     {
	 *       "Aktuelles Jahr": {
	 *         "Ausgaben": "",
	 *         "Einnahmen": "W24"
	 *       },
	 *       "Vorjahr": {
	 *         "Ausgaben": "",
	 *         "Einnahmen": "W23_1"
	 *       },
	 *       "H1": "W21",
	 *       "H2": "W22"
	 *     },
	 *     {
	 *       "Aktuelles Jahr": {
	 *         "Ausgaben": "W35",
	 *         "Einnahmen": ""
	 *       },
	 *       "Vorjahr": {
	 *         "Ausgaben": "W33_2",
	 *         "Einnahmen": ""
	 *       },
	 *       "H1": "W31",
	 *       "H2": "W32"
	 *     },
	 *     {
	 *       "Aktuelles Jahr": {
	 *         "Ausgaben": "",
	 *         "Einnahmen": "W44"
	 *       },
	 *       "Vorjahr": {
	 *         "Ausgaben": "",
	 *         "Einnahmen": ""
	 *       },
	 *       "H1": "",
	 *       "H2": "W42"
	 *     },
	 *     {
	 *       "Aktuelles Jahr": {
	 *         "Ausgaben": "",
	 *         "Einnahmen": ""
	 *       },
	 *       "Vorjahr": {
	 *         "Ausgaben": "W53_2",
	 *         "Einnahmen": "W53_1"
	 *       },
	 *       "H1": "",
	 *       "H2": ""
	 *     }
	 *   ]
	 * }</pre>
	 *
	 * <p>
	 * Here, when <code>parseExcel()</code> is called, it is specified that the sheet with the name
	 * "Comparison" is to be imported and that the headers in this sheet are to be found in positions
	 * C3, D3, E3 (as main header) with subheader E4 and F4, G3 (as main header) with subheaders G4
	 * and H4. Now all rows from the fifth row and only columns C to H are imported and mapped
	 * accordingly.
	 * </p>
	 *
	 * <p>
	 * <b>Example 5: Import with header area</b>
	 * </p>
	 *
	 * <pre>{
	 *     ...
	 *     $importedData.parseExcel(importSheets: "Test",
	 *         headers:{"Test": "B2:F2"});
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <pre>{
	 *   "Test": [
	 *     {
	 *       "Integer": 120.0,
	 *       "Float": 12.85,
	 *       "Percent": 0.1070833,
	 *       "Währung": 5.35,
	 *       "Date": "Thu Aug 01 00:00:00 CEST 2024"
	 *     },
	 *     {
	 *       "Integer": 200.0,
	 *       "Float": 20.2,
	 *       "Percent": 0.101,
	 *       "Währung": 5.05,
	 *       "Date": "Fri Aug 02 00:00:00 CEST 2024"
	 *     },
	 *     {
	 *       "Integer": 300.0,
	 *       "Float": 66.6,
	 *       "Percent": 0.222,
	 *       "Währung": 11.1,
	 *       "Date": "Sat Aug 03 00:00:00 CEST 2024"
	 *     },
	 *     {
	 *       "Integer": "",
	 *       "Float": "",
	 *       "Percent": "",
	 *       "Währung": "",
	 *       "Date": ""
	 *     },
	 *     {
	 *       "Integer": 620.0,
	 *       "Float": 99.65,
	 *       "Percent": 0.4300833,
	 *       "Währung": 21.5,
	 *       "Date": "Summe"
	 *     }
	 *   ]
	 * }</pre>
	 *
	 * <p>
	 * Here, when calling <code>parseExcel()</code>, it is specified that the sheet with the name
	 * "Test" is to be imported and that the headers in this sheet are to be found in positions B2 to
	 * F2. Now all rows from the third row and only columns B to F are imported and mapped
	 * accordingly.
	 * </p>
	 *
	 * <p>
	 * <b>Example 6: Import with raw data</b>
	 * </p>
	 *
	 * <pre>{
	 *     ...
	 *     $importedData.parseExcel(importSheets: "Test", raw:true);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <pre>{
	 *   "Test": [
	 *     [],
	 *     [
	 *       null,
	 *       "Date",
	 *       "Integer",
	 *       "Float",
	 *       "Percent",
	 *       "Währung",
	 *       null,
	 *       null,
	 *       "I2"
	 *     ],
	 *     [
	 *       null,
	 *       "Thu Aug 01 00:00:00 CEST 2024",
	 *       120.0,
	 *       12.85,
	 *       0.1070833,
	 *       5.35,
	 *       null,
	 *       null,
	 *       null,
	 *       "J3"
	 *     ],
	 *     [
	 *       null,
	 *       "Fri Aug 02 00:00:00 CEST 2024",
	 *       200.0,
	 *       20.2,
	 *       0.101,
	 *       5.05,
	 *       null,
	 *       null,
	 *       null,
	 *       null,
	 *       "K4"
	 *     ],
	 *     [
	 *       null,
	 *       "Sat Aug 03 00:00:00 CEST 2024",
	 *       300.0,
	 *       66.6,
	 *       0.222,
	 *       11.1,
	 *       null,
	 *       null,
	 *       null,
	 *       null,
	 *       null,
	 *       "L5"
	 *     ],
	 *     [],
	 *     [
	 *       null,
	 *       "Summe",
	 *       620.0,
	 *       99.65,
	 *       0.4300833,
	 *       21.5,
	 *       null,
	 *       null,
	 *       "I7",
	 *       "J7",
	 *       "K7",
	 *       "L7"
	 *     ]
	 *   ]
	 * }</pre>
	 *
	 * <p>
	 * Calling <code>parseExcel(importSheers: "Test", raw:true)</code> returns a map of lists of
	 * lists for the "Test" sheet.
	 * </p>
	 *
	 * <p>
	 * <b>Example 7: Import with formula evaluation</b>
	 * </p>
	 *
	 * <p>
	 * In this example, the Excel file shows a simple table with three columns:
	 * </p>
	 *
	 * <ul>
	 * <li>Column A contains fixed values (10, 15, 20)</li>
	 * <li>Column B contains formulas that double the value from column A (=A2*2, =A3*2, =A4*2)</li>
	 * <li>Column C contains formulas that add the values from columns A and B (=A2+B2, =A3+B3,
	 * =A4+B4)</li>
	 * </ul>
	 *
	 * <pre>{
	 *     // Mit Formelauswertung (Standard)
	 *     $importedData.parseExcel(importSheets: "Formeln",
	 *     headers:{"Formeln": ["A1", "B1", "C1"]});
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <pre>{
	 *     "Formeln": [
	 *     {
	 *     "Wert": 10,
	 *     "Formel": 20,
	 *     "Summe": 30
	 *     },
	 *     {
	 *     "Wert": 15,
	 *     "Formel": 30,
	 *     "Summe": 45
	 *     },
	 *     {
	 *     "Wert": 20,
	 *     "Formel": 40,
	 *     "Summe": 60
	 *     }
	 *     ]
	 * }</pre>
	 *
	 * <p>
	 * The formulas are evaluated with <code>evaluateFormulas:true</code> and the calculated results
	 * are returned.
	 * </p>
	 *
	 * <pre>{
	 *     // Ohne Formelauswertung
	 *     $importedData.parseExcel(importSheets: "Formeln",
	 *     headers:{"Formeln": ["A1", "B1", "C1"]},
	 *     evaluateFormulas: false);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <pre>{
	 *     "Formeln": [
	 *     {
	 *     "Wert": 10,
	 *     "Formel": "=A2*2",
	 *     "Summe": "=A2+B2"
	 *     },
	 *     {
	 *     "Wert": 15,
	 *     "Formel": "=A3*2",
	 *     "Summe": "=A3+B3"
	 *     },
	 *     {
	 *     "Wert": 20,
	 *     "Formel": "=A4*2",
	 *     "Summe": "=A4+B4"
	 *     }
	 *     ]
	 * }</pre>
	 *
	 * <p>
	 * With <code>evaluateFormulas:false</code> the formulas themselves are returned as text.
	 * </p>
	 *
	 * @param input
	 *        Excel file (.xls or .xlsx). Type: Binary value.
	 * @param importAllSheets
	 *        Whether all sheets should be imported from the file.
	 * @param importSheets
	 *        List of sheets to be imported. Sheet names are permitted as strings and/or sheet positions in
	 *        the file (starting with 0). For example, if you enter <code>importSheets</code> : [0, "1",
	 *        "Table2"], the first sheet and the sheets with the names "1" and "Table2" are imported. Type:
	 *        List.
	 * @param headers
	 *        Map with sheet name as key and positions of the headers in the sheet as value. Individual
	 *        positions or areas (e.g. "B2:F2") or a list of positions and/or areas are permitted as a valid
	 *        value.
	 *
	 *        <p>
	 *        If you do not specify a sheet name, the specified value (e.g. list of ranges) is used as the
	 *        header for all sheets. Type: Map / List.
	 *        </p>
	 * @param importActiveSheet
	 *        Whether the active sheet should be imported.
	 *
	 *        <p>
	 *        The active sheet is the sheet that was last edited and saved, which is also displayed directly
	 *        (at least in Windows) when the Excel file is opened.
	 *        </p>
	 * @param raw
	 *        Whether the function should return the raw data as a list of rows, with each row displayed as
	 *        a list of column values. If <b><code>raw:false</code></b> (default), the function returns a
	 *        list of rows instead, with each row represented as a map that maps column values to headers.
	 *
	 *        <p>
	 *        In case <b><code>headers:null</code></b> and <b><code>raw:false</code></b> a list of headers
	 *        corresponding to the Excel column names (A, B, C, ...) is generated first. The number of
	 *        headers generated corresponds to the maximum width of the data in the Excel table. The entries
	 *        from the columns are then assigned to the corresponding header keys, with missing entries
	 *        being filled with empty strings.
	 *        </p>
	 * @param evaluateFormulas
	 *        Whether formulas in the Excel file should be evaluated. If
	 *        <b><code>evaluateFormulas:true</code></b> (default), the formulas are evaluated and the result
	 *        is returned. If <b><code>evaluateFormulas:false</code></b>the formula itself is returned as
	 *        text.
	 * @return <ol>
	 *         <li>One list (for <b><code>raw:true</code></b>) or a map (with <b><code>raw:false</code></b>)
	 *         with column values is generated</li>
	 *         <li>These row objects are summarized per sheet in a list</li>
	 *         <li>A map entry with sheet name/sheet number as the key and the list as the value is created
	 *         for each sheet</li>
	 *         <li>If only one sheet is parsed, then only the corresponding list is returned (no map with an
	 *         entry)</li>
	 *         </ol>
	 *
	 *         <p>
	 *         A number cell yields a number, a cell formatted as date yields a date. This also holds for the
	 *         result of an evaluated formula. A date without a time (00:00) is read as a day, a date with a
	 *         time as a point in time in the time zone of the user. Type: Map&lt;Object, List&gt; / a list.
	 *         </p>
	 */
	@Label("Excel Parser")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Object parseExcel(@Mandatory Object input, boolean importAllSheets, Object importSheets,
			Object headers, boolean importActiveSheet, boolean raw,
			@BooleanDefault(true) boolean evaluateFormulas) {
		return new ParseExcel().parse(input, importAllSheets, importSheets, headers, importActiveSheet, raw,
			evaluateFormulas);
	}

}
