/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;

/**
 * Choose this type for the cloud service of <code>OpenAI</code>, with an API key of
 * <code>OpenAI</code>.
 *
 * <p>
 * The address of the service is filled in. For another service with the same interface, choose the
 * type "OpenAI-compatible server".
 * </p>
 *
 * @implNote
 * {@link LLMProviderConfig} for the <code>OpenAI</code> cloud API.
 */
@Label("OpenAI")
@InApp
public class OpenAIProviderConfig implements LLMProviderConfig {


	/**
	 * Configuration for {@link OpenAIProviderConfig}.
	 */
	@DisplayOrder({
		LLMProviderConfig.Config.BASE_URL,
		Config.API_KEY,
		LLMProviderConfig.Config.MODELS,
		LLMProviderConfig.Config.CATALOG_PROVIDER_ID,
		LLMProviderConfig.Config.CONNECT_TIMEOUT,
		LLMProviderConfig.Config.REQUEST_TIMEOUT,
		LLMProviderConfig.Config.CREDENTIALS,
		ClientTLSConfig.TLS,
		LLMProviderConfig.Config.CUSTOM_HEADERS,
	})
	public interface Config extends LLMProviderConfig.Config {

		/** Configuration property name for {@link #getApiKey()}. */
		String API_KEY = "api-key";

		/**
		 * The API key for <code>OpenAI</code> authentication.
		 */
		@Name(API_KEY)
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

		@Override
		@StringDefault("https://api.openai.com")
		String getBaseUrl();

		@Override
		@StringDefault("openai")
		String getCatalogProviderId();
	}

	private final Config _config;

	private final CredentialProvider _credentials;

	private final ClientTLS _tls;

	/** */
	@CalledByReflection
	public OpenAIProviderConfig(InstantiationContext context, Config config) {
		_config = config;
		_credentials = LLMProviderConfig.createCredentials(context, config, config.getApiKey(), CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER);
		_tls = context.getInstance(config.getTls());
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
	public LLMProvider createProvider() {
		return new OpenAIResponsesProvider(
			_credentials, _tls, resolveBaseUrl(),
			_config.getConnectTimeout(), _config.getRequestTimeout(), _config.getCustomHeaders());
	}

	@Override
	public List<String> discoverModels() {
		return ModelDiscoveryHelper.fetchModels(_credentials, _tls, resolveBaseUrl());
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

	private String resolveBaseUrl() {
		return ModelDiscoveryHelper.normalizeBaseUrl(_config.getBaseUrl());
	}
}
