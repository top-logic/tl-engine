/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.io.IOException;
import java.nio.file.Path;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.config.ChunkingConfig;
import com.top_logic.search.content.IndexedClasses;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.lucene.Generations;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.IndexSearch;
import com.top_logic.search.query.ReadableScopes;
import com.top_logic.search.query.SearchRequest;
import com.top_logic.search.query.SearchSecurity;
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.search.sync.IndexSync;
import com.top_logic.util.model.ModelService;

/**
 * One hybrid index of the application's objects: what it holds, how it is kept in step, and how it
 * is searched.
 *
 * <p>
 * The index holds the objects of the classes the application model marks as searchable, see
 * {@link IndexedClasses}; the classes the access configuration declares internal are left out,
 * see {@link SecurityConfigurationService#isInternal(com.top_logic.model.TLClass)}.
 * </p>
 *
 * <p>
 * {@link SearchIndexService} holds the application's index; a test creates its own over a directory of
 * its own.
 * </p>
 */
public final class SearchIndex {

	private final SearchIndexConfig _config;

	private final Embedder _embedder;

	private final IndexedClasses _types;

	private final IndexSync _sync;

	private final IndexSearch _search;

	/**
	 * Creates an index; {@link #start()} opens it.
	 *
	 * @param context
	 *        The context instantiating the functions of the configuration.
	 * @param config
	 *        What it holds.
	 * @param embedder
	 *        The embedder, or <code>null</code> for words only. <code>null</code> while the
	 *        configuration names an embedder means that it could not be created: then the existing
	 *        index serves and is kept, and no new one is built.
	 * @param root
	 *        Its directory.
	 * @param kb
	 *        The knowledge base it follows.
	 */
	public SearchIndex(InstantiationContext context, SearchIndexConfig config, Embedder embedder, Path root,
			KnowledgeBase kb) {
		_config = config;
		_embedder = embedder;
		SecurityConfigurationService security = SecurityConfigurationService.Module.INSTANCE.getImplementationInstance();
		_types = IndexedClasses.of(ModelService.getApplicationModel(), security::isInternal);
		_sync = new IndexSync(new IndexSync.Settings(kb, root, _types, ChunkingConfig.chunker(config.getChunking()),
			config.getChunking().getMaxTextChars(), embedder, config.getEmbedder() != null && embedder == null,
			fingerprint(config, _types, embedder), config.getBatchSize(), config.getRevisionSlice(),
			config.getBuildStepMillis()));
		ReadableScopes readableScopes =
			new ReadableScopes(TypedConfigUtil.createInstance(context, config.getReadableScopes()));
		_search = new IndexSearch(_sync, _types, embedder, readableScopes, kb,
			config.getMaxCandidates(), config.getMinSimilarity());
	}

	/**
	 * The fingerprint of everything the content of the index depends on: the indexed classes of the
	 * model, the chunking and the embedder.
	 */
	public static String fingerprint(SearchIndexConfig config, IndexedClasses types, Embedder embedder) {
		return Generations.fingerprint(types.describe(), TypedConfiguration.toString("chunking", config.getChunking()),
			embedder == null ? "words" : embedder.fingerprint());
	}

	/**
	 * Opens the index and starts keeping it in step.
	 */
	public void start() throws IOException {
		_sync.start();
	}

	/**
	 * Stops keeping the index in step and closes it.
	 */
	public void stop() {
		_sync.stop();
	}

	/**
	 * The configuration.
	 */
	public SearchIndexConfig config() {
		return _config;
	}

	/**
	 * The embedder, or <code>null</code> for words only.
	 */
	public Embedder embedder() {
		return _embedder;
	}

	/**
	 * The indexed classes.
	 */
	public IndexedClasses types() {
		return _types;
	}

	/**
	 * The synchronization with the knowledge base.
	 */
	public IndexSync sync() {
		return _sync;
	}

	/**
	 * Searches the index for a reader.
	 *
	 * @see IndexSearch#search(SearchRequest, SearchSecurity)
	 */
	public Hits search(SearchRequest request, SearchSecurity security) {
		return _search.search(request, security);
	}

	/**
	 * Searches the index for objects near the given one.
	 *
	 * @see IndexSearch#similar(TLObject, SearchRequest, SearchSecurity)
	 */
	public Hits similar(TLObject object, SearchRequest request, SearchSecurity security) {
		return _search.similar(object, request, security);
	}

	/**
	 * The search of this index.
	 */
	public IndexSearch searcher() {
		return _search;
	}

	/**
	 * Where the index stands.
	 */
	public IndexStatus status() {
		return _sync.status();
	}

	/**
	 * Waits until the index holds every change up to the given revision.
	 *
	 * @return Whether it does.
	 */
	public boolean awaitRevision(long revision, long timeoutMillis) {
		return _sync.awaitRevision(revision, timeoutMillis);
	}

}
