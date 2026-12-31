/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;


import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.model.search.expr.config.operations.TLScriptMethod;

/**
 * Test for binding a TL-Script function to a Java method that shares its name with other methods.
 *
 * @see OverloadFunctions
 */
@SuppressWarnings("javadoc")
public class TestScriptFunctionOverloads extends AbstractSearchExpressionTest {

	public void testPrivateHelperIgnored() throws Exception {
		assertEquals("public:3", eval(OverloadFunctions.PREFIX + "Value('abc')"));
	}

	public void testPublicOverloadsWithDistinctNames() throws Exception {
		assertEquals("text:abc", eval(OverloadFunctions.PREFIX + "Text('abc')"));
		assertEquals("number:42", eval(OverloadFunctions.PREFIX + "Number(42)"));
	}

	public void testScriptFunctions() throws Exception {
		assertTrue(TLScriptMethod.isScriptFunction(OverloadFunctions.class.getMethod("value", String.class)));
		assertFalse("Private.",
			TLScriptMethod.isScriptFunction(OverloadFunctions.class.getDeclaredMethod("value", int.class)));
		assertFalse("Not static.",
			TLScriptMethod.isScriptFunction(OverloadFunctions.class.getMethod("value")));
	}

	public void testSignatureFormat() throws Exception {
		assertEquals(OverloadFunctions.class.getName() + "#format(java.lang.String)",
			TLScriptMethod.signature(OverloadFunctions.class.getMethod("format", String.class)));
		assertEquals(OverloadFunctions.class.getName() + "#format(int)",
			TLScriptMethod.signature(OverloadFunctions.class.getMethod("format", int.class)));
	}

	public static Test suite() {
		return suite(TestScriptFunctionOverloads.class);
	}

}
