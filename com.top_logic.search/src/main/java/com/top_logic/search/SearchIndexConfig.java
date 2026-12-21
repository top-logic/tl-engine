/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.search.config.ChunkingConfig;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.embed.ModelFiles;

/**
 * Where an index lies, how its texts are cut and embedded, and how deep it is searched.
 *
 * <p>
 * Which objects the index holds is defined by the application model alone, see
 * {@link com.top_logic.search.content.IndexedClasses}.
 * </p>
 */
public interface SearchIndexConfig extends ConfigurationItem {

	/** Configuration name of {@link #getLocation()}. */
	String LOCATION = "location";

	/** Configuration name of {@link #getEmbedders()}. */
	String EMBEDDERS = "embedders";

	/** Configuration name of {@link #getEmbedder()}. */
	String EMBEDDER = "embedder";

	/** Configuration name of {@link #isDownloadModel()}. */
	String DOWNLOAD_MODEL = "download-model";

	/** Configuration name of {@link #getChunking()}. */
	String CHUNKING = "chunking";

	/** Configuration name of {@link #getMinSimilarity()}. */
	String MIN_SIMILARITY = "min-similarity";

	/** Configuration name of {@link #getMaxCandidates()}. */
	String MAX_CANDIDATES = "max-candidates";

	/** Configuration name of {@link #getBatchSize()}. */
	String BATCH_SIZE = "batch-size";

	/** Configuration name of {@link #getRevisionSlice()}. */
	String REVISION_SLICE = "revision-slice";

	/** Configuration name of {@link #getBuildStepMillis()}. */
	String BUILD_STEP_MILLIS = "build-step-millis";

	/**
	 * The directory of the index, below which each generation has a directory of its own.
	 *
	 * <p>
	 * The index holds the text of every indexed object, so the directory needs the same protection
	 * as the database files. Each node of a cluster keeps its own index; the directory must not be
	 * shared.
	 * </p>
	 *
	 * @see #LOCATION
	 */
	@Name(LOCATION)
	@StringDefault("%VAR_PATH%/tl-search")
	String getLocation();

	/**
	 * The embedders the index can use, by name; {@link #getEmbedder()} selects one of them.
	 *
	 * <p>
	 * A module ships entries here, an application adds its own: an entry with the name of a shipped
	 * one is merged into it, an entry with another name is added. Only the selected entry is
	 * created.
	 * </p>
	 *
	 * @see #EMBEDDERS
	 */
	@Name(EMBEDDERS)
	@EntryTag("embedder")
	@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
	Map<String, Embedder.Config<?>> getEmbedders();

	/**
	 * The name of the entry of {@link #getEmbedders()} that turns texts into vectors.
	 *
	 * <p>
	 * Empty for an index of words only. A name that is not in {@link #getEmbedders()} is an error
	 * in the log; the index then searches words only, and the application starts.
	 * </p>
	 *
	 * @see #EMBEDDER
	 */
	@Name(EMBEDDER)
	String getEmbedder();

	/**
	 * Whether the service downloads the model files of the selected embedder when it starts and
	 * finds them missing or with another checksum.
	 *
	 * <p>
	 * Only an embedder whose configuration describes its {@link ModelFiles model files} has files to
	 * download. The download runs in the background and does not delay the start; the index
	 * searches words only until it is complete, then the service restarts with the embedder. Off,
	 * the application never downloads on its own: an administrator starts the download, or the files
	 * are installed by hand.
	 * </p>
	 *
	 * @see #DOWNLOAD_MODEL
	 */
	@Name(DOWNLOAD_MODEL)
	boolean isDownloadModel();

	/**
	 * How texts are cut into chunks.
	 *
	 * @see #CHUNKING
	 */
	@Name(CHUNKING)
	@ItemDefault
	ChunkingConfig getChunking();

	/**
	 * The lowest cosine between the query and a chunk that finds the chunk by meaning.
	 *
	 * <p>
	 * Without it, a search answers the nearest chunks also when none of them is near: a query that
	 * nothing in the index means gets unrelated objects. The value depends on the model: measure the
	 * cosine of related and of unrelated texts of the application and put it between. 0 switches it
	 * off.
	 * </p>
	 *
	 * @see #MIN_SIMILARITY
	 */
	@Name(MIN_SIMILARITY)
	float getMinSimilarity();

	/**
	 * How many chunks each side of a search reads at most in one round.
	 *
	 * <p>
	 * When the reader may not read enough of the best hits to fill a page, the search goes on with
	 * the next round behind the objects already checked, until the page is full or the index has
	 * nothing more for the query. This value bounds the work of one round, not how deep a search
	 * goes.
	 * </p>
	 *
	 * @see #MAX_CANDIDATES
	 */
	@Name(MAX_CANDIDATES)
	@IntDefault(2000)
	int getMaxCandidates();

	/**
	 * How many objects are indexed together, with one call of the embedder.
	 *
	 * @see #BATCH_SIZE
	 */
	@Name(BATCH_SIZE)
	@IntDefault(64)
	int getBatchSize();

	/**
	 * How many revisions of the history are read and committed at once.
	 *
	 * @see #REVISION_SLICE
	 */
	@Name(REVISION_SLICE)
	@IntDefault(1000)
	int getRevisionSlice();

	/**
	 * How long one step of a full build works before it commits and the worker looks at new
	 * commits.
	 *
	 * @see #BUILD_STEP_MILLIS
	 */
	@Name(BUILD_STEP_MILLIS)
	@LongDefault(10_000)
	long getBuildStepMillis();

}
