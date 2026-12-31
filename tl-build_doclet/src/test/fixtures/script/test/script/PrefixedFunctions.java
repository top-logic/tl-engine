/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.script;

import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * Script functions with a prefix.
 */
@ScriptPrefix("my")
public class PrefixedFunctions extends TLScriptFunctions {

	/**
	 * Works like {@link ExampleFunctions#select select()}, see also {@link #other} and {@link Object}.
	 *
	 * @param arg
	 *        The value of {@link #other(Object)}.
	 * @return The argument.
	 */
	public static Object first(Object arg) {
		return arg;
	}

	/**
	 * Another function.
	 *
	 * <pre>list(1, 2)
	 *   .map(x -&gt; $x)
	 *   .size()</pre>
	 *
	 * @param arg
	 *        The argument.
	 * @return The argument.
	 */
	public static Object other(Object arg) {
		return arg;
	}

}
