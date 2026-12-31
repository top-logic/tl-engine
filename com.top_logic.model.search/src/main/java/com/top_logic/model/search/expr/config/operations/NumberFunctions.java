/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.lang.reflect.Array;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.DoubleBinaryOperator;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.knowledge.service.db2.NumberSummary;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ResultNumbers;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.SearchExpressions;

/**
 * TL-Script functions computing and comparing numbers.
 */
@ScriptPrefix("")
public class NumberFunctions extends TLScriptFunctions {

	/**
	 * Rounds the floating point number <code>value</code> to the given number of digits.
	 *
	 * <p>
	 * <b>Round</b>
	 * </p>
	 *
	 * <pre>round(3.141)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * <b>Round</b>
	 * </p>
	 *
	 * <pre>round(8.5)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 8
	 * </p>
	 *
	 * <p>
	 * <b>Round up</b>
	 * </p>
	 *
	 * <pre>round(8.502)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 9
	 * </p>
	 *
	 * <p>
	 * <b>Specification of digits</b>
	 * </p>
	 *
	 * <pre>round(4.1234, 2)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 4.12
	 * </p>
	 *
	 * <p>
	 * <b>More digits than places</b>
	 * </p>
	 *
	 * <pre>round(4.12, 5)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 4.12
	 * </p>
	 *
	 * @param value
	 *        A floating point number for rounding. Type: Number.
	 * @param digits
	 *        Specifies the number of digits after the decimal point. Type: Number.
	 * @return The rounded number with <code>digits</code> decimal places. An integer if <code>digits =
	 *         0</code>.
	 */
	@Label("Rounds")
	public static SearchExpression round(@Mandatory SearchExpression value, @IntDefault(0) SearchExpression digits) {
		return SearchExpressionFactory.round(value, digits);
	}

	/**
	 * Rounds the floating point number <code>number</code> to the next lower integer.
	 *
	 * <p>
	 * <b>Decimal</b>
	 * </p>
	 *
	 * <pre>floor(3.141)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * <b>Integer</b>
	 * </p>
	 *
	 * <pre>floor(3)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * Whole numbers remain unchanged.
	 * </p>
	 *
	 * @param number
	 *        Floating point number to be rounded down. Type: Number.
	 * @return The next lower integer from <code>number</code>.
	 */
	@Label("Round off")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(ofArgument = 0)
	public static double floor(@Mandatory Object number) {
		return Math.floor(asDouble(CALL, number));
	}

	/**
	 * Rounds the floating point number <code>number</code> to the next larger integer.
	 *
	 * <p>
	 * <b>Decimal</b>
	 * </p>
	 *
	 * <pre>ceil(3.14)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 4
	 * </p>
	 *
	 * <p>
	 * <b>Integer</b>
	 * </p>
	 *
	 * <pre>ceil(3)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * Whole numbers remain unchanged.
	 * </p>
	 *
	 * @param number
	 *        Floating point number to be rounded up. Type: Number.
	 * @return The next larger integer from <code>number</code>.
	 */
	@Label("Round up")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(ofArgument = 0)
	public static double ceil(@Mandatory Object number) {
		return Math.ceil(asDouble(CALL, number));
	}

	/**
	 * Compares two floating point numbers with each other, when rounding to <code>precision</code>
	 * digits.
	 *
	 * <p>
	 * The expression is equivalent to
	 * </p>
	 *
	 * <pre>$e1.round($precision) == $e2.round($precision)</pre>
	 *
	 * <p>
	 * <b>Comparison with 2 decimal places</b>
	 * </p>
	 *
	 * <pre>3.1314.isFloatEqual(3.1315, 2)</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * The numbers are equal because they are compared only up to the second decimal place.
	 * </p>
	 *
	 * <p>
	 * <b>Comparison with 5 decimal places</b>
	 * </p>
	 *
	 * <pre>3.1314.isFloatEqual(3.1315, 5)</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>false</code>
	 * </p>
	 *
	 * @param e1
	 *        A floating point number to be compared with <code>e2</code>. Type: Number.
	 * @param e2
	 *        A floating point number to be compared to <code>e1</code>. Type: Number.
	 * @param precision
	 *        A number that specifies how many decimal places to include. Type: Number.
	 * @return <code>true</code>, if the two float numbers are equal to the specified precision.
	 */
	@Label("Equality for floating point numbers")
	public static SearchExpression isFloatEqual(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2,
			@Mandatory SearchExpression precision) {
		return SearchExpressions.isFloatEqual(e1, e2, precision);
	}

	/**
	 * Determines whether the floating point number <code>e1</code> is greater than the floating
	 * point number <code>e2</code>, when rounding to <code>precision</code> digits.
	 *
	 * <p>
	 * The expression is equivalent to
	 * </p>
	 *
	 * <pre>$e1.round($precision) &gt; $e2.round($precision)</pre>
	 *
	 * <p>
	 * <b>Comparison with 4 decimal places</b>
	 * </p>
	 *
	 * <pre>3.1314.isFloatGreater(3.1311, 4)</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Comparison with 2 decimal places</b>
	 * </p>
	 *
	 * <pre>3.1314.isFloatGreater(3.1351, 2)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * By the given <code>precision</code><code> = 2</code> the numbers 3.14 and 3.14 are compared to
	 * each other, which are the same.
	 * </p>
	 *
	 * @param e1
	 *        A floating point number to be compared with <code>e2</code>. Type: Number.
	 * @param e2
	 *        A floating point number to be compared to <code>e1</code>. Type: Number.
	 * @param precision
	 *        A number that specifies how many decimal places to include. Type: Number.
	 * @return <code>true</code>, if <code>e1</code> is greater than <code>e2</code>.
	 */
	@Label("Order of floating point numbers")
	public static SearchExpression isFloatGreater(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2,
			@Mandatory SearchExpression precision) {
		return SearchExpressions.isFloatGreater(e1, e2, precision);
	}

	/**
	 * Calculates the minimum of the given numbers. The function can be called with either multiple
	 * arguments or a set or list of numbers as arguments. <code>null</code> values are filtered out
	 * and have no influence on the result.
	 *
	 * <p>
	 * The minimum with respect to a user-defined comparison function can be calculated via
	 * {@link CollectionFunctions#reduce Reduction}:
	 * </p>
	 *
	 * <pre>cmp -&gt; list -&gt;
	 *   $list.reduce(null,
	 *     x -&gt; y -&gt;
	 *       if ($x == null, $y,
	 *         if ($cmp($x, $y) &lt; 0, $y, $x)))</pre>
	 *
	 * <p>
	 * The function defined in this way expects a
	 * {@link CollectionFunctions#comparator Comparison function} as first argument
	 * and a list as second argument. It reduces the list to the single element which is smaller than
	 * any other element compared by the comparator function.
	 * </p>
	 *
	 * <p>
	 * <b>Simple number comparison</b>
	 * </p>
	 *
	 * <pre>min(1, 8, 3, 10)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * <b>Number comparison with a list</b>
	 * </p>
	 *
	 * <pre>list(1, 8, 3, 10).min()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * <b>Number comparison with double numbers</b>
	 * </p>
	 *
	 * <pre>list(1, 8, 10, 8, 3, 10).min()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * <b>Number comparison with null</b>
	 * </p>
	 *
	 * <pre>list(1, null, null, 8, 3, 10).min()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * <code>null</code> values are ignored in the comparison
	 * </p>
	 *
	 * <p>
	 * <b>Comparison with a user defined function for strings</b>
	 * </p>
	 *
	 * <pre>{
	 *    cmpFun = a -&gt; b -&gt; if($a &gt; $b, -1, 1);
	 *    (cmp -&gt; list -&gt;
	 *       $list.reduce("",
	 *          x -&gt; y -&gt;
	 *             if ($x == null, $y,
	 *                if ($cmp($x, $y) &lt; 0, $y, $x)
	 *            )
	 *       )
	 *    ).apply($cmpFun, list("c", "b", "d", "a"));
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> a
	 * </p>
	 *
	 * <p>
	 * The <code>min()</code> function cannot handle strings, for this a custom function must be
	 * defined for a minimum determination for strings.
	 * </p>
	 *
	 * @param num
	 *        A number to be compared with the other specified numbers to determine the minimum. Type:
	 *        Number. A set of numbers to compare with each other to find the minimum. Type: Set.
	 * @return The number from the given set of numbers that is lowest.
	 */
	@Label("Minimum")
	@SideEffectFree
	@CallDependent(Minimum.class)
	@ResultType(ofArgument = 0)
	public static Double min(Object... num) {
		return combine(null, num, Math::min);
	}

	/**
	 * Calculates the maximum of the given numbers. The function can be called either with multiple
	 * arguments or with a set or list of numbers as arguments. <code>null</code> values are filtered
	 * out and have no influence on the result.
	 *
	 * <p>
	 * The maximum with respect to a user-defined comparison function can be calculated via
	 * {@link CollectionFunctions#reduce Reduction}:
	 * </p>
	 *
	 * <pre>cmp -&gt; list -&gt;
	 *   $list.reduce(null,
	 *     x -&gt; y -&gt;
	 *       if ($x == null, $y,
	 *         if ($cmp($x, $y) &lt; 0, $y, $x)))</pre>
	 *
	 * <p>
	 * The function defined in this way expects a
	 * {@link CollectionFunctions#comparator Comparison function} as first argument
	 * and a list as second argument. It reduces the list to the single element which is larger than
	 * any other element compared by the comparator function.
	 * </p>
	 *
	 * <p>
	 * <b>Simple number comparison</b>
	 * </p>
	 *
	 * <pre>max(1, 8, 3, 10)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 10
	 * </p>
	 *
	 * <p>
	 * <b>Number comparison with a list</b>
	 * </p>
	 *
	 * <pre>list(1, 8, 3, 10).max()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 10
	 * </p>
	 *
	 * <p>
	 * <b>Number comparison with double numbers</b>
	 * </p>
	 *
	 * <pre>list(1, 8, 10, 8, 3, 10).max()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 10
	 * </p>
	 *
	 * <p>
	 * <b>Number comparison with null</b>
	 * </p>
	 *
	 * <pre>list(1, null, null, 8, 3, 10).max()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 10
	 * </p>
	 *
	 * <p>
	 * <code>null</code> values are ignored in the comparison
	 * </p>
	 *
	 * <p>
	 * <b>Comparison with a user defined function for strings</b>
	 * </p>
	 *
	 * <pre>{
	 *    cmpFun = a -&gt; b -&gt; if($a &lt; $b, -1, 1);
	 *    (cmp -&gt; list -&gt;
	 *       $list.reduce("",
	 *          x -&gt; y -&gt;
	 *             if ($x == null, $y,
	 *                if ($cmp($x, $y) &lt; 0, $y, $x)
	 *            )
	 *       )
	 *    ).apply($cmpFun, list("c", "b", "d", "a"));
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> d
	 * </p>
	 *
	 * <p>
	 * The <code>max()</code> function cannot handle strings, for this a custom function must be
	 * defined for a maximum determination for strings.
	 * </p>
	 *
	 * @param num
	 *        A number to be compared with the other specified numbers to determine the maximum. Type:
	 *        Number. A set of numbers to compare with each other to find the maximum. Type: Set.
	 * @return The number from the given set of numbers that is highest.
	 */
	@Label("Maximum")
	@SideEffectFree
	@CallDependent(Maximum.class)
	@ResultType(ofArgument = 0)
	public static Double max(Object... num) {
		return combine(null, num, Math::max);
	}

	/** Combines all numbers in the given value with the given result, which is <code>null</code> at first. */
	private static Double combine(Double result, Object value, DoubleBinaryOperator operation) {
		if (value == null) {
			return result;
		} else if (value instanceof Iterable<?> values) {
			for (Object element : values) {
				result = combine(result, element, operation);
			}
			return result;
		} else if (value instanceof Object[] values) {
			for (Object element : values) {
				result = combine(result, element, operation);
			}
			return result;
		} else if (value.getClass().isArray()) {
			for (int n = 0, cnt = Array.getLength(value); n < cnt; n++) {
				result = combine(result, Array.get(value, n), operation);
			}
			return result;
		} else {
			double number = asDouble(CALL, value);
			return result == null ? number : operation.applyAsDouble(result, number);
		}
	}

	/**
	 * Calculates the sum of the given values. All values must be numbers.
	 *
	 * <p>
	 * The function can be called either with multiple arguments or with a list or set as a single
	 * argument. <code>null</code> values are filtered out and have no influence on the result.
	 * </p>
	 *
	 * <p>
	 * <b>Simple addition</b>
	 * </p>
	 *
	 * <pre>sum(5, 10, 20)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 35
	 * </p>
	 *
	 * <p>
	 * <b>Addition with a set</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).sum()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 10
	 * </p>
	 *
	 * <p>
	 * <b>Addition with zero values</b>
	 * </p>
	 *
	 * <pre>list(1, null, 2, null, 3, 4).sum()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 10
	 * </p>
	 *
	 * <p>
	 * The <code>null</code> values are filtered out.
	 * </p>
	 *
	 * @param num
	 *        The numbers that should be added together. Type: Number. A set or list of numbers to add
	 *        together. Type: Set.
	 * @return The sum of the specified elements.
	 */
	@Label("Sum")
	@SideEffectFree
	@CallDependent(Sum.class)
	@ResultType(TypeSpec.DOUBLE_TYPE)
	public static double sum(Object... num) {
		return sumOf(Arrays.asList(num));
	}

	private static double sumOf(Iterable<?> values) {
		double result = 0.0;
		for (Object value : values) {
			result += value instanceof Iterable<?> elements ? sumOf(elements) : asDouble(CALL, value);
		}
		return result;
	}

	/**
	 * Calculates the average value of all given values. All values must be numbers. The function can
	 * be called either with multiple arguments or with a set or list of numbers as arguments.
	 * <code>null</code> values are filtered out and have no influence on the result.
	 *
	 * <p>
	 * <b>Simple average</b>
	 * </p>
	 *
	 * <pre>average(1, 2, 3, 4)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2,5
	 * </p>
	 *
	 * <p>
	 * <b>Average with a list</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).average()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2,5
	 * </p>
	 *
	 * <p>
	 * <b>Average with null</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4, null).average()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2,5
	 * </p>
	 *
	 * @param number
	 *        A number to be included in the calculation of the average. Type: Number. A set of numbers to
	 *        include in the calculation of the average. Type: Set.
	 * @return The average of the specified numbers.
	 */
	@Label("Average")
	@SideEffectFree
	@CallDependent(Average.class)
	@ResultType(TypeSpec.DOUBLE_TYPE)
	public static Double average(Object... number) {
		int size = sizeOf(Arrays.asList(number));
		return size == 0 ? null : sum(number) / size;
	}

	private static int sizeOf(Iterable<?> values) {
		int result = 0;
		for (Object value : values) {
			result += value instanceof Iterable<?> elements ? sizeOf(elements) : value == null ? 0 : 1;
		}
		return result;
	}

	/**
	 * {@link CallProperties} of a function that aggregates numbers in the database, if possible.
	 *
	 * @see ResultNumbers
	 */
	private abstract static class Aggregation implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return true;
		}

		@Override
		public Computed compute(SearchExpression[] arguments, EvalContext definitions) {
			return numbers(arguments, definitions).map(numbers -> new Computed(result(numbers))).orElse(null);
		}

		/** The numbers in the arguments, or nothing if the arguments must be evaluated. */
		protected Optional<NumberSummary> numbers(SearchExpression[] arguments, EvalContext definitions) {
			return ResultNumbers.sumOf(arguments, definitions);
		}

		/** The result of the function for the given numbers. */
		protected abstract Double result(NumberSummary numbers);
	}

	/** {@link Aggregation} of {@link NumberFunctions#sum(Object...)}. */
	public static final class Sum extends Aggregation {
		@Override
		protected Double result(NumberSummary numbers) {
			return numbers.sum().doubleValue();
		}
	}

	/** {@link Aggregation} of {@link NumberFunctions#average(Object...)}. */
	public static final class Average extends Aggregation {
		@Override
		protected Double result(NumberSummary numbers) {
			return numbers.count() == 0 ? null : numbers.sum().doubleValue() / numbers.count();
		}
	}

	/** {@link Aggregation} of {@link NumberFunctions#min(Object...)}. */
	public static final class Minimum extends Aggregation {
		@Override
		protected Optional<NumberSummary> numbers(SearchExpression[] arguments, EvalContext definitions) {
			return ResultNumbers.rangeOf(arguments, definitions);
		}

		@Override
		protected Double result(NumberSummary numbers) {
			return numbers.count() == 0 ? null : Double.valueOf(numbers.min());
		}
	}

	/** {@link Aggregation} of {@link NumberFunctions#max(Object...)}. */
	public static final class Maximum extends Aggregation {
		@Override
		protected Optional<NumberSummary> numbers(SearchExpression[] arguments, EvalContext definitions) {
			return ResultNumbers.rangeOf(arguments, definitions);
		}

		@Override
		protected Double result(NumberSummary numbers) {
			return numbers.count() == 0 ? null : Double.valueOf(numbers.max());
		}
	}

}
