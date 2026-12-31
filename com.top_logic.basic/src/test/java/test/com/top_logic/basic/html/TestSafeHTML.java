/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.html;

import java.io.IOException;

import junit.framework.Test;
import junit.textui.TestRunner;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.html.HTMLChecker;
import com.top_logic.basic.html.I18NConstants;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;

/**
 * Test case for {@link SafeHTML}.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TestSafeHTML extends BasicTestCase {

	private static final String HREF_ATTRIBUTE = "href";

	private static final String JAVASCRIPT_ALERT_VALUE = "javascript:alert()";

	private static final String ANCHOR_TAG = "a";

	private static final String LOCALHOST_ATTRIBUTE_VALUE = "localhost:8080";

	private static final String ONCLICK_ATTRIBUTE = "onclick";

	private static final String ID_ATTRIBUTE = "id";

	private static final String IMG_TAG = "img";

	private static final String DIV_TAG = "div";

	private static final String BOLD_TAG = "b";

	private static final String VIDEO_TAG = "abc";

	private static final String HELLO_WORLD_TEXT = "Hello World";

	private HTMLChecker _safeHTML;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_safeHTML = SafeHTML.getInstance();
	}

	/**
	 * Creates a {@link TestSafeHTML} instance.
	 * 
	 * @param name
	 *        Name of test to execute.
	 */
	public TestSafeHTML(String name) {
		super(name);
	}

	/**
	 * Test an invalid tag name, for instance <video></video>.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testInvalidTagName() throws IOException {
		try (TagWriter tagWriter = new TagWriter()) {
			tagWriter.beginTag(VIDEO_TAG);
			tagWriter.endTag(VIDEO_TAG);

			_safeHTML.check(tagWriter.toString());
			
			fail();
		} catch (I18NException exception) {
			assertTrue(I18NConstants.INVALID_TAG_NAME.fill(VIDEO_TAG).equals(getErrorKey(exception)));
		}
	}

	/**
	 * Test a valid tag name, for instance <b></b>.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testValidTagName() throws IOException, I18NException {
		try (TagWriter tagWriter = new TagWriter()) {

			tagWriter.beginTag(BOLD_TAG);
			tagWriter.endTag(BOLD_TAG);

			_safeHTML.check(tagWriter.toString());
		}
	}

	/**
	 * Test that keyboard input, sample output, and teletype text are allowed like code, for instance
	 * <code>&lt;tt&gt;getValue()&lt;/tt&gt;</code>, but no event handler on them.
	 */
	public void testCodeLikeTags() throws I18NException {
		for (String tag : new String[] { "code", "kbd", "samp", "tt" }) {
			_safeHTML.check("<p>The method <" + tag + " class=\"x\">getValue()</" + tag + "> returns <b>null</b>.</p>");
			assertInvalidAttribute("<" + tag + " onclick=\"alert(1)\">x</" + tag + ">", ONCLICK_ATTRIBUTE, tag);
		}
	}

	/**
	 * A section the user unfolds is displayed, but no script reacts to its unfolding.
	 */
	public void testDisclosure() throws I18NException {
		_safeHTML.check("<details open=\"open\"><summary>Summary</summary>Content</details>");

		try {
			_safeHTML.check("<details ontoggle=\"alert(1)\"><summary>Summary</summary>Content</details>");
			fail("An event handler must be rejected.");
		} catch (I18NException exception) {
			// Expected.
		}
	}

	/**
	 * Test nested valid tag names, for instance <b><div>Hello World</div></b>.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testNestedValidTagName() throws IOException, I18NException {
		try (TagWriter tagWriter = new TagWriter()) {
			tagWriter.beginTag(BOLD_TAG);
			tagWriter.beginTag(DIV_TAG);
			tagWriter.writeText(HELLO_WORLD_TEXT);
			tagWriter.endTag(DIV_TAG);
			tagWriter.endTag(BOLD_TAG);

			_safeHTML.check(tagWriter.toString());
		}
	}

	/**
	 * Test nested tag names where the inner tag is invalid, for instance <b><video></video></b>.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testNestedInvalidTagName() throws IOException {
		try (TagWriter tagWriter = new TagWriter()) {

			tagWriter.beginTag(BOLD_TAG);
			tagWriter.beginTag(VIDEO_TAG);
			tagWriter.endTag(VIDEO_TAG);
			tagWriter.endTag(BOLD_TAG);

			_safeHTML.check(tagWriter.toString());

			fail();
		} catch (I18NException exception) {
			assertTrue(I18NConstants.INVALID_TAG_NAME.fill(VIDEO_TAG).equals(getErrorKey(exception)));
		}
	}

	/**
	 * Test a valid tag with a valid attribute but an invalid attribute value, for instance
	 * <a href="javascript:alert()" />.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testLinkAttributeChecker() throws IOException {
		try (TagWriter tagWriter = new TagWriter()) {
			tagWriter.beginBeginTag(ANCHOR_TAG);
			tagWriter.writeAttribute(HREF_ATTRIBUTE, JAVASCRIPT_ALERT_VALUE);
			tagWriter.endBeginTag();

			tagWriter.endTag(ANCHOR_TAG);

			_safeHTML.check(tagWriter.toString());

			fail();
		} catch (I18NException exception) {
			assertTrue(I18NConstants.NO_JAVASCRIPT_ALLOWED.equals(getErrorKey(exception)));
		}
	}

	/**
	 * Test a valid empty tag, for instance <img />.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testValidEmptyTag() throws IOException, I18NException {
		try (TagWriter tagWriter = new TagWriter()) {
			tagWriter.beginBeginTag(IMG_TAG);
			tagWriter.endEmptyTag();

			_safeHTML.check(tagWriter.toString());
		}
	}

	/**
	 * Test a valid tag with a valid attribute and a valid attribute value, for instance
	 * <img id="1" />.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testValidAttributes() throws IOException, I18NException {
		try (TagWriter tagWriter = new TagWriter()) {
			tagWriter.beginBeginTag(IMG_TAG);
			tagWriter.writeAttribute(ID_ATTRIBUTE, 1);
			tagWriter.endEmptyTag();

			_safeHTML.check(tagWriter.toString());
		}
	}

	/**
	 * Test a valid tag with an invalid attribute, for instance <img onclick="localhost:8080" />.
	 * 
	 * @throws IOException
	 *         Exception while writing the HTML {@link String}.
	 */
	public void testInvalidAttributes() throws IOException {
		try (TagWriter tagWriter = new TagWriter()) {
			tagWriter.beginBeginTag(IMG_TAG);
			tagWriter.writeAttribute(ONCLICK_ATTRIBUTE, LOCALHOST_ATTRIBUTE_VALUE);
			tagWriter.endEmptyTag();

			_safeHTML.check(tagWriter.toString());

			fail();
		} catch (I18NException exception) {
			assertTrue(
				I18NConstants.INVALID_ATTRIBUTE_NAME.fill(ONCLICK_ATTRIBUTE, IMG_TAG).equals(getErrorKey(exception)));
		}
	}

	/**
	 * Test that every attribute with an allowed prefix is allowed, for instance
	 * <code>&lt;div data-foo="1" data-tl-link="x"&gt;</code>.
	 */
	public void testAttributePrefix() throws I18NException {
		_safeHTML.check("<div data-foo=\"1\" data-tl-link=\"x\">Hello <span data-bar-baz=\"2\">World</span></div>");
	}

	/**
	 * Test that an allowed prefix does not allow an attribute that merely contains it, for instance
	 * <code>&lt;div x-data-foo="1"&gt;</code>, and that an event handler is still refused.
	 */
	public void testAttributePrefixOnlyAtStart() {
		assertInvalidAttribute("<div x-data-foo=\"1\"></div>", "x-data-foo", DIV_TAG);
		assertInvalidAttribute("<div data-foo=\"1\" onclick=\"alert(1)\"></div>", ONCLICK_ATTRIBUTE, DIV_TAG);
	}

	/**
	 * Test that the width of a resized table column is allowed, for instance
	 * <code>&lt;td colwidth="120"&gt;</code>.
	 */
	public void testColumnWidth() throws I18NException {
		_safeHTML.check("<table><tbody><tr><td colspan=\"1\" rowspan=\"1\" colwidth=\"120\"><p>x</p></td></tr></tbody></table>");
	}

	/**
	 * Test that the size of a resized image is allowed, for instance
	 * <code>&lt;img width="320" height="180"&gt;</code>.
	 */
	public void testImageSize() throws I18NException {
		_safeHTML.check("<p><img src=\"x.png\" width=\"320\" height=\"180\"></p>");
	}

	/**
	 * Test that HTML void elements need not be closed, for instance <code>&lt;br&gt;</code>, as
	 * written by an HTML serializer.
	 */
	public void testUnclosedVoidElements() throws I18NException {
		_safeHTML.check("<p>a<br>b<br/>c<br />d<img src=\"x.png\" alt=\"a > b\"></p><hr><table><colgroup><col style=\"width: 10px\"></colgroup></table>");
	}

	/** Test that an unclosed void element is still checked, for instance <code>&lt;img onerror&gt;</code>. */
	public void testUnclosedVoidElementIsChecked() {
		assertInvalidAttribute("<p><img src=\"x\" onerror=\"alert(1)\"></p>", "onerror", IMG_TAG);
	}

	/**
	 * Test that the read-only checkbox of a Markdown task list item is allowed, checked or not.
	 */
	public void testReadOnlyCheckbox() throws I18NException {
		_safeHTML.check("<ul><li><input type=\"checkbox\" disabled=\"\"> open</li>"
			+ "<li><input type=\"checkbox\" disabled=\"\" checked=\"\"> done</li></ul>");
		_safeHTML.check("<input type=\"CheckBox\" disabled=\"\">");
	}

	/**
	 * Test that an input other than a read-only checkbox is refused: another type, a checkbox the
	 * user can change, and a checkbox with any further attribute.
	 */
	public void testOtherInputIsRefused() {
		assertInvalidTag("<input type=\"text\" disabled=\"\">", "input");
		assertInvalidTag("<input disabled=\"\">", "input");
		assertInvalidTag("<input type=\"checkbox\">", "input");
		// The Kelvin sign folds to "k" in Java, but a browser reads the type as unknown: a text field.
		assertInvalidTag("<input type=\"chec\u212Abox\" disabled=\"\">", "input");
		assertInvalidTag("<input type=\"checkbox\" disabled=\"\" name=\"x\">", "input");
		assertInvalidTag("<input type=\"checkbox\" disabled=\"\" form=\"f\">", "input");
		assertInvalidTag("<input type=\"checkbox\" disabled=\"\" onclick=\"alert(1)\">", "input");
	}

	private void assertInvalidTag(String html, String tag) {
		try {
			_safeHTML.check(html);
			fail("Not refused: " + html);
		} catch (I18NException exception) {
			assertEquals(I18NConstants.INVALID_TAG_NAME.fill(tag), getErrorKey(exception));
		}
	}

	/** Test that the check of parsed elements accepts allowed elements below the given element. */
	public void testParsedElementsValid() throws I18NException {
		_safeHTML.check(Jsoup.parseBodyFragment("<p>a<b>b</b><img src=\"x.png\" alt=\"x\"></p>").body());
	}

	/** Test that the check of parsed elements refuses an attribute of an element deep below. */
	public void testParsedElementsInvalidAttribute() {
		Element content = Jsoup.parseBodyFragment("<p><b><img src=\"x\" onerror=\"alert(1)\"></b></p>").body();
		try {
			_safeHTML.check(content);
			fail("Not refused: " + content.html());
		} catch (I18NException exception) {
			assertEquals(I18NConstants.INVALID_ATTRIBUTE_NAME.fill("onerror", IMG_TAG), getErrorKey(exception));
		}
	}

	/**
	 * Test that the check of parsed elements allows the read-only checkbox of a Markdown task list,
	 * and refuses a checkbox the user can change.
	 */
	public void testParsedElementsReadOnlyCheckbox() throws I18NException {
		_safeHTML.check(Jsoup.parseBodyFragment("<ul><li><input type=\"checkbox\" disabled=\"\" checked=\"\"> done</li></ul>").body());
		Element editable = Jsoup.parseBodyFragment("<input type=\"checkbox\">").body();
		try {
			_safeHTML.check(editable);
			fail("Not refused: " + editable.html());
		} catch (I18NException exception) {
			assertEquals(I18NConstants.INVALID_TAG_NAME.fill("input"), getErrorKey(exception));
		}
	}

	/** Test that the check of parsed elements refuses an element that is not allowed. */
	public void testParsedElementsInvalidTagName() {
		Element content = Jsoup.parseBodyFragment("<p><" + VIDEO_TAG + "></" + VIDEO_TAG + "></p>").body();
		try {
			_safeHTML.check(content);
			fail("Not refused: " + content.html());
		} catch (I18NException exception) {
			assertEquals(I18NConstants.INVALID_TAG_NAME.fill(VIDEO_TAG), getErrorKey(exception));
		}
	}

	private void assertInvalidAttribute(String html, String attribute, String tag) {
		try {
			_safeHTML.check(html);
			fail("Not refused: " + html);
		} catch (I18NException exception) {
			assertEquals(I18NConstants.INVALID_ATTRIBUTE_NAME.fill(attribute, tag), getErrorKey(exception));
		}
	}

	private ResKey getErrorKey(I18NFailure exception) {
		return exception.getErrorKey();
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestSafeHTML.class,
			SafeHTML.Module.INSTANCE));
	}

	/**
	 * Main function for direct testing.
	 *
	 * @param args
	 *        Will be ignored.
	 */
	public static void main(String[] args) {
		TestRunner.run(suite());
	}
}
