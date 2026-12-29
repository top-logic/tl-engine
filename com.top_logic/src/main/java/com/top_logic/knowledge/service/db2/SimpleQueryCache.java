/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.util.List;

import com.top_logic.knowledge.search.CompiledQuery;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.search.RevisionQueryArguments;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.UpdateEvent;

/**
 * {@link AbstractQueryCache} for a {@link SimpleQuery}.
 * 
 * <p>
 * The result of the cache is equal to the result of
 * {@link KnowledgeBase#compileSimpleQuery(SimpleQuery)}.
 * </p>
 * 
 * @since 5.8.0
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public abstract class SimpleQueryCache<E> extends AbstractQueryCache<E> {

	/** The {@link SimpleQuery}, this cache bases on. */
	protected final SimpleQuery<E> _query;

	/** Arguments for the simple query. */
	protected final RevisionQueryArguments _args;

	/**
	 * The {@link RevisionQuery} created from the given {@link SimpleQuery}.
	 * 
	 * <p>
	 * It is evaluated without lock to adapt cached values, even while other threads compute values
	 * from the database. Therefore, it must not be modified after construction. Note that
	 * {@link KnowledgeBase#compileQuery(RevisionQuery)} modifies the query.
	 * </p>
	 */
	protected final RevisionQuery<E> _revisionQuery;

	/** The compiled form of {@link #_revisionQuery}. */
	private final CompiledQuery<E> _compiledQuery;

	private final DBKnowledgeBase _kb;

	/**
	 * Creates a new {@link SimpleQueryCache}.
	 */
	protected SimpleQueryCache(DBKnowledgeBase kb, SimpleQuery<E> query, RevisionQueryArguments args) {
		_kb = kb;
		_args = args;
		_query = query;
		_revisionQuery = query.toRevisionQuery(kb());
		_compiledQuery = kb().compileQuery(_revisionQuery);
	}

	@Override
	protected DBKnowledgeBase kb() {
		return _kb;
	}

	@Override
	protected List<E> newLocalCacheValue() {
		List<E> searchResult = newGlobalCacheValue();
		kb().adaptToTransaction(_query, _revisionQuery, _args, searchResult, true);
		return searchResult;
	}

	@Override
	protected List<E> newGlobalCacheValue() {
		return _compiledQuery.search(_args);
	}

	@Override
	protected List<E> adaptToTransaction(List<E> cacheValue) {
		boolean adaptResultInline = cacheResultModifiable();
		List<E> adaptionResult =
			kb().adaptToTransaction(_query, _revisionQuery, _args, cacheValue, adaptResultInline);
		if (adaptionResult == null) {
			return cacheValue;
		}
		return adaptionResult;
	}

	@Override
	protected List<E> newGlobalCacheValue(List<E> globalCacheValue, UpdateEvent event) {
		boolean adaptResultInline = cacheResultModifiable();
		List<E> adaptedResult =
			kb().adaptToUpdate(event, _query, _revisionQuery, _args, globalCacheValue, adaptResultInline);
		return adaptedResult;
	}

	/**
	 * Whether the return value of the concrete implementation of
	 * {@link AbstractKBCache.KBCacheValue} is modifiable.
	 */
	protected abstract boolean cacheResultModifiable();

}
