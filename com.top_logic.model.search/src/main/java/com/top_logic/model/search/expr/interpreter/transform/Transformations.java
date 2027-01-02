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

	/**
	 * Maximum number of nodes of a condition after replacing each <code>if</code> with boolean branches.
	 * 
	 * <p>
	 * The replacement of an <code>if</code> uses its condition twice. With an <code>if</code> in the
	 * condition of another one, each additional level doubles the size. In a condition that would become
	 * larger, no <code>if</code> is replaced. Its value is the same, but the database cannot evaluate
	 * the <code>if</code>.
	 * </p>
	 * 
	 * <p>
	 * A comparison has about five nodes, and one or two parameters in the SQL statement. A database
	 * accepts a limited number of them, e.g. 2100.
	 * </p>
	 */
	public static final int MAX_SIMPLIFIED_SIZE = 5_000;

	/**
	 * Whether an <code>if</code> is replaced in the condition being transformed.
	 */
	private boolean _replaceIf;

	private Transformations() {
		// Created by simplify(...).
	}

	/**
	 * Simplifies the given expression.
	 * 
	 * @param expr
	 *        An expression without side effects.
	 * @return An expression with the same result. The given expression, if no rule matches.
	 */
	public static SearchExpression simplify(SearchExpression expr) {
		return new Transformations().transform(expr);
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

		boolean outer = _replaceIf;
		_replaceIf = sizeWithoutIf(expr) <= MAX_SIMPLIFIED_SIZE;
		SearchExpression result = transformNode(expr, true);
		_replaceIf = outer;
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

			// A condition with boolean branches. An `or` returns the value of its first operand, if it
			// counts as true. Therefore, this operand must be a boolean.
			case IfElse(var condition, var b1, var b2) when _replaceIf && isBoolean(b1) && isBoolean(b2) ->
				or(isLiteral(b1, true) ? toBoolean(condition) : and(condition, b1), and(not(condition), b2));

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
			case Not(Not(var b)) when hasBooleanValue(b) -> b;

			// A negation is moved to the operands.
			case Not(And(var b1, var b2)) -> or(not(b1), not(b2));
			case Not(Or(var b1, var b2)) -> and(not(b1), not(b2));

			default -> expr;
		};
	}

	/**
	 * The approximate number of nodes of the given expression after replacing each <code>if</code> with
	 * boolean branches.
	 */
	private static long sizeWithoutIf(SearchExpression expr) {
		if (expr instanceof IfElse(var condition, var b1, var b2) && isConditionNode(expr)) {
			return limited(4 + 2 * sizeWithoutIf(condition) + sizeWithoutIf(b1) + sizeWithoutIf(b2));
		}
		long result = 1;
		for (SearchExpression part : expr.parts()) {
			result = limited(result + sizeWithoutIf(part));
		}
		return result;
	}

	/** Prevents an overflow. */
	private static long limited(long size) {
		return Math.min(size, MAX_SIMPLIFIED_SIZE + 1);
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

	private static SearchExpression toBoolean(SearchExpression expr) {
		return hasBooleanValue(expr) ? expr : not(not(expr));
	}

	/**
	 * Whether the value of the given expression is <code>true</code> or <code>false</code>.
	 * 
	 * @implNote The value of an <code>or</code> is the value of one of its operands.
	 */
	private static boolean hasBooleanValue(SearchExpression expr) {
		return expr instanceof Or(var left, var right) ? hasBooleanValue(left) && hasBooleanValue(right)
			: isBoolean(expr);
	}

	/**
	 * Whether the given expression is a condition.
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
