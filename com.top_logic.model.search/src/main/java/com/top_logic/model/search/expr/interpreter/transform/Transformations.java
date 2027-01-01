/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter.transform;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.BooleanExpression;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.IfElse;
import com.top_logic.model.search.expr.Intersection;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.Not;
import com.top_logic.model.search.expr.Or;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.Union;

/**
 * Structural simplifications of a side effect free expression.
 * 
 * <p>
 * The rules are applied to all nodes from the leaves to the root, over and over again, until none
 * of them matches.
 * </p>
 * 
 * <p>
 * Each rule of {@link #simplify(SearchExpression)} keeps the evaluation order of <code>and</code>
 * and <code>or</code>: it evaluates no operand the original expression would not evaluate. An
 * expression that applies the access rights of the current user may throw the
 * {@link com.top_logic.model.search.expr.ReadDenied} signal on any read, so evaluating an
 * additional operand could change its result.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class Transformations {

	/**
	 * Maximum number of nodes of a condition created by {@link #simplify(SearchExpression)}.
	 * 
	 * <p>
	 * Some rules use a part of the condition twice: they move an <code>and</code> out of an
	 * <code>or</code>, or replace an <code>if</code> with boolean branches. Applied repeatedly, they
	 * double the condition again and again: for {@code (a1 and b1) or (a2 and b2) or ...}, each additional
	 * group doubles the number of comparisons. These rules are not applied to a condition that would
	 * become larger than this limit. Its value is the same without them, but a filter using it may have
	 * a smaller part that is evaluated by the database.
	 * </p>
	 * 
	 * @see #MAX_DISTRIBUTED_SIZE
	 */
	public static final int MAX_SIMPLIFIED_SIZE = 600_000;

	/**
	 * Maximum number of nodes of a condition created by {@link #distribute(SearchExpression)}.
	 * 
	 * <p>
	 * The limit is smaller than {@link #MAX_SIMPLIFIED_SIZE}, since the result is analyzed for parts that
	 * can be evaluated by the database.
	 * </p>
	 */
	public static final int MAX_DISTRIBUTED_SIZE = 200_000;

	private final boolean _distributeLeftAnd;

	private final int _maxSize;

	private boolean _leftAndDistributed;

	/**
	 * Whether the rules that use a part twice are applied in the condition being transformed,
	 * <code>null</code> outside of a condition.
	 */
	private Boolean _duplicating;

	/** Results of {@link #mayDuplicate(SearchExpression)} by the identity of the condition. */
	private final Map<SearchExpression, Boolean> _mayDuplicate = new IdentityHashMap<>();

	/**
	 * Number of nodes of the condition {@link #mayDuplicate(SearchExpression)} is testing, <code>0</code>
	 * outside of a test.
	 */
	private long _testedSize;

	private Transformations(boolean distributeLeftAnd, int maxSize) {
		_distributeLeftAnd = distributeLeftAnd;
		_maxSize = maxSize;
	}

	/**
	 * Simplifies the given expression.
	 * 
	 * @param expr
	 *        An expression without side effects.
	 * @return An expression with the same result. The given expression, if no rule matches.
	 */
	public static SearchExpression simplify(SearchExpression expr) {
		return new Transformations(false, MAX_SIMPLIFIED_SIZE).transform(expr);
	}

	/**
	 * Simplifies the given expression, and rewrites {@code (b1 and b2) or b3} to
	 * {@code (b1 or b3) and (b2 or b3)} in addition.
	 * 
	 * <p>
	 * The result does not keep the evaluation order of the given expression: for
	 * {@code b1 == false} and {@code b3 == true}, the original never evaluates {@code b2}, the
	 * rewritten expression does.
	 * </p>
	 * 
	 * @param expr
	 *        An expression without side effects.
	 * @return The rewritten expression, <code>null</code>, if it contains no {@code (b1 and b2) or b3}.
	 */
	public static SearchExpression distribute(SearchExpression expr) {
		Transformations transformations = new Transformations(true, MAX_DISTRIBUTED_SIZE);
		SearchExpression result = transformations.transform(expr);
		return transformations._leftAndDistributed ? result : null;
	}

	private SearchExpression transform(SearchExpression expr) {
		SearchExpression result = expr;
		while (true) {
			SearchExpression before = result;
			result = transformOnce(before);
			if (result == before) {
				return result;
			}
		}
	}

	/**
	 * Visits each node of the given expression once.
	 * 
	 * @implNote The parts of a node created by a rule are not visited before the next pass: which of
	 *           several matching rules is applied first, decides about the form of the result.
	 */
	private SearchExpression transformOnce(SearchExpression expr) {
		return transformOnce(expr, false);
	}

	/**
	 * @param inCondition
	 *        Whether the given expression is an operand of a {@link #isConditionNode(SearchExpression)
	 *        condition}.
	 */
	private SearchExpression transformOnce(SearchExpression expr, boolean inCondition) {
		if (expr instanceof KBQuery) {
			// A compiled query stays as it is.
			return expr;
		}
		boolean isCondition = isConditionNode(expr);
		if (!isCondition || inCondition) {
			return transformNode(expr, isCondition);
		}

		boolean mayDuplicate = mayDuplicate(expr);
		Boolean outer = _duplicating;
		_duplicating = mayDuplicate;
		SearchExpression result = transformNode(expr, true);
		_duplicating = outer;
		// The next pass continues with the same decision.
		_mayDuplicate.put(result, mayDuplicate);
		return result;
	}

	private SearchExpression transformNode(SearchExpression expr, boolean isCondition) {
		SearchExpression result = expr.mapParts(part -> transformOnce(part, isCondition));
		while (true) {
			SearchExpression before = result;
			result = applyRule(before);
			if (result == before) {
				return result;
			}
		}
	}

	/**
	 * Whether the given condition stays within the size limit, if the rules that use a part twice are
	 * applied until none of them matches.
	 */
	private boolean mayDuplicate(SearchExpression condition) {
		Boolean known = _mayDuplicate.get(condition);
		if (known != null) {
			return known;
		}
		boolean result = testDuplication(condition);
		_mayDuplicate.put(condition, result);
		return result;
	}

	private boolean testDuplication(SearchExpression condition) {
		Boolean outerDuplicating = _duplicating;
		long outerSize = _testedSize;
		boolean leftAndDistributed = _leftAndDistributed;
		try {
			_duplicating = true;
			SearchExpression result = condition;
			while (true) {
				SearchExpression before = result;
				_testedSize = size(before);
				if (_testedSize > _maxSize) {
					return false;
				}
				result = transformNode(before, true);
				if (_testedSize > _maxSize) {
					return false;
				}
				if (result == before) {
					return true;
				}
			}
		} finally {
			_duplicating = outerDuplicating;
			_testedSize = outerSize;
			_leftAndDistributed = leftAndDistributed;
		}
	}

	/**
	 * Applies the first matching rule to the given node.
	 * 
	 * @return The given node, if no rule matches.
	 */
	private SearchExpression applyRule(SearchExpression expr) {
		return switch (expr) {
			// The empty set in set operations.
			case Union(var s, var empty) when isEmptySet(empty) -> s;
			case Union(var empty, var s) when isEmptySet(empty) -> s;
			case Intersection(var s, var empty) when isEmptySet(empty) -> empty;
			case Intersection(var empty, var s) when isEmptySet(empty) -> empty;

			// Filters with a known result.
			case Filter(var s, Lambda f) when isLiteral(f.body(), true) -> s;
			case Filter(var s, Lambda f) when isLiteral(f.body(), false) -> literal(Collections.emptySet());
			case Filter(var empty, var f) when isEmptySet(empty) -> empty;

			// A filter of a union is the union of the filters.
			case Filter(Union(var s1, var s2), var f) -> union(filter(s1, f), filter(s2, f));

			// Conditions with a known result.
			case IfElse(var condition, var s1, var s2) when isLiteral(condition, true) -> s1;
			case IfElse(var condition, var s1, var s2) when isLiteral(condition, false) -> s2;

			// A condition with boolean branches.
			case IfElse(var condition, var b1, var b2) when isBoolean(b1) && isBoolean(b2) ->
				duplicate(expr, or(and(condition, b1), and(not(condition), b2)));

			case And(var left, var right) when isLiteral(left, false) -> left;
			case And(var left, var right) when isLiteral(right, false) -> right;
			case And(var left, var right) when isLiteral(left, true) -> right;
			case And(var left, var right) when isLiteral(right, true) -> left;

			case Or(var left, var right) when isLiteral(left, false) -> right;
			case Or(var left, var right) when isLiteral(right, false) -> left;
			case Or(var left, var right) when isLiteral(left, true) -> left;
			case Or(var left, var right) when isLiteral(right, true) -> right;

			case Not(Literal(Boolean value)) -> literal(Boolean.valueOf(!value.booleanValue()));

			// Around another value, two negations convert it to a boolean.
			case Not(Not(var b)) when isBoolean(b) -> b;

			// A negation is moved to the operands.
			case Not(And(var b1, var b2)) -> or(not(b1), not(b2));
			case Not(Or(var b1, var b2)) -> and(not(b1), not(b2));

			// The conjunction is moved to the outside.
			case Or(var b1, And(var b2, var b3)) -> duplicate(expr, and(or(b1, b2), or(b1, b3)));
			case Or(And(var b1, var b2), var b3) when _distributeLeftAnd -> {
				SearchExpression result = duplicate(expr, and(or(b1, b3), or(b2, b3)));
				if (result != expr) {
					_leftAndDistributed = true;
				}
				yield result;
			}

			default -> expr;
		};
	}

	/**
	 * The given replacement of a node that uses a part of the node twice, or the node itself, if the
	 * condition would become too large.
	 */
	private SearchExpression duplicate(SearchExpression node, SearchExpression replacement) {
		boolean duplicating = _duplicating == null ? mayDuplicate(node) : _duplicating;
		if (!duplicating) {
			return node;
		}
		if (_testedSize > 0) {
			if (_testedSize > _maxSize) {
				// The test has failed already.
				return node;
			}
			_testedSize += size(replacement) - size(node);
		}
		return replacement;
	}

	/** The number of nodes of the given expression. */
	private static long size(SearchExpression expr) {
		long result = 1;
		for (SearchExpression part : expr.parts()) {
			result += size(part);
		}
		return result;
	}

	/**
	 * Whether the given expression combines conditions. Together with the directly nested ones, it is the
	 * condition whose size is limited.
	 * 
	 * @implNote An <code>if</code> is recognized before its branches are rewritten. Otherwise, each level
	 *           of nested <code>if</code>s would be tested on its own.
	 */
	private static boolean isConditionNode(SearchExpression expr) {
		return switch (expr) {
			case And and -> true;
			case Or or -> true;
			case Not not -> true;
			case IfElse(var condition, var b1, var b2) -> isCondition(b1) && isCondition(b2);
			default -> false;
		};
	}

	private static boolean isCondition(SearchExpression expr) {
		return isBoolean(expr) || isConditionNode(expr);
	}

	private static boolean isEmptySet(SearchExpression expr) {
		return expr instanceof Literal(var value) && value instanceof Set<?> set && set.isEmpty();
	}

	private static boolean isLiteral(SearchExpression expr, boolean expected) {
		return expr instanceof Literal(var value) && Boolean.valueOf(expected).equals(value);
	}

	/**
	 * Whether the value of the given expression is known to be a boolean.
	 * 
	 * @implNote The value of a {@link CompareOp} is <code>null</code>, if one of the compared values is
	 *           <code>null</code>.
	 */
	private static boolean isBoolean(SearchExpression expr) {
		return switch (expr) {
			case Literal(var value) -> value instanceof Boolean;
			case CompareOp comparison -> false;
			default -> expr instanceof BooleanExpression;
		};
	}

}
