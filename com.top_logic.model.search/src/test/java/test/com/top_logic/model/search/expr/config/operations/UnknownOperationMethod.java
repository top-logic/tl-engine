/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * Test {@link ScriptFunction} {@link RequiresOperation requiring} an operation that does not exist.
 *
 * @see TestRequiresOperation
 */
@RequiresOperation(UnknownOperationFunctions.UNKNOWN_OPERATION)
public class UnknownOperationMethod extends OperationCheckedMethod {

	/**
	 * Creates an {@link UnknownOperationMethod}.
	 */
	public UnknownOperationMethod(String name) {
		super(name);
	}

}
