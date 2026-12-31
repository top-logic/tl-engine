/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.model.search.expr.BoundFunction;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions for each annotation of a static method.
 *
 * @see TestFunctionAnnotations
 */
@ScriptPrefix(AnnotatedFunctions.PREFIX)
public class AnnotatedFunctions extends TLScriptFunctions {

	/**
	 * The {@link ScriptPrefix} of the functions in this class.
	 */
	public static final String PREFIX = "testMark";

	/**
	 * The argument for which the {@link Depending} call is refused.
	 */
	public static final String INVALID = "invalid";

	/**
	 * The argument for which the {@link Depending} call has a side effect.
	 */
	public static final String EFFECT = "effect";

	/**
	 * The argument for which the result of the {@link Depending} call is computed from the expression.
	 */
	public static final String COMPUTED = "computed";

	/**
	 * The argument for which the {@link Depending} call is evaluated at compile time.
	 */
	public static final String CONSTANT = "constant";

	/**
	 * {@link CallProperties} depending on a literal first argument.
	 */
	public static class Depending implements CallProperties {
		@Override
		public void check(Expr call, SearchExpression[] arguments) throws ConfigurationException {
			if (is(arguments, INVALID)) {
				throw new ConfigurationException("Refused argument: " + INVALID);
			}
		}

		@Override
		public boolean isSideEffectFree(SearchExpression[] arguments) {
			return !is(arguments, EFFECT);
		}

		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return CONSTANT.equals(arguments[0]);
		}

		@Override
		public Computed compute(SearchExpression[] arguments, EvalContext definitions) {
			return is(arguments, COMPUTED) ? new Computed(null) : null;
		}

		private static boolean is(SearchExpression[] arguments, String value) {
			return arguments[0] instanceof Literal literal && value.equals(literal.getValue());
		}
	}

	/**
	 * A function with properties depending on the call.
	 *
	 * @param value
	 *        A text.
	 * @return The given text.
	 */
	@SideEffectFree
	@CallDependent(Depending.class)
	public static String depending(@Mandatory String value) {
		return value;
	}

	/**
	 * A function with properties depending on the call that requires an operation.
	 *
	 * @param value
	 *        A text.
	 * @return The given text.
	 */
	@SideEffectFree
	@CallDependent(Depending.class)
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	public static String restricted(@Mandatory String value) {
		return value;
	}

	/**
	 * Delivers its argument without the values the user must not discover.
	 *
	 * @param value
	 *        A value.
	 * @return The given value.
	 */
	@SideEffectFree
	public static Object filtered(@Mandatory Object value) {
		return value;
	}

	/**
	 * Delivers its argument.
	 *
	 * @param value
	 *        A value.
	 * @return The given value.
	 */
	@SideEffectFree
	@Unfiltered
	public static Object passed(@Mandatory Object value) {
		return value;
	}

	/**
	 * Delivers a boolean value.
	 *
	 * @param value
	 *        A value.
	 * @return The given value.
	 */
	@SideEffectFree
	@Unfiltered
	@ResultType("tl.core:Boolean")
	public static Object typed(@Mandatory Object value) {
		return value;
	}

	/**
	 * Delivers its second argument.
	 *
	 * @param first
	 *        A value.
	 * @param second
	 *        A value.
	 * @return The second value.
	 */
	@SideEffectFree
	@Unfiltered
	@ResultType(ofArgument = 1)
	public static Object second(@Mandatory Object first, @Mandatory Object second) {
		return second;
	}

	/**
	 * Fails naming the call.
	 *
	 * @param value
	 *        A value.
	 * @return Nothing.
	 */
	@SideEffectFree
	public static double failing(@Mandatory Object value) {
		return asDouble(CALL, value);
	}

	/**
	 * Fails naming the second argument.
	 *
	 * @param first
	 *        A value.
	 * @param second
	 *        A value.
	 * @return Nothing.
	 */
	@SideEffectFree
	public static String failingArgument(@Mandatory Object first, @Mandatory Object second) {
		throw new TopLogicException(I18NConstants.ERROR_NOT_A_BINARY_VALUE__VAL_EXPR.fill(second, argument(1)));
	}

	/**
	 * A function with a parameter named by a Java keyword.
	 *
	 * @param given
	 *        A text.
	 * @param otherwise
	 *        A number.
	 * @return Both values.
	 */
	@SideEffectFree
	public static List<Object> named(@Mandatory @Name("class") String given,
			@IntDefault(7) @Name("else") Object otherwise) {
		List<Object> result = new ArrayList<>();
		result.add(given);
		result.add(otherwise);
		return result;
	}

	/**
	 * Calls a function with three arguments.
	 *
	 * @param fun
	 *        The function.
	 * @return The result of the function.
	 */
	@SideEffectFree
	public static Object three(@Mandatory BoundFunction fun) {
		return fun.applyAll("a", "b", "c");
	}

}
