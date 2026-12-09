/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * A Java method {@link RequiresOperation requiring} an operation that does not exist.
 *
 * <p>
 * The class is no {@link TLScriptFunctions}, since its method can not be registered as TL-Script
 * function.
 * </p>
 *
 * @see TestRequiresOperation
 */
public class UnknownOperationFunctions {

	/**
	 * The id of an operation that is no command group.
	 */
	public static final String UNKNOWN_OPERATION = "TestNoSuchOperation";

	/**
	 * Echoes the given text.
	 *
	 * @param text
	 *        The text to echo.
	 * @return The given text.
	 */
	@RequiresOperation(UNKNOWN_OPERATION)
	public static String echo(@Mandatory String text) {
		return text;
	}

}
