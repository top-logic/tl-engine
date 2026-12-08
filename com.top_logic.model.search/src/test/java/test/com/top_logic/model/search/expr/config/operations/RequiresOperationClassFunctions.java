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
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions of a class that {@link RequiresOperation requires an operation} as a whole.
 *
 * @see TestRequiresOperation
 */
@ScriptPrefix(RequiresOperationClassFunctions.PREFIX)
@RequiresOperation(FunctionOperations.EXTERNAL_COMMUNICATION)
public class RequiresOperationClassFunctions extends TLScriptFunctions {

	/**
	 * The {@link ScriptPrefix} of the functions in this class.
	 */
	public static final String PREFIX = "testRequiresOperationClass";

	/**
	 * Echoes the given text; requires the operation of the class.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	public static String echo(@Mandatory String text) {
		return text;
	}

	/**
	 * Echoes the given text; requires {@link FunctionOperations#ADMINISTRATION} instead of the
	 * operation of the class.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	public static String override(@Mandatory String text) {
		return text;
	}

}
