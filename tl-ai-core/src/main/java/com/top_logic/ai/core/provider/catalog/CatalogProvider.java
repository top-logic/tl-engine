/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.List;
import java.util.Objects;

import com.top_logic.ai.core.provider.LLMProviderService;

/**
 * A provider of the <a href="https://models.dev">models.dev</a> catalog: who serves models, through
 * which API, and which models it lists.
 *
 * @param id
 *        The key the catalog lists the provider under (e.g. "hetzner"), the
 *        {@link com.top_logic.ai.core.provider.LLMProviderConfig.Config#getCatalogProviderId()
 *        catalog provider ID} of a provider configuration.
 * @param name
 *        The display name (e.g. "Hetzner"); the ID when the catalog gives none.
 * @param npm
 *        The API interface of the provider: the package of the AI SDK that talks to it (e.g.
 *        "@ai-sdk/openai-compatible", "@ai-sdk/anthropic"); <code>null</code> when the catalog
 *        gives none.
 * @param api
 *        The base URL of the API including its version path (e.g.
 *        "https://inference.hetzner.com/v1"); <code>null</code> when the catalog gives none, as for
 *        most providers serving their own models through their own API interface.
 * @param env
 *        The names of the environment variables the credentials of the provider are
 *        conventionally given in (e.g. "HETZNER_API_KEY").
 * @param doc
 *        The URL of the documentation of the provider; <code>null</code> when the catalog gives
 *        none.
 * @param models
 *        The models the provider lists, in the order of the catalog.
 *
 * @see LLMProviderService#catalogProviders()
 */
public record CatalogProvider(String id, String name, String npm, String api, List<String> env, String doc,
		List<CatalogModel> models) {

	/**
	 * Creates a {@link CatalogProvider}.
	 */
	public CatalogProvider {
		Objects.requireNonNull(id, "id");
		if (name == null) {
			name = id;
		}
		env = env == null ? List.of() : List.copyOf(env);
		models = models == null ? List.of() : List.copyOf(models);
	}

	/**
	 * The {@link CatalogModel#isChat() chat models} of {@link #models()}, in the order of the
	 * catalog.
	 */
	public List<CatalogModel> chatModels() {
		return models.stream().filter(CatalogModel::isChat).toList();
	}

	/**
	 * The model the provider lists under the given ID, <code>null</code> if it lists none.
	 */
	public CatalogModel model(String modelId) {
		for (CatalogModel model : models) {
			if (model.id().equals(modelId)) {
				return model;
			}
		}
		return null;
	}
}
