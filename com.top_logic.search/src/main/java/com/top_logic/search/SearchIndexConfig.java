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
import com.top_logic.basic.config.annotation.defaults.FloatDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.search.config.ChunkingConfig;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.embed.ModelFiles;
import com.top_logic.search.lucene.HybridSearch;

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

	/** Configuration name of {@link #getLabelBoost()}. */
	String LABEL_BOOST = "label-boost";

	/** Configuration name of {@link #getTypeBoost()}. */
	String TYPE_BOOST = "type-boost";

	/** Configuration name of {@link #getOtherLanguageFactor()}. */
	String OTHER_LANGUAGE_FACTOR = "other-language-factor";

	/** Configuration name of {@link #getFusionDepth()}. */
	String FUSION_DEPTH = "fusion-depth";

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
	 * How much a query word found in the label of an object counts, relative to the word found in
	 * the text of one of its attributes.
	 *
	 * <p>
	 * Above 1, an object named by the query ranks above objects whose long texts mention the word.
	 * This is the weight of the label in the language of the reader; a label in another language
	 * counts {@link #getOtherLanguageFactor()} of it.
	 * </p>
	 *
	 * @see #LABEL_BOOST
	 */
	@Name(LABEL_BOOST)
	@FloatDefault(HybridSearch.WordWeights.DEFAULT_LABEL)
	float getLabelBoost();

	/**
	 * How much a query word found in a label of the type of an object counts, relative to the word
	 * found in the text of one of its attributes.
	 *
	 * <p>
	 * The labels of the type in every language of the application are searched, so "events about
	 * data" finds the objects of a type labelled "Event"; a label in another language than the
	 * reader's counts {@link #getOtherLanguageFactor()} of it. Below {@link #getLabelBoost()}, so the name
	 * of an object counts more than the name of its type.
	 * </p>
	 *
	 * @see #TYPE_BOOST
	 */
	@Name(TYPE_BOOST)
	@FloatDefault(HybridSearch.WordWeights.DEFAULT_TYPE)
	float getTypeBoost();

	/**
	 * How much a query word found in a label in another language than the reader's counts, as a
	 * factor of {@link #getLabelBoost()} and {@link #getTypeBoost()}.
	 *
	 * <p>
	 * The labels of an object and its type are indexed in every language of the application. Below
	 * 1, an object whose label in the reader's language holds the word ranks above one whose label
	 * holds it only in another language, e.g. for a German reader "Data Summit" above a page
	 * labelled "Data types" in English and "Datentypen" in German.
	 * </p>
	 *
	 * @see #OTHER_LANGUAGE_FACTOR
	 */
	@Name(OTHER_LANGUAGE_FACTOR)
	@FloatDefault(HybridSearch.WordWeights.DEFAULT_OTHER_LANGUAGE)
	float getOtherLanguageFactor();

	/**
	 * How many objects each side of a search ranks before the two rankings are fused.
	 *
	 * <p>
	 * The word side and the meaning side each rank this many objects, an object by the best of its
	 * chunks, and the fused ranking of these objects is the order of the first hits. Behind them, the
	 * search fuses the next objects of each side, twice as many per round. The depth does not depend on
	 * how many hits a caller asks for, so the first hits are the same for every limit. A larger value
	 * lets an object ranked low on one side but high on the other rise further, at the cost of more
	 * work for a small page.
	 * </p>
	 *
	 * @see #FUSION_DEPTH
	 */
	@Name(FUSION_DEPTH)
	@IntDefault(50)
	int getFusionDepth();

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
