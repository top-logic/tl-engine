/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.io.IOException;
import java.nio.file.Path;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.config.ChunkingConfig;
import com.top_logic.search.content.IndexedClasses;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.lucene.Generations;
import com.top_logic.search.lucene.HybridSearch;
import com.top_logic.search.query.Hits;
import com.top_logic.search.query.IndexSearch;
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
 * see {@link SecurityConfigurationService#isInternal(com.top_logic.model.TLClass)}. A commit that
 * changes the model makes the index compute its indexed classes anew; when that changes what the
 * index holds, it builds itself anew, see {@link IndexSync}.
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

	private final IndexSync _sync;

	private final IndexSearch _search;

	/**
	 * Creates an index; {@link #start()} opens it.
	 *
	 * @param config
	 *        What it holds.
	 * @param embedder
	 *        The embedder, or <code>null</code> for words only. <code>null</code> while the
	 *        configuration names an embedder means that there is no entry of that name or that it
	 *        could not be created: then the existing index serves and is kept, and no new one is
	 *        built.
	 * @param root
	 *        Its directory.
	 * @param kb
	 *        The knowledge base it follows.
	 */
	public SearchIndex(SearchIndexConfig config, Embedder embedder, Path root,
			KnowledgeBase kb) {
		_config = config;
		_embedder = embedder;
		SecurityConfigurationService security = SecurityConfigurationService.Module.INSTANCE.getImplementationInstance();
		_sync = new IndexSync(new IndexSync.Settings(kb, root,
			() -> IndexedClasses.of(ModelService.getApplicationModel(), security::isInternal),
			ChunkingConfig.chunker(config.getChunking()), config.getChunking().getMaxTextChars(), embedder,
			!StringServices.isEmpty(config.getEmbedder()) && embedder == null, types -> fingerprint(config, types, embedder),
			config.getBatchSize(), config.getRevisionSlice(), config.getBuildStepMillis()));
		_search = new IndexSearch(_sync, embedder, kb, config.getFusionDepth(), config.getMaxCandidates(),
			new HybridSearch.WordWeights(config.getLabelBoost(), config.getTypeBoost(),
				config.getOtherLanguageFactor()));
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
	 * The indexed classes of the current model.
	 */
	public IndexedClasses types() {
		return _sync.types();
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

	/**
	 * Builds the index anew from all indexed objects, see {@link IndexSync#rebuild()}.
	 */
	public void rebuild() {
		_sync.rebuild();
	}

	/**
	 * Waits for the next progress of the index, see {@link IndexSync#awaitProgress(long)}.
	 */
	public boolean awaitProgress(long timeoutMillis) {
		return _sync.awaitProgress(timeoutMillis);
	}

}
