/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * Test {@link ScriptFunction} echoing its argument, which requires
 * {@link FunctionOperations#EXTERNAL_COMMUNICATION}.
 *
 * @see TestRequiresOperation
 */
@RequiresOperation(FunctionOperations.EXTERNAL_COMMUNICATION)
public class OperationCheckedMethod extends ScriptFunction {

	/**
	 * The name the function is registered with in the test configuration.
	 */
	public static final String NAME = "testOperationChecked";

	/**
	 * The name the function is registered with in the test configuration, which assigns it another
	 * operation.
	 */
	public static final String REASSIGNED_NAME = "testOperationCheckedReassigned";

	private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
		.mandatory("text")
		.build();

	/**
	 * Creates an {@link OperationCheckedMethod}.
	 */
	public OperationCheckedMethod(String name) {
		super(name);
	}

	@Override
	public ArgumentDescriptor descriptor() {
		return DESCRIPTOR;
	}

	@Override
	public boolean isSideEffectFree(SearchExpression[] arguments) {
		return true;
	}

	@Override
	public boolean canEvaluateAtCompileTime(Object[] arguments) {
		return true;
	}

	@Override
	public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
		return arguments[0];
	}

}
