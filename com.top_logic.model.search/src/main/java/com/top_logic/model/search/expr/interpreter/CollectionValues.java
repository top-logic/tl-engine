/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Flatten;
import com.top_logic.model.search.expr.Foreach;
import com.top_logic.model.search.expr.Intersection;
import com.top_logic.model.search.expr.IsEqual;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.ListExpr;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.Union;

/**
 * What is known about the kind of collection an expression evaluates to, before it is evaluated.
 * 
 * <p>
 * The kind is part of a value: {@link IsEqual} distinguishes a list from a set, and a set drops
 * duplicates. An expression whose kind is not known may also deliver a single value or
 * <code>null</code>.
 * </p>
 */
public final class CollectionValues {

	private CollectionValues() {
		// Only static utility methods.
	}

	/**
	 * Whether the given expression always delivers a {@link List}.
	 */
	public static boolean isList(SearchExpression expr) {
		return switch (expr) {
			case Literal(var value) -> value instanceof List<?>;
			case Filter filter -> true;
			case Foreach foreach -> true;
			case Flatten flatten -> true;
			case ListExpr list -> true;
			case All all -> true;
			case KBQuery query -> true;
			default -> false;
		};
	}

	/**
	 * Whether the given expression always delivers a {@link Set}.
	 */
	public static boolean isSet(SearchExpression expr) {
		return switch (expr) {
			case Literal(var value) -> value instanceof Set<?>;
			case Union union -> true;
			case Intersection intersection -> true;
			default -> false;
		};
	}

	/**
	 * Whether the given expression always delivers a {@link Collection}.
	 */
	public static boolean isCollection(SearchExpression expr) {
		return isList(expr) || isSet(expr);
	}

	/**
	 * Whether the given expression always delivers a {@link Collection} without duplicates.
	 */
	public static boolean isDistinct(SearchExpression expr) {
		return switch (expr) {
			case All all -> true;
			case KBQuery query -> true;
			case Filter(var base, var function) -> isDistinct(base);
			default -> isSet(expr) || isEmptyCollection(expr);
		};
	}

	/**
	 * Whether the given expression is a constant empty {@link Collection}.
	 */
	public static boolean isEmptyCollection(SearchExpression expr) {
		return expr instanceof Literal(var value) && value instanceof Collection<?> collection && collection.isEmpty();
	}

	/**
	 * Whether the given function of a {@link Filter} makes the given decision for each element.
	 */
	public static boolean isAlways(SearchExpression function, boolean decision) {
		SearchExpression result = function instanceof Lambda lambda ? lambda.body() : function;
		return result instanceof Literal(var value) && Boolean.valueOf(decision).equals(value);
	}

	/**
	 * An expression delivering the elements of the given one as {@link List}.
	 * 
	 * <p>
	 * This is a {@link Filter} that {@link #isAlways(SearchExpression, boolean) always} accepts, unless
	 * the given expression delivers a list itself.
	 * </p>
	 */
	public static SearchExpression asList(SearchExpression expr) {
		return isList(expr) ? expr : filter(expr, lambda("x", literal(true)));
	}

}
