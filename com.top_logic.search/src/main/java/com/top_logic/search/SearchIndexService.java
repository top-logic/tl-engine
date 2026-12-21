/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.io.IOException;
import java.nio.file.Path;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.ScriptingCategory;
import com.top_logic.convert.FormatConverterFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.embed.Embedder;
import com.top_logic.util.model.ModelService;

/**
 * The application's hybrid index: words and meaning of the application's objects, kept in step
 * with the knowledge base, searched under the reader's rights.
 *
 * <p>
 * Which objects the index holds is defined by the model, see
 * {@link com.top_logic.search.content.IndexedClasses}. Without an embedder the index searches
 * words only.
 * </p>
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	ModelService.Module.class,
	// The text of uploaded files.
	FormatConverterFactory.Module.class,
	SecretStoreService.Module.class,
	// The rights a search answers under, see SearchSecurity#forAccount(Person).
	SecurityConfigurationService.Module.class,
})
@Label("Search index")
@ServiceCategory.Of(ScriptingCategory.class)
public class SearchIndexService extends ConfiguredManagedClass<SearchIndexService.Config<?>> {

	/**
	 * Configuration of the {@link SearchIndexService}.
	 */
	public interface Config<I extends SearchIndexService> extends ConfiguredManagedClass.Config<I>, SearchIndexConfig {
		// Everything is in SearchIndexConfig.
	}

	private final Embedder _embedder;

	private final String _embedderProblem;

	private SearchIndex _index;

	/**
	 * Creates the service from configuration.
	 *
	 * <p>
	 * Only the entry of {@link SearchIndexConfig#getEmbedders()} that
	 * {@link SearchIndexConfig#getEmbedder()} names is created. A name that is not there, or an
	 * embedder that cannot be created - an in-process model whose files are not installed, or whose
	 * native library does not load on this system - leaves the index searching words only, and says
	 * why in its status and in the log. The application starts either way.
	 * </p>
	 */
	public SearchIndexService(InstantiationContext context, Config<?> config) {
		super(context, config);
		Embedder embedder = null;
		String problem = null;
		String name = config.getEmbedder();
		if (!StringServices.isEmpty(name)) {
			Embedder.Config<?> embedderConfig = config.getEmbedders().get(name);
			if (embedderConfig == null) {
				problem = "There is no embedder '" + name + "', the index searches words only. Configured embedders: "
					+ config.getEmbedders().keySet() + ".";
				Logger.error(problem, SearchIndexService.class);
			} else {
				try {
					embedder = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(embedderConfig);
				} catch (RuntimeException | LinkageError ex) {
					// A native library that does not load is a LinkageError, not an exception.
					problem = "The embedder '" + name + "' cannot be created, the index searches words only: "
						+ ExceptionUtil.reason(ex);
					Logger.error(problem, ex, SearchIndexService.class);
				}
			}
		}
		_embedder = embedder;
		_embedderProblem = problem;
	}

	/**
	 * The embedder the index uses, or <code>null</code> for words only. Package-visible for testing.
	 */
	Embedder embedder() {
		return _embedder;
	}

	/**
	 * Why the configured embedder is not used, or <code>null</code> when it is.
	 */
	public String embedderProblem() {
		return _embedderProblem;
	}

	@Override
	protected void startUp() {
		super.startUp();
		try {
			_index = startIndex();
		} catch (RuntimeException | Error ex) {
			// The service is not shut down after a failed start, and a restart creates a new embedder.
			closeEmbedder();
			throw ex;
		}
	}

	private SearchIndex startIndex() {
		Path root = Path.of(AliasManager.getInstance().replace(getConfig().getLocation()));
		SearchIndex index = new SearchIndex(getConfig(), _embedder,
			root, PersistencyLayer.getKnowledgeBase());
		try {
			index.start();
		} catch (IOException | RuntimeException ex) {
			throw new RuntimeException("Cannot open the search index in " + root + ": " + ex.getMessage(), ex);
		}
		return index;
	}

	@Override
	protected void shutDown() {
		SearchIndex index = _index;
		_index = null;
		// Each step runs also when one before it fails.
		try {
			if (index != null) {
				stopIndex(index);
			}
		} finally {
			try {
				closeEmbedder();
			} finally {
				super.shutDown();
			}
		}
	}

	/**
	 * Stops the given index. Package-visible for testing.
	 */
	void stopIndex(SearchIndex index) {
		index.stop();
	}

	private void closeEmbedder() {
		if (_embedder != null) {
			_embedder.close();
		}
	}

	/**
	 * The index of the application.
	 *
	 * @throws IllegalStateException
	 *         When the service is not running.
	 */
	public SearchIndex index() {
		SearchIndex index = _index;
		if (index == null) {
			throw new IllegalStateException("The search index is not running.");
		}
		return index;
	}

	/**
	 * The running service.
	 */
	public static SearchIndexService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module of the {@link SearchIndexService}.
	 */
	public static final class Module extends TypedRuntimeModule<SearchIndexService> {

		/** The module. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<SearchIndexService> getImplementation() {
			return SearchIndexService.class;
		}
	}

}
