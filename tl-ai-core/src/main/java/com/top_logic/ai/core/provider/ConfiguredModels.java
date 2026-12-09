/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationItem;

/**
 * The models of a set of LLM providers, as a configuration form offers them for a property that
 * names a model.
 *
 * <p>
 * The providers are those of the configuration under edit where the form edits the
 * {@link LLMProviderService}, so that a model entered for a provider in the form is offered in the
 * same form before the configuration is stored. Every other form is offered the models of the
 * running service.
 * </p>
 *
 * @param modelsByProvider
 *        The model names each provider exposes, by provider name, providers and models in
 *        configuration order.
 */
public record ConfiguredModels(Map<String, List<String>> modelsByProvider) {

	/**
	 * The models a form editing the given configuration offers.
	 *
	 * @param formModel
	 *        The root of the configuration under edit.
	 */
	public static ConfiguredModels of(ConfigurationItem formModel) {
		if (formModel instanceof LLMProviderService.Config<?> config) {
			return of(config.getProviders());
		}
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			return new ConfiguredModels(Map.of());
		}
		return LLMProviderService.getInstance().configuredModels();
	}

	/**
	 * The models the given provider configurations list.
	 *
	 * @param providers
	 *        The provider configurations by name.
	 */
	public static ConfiguredModels of(Map<String, LLMProviderConfig.Config> providers) {
		Map<String, List<String>> result = new LinkedHashMap<>();
		for (Map.Entry<String, LLMProviderConfig.Config> provider : providers.entrySet()) {
			List<String> models = provider.getValue().getModels();
			result.put(provider.getKey(), models == null ? List.of() : List.copyOf(new LinkedHashSet<>(models)));
		}
		return new ConfiguredModels(result);
	}

	/**
	 * Every reference to a model: the model name alone for a model only one provider exposes, then
	 * one {@code provider/model} reference for each provider and model it exposes.
	 */
	public List<ModelRef> references() {
		Map<String, Integer> providerCount = new LinkedHashMap<>();
		for (List<String> models : modelsByProvider.values()) {
			for (String model : models) {
				providerCount.merge(model, Integer.valueOf(1), Integer::sum);
			}
		}
		List<ModelRef> abbreviations = new ArrayList<>();
		List<ModelRef> qualified = new ArrayList<>();
		for (Map.Entry<String, List<String>> provider : modelsByProvider.entrySet()) {
			for (String model : provider.getValue()) {
				qualified.add(new ModelRef(provider.getKey(), model));
				if (providerCount.get(model).intValue() == 1) {
					abbreviations.add(new ModelRef(null, model));
				}
			}
		}
		List<ModelRef> result = new ArrayList<>(abbreviations);
		result.addAll(qualified);
		return List.copyOf(result);
	}

	/**
	 * The names of the models without provider, each once.
	 */
	public List<String> modelNames() {
		Set<String> result = new LinkedHashSet<>();
		for (List<String> models : modelsByProvider.values()) {
			result.addAll(models);
		}
		return List.copyOf(result);
	}

}
