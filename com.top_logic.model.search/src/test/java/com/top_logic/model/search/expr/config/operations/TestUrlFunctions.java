/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.layout.URLPathParser;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the TL-Script functions of {@link UrlFunctions}.
 */
@SuppressWarnings("javadoc")
public class TestUrlFunctions extends AbstractSearchExpressionTest {

	private static final String ENCODE_PATH_SEGMENT = "text -> urlEncodePathSegment($text)";

	private static final String DECODE_PATH_SEGMENT = "text -> urlDecodePathSegment($text)";

	private static final String ENCODE_QUERY_PARAMETER = "text -> urlEncodeQueryParameter($text)";

	private static final String DECODE_QUERY_PARAMETER = "text -> urlDecodeQueryParameter($text)";

	/**
	 * Texts with characters that must be encoded in a path segment or a query parameter.
	 */
	private static final String[] SAMPLES = {
		"Über uns/s t?y.css",
		"a/b;c",
		"1+1=2 & 100%",
		"#?=&;/+% äöüß€",
		"",
	};

	public void testEncodePathSegment() throws Exception {
		assertEquals("%C3%9Cber%20uns%2Fs%20t%3Fy.css", eval(ENCODE_PATH_SEGMENT, "Über uns/s t?y.css"));
		assertEquals("a%20b", eval("urlEncodePathSegment('a b')"));
	}

	public void testEncodePathSegmentSpecialCharacters() throws Exception {
		assertEquals("%3B", eval(ENCODE_PATH_SEGMENT, ";"));
		assertEquals("%23", eval(ENCODE_PATH_SEGMENT, "#"));
		assertEquals("%25", eval(ENCODE_PATH_SEGMENT, "%"));
		assertEquals("%2F", eval(ENCODE_PATH_SEGMENT, "/"));
	}

	public void testEncodePathSegmentUnreservedUnchanged() throws Exception {
		String unreserved = "abcXYZ0189-._~";
		assertEquals(unreserved, eval(ENCODE_PATH_SEGMENT, unreserved));
	}

	public void testDecodePathSegment() throws Exception {
		assertEquals("Über uns/s t?y.css", eval(DECODE_PATH_SEGMENT, "%C3%9Cber%20uns%2Fs%20t%3Fy.css"));
		assertEquals("a b", eval("urlDecodePathSegment('a%20b')"));
	}

	public void testDecodePathSegmentKeepsPlus() throws Exception {
		assertEquals("a+b", eval(DECODE_PATH_SEGMENT, "a+b"));
		assertEquals("a+b", eval("urlDecodePathSegment('a+b')"));
	}

	public void testPathSegmentRoundTrip() throws Exception {
		for (String text : SAMPLES) {
			Object encoded = eval(ENCODE_PATH_SEGMENT, text);
			assertEquals(text, eval(DECODE_PATH_SEGMENT, encoded));
		}
	}

	/**
	 * An encoded segment containing <code>/</code> and <code>;</code> is read by
	 * {@link URLPathParser} as one segment, which decodes to the original text.
	 */
	public void testPathSegmentInUrlPath() throws Exception {
		String text = "a/b;c d";
		String segment = (String) eval(ENCODE_PATH_SEGMENT, text);

		List<String> segments = segments("/first/" + segment + "/last");

		assertEquals(List.of("first", segment, "last"), segments);
		assertEquals(text, eval(DECODE_PATH_SEGMENT, segments.get(1)));
		assertEquals(text, URLPathParser.decodeUrlPathSegment(segments.get(1)));
	}

	public void testDecodePathSegmentInvalid() throws Exception {
		assertInvalidEncoding(DECODE_PATH_SEGMENT, "%G1");
		assertInvalidEncoding(DECODE_PATH_SEGMENT, "abc%");
		assertInvalidEncoding(DECODE_PATH_SEGMENT, "abc%2");
		assertInvalidEncoding(DECODE_PATH_SEGMENT, "%C3");
		assertInvalidEncoding(DECODE_PATH_SEGMENT, "a%FFb");
	}

	public void testEncodeQueryParameter() throws Exception {
		assertEquals("a+b%26c%3Dd", eval(ENCODE_QUERY_PARAMETER, "a b&c=d"));
		assertEquals("a+b%26c%3Dd", eval("urlEncodeQueryParameter('a b&c=d')"));
		assertEquals("%C3%9Cber%2Funs%3F%23%25%2B", eval(ENCODE_QUERY_PARAMETER, "Über/uns?#%+"));
	}

	public void testDecodeQueryParameter() throws Exception {
		assertEquals("a b&c=d", eval(DECODE_QUERY_PARAMETER, "a+b%26c%3Dd"));
		assertEquals("a b", eval(DECODE_QUERY_PARAMETER, "a+b"));
		assertEquals("a b", eval("urlDecodeQueryParameter('a+b')"));
		assertEquals("a+b", eval(DECODE_QUERY_PARAMETER, "a%2Bb"));
		assertEquals("Über uns", eval(DECODE_QUERY_PARAMETER, "Über+uns"));
	}

	public void testQueryParameterRoundTrip() throws Exception {
		for (String text : SAMPLES) {
			Object encoded = eval(ENCODE_QUERY_PARAMETER, text);
			assertEquals(text, eval(DECODE_QUERY_PARAMETER, encoded));
		}
	}

	public void testDecodeQueryParameterInvalid() throws Exception {
		assertInvalidEncoding(DECODE_QUERY_PARAMETER, "abc%");
		assertInvalidEncoding(DECODE_QUERY_PARAMETER, "%G1");
		assertInvalidEncoding(DECODE_QUERY_PARAMETER, "%C3");
		assertInvalidEncoding(DECODE_QUERY_PARAMETER, "a%FFb");
	}

	/**
	 * A malformed literal, also a well-formed escape sequence of invalid UTF-8, is already rejected, when the call is evaluated at compile time.
	 */
	public void testInvalidLiteral() throws Exception {
		assertInvalidEncoding("urlDecodePathSegment('%G1')", "%G1", new Object[0]);
		assertInvalidEncoding("urlDecodeQueryParameter('abc%')", "abc%", new Object[0]);
		assertInvalidEncoding("urlDecodePathSegment('%C3')", "%C3", new Object[0]);
		assertInvalidEncoding("urlDecodeQueryParameter('%FF')", "%FF", new Object[0]);
	}

	public void testNull() throws Exception {
		for (String function : List.of("urlEncodePathSegment", "urlDecodePathSegment", "urlEncodeQueryParameter",
			"urlDecodeQueryParameter")) {
			assertNull(function, eval(function + "(null)"));
			assertNull(function, eval("text -> " + function + "($text)", (Object) null));
		}
	}

	private void assertInvalidEncoding(String script, String text) throws Exception {
		assertInvalidEncoding(script, text, new Object[] { text });
	}

	private void assertInvalidEncoding(String script, String text, Object[] args) throws Exception {
		try {
			Object result = eval(script, args);
			fail("Decoding '" + text + "' must fail, got: " + result);
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_INVALID_URL_ENCODING__TEXT, ex.getErrorKey().plain());
			String message = Resources.getInstance(Locale.ENGLISH).getString(ex.getErrorKey());
			assertTrue("Message does not name the text: " + message, message.contains("\"" + text + "\""));
		}
	}

	private static List<String> segments(String path) {
		URLPathParser parser = URLPathParser.createURLPathParser(path);
		List<String> result = new ArrayList<>();
		while (!parser.isEmpty()) {
			result.add(parser.removeResource());
		}
		return result;
	}

	public static Test suite() {
		return suite(TestUrlFunctions.class);
	}

}
