/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui.model.operator;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.ui.model.exec.ExpressionBuilder;

/**
 * {@link Operator} that holds for any non-<code>null</code> or non-empty attribute value.
 * 
 * @see Empty
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface NotEmpty extends Operator<NotEmpty.Impl> {

	// No additional properties.

	/**
	 * {@link Operator.Impl} for {@link NotEmpty}.
	 */
	class Impl extends Operator.Impl<NotEmpty> {

		/**
		 * Creates a {@link NotEmpty.Impl} from configuration.
		 */
		@CalledByReflection
		public Impl(InstantiationContext context, NotEmpty config) {
			super(context, config);
		}

		@Override
		public SearchExpression build(ExpressionBuilder builder, SearchExpression contextExpr) {
			return not(isEmpty(contextExpr));
		}

	}

}
