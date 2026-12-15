/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import junit.framework.TestCase;

/**
 * Tests that the window name of a request travels in the query parameter
 * {@link ViewServlet#WINDOW_PARAM} and the path is the address of the page alone.
 *
 * @see ViewServlet#windowName(String)
 * @see ViewServlet#pageAddress(String, String)
 */
public class TestWindowParam extends TestCase {

	private static final String WINDOW = "v0123456789abcdef";

	private static final String WINDOW_QUERY = ViewServlet.WINDOW_PARAM + "=" + WINDOW;

	/**
	 * A request without the parameter names no window and is answered with the bootstrap page.
	 */
	public void testNoParameter() {
		assertNull(ViewServlet.windowName(null));
	}

	/**
	 * A name of the form the window names are created in names the window.
	 */
	public void testValidWindowName() {
		assertEquals(WINDOW, ViewServlet.windowName(WINDOW));
	}

	/**
	 * Only a name of exactly the created form is a window name; every other value is answered with
	 * the bootstrap page.
	 */
	public void testInvalidWindowName() {
		assertNull("A word starting with the prefix is no window name.", ViewServlet.windowName("venues"));
		assertNull("Too short.", ViewServlet.windowName("v1"));
		assertNull("Upper-case hex digits are not created.", ViewServlet.windowName("v0123456789ABCDEF"));
		assertNull("15 hex digits.", ViewServlet.windowName("v0123456789abcde"));
		assertNull("17 hex digits.", ViewServlet.windowName("v0123456789abcdef0"));
		assertNull("Another prefix.", ViewServlet.windowName("w0123456789abcdef"));
		assertNull("Empty.", ViewServlet.windowName(""));
	}

	/**
	 * A route whose first segment starts with the prefix of a window name is the address of its
	 * page.
	 */
	public void testRouteStartingWithPrefix() {
		assertEquals("venues", ViewServlet.pageAddress("/venues", WINDOW_QUERY));
		assertEquals("vbeef/42", ViewServlet.pageAddress("/vbeef/42", WINDOW_QUERY));
		assertEquals("A path of the form of a window name is a route as well.", WINDOW,
			ViewServlet.pageAddress("/" + WINDOW, WINDOW_QUERY));
	}

	/**
	 * The window parameter is removed from the query; the other parameters keep their order and raw
	 * form.
	 */
	public void testQueryWithoutWindowParam() {
		assertEquals("venues?x=1&y=a%20b",
			ViewServlet.pageAddress("/venues", "x=1&" + WINDOW_QUERY + "&y=a%20b"));
		assertEquals("demo/x.view.xml/a?q=1", ViewServlet.pageAddress("/demo/x.view.xml/a", "q=1&" + WINDOW_QUERY));
		assertEquals("venues?x=1", ViewServlet.pageAddress("/venues", "x=1"));
		assertEquals("venues", ViewServlet.pageAddress("/venues", null));
	}

	/**
	 * A URL with an empty path names no page.
	 */
	public void testEmptyPath() {
		assertNull(ViewServlet.pageAddress("/", WINDOW_QUERY));
		assertNull(ViewServlet.pageAddress(null, WINDOW_QUERY));
	}

}
