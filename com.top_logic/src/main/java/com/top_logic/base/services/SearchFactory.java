/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.services;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.ScriptingCategory;
import com.top_logic.knowledge.searching.QueryConfig;
import com.top_logic.knowledge.searching.SearchEngine;
import com.top_logic.knowledge.searching.SearchResultSet;
import com.top_logic.knowledge.searching.SearchResultSetImpl;
import com.top_logic.knowledge.searching.SearchResultSetSPI;
import com.top_logic.knowledge.searching.SearchService;

/**
 * Provides the configured full-text search service.
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@Label("Search service")
@ServiceCategory.Of(ScriptingCategory.class)
public class SearchFactory extends ManagedClass implements SearchService {

	/**
	 * Configuration for the {@link SearchFactory}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Config extends ManagedClass.ServiceConfiguration<SearchFactory> {

		/**
		 * All {@link SearchEngine} that can be used.
		 */
		List<PolymorphicConfiguration<? extends SearchEngine>> getSearchEngines();

	}

	private List<SearchEngine> _searchEngines;

	/**
	 * Creates a new {@link SearchFactory}.
	 */
	public SearchFactory(InstantiationContext context, Config config) {
		super(context, config);
		_searchEngines = TypedConfiguration.getInstanceList(context, config.getSearchEngines());
	}

	/** The search service. */
	public static final SearchService getSearchService() {
		return Module.INSTANCE.getImplementationInstance();
	}

	@Override
	public SearchResultSet search(QueryConfig aQuery) {
		List<SearchEngine> engines = getSearchEngines();
		SearchResultSetSPI result = createResultSet(engines);
		for (SearchEngine engine : engines) {
			engine.search(aQuery, result);
		}
		return result;
	}

	@Override
	public List<SearchEngine> getSearchEngines() {
		return (new ArrayList<>(this.internalGetSearchEngines()));
	}

	/**
	 * Return the list of known search engines.
	 * 
	 * This method will return the original list of engines, so be shure to handle this right.
	 * 
	 * @return The list of known search engines.
	 * @see #getSearchEngines()
	 */
	protected List<SearchEngine> internalGetSearchEngines() {
		return _searchEngines;
	}

	/**
	 * Create a new search result set.
	 * 
	 * @param someEngines
	 *        The engines to be used for the search.
	 * @return The new created search result set.
	 */
	protected SearchResultSetSPI createResultSet(List<SearchEngine> someEngines) {
		return (new SearchResultSetImpl(someEngines));
	}

	/** Module for the {@link SearchFactory} service. */
	public static final class Module extends TypedRuntimeModule<SearchFactory> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<SearchFactory> getImplementation() {
			return SearchFactory.class;
		}

	}

}
