/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter.transform;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;
import static com.top_logic.model.search.expr.interpreter.CollectionValues.*;

import java.util.Collections;

import com.top_logic.model.search.expr.All;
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
 * <p>
 * In the same way, a rule only replaces a set by a list, or a collection by <code>null</code> or a
 * single value, where only the elements are used: in the operands of a union and an intersection, and
 * in the base of a filter.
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

	/**
	 * What an expression uses of the value of one of its parts. A rule may change everything else.
	 */
	private enum Use {

		/** The value itself. */
		VALUE,

		/** Whether the value is {@link SearchExpression#isTrue(Object) equivalent to true}. */
		DECISION,

		/**
		 * The elements of the {@link SearchExpression#asCollection(Object) collection}, but not its kind:
		 * a list, a set, a single value, or <code>null</code> for no element.
		 */
		ELEMENTS,

		/** As {@link #ELEMENTS}, where duplicates are dropped. */
		DISTINCT_ELEMENTS;

	}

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
		return new Transformations().transform(expr, Use.VALUE);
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
		return function.withBody(new Transformations().transform(function.body(), Use.DECISION));
	}

	private SearchExpression transform(SearchExpression expr, Use use) {
		SearchExpression result = expr;
		while (true) {
			SearchExpression before = result;
			result = transformOnce(before, false, use);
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
	 * @param use
	 *        What is used of the value of the given expression.
	 * 
	 * @implNote The parts of a node created by a rule are not visited before the next pass: which of
	 *           several matching rules is applied first, decides about the form of the result.
	 */
	private SearchExpression transformOnce(SearchExpression expr, boolean inCondition, Use use) {
		if (expr instanceof KBQuery) {
			// A compiled query stays as it is.
			return expr;
		}
		boolean isCondition = isConditionNode(expr);
		if (!isCondition || inCondition) {
			return transformNode(expr, isCondition, use);
		}

		boolean outer = _replaceIf;
		_replaceIf = sizeWithoutIf(expr) <= MAX_SIMPLIFIED_SIZE;
		SearchExpression result = transformNode(expr, true, use);
		_replaceIf = outer;
		return result;
	}

	private SearchExpression transformNode(SearchExpression expr, boolean isCondition, Use use) {
		SearchExpression result = transformParts(expr, isCondition, use);
		while (true) {
			SearchExpression before = result;
			result = applyRule(before, use);
			if (result == before) {
				return result;
			}
		}
	}

	private SearchExpression transformParts(SearchExpression expr, boolean isCondition, Use use) {
		switch (expr) {
			case And and:
				return and.mapParts(part -> transformOnce(part, isCondition, Use.DECISION));
			case Not not:
				return not.mapParts(part -> transformOnce(part, isCondition, Use.DECISION));
			case Or or: {
				// The value of an operand also decides, whether it is the result.
				Use operandUse = use == Use.DECISION ? use : Use.VALUE;
				return or.mapParts(part -> transformOnce(part, isCondition, operandUse));
			}
			case IfElse(var condition, var s1, var s2): {
				SearchExpression newCondition = transformOnce(condition, isCondition, Use.DECISION);
				SearchExpression new1 = transformOnce(s1, isCondition, use);
				SearchExpression new2 = transformOnce(s2, isCondition, use);
				return newCondition == condition && new1 == s1 && new2 == s2 ? expr : ifElse(newCondition, new1, new2);
			}
			case Filter(var base, var function): {
				// A duplicate in the base is also one in the result.
				Use baseUse = use == Use.DECISION || use == Use.DISTINCT_ELEMENTS ? Use.DISTINCT_ELEMENTS : Use.ELEMENTS;
				SearchExpression newBase = transformOnce(base, false, baseUse);
				SearchExpression newFunction = function instanceof Lambda lambda
					? lambda.withBody(transformOnce(lambda.body(), false, Use.DECISION))
					: transformOnce(function, false, Use.VALUE);
				return newBase == base && newFunction == function ? expr : filter(newBase, newFunction);
			}
			case Union union:
				return union.mapParts(part -> transformOnce(part, false, Use.DISTINCT_ELEMENTS));
			case Intersection intersection:
				return intersection.mapParts(part -> transformOnce(part, false, Use.DISTINCT_ELEMENTS));
			default:
				return expr.mapParts(part -> transformOnce(part, isCondition, Use.VALUE));
		}
	}

	/**
	 * Applies the first matching rule to the given node.
	 * 
	 * @param use
	 *        See {@link #transformOnce(SearchExpression, boolean, Use)}.
	 * @return The given node, if no rule matches.
	 */
	private SearchExpression applyRule(SearchExpression expr, Use use) {
		return switch (expr) {
			// The empty collection in set operations.
			case Union(var s1, var s2) when isEmptyCollection(s1) && isEmptyCollection(s2) -> literal(Collections.emptySet());
			case Union(var s, var empty) when isEmptyCollection(empty) && isReplaceable(union(s, empty), s, use) -> s;
			case Union(var empty, var s) when isEmptyCollection(empty) && isReplaceable(union(empty, s), s, use) -> s;
			case Intersection(var s1, var s2) when isEmptyCollection(s1) || isEmptyCollection(s2) -> literal(Collections.emptySet());

			// Filters with a known result.
			case Filter(var s, var f) when isAlways(f, true) && isReplaceable(expr, s, use) -> s;
			case Filter(var s, var f) when isAlways(f, false) || isEmptyCollection(s) -> literal(Collections.emptyList());

			// A filter of a union is the union of the filters. This lets the database evaluate the filters
			// of the queries in the union.
			case Filter(Union(var s1, var s2), var f) when !isAlways(f, true) && (hasQuery(s1) || hasQuery(s2)) -> {
				SearchExpression union = union(filter(s1, f), filter(s2, f));
				yield use == Use.VALUE ? asList(union) : union;
			}

			// Conditions with a known result.
			case IfElse(var condition, var s1, var s2) when isLiteral(condition, true) -> s1;
			case IfElse(var condition, var s1, var s2) when isLiteral(condition, false) -> s2;

			// A condition with boolean branches. An `or` returns the value of its first operand, if it
			// counts as true.
			case IfElse(var condition, var b1, var b2) when _replaceIf
				&& isCondition(b1, use) && isCondition(b2, use) ->
				or(isLiteral(b1, true) ? decision(condition, use) : and(condition, b1),
					and(not(condition), b2));

			case And(var left, var right) when isLiteral(left, false) -> left;
			case And(var left, var right) when isLiteral(right, false) -> right;
			case And(var left, var right) when isLiteral(left, true) -> decision(right, use);
			case And(var left, var right) when isLiteral(right, true) -> decision(left, use);

			case Or(var left, var right) when isLiteral(left, false) -> right;
			case Or(var left, var right) when isLiteral(right, false) && (use == Use.DECISION || hasBooleanValue(left)) ->
				left;
			case Or(var left, var right) when isLiteral(left, true) -> left;
			case Or(var left, var right) when isLiteral(right, true) && (use == Use.DECISION || hasBooleanValue(left)) ->
				right;

			case Not(Literal(Boolean value)) -> literal(Boolean.valueOf(!value.booleanValue()));

			// Around another value, two negations convert it to a boolean.
			case Not(Not(var b)) when isCondition(b, use) -> b;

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

	/**
	 * Whether a {@link Union} or {@link Filter} that only changes the kind of collection can be replaced
	 * by its operand.
	 * 
	 * @param expr
	 *        The union with an empty collection, or the filter that accepts all elements.
	 * @param operand
	 *        The operand delivering the elements.
	 * @param use
	 *        What is used of the value of the given expression.
	 */
	private static boolean isReplaceable(SearchExpression expr, SearchExpression operand, Use use) {
		boolean toSet = expr instanceof Union;
		return switch (use) {
			case VALUE -> toSet ? isSet(operand) : isList(operand);
			// A single value may count as false, but not the collection containing it.
			case DECISION -> isCollection(operand);
			case ELEMENTS -> !toSet || isDistinct(operand);
			case DISTINCT_ELEMENTS -> true;
		};
	}

	/**
	 * Whether a filter of the given expression can be evaluated by the database at least in parts.
	 */
	private static boolean hasQuery(SearchExpression expr) {
		return switch (expr) {
			case All all -> true;
			case KBQuery query -> true;
			case Filter(var base, var function) -> hasQuery(base);
			case Union(var s1, var s2) -> hasQuery(s1) || hasQuery(s2);
			default -> false;
		};
	}

	private static boolean isLiteral(SearchExpression expr, boolean expected) {
		return expr instanceof Literal(var value) && Boolean.valueOf(expected).equals(value);
	}

	/**
	 * Whether the given expression can be replaced by another one with the same decision.
	 */
	private static boolean isCondition(SearchExpression expr, Use use) {
		return use == Use.DECISION ? isBoolean(expr) : hasBooleanValue(expr);
	}

	/**
	 * An expression that is <code>true</code>, if the value of the given expression is equivalent to
	 * <code>true</code>, and <code>false</code> otherwise. The given expression, if it is a condition.
	 */
	private static SearchExpression decision(SearchExpression expr, Use use) {
		return isCondition(expr, use) ? expr : not(not(expr));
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
