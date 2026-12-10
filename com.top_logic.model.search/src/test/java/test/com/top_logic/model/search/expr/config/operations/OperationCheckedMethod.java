/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;

/**
 * Test {@link GenericMethod} echoing its argument, which requires
 * {@link FunctionOperations#EXTERNAL_COMMUNICATION}.
 *
 * @see TestRequiresOperation
 */
@RequiresOperation(FunctionOperations.EXTERNAL_COMMUNICATION)
public class OperationCheckedMethod extends GenericMethodWithSecurity {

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
	protected OperationCheckedMethod(String name, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new OperationCheckedMethod(getName(), arguments, usesSecurity());
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return null;
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		return arguments[0];
	}

	/**
	 * The function is registered under several names, so its name identifies its builder.
	 */
	@Override
	public Object getId() {
		return getName();
	}

	/**
	 * Builder for {@link OperationCheckedMethod}.
	 */
	public static class Builder extends AbstractSimpleMethodBuilder<OperationCheckedMethod> {

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public Object getId() {
			return getConfig().getName();
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

		@Override
		public OperationCheckedMethod build(Expr expr, SearchExpression[] args) throws ConfigurationException {
			return new OperationCheckedMethod(getConfig().getName(), args, true);
		}

	}

}
