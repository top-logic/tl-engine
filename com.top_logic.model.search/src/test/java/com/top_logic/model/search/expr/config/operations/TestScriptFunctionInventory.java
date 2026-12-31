/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

/**
 * Compares the TL-Script functions of this module with their recorded properties, see
 * {@link ScriptFunctionInventory}.
 *
 * <p>
 * A difference changes the behavior of existing scripts, or what a script may do without an access
 * check.
 * </p>
 *
 * <p>
 * A test of an application extends this class. The resource with the name of the subclass records
 * the functions the application adds and those it overrides.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestScriptFunctionInventory extends AbstractSearchExpressionTest {

	public void testFunctions() throws Exception {
		SortedMap<String, String> recorded = new TreeMap<>();
		if (getClass() != TestScriptFunctionInventory.class) {
			recorded.putAll(ScriptFunctionInventory.read(TestScriptFunctionInventory.class));
		}
		ScriptFunctionInventory inventory = new ScriptFunctionInventory();
		inventory.record(recorded);

		recorded.putAll(ScriptFunctionInventory.read(getClass()));
		List<String> problems = inventory.compare(recorded);
		assertTrue(String.join("\n", problems), problems.isEmpty());
	}

	public static Test suite() {
		return suite(TestScriptFunctionInventory.class);
	}

}
