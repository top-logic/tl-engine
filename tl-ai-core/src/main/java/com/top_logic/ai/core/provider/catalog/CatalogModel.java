/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.Objects;

import com.top_logic.ai.core.provider.LLMProviderService;

/**
 * One model as a model catalog lists it, whether a provider of the application is configured with
 * it or not.
 *
 * @param provider
 *        The ID of the provider in the catalog, e.g. {@code anthropic}.
 * @param key
 *        The name under which the catalog lists the model for that provider. It may end with
 *        {@link ModelsDevFetcher#DEFAULT_VERSION_SUFFIX}.
 * @param model
 *        The metadata of the model, with the catalog it was read from as origin.
 *
 * @see LLMProviderService#wholeCatalog()
 */
public record CatalogModel(String provider, String key, ResolvedModel model) {

	/**
	 * Creates a {@link CatalogModel}.
	 */
	public CatalogModel {
		Objects.requireNonNull(provider, "provider");
		Objects.requireNonNull(key, "key");
		Objects.requireNonNull(model, "model");
	}

	/**
	 * The name of a model a provider is configured with that this entry describes: the
	 * {@link #key()} without the {@link ModelsDevFetcher#DEFAULT_VERSION_SUFFIX}.
	 */
	public String modelName() {
		String suffix = ModelsDevFetcher.DEFAULT_VERSION_SUFFIX;
		return key.endsWith(suffix) ? key.substring(0, key.length() - suffix.length()) : key;
	}
}
