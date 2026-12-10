/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;

/**
 * Test {@link GenericMethod} {@link RequiresOperation requiring} an operation that does not exist.
 *
 * @see TestRequiresOperation
 */
@RequiresOperation(UnknownOperationFunctions.UNKNOWN_OPERATION)
public class UnknownOperationMethod extends OperationCheckedMethod {

	/**
	 * Creates an {@link UnknownOperationMethod}.
	 */
	protected UnknownOperationMethod(String name, SearchExpression[] arguments, boolean usesSecurity) {
		super(name, arguments, usesSecurity);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new UnknownOperationMethod(getName(), arguments, usesSecurity());
	}

	/**
	 * Builder for {@link UnknownOperationMethod}.
	 */
	public static class Builder extends AbstractSimpleMethodBuilder<UnknownOperationMethod> {

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public UnknownOperationMethod build(Expr expr, SearchExpression[] args) throws ConfigurationException {
			return new UnknownOperationMethod(getConfig().getName(), args, true);
		}

	}

}
