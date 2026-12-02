/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import com.top_logic.base.services.simpleajax.AJAXConstants;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.UpdateWriter;
import com.top_logic.mig.html.layout.LayoutConstants;
import com.top_logic.mig.html.layout.MainLayout;

/**
 * Reads the JavaScript that a response sends to the browser, in the form that the browser executes
 * it.
 *
 * <p>
 * Serves the tests of commands that send a value of a user to the browser of another user as an
 * argument of a JavaScript call: the value must stay a string for the browser.
 * </p>
 */
final class ClientScripts {

	private ClientScripts() {
		// Static utilities only.
	}

	/**
	 * The calls of the given function in the client actions that the given main layout sends with
	 * its next response.
	 */
	static List<String> calls(DisplayContext context, MainLayout mainLayout, String function)
			throws IOException, SAXException {
		TagWriter out = new TagWriter();
		UpdateWriter updates = new UpdateWriter(context, out, LayoutConstants.UTF_8, Integer.valueOf(1));
		mainLayout.revalidate(context, updates);
		updates.endResponse();
		out.flush();

		Document response;
		try {
			response = DOMUtil.newDocumentBuilderNamespaceAware()
				.parse(new InputSource(new StringReader(out.toString())));
		} catch (ParserConfigurationException ex) {
			throw new AssertionError(ex);
		}
		NodeList codeElements = response.getElementsByTagNameNS(AJAXConstants.AJAX_NAMESPACE, "code");
		List<String> result = new ArrayList<>();
		for (int n = 0; n < codeElements.getLength(); n++) {
			String code = codeElements.item(n).getTextContent();
			if (code.startsWith(function + "(")) {
				result.add(code);
			}
		}
		return result;
	}

	/**
	 * The values of the string literals that the given call passes to the given function.
	 *
	 * <p>
	 * Reads the literals as a JavaScript engine does. Fails, if an argument is not a string literal
	 * or if code follows the call.
	 * </p>
	 */
	static List<String> stringArguments(String call, String function) {
		List<String> result = new ArrayList<>();
		int pos = function.length() + 1;
		while (true) {
			pos = skipSpace(call, pos);
			StringBuilder value = new StringBuilder();
			pos = readStringLiteral(call, pos, value);
			result.add(value.toString());

			pos = skipSpace(call, pos);
			assertTrue("Unterminated call: " + call, pos < call.length());
			char separator = call.charAt(pos++);
			if (separator == ')') {
				break;
			}
			assertEquals("Code after a string literal: " + call, ",", String.valueOf(separator));
		}
		assertEquals("Code after the call: " + call, ";", call.substring(pos));
		return result;
	}

	private static int skipSpace(String call, int pos) {
		while (pos < call.length() && call.charAt(pos) == ' ') {
			pos++;
		}
		return pos;
	}

	private static int readStringLiteral(String call, int start, StringBuilder value) {
		int pos = start;
		assertTrue("No string literal: " + call, pos < call.length());
		char quote = call.charAt(pos++);
		assertTrue("No string literal: " + call, quote == '\'' || quote == '"');
		while (true) {
			assertTrue("Unterminated string literal: " + call, pos < call.length());
			char ch = call.charAt(pos++);
			if (ch == quote) {
				return pos;
			}
			// U+2028 and U+2029 are allowed in a string literal since ECMAScript 2019.
			assertFalse("Line break in a string literal: " + call, ch == '\n' || ch == '\r');
			if (ch != '\\') {
				value.append(ch);
				continue;
			}
			assertTrue("Unterminated string literal: " + call, pos < call.length());
			char escape = call.charAt(pos++);
			switch (escape) {
				case 'n':
					value.append('\n');
					break;
				case 'r':
					value.append('\r');
					break;
				case 't':
					value.append('\t');
					break;
				case 'u':
					value.append((char) Integer.parseInt(call.substring(pos, pos + 4), 16));
					pos += 4;
					break;
				case '\'':
				case '"':
				case '\\':
					value.append(escape);
					break;
				default:
					fail("Unexpected escape '\\" + escape + "' in: " + call);
			}
		}
	}

}
