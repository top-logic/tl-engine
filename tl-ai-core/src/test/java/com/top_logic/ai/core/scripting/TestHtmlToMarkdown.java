/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import junit.framework.TestCase;

/**
 * Tests for {@link HtmlToMarkdown}, one construct at a time.
 */
public class TestHtmlToMarkdown extends TestCase {

	public void testHeadings() {
		assertEquals("# One\n\n## Two\n\n###### Six", convert("<h1>One</h1><h2> Two </h2><h6>Six</h6>"));
	}

	public void testParagraphs() {
		assertEquals("First paragraph.\n\nSecond one.",
			convert("<p>First\n   paragraph.</p>\n<p>Second one.</p>"));
	}

	public void testTextBesideBlocks() {
		assertEquals("Loose text\n\nA paragraph\n\nmore text", convert("<div>Loose text<p>A paragraph</p>more text</div>"));
	}

	public void testLineBreaks() {
		assertEquals("one  \ntwo\n\nthree", convert("<p>one<br>two<br><br>three<br></p>"));
	}

	public void testEmphasis() {
		assertEquals("A **strong** and *weak* word, **bold** *italic*.",
			convert("<p>A <strong>strong </strong>and <em>weak</em> word, <b>bold</b> <i>italic</i>.</p>"));
	}

	public void testEmptyEmphasisIsDropped() {
		assertEquals("a b", convert("<p>a <b> </b>b</p>"));
	}

	public void testInlineCode() {
		assertEquals("Call `run()` or ``a`b``.", convert("<p>Call <code>run()</code> or <code>a`b</code>.</p>"));
	}

	public void testCodeBlock() {
		assertEquals("```java\nint x = 1;\n\nint y = 2;\n```",
			convert("<pre><code class=\"language-java\">int x = 1;\n\nint y = 2;\n</code></pre>"));
	}

	public void testCodeBlockWithFenceInside() {
		assertEquals("````\n```\nquoted\n```\n````", convert("<pre>```\nquoted\n```</pre>"));
	}

	public void testLinks() {
		assertEquals("See [the docs](https://example.com/docs) now.",
			convert("<p>See <a href=\"https://example.com/docs\" title=\"x\"> the docs</a> now.</p>"));
	}

	public void testLinkWhoseTextIsItsAddressIsBare() {
		assertEquals("https://example.com/ and info@example.com",
			convert("<p><a href=\"https://example.com/\">https://example.com/</a> and "
				+ "<a href=\"mailto:info@example.com\">info@example.com</a></p>"));
	}

	public void testLinkAddressIsEncoded() {
		assertEquals("[Page](https://en.example.org/wiki/A_%28b%29%20c)",
			convert("<a href=\"https://en.example.org/wiki/A_(b) c\">Page</a>"));
	}

	public void testLinkWhoseTextIsNoWebAddressIsEscaped() {
		assertEquals("[\\*\\*x\\*\\*](**x**)", convert("<a href=\"**x**\">**x**</a>"));
	}

	public void testLinkAddressCannotEscapeItsEnd() {
		assertEquals("[a](https://example.com/x%5C) b", convert("<a href=\"https://example.com/x\\\">a</a> b"));
		assertEquals("[a](https://example.com/%0a#%20x)", convert("<a href=\"https://example.com/&#10;# x\">a</a>"));
	}

	public void testCodeBlockLanguageIsAName() {
		assertEquals("```java\nx\n```", convert("<pre><code class=\"language-java\">x</code></pre>"));
		assertEquals("```\nx\n```", convert("<pre><code class=\"language-x`y\">x</code></pre>"));
	}

	public void testTildeRunsAreEscaped() {
		assertEquals("\\~\\~\\~ and \\~\\~gone\\~\\~, from ~5 to ~10",
			convert("<p>~~~ and ~~gone~~, from ~5 to ~10</p>"));
	}

	public void testLinkWithoutTargetOrText() {
		assertEquals("plain", convert("<p><a>plain</a><a href=\"https://example.com/\"></a></p>"));
	}

	public void testImages() {
		assertEquals("![A chart](https://example.com/chart.png) and alt only",
			convert("<p><img src=\"https://example.com/chart.png\" alt=\"A chart\"> and <img alt=\"alt only\"></p>"));
	}

	public void testLinkedImage() {
		assertEquals("[![logo](https://example.com/l.png)](https://example.com/)",
			convert("<a href=\"https://example.com/\"><img src=\"https://example.com/l.png\" alt=\"logo\"></a>"));
	}

	public void testUnorderedList() {
		assertEquals("* one\n* two", convert("<ul><li>one</li><li>two</li></ul>"));
	}

	public void testOrderedListWithStart() {
		assertEquals("3. three\n4. four", convert("<ol start=\"3\"><li>three</li><li>four</li></ol>"));
	}

	public void testNestedLists() {
		assertEquals("* one\n  1. first\n  2. second\n* two",
			convert("<ul><li>one<ol><li>first</li><li>second</li></ol></li><li>two</li></ul>"));
	}

	public void testListDirectlyInList() {
		assertEquals("* one\n  * inner\n* two",
			convert("<ul><li>one</li><ul><li>inner</li></ul><li>two</li></ul>"));
	}

	public void testListItemWithParagraphs() {
		assertEquals("1. first\n\n   more\n2. second",
			convert("<ol><li><p>first</p><p>more</p></li><li>second</li></ol>"));
	}

	public void testBlockquote() {
		assertEquals("> quoted\n>\n> * item", convert("<blockquote><p>quoted</p><ul><li>item</li></ul></blockquote>"));
	}

	public void testTable() {
		assertEquals("| Name | Count | Note |\n|:---|---:|:---:|\n| a | 1 |  |\n| b \\| c | 2 | x |",
			convert("<table><thead><tr><th align=\"left\">Name</th><th style=\"text-align: right\">Count</th>"
				+ "<th align=\"center\">Note</th></tr></thead>"
				+ "<tbody><tr><td>a</td><td>1</td></tr><tr><td>b | c</td><td>2</td><td><p>x</p></td></tr></tbody></table>"));
	}

	public void testTableWithoutHeaderAndWithColspan() {
		assertEquals("| a |  |\n|---|---|\n| b | c |",
			convert("<table><tr><td colspan=\"2\">a</td></tr><tr><td>b</td><td>c</td></tr></table>"));
	}

	public void testHorizontalRule() {
		assertEquals("above\n\n---\n\nbelow", convert("<p>above</p><hr><p>below</p>"));
	}

	public void testDroppedElements() {
		assertEquals("Text",
			convert("<html><head><title>T</title><style>.a{}</style></head><body><script>evil()</script>"
				+ "<noscript>enable</noscript><svg><text>drawn</text></svg><p>Text</p></body></html>"));
	}

	public void testOtherElementsBecomeText() {
		assertEquals("Mark and small\n\nTerm\n\nDefinition",
			convert("<p><mark>Mark</mark> and <small>small</small></p><dl><dt>Term</dt><dd>Definition</dd></dl>"));
	}

	public void testSpanAroundBlocks() {
		assertEquals("one\n\ntwo", convert("<span><p>one</p><p>two</p></span>"));
	}

	public void testBlockInLinkStaysInline() {
		assertEquals("[Title Text](https://example.com/)",
			convert("<a href=\"https://example.com/\"><div><h3>Title</h3><p>Text</p></div></a>"));
	}

	public void testMarkupCharactersAreEscaped() {
		assertEquals("2 \\* 3, \\[x\\], \\`a\\`, \\<b>, a\\\\b, snake_case, \\_x\\_",
			convert("<p>2 * 3, [x], `a`, &lt;b&gt;, a\\b, snake_case, _x_</p>"));
	}

	public void testBlockStartsAreEscaped() {
		assertEquals("\\# not a heading  \n\\- not an item  \n1\\. not a number  \n\\> not a quote",
			convert("<p># not a heading<br>- not an item<br>1. not a number<br>&gt; not a quote</p>"));
	}

	private static String convert(String html) {
		return HtmlToMarkdown.convert(html);
	}

}
