/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.query;

import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLModel;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;
import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.interpreter.UpdateSecurityVisitor;
import com.top_logic.model.search.expr.visit.Copy;
import com.top_logic.model.search.expr.visit.DefaultDescendingVisitor;

/**
 * {@link QueryExecutor} compiling its expression, and compiling it again after a change of the model.
 *
 * <p>
 * The database queries of a compiled expression depend on the model: they select from the tables of the
 * types that exist at compile time, and compare an attribute in the database only, if all these types
 * store it there. An additional type, or an attribute that is computed from now on, would make them
 * lose hits.
 * </p>
 *
 * @see TLModelOperations#getModelState()
 */
final class CompiledQueryExecutor extends QueryExecutor {

	/**
	 * The expression compiled for a state of the model.
	 */
	private record Compilation(Object modelState, SearchExpression expr) {
		// Pure data.
	}

	private final KnowledgeBase _knowledgeBase;

	private final TLModel _tlModel;

	/** The expression to compile, <code>null</code>, if the result does not depend on the model. */
	private final SearchExpression _source;

	private volatile Compilation _compilation;

	/**
	 * Creates a {@link CompiledQueryExecutor}.
	 *
	 * @param knowledgeBase
	 *        The {@link KnowledgeBase} to execute in.
	 * @param tlModel
	 *        The {@link TLModel} the expression is formulated in.
	 * @param expr
	 *        The expression to compile. It is modified by the compilation.
	 */
	CompiledQueryExecutor(KnowledgeBase knowledgeBase, TLModel tlModel, SearchExpression expr) {
		_knowledgeBase = knowledgeBase;
		_tlModel = tlModel;
		_source = Boolean.TRUE.equals(expr.visit(AccessesInstances.INSTANCE, null)) ? Copy.copy(expr) : null;
		_compilation = compile(_source == null ? null : modelState(), expr);
	}

	private static Object modelState() {
		return TLModelCacheService.getOperations().getModelState();
	}

	private Compilation compile(Object modelState, SearchExpression expr) {
		return new Compilation(modelState, compileExpr(_knowledgeBase, _tlModel, expr));
	}

	@Override
	protected KnowledgeBase getKnowledgeBase() {
		return _knowledgeBase;
	}

	@Override
	protected TLModel getTLModel() {
		return _tlModel;
	}

	@Override
	public SearchExpression getSearch() {
		Compilation compilation = _compilation;
		if (_source == null) {
			return compilation.expr();
		}
		// Determined before compiling: a change in the meantime leads to another compilation.
		Object modelState = modelState();
		if (compilation.modelState() != modelState) {
			compilation = compile(modelState, Copy.copy(_source));
			if (!isSecurityEnabled()) {
				UpdateSecurityVisitor.disableSecurity(compilation.expr());
			}
			_compilation = compilation;
		}
		return compilation.expr();
	}

	@Override
	protected void internalDisableSecurity() {
		UpdateSecurityVisitor.disableSecurity(_compilation.expr());
	}

	@Override
	protected Object internalExecuteWith(EvalContext definitions, Args args) {
		return getSearch().evalWith(definitions, args);
	}

	/**
	 * Decides whether an expression {@link All accesses the instances} of a type.
	 */
	private static final class AccessesInstances extends DefaultDescendingVisitor<Boolean, Void> {

		static final AccessesInstances INSTANCE = new AccessesInstances();

		@Override
		protected Boolean composeAll(All expr, Void arg) {
			return Boolean.TRUE;
		}

		@Override
		protected Boolean combine(Boolean result1, Boolean result2) {
			return Boolean.valueOf(Boolean.TRUE.equals(result1) || Boolean.TRUE.equals(result2));
		}

		@Override
		protected Boolean none() {
			return Boolean.FALSE;
		}

	}

}
