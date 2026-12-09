/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;

/**
 * Choose this type for any other server that offers the Chat Completions interface of
 * <code>OpenAI</code>: a model server on your own machine or in your own network, e.g. Ollama, LM
 * Studio or <code>vLLM</code>, or a gateway or a service of another operator.
 *
 * <p>
 * Enter the address of the server. The API key is optional: leave it empty if the server needs
 * none.
 * </p>
 *
 * @implNote
 * {@link LLMProviderConfig} for servers that implement the <code>OpenAI</code> Chat Completions
 * protocol: local model servers, gateways and third-party services.
 *
 * <p>
 * Unlike {@link OpenAIProviderConfig}, the base URL is mandatory (there is no sensible default).
 * The API key is optional since a local server needs none and some services use different
 * authentication mechanisms. Produces a {@link ChatCompletionsProvider} targeting
 * {@code /v1/chat/completions}.
 * </p>
 */
@Label("OpenAI-compatible server")
@InApp
public class OpenAICompatibleProviderConfig implements LLMProviderConfig {

	/**
	 * Configuration for {@link OpenAICompatibleProviderConfig}.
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
		 * The API key for authentication.
		 *
		 * <p>
		 * Optional: a local model server needs none, and some services use different
		 * authentication mechanisms.
		 * </p>
		 */
		@Name(API_KEY)
		@Nullable
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

		@Override
		@Mandatory
		String getBaseUrl();

		/** @see #getBaseUrl() */
		void setBaseUrl(String value);
	}

	private final Config _config;

	private final CredentialProvider _credentials;

	private final ClientTLS _tls;

	/** */
	@CalledByReflection
	public OpenAICompatibleProviderConfig(InstantiationContext context, Config config) {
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
		Map<String, String> customHeaders = _config.getCustomHeaders();
		return new ChatCompletionsProvider(
			_credentials, _tls, resolveBaseUrl(),
			_config.getConnectTimeout(), _config.getRequestTimeout(), customHeaders);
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
