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
import com.top_logic.model.search.expr.Compare;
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
 * <p>
 * Some rules only keep, whether the value of an expression is
 * {@link SearchExpression#isTrue(Object) equivalent to true}. They are applied, where nothing else of
 * the value is used: in the operands of <code>and</code> and <code>not</code>, the condition of an
 * <code>if</code>, and the function of a filter. Anywhere else, they are only applied, if the values
 * are known to be <code>true</code> or <code>false</code>.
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
		return new Transformations().transform(expr, false);
	}

	/**
	 * Simplifies the function of a filter.
	 * 
	 * @param function
	 *        A function without side effects, whose result is only used to decide, whether it is
	 *        {@link SearchExpression#isTrue(Object) equivalent to true}.
	 * @return A function with the same decision. The given function, if no rule matches.
	 */
	public static Lambda simplifyPredicate(Lambda function) {
		return function.withBody(new Transformations().transform(function.body(), true));
	}

	private SearchExpression transform(SearchExpression expr, boolean onlyDecision) {
		SearchExpression result = expr;
		while (true) {
			SearchExpression before = result;
			result = transformOnce(before, false, onlyDecision);
			if (result == before) {
				return result;
			}
		}
	}

	/**
	 * Visits each node of the given expression once.
	 * 
	 * @param inCondition
	 *        Whether the given expression is an operand of a {@link #isConditionNode(SearchExpression)
	 *        condition}.
	 * @param onlyDecision
	 *        Whether it is only used, whether the value of the given expression is
	 *        {@link SearchExpression#isTrue(Object) equivalent to true}.
	 * 
	 * @implNote The parts of a node created by a rule are not visited before the next pass: which of
	 *           several matching rules is applied first, decides about the form of the result.
	 */
	private SearchExpression transformOnce(SearchExpression expr, boolean inCondition, boolean onlyDecision) {
		if (expr instanceof KBQuery) {
			// A compiled query stays as it is.
			return expr;
		}
		boolean isCondition = isConditionNode(expr);
		if (!isCondition || inCondition) {
			return transformNode(expr, isCondition, onlyDecision);
		}

		boolean outer = _replaceIf;
		_replaceIf = sizeWithoutIf(expr) <= MAX_SIMPLIFIED_SIZE;
		SearchExpression result = transformNode(expr, true, onlyDecision);
		_replaceIf = outer;
		return result;
	}

	private SearchExpression transformNode(SearchExpression expr, boolean isCondition, boolean onlyDecision) {
		SearchExpression result = transformParts(expr, isCondition, onlyDecision);
		while (true) {
			SearchExpression before = result;
			result = applyRule(before, onlyDecision);
			if (result == before) {
				return result;
			}
		}
	}

	private SearchExpression transformParts(SearchExpression expr, boolean isCondition, boolean onlyDecision) {
		switch (expr) {
			case And and:
				return and.mapParts(part -> transformOnce(part, isCondition, true));
			case Not not:
				return not.mapParts(part -> transformOnce(part, isCondition, true));
			case Or or:
				return or.mapParts(part -> transformOnce(part, isCondition, onlyDecision));
			case IfElse(var condition, var s1, var s2): {
				SearchExpression newCondition = transformOnce(condition, isCondition, true);
				SearchExpression new1 = transformOnce(s1, isCondition, onlyDecision);
				SearchExpression new2 = transformOnce(s2, isCondition, onlyDecision);
				return newCondition == condition && new1 == s1 && new2 == s2 ? expr : ifElse(newCondition, new1, new2);
			}
			case Filter(var base, Lambda function): {
				SearchExpression newBase = transformOnce(base, false, false);
				Lambda newFunction = function.withBody(transformOnce(function.body(), false, true));
				return newBase == base && newFunction == function ? expr : filter(newBase, newFunction);
			}
			default:
				return expr.mapParts(part -> transformOnce(part, isCondition, false));
		}
	}

	/**
	 * Applies the first matching rule to the given node.
	 * 
	 * @param onlyDecision
	 *        See {@link #transformOnce(SearchExpression, boolean, boolean)}.
	 * @return The given node, if no rule matches.
	 */
	private SearchExpression applyRule(SearchExpression expr, boolean onlyDecision) {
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
			// counts as true.
			case IfElse(var condition, var b1, var b2) when _replaceIf
				&& isCondition(b1, onlyDecision) && isCondition(b2, onlyDecision) ->
				or(isLiteral(b1, true) ? decision(condition, onlyDecision) : and(condition, b1),
					and(not(condition), b2));

			case And(var left, var right) when isLiteral(left, false) -> left;
			case And(var left, var right) when isLiteral(right, false) -> right;
			case And(var left, var right) when isLiteral(left, true) -> decision(right, onlyDecision);
			case And(var left, var right) when isLiteral(right, true) -> decision(left, onlyDecision);

			case Or(var left, var right) when isLiteral(left, false) -> right;
			case Or(var left, var right) when isLiteral(right, false) && (onlyDecision || hasBooleanValue(left)) ->
				left;
			case Or(var left, var right) when isLiteral(left, true) -> left;
			case Or(var left, var right) when isLiteral(right, true) && (onlyDecision || hasBooleanValue(left)) ->
				right;

			case Not(Literal(Boolean value)) -> literal(Boolean.valueOf(!value.booleanValue()));

			// Around another value, two negations convert it to a boolean.
			case Not(Not(var b)) when isCondition(b, onlyDecision) -> b;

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

	/**
	 * Whether the given expression can be replaced by another one with the same decision.
	 */
	private static boolean isCondition(SearchExpression expr, boolean onlyDecision) {
		return onlyDecision ? isBoolean(expr) : hasBooleanValue(expr);
	}

	/**
	 * An expression that is <code>true</code>, if the value of the given expression is equivalent to
	 * <code>true</code>, and <code>false</code> otherwise. The given expression, if it is a condition.
	 */
	private static SearchExpression decision(SearchExpression expr, boolean onlyDecision) {
		return isCondition(expr, onlyDecision) ? expr : not(not(expr));
	}

	/**
	 * Whether the value of the given expression is <code>true</code> or <code>false</code>.
	 * 
	 * @implNote The value of an <code>or</code> is the value of one of its operands, that of a
	 *           {@link Compare} is a number, and that of a {@link CompareOp} is <code>null</code>, if
	 *           one of the compared values is <code>null</code>.
	 */
	private static boolean hasBooleanValue(SearchExpression expr) {
		return switch (expr) {
			case Or(var left, var right) -> hasBooleanValue(left) && hasBooleanValue(right);
			case Compare comparison -> false;
			case CompareOp comparison -> false;
			default -> isBoolean(expr);
		};
	}

	/**
	 * Whether the given expression is a condition.
	 */
	private static boolean isBoolean(SearchExpression expr) {
		return switch (expr) {
			case Literal(var value) -> value instanceof Boolean;
			default -> expr instanceof BooleanExpression;
		};
	}

}
