/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;

/**
 * Base class of an {@link LLMProviderConfig} that sends its requests over HTTP to the API of a
 * provider, authenticated with an {@link Config#getApiKey() API key} or the configured
 * {@link Config#getCredentials() credentials}.
 *
 * <p>
 * Holds the configuration, the credentials and the client TLS, and lists the models of the provider
 * from the <code>/models</code> endpoint below its {@link #apiRoot() API root}. A subclass creates
 * the {@link LLMProvider} speaking the API of the provider.
 * </p>
 *
 * @param <C>
 *        The configuration type of the provider.
 */
public abstract class AbstractLLMProviderConfig<C extends AbstractLLMProviderConfig.Config>
		implements LLMProviderConfig {

	/**
	 * Configuration of an {@link AbstractLLMProviderConfig}.
	 */
	@DisplayOrder({
		LLMProviderConfig.Config.CATALOG_PROVIDER_ID,
		LLMProviderConfig.Config.BASE_URL,
		Config.API_KEY,
		LLMProviderConfig.Config.CREDENTIALS,
		LLMProviderConfig.Config.MODELS,
		LLMProviderConfig.Config.CONNECT_TIMEOUT,
		LLMProviderConfig.Config.REQUEST_TIMEOUT,
		LLMProviderConfig.Config.PDF_INPUT,
		LLMProviderConfig.Config.PDF_MAX_PAGES,
		LLMProviderConfig.Config.CUSTOM_HEADERS,
	})
	public interface Config extends LLMProviderConfig.Config {

		/** Configuration property name for {@link #getApiKey()}. */
		String API_KEY = "api-key";

		/**
		 * The API key authenticating the requests to the provider.
		 *
		 * <p>
		 * Not needed for a server that takes requests without authentication, e.g. a local one, and
		 * not to be given together with {@link #getCredentials() credentials}.
		 * </p>
		 */
		@Name(API_KEY)
		@Nullable
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getApiKey();

		/** @see #getApiKey() */
		void setApiKey(PolymorphicConfiguration<? extends SecretSource> value);
	}

	private final C _config;

	private final CredentialProvider _credentials;

	private final ClientTLS _tls;

	/**
	 * Creates a provider configuration that sends the API key as bearer token in the
	 * {@link CredentialProvider#AUTHORIZATION} header.
	 *
	 * @param context
	 *        The context for instantiating the credentials and the client TLS.
	 * @param config
	 *        The configuration.
	 */
	protected AbstractLLMProviderConfig(InstantiationContext context, C config) {
		this(context, config, CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER);
	}

	/**
	 * Creates a provider configuration.
	 *
	 * @param context
	 *        The context for instantiating the credentials and the client TLS.
	 * @param config
	 *        The configuration.
	 * @param header
	 *        The request header in which the provider expects the API key.
	 * @param scheme
	 *        The authentication scheme written before the API key, <code>null</code> for sending
	 *        the bare key.
	 */
	protected AbstractLLMProviderConfig(InstantiationContext context, C config, String header, String scheme) {
		_config = config;
		_credentials = LLMProviderConfig.createCredentials(context, config, config.getApiKey(), header, scheme);
		_tls = context.getInstance(config.getTls());
	}

	@Override
	public C getConfig() {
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
	public List<String> getConfiguredModels() {
		List<String> models = _config.getModels();
		return models != null ? models : List.of();
	}

	@Override
	public String getCatalogProviderId() {
		return _config.getCatalogProviderId();
	}

	/**
	 * The models the {@link ModelDiscoveryHelper#MODELS_PATH} endpoint below the
	 * {@link #apiRoot() API root} lists.
	 */
	@Override
	public List<String> discoverModels() {
		return ModelDiscoveryHelper.fetchModels(_credentials, _tls, apiRoot());
	}

	/**
	 * The root of the API in front of the paths of its operations: the
	 * {@link Config#getBaseUrl() base URL}, which includes the version of the API, without trailing
	 * slashes; a base URL without path gets {@link ModelDiscoveryHelper#API_VERSION_PATH}.
	 *
	 * @see ModelDiscoveryHelper#apiRoot(String)
	 */
	protected String apiRoot() {
		return ModelDiscoveryHelper.apiRoot(_config.getBaseUrl());
	}

	/**
	 * The {@link Config#getBaseUrl() base URL} without trailing slashes and without a trailing
	 * API version <code>/v1</code>, for a provider that adds the version to its paths itself.
	 *
	 * @see ModelDiscoveryHelper#normalizeBaseUrl(String)
	 */
	protected String normalizedBaseUrl() {
		return ModelDiscoveryHelper.normalizeBaseUrl(_config.getBaseUrl());
	}
}
