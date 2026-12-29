/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.fallback;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

import junit.framework.TestCase;

import com.top_logic.layout.table.TableRenderer.Cell;
import com.top_logic.model.TLObject;

/**
 * Test of {@link FallbackCellClassProvider}: a cell is marked as inherited exactly when the fallback
 * value is the value of its row object, see {@link StorageWithFallback#usesFallback(TLObject, Object)}.
 */
@SuppressWarnings("javadoc")
public class TestFallbackCellClassProvider extends TestCase {

	private static final String CSS_EXPLICIT = "explicit";

	private static final String CSS_FALLBACK = "fallback";

	public void testInherited() {
		assertEquals(CSS_FALLBACK, cellClass(true, null));
	}

	public void testExplicit() {
		assertEquals(CSS_EXPLICIT, cellClass(true, "value"));
		assertEquals(CSS_EXPLICIT, cellClass(false, "value"));
	}

	/**
	 * An attribute that cannot inherit never shows its value as inherited, even if its explicit
	 * value is empty.
	 */
	public void testCannotInherit() {
		assertEquals(CSS_EXPLICIT, cellClass(false, null));
	}

	private static String cellClass(boolean canInherit, Object explicitValue) {
		StorageWithFallback storage = proxy(StorageWithFallback.class, (proxy, method, args) -> {
			switch (method.getName()) {
				case "canInherit":
					assertEquals("The type of the row object decides.", 1, args == null ? 0 : args.length);
					return Boolean.valueOf(canInherit);
				case "getExplicitValue":
					return explicitValue;
				case "getCssExplicit":
					return CSS_EXPLICIT;
				case "getCssFallback":
					return CSS_FALLBACK;
				default:
					if (method.isDefault()) {
						return InvocationHandler.invokeDefault(proxy, method, args);
					}
					throw new UnsupportedOperationException(method.getName());
			}
		});
		TLObject row = proxy(TLObject.class, (proxy, method, args) -> {
			if (method.getName().equals("tType")) {
				return null;
			}
			throw new UnsupportedOperationException(method.getName());
		});
		Cell cell = proxy(Cell.class, (proxy, method, args) -> {
			switch (method.getName()) {
				case "cellExists":
					return Boolean.TRUE;
				case "getValue":
					return explicitValue;
				case "getRowObject":
					return row;
				default:
					throw new UnsupportedOperationException(method.getName());
			}
		});
		return new FallbackCellClassProvider(null, storage).getCellClass(cell);
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
	}

}
