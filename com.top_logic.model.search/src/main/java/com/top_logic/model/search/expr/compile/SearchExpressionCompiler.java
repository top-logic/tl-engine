/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile;


import com.top_logic.dob.meta.TypeContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLModel;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.compile.transform.CreateTableAccess;
import com.top_logic.model.search.expr.compile.transform.FilterCompiler;
import com.top_logic.model.search.expr.compile.transform.HasSideEffects;
import com.top_logic.model.search.expr.interpreter.ConstantFolding;
import com.top_logic.model.search.expr.interpreter.DefResolver;
import com.top_logic.model.search.expr.interpreter.transform.Transformations;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Strategy for transforming {@link SearchExpression}s for optimized execution.
 * 
 * @see #compile(SearchExpression)
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class SearchExpressionCompiler {

	private final CreateTableAccess _createSource;

	private final FilterCompiler _filterCompiler;

	/**
	 * Creates a {@link SearchExpressionCompiler}.
	 *
	 * @param typeContext
	 *        The table types in use.
	 */
	public SearchExpressionCompiler(TypeContext typeContext) {
		_createSource = new CreateTableAccess(typeContext);
		_filterCompiler = new FilterCompiler(typeContext);
	}

	/**
	 * Optimizes the given {@link SearchExpression}.
	 * 
	 * @param expr
	 *        The {@link SearchExpression} to compile.
	 * @return An optimized version for more efficient interpretation. See
	 *         {@link QueryExecutor#interpret(KnowledgeBase, TLModel, SearchExpression)}.
	 */
	public SearchExpression compile(SearchExpression expr) {
		boolean sideEffectFree = !HasSideEffects.test(expr);

		SearchExpression result = prepare(DefResolver.resolve(expr));
		if (sideEffectFree) {
			// Structurally simplify the expression (union pull-out, and pull-out)
			result = Transformations.simplify(result);
		}

		// (Partially) compile filter functions to DB queries.
		return _filterCompiler.compile(result);
	}

	/**
	 * Binds the variables of the given expression and prepares the parts of its root node for an
	 * evaluation that sees changes that are not committed yet.
	 * 
	 * <p>
	 * An access to the instances of a type becomes a query, and operations on constants are computed. A
	 * filter is still evaluated in memory: it sees the values of an object that are not committed yet,
	 * other than a condition evaluated by the database. Only in an expression with side effects, the
	 * filters are compiled as in {@link #compile(SearchExpression)}.
	 * </p>
	 * 
	 * <p>
	 * The root node itself is not replaced. It is normally the function whose body is prepared.
	 * </p>
	 * 
	 * @param expr
	 *        The expression to prepare.
	 * @return An expression with the same result that can be evaluated.
	 */
	public SearchExpression prepareParts(SearchExpression expr) {
		SearchExpression bound = DefResolver.resolve(expr);
		boolean sideEffectFree = !HasSideEffects.test(bound);
		return bound.mapParts(part -> {
			SearchExpression prepared = prepare(part);
			return sideEffectFree ? prepared : _filterCompiler.compile(prepared);
		});
	}

	/**
	 * The first steps of a compilation: replaces the accesses to the instances of a type by queries, and
	 * computes operations on constants.
	 * 
	 * @param expr
	 *        An expression with bound variables.
	 */
	private SearchExpression prepare(SearchExpression expr) {
		return ConstantFolding.transform(_createSource.transform(expr));
	}

}
