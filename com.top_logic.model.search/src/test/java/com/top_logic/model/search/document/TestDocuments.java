/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKeyTemplate;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of {@link DocumentType}, the built-in {@link DocumentKind}s and {@link DocumentFunctions}:
 * how an annotated object is read, shown and exported.
 */
public class TestDocuments extends AbstractSearchExpressionTest {

	private static final String NOTE = "TestDocument:Note";

	private static final String SPECIAL_NOTE = "TestDocument:SpecialNote";

	private static final String PAGE = "TestDocument:Page";

	private static final String PLAIN = "TestDocument:Plain";

	private static final String REPORT = "TestDocument:Report";

	/** A script making a small text file. */
	private static final String TEXT_FILE_SCRIPT = "binary(name: \"notes.txt\", data: \"Hello\")";

	public void testSpecializationInheritsTheAnnotation() {
		TLObject note = newObject(SPECIAL_NOTE, "n1");
		set(note, "title", "Agenda");
		set(note, "text", "# Agenda\n\n- [ ] Rooms");

		DocumentType type = DocumentType.of(note);
		assertNotNull(type);
		assertEquals("text", type.getSourceAttribute().getName());
		assertNull(type.getKindAttribute());
		assertEquals("markdown", type.kindName(note));
		assertEquals("Agenda", type.name(note));
		assertEquals("# Agenda\n\n- [ ] Rooms", type.source(note));
	}

	public void testKindAttribute() {
		TLObject page = newObject(PAGE, "Welcome");
		set(page, "body", "<p>Hello</p>");
		DocumentType type = DocumentType.of(page);

		assertNull("No kind yet.", type.kindName(page));
		set(page, "format", "html");
		assertEquals("html", type.kindName(page));
		assertEquals("Without a name attribute, the label names the document.", "Welcome", type.name(page));
		assertEquals("Formats of the kind the object holds.", List.of("html", "pdf"), formats(page));

		set(page, "format", "markdown");
		assertEquals(List.of("md", "html", "pdf"), formats(page));
	}

	public void testNoDocument() {
		TLObject plain = newObject(PLAIN, "p");
		assertNull(DocumentType.of(plain));
		assertNull(DocumentType.of("text"));
		try {
			DocumentType.ofOrFail(plain);
			fail("A plain object is no document.");
		} catch (TopLogicException expected) {
			// Expected.
		}
	}

	public void testUnknownKindAndFormat() {
		TLObject page = newObject(PAGE, "Welcome");
		set(page, "format", "video");
		DocumentType type = DocumentType.of(page);
		assertRefused(() -> type.kind(page));

		set(page, "format", "html");
		assertRefused(() -> type.format(page, "pptx"));
		assertEquals("The first format is the default.", DocumentFormat.HTML, type.format(page, null));
	}

	public void testMarkdownExports() throws Exception {
		TLObject note = newObject(NOTE, "n2");
		set(note, "title", "Plan/Q1");
		set(note, "text", "# Plan\n\n<script>alert(1)</script>\n\n- [x] done");

		BinaryData md = (BinaryData) eval("d -> documentExport($d, 'md')", note);
		assertEquals("Plan Q1.md", md.getName());
		assertEquals("# Plan\n\n<script>alert(1)</script>\n\n- [x] done", text(md));

		BinaryData html = (BinaryData) eval("d -> documentExport($d, 'html')", note);
		String page = text(html);
		assertTrue(page, page.contains("<h1>Plan</h1>"));
		assertTrue(page, page.contains("type=\"checkbox\""));
		assertFalse("Markdown brings no markup of its own.", page.contains("<script>"));

		BinaryData pdf = pdf(note);
		assertEquals("Plan Q1.pdf", pdf.getName());
		assertTrue(new String(bytes(pdf), 0, 5, StandardCharsets.ISO_8859_1).startsWith("%PDF"));
		assertFalse("A text without a wide table is printed on portrait pages.", landscape(bytes(pdf)));

		BinaryData byDefault = (BinaryData) eval("d -> documentExport($d)", note);
		assertEquals("text/markdown", byDefault.getContentType().split(";")[0]);
	}

	public void testHtmlFragmentBecomesPage() throws Exception {
		TLObject page = newObject(PAGE, "Fragment");
		set(page, "format", "html");
		set(page, "body", "<p>Hello</p>");

		String html = text((BinaryData) eval("d -> documentExport($d, 'html')", page));
		assertTrue(html, html.contains("<html"));
		assertTrue(html, html.contains("<p>Hello</p>"));

		BinaryData pdf = pdf(page);
		assertTrue(new String(bytes(pdf), 0, 5, StandardCharsets.ISO_8859_1).startsWith("%PDF"));
	}

	public void testWideTableFitsThePdfPage() throws Exception {
		StringBuilder table = new StringBuilder();
		for (int column = 1; column <= 9; column++) {
			table.append("| Heading of column ").append(column).append(' ');
		}
		table.append("|\n").append("|---".repeat(9)).append("|\n");
		// Values without a space to break at make the table wider than the paper, unless a value
		// may break within its word.
		for (int column = 1; column <= 8; column++) {
			table.append("| 1.234.567,8").append(column).append("\u00a0€ ");
		}
		table.append("| Last |\n");
		TLObject note = newObject(NOTE, "wide");
		set(note, "title", "Wide table");
		set(note, "text", table.toString());

		byte[] pdf = bytes(pdf(note));
		String text = pdfText(pdf);
		assertTrue("The last column is printed: " + text, text.contains("Last"));
		assertTrue("A table of more than six columns is printed on landscape pages.", landscape(pdf));
	}

	public void testPdfKeepsCharactersBeyondTheBuiltInFonts() throws Exception {
		TLObject note = newObject(NOTE, "unicode");
		set(note, "title", "Balance");
		set(note, "text", "Balance **−120 €** → open");

		String text = pdfText(bytes(pdf(note)));
		assertTrue(text, text.contains("−120 €"));
		assertTrue(text, text.contains("→ open"));
	}

	public void testPdfPrintsNoSoftHyphen() throws Exception {
		TLObject page = newObject(PAGE, "Hyphens");
		set(page, "format", "html");
		set(page, "body", "<p>Veran&shy;stal\u00adtungen</p>");

		String text = pdfText(bytes(pdf(page)));
		assertTrue(text, text.contains("Veranstaltungen"));
	}

	public void testPdfDrawsSvgImageWithPercentAndPlusInItsText() throws Exception {
		String chart = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 300 40'>"
			+ "<rect width='120' height='40' fill='%23c0392b'/><text x='130' y='25'>Share 50 % +3</text></svg>";
		TLObject page = newObject(PAGE, "Chart");
		set(page, "format", "html");
		set(page, "body", "<p>Chart</p><img alt=\"Chart\" src=\"data:image/svg+xml;utf8," + chart + "\">");

		String text = pdfText(bytes(pdf(page)));
		assertTrue("The text of the drawn chart is in the PDF: " + text, text.contains("Share 50 % +3"));
	}

	public void testPdfLaysOutSectionsAsBlocks() throws Exception {
		TLObject page = newObject(PAGE, "Sections");
		set(page, "format", "html");
		set(page, "body", "<section>One</section><section style=\"page-break-before:always\">Two</section>");

		assertEquals("A section starts a new page only as a block.", 2, pages(bytes(pdf(page))));
	}

	public void testPdfGivesSvgImageOfFullWidthTheHeightOfItsAspectRatio() throws Exception {
		String square = "<img style=\"width:100%\" alt=\"Square\" src=\"data:image/svg+xml;utf8,"
			+ "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 10 10'><rect width='10' height='10'/></svg>\">";
		TLObject page = newObject(PAGE, "Squares");
		set(page, "format", "html");
		set(page, "body", square + square);

		assertEquals("Two squares of the width of the page need two pages.", 2, pages(bytes(pdf(page))));
	}

	public void testPdfPrintsTheNumberOfAListItemOnce() throws Exception {
		String words = " Lorem ipsum dolor sit amet consectetur adipiscing elit sed do eiusmod tempor".repeat(6);
		StringBuilder list = new StringBuilder("<ol>");
		for (int item = 1; item <= 40; item++) {
			list.append("<li>Item").append(words).append("</li>");
		}
		list.append("</ol>");
		TLObject page = newObject(PAGE, "List");
		set(page, "format", "html");
		set(page, "body", list.toString());

		byte[] pdf = bytes(pdf(page));
		assertTrue("The list continues on further pages.", pages(pdf) > 1);
		String text = pdfText(pdf);
		for (int item = 1; item <= 40; item++) {
			Matcher number = Pattern.compile("(?<!\\d)" + item + "\\.").matcher(text);
			int count = 0;
			while (number.find()) {
				count++;
			}
			assertEquals("Number of item " + item + " in: " + text, 1, count);
		}
	}

	private static int pages(byte[] pdf) throws IOException {
		PdfReader reader = new PdfReader(pdf);
		try {
			return reader.getNumberOfPages();
		} finally {
			reader.close();
		}
	}

	private static boolean landscape(byte[] pdf) throws IOException {
		PdfReader reader = new PdfReader(pdf);
		try {
			return reader.getPageSizeWithRotation(1).getWidth() > reader.getPageSizeWithRotation(1).getHeight();
		} finally {
			reader.close();
		}
	}

	private static String pdfText(byte[] pdf) throws IOException {
		PdfReader reader = new PdfReader(pdf);
		try {
			PdfTextExtractor extractor = new PdfTextExtractor(reader);
			StringBuilder text = new StringBuilder();
			for (int page = 1; page <= reader.getNumberOfPages(); page++) {
				text.append(extractor.getTextFromPage(page)).append('\n');
			}
			return text.toString();
		} finally {
			reader.close();
		}
	}

	/**
	 * The PDF export, evaluated once: two renderings differ in their creation time, so the
	 * comparison of direct and compiled evaluation in {@link #eval(String, Object...)} does not
	 * apply.
	 */
	private static BinaryData pdf(TLObject document) throws Exception {
		return (BinaryData) executeCompiled(search("d -> documentExport($d, 'pdf')"), document);
	}

	public void testScriptStoresFileWithItsSource() throws Exception {
		TLObject report = newObject(REPORT, "Report");
		DocumentType type = DocumentType.of(report);
		assertTrue(type.storesFile(report));

		write(report, TEXT_FILE_SCRIPT);

		assertEquals(TEXT_FILE_SCRIPT, type.source(report));
		BinaryData file = type.file(report);
		assertNotNull("The file is stored with the source.", file);
		assertEquals("notes.txt", file.getName());
		assertEquals("Hello", text(file));
	}

	public void testFailingScriptStoresNothing() throws Exception {
		TLObject report = newObject(REPORT, "Report");
		write(report, TEXT_FILE_SCRIPT);

		assertWriteRefused(report, "throw(\"broken\")", I18NConstants.ERROR_SCRIPT_FAILED__REASON);
		assertWriteRefused(report, "noSuchFunction(1)", I18NConstants.ERROR_SCRIPT_FAILED__REASON);

		DocumentType type = DocumentType.of(report);
		assertEquals("The former source is kept.", TEXT_FILE_SCRIPT, type.source(report));
		assertEquals("The former file is kept.", "Hello", text(type.file(report)));
	}

	public void testResultMustBeFile() {
		TLObject report = newObject(REPORT, "Report");
		assertWriteRefused(report, "1 + 1", I18NConstants.ERROR_SCRIPT_NO_FILE__RESULT);
		assertNull(DocumentType.of(report).file(report));
	}

	public void testScriptOnlyReads() {
		TLObject report = newObject(REPORT, "Report");
		int plainObjects = all(PLAIN).size();

		assertWriteRefused(report,
			"{ new(`" + PLAIN + "`); binary(name: \"notes.txt\", data: \"Hello\"); }",
			I18NConstants.ERROR_SCRIPT_CHANGES_DATA__FUNCTION);

		assertEquals("The script ran not at all.", plainObjects, all(PLAIN).size());
	}

	public void testExportAndViewReadTheStoredFile() throws Exception {
		TLObject report = newObject(REPORT, "Report");
		write(report, TEXT_FILE_SCRIPT);
		// Bypasses the write rule: a script that would fail if it ran.
		set(report, "recipe", "throw(\"must not run\")");

		assertEquals(List.of("txt"), formats(report));
		BinaryData export = (BinaryData) eval("d -> documentExport($d)", report);
		assertEquals("notes.txt", export.getName());
		assertEquals("Hello", text(export));
		String view = DocumentType.of(report).view(report);
		assertTrue("A file without a view is a card naming it: " + view, view.contains("notes.txt"));
	}

	public void testFormatLabelNamesTheFileOrTheText() throws Exception {
		TLObject report = newObject(REPORT, "Report");
		assertNull("A script document without its file has no format.", eval("d -> documentFormatLabel($d)", report));
		write(report, TEXT_FILE_SCRIPT);
		assertEquals("TXT", eval("d -> documentFormatLabel($d)", report));

		TLObject note = newObject(NOTE, "n3");
		set(note, "text", "# Plan");
		assertEquals("Markdown", eval("d -> documentFormatLabel($d)", note));
		assertEquals("PDF", eval("d -> documentFormatLabel($d, 'pdf')", note));
	}

	public void testFileSizeInTheLanguageOfTheUser() {
		assertEquals("3,8 KB", ScriptKind.size(3891, Locale.GERMAN));
		assertEquals("3.8 KB", ScriptKind.size(3891, Locale.ENGLISH));
	}

	public void testScriptNeedsFileAttribute() {
		TLObject page = newObject(PAGE, "Script page");
		set(page, "format", "script");
		assertWriteRefused(page, TEXT_FILE_SCRIPT, I18NConstants.ERROR_NO_FILE_ATTRIBUTE__TYPE_KIND);
	}

	private static void write(TLObject document, String source) {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			DocumentType.ofOrFail(document).writeSource(document, source);
			tx.commit();
		}
	}

	private static void assertWriteRefused(TLObject document, String source, ResKeyTemplate expected) {
		try {
			write(document, source);
			fail("Expected a refusal of: " + source);
		} catch (TopLogicException ex) {
			assertEquals(ex.getMessage(), expected.getKey(), ex.getErrorKey().plain().getKey());
		}
	}

	private Collection<?> all(String type) {
		try {
			return (Collection<?>) eval("all(`" + type + "`)");
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

	@SuppressWarnings("unchecked")
	private List<String> formats(TLObject document) {
		try {
			return (List<String>) eval("d -> documentFormats($d)", document);
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

	private static void set(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdate(object.tType().getPartOrFail(attribute), value);
			tx.commit();
		}
	}

	private static void assertRefused(Runnable action) {
		try {
			action.run();
			fail("Expected a refusal.");
		} catch (TopLogicException expected) {
			// Expected.
		}
	}

	private static String text(BinaryData data) throws IOException {
		return new String(bytes(data), StandardCharsets.UTF_8);
	}

	private static byte[] bytes(BinaryData data) throws IOException {
		try (InputStream in = data.getStream()) {
			return in.readAllBytes();
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suite(TestDocuments.class, DocumentKinds.Module.INSTANCE);
	}

}
