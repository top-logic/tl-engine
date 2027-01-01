/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter.transform;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.Collections;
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

	private final boolean _distributeLeftAnd;

	private boolean _leftAndDistributed;

	private Transformations(boolean distributeLeftAnd) {
		_distributeLeftAnd = distributeLeftAnd;
	}

	/**
	 * Simplifies the given expression.
	 * 
	 * @param expr
	 *        An expression without side effects.
	 * @return An expression with the same result. The given expression, if no rule matches.
	 */
	public static SearchExpression simplify(SearchExpression expr) {
		return new Transformations(false).transform(expr);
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
		Transformations transformations = new Transformations(true);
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
		if (expr instanceof KBQuery) {
			// A compiled query stays as it is.
			return expr;
		}
		SearchExpression result = expr.mapParts(this::transformOnce);
		while (true) {
			SearchExpression before = result;
			result = applyRule(before);
			if (result == before) {
				return result;
			}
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
				or(and(condition, b1), and(not(condition), b2));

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
			case Or(var b1, And(var b2, var b3)) -> and(or(b1, b2), or(b1, b3));
			case Or(And(var b1, var b2), var b3) when _distributeLeftAnd -> {
				_leftAndDistributed = true;
				yield and(or(b1, b3), or(b2, b3));
			}

			default -> expr;
		};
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
