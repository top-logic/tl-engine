/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultConfigConstructorScheme;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.layout.form.values.ImplOptionMapping;

/**
 * A provider of the model catalog together with the provider class that serves it: the option of
 * adding the catalog provider as a provider of the installation.
 *
 * <p>
 * The configuration it {@link #create() creates} is prefilled from the catalog: the
 * {@link CatalogProvider#id() ID} as name and {@link LLMProviderConfig.Config#getCatalogProviderId()
 * catalog provider ID}, the base URL, the API key as reference to the secret {@link #secretName()
 * tl_&lt;ID&gt;_api_key}, and the models.
 * </p>
 *
 * @param provider
 *        The provider of the catalog.
 * @param implementation
 *        The provider class serving it, which declares the {@link CatalogApi API interface} of the
 *        provider.
 * @param baseUrl
 *        The base URL of the configuration, in the form of the provider class;
 *        <code>null</code> to leave it to the provider class.
 *
 * @see #of(CatalogProvider, Collection)
 */
public record CatalogProviderTemplate(CatalogProvider provider, Class<?> implementation, String baseUrl) {

	/**
	 * Prefix of the {@link #secretName() name of the secret} holding the API key.
	 */
	public static final String SECRET_PREFIX = "tl_";

	/**
	 * Suffix of the {@link #secretName() name of the secret} holding the API key.
	 */
	public static final String SECRET_SUFFIX = "_api_key";

	/**
	 * End of the name of a {@link CatalogProvider#env() credential variable} that holds an API key.
	 */
	public static final String API_KEY_VARIABLE_SUFFIX = "_API_KEY";

	/**
	 * The template of the given catalog provider with the first of the given provider classes that
	 * serves it.
	 *
	 * <p>
	 * A class serves a catalog provider when it declares its {@link CatalogProvider#npm() API
	 * interface} with a {@link CatalogApi} and the address of the provider is known in the form of
	 * the class: the catalog's {@link CatalogProvider#api() base URL}, which must end with the API
	 * version {@link ModelDiscoveryHelper#API_VERSION_PATH} that the class adds itself, else the
	 * {@link CatalogApi#url() URL} the class declares for the interface, else none if the class
	 * does not need a base URL.
	 * </p>
	 *
	 * @param provider
	 *        A provider of the catalog.
	 * @param implementations
	 *        Implementation classes of {@link LLMProviderConfig}.
	 * @return The template, <code>null</code> if no given class serves the provider.
	 */
	public static CatalogProviderTemplate of(CatalogProvider provider, Collection<? extends Class<?>> implementations) {
		String npm = provider.npm();
		if (npm == null) {
			return null;
		}
		for (Class<?> implementation : implementations) {
			for (CatalogApi api : implementation.getAnnotationsByType(CatalogApi.class)) {
				if (!npm.equals(api.npm())) {
					continue;
				}
				if (provider.api() != null) {
					String catalogUrl = stripTrailingSlashes(provider.api().trim());
					if (catalogUrl.endsWith(ModelDiscoveryHelper.API_VERSION_PATH)) {
						return new CatalogProviderTemplate(provider, implementation,
							ModelDiscoveryHelper.normalizeBaseUrl(catalogUrl));
					}
				} else if (!api.url().isEmpty()) {
					return new CatalogProviderTemplate(provider, implementation, api.url());
				} else if (!needsBaseUrl(implementation)) {
					return new CatalogProviderTemplate(provider, implementation, null);
				}
			}
		}
		return null;
	}

	/**
	 * Whether the given provider class needs a base URL configured: its base URL is mandatory.
	 */
	private static boolean needsBaseUrl(Class<?> implementation) {
		PropertyDescriptor baseUrl = descriptor(implementation).getProperty(LLMProviderConfig.Config.BASE_URL);
		return baseUrl != null && baseUrl.isMandatory();
	}

	private static ConfigurationDescriptor descriptor(Class<?> implementation) {
		try {
			return TypedConfiguration.getConfigurationDescriptor(
				DefaultConfigConstructorScheme.getFactory(implementation).getConfigurationInterface());
		} catch (ConfigurationException ex) {
			throw new IllegalArgumentException("Not a configured class: " + implementation.getName(), ex);
		}
	}

	private static String stripTrailingSlashes(String url) {
		String result = url;
		while (result.endsWith("/")) {
			result = result.substring(0, result.length() - 1);
		}
		return result;
	}

	/**
	 * The name of the secret holding the API key of the provider: {@link #SECRET_PREFIX}, the
	 * {@link CatalogProvider#id() ID} of the provider in lower case with every character other than
	 * a letter or a digit replaced by an underscore, and {@link #SECRET_SUFFIX}.
	 *
	 * <p>
	 * The form of the secrets of the shipped providers, e.g. <code>tl_openai_api_key</code>; as
	 * environment variable it is a valid name.
	 * </p>
	 */
	public String secretName() {
		return SECRET_PREFIX + provider.id().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_") + SECRET_SUFFIX;
	}

	/**
	 * Whether the provider takes an API key: the catalog names a {@link CatalogProvider#env()
	 * credential variable} ending with {@link #API_KEY_VARIABLE_SUFFIX}.
	 */
	public boolean takesApiKey() {
		return provider.env().stream().anyMatch(variable -> variable.endsWith(API_KEY_VARIABLE_SUFFIX));
	}

	/**
	 * The configuration this template stands for, without asking the provider: with the
	 * {@link CatalogProvider#chatModelNames() chat models of the catalog}.
	 *
	 * <p>
	 * Cheap, for inspecting the option before it is picked, see
	 * {@link com.top_logic.layout.form.values.edit.OptionMapping#previewSelection(Object)}.
	 * </p>
	 */
	public LLMProviderConfig.Config preview() {
		LLMProviderConfig.Config config = newConfig();
		setModels(config, provider.chatModelNames());
		return config;
	}

	/**
	 * Creates the configuration this template stands for.
	 *
	 * <p>
	 * The models are the ones the endpoint of the provider lists when it is asked without
	 * credentials (within the {@link ModelDiscoveryHelper#CONNECT_TIMEOUT short timeouts} of a
	 * discovery), without those the catalog knows as models of another kind than chat; a model the
	 * catalog does not know is kept. If the endpoint lists no models, the
	 * {@link CatalogProvider#chatModelNames() chat models of the catalog}.
	 * </p>
	 */
	public LLMProviderConfig.Config create() {
		LLMProviderConfig.Config config = newConfig();
		List<String> discovered = provider.chatModelsOf(discoverWithoutCredentials(config), true);
		setModels(config, discovered.isEmpty() ? provider.chatModelNames() : discovered);
		return config;
	}

	private LLMProviderConfig.Config newConfig() {
		LLMProviderConfig.Config config =
			(LLMProviderConfig.Config) (ConfigurationItem) ImplOptionMapping.newConfig(implementation, null);
		set(config, NamedConfiguration.NAME_ATTRIBUTE, provider.id());
		set(config, LLMProviderConfig.Config.CATALOG_PROVIDER_ID, provider.id());
		if (baseUrl != null) {
			set(config, LLMProviderConfig.Config.BASE_URL, baseUrl);
		}
		if (takesApiKey() && config.descriptor().getProperty(AbstractLLMProviderConfig.Config.API_KEY) != null) {
			NamedSecretSource.Config apiKey = TypedConfiguration.newConfigItem(NamedSecretSource.Config.class);
			apiKey.setName(secretName());
			set(config, AbstractLLMProviderConfig.Config.API_KEY, apiKey);
		}
		return config;
	}

	private static void setModels(LLMProviderConfig.Config config, List<String> models) {
		set(config, LLMProviderConfig.Config.MODELS, models);
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/**
	 * The models the endpoint of the provider of the given configuration lists when asked without
	 * credentials; empty if it lists none or cannot be asked.
	 */
	private static List<String> discoverWithoutCredentials(LLMProviderConfig.Config config) {
		LLMProviderConfig.Config anonymous = TypedConfiguration.copy(config);
		PropertyDescriptor apiKey = anonymous.descriptor().getProperty(AbstractLLMProviderConfig.Config.API_KEY);
		if (apiKey != null) {
			anonymous.update(apiKey, null);
		}
		try {
			LLMProviderConfig instance = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(anonymous);
			return instance.discoverModels();
		} catch (RuntimeException ex) {
			// E.g. a provider class needing more than the catalog tells: its models come from the
			// catalog.
			Logger.info("No model discovery for the catalog provider '" + config.getName() + "': " + ex.getMessage(),
				CatalogProviderTemplate.class);
			return List.of();
		}
	}
}
