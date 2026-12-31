/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Method;

/**
 * TL-Script functions for each kind of parameter and result a static method can have.
 *
 * @see TestStaticScriptFunctions
 */
@ScriptPrefix(CallExampleFunctions.PREFIX)
public class CallExampleFunctions extends TLScriptFunctions {

	/**
	 * The {@link ScriptPrefix} of the functions in this class.
	 */
	public static final String PREFIX = "testCall";

	/**
	 * Number of calls of {@link #choose(Expr, SearchExpression, SearchExpression, SearchExpression)}.
	 */
	static int _builds;

	/**
	 * Maps the elements of a list to a number.
	 *
	 * @param values
	 *        The elements.
	 * @param mapping
	 *        Computes the number of an element.
	 * @return The sum of the numbers.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static <T> int sum(@Mandatory List<T> values, @Mandatory Function<T, Integer> mapping) {
		int result = 0;
		for (T value : values) {
			result += mapping.apply(value).intValue();
		}
		return result;
	}

	/**
	 * Applies an optional function.
	 *
	 * @param value
	 *        The argument of the function.
	 * @param mapping
	 *        The function.
	 * @return The result of the function, or a text, if there is no function.
	 */
	@SideEffectFree
	public static Object applyOptional(@Mandatory Object value, Function<Object, Object> mapping) {
		return mapping == null ? "no function" : mapping.apply(value);
	}

	/**
	 * Combines all elements of a list.
	 *
	 * @param values
	 *        The elements.
	 * @param combine
	 *        Combines two values.
	 * @return The combined value.
	 */
	@SideEffectFree
	public static <T> T combine(@Mandatory List<T> values, @Mandatory BiFunction<T, T, T> combine) {
		T result = null;
		for (T value : values) {
			result = result == null ? value : combine.apply(result, value);
		}
		return result;
	}

	/**
	 * Selects elements of a list.
	 *
	 * @param values
	 *        The elements.
	 * @param test
	 *        Decides for each element.
	 * @return The accepted elements.
	 */
	@SideEffectFree
	public static <T> List<T> select(@Mandatory List<T> values, @Mandatory Predicate<T> test) {
		return values.stream().filter(test).toList();
	}

	/**
	 * Fails like the read of a value the user must not read.
	 *
	 * @return Nothing.
	 */
	@SideEffectFree
	public static Object denied() {
		throw ReadDenied.INSTANCE;
	}

	/**
	 * Reads a variable of the calling script.
	 *
	 * @param prefix
	 *        A text.
	 * @return The text with an information about the context.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String context(@Mandatory String prefix, EvalContext context) {
		return prefix + ":" + (context != null);
	}

	/**
	 * Joins texts.
	 *
	 * @param separator
	 *        The text between two parts.
	 * @param first
	 *        The first part.
	 * @param parts
	 *        The other parts.
	 * @return The joined text.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String join(@StringDefault("-") String separator, @Mandatory String first, String... parts) {
		List<String> all = new ArrayList<>(List.of(first));
		all.addAll(Arrays.asList(parts));
		return String.join(separator, all);
	}

	/**
	 * The number of arguments.
	 *
	 * @param values
	 *        Any arguments.
	 * @return The number of arguments.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static <T> List<T> values(@SuppressWarnings("unchecked") T... values) {
		return new ArrayList<>(Arrays.asList(values));
	}

	/**
	 * Chooses one of two expressions when the script is compiled.
	 *
	 * @param condition
	 *        A literal value.
	 * @param first
	 *        The expression for <code>true</code>.
	 * @param second
	 *        The expression for <code>false</code>.
	 * @return The value of the expression.
	 */
	public static SearchExpression choose(Expr source, @Mandatory SearchExpression first,
			@Mandatory SearchExpression second, @BooleanDefault(true) SearchExpression condition)
			throws ConfigurationException {
		_builds++;
		if (!(condition instanceof Literal literal)) {
			throw new ConfigurationException("No literal in: " + ((Method) source).getName());
		}
		return SearchExpression.isTrue(literal.getValue()) ? first : second;
	}

	/**
	 * Evaluates expressions one after the other.
	 *
	 * @param parts
	 *        The expressions.
	 * @return The value of the last one.
	 */
	public static SearchExpression sequence(SearchExpression... parts) {
		return SearchExpressionFactory.block(parts);
	}

	/**
	 * The first element.
	 *
	 * @param values
	 *        The elements.
	 * @return The first element.
	 */
	@SideEffectFree
	public static <T extends TLObject> T first(Collection<? extends T> values) {
		return values.iterator().next();
	}

}
