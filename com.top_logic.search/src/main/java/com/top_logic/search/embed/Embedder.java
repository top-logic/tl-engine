/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.embed;

import java.util.List;

import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;

/**
 * Turns texts into vectors whose dot product says how close their meanings are.
 *
 * <p>
 * The index embeds every chunk with {@link #embedPassages(List)} and every query with
 * {@link #embedQuery(String)}; many models want a different prefix for each. Every vector this
 * interface returns is normalized to length 1 and has {@link #dimensions()} components.
 * </p>
 *
 * <p>
 * The {@link #fingerprint()} is part of the index generation: a change of the model, its dimensions
 * or its prefixes builds the index again, because vectors of two embeddings are not comparable.
 * </p>
 *
 * @see AbstractEmbedder
 */
public interface Embedder extends AutoCloseable {

	/**
	 * Configuration of an {@link Embedder}.
	 *
	 * <p>
	 * Its name is the key of the entry in
	 * {@link com.top_logic.search.SearchIndexConfig#getEmbedders()}, which
	 * {@link com.top_logic.search.SearchIndexConfig#getEmbedder()} selects.
	 * </p>
	 *
	 * @param <I>
	 *        The embedder type.
	 */
	interface Config<I extends Embedder> extends PolymorphicConfiguration<I>, NamedConfigMandatory {

		/** Configuration name of {@link #getMinSimilarity()}. */
		String MIN_SIMILARITY = "min-similarity";

		/**
		 * The lowest cosine between a query and a chunk that finds the chunk by meaning.
		 *
		 * <p>
		 * Without it, a search answers the nearest chunks also when none of them is near: a query
		 * that nothing in the index means gets unrelated objects. It also bounds a search without a
		 * limit: by meaning, such a search answers exactly the objects with a chunk at least this
		 * near; with 0, it answers every object that has a vector. The value depends on the model:
		 * measure the cosine of related and of unrelated texts and put it between. 0 switches it
		 * off.
		 * </p>
		 *
		 * @see #MIN_SIMILARITY
		 */
		@Name(MIN_SIMILARITY)
		float getMinSimilarity();

	}

	/**
	 * The name of the model, as stored with each vector.
	 */
	String modelId();

	/**
	 * The number of components of every vector.
	 */
	int dimensions();

	/**
	 * Everything that makes two vectors of this embedder comparable: model, dimensions, prefixes,
	 * pooling.
	 */
	String fingerprint();

	/**
	 * The lowest cosine between a query and a chunk that finds the chunk by meaning.
	 *
	 * @see Config#getMinSimilarity()
	 */
	float minSimilarity();

	/**
	 * Embeds texts that are searched for, in one or more batches.
	 *
	 * @return One normalized vector per text, in the order of the texts.
	 * @throws EmbeddingException
	 *         When the texts cannot be embedded now.
	 */
	List<float[]> embedPassages(List<String> texts) throws EmbeddingException;

	/**
	 * Embeds a query.
	 *
	 * @return The normalized vector.
	 * @throws EmbeddingException
	 *         When the query cannot be embedded now.
	 */
	float[] embedQuery(String text) throws EmbeddingException;

	/**
	 * Frees what the embedder holds - a native session, a connection pool.
	 */
	@Override
	default void close() {
		// Nothing to free by default.
	}

}
