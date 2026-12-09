/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.MapBinding;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.NoCredentials;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.layout.form.values.edit.annotation.PropertyEditor;

/**
 * Factory contract for LLM provider instances.
 *
 * <p>
 * Each concrete implementation (Anthropic, <code>OpenAI</code>, Mistral, <code>xAI</code>, etc.) defines its own nested
 * {@link Config} with provider-specific properties and knows how to create its
 * {@link LLMProvider} and discover available models.
 * </p>
 *
 * @see LLMProviderService
 */
public interface LLMProviderConfig {

	/**
	 * Base configuration shared by all provider types.
	 *
	 * <p>
	 * Provides a {@link #getName() name} for registry keying and logging, plus
	 * an optional {@link #getModels() models} allowlist.
	 * </p>
	 */
	interface Config extends PolymorphicConfiguration<LLMProviderConfig>, NamedConfigMandatory, ClientTLSConfig {

		/** Configuration property name for {@link #getModels()}. */
		String MODELS = "models";

		/** Configuration property name for {@link #getCatalogProviderId()}. */
		String CATALOG_PROVIDER_ID = "catalog-provider-id";

		/** Configuration property name for {@link #getConnectTimeout()}. */
		String CONNECT_TIMEOUT = "connect-timeout";

		/** Configuration property name for {@link #getRequestTimeout()}. */
		String REQUEST_TIMEOUT = "request-timeout";

		/** Configuration property name for {@link #getCustomHeaders()}. */
		String CUSTOM_HEADERS = "custom-headers";

		/** Configuration property name for {@link #getBaseUrl()}. */
		String BASE_URL = "base-url";

		/** Configuration property name for {@link #getCredentials()}. */
		String CREDENTIALS = "credentials";

		/**
		 * The IDs of the models of this provider that the application may use, separated by
		 * commas, e.g. <code>gpt-4o, gpt-4o-mini</code>.
		 *
		 * <p>
		 * Enter each ID exactly as the API of the provider expects it. Only these models can be
		 * chosen in the application. If the field is empty, this provider offers no model.
		 * </p>
		 *
		 * <p>
		 * With "Load models", you ask the server of the provider for its models and choose from
		 * them. Not every server delivers such a list: enter the IDs by hand then.
		 * </p>
		 *
		 * <p>
		 * What the application knows about each model, its limits, capabilities and prices, is
		 * shown under Administration &gt; AI models.
		 * </p>
		 */
		@Name(MODELS)
		@Format(CommaSeparatedStrings.class)
		@PropertyEditor(ModelsEditor.class)
		@ProviderModels
		List<String> getModels();

		/**
		 * The name of this provider in the public model catalog models.dev, e.g.
		 * <code>anthropic</code>.
		 *
		 * <p>
		 * The application looks up the context size, the abilities and the prices of the models of
		 * this provider under this name. For the types <code>OpenAI</code>, Anthropic, Mistral,
		 * <code>xAI</code>, Google Vertex AI and AWS Bedrock, the name is filled in. For a gateway
		 * that passes on the models of one vendor, enter the name of this vendor, e.g.
		 * <code>openai</code>.
		 * </p>
		 *
		 * <p>
		 * Leave the field empty if the catalog does not list the models, e.g. for a local model
		 * server. The application then knows no context size, abilities and prices of these models:
		 * enter them under Model catalog &gt; Own model data.
		 * </p>
		 */
		@Name(CATALOG_PROVIDER_ID)
		@Label("Provider name in the model catalog")
		@Advanced
		@Nullable
		String getCatalogProviderId();

		/**
		 * TCP connection timeout in seconds.
		 *
		 * <p>
		 * Controls how long the HTTP client waits to establish a TCP connection to the provider
		 * endpoint before giving up.
		 * </p>
		 */
		@Name(CONNECT_TIMEOUT)
		@Advanced
		@IntDefault(30)
		int getConnectTimeout();

		/**
		 * Total streaming request timeout in seconds.
		 *
		 * <p>
		 * Maximum wall-clock time allowed for a complete streaming request, including the time
		 * spent receiving streamed tokens. A generous default accommodates long-running agent
		 * responses.
		 * </p>
		 */
		@Name(REQUEST_TIMEOUT)
		@Advanced
		@IntDefault(600)
		int getRequestTimeout();

		/**
		 * Extra HTTP headers sent on every request to this provider.
		 *
		 * <p>
		 * Useful for custom authentication schemes, routing headers, or provider-specific
		 * metadata that must accompany each API call.
		 * </p>
		 */
		@Name(CUSTOM_HEADERS)
		@Advanced
		@MapBinding(tag = "entry", key = "name", attribute = "value")
		Map<String, String> getCustomHeaders();

		/**
		 * The address of the server of the provider, e.g. <code>http://localhost:11434</code> for a
		 * model server on the same machine.
		 *
		 * <p>
		 * Enter the address without the path of a function such as
		 * <code>/v1/chat/completions</code>: the application adds this path. For a type with a
		 * fixed address, the address is filled in.
		 * </p>
		 *
		 * @see #BASE_URL
		 */
		@Name(BASE_URL)
		String getBaseUrl();

		/**
		 * Another way to sign in at the provider than the API key, e.g. an access token of an
		 * OAuth 2.0 authorization server, or no credentials at all, if a gateway adds them.
		 *
		 * <p>
		 * Leave this setting empty in the normal case: the requests are then sent with the API
		 * key, if one is entered. Enter either the API key or credentials, not both: a provider
		 * with both is not accepted.
		 * </p>
		 */
		@Name(CREDENTIALS)
		@Advanced
		@Nullable
		PolymorphicConfiguration<? extends CredentialProvider> getCredentials();

		/** @see #getCredentials() */
		void setCredentials(PolymorphicConfiguration<? extends CredentialProvider> value);

		@Override
		@Advanced
		PolymorphicConfiguration<? extends ClientTLS> getTls();
	}

	/**
	 * Creates the {@link CredentialProvider} authenticating the requests of a provider without
	 * API key.
	 *
	 * @param context
	 *        The context for instantiating the credentials.
	 * @param config
	 *        The provider configuration.
	 * @return The configured {@link Config#getCredentials() credentials}, or
	 *         {@link NoCredentials}.
	 */
	static CredentialProvider createCredentials(InstantiationContext context, Config config) {
		return createCredentials(context, config, null, null, null);
	}

	/**
	 * Creates the {@link CredentialProvider} authenticating the requests of a provider.
	 *
	 * @param context
	 *        The context for instantiating the credentials.
	 * @param config
	 *        The provider configuration.
	 * @param apiKey
	 *        The API key of the provider, <code>null</code> if none is configured.
	 * @param header
	 *        The request header in which the provider expects the API key.
	 * @param scheme
	 *        The authentication scheme written before the API key, <code>null</code> for sending
	 *        the bare key.
	 * @return The configured {@link Config#getCredentials() credentials}; if there are none, the
	 *         API key in the given header; without API key, {@link NoCredentials}.
	 * @throws ConfigurationError
	 *         If both credentials and an API key are configured.
	 *
	 * @see CredentialProvider#create(InstantiationContext, String, PolymorphicConfiguration,
	 *      PolymorphicConfiguration, String, String)
	 */
	static CredentialProvider createCredentials(InstantiationContext context, Config config,
			PolymorphicConfiguration<? extends SecretSource> apiKey, String header, String scheme) {
		return CredentialProvider.create(context, config.getName(), config.getCredentials(), apiKey, header, scheme);
	}

	/**
	 * Creates a ready-to-use {@link LLMProvider} from this configuration.
	 */
	LLMProvider createProvider();

	/**
	 * The credentials authenticating the requests to the API of this provider.
	 *
	 * @return The credentials, <code>null</code> for a provider that sends no requests that need
	 *         them.
	 */
	default CredentialProvider getCredentials() {
		return null;
	}

	/**
	 * The client TLS of the connections to the API of this provider.
	 *
	 * @return The {@link Config#getTls() configured} client TLS, <code>null</code> for the default
	 *         TLS settings of the JVM.
	 */
	default ClientTLS getClientTLS() {
		return null;
	}

	/**
	 * Whether this provider can serve requests now.
	 *
	 * <p>
	 * A provider whose {@link #getCredentials() credentials} or {@link #getClientTLS() client TLS}
	 * material are not available is inactive: it is never called, and a run on one of its models
	 * uses another one or fails, with a message naming the {@link #credentialsReference() missing
	 * secret} of the credentials. Asked each time a run chooses a provider, so that a secret provided
	 * later activates the provider without a restart.
	 * </p>
	 *
	 * @see CredentialProvider#isAvailable()
	 * @see ClientTLS#isAvailable()
	 */
	default boolean isAvailable() {
		CredentialProvider credentials = getCredentials();
		ClientTLS tls = getClientTLS();
		return (credentials == null || credentials.isAvailable()) && (tls == null || tls.isAvailable());
	}

	/**
	 * Where the {@link #getCredentials() credentials} of this provider are taken from, e.g. the
	 * name of the secret holding its API key, without revealing them.
	 *
	 * @return The description, <code>null</code> if the credentials cannot tell.
	 *
	 * @see CredentialProvider#reference()
	 */
	default ResKey credentialsReference() {
		CredentialProvider credentials = getCredentials();
		return credentials == null ? null : credentials.reference();
	}

	/**
	 * Discovers available models from the provider's API.
	 *
	 * <p>
	 * Returns an empty list if model discovery is not supported (e.g. Anthropic).
	 * </p>
	 */
	List<String> discoverModels();

	/**
	 * Returns the explicitly configured model allowlist from the configuration.
	 */
	List<String> getConfiguredModels();

	/**
	 * Returns the catalog provider ID from configuration.
	 */
	String getCatalogProviderId();

	/**
	 * The API family of the given model when this provider serves it.
	 *
	 * <p>
	 * Decides which vendor-specific options the model is given, see {@link ApiFamilies}. A provider
	 * that serves the models of one vendor only answers its {@link #getCatalogProviderId() catalog
	 * provider ID}; a provider that serves the models of several vendors (e.g. AWS Bedrock or Google Vertex AI) answers
	 * the family of the model's vendor.
	 * </p>
	 *
	 * @param model
	 *        A model of this provider.
	 * @return The family, <code>null</code> if it is not known.
	 */
	default String getApiFamily(String model) {
		return getCatalogProviderId();
	}

	/**
	 * The tool choices this provider accepts for the given model.
	 *
	 * <p>
	 * A request with another tool choice is {@link ToolChoice#restrict(ProviderRequest, Set, String)
	 * restricted} to these before it is sent.
	 * </p>
	 *
	 * @param model
	 *        A model of this provider.
	 * @return The accepted tool choices; by default all of them.
	 */
	default Set<ToolChoice> getToolChoices(String model) {
		return EnumSet.allOf(ToolChoice.class);
	}
}
