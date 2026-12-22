/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.anthropic;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.credential.HttpClients;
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
import com.top_logic.basic.credential.Authentications;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;
import com.top_logic.ai.core.provider.ToolLoading;

/**
 * {@link LLMProviderConfig} for the Anthropic Messages API.
 *
 * <p>
 * Provides the {@link Config#getVersion() version} property specific to Anthropic's
 * {@code anthropic-version} header requirement.
 * </p>
 */
@Label("Anthropic")
@InApp
public class AnthropicProviderConfig implements LLMProviderConfig {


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
	public interface Config extends LLMProviderConfig.Config, ToolLoadingConfig {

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

	private final Config _config;

	private final CredentialProvider _credentials;

	private final ClientTLS _tls;

	/** */
	@CalledByReflection
	public AnthropicProviderConfig(InstantiationContext context, Config config) {
		_config = config;
		Authentications.Resolved authentication = LLMProviderConfig.createAuthentication(context, config,
			AnthropicMessagesProvider.API_KEY_HEADER, null);
		_credentials = authentication.credentials();
		_tls = authentication.tls();
	}

	@Override
	public Config getConfig() {
		return _config;
	}

	@Override
	public CredentialProvider getCredentials() {
		return _credentials;
	}

	@Override
	public ClientTLS getClientTLS() {
		return _tls;
	}

	@Override
	public LLMProvider newProvider() {
		String baseUrl = HttpClients.normalizeBaseUrl(_config.getBaseUrl());
		return new AnthropicMessagesProvider(
			_credentials, _tls, baseUrl, _config.getVersion(),
			_config.getConnectTimeout(), _config.getRequestTimeout(), _config.getCustomHeaders(),
			_config.getCatalogProviderId());
	}

	@Override
	public List<String> discoverModels() {
		String baseUrl = HttpClients.normalizeBaseUrl(_config.getBaseUrl());
		return ModelDiscoveryHelper.fetchModels(_credentials, _tls, baseUrl,
			Map.of(AnthropicMessagesProvider.VERSION_HEADER, _config.getVersion()));
	}

	@Override
	public List<String> getConfiguredModels() {
		List<String> models = _config.getModels();
		return models != null ? models : List.of();
	}

	@Override
	public String getCatalogProviderId() {
		return _config.getCatalogProviderId();
	}

	/**
	 * The {@link ToolLoadingConfig#getToolLoading() configured} way, by default the one that fits the
	 * model.
	 */
	@Override
	public ToolLoading getToolLoading(String model) {
		return ToolLoadingConfig.toolLoading(_config, model);
	}
}
