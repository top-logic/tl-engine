/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.form.format;

import java.io.IOException;

import junit.framework.TestCase;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.form.format.CommonMark;

/**
 * Test case for {@link CommonMark}.
 */
@SuppressWarnings("javadoc")
public class TestCommonMark extends TestCase {

	public void testMarkup() throws IOException {
		String html = write("A **bold** word.");
		assertTrue(html, html.contains("<strong>bold</strong>"));
	}

	public void testHtmlIsEscaped() throws IOException {
		String html = write("Text <script>alert(1)</script>");
		assertFalse(html, html.contains("<script"));
	}

	public void testScriptLinksAreDropped() throws IOException {
		String html = write("[link](javascript:alert(1)) ![image](javascript:alert(2))");
		assertFalse(html, html.contains("javascript:"));
		assertTrue("The link itself is kept: " + html, html.contains(">link</a>"));
		assertFalse("A dropped target leaves no link to the page itself: " + html, html.contains("href"));
	}

	public void testOrdinaryLinksAreKept() throws IOException {
		String html = write("[link](https://www.top-logic.com/)");
		assertTrue(html, html.contains("href=\"https://www.top-logic.com/\""));
	}

	public void testTable() throws IOException {
		String html = write("| Name | Value |\n| --- | ---: |\n| a | **1** |\n");
		assertTrue(html, html.contains("<table>"));
		assertTrue(html, html.contains("<th>Name</th>"));
		assertTrue(html, html.contains("<td align=\"right\"><strong>1</strong></td>"));
	}

	public void testTableCellsAreSanitized() throws IOException {
		String html = write("| A | B |\n| --- | --- |\n| <script>alert(1)</script> | [link](javascript:alert(2)) |\n");
		assertTrue(html, html.contains("<table>"));
		assertFalse(html, html.contains("<script"));
		assertFalse(html, html.contains("javascript:"));
	}

	public void testTaskListItemsAreReadOnlyCheckboxes() throws IOException {
		String html = write("- [ ] open\n- [x] done\n- plain\n");
		assertEquals(html, 2, html.split("<input type=\"checkbox\" disabled=\"\"", -1).length - 1);
		assertEquals(html, 1, html.split("checked=\"\"", -1).length - 1);
		assertFalse(html, html.contains("[ ]"));
		assertFalse(html, html.contains("[x]"));
		assertTrue(html, html.contains("<li>plain</li>"));
	}

	public void testStrikethroughAndInsert() throws IOException {
		String html = write("~~gone~~ ++new++ about ~5 to ~10");
		assertTrue(html, html.contains("<del>gone</del>"));
		assertTrue(html, html.contains("<ins>new</ins>"));
		assertTrue("A single tilde is text: " + html, html.contains("about ~5 to ~10"));
	}

	public void testLinksInNewTab() {
		String html = CommonMark.toHtml("[a](https://www.top-logic.com/) <https://example.com/>", true);
		assertEquals(html, 2, html.split("target=\"_blank\"", -1).length - 1);
		assertEquals(html, 2, html.split("rel=\"nofollow noopener noreferrer\"", -1).length - 1);

		String inPlace = CommonMark.toHtml("[a](https://www.top-logic.com/)");
		assertFalse(inPlace, inPlace.contains("target="));
	}

	public void testToHtmlIsTheWrittenFragment() throws IOException {
		String text = "# Title\n\nA [link](javascript:alert(1)) and *more* <b>text</b>.";
		assertEquals(write(text), CommonMark.toHtml(text));
	}

	private static String write(String text) throws IOException {
		TagWriter out = new TagWriter();
		CommonMark.writeCommonMark(out, text);
		return out.toString();
	}

}
