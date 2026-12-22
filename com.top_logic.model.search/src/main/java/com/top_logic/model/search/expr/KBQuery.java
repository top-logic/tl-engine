/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.compile.eval.CompiledValue;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.Visitor;

/**
 * Execution of a pre-compiled knowledge base query.
 * 
 * <p>
 * {@link KBQuery} expressions are created internally during the query optimization process.
 * </p>
 *
 * <p>
 * The parts of filter functions that cannot be evaluated by the database are kept as
 * {@link #getFilters() filters} that are applied to the result of the database query.
 * </p>
 *
 * <p>
 * Whether an attribute access can be evaluated by the database may depend on the read checks of
 * the interpreted evaluation. If a read check prevents the compilation of an access, the query
 * carries an {@link #getUnrestricted() unrestricted variant} that is compiled without read checks.
 * The variant is executed where no read can be denied: without security and in a context with
 * {@link ThreadContext#isAdmin() administrative rights}.
 * </p>
 * 
 * @see SearchExpressionFactory#query(TLClass, SetExpression, List, List, KBQuery, boolean)
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class KBQuery extends SearchExpressionWithSecurity {

	private final TLClass _classType;

	private final SetExpression _query;

	private final List<CompiledValue> _dynamic;

	private List<SearchExpression> _filters;

	private KBQuery _unrestricted;

	KBQuery(TLClass classType, SetExpression query, List<CompiledValue> dynamicFilters,
			List<SearchExpression> filters, KBQuery unrestricted, boolean usesSecurity) {
		super(usesSecurity);
		_classType = classType;
		_query = query;
		_dynamic = dynamicFilters;
		_filters = filters;
		_unrestricted = unrestricted;
	}

	/**
	 * The {@link TLClass} type all results are compatible with.
	 */
	public TLClass getClassType() {
		return _classType;
	}

	/**
	 * The internal query.
	 */
	public SetExpression getQuery() {
		return _query;
	}

	/**
	 * List of {@link CompiledValue}s that dynamically creates a filter {@link Expression} at
	 * evaluation time based on the given arguments.
	 */
	public List<CompiledValue> getDynamicFilters() {
		return _dynamic;
	}

	/**
	 * Filter functions that are applied in the given order to the result of the database query.
	 *
	 * <p>
	 * These are the parts of the compiled filter functions that cannot be evaluated by the
	 * database. Each function takes a result object and decides whether it is kept.
	 * </p>
	 */
	public List<SearchExpression> getFilters() {
		return _filters;
	}

	/**
	 * @see #getFilters()
	 */
	public void setFilters(List<SearchExpression> filters) {
		_filters = filters;
	}

	/**
	 * The variant of this query compiled without read checks, or <code>null</code>, if it would not
	 * differ from this query.
	 *
	 * <p>
	 * The variant is executed instead of this query, if this query does not
	 * {@link #usesSecurity() use security} or if the current context has
	 * {@link ThreadContext#isAdmin() administrative rights}. In both cases, no read can be denied,
	 * so that attribute accesses can be evaluated by the database without bypassing a read check.
	 * </p>
	 */
	public KBQuery getUnrestricted() {
		return _unrestricted;
	}

	/**
	 * @see #getUnrestricted()
	 */
	public void setUnrestricted(KBQuery unrestricted) {
		_unrestricted = unrestricted;
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		if (_unrestricted != null && (!usesSecurity() || ThreadContext.isAdmin())) {
			return _unrestricted.evalWith(definitions, args);
		}

		KnowledgeBase kb = definitions.getKnowledgeBase();

		List<CompiledValue> deferredFilterParts = Collections.emptyList();

		SetExpression query = getQuery();
		for (CompiledValue part : _dynamic) {
			try {
				Expression expression = part.buildExpression(definitions);
				query = ExpressionFactory.filter(query, expression);
			} catch (CompiledValue.IncompatibleTypes ex) {
				// Could not be resolved to valid expression. Store for later in memory evaluation.
				if (deferredFilterParts.size() == 0) {
					deferredFilterParts = new ArrayList<>();
				}
				deferredFilterParts.add(part);
			}
		}

		// The result is filtered for discoverable objects at the end, if the expression uses
		// security. The deferred filter parts below are the query's own (non-security) predicates.
		List<TLObject> result = new ArrayList<>();
		try (CloseableIterator<TLObject> dbResult =
			kb.searchStream(ExpressionFactory.queryResolved(query, TLObject.class))) {
			dbResult:
			while (dbResult.hasNext()) {
				TLObject match = dbResult.next();
				for (CompiledValue deferred : deferredFilterParts) {
					if (!SearchExpression.asBoolean(deferred.eval(match, definitions))) {
						continue dbResult;
					}
				}
				result.add(match);
			}
		}

		List<TLObject> secured = usesSecurity() ? All.filterDiscoverable(result) : result;
		return applyFilters(secured, definitions);
	}

	private List<TLObject> applyFilters(List<TLObject> objects, EvalContext definitions) {
		if (_filters.isEmpty()) {
			return objects;
		}
		List<SearchExpression> functions = new ArrayList<>(_filters.size());
		for (SearchExpression filter : _filters) {
			functions.add(filter.evalFunction(definitions));
		}
		List<TLObject> result = new ArrayList<>();
		candidates:
		for (TLObject candidate : objects) {
			for (SearchExpression function : functions) {
				if (!Filter.matches(function, definitions, candidate)) {
					continue candidates;
				}
			}
			result.add(candidate);
		}
		return result;
	}

	@Override
	public <R, A> R visit(Visitor<R, A> visitor, A arg) {
		return visitor.visitKBQuery(this, arg);
	}

}
