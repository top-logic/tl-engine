/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import java.util.Collection;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

/**
 * Test of the type {@link TypeResolver} derives for a {@code tuple(...)} expression.
 */
@SuppressWarnings("javadoc")
public class TestTupleType extends AbstractSearchExpressionTest {

	/**
	 * A coordinate whose type cannot be derived, here the type of {@code list(1, 2, 3)}, has the
	 * type "any" in the type of the tuple instead of failing the compilation.
	 */
	public void testCoordinateWithoutDerivableType() throws Exception {
		Object result = execute(search("tuple(a -> list(1, 2, 3), b -> $a * 2).map(t -> $t['b'])"));

		assertEquals(List.of(2L, 4L, 6L), List.copyOf((Collection<?>) result).stream()
			.map(n -> Long.valueOf(((Number) n).longValue())).toList());
	}

	public static Test suite() {
		return suite(TestTupleType.class);
	}

}
