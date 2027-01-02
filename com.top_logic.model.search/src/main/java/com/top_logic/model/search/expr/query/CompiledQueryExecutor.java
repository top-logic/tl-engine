/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.query;

import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLType;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;
import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.interpreter.TypeResolver;
import com.top_logic.model.search.expr.interpreter.UpdateSecurity;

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
	 *
	 * @param resultType
	 *        See {@link QueryExecutor#getResultType()}.
	 */
	private record Compilation(Object modelState, SearchExpression expr, TLType resultType) {

		Compilation withoutSecurity() {
			return new Compilation(modelState, UpdateSecurity.disableSecurity(expr), resultType);
		}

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
	 *        The expression to compile.
	 */
	CompiledQueryExecutor(KnowledgeBase knowledgeBase, TLModel tlModel, SearchExpression expr) {
		_knowledgeBase = knowledgeBase;
		_tlModel = tlModel;
		_source = accessesInstances(expr) ? expr : null;
		_compilation = compile(_source == null ? null : modelState(), expr);
	}

	private static Object modelState() {
		return TLModelCacheService.getOperations().getModelState();
	}

	private Compilation compile(Object modelState, SearchExpression expr) {
		SearchExpression bound = resolve(expr);
		TLType resultType = new TypeResolver(_tlModel).resolve(bound);
		return new Compilation(modelState, compileBound(_knowledgeBase, bound), resultType);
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
		return compilation().expr();
	}

	@Override
	public TLType getResultType() {
		return compilation().resultType();
	}

	private Compilation compilation() {
		Compilation compilation = _compilation;
		if (_source == null) {
			return compilation;
		}
		// Determined before compiling: a change in the meantime leads to another compilation.
		Object modelState = modelState();
		if (compilation.modelState() != modelState) {
			compilation = compile(modelState, _source);
			if (!isSecurityEnabled()) {
				compilation = compilation.withoutSecurity();
			}
			_compilation = compilation;
		}
		return compilation;
	}

	@Override
	protected void internalDisableSecurity() {
		_compilation = _compilation.withoutSecurity();
	}

	@Override
	protected Object internalExecuteWith(EvalContext definitions, Args args) {
		return getSearch().evalWith(definitions, args);
	}

	/**
	 * Decides whether an expression {@link All accesses the instances} of a type.
	 */
	private static boolean accessesInstances(SearchExpression expr) {
		return expr instanceof All || expr.parts().stream().anyMatch(CompiledQueryExecutor::accessesInstances);
	}

}
