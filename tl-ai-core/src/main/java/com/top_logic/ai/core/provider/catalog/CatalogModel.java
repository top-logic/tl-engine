/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.Objects;

/**
 * A model a {@link CatalogProvider} of the <a href="https://models.dev">models.dev</a> catalog
 * lists: what tells it from the other models of the provider, without its metadata.
 *
 * <p>
 * The metadata of a model (limits, capabilities, prices) is described by {@link ModelInfo}.
 * </p>
 *
 * @param id
 *        The key the provider lists the model under, the model name a provider configuration uses
 *        (e.g. "gpt-5.5", or "claude-sonnet-5-5@default", see
 *        {@link ModelsDevFetcher#DEFAULT_VERSION_SUFFIX}).
 * @param name
 *        The display name of the model, <code>null</code> when the catalog gives none.
 * @param type
 *        The kind of model, the value of the catalog field {@link ModelsDevFetcher#MODEL_TYPE}
 *        (e.g. {@link ModelsDevFetcher#CHAT_MODEL_TYPE}, "embedding", "image", "speech"),
 *        <code>null</code> when the catalog gives none, which marks a chat model.
 */
public record CatalogModel(String id, String name, String type) {

	/**
	 * Creates a {@link CatalogModel}.
	 */
	public CatalogModel {
		Objects.requireNonNull(id, "id");
	}

	/**
	 * Whether the model answers a conversation with text: a model without a
	 * {@link #type() type} or of the type {@link ModelsDevFetcher#CHAT_MODEL_TYPE}.
	 *
	 * <p>
	 * Embedding, reranking, transcription, speech, realtime, image and video models are no chat
	 * models, although the catalog lists text as output of some of them.
	 * </p>
	 */
	public boolean isChat() {
		return type == null || ModelsDevFetcher.CHAT_MODEL_TYPE.equals(type);
	}

	/**
	 * The model name a provider configuration uses for this model: the {@link #id() ID} without
	 * the suffix {@link ModelsDevFetcher#DEFAULT_VERSION_SUFFIX}, which the model catalog adds to
	 * the models of some providers and which a configured model name leaves out.
	 */
	public String modelName() {
		return ModelsDevFetcher.modelNameOf(id);
	}
}
