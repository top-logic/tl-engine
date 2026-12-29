/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;

/**
 * An immutable snapshot of the model catalog of {@link LLMProviderService}: the metadata of every
 * model it knows, and which catalog these were taken from.
 *
 * <p>
 * The metadata is kept by provider of the catalog, because the same model may have other limits,
 * prices and options at another provider.
 * </p>
 *
 * <p>
 * The service replaces its snapshot as a whole, so the models and the status of one snapshot always
 * belong together.
 * </p>
 *
 * @param providers
 *        The metadata by {@link LLMProviderConfig#getCatalogProviderId() catalog provider ID} and
 *        model name: the entries the catalog lists for the models of the configured providers, with
 *        the model overrides applied.
 * @param overrides
 *        The metadata of the model overrides by model name, as it applies at a provider whose catalog
 *        entries do not list the model.
 * @param status
 *        The state of the catalog.
 *
 * @see LLMProviderService#catalog()
 */
public record ModelCatalog(Map<String, Map<String, ResolvedModel>> providers, Map<String, ResolvedModel> overrides,
		CatalogStatus status) {

	/**
	 * Creates a {@link ModelCatalog}.
	 */
	public ModelCatalog {
		Map<String, Map<String, ResolvedModel>> copy = new HashMap<>();
		providers.forEach((provider, models) -> copy.put(provider, Map.copyOf(models)));
		providers = Map.copyOf(copy);
		overrides = Map.copyOf(overrides);
		Objects.requireNonNull(status, "status");
	}

	/**
	 * The metadata of the given model at the given provider.
	 *
	 * @param catalogProviderId
	 *        The {@link LLMProviderConfig#getCatalogProviderId() ID} of the provider in the catalog,
	 *        <code>null</code> for a provider the catalog does not list.
	 * @param modelName
	 *        The model name.
	 * @return The entry of the provider, else the model override; <code>null</code> when there is
	 *         neither.
	 */
	public ResolvedModel get(String catalogProviderId, String modelName) {
		ResolvedModel listed = getListed(catalogProviderId, modelName);
		return listed != null || modelName == null ? listed : overrides.get(modelName);
	}

	/**
	 * The metadata of the given model if the catalog lists it for the given provider, with a model
	 * override applied; <code>null</code> otherwise, also when there is a model override.
	 *
	 * @see #get(String, String)
	 */
	public ResolvedModel getListed(String catalogProviderId, String modelName) {
		if (catalogProviderId == null || modelName == null) {
			return null;
		}
		Map<String, ResolvedModel> models = providers.get(catalogProviderId);
		return models == null ? null : models.get(modelName);
	}
}
