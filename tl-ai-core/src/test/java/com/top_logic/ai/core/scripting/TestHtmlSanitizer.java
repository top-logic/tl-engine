/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import junit.framework.TestCase;

/**
 * Tests for {@link HtmlSanitizer}, from the HTML side.
 *
 * <p>
 * {@link TestConverters} pins what a Markdown answer ends up as. These tests pin the filter itself,
 * so that a caller which hands it HTML from anywhere else gets the same guarantees.
 * </p>
 */
public class TestHtmlSanitizer extends TestCase {

	public void testScriptElementIsDropped() {
		String html = HtmlSanitizer.sanitize("<p>before</p><script>alert(1)</script><p>after</p>");

		assertFalse("A script element must not survive: " + html, html.contains("script"));
		assertTrue("The surrounding text must survive: " + html, html.contains("before"));
		assertTrue("The surrounding text must survive: " + html, html.contains("after"));
	}

	public void testEventHandlerIsDropped() {
		String html = HtmlSanitizer.sanitize("<img src=\"/app/a.png\" onerror=\"alert(1)\" alt=\"a\">");

		assertFalse("An event handler must not survive: " + html, html.contains("onerror"));
		assertTrue("The image itself must survive: " + html, html.contains("src=\"/app/a.png\""));
	}

	/** Whatever a browser reads as the address of another server is not loaded with the text. */
	public void testNothingOfAnotherServerIsLoaded() {
		for (String html : new String[] {
			"<img src=\"https://evil.example/p.png\">",
			"<img src=\"HtTpS://EVIL.example/p.png\">",
			"<img src=\"//evil.example/p.png\">",
			"<img src=\"\\\\evil.example\\p.png\">",
			"<img src=\"/\\evil.example/p.png\">",
			"<img src=\"/\t/evil.example/p.png\">",
			"<img src=\" //evil.example/p.png\">",
			"<img src=\"ht\ntps://evil.example/p.png\">",
			"<img src=\"https://localhost@evil.example/p.png\">",
			"<img src=\"/app/go?to=https://evil.example/p.png\">",
			"<img src=\"/app/go/evil\">",
			"<img src=\"/x.png\" srcset=\"https://evil.example/p.png 2x\">",
			"<picture><source srcset=\"https://evil.example/p.png\"><img src=\"/x.png\"></picture>",
			"<video src=\"https://evil.example/v\" poster=\"https://evil.example/p.png\"></video>",
			"<audio src=\"https://evil.example/a\"></audio>",
			"<p style=\"background:url(https://evil.example/p.png)\">x</p>",
			"<style>p{background:url(https://evil.example/p.png)}</style>",
			"<table background=\"https://evil.example/p.png\"><tr><td>x</td></tr></table>",
			"<svg><image href=\"https://evil.example/p.png\"/></svg>",
			"<link rel=\"icon\" href=\"https://evil.example/p.png\">",
			"<input type=\"image\" src=\"https://evil.example/p.png\">",
		}) {
			String clean = HtmlSanitizer.sanitize(html);
			String withoutLinks = clean.replaceAll("<a [^>]*>.*?</a>", "").toLowerCase();
			assertFalse(html + " -> " + clean, withoutLinks.contains("evil"));
		}
	}

	/** A picture inside a link leaves its text, the link decides what a click opens. */
	public void testPictureInALink() {
		assertEquals("<a href=\"https://example.com/\">logo</a>", HtmlSanitizer
			.sanitize("<a href=\"https://example.com/\"><img src=\"https://evil.example/p.png\" alt=\"logo\"></a>"));
	}

	public void testFrameIsDropped() {
		String html = HtmlSanitizer.sanitize("<iframe src=\"https://evil.example\"></iframe>");

		assertFalse("A frame must not survive: " + html, html.contains("iframe"));
	}

	public void testFormIsDropped() {
		String html = HtmlSanitizer.sanitize(
			"<form action=\"https://evil.example\"><input name=\"p\" type=\"password\"></form>");

		assertFalse("A form must not survive: " + html, html.contains("<form"));
		assertFalse("An input must not keep its kind: " + html, html.contains("password"));
		assertFalse("An input must not keep its name: " + html, html.contains("name="));
		assertTrue("An input is only ever a read-only checkbox: " + html,
			html.contains("type=\"checkbox\"") && html.contains("disabled"));
	}

	/**
	 * The box of a task list item keeps its state: without it, the reader could not tell an open
	 * item from a done one.
	 */
	public void testTaskListCheckboxSurvives() {
		String html = HtmlSanitizer.sanitize("<ul><li><input type=\"checkbox\" disabled=\"\" checked=\"\"> done</li>"
			+ "<li><input type=\"checkbox\" disabled=\"\" onclick=\"alert(1)\"> open</li></ul>");

		assertEquals(html, 2, html.split("<input", -1).length - 1);
		assertEquals("Only the done item is checked: " + html, 1, html.split("checked", -1).length - 1);
		assertFalse("An event handler must not survive: " + html, html.contains("onclick"));
	}

	public void testStyleIsDropped() {
		String html = HtmlSanitizer.sanitize(
			"<style>body{display:none}</style><p style=\"position:fixed;top:0\">x</p>");

		assertFalse("A style element must not survive: " + html, html.contains("<style"));
		assertFalse("A style attribute must not survive: " + html, html.contains("style="));
		assertTrue("The paragraph must survive: " + html, html.contains("x"));
	}

	public void testScriptUrlLosesItsAttribute() {
		for (String url : new String[] {
			"javascript:alert(1)", "JaVaScRiPt:alert(1)", "vbscript:msgbox(1)",
			"data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==", "file:///etc/passwd"
		}) {
			String html = HtmlSanitizer.sanitize("<a href=\"" + url + "\">x</a>");

			assertFalse("A " + url + " target must not survive: " + html, html.contains("href"));
			assertTrue("The link text must survive: " + html, html.contains("x"));
		}
	}

	public void testMarkdownMarkupSurvives() {
		String source = "<h1>T</h1><h2>t</h2><p><strong>b</strong> <em>i</em> <code>c</code></p>"
			+ "<ul><li>a</li></ul><ol><li>b</li></ol><blockquote><p>q</p></blockquote>"
			+ "<del>d</del><ins>n</ins><sup>s</sup><sub>u</sub><hr>"
			+ "<table><thead><tr><th align=\"left\">h</th></tr></thead>"
			+ "<tbody><tr><td align=\"right\">c</td></tr></tbody></table>"
			+ "<pre><code class=\"language-java\">int x;</code></pre>";
		String html = HtmlSanitizer.sanitize(source);

		for (String kept : new String[] {
			"<h1>", "<h2>", "<strong>", "<em>", "<code", "<ul>", "<ol>", "<li>", "<blockquote>",
			"<del>", "<ins>", "<sup>", "<sub>", "<hr>", "<table>", "<thead>", "<tbody>",
			"align=\"left\"", "align=\"right\"", "<pre>", "language-java"
		}) {
			assertTrue("Markdown markup must survive: " + kept + " missing from " + html, html.contains(kept));
		}
	}

	public void testLinkAttributesSurvive() {
		String html = HtmlSanitizer
			.sanitize("<a href=\"https://example.com\" target=\"_blank\" rel=\"noopener noreferrer\">x</a>");

		assertTrue("Target must survive: " + html, html.contains("target=\"_blank\""));
		assertTrue("Rel must survive: " + html, html.contains("rel=\"noopener noreferrer\""));
	}

	/**
	 * A link into this application stays relative. An answer carries root-relative references (e.g.
	 * to an archived page), so rewriting one to an absolute address against the filter's own
	 * resolution base would point the reader at the wrong host.
	 */
	public void testRelativeLinkIsNeitherDroppedNorRewritten() {
		String html = HtmlSanitizer.sanitize("<a href=\"/my-app/archived-page/a7f3b2\">page</a>");

		assertTrue("A relative link must stay as written: " + html,
			html.contains("href=\"/my-app/archived-page/a7f3b2\""));
		assertFalse("The resolution base must not leak into the output: " + html, html.contains("localhost"));
	}

	/**
	 * A captured screenshot reaches the reader as an image whose {@code src} is the screenshot's
	 * root-relative reference (issue #216), so the filter has to keep a root-relative image the same
	 * way it keeps a root-relative link.
	 */
	public void testRelativeImageSurvives() {
		String html = HtmlSanitizer.sanitize("<img src=\"/screenshot/a7f3b2\" alt=\"page.png\">");

		assertTrue("The image must stay as written: " + html, html.contains("src=\"/screenshot/a7f3b2\""));
		assertTrue("Its alt text says what it was when it fails to load: " + html, html.contains("alt="));
		assertFalse("The resolution base must not leak into the output: " + html, html.contains("localhost"));
	}

	/** The server does not know under which hosts a browser reaches it, so an absolute address is a link. */
	public void testAbsoluteImageIsALink() {
		String html = HtmlSanitizer.sanitize("<img src=\"https://apps.example.com/my-app/screenshot/a7f3b2\">");

		assertEquals("<a href=\"https://apps.example.com/my-app/screenshot/a7f3b2\" target=\"_blank\""
			+ " rel=\"noopener noreferrer\">(apps.example.com)</a>", html);
	}

	/** An image whose source is a script or inline payload is not one. */
	public void testImageWithAScriptOrDataUrlLosesItsSource() {
		for (String url : new String[] { "javascript:alert(1)", "data:text/html;base64,PHNjcmlwdD4=" }) {
			String html = HtmlSanitizer.sanitize("<img src=\"" + url + "\">");

			assertFalse("A " + url + " image source must not survive: " + html, html.contains(url));
		}
	}

	public void testWhitespaceIsNotReflowed() {
		String html = HtmlSanitizer.sanitize("<p>a<br>b</p>");

		assertEquals("Pretty-printing would change the spacing the reader sees.", "<p>a<br>b</p>", html);
	}

	public void testNullAndEmptyInput() {
		assertNull(HtmlSanitizer.sanitize(null));
		assertEquals("", HtmlSanitizer.sanitize(""));
	}

}
