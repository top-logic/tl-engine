/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.model.search.expr.Foreach;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.dom.Expr;

/**
 * {@link MethodBuilder} creating {@link Foreach} expressions.
 * 
 * @see SearchExpressionFactory#foreach(SearchExpression, SearchExpression)
 * @see SearchExpressionFactory#map(SearchExpression, SearchExpression)
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ForeachBuilder extends AbstractMethodBuilder<ForeachBuilder.Config<?>, Foreach> {

	/**
	 * Configuration options for {@link ForeachBuilder}.
	 */
	public interface Config<I extends ForeachBuilder> extends AbstractMethodBuilder.Config<I> {

		/**
		 * Configuration name for {@link #isSkipReadDenied()}.
		 */
		String SKIP_READ_DENIED = "skip-read-denied";

		/**
		 * Whether the created function drops an element from its result, if the applied function
		 * reads a value the user must not read ({@link ReadDenied}).
		 * 
		 * <p>
		 * Set for a function computing values (<code>map</code>). A function meant for side effects
		 * (<code>foreach</code>) must not skip an element silently, it lets the signal propagate.
		 * </p>
		 * 
		 * @see Foreach#isSkipReadDenied()
		 */
		@Name(SKIP_READ_DENIED)
		boolean isSkipReadDenied();
	}

	/**
	 * Creates a {@link ForeachBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ForeachBuilder(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public Foreach build(Expr expr, SearchExpression[] args) throws ConfigurationException {
		checkTwoArgs(expr, args);
		if (getConfig().isSkipReadDenied()) {
			return map(args[0], args[1]);
		} else {
			return foreach(args[0], args[1]);
		}
	}

	@Override
	public Object getId() {
		return Foreach.id(getConfig().isSkipReadDenied());
	}

}
