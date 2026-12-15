/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions of which some {@link RequiresOperation require an operation}.
 *
 * @see TestRequiresOperation
 */
@ScriptPrefix(RequiresOperationFunctions.PREFIX)
public class RequiresOperationFunctions extends TLScriptFunctions {

	/**
	 * The {@link ScriptPrefix} of the functions in this class.
	 */
	public static final String PREFIX = "testRequiresOperation";

	/**
	 * Echoes the given text; requires {@link FunctionOperations#ADMINISTRATION}.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String administration(@Mandatory String text) {
		return text;
	}

	/**
	 * Echoes the given text; requires {@link FunctionOperations#EXTERNAL_COMMUNICATION}.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@RequiresOperation(FunctionOperations.EXTERNAL_COMMUNICATION)
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String communication(@Mandatory String text) {
		return text;
	}

	/**
	 * Echoes the given text; declares {@link FunctionOperations#ADMINISTRATION}, the test
	 * configuration assigns an operation that is not implied by it.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String reassigned(@Mandatory String text) {
		return text;
	}

	/**
	 * Echoes the given text; declares {@link FunctionOperations#ADMINISTRATION}, the test
	 * configuration assigns an operation that is implied by it.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String reassignedImplied(@Mandatory String text) {
		return text;
	}

	/**
	 * Echoes the given text; declares no operation, the test configuration assigns one.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String restricted(@Mandatory String text) {
		return text;
	}

	/**
	 * Echoes the given text; every user may call it.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String open(@Mandatory String text) {
		return text;
	}

}
