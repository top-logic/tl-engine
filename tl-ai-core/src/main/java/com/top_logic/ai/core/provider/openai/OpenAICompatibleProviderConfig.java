/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.openai;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.credential.HttpClients;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.Authentications;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.ModelDiscoveryHelper;
import com.top_logic.ai.core.provider.PdfInput;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;

/**
 * {@link LLMProviderConfig} for third-party services that implement the <code>OpenAI</code> Chat Completions
 * protocol.
 *
 * <p>
 * Unlike {@link OpenAIProviderConfig}, the base URL is mandatory (there is no sensible default).
 * The {@link Config#getAuthentication() authentication} is optional, since some services need none
 * or use their own mechanisms.
 * Produces a {@link ChatCompletionsProvider} targeting {@code /v1/chat/completions}.
 * </p>
 */
@Label("OpenAI-compatible")
@InApp
public class OpenAICompatibleProviderConfig implements LLMProviderConfig {

	/**
	 * Configuration for {@link OpenAICompatibleProviderConfig}.
	 */
	@DisplayOrder({
		LLMProviderConfig.Config.CATALOG_PROVIDER_ID,
		LLMProviderConfig.Config.BASE_URL,
		LLMProviderConfig.Config.AUTHENTICATION,
		LLMProviderConfig.Config.MODELS,
		LLMProviderConfig.Config.CONNECT_TIMEOUT,
		LLMProviderConfig.Config.REQUEST_TIMEOUT,
		LLMProviderConfig.Config.PDF_INPUT,
		LLMProviderConfig.Config.PDF_MAX_PAGES,
		LLMProviderConfig.Config.CUSTOM_HEADERS,
	})
	public interface Config extends LLMProviderConfig.Config {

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
		Authentications.Resolved authentication = LLMProviderConfig.createAuthentication(context, config,
			CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER);
		_credentials = authentication.credentials();
		_tls = authentication.tls();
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
	public Config getConfig() {
		return _config;
	}

	/**
	 * {@link ChatCompletionsProvider#DEFAULT_PDF_INPUT}: this provider speaks the Chat Completions
	 * API.
	 */
	@Override
	public PdfInput defaultPdfInput() {
		return ChatCompletionsProvider.DEFAULT_PDF_INPUT;
	}

	@Override
	public LLMProvider newProvider() {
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
		return HttpClients.normalizeBaseUrl(_config.getBaseUrl());
	}
}
