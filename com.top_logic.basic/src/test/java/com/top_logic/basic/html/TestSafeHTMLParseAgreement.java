/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.html;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.exception.I18NException;

/**
 * Tests that {@link SafeHTML} reads a text also as the HTML parser of a browser does.
 *
 * <p>
 * Each refused text of these tests is text without elements for an XML parser. The HTML parser of
 * a browser builds an element with an event attribute from it. The check must refuse such a text.
 * Ordinary texts of the editor pass both readings.
 * </p>
 */
public class TestSafeHTMLParseAgreement extends BasicTestCase {

	private static final String HANDLER = "onerror=\"window.tlProbe=1\"";

	/**
	 * A CDATA section.
	 */
	public void testCdataSection() {
		assertRefused("<p><![CDATA[x><img src=\"x\" " + HANDLER + ">]]></p>");
	}

	/**
	 * A comment in a style element.
	 */
	public void testCommentInStyle() {
		assertRefused("<p><style><!--</style><img src=\"x\" " + HANDLER + ">--></style></p>");
	}

	/**
	 * A comment in a script element of the allowed script type.
	 */
	public void testCommentInScript() {
		assertRefused("<p><script type=\"text/tlscript\"><!--</script><img src=\"x\" " + HANDLER
			+ ">--></script></p>");
	}

	/**
	 * A comment that starts with a closing angle bracket.
	 */
	public void testAbruptComment() {
		assertRefused("<p><!--><img src=\"x\" " + HANDLER + ">--></p>");
	}

	/**
	 * A processing instruction.
	 */
	public void testProcessingInstruction() {
		assertRefused("<p><?x > <img src=\"x\" " + HANDLER + "> ?></p>");
	}

	/**
	 * A comment that starts with a closing angle bracket, followed by a start tag of the body.
	 *
	 * <p>
	 * When the browser loads a page with this text, the start tag gives its attribute to the body
	 * of the page.
	 * </p>
	 */
	public void testBodyStartTagInAbruptComment() {
		assertRefused("<p><!--><body onload=\"window.tlProbe=1\">--></p>");
	}

	/**
	 * Ordinary texts of the editor pass both readings.
	 */
	public void testOrdinaryTexts() throws I18NException {
		HTMLChecker check = SafeHTML.getInstance();
		check.check("<p>a &amp; b&nbsp;c &lt;d&gt; &uuml;<br>e<br/></p><!-- note -->");
		check.check("<table><tr><td colspan=\"2\">cell</td></tr></table><ul><li>one</li></ul><pre>x &lt; y</pre>");
		check.check("<p>x</p><style>p > b { color: red; } <!-- old --></style>");
		check.check("<html><head><style>p { margin: 0; }</style></head><body><p>x</p></body></html>");
		check.check("<p><script type=\"text/tlscript\">$x &lt; 3 <b>bold</b></script></p>");
		check.check("<p><img src=\"ref:image.png\" alt=\"x\" width=\"320\" height=\"180\" /></p>");
		check.check("<p><span class=\"tlObjectWrapper\"><a class=\"tlObject\" data-section=\"s\" "
			+ "href=\"?id=1&amp;type=Topic&amp;section=s\">Topic</a></span></p>");
		check.check("<p><img src=\"data:image/png;base64,iVBORw0KGgo=\" /> <a href=\"mailto:a@example.com\">mail</a>"
			+ " <a href=\"https://www.top-logic.com/a?b=c&amp;d=e\">link</a></p>");
	}

	/**
	 * A script element of the TL-Script type is checked for its attributes as each other element.
	 */
	public void testTLScriptElementWithEventAttribute() {
		assertRefused("<p><script type=\"text/tlscript\" style=\"display:block\" "
			+ "onanimationstart=\"window.tlProbe=1\">x</script></p>");
	}

	/**
	 * An element whose content the browser reads as raw text must be closed by its own end tag, so
	 * that it does not take a following text of the page as its content.
	 */
	public void testUnclosedRawTextElement() {
		assertRefused("<p>a</p><style/>");
		assertRefused("<p>a</p><style>p { color: red; }");
		assertRefused("<p><script type=\"text/tlscript\">$x</p>");
	}

	/**
	 * A text must not end inside a tag, a comment or raw text, so that it does not take a following
	 * text of the page into it.
	 */
	public void testOpenEnd() {
		assertRefused("<p><![CDATA[><!--]]></p>");
		assertRefused("<p>a</p><!-- b");
		assertDisplayRefused("<p>a</p><!-- b");
		assertDisplayRefused("<p>a</p><p title=\"b");
		assertDisplayRefused("<p>a</p><?x a='><!--'?>");
	}

	/**
	 * The check of a displayed text reads element and attribute names without case, as the
	 * browser does.
	 */
	public void testDisplayOfUpperCaseNames() throws I18NException {
		SafeHTML.getInstance().checkDisplay("<P STYLE=\"color: red\">x<BR/></P>");
		assertDisplayRefused("<P ONCLICK=\"window.tlProbe=1\">x</P>");
	}

	/**
	 * A link is checked as the URL parser of the browser reads it: it removes tab and line breaks,
	 * and leading spaces.
	 */
	public void testLinkWithControlCharacters() {
		assertRefused("<p><a href=\"jav&#x09;ascript:window.tlProbe=1\">x</a></p>");
		assertRefused("<p><a href=\"java&#x0A;script:window.tlProbe=1\">x</a></p>");
		assertRefused("<p><a href=\"java&#x0D;script:window.tlProbe=1\">x</a></p>");
		assertRefused("<p><a href=\" &#x09;javascript:window.tlProbe=1\">x</a></p>");
	}

	/**
	 * The source of an element is checked as a link.
	 */
	public void testSourceWithScriptURL() {
		assertRefused("<p><img src=\"javascript:window.tlProbe=1\" /></p>");
	}

	/**
	 * Texts with namespace forms pass both readings: a declaration of a namespace, an attribute and
	 * an element with a declared prefix.
	 */
	public void testNamespaceForms() throws I18NException {
		HTMLChecker check = SafeHTML.getInstance();
		check.check("<p xml:lang=\"de\">Text</p>");
		check.check("<p xmlns:o=\"urn:schemas-microsoft-com:office:office\">Text<o:p></o:p></p>");
		check.check("<div xmlns=\"http://www.w3.org/1999/xhtml\"><p>Text</p></div>");
	}

	/**
	 * An event attribute with a prefix is refused by its local part, also where only the browser
	 * reads it.
	 */
	public void testPrefixedEventAttribute() {
		assertRefused("<p xmlns:x=\"urn:x\" x:onclick=\"window.tlProbe=1\">Text</p>");
		assertRefused("<p><!--><span x:onclick=\"window.tlProbe=1\">Text</span>--></p>");
	}

	/**
	 * An element with a prefix and the local name script is checked for its attributes as each
	 * other element.
	 */
	public void testPrefixedScriptElement() {
		assertRefused("<p xmlns:x=\"urn:x\"><x:script type=\"text/tlscript\" onclick=\"window.tlProbe=1\">"
			+ "Text</x:script></p>");
		assertRefused("<p><!--><x:script type=\"text/tlscript\" onclick=\"window.tlProbe=1\">Text</x:script>--></p>");
	}

	/**
	 * The check of a displayed text does not refuse a text only because it is no well-formed XML.
	 */
	public void testDisplayOfTextThatIsNoXML() throws I18NException {
		String html = "<p>a & b<br>c</p><p>d<o:p></o:p>";
		SafeHTML.getInstance().checkDisplay(html);
		assertRefused(html);
	}

	/**
	 * The check of a displayed text refuses what one of the readings refuses for an element or an
	 * attribute.
	 */
	public void testDisplayRefusesElementsAndAttributes() {
		assertDisplayRefused("<p><!--><img src=\"x\" " + HANDLER + ">--></p>");
		assertDisplayRefused("<p><style><img src=\"x\" " + HANDLER + " /></style></p>");
		assertDisplayRefused("<p>a & b<br><a href=\"&#x01;javascript:window.tlProbe=1\">x</a></p>");
		assertDisplayRefused("<p>a & b</p><style>p { color: red; }");
	}

	private static void assertDisplayRefused(String html) {
		try {
			SafeHTML.getInstance().checkDisplay(html);
		} catch (I18NException ex) {
			return;
		}
		fail("Accepted for display: " + html);
	}

	private static void assertRefused(String html) {
		try {
			SafeHTML.getInstance().check(html);
		} catch (I18NException ex) {
			return;
		}
		fail("Accepted: " + html);
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestSafeHTMLParseAgreement.class,
			SafeHTML.Module.INSTANCE));
	}

}
