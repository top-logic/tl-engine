/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.script;

import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;

/**
 * Script functions with documentation.
 */
public class ExampleFunctions extends TLScriptFunctions {

	/**
	 * Selects the elements
	 * of a list.
	 *
	 * <pre>
	 * list(1, 2, 3)
	 *   .filter(x -&gt;
	 *     $x &lt; 3)
	 *
	 * // Delivers:   [1, 2]
	 * </pre>
	 *
	 * <p>
	 * The order is
	 * kept.
	 * </p>
	 *
	 * @param list
	 *        The elements, e.g.
	 *        <pre class="code">{
	 *        1:  "a"
	 *        }</pre>
	 * @return The <pre>single line</pre> result.
	 */
	public static Object select(Object list, EvalContext context, @UsesSecurity boolean security) {
		return list;
	}

	/**
	 * Builds an expression.
	 *
	 * @param arg
	 *        The argument.
	 * @return The expression.
	 */
	public static Object build(Expr source, Object arg) {
		return arg;
	}

	/**
	 * Renders the element {@code <drag>}, if {@code a < b && $x -> true}, but {@literal <b>} is text.
	 *
	 * <pre>
	 * {@code
	 * <drag>
	 *   <drop/>
	 * </drag>
	 * }
	 * </pre>
	 *
	 * @param tag
	 *        The {@code <tag>}.
	 * @return The {@literal &lt;} entity.
	 */
	public static Object markup(Object tag) {
		return tag;
	}

}
