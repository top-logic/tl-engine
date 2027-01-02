/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.List;

import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.DoubleDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.i18n.log.BufferingI18NLog;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.json.JSON.ParseException;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.operations.CallDependent;
import com.top_logic.model.search.expr.config.operations.CallProperties;
import com.top_logic.model.search.expr.config.operations.Effect;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.Unfiltered;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.model.search.expr.config.operations.struct.ToConfig;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * TL-Script functions converting values from and to data formats such as PDF, CSV, JSON and XML.
 */
@ScriptPrefix("")
public class DataFormatFunctions extends TLScriptFunctions {

	/**
	 * Converts HTML content into a PDF document. The HTML is rendered as a PDF using the Flying
	 * Saucer library, which produces high-quality PDF output from well-formed XHTML.
	 *
	 * <p>
	 * This function accepts four types of input:
	 * </p>
	 *
	 * <ul>
	 * <li><b>String:</b> Plain HTML as a multi-line string literal (with triple quotes
	 * <code>"""..."""</code>)</li>
	 * <li><b>HTML:</b> HTML with embedded TL-Script expressions (with HTML literal syntax with
	 * triple curly braces <code>{{{...}}}</code>)</li>
	 * <li><b>Structured text:</b> Rich text content from WYSIWYG editor fields with embedded images.
	 * Images are automatically converted to BASE64 data URIs for PDF rendering</li>
	 * <li><b>Binary data:</b> Binary data with content type <code>text/html</code> or
	 * <code>text/plain</code> containing HTML markup</li>
	 * </ul>
	 *
	 * <p>
	 * This function is particularly useful for creating reports, invoices or other documents that
	 * need to be generated dynamically from HTML templates and exported as PDF.
	 * </p>
	 *
	 * <p>
	 * <b>Important:</b> The HTML must be well-formed XHTML. All tags must be properly closed, and
	 * self-closing tags should use XHTML syntax (e.g. <code>&lt;br/&gt;</code> instead of
	 * <code>&lt;br&gt;</code>).
	 * </p>
	 *
	 * <p>
	 * <b>Characters:</b> The built-in fonts of a PDF know only the characters of the Windows code
	 * page 1252; other characters such as a minus sign (−) or an arrow (→) are left out. For such
	 * text, the style of the HTML names the font family <code>Inter</code> (e.g.
	 * <code>&lt;style&gt;body {font-family: Inter}&lt;/style&gt;</code>), which is embedded into the
	 * PDF. Its bold face is semi-bold (<code>font-weight: 600</code>); there is no italic face,
	 * italic text is slanted.
	 * </p>
	 *
	 * <p>
	 * <b>Technical information</b>
	 * </p>
	 *
	 * <ul>
	 * <li><b>Standard settings:</b> Standard page size is A4 (1240x1754 pixels at 150 DPI = 210mm x
	 * 297mm)</li>
	 * <li><b>Standard paper formats:</b> The <code>pageSize</code> parameter supports A0 to A6 as
	 * well as LETTER, LEGAL and TABLOID. Dimensions are calculated automatically based on the
	 * resolution</li>
	 * <li><b>Landscape format:</b> At <code>landscape: true</code>, width and height are swapped.
	 * This works regardless of whether <code>pageSize</code> or user-defined dimensions are
	 * used</li>
	 * <li><b>Resolution:</b> Standard resolution is 150 DPI, suitable for most print and screen
	 * views. Higher values (e.g. 300 DPI) produce better quality but larger files</li>
	 * <li><b>Margins:</b> Standard margins are 15mm (left, right, top) and 10mm (bottom). Margins
	 * are given in pixels at the selected resolution</li>
	 * <li><b>Page size calculations:</b> <ul>
	 * <li>A4 at 150 DPI: 1240 x 1754 pixels</li>
	 * <li>US Letter at 150 DPI: 1275 x 1650 pixels</li>
	 * <li>A4 at 300 DPI: 2480 x 3508 pixels</li>
	 * <li>Formula: Pixel = (millimeter / 25.4) × DPI</li> </ul> </li>
	 * <li><b>CSS support:</b> Basic CSS2 styles are supported. Complex CSS3 features may not be
	 * rendered correctly</li>
	 * <li><b>Images:</b> External images require accessible URLs. Base64 encoded images are
	 * supported</li>
	 * <li><b>Fonts:</b> Standard fonts are available. Custom fonts may require additional
	 * configuration</li>
	 * <li><b>Named parameters:</b> Use named parameters for more clarity (e.g. <code>pageSize: "A4",
	 * landscape: true</code>). This avoids specifying null for unused positional parameters</li>
	 * </ul>
	 *
	 * <p>
	 * <b>Simple PDF with from text</b>
	 * </p>
	 *
	 * <pre>pdfFile("""
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Hallo Welt&lt;/h1&gt;
	 *       &lt;p&gt;Dies ist ein aus HTML generiertes PDF.&lt;/p&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * """)</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF document with the name "document.pdf" containing "Hello world" as a
	 * heading and a text paragraph.
	 * </p>
	 *
	 * <p>
	 * <b>PDF with HTML fragment and dynamic content</b>
	 * </p>
	 *
	 * <pre>pdfFile({{{
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Rechnung für {$customer.get(`my.module:Customer#name`)}&lt;/h1&gt;
	 *       &lt;p&gt;Datum: {dateFormat('yyyy-MM-dd').format(now())}&lt;/p&gt;
	 *       &lt;p&gt;Betrag: {$invoice.get(`my.module:Invoice#amount`)}&lt;/p&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * }}}, "rechnung-" + $invoice.get(`my.module:Invoice#number`))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF with dynamically generated content. The <code>{{{...}}}</code> syntax
	 * enables the embedding of TL-Script expressions directly in the HTML, which are evaluated and
	 * securely HTML-encoded before the PDF is generated.
	 * </p>
	 *
	 * <p>
	 * <b>PDF with user-defined file name</b>
	 * </p>
	 *
	 * <pre>pdfFile("""
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Rechnung&lt;/h1&gt;
	 *       &lt;p&gt;Rechnung #12345&lt;/p&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * """, "rechnung-12345")</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF document with the name "rechnung-12345.pdf". The .pdf extension is added
	 * automatically.
	 * </p>
	 *
	 * <p>
	 * <b>Styled report with dynamic file name</b>
	 * </p>
	 *
	 * <pre>pdfFile({{{
	 *   &lt;html&gt;
	 *     &lt;head&gt;
	 *       &lt;style&gt;
	 *         body \{ font-family: Arial, sans-serif; \}
	 *         h1 \{ color: #333366; \}
	 *         table \{ border-collapse: collapse; width: 100%; \}
	 *         th, td \{ border: 1px solid #ddd; padding: 8px; \}
	 *         th \{ background-color: #4CAF50; color: white; \}
	 *       &lt;/style&gt;
	 *     &lt;/head&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Verkaufsbericht&lt;/h1&gt;
	 *       &lt;p&gt;Erstellt am: {dateFormat('yyyy-MM-dd').format(now())}&lt;/p&gt;
	 *       &lt;table&gt;
	 *         &lt;tr&gt;
	 *           &lt;th&gt;Produkt&lt;/th&gt;
	 *           &lt;th&gt;Menge&lt;/th&gt;
	 *         &lt;/tr&gt;
	 *         &lt;tr&gt;
	 *           &lt;td&gt;Widget A&lt;/td&gt;
	 *           &lt;td&gt;150&lt;/td&gt;
	 *         &lt;/tr&gt;
	 *       &lt;/table&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * }}}, "verkaufsbericht-" + dateFormat('yyyy-MM-dd').format(now()))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A styled PDF report with the name "sales-report-2025-10-22.pdf", including
	 * table, embedded CSS styles and dynamic date.
	 * </p>
	 *
	 * <p>
	 * <b>Dynamic content with iteration</b>
	 * </p>
	 *
	 * <pre>pdfFile({{{
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Rechnungspositionen&lt;/h1&gt;
	 *       &lt;ul&gt;
	 *         {$items.map(item -> {{{
	 *           &lt;li&gt;{item.get(`my.module:Item#name`)} - {item.get(`my.module:Item#price`)}&lt;/li&gt;
	 *         }}})}
	 *       &lt;/ul&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * }}})</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF with a dynamically generated list of invoice items.
	 * </p>
	 *
	 * <p>
	 * <b>PDF from <code>StructuredText</code> (WYSIWYG content)</b>
	 * </p>
	 *
	 * <pre>// WYSIWYG-Editor-Inhalt in PDF konvertieren
	 * pdfFile($object.get(`my.module:Article#content`), name: "artikel.pdf")</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF generated from <code>StructuredText</code> content. All embedded images
	 * in the WYSIWYG field are automatically converted to BASE64 data URIs and inserted into the
	 * PDF.
	 * </p>
	 *
	 * <p>
	 * <b>Use of standard paper formats</b>
	 * </p>
	 *
	 * <pre>// US Letter Papierformat
	 * pdfFile("""
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;US Letter Dokument&lt;/h1&gt;
	 *       &lt;p&gt;Dieses Dokument verwendet das US Letter Papierformat.&lt;/p&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * """, name: "letter-doc.pdf", pageSize: "LETTER")</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF with US Letter paper size (216 x 279 mm) at the standard resolution of
	 * 150 DPI.
	 * </p>
	 *
	 * <p>
	 * <b>Landscape format</b>
	 * </p>
	 *
	 * <pre>// A4 Querformat für breite Inhalte
	 * pdfFile({{{
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Breiter Bericht&lt;/h1&gt;
	 *       &lt;table style="width: 100%"&gt;
	 *         &lt;tr&gt;
	 *           &lt;th&gt;Spalte 1&lt;/th&gt;
	 *           &lt;th&gt;Spalte 2&lt;/th&gt;
	 *           &lt;th&gt;Spalte 3&lt;/th&gt;
	 *           &lt;th&gt;Spalte 4&lt;/th&gt;
	 *           &lt;th&gt;Spalte 5&lt;/th&gt;
	 *         &lt;/tr&gt;
	 *       &lt;/table&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * }}}, name: "breiter-bericht.pdf", pageSize: "A4", landscape: true)</pre>
	 *
	 * <p>
	 * <b>Output</b>: A PDF in A4 landscape format (297 x 210 mm), ideal for wide tables or diagrams.
	 * </p>
	 *
	 * <p>
	 * <b>Custom page size and resolution</b>
	 * </p>
	 *
	 * <pre>// US Letter-Format bei 200 DPI mit benutzerdefinierten Rändern
	 * pdfFile("""
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Hochqualitativer Bericht&lt;/h1&gt;
	 *       &lt;p&gt;Dieses Dokument wird mit höherer Auflösung gerendert.&lt;/p&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * """, name: "bericht.pdf", pageSize: "LETTER", resolution: 200,
	 *     marginLeft: 100, marginRight: 100, marginTop: 100, marginBottom: 100)</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF with US letter page size at 200 DPI and 100 pixel margins on all pages.
	 * </p>
	 *
	 * <p>
	 * <b>Minimum margins for maximum content</b>
	 * </p>
	 *
	 * <pre>// A4 mit minimalen Rändern
	 * pdfFile({{{
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Ganzseitiger Inhalt&lt;/h1&gt;
	 *       &lt;p&gt;Dies verwendet minimale Ränder, um den Inhaltsbereich zu maximieren.&lt;/p&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * }}}, name: "vollseite.pdf", pageSize: "A4",
	 *     marginLeft: 20, marginRight: 20, marginTop: 20, marginBottom: 20)</pre>
	 *
	 * <p>
	 * <b>Output</b>: A PDF with A4 page size and minimum 20-pixel margins (approx. 3.4mm at 150
	 * DPI).
	 * </p>
	 *
	 * <p>
	 * <b>Large formats with A3</b>
	 * </p>
	 *
	 * <pre>// A3 für große Diagramme
	 * pdfFile({{{
	 *   &lt;html&gt;
	 *     &lt;body&gt;
	 *       &lt;h1&gt;Architekturdiagramm&lt;/h1&gt;
	 *       &lt;!-- Großer Diagramminhalt --&gt;
	 *     &lt;/body&gt;
	 *   &lt;/html&gt;
	 * }}}, name: "diagramm.pdf", pageSize: "A3")</pre>
	 *
	 * <p>
	 * <b>Output:</b> A PDF with A3 page size (297 x 420 mm), suitable for large diagrams or posters.
	 * </p>
	 *
	 * @param html
	 *        The HTML content to be converted to PDF. Can be a simple string (with triple quotes
	 *        <code>"""..."""</code>), an HTMLFragment (with triple curly braces <code>{{{...}}}</code>
	 *        syntax with embedded TL-Script expressions), a <code>StructuredText</code> from WYSIWYG editor
	 *        fields (with automatically embedded BASE64 images) or a binary data with content type
	 *        <code>text/html</code> or <code>text/plain</code>. Must be well-formed XHTML with all tags
	 *        properly closed. Type: String, HTMLFragment, <code>StructuredText</code> or binary data.
	 * @param name
	 *        The file name for the generated PDF. The extension .pdf is automatically added if not present.
	 *        Type: Character string.
	 * @param pageSize
	 *        Default paper size. Supported values: <code>A0</code>, <code>A1</code>, <code>A2</code>,
	 *        <code>A3</code>, <code>A4</code>, <code>A5</code>, <code>A6</code>, <code>LETTER</code>,
	 *        <code>LEGAL</code>, <code>TABLOID</code>. If specified, <code>pageWidth</code> and
	 *        <code>pageHeight</code> are automatically calculated based on the resolution. Values are not
	 *        case sensitive. Type: Character string. Default: A4 (if neither <code>pageSize</code> nor
	 *        <code>pageWidth</code>/<code>pageHeight</code> is specified).
	 * @param landscape
	 *        If <code>true</code>, page width and height are swapped for landscape format. Works with both
	 *        <code>pageSize</code> and user-defined <code>pageWidth</code>/<code>pageHeight</code> values.
	 * @param pageWidth
	 *        Override of the page width in pixels or size specification such as "15cm", "150mm", "7.5in".
	 *        If specified, this takes precedence over the <code>pageSize</code> width. Type: Number/string.
	 * @param pageHeight
	 *        Override of the page height in pixels or size specification such as "15cm", "150mm", "7.5in".
	 *        If specified, this takes precedence over the <code>pageHeight</code> height. Type:
	 *        Number/string.
	 * @param margin
	 *        The left margin in pixels or size specification such as "1cm", "15mm", ".5in". Type:
	 *        Number/string.
	 * @param marginLeft
	 *        The left margin in pixels or size specification such as "1cm", "15mm", ".5in". Type:
	 *        Number/string.
	 * @param marginRight
	 *        The right margin in pixels or size specification such as "1cm", "15mm", ".5in". Type:
	 *        Number/string.
	 * @param marginTop
	 *        The top margin in pixels or size specification such as "1cm", "15mm", ".5in". Type: number.
	 * @param marginBottom
	 *        The bottom margin in pixels or size specification such as "1cm", "15mm", ".5in". Type: Number.
	 * @param resolution
	 *        The rendering resolution in DPI (dots per inch). Higher values produce better quality, but
	 *        larger files. This also influences how <code>pageSize</code> dimensions are calculated (e.g.
	 *        A4 at 150 DPI = 1240x1754 px, A4 at 300 DPI = 2480x3508 px). Type: Number.
	 * @param offline
	 *        If <code>true</code>, the server fetches nothing the HTML refers to by a URL: images,
	 *        stylesheets and fonts of another address (<code>http:</code>, <code>file:</code>, ...) are
	 *        left out, only resources embedded as <code>data:</code> URLs are rendered. Use it for HTML the
	 *        application does not vouch for, e.g. text written by a user or an agent, so that a URL in it
	 *        cannot make the server request an address of its choosing.
	 * @return Returns a binary data object containing the generated PDF with the content type
	 *         <code>application/pdf</code>. Returns <code>null</code> if the HTML input is null or empty.
	 *
	 *         <p>
	 *         If the PDF generation fails, an <code>RuntimeException</code> with details of the error is
	 *         triggered.
	 *         </p>
	 */
	@Label("PDF generation")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static BinaryData pdfFile(@Mandatory Object html, @StringDefault("document.pdf") Object name, Object pageSize,
			boolean landscape, Object pageWidth, Object pageHeight, @StringDefault("15mm") Object margin,
			Object marginLeft, Object marginRight, Object marginTop, Object marginBottom,
			@DoubleDefault(150) Object resolution, boolean offline) {
		return PdfFile.create(html, name, pageSize, landscape, pageWidth, pageHeight, margin, marginLeft, marginRight,
			marginTop, marginBottom, resolution, offline);
	}

	/**
	 * Extracts the text from a given PDF document. In the case of a scanned PDF, text is extracted
	 * using OCR software. The result may then be inaccurate or incorrect.
	 *
	 * <p>
	 * The function uses external tools that may need to be installed on the application server:
	 * <code>pdf2txt</code> for simple text extraction, <code>pdftoppm</code> for image generation in
	 * preparation for OCR, and <code>tesseract</code> for the OCR process of scanned documents.
	 * </p>
	 *
	 * @param input
	 *        The document to be converted. Type: Binary data in PDF format.
	 * @return The text extracted from the PDF.
	 */
	@Label("PDF text extraction")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String pdf2txt(@Mandatory Object input) {
		return Pdf2Txt.convert(input);
	}

	/**
	 * Interprets the input as CSV formatted text.
	 *
	 * <p>
	 * <b>Example 1:</b>
	 * </p>
	 *
	 * <pre>{
	 *     toParse = binary(
	 *         name: "test.csv",
	 *         data: "date; name; number
	 *         15.07.2024; test; 5
	 *         16.07.2024; test2; 2; etc.
	 *         17.07.2024",
	 *         contentType: "text/csv",
	 *         encoding: "utf-8"
	 *     );
	 *     result = $toParse.parseCSV();
	 *     $result
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> [{date=" 15.07.2024", number=" 5", name=" test"}, {date=" 16.07.2024", number="
	 * 2", name=" test2"}, {date=" 17.07.2024", number=, name=}]
	 * </p>
	 *
	 * <p>
	 * Calling <code>parseCSV()</code> returns a list of maps. The first line is selected as the
	 * header and its entries are used as the key for the maps. Subsequently, for each additional
	 * line, the map is generated from its entries according to the keys of the header of the
	 * corresponding map, whereby excess entries of the line are ignored and missing entries of the
	 * line are filled with empty strings.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2:</b>
	 * </p>
	 *
	 * <pre>{
	 *     toParse = binary(
	 *         name: "test.csv",
	 *         data: "date; name; number
	 *         15.07.2024; test; 5
	 *         16.07.2024; test2; 2; etc.
	 *         17.07.2024",
	 *         contentType: "text/csv",
	 *         encoding: "utf-8"
	 *     );
	 *     result = $toParse.parseCSV(trimSpaces:true,
	 *       parsers: {
	 *         "date": x-&gt; dateFormat("dd.MM.yy").format(dateFormat("dd.MM.yyy").parse($x)),
	 *         "number": y -&gt; numberFormat("#").parse($y)+1
	 *       });
	 *     $result
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> [{date=15.07.24, number=6.0, name="test"}, {date=16.07.24, number=3.0,
	 * name="test2"}, {date=17.07.24, number=, name=}]
	 * </p>
	 *
	 * <p>
	 * When calling <code>parseCSV</code>, a parser for the column with the name "date" and a parser
	 * for the column with the name "number" is specified here, which prepares the entries from the
	 * corresponding cells.
	 * </p>
	 *
	 * <p>
	 * <b>Example 3:</b>
	 * </p>
	 *
	 * <pre>{
	 *     toParse = binary(
	 *         name: "test.csv",
	 *         data: "date; name; number
	 *         15.07.2024; test; 5
	 *         16.07.2024; test2; 2; etc.
	 *         17.07.2024",
	 *         contentType: "text/csv",
	 *         encoding: "utf-8"
	 *     );
	 *     result = $toParse.parseCSV(raw:true);
	 *     $result[0]
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> ["date", "name", "number"]
	 * </p>
	 *
	 * <p>
	 * Calling <code>parseCSV(raw:true)</code> returns the list <code>[["date", " name", " number"],
	 * [" 15.07.2024", " test", " 5"], [" 16.07.2024", " test2", " 2", " etc."],["
	 * 17.07.2024"]].</code> So with spaces before every value except the first ("date"). If these
	 * spaces are not required, you must call <code>parseCSV(raw:true, trimSpaces:true)</code>.
	 * </p>
	 *
	 * @param input
	 *        Text in CSV format. Type: Binary value.
	 * @param parsers
	 *        Map with column name as key and (TL-Script) function as value. The values in the respective
	 *        cells are formatted according to the specified function. Type: map.
	 * @param columnSeparator
	 *        Separator for column values. Type: Char.
	 * @param lineSeparator
	 *        Separator for the individual lines. Type: String.
	 * @param quoteChar
	 *        Character used to quote values that contain separators or line breaks. With \ (e.g. \") the
	 *        quoting character becomes a normal character. Type: Char.
	 * @param trimSpaces
	 *        Whether spaces at the beginning or end of values should be ignored.
	 * @param raw
	 *        Whether the function should return the raw data as a list of lists. Otherwise, the function
	 *        returns a list of maps, using the column names (from the header) as keys.
	 * @return Creates a list/map for each line in the input and then combines these lists into one list.
	 */
	@Label("CSV Parser")
	@SideEffectFree
	@Unfiltered
	@CallDependent(ParseCSVProperties.class)
	public static List<?> parseCSV(@Mandatory Object input, Object parsers, @StringDefault(ParseCSV.DEFAULT_COLUMN_SEPARATOR) Object columnSeparator,
			@StringDefault(ParseCSV.DEFAULT_LINE_SEPARATOR) Object lineSeparator, @StringDefault(ParseCSV.DEFAULT_QUOTE_CHAR) Object quoteChar, boolean trimSpaces,
			boolean raw, EvalContext definitions) {
		return ParseCSV.parse(input, parsers, columnSeparator, lineSeparator, quoteChar, trimSpaces, raw, definitions);
	}

	/**
	 * {@link CallProperties} of {@link DataFormatFunctions#parseCSV}: The functions converting the values
	 * can only be called in an evaluation.
	 */
	public static class ParseCSVProperties implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return arguments[1] == null;
		}
	}

	/**
	 * Interprets the input as JSON formatted text and decodes a dictionary from it.
	 *
	 * <p>
	 * <b>Example 1: Output</b>
	 * </p>
	 *
	 * <pre>"{foo: 3, bar: true}".parseJson()["foo"]</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * Calling <code>parseJson()</code> returns the dictionary with the entries <code>"foo"</code>
	 * and <code>"bar"</code>. From this dictionary, the value of the entry with the key
	 * <code>"foo"</code> is returned, i.e. the value <code>3</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>"47".parseJson() + 2</pre>
	 *
	 * <p>
	 * <b>Output:</b> 49
	 * </p>
	 *
	 * <p>
	 * Interprets the character string <code>"47"</code> as the number <code>47</code> and adds
	 * <code>2</code>. Note: The expression <code>"47" + 2</code> would return the character string
	 * <code>"472"</code>!
	 * </p>
	 *
	 * @param input
	 *        Text in JSON format. Type: Character string/binary value.
	 * @return The structured object reconstructed from the JSON input. Type: Dictionary, list, string,
	 *         number, truth value.
	 */
	@Label("JSON Parser")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Object parseJson(@Mandatory Object input) {
		if (input == null) {
			return null;
		}
		Object result = parse(input);
		return result instanceof Number number ? toNumber(number.doubleValue()) : result;
	}

	private static Object parse(Object input) {
		try {
			if (input instanceof BinaryDataSource) {
				BinaryDataSource data = (BinaryDataSource) input;

				MimeType mimeType = new MimeType(data.getContentType());
				String charset = mimeType.getParameter("charset");
				if (charset == null) {
					charset = StringServices.UTF8;
				}
				try (InputStream in = data.toData().getStream()) {
					return JSON.read(new InputStreamReader(in, charset));
				}
			} else {
				String json = input.toString();
				return JSON.fromString(json);
			}
		} catch (ParseException | IOException | MimeTypeParseException ex) {
			throw new TopLogicException(I18NConstants.ERROR_CONVERSION_FAILED__MSG_EXPR
				.fill(ExceptionUtil.reasonKey(ex), CALL),
				ex);
		}
	}

	/**
	 * Converts a map or another supported data structure into a JSON-formatted text. The generated
	 * JSON string can be converted back into the original data structure using the
	 * <code>parseJson()</code> function.
	 *
	 * <p>
	 * <b>Example 1: Output</b>
	 * </p>
	 *
	 * <pre>person = {"name": "Anna", "alter": 42, "aktiv": true};
	 * $person.toJson()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>{"name":"Anna","alter":42,"aktiv":true}</code>
	 * </p>
	 *
	 * <p>
	 * The map <code><code>$person</code></code> is converted into a JSON string. Keys and string
	 * values are enclosed in double quotation marks, while numbers and truth values are displayed
	 * without quotation marks.
	 * </p>
	 *
	 * @param input
	 *        The data structure to be converted into a JSON string. Type: Map/list/string/number/truth
	 *        value.
	 * @return A character string that represents the input data structure in JSON format.
	 */
	@Label("Convert to JSON string")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String toJson(@Mandatory Object input) {
		if (input == null) {
			return null;
		}
		try {
			return JSON.toString(input);
		} catch (Exception ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_CONVERSION_FAILED__MSG_EXPR.fill(ExceptionUtil.reasonKey(ex), CALL));
		}
	}

	/**
	 * Creates a typed configuration from a JSON object.
	 *
	 * <p>
	 * Each entry of the JSON object sets the configuration property of the same name. For a property
	 * holding a configuration, the value is a JSON object that can select its type with the entry
	 * <code>$tag</code> (the tag name used in XML), <code>$intf</code> (the name of the
	 * configuration interface) or <code>class</code> (the name of the implementation class). Entries
	 * without a corresponding property are ignored.
	 * </p>
	 *
	 * @param json
	 *        The JSON object with the values of the configuration, or a list of such objects.
	 * @param className
	 *        The name of the implementation class whose configuration is created. Only used without
	 *        <code>intf</code>.
	 * @param interfaceName
	 *        The name of the configuration interface to create. Either this argument or <code>class</code>
	 *        is required.
	 * @return The configuration, or a list of configurations for a list of JSON objects.
	 */
	@Label("Configuration from JSON")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Object toConfig(@Mandatory Object json, @Name("class") String className,
			@Name("intf") String interfaceName) {
		return ToConfig.toConfig(json, className, interfaceName);
	}

	/**
	 * Exports a set of object instances to XML. The generated format can be read in again later
	 * using the <code>instanceImport()</code> function and instantiated into objects. By default,
	 * all objects referenced from the input objects via composition references are also exported. If
	 * an object from the object graph exported in this way is referenced via a regular reference,
	 * then this object must either also be included in the export via a composition reference, its
	 * type must have the annotation <code>instance-resolver</code>, or the regular reference must be
	 * treated as a composition reference via the <code>includes</code> parameter, or excluded from
	 * the export via the <code>excludes</code> parameter.
	 *
	 * <p>
	 * An object that is included in the export is written once with all its values, at the place of
	 * its composition reference. All other references to it, also preceding ones, are written as
	 * <code>ref</code>. An object that is only referenced and whose type has the annotation
	 * <code>instance-resolver</code> is written as <code>global-ref</code> with its key, without its
	 * values. It must exist when the file is imported.
	 * </p>
	 *
	 * <p>
	 * <b>Rights of the user</b>
	 * </p>
	 *
	 * <p>
	 * In a script evaluated with the rights of the current user, the export contains only what the
	 * user may read:
	 * </p>
	 *
	 * <ul>
	 * <li>An attribute that the user may not read is missing in the file. It is not written as
	 * empty.</li>
	 * <li>An object that the user may not discover is missing in the exported objects and in each
	 * reference. A reference to a single such object is missing as a whole.</li>
	 * <li>If the key of an object is the value of an attribute that the user may not read, the
	 * object is written without key. A reference to such an object is missing, unless the object is
	 * exported itself.</li>
	 * </ul>
	 *
	 * <p>
	 * If the same user imports the file with <code>instanceImport()</code> and <code>update:
	 * true</code>, the missing values and objects are kept. The file is no complete backup, however:
	 * A new object created from it does not have the missing values. If an administrator imports it
	 * with <code>update: true</code>, objects missing in a reference of the file are removed.
	 * </p>
	 *
	 * <p>
	 * <b>All accounts as XML export</b>
	 * </p>
	 *
	 * <pre>all(`tl.accounts:Person`)
	 *     .instanceExport(
	 *         name: "all-accounts.xml",
	 *         includes: [
	 *             `tl.accounts:Person#representativeGroup`,
	 *             `tl.accounts:Person#contact`])</pre>
	 *
	 * <p>
	 * <b>Output:</b> XML file with all accounts in the system including their contacts and deputy
	 * groups.
	 * </p>
	 *
	 * @param objects
	 *        The set of objects to be exported. Based on these objects, all objects that can be accessed
	 *        via composition references are also exported. Type: Set of objects.
	 * @param name
	 *        The file name of the export file. Default:
	 *        <code>"&lt;date&gt;_&lt;type&gt;.objects.xml"</code>.
	 * @param excludes
	 *        All attributes specified in this set are excluded from the export. If a type is specified, all
	 *        attributes of this type are excluded. Type: Set of attributes and/or types. Default:
	 *        <code>[]</code>.
	 * @param includes
	 *        All references specified in this set are treated as compositions and the objects referenced by
	 *        them are included in the export. If a class is specified, then all references that have this
	 *        class as a type are included in the export. Type: Set of attributes and/or types. Default:
	 *        <code>[]</code>.
	 * @return The XML file generated from the object graph.
	 */
	@Label("Instance export")
	@SideEffectFree
	@Unfiltered
	public static BinaryDataSource instanceExport(@Mandatory Object objects, String name, Object excludes,
			Object includes, @UsesSecurity boolean withSecurity) {
		XMLInstanceExporter exporter = withSecurity ? new SecuredInstanceExporter() : new XMLInstanceExporter();
		for (Object modelPart : asCollection(excludes)) {
			exporter.addExclude((TLModelPart) modelPart);
		}
		for (Object modelPart : asCollection(includes)) {
			exporter.addInclude((TLModelPart) modelPart);
		}
		return exporter.exportInstances(name,
			CollectionUtil.dynamicCastView(TLObject.class, asCollection(discoverable(objects, withSecurity))));
	}

	/**
	 * Rereads an XML file that was created with the <code>instanceExport()</code> function and
	 * creates the objects contained in it and returns the root objects as the result.
	 *
	 * <p>
	 * If the import reports an error, the function fails. The surrounding transaction is rolled
	 * back, so that nothing is changed. Warnings are written to the application log and do not abort
	 * the import.
	 * </p>
	 *
	 * <p>
	 * <b>Rights of the user</b>
	 * </p>
	 *
	 * <p>
	 * In a script evaluated with the rights of the current user, the import may do no more than the
	 * user:
	 * </p>
	 *
	 * <ul>
	 * <li>A new object needs the right to create it, as with <code>new()</code>.</li>
	 * <li>A stored value needs the right to write the attribute, as with <code>set()</code>. For a
	 * new object in a composition reference, the rights in its container decide.</li>
	 * <li>An object that <code>update: true</code> deletes from a composition reference needs the
	 * right to delete it, as with <code>delete()</code>.</li>
	 * <li>A reference can only receive objects that the user may discover. Existing objects that the
	 * user may not discover are missing in the result.</li>
	 * <li>Scripts of the resolvers in the file (element <code>resolvers</code>) are evaluated with
	 * the rights of the user, also with <code>without-security</code>.</li>
	 * <li><code>update: true</code> keeps what the user cannot see: An attribute missing in the file
	 * keeps its value, and an object that the user may not discover stays in its reference.</li>
	 * <li>An object of a composition reference that the file does not identify would be replaced by
	 * a new one. The import is refused, if the user may not read all values of that object.</li>
	 * </ul>
	 *
	 * <p>
	 * If a right is missing, the import reports an error and nothing is changed. A transient import
	 * needs no right to create or write.
	 * </p>
	 *
	 * <p>
	 * <b>Updating existing objects</b>
	 * </p>
	 *
	 * <p>
	 * An object in the file carries a <code>global-id</code> if its type has the annotation
	 * <code>instance-resolver</code>. The annotation defines the key of an object, for example its
	 * name, and finds an existing object by this key. Without <code>update: true</code>, an existing
	 * object is used as it is and the values in the file are not stored, see <em>References to
	 * existing objects</em>. With <code>update: true</code>, the function changes the existing
	 * objects:
	 * </p>
	 *
	 * <ul>
	 * <li><b>Updated:</b> All attributes of an existing object that occur in the file are set to the
	 * value from the file.</li>
	 * <li><b>Cleared:</b> An attribute that occurs in the file without a value is cleared.</li>
	 * <li><b>Kept:</b> An attribute that does not occur in the file keeps its value. Objects that
	 * are only referenced with <code>global-ref</code>, for example accounts, are not changed.</li>
	 * <li><b>Created:</b> An object of the file that does not exist yet is created.</li>
	 * <li><b>Deleted:</b> If a composition reference occurs in the file, its objects that are
	 * missing there are deleted, unless the import moves them to another composition reference.
	 * Top-level objects that are missing in the file are never deleted.</li>
	 * </ul>
	 *
	 * <p>
	 * The objects of a composition reference are searched only among the current objects of their
	 * container. Their key must therefore only be unique within the container, for example the name
	 * of a milestone within its project. If the type of these objects has no annotation
	 * <code>instance-resolver</code>, all objects of the composition reference are replaced: new
	 * ones are created and the previous ones are deleted. An object whose type differs from the one
	 * in the file is replaced, too.
	 * </p>
	 *
	 * <p>
	 * If a key occurs more than once in a composition reference of a container, in the file or among
	 * the existing objects, it is ambiguous. The import then writes a warning to the log, creates
	 * all objects of the file with this key and deletes the existing ones with this key. Objects
	 * with a unique key are updated as usual.
	 * </p>
	 *
	 * <p>
	 * <b>Parts of new objects</b>
	 * </p>
	 *
	 * <p>
	 * Without <code>update: true</code>, a new object never takes a part away from another object.
	 * If the file describes a new project with a milestone <em>Design</em> and another project
	 * already has a milestone with this key, the existing milestone stays in its project and the new
	 * project receives a milestone of its own. An existing object that is not part of any other
	 * object is used as it is. If the database allows the key only once, the import reports an
	 * error.
	 * </p>
	 *
	 * <p>
	 * With and without <code>update: true</code>, a <code>ref</code> or <code>global-ref</code> in a
	 * composition reference adds exactly the referenced object. The import reports an error if this
	 * object would then be part of two objects. With <code>update: true</code>, an object is moved
	 * if the file also describes the composition reference of its previous container without it.
	 * </p>
	 *
	 * <p>
	 * <b>References to existing objects</b>
	 * </p>
	 *
	 * <p>
	 * Without <code>update: true</code>, the file can describe further objects within an object that
	 * already exists, for example the milestones of an existing project. If another object of the
	 * file refers to such a milestone with <code>ref</code>, it receives the corresponding existing
	 * milestone. The milestone is searched by its key among the current milestones of the existing
	 * project. The existing project and its milestones are not changed.
	 * </p>
	 *
	 * <p>
	 * The import reports an error if the existing project has no such milestone, if the key is
	 * ambiguous, or if the type has no annotation <code>instance-resolver</code>. Objects within an
	 * existing object that nothing refers to are not searched.
	 * </p>
	 *
	 * <p>
	 * <b>Exporting, editing and importing objects again</b>
	 * </p>
	 *
	 * <p>
	 * The types <code>my.module:Project</code> and <code>my.module:Milestone</code> have an
	 * annotation <code>instance-resolver</code> that identifies their objects by name:
	 * </p>
	 *
	 * <pre>&lt;instance-resolver&gt;
	 *     &lt;resolver-by-attribute attribute="my.module:Project#name"/&gt;
	 * &lt;/instance-resolver&gt;</pre>
	 *
	 * <p>
	 * All projects are exported with their milestones:
	 * </p>
	 *
	 * <pre>all(`my.module:Project`).instanceExport(name: "projects.objects.xml")</pre>
	 *
	 * <p>
	 * The file contains a project with the milestones <em>Design</em> and <em>Test</em>:
	 * </p>
	 *
	 * <pre>&lt;object id="1" type="my.module:Project" global-id="Apollo"&gt;
	 *     &lt;attribute name="name" value="Apollo"/&gt;
	 *     &lt;attribute name="note" value="Draft"/&gt;
	 *     &lt;attribute name="milestones"&gt;
	 *         &lt;object id="2" type="my.module:Milestone" global-id="Design"&gt;
	 *             &lt;attribute name="name" value="Design"/&gt;
	 *         &lt;/object&gt;
	 *         &lt;object id="3" type="my.module:Milestone" global-id="Test"&gt;
	 *             &lt;attribute name="name" value="Test"/&gt;
	 *         &lt;/object&gt;
	 *     &lt;/attribute&gt;
	 * &lt;/object&gt;</pre>
	 *
	 * <p>
	 * In the file, the note is changed, the milestone <em>Design</em> is renamed, <em>Test</em> is
	 * removed and <em>Release</em> is added. The <code>global-id</code> of the renamed milestone
	 * stays unchanged, because it identifies the existing object:
	 * </p>
	 *
	 * <pre>&lt;object id="1" type="my.module:Project" global-id="Apollo"&gt;
	 *     &lt;attribute name="name" value="Apollo"/&gt;
	 *     &lt;attribute name="note" value="Approved"/&gt;
	 *     &lt;attribute name="milestones"&gt;
	 *         &lt;object id="2" type="my.module:Milestone" global-id="Design"&gt;
	 *             &lt;attribute name="name" value="Concept"/&gt;
	 *         &lt;/object&gt;
	 *         &lt;object id="4" type="my.module:Milestone" global-id="Release"&gt;
	 *             &lt;attribute name="name" value="Release"/&gt;
	 *         &lt;/object&gt;
	 *     &lt;/attribute&gt;
	 * &lt;/object&gt;</pre>
	 *
	 * <p>
	 * The edited file is imported within a transaction:
	 * </p>
	 *
	 * <pre>$xml.instanceImport(update: true)</pre>
	 *
	 * <p>
	 * <b>Output:</b> The existing project with the new note. Its milestone <em>Design</em> is now
	 * called <em>Concept</em> and is still the same object, <em>Test</em> is deleted, and
	 * <em>Release</em> is created.
	 * </p>
	 *
	 * @param xml
	 *        The XML file from which objects are to be read in
	 * @param allocateTransient
	 *        Whether the object creation should be transient. If the persistent objects are created, the
	 *        function must be called from a transaction context.
	 * @param context
	 *        The context object in which this import is carried out. The context can be used by instance
	 *        resolvers, for example, to resolve local identifiers in their context. Typically, the context
	 *        for an import is the container of the composition in which the exported object was located
	 *        when the export was created.
	 * @param update
	 *        Whether existing objects are updated with the values from the file, see <em>Updating existing
	 *        objects</em>. The function must then be called from a transaction context. <code>update:
	 *        true</code> cannot be combined with <code>transient: true</code>, the call fails with an
	 *        error.
	 * @return The set of exported objects. Objects that were also exported because they were contained in
	 *         composition references are not explicitly returned. Type: Set of objects.
	 */
	@Label("Instance import")
	@Effect(SideEffect.DATABASE)
	@Unfiltered
	public static Object instanceImport(@Mandatory BinaryContent xml,
			@Name("transient") boolean allocateTransient, Object context, boolean update,
			@UsesSecurity boolean withSecurity) {
		if (allocateTransient && update) {
			throw new TopLogicException(I18NConstants.ERROR_INSTANCE_IMPORT_TRANSIENT_UPDATE);
		}
		try {
			ObjectsConf objects = XMLInstanceImporter.loadConfig(xml);
			TLModel model = ModelService.getInstance().getModel();
			TLFactory factory =
				allocateTransient ? TransientObjectFactory.INSTANCE : ModelService.getInstance().getFactory();
			XMLInstanceImporter importer = withSecurity
				? new SecuredInstanceImporter(model, factory)
				: new XMLInstanceImporter(model, factory);
			importer.setContext(context);
			importer.setUpdateExisting(update);

			BufferingI18NLog log = new BufferingI18NLog();
			importer.setLog(log);
			List<TLObject> result = importer.importInstances(objects);
			if (log.hasErrors()) {
				throw log.asException(I18NConstants.INSTANCE_IMPORT_FAILED__FILE.fill(xml.getName()));
			}
			log.forwardToApplicationLog(DataFormatFunctions.class);
			return discoverable(result, withSecurity);
		} catch (ConfigurationException ex) {
			throw new TopLogicException(
				I18NConstants.INSTANCE_IMPORT_FAILED__FILE_MSG.fill(xml.getName(), ex.getErrorKey()), ex);
		}
	}

}
