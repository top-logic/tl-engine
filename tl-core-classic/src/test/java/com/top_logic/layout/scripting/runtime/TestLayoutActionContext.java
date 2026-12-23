/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.runtime;

import java.lang.reflect.Proxy;

import junit.framework.TestCase;

/**
 * Test for {@link LayoutActionContext}.
 */
public class TestLayoutActionContext extends TestCase {

	/**
	 * An action that needs the layouts of the application is rejected in an application without
	 * layouts.
	 */
	public void testContextWithoutLayouts() {
		try {
			LayoutActionContext.of(context(ActionContext.class));
			fail("No layouts are displayed.");
		} catch (UnsupportedOperationException ex) {
			// Expected.
		}
	}

	/**
	 * A context with layouts is passed through.
	 */
	public void testContextWithLayouts() {
		LayoutActionContext context = context(LayoutActionContext.class);
		assertSame(context, LayoutActionContext.of(context));
	}

	private static <T extends ActionContext> T context(Class<T> type) {
		return type.cast(Proxy.newProxyInstance(TestLayoutActionContext.class.getClassLoader(),
			new Class<?>[] { type }, (proxy, method, args) -> type.getSimpleName()));
	}

}
