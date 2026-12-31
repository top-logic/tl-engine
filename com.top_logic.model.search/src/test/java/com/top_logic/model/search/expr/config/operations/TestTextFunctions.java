/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

/**
 * Test of the TL-Script functions of {@link TextFunctions}.
 */
public class TestTextFunctions extends AbstractSearchExpressionTest {

	private static final String NAME_INVISIBLE = "text -> textNameInvisibleCharacters($text)";

	/** An invisible character shows as its code, a visible text stays as it is. */
	public void testNameInvisibleCharacters() throws Exception {
		assertEquals("safeU+202Egnp.exe", eval(NAME_INVISIBLE, "safe\u202Egnp.exe"));
		assertEquals("Gr\u00F6\u00DFe\n1", eval(NAME_INVISIBLE, "Gr\u00F6\u00DFe\n1"));
		assertEquals("", eval(NAME_INVISIBLE, ""));
		assertNull(eval(NAME_INVISIBLE, new Object[] { null }));
	}

	/** The suite, with the services an evaluation needs. */
	public static Test suite() {
		return suite(TestTextFunctions.class);
	}

}
