/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.gui;

import java.lang.reflect.Proxy;

import junit.framework.TestCase;

import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.LayoutContext;

/**
 * Test of the links created by {@link AbstractTLItemResourceProvider}.
 */
public class TestAbstractTLItemResourceProvider extends TestCase {

	private static final String LINK_PREFIX = "show:";

	/**
	 * The window decides about the link to an object.
	 */
	public void testLinkOfWindow() {
		LayoutContext window = (LayoutContext) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { LayoutContext.class }, (proxy, method, args) -> {
				assertEquals("getObjectLink", method.getName());
				return LINK_PREFIX + args[1];
			});

		assertEquals(LINK_PREFIX + "obj", link(window));
	}

	/**
	 * There is no link outside of a window.
	 */
	public void testNoWindow() {
		assertNull(link(null));
	}

	private static String link(LayoutContext window) {
		DisplayContext context = (DisplayContext) Proxy.newProxyInstance(
			TestAbstractTLItemResourceProvider.class.getClassLoader(), new Class<?>[] { DisplayContext.class },
			(proxy, method, args) -> {
				assertEquals("getLayoutContext", method.getName());
				return window;
			});
		return new WrapperResourceProvider() {
			// Only the link is used.
		}.getLink(context, "obj");
	}

}
