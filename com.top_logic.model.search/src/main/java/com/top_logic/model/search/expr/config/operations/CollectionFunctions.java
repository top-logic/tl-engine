/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.util.Utils;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.BoundFunction;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.SearchExpressions;
import com.top_logic.model.search.expr.Sort;

/**
 * TL-Script functions creating, reading, and transforming lists and sets.
 */
@ScriptPrefix("")
public class CollectionFunctions extends TLScriptFunctions {

	/**
	 * Creates a fixed length list from the evaluations of the given expressions <code>e1,...
	 * eN</code>. The first short form is known from JSON list notation, the second form reads better
	 * as a function call. Lists are ordered and may contain an element multiple times.
	 *
	 * <p>
	 * A list cannot be modified afterwards. To add new elements, for example,
	 * {@link #concat Concatenation} can be used to create a new list.
	 * </p>
	 *
	 * <p>
	 * <b>List of strings</b>
	 * </p>
	 *
	 * <pre>["hello", "how", "are", "you"]</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with the elements ["hello", "how", "are", "you"].
	 * </p>
	 *
	 * <p>
	 * <b>List of numbers</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4, 5)</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with the elements [1, 2, 3, 4, 5].
	 * </p>
	 *
	 * <p>
	 * <b>List of different data types</b>
	 * </p>
	 *
	 * <pre>list(1, "hello", true, date(2021, 9, 21))</pre>
	 *
	 * <p>
	 * <b>Output: </b>A set with the elements [1, "hello", true, date(2021, 9, 21)]
	 * </p>
	 *
	 * @param e
	 *        A single value to be inserted into the list. Any number of single values can be inserted.
	 *        Type: Number/string/boolean/Business object/set.
	 * @return A set with the given scalar values.
	 */
	@Label("List from single values")
	public static SearchExpression list(SearchExpression... e) {
		return SearchExpressionFactory.list(e);
	}

	/**
	 * Creates an empty set. A set cannot be modified afterwards, so no elements can be added. But it
	 * can be used to create a new set, for example with {@link #concat Concatenation}.
	 *
	 * <pre>none().size()</pre>
	 *
	 * <p>
	 * <b>Output: </b> 0
	 * </p>
	 *
	 * @return An empty set.
	 */
	@Label("Empty set")
	public static SearchExpression none() {
		return SearchExpressions.literalEmptySet();
	}

	/**
	 * Packs the result of <code>expr</code> into a one-element set. A non <code>null</code> value
	 * results in a set of size one with this value as the only element, even if <code>expr</code>
	 * itself is a set. A <code>null</code> value results in the empty set.
	 *
	 * <p>
	 * See also {@link #singleElement Unpack}.
	 * </p>
	 *
	 * <p>
	 * <b>Wrapping an element</b>
	 * </p>
	 *
	 * <pre>singleton(5)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the contents [5].
	 * </p>
	 *
	 * <p>
	 * <b>Wrapping null</b>
	 * </p>
	 *
	 * <pre>singleton(null)</pre>
	 *
	 * <p>
	 * <b>Output: </b> An empty set.
	 * </p>
	 *
	 * <p>
	 * <b>Packing a list</b>
	 * </p>
	 *
	 * <pre>singleton(list(1, 2, 2))</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the content [1; 2; 2], where it is only one element.
	 * </p>
	 *
	 * @param expr
	 *        An expression whose evaluation is to be wrapped in a one-element set. Type:
	 *        Number/string/boolean/business object/set.
	 * @return A set with one element representing the result of <code>expr</code>. An empty set if
	 *         <code>null</code> is used for <code>expr</code>.
	 */
	@Label("Pack")
	public static SearchExpression singleton(@Mandatory SearchExpression expr) {
		return SearchExpressionFactory.singleton(expr);
	}

	/**
	 * Converts the result of evaluating <code>expr</code> into a list. The following cases can
	 * occur:
	 *
	 * <ol>
	 * <li><code>expr</code> is already a list: <code>expr</code> is returned</li>
	 * <li><code>expr</code> is any collection (e.g. set): <code>expr</code> is converted to a
	 * list.</li>
	 * <li><code>expr</code> is <code>null</code>: An {@link #none Empty set} is returned.</li>
	 * <li>For all other values a one-element set is created, see {@link #singleton Wrapping up}.</li>
	 * </ol>
	 *
	 * <p>
	 * <b>Converting a list</b>
	 * </p>
	 *
	 * <pre>list(1, 1, 2, 3, 3).toList()</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with the elements [1, 1, 2, 3, 3].
	 * </p>
	 *
	 * <p>
	 * Since this is already a list, it is simply returned.
	 * </p>
	 *
	 * <p>
	 * <b>Conversion of a scalar value</b>
	 * </p>
	 *
	 * <pre>toList(1)</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with the element [1].
	 * </p>
	 *
	 * <p>
	 * <b>Conversion of null</b>
	 * </p>
	 *
	 * <pre>toList(null)</pre>
	 *
	 * <p>
	 * <b>Output: </b>An empty list
	 * </p>
	 *
	 * @param expr
	 *        An expression whose evaluation is to be converted into a list. Type:
	 *        Number/string/boolean/business object/set.
	 * @return A list representing the values from <code>expr</code>.
	 */
	@Label("Convert to list")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static List<?> toList(@Mandatory Object expr) {
		if (expr == null) {
			return Collections.emptyList();
		} else if (expr instanceof Collection<?> collection) {
			return CollectionUtil.toList(collection);
		} else {
			return Collections.singletonList(expr);
		}
	}

	/**
	 * Converts the result of the evaluation of <code>expr</code> into a set. The following cases can
	 * occur:
	 *
	 * <ol>
	 * <li><code>expr</code> is already a set: <code>expr</code> is returned</li>
	 * <li><code>expr</code> is any collection (e.g. list): <code>expr</code> is converted to a set,
	 * removing duplicate elements</li>
	 * <li><code>expr</code> is <code>null</code>: an {@link #none Empty set} is returned</li>
	 * <li>For all other values a one-element set is created, see {@link #singleton Pack}</li>
	 * </ol>
	 *
	 * <p>
	 * <b>Conversion of a list</b>
	 * </p>
	 *
	 * <pre>list(1, 1, 2, 3, 3).toSet()</pre>
	 *
	 * <p>
	 * <b>Output: </b>A set with the elements [1, 2, 3].
	 * </p>
	 *
	 * <p>
	 * Duplicate values are removed during conversion, since sets may not contain duplicate values.
	 * </p>
	 *
	 * <p>
	 * <b>Conversion of a scalar value</b>
	 * </p>
	 *
	 * <pre>toSet(1)</pre>
	 *
	 * <p>
	 * <b>Output: </b>A set with the element [1].
	 * </p>
	 *
	 * <p>
	 * <b>Conversion of null</b>
	 * </p>
	 *
	 * <pre>toSet(null)</pre>
	 *
	 * <p>
	 * <b>Output: </b>An empty set
	 * </p>
	 *
	 * @param expr
	 *        An expression whose evaluation is to be converted into a set. Type:
	 *        Number/string/boolean/business object/set.
	 * @return A set representing the values from <code>expr</code>.
	 */
	@Label("Convert to set")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Set<?> toSet(@Mandatory Object expr) {
		return asSet(expr);
	}

	/**
	 * Creates a list with numbers from <code>start</code> (inclusive) to <code>stop</code>
	 * (exclusive). If only one argument is specified, <code>start</code> is automatically set to
	 * <code>0</code>. If the optional argument <code>step</code> is specified, this determines the
	 * increment between the numbers in the list.
	 *
	 * <p>
	 * <b>Count without increment</b>
	 * </p>
	 *
	 * <pre>count(10)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A list with the elements [0, 1, 2, 3, 4, 5, 6, 7, 8, 9].
	 * </p>
	 *
	 * <p>
	 * <b>Counting with increment</b>
	 * </p>
	 *
	 * <pre>count(10, step: 2)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A list with the elements [0, 2, 4, 6, 8].
	 * </p>
	 *
	 * <p>
	 * <b>Counting with negative increment</b>
	 * </p>
	 *
	 * <pre>count(10, 0, -2)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A list with the elements [10, 8, 6, 4, 2].
	 * </p>
	 *
	 * <p>
	 * <b>Descending count</b>
	 * </p>
	 *
	 * <pre>count(10, 0)</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with the elements [10, 9, 8, 7, 6, 5, 4, 3, 2, 1].
	 * </p>
	 *
	 * @param start
	 *        The start value of the count. The number will be added to the list. Type: Number. Default: 0.
	 * @param stop
	 *        The end value of the count. The number won't be added to the list. Type: Number.
	 * @param step
	 *        The increment to be used for counting up. Only whole numbers are permitted, although these can
	 *        also be negative. Type: Number. Default: 1 (start &lt; stop), -1 (start &gt; stop).
	 * @return A set with all the numbers in the count.
	 */
	@Label("Count")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static List<Double> count(Object start, Object stop, Object step) {
		// The call count(stop) is a short form of count(0, stop).
		boolean stopOnly = start != null && stop == null;
		int from = stopOnly ? 0 : asInt(CALL, start);
		int to = asInt(CALL, stopOnly ? start : stop);
		int increment = asInt(CALL, step);
		if (increment == 0) {
			increment = from < to ? 1 : -1;
		}

		List<Double> result = new ArrayList<>(Math.max(0, to - from));
		for (int n = from; increment > 0 ? n < to : n > to; n += increment) {
			result.add(toNumber(n));
		}
		return result;
	}

	/**
	 * Merge the given sets or single values into a set. This can be used to add new elements to a
	 * set, since sets are otherwise not editable.
	 *
	 * <p>
	 * If all parts are scalar values, the expression is equivalent to <code>list($s1, $s2, ...,
	 * $sN)</code> (see {@link #list List from single values}).
	 * </p>
	 *
	 * <p>
	 * Otherwise the expression is also equivalent to <code>list($s1, $s2, ..., $sN).flatten()</code>
	 * (see {@link #flatten Flatten}).
	 * </p>
	 *
	 * <p>
	 * <b>Concatenation of two lists</b>
	 * </p>
	 *
	 * <pre>concat(list(1, 2, 3), list(4, 5, 6))</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the elements [1, 2, 3, 4, 5, 6].
	 * </p>
	 *
	 * <p>
	 * <b>Concatenation of lists and scalar values</b>
	 * </p>
	 *
	 * <pre>concat(list(1, 2, 3), 4, 5, "and so on")</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the elements [1, 2, 3, 4, 5, "and so on"].
	 * </p>
	 *
	 * @param s
	 *        Sets or single values that are to be combined to a set. Type: Number/string/boolean/business
	 *        object/set.
	 * @return A set containing all specified parameters.
	 */
	@Label("Concatenation")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static List<Object> concat(Object... s) {
		List<Object> result = new ArrayList<>();
		for (Object value : s) {
			if (value instanceof Collection<?> collection) {
				result.addAll(collection);
			} else if (value != null) {
				result.add(value);
			}
		}
		return result;
	}

	/**
	 * <b>Syntax</b>
	 *
	 * <pre>$expr.size()</pre>
	 *
	 * <p>
	 * The number of elements in the set/list <code>expr</code> or the number of assignments in the
	 * dictionary <code>expr</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Set of list elements</b>
	 * </p>
	 *
	 * <pre>[1, 2, 3].size()</pre>
	 *
	 * <p>
	 * <b>Output: </b> 3
	 * </p>
	 *
	 * <p>
	 * <b>Set of dictionary mappings</b>
	 * </p>
	 *
	 * <pre>{
	 *   dict = {
	 *     "all": "alle",
	 *     "some": "manche",
	 *     "none": "keine"
	 *   };
	 *
	 *   $dict.size()
	 * }</pre>
	 *
	 * <p>
	 * <b>Output: </b> 3
	 * </p>
	 *
	 * @param expr
	 *        An expression whose size is to be measured. Can be a list, set or even a
	 *        <a class="tlObject" href="?page=Dictionaries">dictionary</a>. Type: Business object/set.
	 * @return The number of elements of the given set/list <code>expr</code> or the number of mappings in
	 *         the dictionary. expr.
	 */
	@Label("Number of elements")
	public static SearchExpression size(@Mandatory SearchExpression expr) {
		return SearchExpressionFactory.size(expr);
	}

	/**
	 * <b>Syntax</b>
	 *
	 * <pre>$expr.isEmpty()</pre>
	 *
	 * <p>
	 * Checks if the evaluation of <code>expr</code> is an empty string, an empty set or
	 * <code>null</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Empty set</b>
	 * </p>
	 *
	 * <pre>[].isEmpty()</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Empty string</b>
	 * </p>
	 *
	 * <pre>"".isEmpty()</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Non-empty set</b>
	 * </p>
	 *
	 * <pre>[0, 1].isEmpty()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * <b>null</b>
	 * </p>
	 *
	 * <pre>null.isEmpty()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * @param expr
	 *        The expression for which to check whether it is empty or <code>null</code>. Type: String/set.
	 * @return <code>true</code>, if <code>expr</code> is empty or <code>null</code>.
	 */
	@Label("Test for empty")
	public static SearchExpression isEmpty(@Mandatory SearchExpression expr) {
		return SearchExpressionFactory.isEmpty(expr);
	}

	/**
	 * Unpacks a one-element set by returning the only element as the result. If the input is
	 * <code>null</code>, or the empty set, the result is <code>null</code>. If the set contains
	 * multiple elements, then an error is returned.
	 *
	 * <p>
	 * See also {@link #singleton Pack}.
	 * </p>
	 *
	 * <p>
	 * <b>One-element set</b>
	 * </p>
	 *
	 * <pre>list(1).singleElement()</pre>
	 *
	 * <p>
	 * <b>Output: </b>1
	 * </p>
	 *
	 * <p>
	 * <b>Empty set</b>
	 * </p>
	 *
	 * <pre>none().singleElement()</pre>
	 *
	 * <p>
	 * <b>Output: </b> null
	 * </p>
	 *
	 * <p>
	 * The empty set created by <code>none()</code> has no element to unwrap.
	 * </p>
	 *
	 * @param set
	 *        A set or list with only one element to be unpacked. Multi-element sets are not allowed. Type:
	 *        Set.
	 * @return The element contained in <code>set</code> or <code>null</code>, if the input was
	 *         <code>null</code> or the set was empty.
	 */
	@Label("Unpack")
	public static SearchExpression singleElement(@Mandatory SearchExpression set) {
		return SearchExpressionFactory.singleElement(set);
	}

	/**
	 * Returns the first element of the <code>set</code>.
	 *
	 * <p>
	 * <b>Filled list</b>
	 * </p>
	 *
	 * <pre>list("hello", "how", "are", "you").firstElement()</pre>
	 *
	 * <p>
	 * <b>Output: </b> hello
	 * </p>
	 *
	 * <p>
	 * <b>Empty list</b>
	 * </p>
	 *
	 * <pre>list().firstElement()</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>null</code>
	 * </p>
	 *
	 * @param set
	 *        A set from which the first element should be returned. Type: Set.
	 * @return The first element from <code>set</code> or <code>null</code>, if the list is empty. Type:
	 *         Number/string/boolean/business object/set.
	 */
	@Label("First element")
	@SideEffectFree
	@Unfiltered
	@CallDependent(FirstOfSorted.class)
	@ResultType(ofArgument = 0)
	public static Object firstElement(@Mandatory Object set) {
		if (set instanceof List<?> list) {
			return list.isEmpty() ? null : list.get(0);
		} else if (set instanceof Iterable<?> elements) {
			Iterator<?> iterator = elements.iterator();
			return iterator.hasNext() ? iterator.next() : null;
		} else {
			return set;
		}
	}

	/** {@link CallProperties} of {@link CollectionFunctions#firstElement(Object)}. */
	public static final class FirstOfSorted extends HeadOfSorted {
		@Override
		public Computed compute(SearchExpression[] arguments, EvalContext definitions) {
			Sort.Head head = head(arguments[0]);
			return head == null ? null : new Computed(firstElement(head.get(1, definitions)));
		}
	}

	/**
	 * {@link CallProperties} of a function that does not sort all elements, if only the first ones are
	 * required.
	 */
	private abstract static class HeadOfSorted implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return true;
		}

		/** Access to the first elements of a sorted list, <code>null</code> if this is not possible. */
		protected static Sort.Head head(SearchExpression list) {
			return list instanceof Sort sort ? sort.head() : null;
		}
	}

	/**
	 * Returns the last element of the set.
	 *
	 * <p>
	 * <b>Filled list</b>
	 * </p>
	 *
	 * <pre>list("hello", "how", "are", "you").lastElement()</pre>
	 *
	 * <p>
	 * <b>Output: </b>you
	 * </p>
	 *
	 * <p>
	 * <b>Empty list</b>
	 * </p>
	 *
	 * <pre>list().lastElement()</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>null</code>
	 * </p>
	 *
	 * @param set
	 *        A set from which the last element should be returned. Type: Set.
	 * @return The last element from <code>set</code> or <code>null</code>, if the set is empty. Type:
	 *         number/string/boolean/business object/set.
	 */
	@Label("Last element")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object lastElement(@Mandatory Object set) {
		if (set instanceof List<?> list) {
			return list.isEmpty() ? null : list.get(list.size() - 1);
		} else if (set instanceof Iterable<?> elements) {
			Object result = null;
			for (Object element : elements) {
				result = element;
			}
			return result;
		} else {
			return set;
		}
	}

	/**
	 * Returns the element of the <code>set</code> at the <code>index</code> position.
	 *
	 * <p>
	 * <b>Valid index</b>
	 * </p>
	 *
	 * <pre>list("hello", "how", "are", "you").elementAt(3)</pre>
	 *
	 * <p>
	 * <b>Output: </b> you
	 * </p>
	 *
	 * <p>
	 * <b>Invalid index</b>
	 * </p>
	 *
	 * <pre>list("hello", "how", "are", "you").elementAt(5)</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>null</code>
	 * </p>
	 *
	 * <p>
	 * <b>Index without <code>elementAt</code></b>
	 * </p>
	 *
	 * <pre>list("hello", "how", "are", "you")[2]</pre>
	 *
	 * <p>
	 * <b>Output: </b>are
	 * </p>
	 *
	 * @param set
	 *        A set from which an element is to be returned. Type: Set.
	 * @param index
	 *        The index of the <code>set</code> from which the element is to be returned. Counting starts at
	 *        0 and the chosen index may only be between 0 and <code>$set.size() -1</code>. Type: Number.
	 * @return The element from the <code>set</code> at position <code>index</code>. Type:
	 *         Number/string/boolean/business object/set.
	 */
	@Label("Element at position")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object elementAt(@Mandatory Object set, @Mandatory Object index) {
		int position = index instanceof Number number ? number.intValue() : -1;
		if (set == null || position < 0) {
			return null;
		} else if (set instanceof List<?> list) {
			return position < list.size() ? list.get(position) : null;
		} else if (set instanceof Iterable<?> elements) {
			for (Object element : elements) {
				if (position == 0) {
					return element;
				}
				position--;
			}
			return null;
		} else {
			return position == 0 ? set : null;
		}
	}

	/**
	 * Returns the position of an element in a list, counting from 0. If the element is contained
	 * more than once, the position of the first occurrence is returned.
	 *
	 * <p>
	 * <b>Element is in the set 1 time</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).elementIndex(2)</pre>
	 *
	 * <p>
	 * <b>Output: </b> 1
	 * </p>
	 *
	 * <p>
	 * <b>Element is in the set more than once</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 2, 2, 3, 4).elementIndex(2)</pre>
	 *
	 * <p>
	 * <b>Output: </b> 1
	 * </p>
	 *
	 * <p>
	 * <b>Element is not in the set</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 2, 2, 3, 4).elementIndex(8)</pre>
	 *
	 * <p>
	 * <b>Output:</b> -1
	 * </p>
	 *
	 * @param set
	 *        A set in which the position of an element is to be determined. Type: Set.
	 * @param element
	 *        The element whose position is to be determined. Type: Number/string/boolean/business
	 *        object/set.
	 * @return The index of the element's position in the <code>set</code>. If the element occurs more than
	 *         once, the index of the first occurrence is returned. If the element is not contained at all,
	 *         -1 is returned.
	 */
	@Label("Element position")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(ofArgument = 0)
	public static double elementIndex(@Mandatory Object set, @Mandatory Object element) {
		if (set == null) {
			return -1;
		} else if (set instanceof List<?> list) {
			return list.indexOf(element);
		} else if (set instanceof Iterable<?> elements) {
			int index = 0;
			for (Object candidate : elements) {
				if (Utils.equals(element, candidate)) {
					return index;
				}
				index++;
			}
			return -1;
		} else {
			return Utils.equals(set, element) ? 0 : -1;
		}
	}

	/**
	 * Checks whether the <code>set</code> contains the <code>element</code>.
	 *
	 * <p>
	 * <b>set contains the element</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).containsElement(2)</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Set does not contain the element</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).containsElement(4)</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>false</code>
	 * </p>
	 *
	 * @param set
	 *        A set for which to check if <code>element</code> is included. Type: Set.
	 * @param element
	 *        An element for which to check whether it is contained in <code>set</code>. Type:
	 *        Number/string/boolean/business object/set.
	 * @return <code>true</code>, if the element is included in the set.
	 */
	@Label("Contains single element")
	public static SearchExpression containsElement(@Mandatory SearchExpression set, @Mandatory SearchExpression element) {
		return SearchExpressionFactory.containsElement(set, element);
	}

	/**
	 * Checks if <code>set1</code> contains all elements of <code>set2</code>.
	 *
	 * <p>
	 * <b>Set contains all elements</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).containsAll(list(1, 2))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Set contains single elements</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).containsAll(list(1, 2, 5, 6))</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * <b>Set contains none of the elements</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).containsAll(list(5, 6, 7))</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>false</code>
	 * </p>
	 *
	 * @param set1
	 *        A set for which it is to be checked whether all elements from <code>set2</code> are contained.
	 *        Type: Set.
	 * @param set2
	 *        A set for which to check if all elements in <code>set1</code> are included. Type: Set.
	 * @return <code>true</code>, if all elements from <code>set2</code> are included in <code>set1</code>.
	 */
	@Label("Contains all")
	public static SearchExpression containsAll(@Mandatory SearchExpression set1, @Mandatory SearchExpression set2) {
		return SearchExpressionFactory.containsAll(set1, set2);
	}

	/**
	 * Checks whether <code>set1</code> contains at least one element of the <code>set2</code>.
	 *
	 * <p>
	 * <b>Set contains element</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).containsSome(list(1, 2))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Set contains none of the elements</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4).containsSome(list(5, 6, 7))</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>false</code>
	 * </p>
	 *
	 * @param set1
	 *        A set for which it is to be checked whether at least one element from <code>set2</code> is
	 *        contained. Type: Set.
	 * @param set2
	 *        A set for which to check if at least one element is contained in <code>set1</code>. Type: Set.
	 * @return <code>true</code>, if at least one element from <code>set2</code> is contained in
	 *         <code>set1</code>.
	 */
	@Label("Contains element from")
	public static SearchExpression containsSome(@Mandatory SearchExpression set1, @Mandatory SearchExpression set2) {
		return SearchExpressionFactory.containsSome(set1, set2);
	}

	/**
	 * Filters <code>set</code> by applying the <code>func</code> predicate function to each of its
	 * elements. The resulting set contains only the elements that the <code>func</code> predicate
	 * function has evaluated as true.
	 *
	 * <p>
	 * In a secured evaluation, an element whose predicate reads an attribute the current user may
	 * not read is not contained in the result, even if the predicate would be <code>true</code> for
	 * an empty value (e.g. <code>== null</code> or a negation), see
	 * {@link ModelFunctions#get Missing read permission}.
	 * </p>
	 *
	 * <p>
	 * <b>Number filter</b>
	 * </p>
	 *
	 * <pre>list(1, 3, 5, 3, 7, 8, 3, 9)
	 *   .filter(x -&gt; $x &gt; 4)</pre>
	 *
	 * <p>
	 * <b>Output: </b>A set with the elements [5, 7, 8, 9].
	 * </p>
	 *
	 * <p>
	 * For all other numbers, the function returns <code>false</code>.
	 * </p>
	 *
	 * @param set
	 *        A set to be filtered according to <code>func</code>. Type: Set.
	 * @param func
	 *        Predicate function to be applied to all elements of <code>set</code>. Type: Function.
	 * @return A new set containing all elements from <code>set</code> for which the predicate function
	 *         resulted <code>true</code>.
	 */
	@Label("Filter")
	public static SearchExpression filter(@Mandatory SearchExpression set, @Mandatory SearchExpression func) {
		return SearchExpressionFactory.filter(set, func);
	}

	/**
	 * Applies the function <code>func</code> to each element of the <code>set</code> and returns the
	 * set of evaluation results.
	 *
	 * <p>
	 * Used when the result of the mapping is relevant. If the side effect (see
	 * <a class="tlObject" href="?page=Transactions">Transactions</a>) of the function <code>func</code> is to be
	 * considered instead, then
	 * {@link #foreach foreach()} is used as an alternative.
	 * </p>
	 *
	 * <p>
	 * If the result of the function is a set, then the result set must be {@link #flatten flattened}
	 * afterwards, since sets of sets are not supported as final results of expressions
	 * </p>
	 *
	 * <p>
	 * In a secured evaluation, an element for which <code>func</code> reads an attribute the current
	 * user may not read is left out of the result, see {@link ModelFunctions#get Missing read permission}.
	 * {@link #foreach foreach()}, in contrast, aborts in this case.
	 * </p>
	 *
	 * <p>
	 * <b>Addition</b>
	 * </p>
	 *
	 * <pre>list(1, 4, 9)
	 *   .map(x -&gt; $x + 5)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the elements [6, 9, 14].
	 * </p>
	 *
	 * @param set
	 *        A set to whose elements <code>func</code> should be applied to. Type: Set.
	 * @param func
	 *        Function to be applied to all elements of <code>set</code>. Type: Function.
	 * @return A set containing all evaluation results of the function <code>func</code> for all elements in
	 *         <code>set</code>.
	 */
	@Label("Map")
	public static SearchExpression map(@Mandatory SearchExpression set, @Mandatory SearchExpression func) {
		return SearchExpressionFactory.map(set, func);
	}

	/**
	 * Applies the <code>func</code> function to each element of the <code>set</code> and returns the
	 * set of evaluation results. Alternative syntax for {@link #map map()}, if not the result of the
	 * mapping but the side effect of the function is relevant.
	 *
	 * <p>
	 * In a secured evaluation, <code>foreach()</code> aborts if <code>func</code> reads an attribute
	 * the current user may not read, see {@link ModelFunctions#get Missing read permission}. Unlike
	 * {@link #map map()}, it does not leave out any element, so that an operation is never performed
	 * for only part of the elements.
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    b = new(`my.module:MyClass`);
	 *    list = list($a, $b);
	 *    $list.foreach(x -&gt; $x.set(`my.module:MyClass#date`, now()));
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> /
	 * </p>
	 *
	 * <p>
	 * Creates two objects of type <code>my.module:MyClass</code> and assigns them the current date
	 * in the <code>date</code> attribute.
	 * </p>
	 *
	 * @param set
	 *        A set on whose elements <code>func</code> should be called. Type: Set.
	 * @param func
	 *        A function to be executed on the elements of <code>set</code>. Type: Function.
	 * @return The results of the function for each element.
	 */
	@Label("Iteration")
	public static SearchExpression foreach(@Mandatory SearchExpression set, @Mandatory SearchExpression func) {
		return SearchExpressionFactory.foreach(set, func);
	}

	/**
	 * Applies the function <code>func</code> to each element of the collection
	 * <code>collection</code> and smoothes the results into a single collection. If the function
	 * returns a collection for an element, all elements of this collection are added to the result.
	 * If the function returns a single value, this value is added directly to the result.
	 *
	 * <p>
	 * This is equivalent to <code>collection.map($func).flatten()</code>, but more efficient as no
	 * intermediate collections are created.
	 * </p>
	 *
	 * <p>
	 * <b>Generate multiple values per element</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3)
	 *     .flatMap(x -&gt; list($x, $x * 10))</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>[1, 10, 2, 20, 3, 30]</code>
	 * </p>
	 *
	 * <p>
	 * For each number, both the original number and the 10-fold value are included in the results
	 * list.
	 * </p>
	 *
	 * <p>
	 * <b>Merge lists</b>
	 * </p>
	 *
	 * <pre>list(
	 *   list(1, 2, 3),
	 *   list(4, 5),
	 *   list(6, 7, 8, 9)
	 * ).flatMap(sublist -> $sublist.filter(x -> $x % 2 == 0))</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>[2, 4, 6, 8]</code>
	 * </p>
	 *
	 * <p>
	 * Each sublist is filtered to include only even numbers, then all results are flattened into a
	 * single list.
	 * </p>
	 *
	 * <p>
	 * <b>Comparison with map().flatten()</b>
	 * </p>
	 *
	 * <pre>// Statt
	 * list(1, 2).map(x -&gt; list($x, $x * 2)).flatten()
	 * // Besser
	 * list(1, 2).flatMap(x -&gt; list($x, $x * 2))</pre>
	 *
	 * <p>
	 * <b>Advantage:</b> The <code>flatMap</code> variant is more efficient, as no temporary list of
	 * lists is created.
	 * </p>
	 *
	 * @param collection
	 *        The input collection whose elements are to be transformed. Type: Collection.
	 * @param func
	 *        The function that is applied to each element. The function can return either a collection or a
	 *        single value.
	 * @return A flat collection with the transformed elements.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static List<Object> flatMap(@Mandatory Object collection, @Mandatory Function<Object, Object> func) {
		List<Object> result = new ArrayList<>();
		for (Object element : asCollection(collection)) {
			Object values;
			try {
				values = func.apply(element);
			} catch (ReadDenied ex) {
				// The element depends on a value the user must not read.
				continue;
			}
			result.addAll(asCollection(values));
		}
		return result;
	}

	/**
	 * Calculates a set that contains all elements from all element sets in the set
	 * <code>setOfSets</code>.
	 *
	 * <p>
	 * Two-dimensional sets (i.e. sets that contain sets as elements again) are not supported as
	 * final result. Therefore, all elements in the inner sets must be unpacked and stored as
	 * elements of the outer set instead. One therefore needs <code>flatten</code><code>()</code> for
	 * example when $<code>set.map($func)</code> (see {@link #map Map}) is called and
	 * <code>func</code> itself returns a set.
	 * </p>
	 *
	 * <p>
	 * <b>Simple two-dimensional set</b>
	 * </p>
	 *
	 * <pre>list(1, 4, 9)
	 *   .map(x -&gt; concat($x, 2, 3))
	 *   .flatten()</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the elements [1, 2, 3, 4, 2, 3, 9, 2, 3].
	 * </p>
	 *
	 * <p>
	 * The elements of the three result sets [1, 2, 3], [4, 2, 3], and [9, 2, 3] are unwrapped and
	 * inserted as elements of a single set.
	 * </p>
	 *
	 * <p>
	 * <b>Set-valued reference attributes</b>
	 * </p>
	 *
	 * <p>
	 * Assuming that the type <code>my.module:MyTyp</code> has a set-valued reference attribute
	 * <code>others</code>, then the expression
	 * </p>
	 *
	 * <pre>all(`my.module:MyType`)
	 *   .map(x -&gt; $x.get(`my.module:MyType#others`)</pre>
	 *
	 * <p>
	 * would return a set of sets with all objects referenced in <code>others</code>, which is not
	 * supported as the end result of, for example, a search. Therefore, the result set must be
	 * flattened:
	 * </p>
	 *
	 * <pre>all(`my.module:MyType`)
	 *   .map(x -&gt; $x.get(`my.module:MyType#others`)
	 *   .flatten()</pre>
	 *
	 * @param setOfSets
	 *        A two-dimensional set (set with sets as elements). Type: Set.
	 * @return A set containing all the individual elements of the original set elements.
	 */
	@Label("Flatten")
	public static SearchExpression flatten(@Mandatory SearchExpression setOfSets) {
		return SearchExpressionFactory.flatten(setOfSets);
	}

	/**
	 * Calculates the union of the sets <code>set1,... setN</code>.
	 *
	 * <p>
	 * <b>Simple union</b>
	 * </p>
	 *
	 * <pre>union(list(1, 2, 3), list(4, 5, 6), list(7, 8, 9))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the elements [1, 2, 3, 4, 5, 6, 7, 8, 9].
	 * </p>
	 *
	 * <p>
	 * <b>Union of duplicates</b>
	 * </p>
	 *
	 * <pre>union(list(1, 2, 3), list(1, 2, 3, 4, 5))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the elements [1, 2, 3, 4, 5].
	 * </p>
	 *
	 * <p>
	 * The numbers 1 and 2 are added only once, because a set must not contain duplicates.
	 * </p>
	 *
	 * @param set
	 *        Sets that are to be combined into a single set. Type: Set.
	 * @return A set containing all elements of the sets <code>set1,... setN</code>. No duplicates will be
	 *         added, even if multiple sets contain the same elements.
	 */
	@Label("Union")
	public static SearchExpression union(SearchExpression... set) throws ConfigurationException {
		switch (set.length) {
			case 0:
				return none();
			case 1:
				return call("toSet", set[0]);
			default:
				return Arrays.stream(set).reduce(SearchExpressionFactory::union).get();
		}
	}

	/**
	 * Calculates the intersection of the sets <code>set1</code> and <code>set2</code>.
	 *
	 * <p>
	 * <b>Intersection</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).intersection(list(2, 3))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the elements [2, 3].
	 * </p>
	 *
	 * <p>
	 * <b>Intersection for duplicate values</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 2, 3).intersection(list(2, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the elements [2, 3].
	 * </p>
	 *
	 * <p>
	 * Duplicate values do not appear twice in the result.
	 * </p>
	 *
	 * <p>
	 * <b>No intersection</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).intersection(list(5, 6))</pre>
	 *
	 * <p>
	 * <b>Output:</b> An empty set
	 * </p>
	 *
	 * @param set1
	 *        A set for which it is to be checked whether and which elements are also contained in
	 *        <code>set2</code>. Type: Set.
	 * @param set2
	 *        A set for which to check whether and which elements are also contained in <code>set1</code>.
	 *        Type: Set.
	 * @return A set containing all elements that are included in both <code>set1</code>, and
	 *         <code>set2</code>.
	 */
	@Label("Intersection")
	public static SearchExpression intersection(@Mandatory SearchExpression set1, @Mandatory SearchExpression set2) {
		return SearchExpressionFactory.intersection(set1, set2);
	}

	/**
	 * Returns the given list in reverse order.
	 *
	 * <pre>list(1, 2, 3).reverse()</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list with the elements [3, 2, 1].
	 * </p>
	 *
	 * @param list
	 *        List whose order is to be reversed. Type: Set.
	 * @return The given list in reverse order.
	 */
	@Label("Reverse")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static List<?> reverse(@Mandatory Object list) {
		List<?> result = new ArrayList<>(asList(list));
		Collections.reverse(result);
		return result;
	}

	/**
	 * Returns a part of the given list specified by the indices.
	 *
	 * <p>
	 * <b>Sublist without <code>stopIndex</code></b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4, 5).subList(2)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the elements [3, 4, 5].
	 * </p>
	 *
	 * <p>
	 * At index 2 is the number 3. From there all elements are included in the sublist.
	 * </p>
	 *
	 * <p>
	 * <b>Sublist with <code>stopIndex</code></b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4, 5).subList(2, 4)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set with the elements [3, 4].
	 * </p>
	 *
	 * <p>
	 * At index 2 is the number 3 and index 4 is the number 5. The <code>stopIndex</code> is not
	 * included in the sublist.
	 * </p>
	 *
	 * @param set
	 *        A list from which a partial list is to be taken. Type: set.
	 * @param startIndex
	 *        The index of <code>set</code> where the sublist is to start (inclusive). The first element of
	 *        <code>set</code> is 0. The element with the specified <code>startIndex</code> is included in
	 *        the sublist. Type: Number.
	 * @param stopIndex
	 *        The index of <code>set</code> where the sublist should end (exclusive). The first element of
	 *        <code>set</code> is 0. The element with the specified <code>stopIndex</code> is not included
	 *        in the sublist. Type: Number.
	 * @return A sublist of the specified set <code>set</code>.
	 */
	@Label("Sublist")
	@SideEffectFree
	@Unfiltered
	@CallDependent(PartOfSorted.class)
	@ResultType(ofArgument = 0)
	public static List<?> subList(@Mandatory Object set, @Mandatory Object startIndex,
			@IntDefault(Integer.MAX_VALUE) Object stopIndex) {
		List<?> list = asList(set);
		int beginIndex = toIndex(list, startIndex);
		int endIndex = toIndex(list, stopIndex);

		// Special case for using the semantics "negative indices count from the end of the list".
		// (Negative) zero means the end of the list, if the range would be invalid otherwise.
		if (endIndex == 0 && endIndex < beginIndex) {
			endIndex = list.size();
		}
		return list.subList(beginIndex, endIndex);
	}

	/** An index within the list. A negative value counts from its end. */
	private static int toIndex(List<?> list, Object value) {
		int index = asInt(CALL, value);
		return Math.min(list.size(), index < 0 ? Math.max(0, list.size() + index) : index);
	}

	/** {@link CallProperties} of {@link CollectionFunctions#subList(Object, Object, Object)}. */
	public static final class PartOfSorted extends HeadOfSorted {
		@Override
		public Computed compute(SearchExpression[] arguments, EvalContext definitions) {
			Sort.Head head = head(arguments[0]);
			if (head == null) {
				return null;
			}
			Object begin = arguments[1].eval(definitions);
			Object end = arguments[2].eval(definitions);
			int beginIndex = asInt(CALL, begin);
			int endIndex = asInt(CALL, end);

			// A negative index requires the size of the list, an invalid range fails depending on it.
			boolean fromStart = 0 <= beginIndex && beginIndex <= endIndex && endIndex > 0 && endIndex < Integer.MAX_VALUE;
			Object list = fromStart ? head.get(endIndex, definitions) : arguments[0].eval(definitions);
			return new Computed(subList(list, begin, end));
		}
	}

	/**
	 * Transposes a collection of lists by combining elements at corresponding positions.
	 *
	 * <p>
	 * The function accepts a collection, which can contain any number of lists, and combines their
	 * elements at the corresponding positions. If a transposition function <code>fun</code> is
	 * provided, this is used to combine the elements. Otherwise, tuples of the combined elements are
	 * returned.
	 * </p>
	 *
	 * <p>
	 * If the two lists have different lengths, the shorter list is filled with <code>null</code>
	 * values.
	 * </p>
	 *
	 * <p>
	 * <b>Simple transposition without function</b>
	 * </p>
	 *
	 * <pre>list(
	 *     list("A", "B", "C"),
	 *     list(1, 2, 3)
	 * ).transpose()</pre>
	 *
	 * <p>
	 * <b>Output: </b> A list of tuple objects: <code>[["A", 1], ["B", 2], ["C", 3]]</code>
	 * </p>
	 *
	 * <p>
	 * <b>Transposition with combination function</b>
	 * </p>
	 *
	 * <pre>list(
	 *     list("Hallo", "Guten", "Auf"),
	 *     list("Welt", "Tag", "Wiedersehen"),
	 *     list(null, "!", "?")
	 * ).transpose(first -&gt; second -&gt; third -&gt; $first + " " + $second + $third)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A list of combined strings: <code>[Hallo Welt, Guten Tag!, Auf
	 * Wiedersehen?]</code>
	 * </p>
	 *
	 * <p>
	 * <b>Transposition with different list lengths</b>
	 * </p>
	 *
	 * <pre>list(
	 *     list(10, 20, 30, 40),
	 *     list(1, 2, 3)
	 * ).transpose(a -&gt; b -&gt; if($b != null, $a + $b, $a))</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with sums: <code>[11, 22, 33, 40]</code>. The fourth element remains
	 * unchanged, as the second list is shorter.
	 * </p>
	 *
	 * @param collection
	 *        A collection that contains any number of lists. The lists are combined element by element. If
	 *        there is only one list, it is processed unchanged. Empty collections produce an empty result.
	 *        Type: Enumeration.
	 * @param fun
	 *        An optional function that is used to combine the corresponding elements from the two lists.
	 *        The function receives as many parameters as there are lists in the collection. If not
	 *        specified, tuple lists are created. Default: Tuple creation.
	 * @return A list of the combined elements. If no transposition function has been specified, the list
	 *         contains tuples in the form of lists. Each tuple list contains the elements at the
	 *         corresponding position from the input lists. If a function has been specified, the list
	 *         contains the results of this function for each element tuple. The length of the result
	 *         corresponds to the longest input list.
	 */
	@Label("Transpose")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static List<Object> transpose(@Mandatory Object collection, BoundFunction fun) {
		List<List<?>> rows = new ArrayList<>();
		int width = 0;
		for (Object row : asCollection(collection)) {
			List<?> values = asList(row);
			rows.add(values);
			width = Math.max(width, values.size());
		}

		List<Object> result = new ArrayList<>(width);
		for (int n = 0; n < width; n++) {
			List<Object> column = new ArrayList<>(rows.size());
			for (List<?> row : rows) {
				column.add(n < row.size() ? row.get(n) : null);
			}
			result.add(fun == null ? column : fun.applyAll(column.toArray()));
		}
		return result;
	}

	/**
	 * Sorts the <code>set</code>. The order of the sort can be reversed by the
	 * {@link #desc Comparison reversal}.
	 *
	 * <p>
	 * Texts are ordered by the rules of the current user's language: in German, "Ärzte" stands
	 * directly after "Arzt", and "apfel" before "Bank". Different texts are never equal in this
	 * order.
	 * </p>
	 *
	 * <p>
	 * The same list can therefore be sorted differently for two users. If the result of
	 * <code>sort()</code> is stored or cached, it keeps, for all users, the order in the language of
	 * the user who caused the computation. If the order must not depend on the language, e.g. for
	 * technical keys written to a file, pass a comparison function built from the <a class="tlObject"
	 * href="?page=Comparisons">comparison operators</a>, see the last example.
	 * </p>
	 *
	 * <p>
	 * <b>Simple comparison with numbers</b>
	 * </p>
	 *
	 * <pre>list(8, 10, 5, 6).sort()</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the elements [5, 6, 8, 10].
	 * </p>
	 *
	 * <p>
	 * <b>Texts in the language of the user</b>
	 * </p>
	 *
	 * <pre>list("Zoo", "Ärzte", "Arzt").sort()</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list with the elements ["Arzt", "Ärzte", "Zoo"] if the language of the user
	 * is German.
	 * </p>
	 *
	 * <p>
	 * <b>Comparison with comparison function</b>
	 * </p>
	 *
	 * <p>
	 * The operators <code>&lt;</code> and <code>&gt;</code> compare texts by their character codes.
	 * This order is the same for all users.
	 * </p>
	 *
	 * <pre>list("Zoo", "Ärzte", "Arzt")
	 *   .sort(x -&gt; y -&gt; {
	 *     if ($x &lt; $y,
	 *       -1,
	 *       if ($x &gt; $y, 1, 0));
	 *   })</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list with the elements ["Arzt", "Zoo", "Ärzte"].
	 * </p>
	 *
	 * <p>
	 * A comparison function ordering texts in the language of the user uses the
	 * {@link #compare comparative value} of the two elements.
	 * </p>
	 *
	 * @param set
	 *        A set of elements to be sorted. Type: Set.
	 * @param comparator
	 *        A comparator function that is used to sort the elements. The comparator function can be
	 *        created from an access function, see {@link #comparator Comparison function}. Type: Function.
	 *        Default: The elements are compared directly with each other, see <a class="tlObject"
	 *        href="?page=Comparisons">Comparison operators</a>. Texts are ordered in the language of the current user, and so are objects by
	 *        their labels, classifiers of an ordered enumeration by their position. For another order, a
	 *        comparison function is given. A comparison function expects two arguments <code>x</code> and
	 *        <code>y</code>. The result is a value less than, equal to, or greater than <code>0</code>, if
	 *        <code>x</code> is less than, equal to, or greater than <code>y</code>.
	 * @return The new sorted set <code>set</code>.
	 */
	@Label("Sort")
	public static SearchExpression sort(@Mandatory SearchExpression set, SearchExpression comparator) {
		return isNull(comparator) ? SearchExpressions.sort(set) : SearchExpressionFactory.sort(set, comparator);
	}

	private static boolean isNull(SearchExpression expression) {
		return expression instanceof Literal literal && literal.getValue() == null;
	}

	/**
	 * Constructs a comparison function for {@link #sort sort()} from an access function which
	 * calculates a comparison key from a list element. Sorting a list with such a comparator
	 * establishes an order of the values supplied by the access function.
	 *
	 * <p>
	 * Texts used as comparison keys are ordered in the language of the current user, as by
	 * {@link #sort sort()} without a comparison function.
	 * </p>
	 *
	 * <p>
	 * <b>Comparison function from an access function</b>
	 * </p>
	 *
	 * <pre>all(`my.module:MyType`)
	 *   .sort(comparator(x -&gt; $x.get(`my.module:MyType#name`)))</pre>
	 *
	 * <p>
	 * <b>Output:</b> List of all instances of the type <code>my.module:MyType</code> sorted by the
	 * values of the attribute <code>name</code>.
	 * </p>
	 *
	 * <p>
	 * Here, the <code>comparator()</code> function makes a comparator function out of the access
	 * function <code>x -&gt; $x.get(`my.module:MyType#name`</code>, which returns the value of the
	 * property <code>name</code> for a list element.
	 * </p>
	 *
	 * <p>
	 * <b>Equivalent to the previous example without comparator</b>
	 * </p>
	 *
	 * <pre>all(`my.module:MyType`)
	 *   .sort(x -&gt; y -&gt; {
	 *     name1 = $x.get(`my.module:MyType#name`);
	 *     name2 = $y.get(`my.module:MyType#name`);
	 *     compare($name1, $name2);
	 *   })</pre>
	 *
	 * <p>
	 * <b>output:</b> List of all instances of the type <code>my.module:MyType</code> sorted by the
	 * values of the attribute <code>name</code>.
	 * </p>
	 *
	 * <p>
	 * In the above example, the comparison function is specified directly. Here, the name property
	 * must be accessed twice, and the two values are compared with the
	 * {@link #compare comparative value} function. The operators <code>&lt;</code> and
	 * <code>&gt;</code> would order texts
	 * by their character codes instead, see <a class="tlObject" href="?page=Comparisons">comparison operators</a>.
	 * </p>
	 *
	 * @param fun
	 *        An access function that computes comparison keys from the given list elements, which can be
	 *        used for comparison. Type: Function.
	 * @return A comparison function that can be used for {@link #sort sorting} sets and lists.
	 */
	@Label("Comparison function")
	public static SearchExpression comparator(@Mandatory SearchExpression fun) {
		Object o1 = new NamedConstant("o1");
		Object o2 = new NamedConstant("o2");
		Object key = new NamedConstant("fun");
		return SearchExpressionFactory.lambda(o1, SearchExpressionFactory.lambda(o2,
			SearchExpressions.let(key, fun, SearchExpressionFactory.compare(
				SearchExpressionFactory.call(SearchExpressionFactory.var(key), SearchExpressionFactory.var(o1)),
				SearchExpressionFactory.call(SearchExpressionFactory.var(key), SearchExpressionFactory.var(o2))))));
	}

	/**
	 * Reverses the order of the elements of a list coming from the comparison function
	 * <code>cmp</code>.
	 *
	 * <p>
	 * The following applies: <code>compare(desc($cmp1), desc($cmp2))</code> =
	 * <code>-compare($cmp1,$cmp2)</code>. Care must be taken that <code>desc(....)</code> values are
	 * only compared with other <code>desc(...)</code> values of comparable content.
	 * </p>
	 *
	 * <p>
	 * Texts are in the reverse order of the current user's language, see {@link #sort Sort}.
	 * </p>
	 *
	 * <p>
	 * See also {@link #compare Comparative value}.
	 * </p>
	 *
	 * <p>
	 * <b>Sort numbers in descending order</b>
	 * </p>
	 *
	 * <pre>list(5, 8, 2, 6).sort(desc(x -&gt; y -&gt; compare($x, $y))).toString()</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the numbers [8, 6, 5, 2].
	 * </p>
	 *
	 * <p>
	 * <b>Sort texts in descending order</b>
	 * </p>
	 *
	 * <pre>list("Arzt", "Zoo", "Ärzte").sort(desc(comparator(x -&gt; $x)))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list with the elements ["Zoo", "Ärzte", "Arzt"] if the language of the user
	 * is German.
	 * </p>
	 *
	 * @param cmp
	 *        The result of a {@link #comparator Comparison function}. Type: Set.
	 * @return The result of the comparison function <code>cmp</code> in reverse order.
	 */
	@Label("Comparison reversal")
	public static SearchExpression desc(@Mandatory SearchExpression cmp) {
		return SearchExpressionFactory.desc(cmp);
	}

	/**
	 * Returns the comparison result of <code>expr1</code> and <code>expr2</code>. The comparison
	 * result is less than 0, equal to 0, greater than 0 if <code>expr1</code> is less than, equal
	 * to, or greater than <code>expr2</code>.
	 *
	 * <p>
	 * Texts are compared by the rules of the current user's language, in the same order as by
	 * {@link #sort sort()}. The result is 0 for equal texts only. The <a class="tlObject"
	 * href="?page=Comparisons">comparison operators</a> such as <code>&lt;</code>, in contrast, compare texts by their character
	 * codes. A condition that must have the same result for all users therefore uses the operators,
	 * not the sign of the comparison result.
	 * </p>
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>compare(1, 5)</pre>
	 *
	 * <p>
	 * <b>Output:</b> -1
	 * </p>
	 *
	 * <p>
	 * <b>Strings</b>
	 * </p>
	 *
	 * <pre>compare("z", "a")</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * <b>Strings in the language of the user</b>
	 * </p>
	 *
	 * <pre>compare("Ärzte", "Zoo")</pre>
	 *
	 * <p>
	 * <b>Output:</b> -1 if the language of the user is German. <code>"Ärzte" &lt; "Zoo"</code>, in
	 * contrast, is <code>false</code>, since the character code of "Ä" is greater than that of "Z".
	 * </p>
	 *
	 * <p>
	 * <b>Boolean values</b>
	 * </p>
	 *
	 * <pre>compare("true", "false")</pre>
	 *
	 * <p>
	 * <b>Output: </b>1
	 * </p>
	 *
	 * <p>
	 * <b>Lists</b>
	 * </p>
	 *
	 * <pre>compare(list(3 , 2, 1) , list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * Lists are compared element by element until one element is greater or less for a pair of
	 * elements, see <a class="tlObject" href="?page=Comparisons">Comparison operators</a>.
	 * </p>
	 *
	 * <p>
	 * <b>Sorting with a comparison value result</b>
	 * </p>
	 *
	 * <pre>list("z", "a", "f")
	 *   .sort(x -&gt; y -&gt; compare($x, $y))</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list with the elements ["a", "f", "z"].
	 * </p>
	 *
	 * <p>
	 * See the example "Comparison with comparison function" in {@link #sort Sort}.
	 * </p>
	 *
	 * @param expr1
	 *        An element to be compared with <code>expr2</code>. See <a class="tlObject"
	 *        href="?page=Comparisons">Comparison operators</a>.
	 *        Type: Number/string/boolean/business object.
	 * @param expr2
	 *        An element to be compared with <code>expr1</code>. See <a class="tlObject"
	 *        href="?page=Comparisons">Comparison operators</a>.
	 *        Type: Number/string/boolean/business object.
	 * @return Depending on result the function returns:
	 *
	 *         <ul>
	 *         <li>0 if <code>expr1</code> and <code>expr2</code> are the same size</li>
	 *         <li>a number greater than 0, if <code>expr1</code> is greater than expr2</li>
	 *         <li>a number smaller than 0, if <code>expr1</code> is smaller than <code>expr2</code></li>
	 *         </ul>
	 */
	@Label("Comparative value")
	public static SearchExpression compare(@Mandatory SearchExpression expr1, @Mandatory SearchExpression expr2) {
		return SearchExpressionFactory.compare(expr1, expr2);
	}

	/**
	 * Reduces the <code>set</code> to a single value by applying an associative combinator function
	 * <code>fun</code>.
	 *
	 * <p>
	 * The expression <code>list(v1, v2, ...., vn).reduce(i, fun)</code> corresponds to the
	 * evaluation of <code>fun(.... fun(fun(i, v1), v2)....), vn)</code>. <code>fun</code> is first
	 * applied to the elements <code>i</code> and <code>v1</code>. Then <code>fun</code> is applied
	 * to the result of these and to <code>v2</code> and so on until all elements of the set have
	 * been combined.
	 * </p>
	 *
	 * <pre>{
	 *    list = list(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
	 *    $list.reduce(0, subresult -&gt; element -&gt; $subresult + $element)
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> 55
	 * </p>
	 *
	 * <p>
	 * Adds all the numbers in the set together.
	 * </p>
	 *
	 * @param set
	 *        A set of elements to be reduced to a single one. Type: Set.
	 * @param identity
	 *        The neutral element with respect to the combinator function <code>fun</code>, which means that
	 *        <code>fun(identity, x)</code> is equal to <code>x</code> for each <code>x</code>. Type:
	 *        Number/string/boolean/business object.
	 * @param fun
	 *        The combinator function <code>fun(result, element)</code>. It computes the next intermediate
	 *        result from the result for the previous elements and the current element.
	 * @return The reduced element of <code>set</code>. Type: Number/string/boolean/business object.
	 */
	@Label("Reduction")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object reduce(@Mandatory Object set, @Mandatory Object identity,
			@Mandatory BiFunction<Object, Object, Object> fun) {
		Object result = identity;
		for (Object element : asCollection(set)) {
			result = fun.apply(result, element);
		}
		return result;
	}

	/**
	 * Creates a list by applying the function <code>fun</code> to each element of the set
	 * <code>start</code> and recursively to all its function results. The recursion ends when the
	 * function <code>null</code>, or a previous result is regenerated. Only the elements resulting
	 * from recursion depths between <code>minDepth</code> (inclusive) and <code>maxDepth</code>
	 * (exclusive) are returned in the evaluation result.
	 *
	 * <p>
	 * <b>Count up</b>
	 * </p>
	 *
	 * <pre>1.recursion(x -&gt; $x + 1, 0, 9)</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with values [1, 2, 3, 4, 5, 6, 7, 8, 9].
	 * </p>
	 *
	 * <p>
	 * Starting from 1, the function that increments a value by 1 is applied 9 times. All results are
	 * returned in the result list.
	 * </p>
	 *
	 * <p>
	 * Note: The same result can be achieved much easier and more efficiently using the expression
	 * <code>count(1, 10)</code>, see {@link #count Count}.
	 * </p>
	 *
	 * <p>
	 * <b>Paths</b>
	 * </p>
	 *
	 * <pre>$x.recursion(node -&gt; $node.get(`my:Type#parent`), 1)</pre>
	 *
	 * <p>
	 * <b>Output:</b> The path starting from an element in the variable <code>x</code> to the root of
	 * a tree along the parent attribute <code>my:Type#parent</code>.
	 * </p>
	 *
	 * <p>
	 * The path starts with the direct parent of <code>x</code>. The value of <code>x</code> is not
	 * itself included in the path because the minimum depth (number of function applications) is set
	 * to <code>1</code>.
	 * </p>
	 *
	 * @param start
	 *        The start value, or the start values of the recursion if specified in a set. Type:
	 *        number/string/boolean/business object/set.
	 * @param fun
	 *        A function to be executed recursively on <code>start</code> and the resulting results. Type:
	 *        Function.
	 * @param minDepth
	 *        The minimum recursion depth (inclusive). Type: Number.
	 * @param maxDepth
	 *        The maximum recursion depth (exclusive). Type: Number.
	 * @return A set consisting of <code>start</code> and all function results from a minimum to a maximum
	 *         recursion depth.
	 */
	@Label("Recursion")
	public static SearchExpression recursion(@Mandatory SearchExpression start, @Mandatory SearchExpression fun,
			@IntDefault(0) SearchExpression minDepth, @IntDefault(-1) SearchExpression maxDepth) {
		return SearchExpressionFactory.recursion(start, fun, minDepth, maxDepth);
	}

	/**
	 * Traverses and optionally transforms a graph.
	 *
	 * <pre>$root.traverse(
	 *     descend: node -&gt; parent -&gt; lastResult -&gt; { ... },
	 *     mapping: node -&gt; parent -&gt; lastResult -&gt; { ... },
	 *     compose: result -&gt; childResults -&gt; node -&gt; parent -&gt; { ... }
	 * )</pre>
	 *
	 * <p>
	 * The traversal takes place in the following order:
	 * </p>
	 *
	 * <ol>
	 * <li>The root node is visited by applying the function <code>mapping</code> to it. The result
	 * of the visit is used in step 4.</li>
	 * <li>The next nodes to be visited are calculated by applying the function <code>descend</code>
	 * to the current node.</li>
	 * <li>All subsequent nodes are processed recursively in the same way.</li>
	 * <li>When the recursion returns, the optional function <code>compose</code> is applied to the
	 * results generated for the current node and all its child nodes. The result of
	 * <code>compose</code> returns the final result of <code>traverse</code>. If no function
	 * <code>compose</code> is specified, the result of <code>traverse</code> is the result generated
	 * by the <code>mapping</code> function for the root node.</li>
	 * </ol>
	 *
	 * @param root
	 *        The traversal of the graph starts with this object. Type: Any object.
	 * @param descend
	 *        The descent in the graph is specified by the function <code>descend</code>, which calculates
	 *        the next nodes to be visited after the current node. The function <code>descend</code> accepts
	 *        the current node and optionally the parent node as well as the last result of the visit
	 *        (<code>lastResult</code>). The last result is the return of the <code>mapping</code> function
	 *        if a node is found more than once (otherwise <code>null</code>). The argument
	 *        <code>lastResult</code> can be used to stop the visit to prevent endless recursion when
	 *        traversing a cyclic graph (or to shorten the visit when traversing a directed acyclic graph).
	 * @param mapping
	 *        The mapping generates the result of the visit to a node. If <code>traverse</code> is used in a
	 *        transaction, an operation can be performed on a node here; if <code>mapping</code> is not
	 *        specified, the result of the visit is the visited node itself.
	 * @param compose
	 *        The function generates the final result of <code>traverse</code> after the mapping result of a
	 *        node and its children is available. If <code>compose</code> is not specified, the result of
	 *        the transformation operation is the result of the mapping function applied to the root node.
	 *
	 *        <p>
	 *        The parameters of <code>compose</code> are
	 *        </p>
	 *
	 *        <ul>
	 *        <li><code>result</code>: The result generated by the <code>mapping</code> function for the
	 *        current node.</li>
	 *        <li><code>childResults</code>A list of the results generated for each visited child of the
	 *        current node.</li>
	 *        <li><code>node</code> The current node.</li>
	 *        <li><code>parent</code> The parent node of the current node.</li>
	 *        </ul>
	 * @return The result of <code>compose</code>, or that of <code>mapping</code> without
	 *         <code>compose</code>, for the root node.
	 */
	@Label("Graph traversal")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Object traverse(@Mandatory Object root, @Mandatory BoundFunction descend, BoundFunction mapping,
			BoundFunction compose) {
		return root == null ? null : new Traversal(mapping, descend, compose).descend(null, root);
	}

	private static final class Traversal {
		private final BoundFunction _mapping;

		private final BoundFunction _descend;

		private final BoundFunction _compose;

		private final Map<Object, Object> _resultByInput = new HashMap<>();

		Traversal(BoundFunction mapping, BoundFunction descend, BoundFunction compose) {
			_mapping = mapping;
			_descend = descend;
			_compose = compose;
		}

		Object descend(Object parent, Object node) {
			Object lastResult = _resultByInput.get(node);
			Object result = _mapping == null ? node : _mapping.applyAll(node, parent, lastResult);
			Collection<?> children = asCollection(_descend.applyAll(node, parent, lastResult));
			_resultByInput.put(node, result);

			List<Object> childResults = new ArrayList<>();
			for (Object child : children) {
				childResults.add(descend(node, child));
			}
			return _compose == null ? result : _compose.applyAll(result, childResults, node, parent);
		}
	}

}
