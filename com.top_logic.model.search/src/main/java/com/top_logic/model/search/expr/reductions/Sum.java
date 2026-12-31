/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.reductions;

import static com.top_logic.model.util.TLModelUtil.*;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.knowledge.service.db2.NumberSummary;
import com.top_logic.model.TLType;
import com.top_logic.model.builtin.TLCore;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.ResultNumbers;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.MethodBuilder;
import com.top_logic.model.search.expr.query.Args;

/**
 * Returns the sum of the values in the argument list.
 * <p>
 * The result is a double to avoid overflows.
 * </p>
 *
 * @author <a href=mailto:jst@top-logic.com>Jan Stolzenburg</a>
 */
public class Sum extends GenericMethod {

	/** Creates a {@link Sum}. */
	protected Sum(String name, SearchExpression[] arguments) {
		super(name, arguments);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new Sum(getName(), arguments);
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return findType(TLCore.TL_CORE, "Double");
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Optional<NumberSummary> numbers = ResultNumbers.sumOf(getArguments(), definitions);
		if (numbers.isPresent()) {
			return Double.valueOf(numbers.get().sum().doubleValue());
		}
		return super.internalEval(definitions, args);
	}

	@Override
	protected Double eval(Object[] arguments, EvalContext definitions) {
		return sum(this, arguments);
	}

	/**
	 * Evaluates the sum function on the given arguments.
	 */
	public static double sum(SearchExpression context, Object[] arguments) {
		return sumIterable(context, Arrays.asList(arguments));
	}

	private static double sumIterable(SearchExpression context, Iterable<?> arguments) {
		double result = 0.0;
		for (Object arg : arguments) {
			result += sumAny(context, arg);
		}
		return result;
	}

	private static double sumAny(SearchExpression context, Object arg) {
		if (arg instanceof Iterable<?>) {
			return sumIterable(context, (Iterable<?>) arg);
		} else {
			return asDouble(context, arg);
		}
	}

	/** {@link MethodBuilder} creating {@link Sum}. */
	public static final class Builder extends AbstractSimpleMethodBuilder<Sum> {

		/** Creates a {@link Builder}. */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public Sum build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			return new Sum("sum", args);
		}

	}

}
