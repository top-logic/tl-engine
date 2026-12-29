/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.Authentication;
import com.top_logic.ai.core.provider.AbstractLLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;
import com.top_logic.ai.core.provider.ToolLoading;
import com.top_logic.ai.core.provider.catalog.CatalogApi;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;

/**
 * {@link LLMProviderConfig} for the Anthropic Messages API.
 *
 * <p>
 * Provides the {@link Config#getVersion() version} property specific to Anthropic's
 * {@code anthropic-version} header requirement.
 * </p>
 */
@Label("Anthropic")
@CatalogApi(npm = "@ai-sdk/anthropic")
@InApp
public class AnthropicProviderConfig extends AbstractLLMProviderConfig<AnthropicProviderConfig.Config> {


	/**
	 * Configuration for {@link AnthropicProviderConfig}.
	 */
	@DisplayOrder({
		LLMProviderConfig.Config.CATALOG_PROVIDER_ID,
		LLMProviderConfig.Config.BASE_URL,
		LLMProviderConfig.Config.AUTHENTICATION,
		LLMProviderConfig.Config.MODELS,
		Config.VERSION,
		LLMProviderConfig.Config.CONNECT_TIMEOUT,
		LLMProviderConfig.Config.REQUEST_TIMEOUT,
		LLMProviderConfig.Config.PDF_INPUT,
		LLMProviderConfig.Config.PDF_MAX_PAGES,
		ToolLoadingConfig.TOOL_LOADING,
		LLMProviderConfig.Config.CUSTOM_HEADERS,
	})
	public interface Config extends AbstractLLMProviderConfig.Config, ToolLoadingConfig {

		/** Configuration property name for {@link #getVersion()}. */
		String VERSION = "version";

		/**
		 * How the requests to the Anthropic API are authenticated.
		 *
		 * <p>
		 * An {@link ApiKey API key} entry is sent as the bare key in the
		 * {@value AnthropicMessagesProvider#API_KEY_HEADER} header. The other entries define their
		 * header themselves, e.g. a bearer token for a gateway in front of the API. If empty, the
		 * requests are sent without authentication.
		 * </p>
		 */
		@Override
		List<PolymorphicConfiguration<? extends Authentication>> getAuthentication();

		@Override
		@StringDefault("https://api.anthropic.com")
		String getBaseUrl();

		/**
		 * The Anthropic API version string sent as {@code anthropic-version} header.
		 */
		@Name(VERSION)
		@StringDefault("2023-06-01")
		String getVersion();

		@Override
		@StringDefault(DEFAULT_CATALOG_PROVIDER_ID)
		String getCatalogProviderId();
	}

	/** Default of {@link Config#getCatalogProviderId()}: the models.dev ID of the Anthropic API. */
	public static final String DEFAULT_CATALOG_PROVIDER_ID = "anthropic";

	/** */
	@CalledByReflection
	public AnthropicProviderConfig(InstantiationContext context, Config config) {
		super(context, config, AnthropicMessagesProvider.API_KEY_HEADER, null);
	}

	@Override
	public LLMProvider newProvider() {
		Config config = getConfig();
		return new AnthropicMessagesProvider(
			getCredentials(), getClientTLS(), normalizedBaseUrl(), config.getVersion(),
			config.getConnectTimeout(), config.getRequestTimeout(), config.getCustomHeaders(),
			config.getCatalogProviderId());
	}

	@Override
	public List<String> discoverModels() {
		return ModelDiscoveryHelper.fetchModels(getCredentials(), getClientTLS(),
			normalizedBaseUrl() + ModelDiscoveryHelper.API_VERSION_PATH,
			Map.of(AnthropicMessagesProvider.VERSION_HEADER, getConfig().getVersion()));
	}

	/**
	 * Everything: the protocol of Claude has levels, a switch and a token budget.
	 */
	@Override
	public ReasoningOptions expressibleReasoning(String model, ReasoningOptions options) {
		return options;
	}

	/**
	 * The {@link ToolLoadingConfig#getToolLoading() configured} way, by default the one that fits the
	 * model.
	 */
	@Override
	public ToolLoading getToolLoading(String model) {
		return ToolLoadingConfig.toolLoading(getConfig(), model);
	}
}
