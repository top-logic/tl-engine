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

import com.top_logic.ai.core.pdf.PdfPages;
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
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.credential.ApiKey;
import com.top_logic.basic.credential.Authentication;
import com.top_logic.basic.credential.AuthenticationConfig;
import com.top_logic.basic.credential.Authentications;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.AuthenticationImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;

/**
 * Factory contract for LLM provider instances.
 *
 * <p>
 * There is one implementation per API a provider speaks (e.g. the Anthropic Messages API, the
 * <code>OpenAI</code> Chat Completions API, the <code>OpenAI</code> Responses API). Each defines its
 * own nested {@link Config} with the properties of its API and knows how to create its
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
	interface Config extends PolymorphicConfiguration<LLMProviderConfig>, NamedConfigMandatory, AuthenticationConfig {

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

		/** Configuration property name for {@link #getPdfInput()}. */
		String PDF_INPUT = "pdf-input";

		/** Configuration property name for {@link #getPdfMaxPages()}. */
		String PDF_MAX_PAGES = "pdf-max-pages";

		/**
		 * The models this provider offers, in this order.
		 *
		 * <p>
		 * If empty, the provider offers the models its endpoint lists, without those the model
		 * catalog knows as models of another kind than chat (embedding, speech, ...) for its
		 * {@link #getCatalogProviderId() catalog provider}; a model the catalog does not know is
		 * offered. A provider whose endpoint lists no models, or that is not available, then offers
		 * none.
		 * </p>
		 */
		@Name(MODELS)
		@Format(CommaSeparatedStrings.class)
		List<String> getModels();

		/**
		 * The provider ID used to look up model metadata in the model catalog (models.dev).
		 *
		 * <p>
		 * A provider type for the API of one vendor supplies the models.dev entry of the vendor as
		 * default; a provider type for an API many servers speak (e.g. the <code>OpenAI</code>
		 * Chat Completions API) has none. Leave empty for a server that models.dev does not list
		 * (e.g. a local one) — its models must be defined in the model catalog manually.
		 * </p>
		 */
		@Name(CATALOG_PROVIDER_ID)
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
		@MapBinding(tag = "entry", key = "name", attribute = "value")
		Map<String, String> getCustomHeaders();

		/**
		 * The base URL of the provider API endpoint.
		 *
		 * @see #BASE_URL
		 */
		@Name(BASE_URL)
		String getBaseUrl();

		/**
		 * How the requests to the provider are authenticated.
		 *
		 * <p>
		 * E.g. the API key of the provider, an access token from an OAuth2 authorization server,
		 * the managed identity of the cloud environment, a client certificate, or nothing at all,
		 * when a gateway in between adds the credentials. An API key entry is sent as bearer token
		 * in the <code>Authorization</code> header, unless the provider expects it elsewhere.
		 * Several entries are applied together, e.g. a client certificate and an API key. If
		 * empty, the requests are sent without authentication.
		 * </p>
		 */
		@Override
		@Options(fun = AuthenticationImplementations.class)
		List<PolymorphicConfiguration<? extends Authentication>> getAuthentication();

		/**
		 * How a PDF attached to a message or returned by a tool reaches the model.
		 *
		 * <p>
		 * Either the PDF itself is sent as a document, or it is converted page by page into the text
		 * of the page and an image of it, for a server that takes only text and images. If not set,
		 * the API of the provider decides: PDFs are converted for the Chat Completions API and sent
		 * as documents to all other APIs.
		 * </p>
		 */
		@Name(PDF_INPUT)
		@Label("PDF input")
		@Nullable
		@NullDefault
		PdfInput getPdfInput();

		/**
		 * The most pages of one PDF that are converted into text and images.
		 *
		 * <p>
		 * The model is told that the remaining pages are missing.
		 * </p>
		 *
		 * @see #getPdfInput()
		 */
		@Name(PDF_MAX_PAGES)
		@Label("Maximum converted PDF pages")
		@IntDefault(PdfPages.Options.DEFAULT_MAX_PAGES)
		@Constraint(Positive.class)
		int getPdfMaxPages();
	}

	/**
	 * Instantiates the {@link Config#getAuthentication() authentication} of a provider.
	 *
	 * @param context
	 *        The context for instantiating the entries.
	 * @param config
	 *        The provider configuration.
	 * @param apiKeyHeader
	 *        The request header in which the API of the provider expects an {@link ApiKey}, e.g.
	 *        {@link CredentialProvider#AUTHORIZATION}.
	 * @param apiKeyScheme
	 *        The authentication scheme written before an {@link ApiKey}, e.g.
	 *        {@link CredentialProvider#BEARER}, <code>null</code> for sending the bare key.
	 * @return The credentials and the client TLS of the provider.
	 *
	 * @see Authentications#create(InstantiationContext, String, List, String, String)
	 */
	static Authentications.Resolved createAuthentication(InstantiationContext context, Config config,
			String apiKeyHeader, String apiKeyScheme) {
		return Authentications.create(context, config.getName(), config.getAuthentication(), apiKeyHeader,
			apiKeyScheme);
	}

	/**
	 * The configuration of this provider.
	 */
	Config getConfig();

	/**
	 * Creates a ready-to-use {@link LLMProvider} from this configuration.
	 *
	 * <p>
	 * The provider {@link #newProvider() created} for the API is given the settings all providers
	 * share, e.g. the {@link Config#getPdfInput() PDF input}.
	 * </p>
	 */
	default LLMProvider createProvider() {
		LLMProvider provider = newProvider();
		if (provider instanceof AbstractStreamingProvider streaming) {
			streaming.withPdfInput(pdfInput(), getConfig().getPdfMaxPages()).withName(getConfig().getName());
		}
		return provider;
	}

	/**
	 * How a PDF in a request reaches the models of this provider.
	 *
	 * <p>
	 * Answered from the configuration without creating a provider, so that a tool can ask before
	 * it hands a PDF to the model. With {@link PdfInput#CONVERT}, every model of this provider can
	 * be given a PDF, whatever the model catalog says about its input.
	 * </p>
	 *
	 * @return The {@link Config#getPdfInput() configured} way, or the {@link #defaultPdfInput()
	 *         default of the API}; never <code>null</code>.
	 */
	default PdfInput pdfInput() {
		PdfInput configured = getConfig().getPdfInput();
		return configured != null ? configured : defaultPdfInput();
	}

	/**
	 * How a PDF reaches the models of this provider when the configuration does not say.
	 *
	 * <p>
	 * {@link PdfInput#FILE} by default, for an API that takes documents. A provider whose API takes
	 * only text and images answers {@link PdfInput#CONVERT}.
	 * </p>
	 *
	 * @see #pdfInput()
	 */
	default PdfInput defaultPdfInput() {
		return PdfInput.FILE;
	}

	/**
	 * Creates the {@link LLMProvider} speaking the API of this provider.
	 *
	 * <p>
	 * Called by {@link #createProvider()}, which applies the settings all providers share.
	 * </p>
	 */
	LLMProvider newProvider();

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
	 * @return The client TLS {@link Config#getAuthentication() configured} as authentication,
	 *         <code>null</code> for the default TLS settings of the JVM.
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
	 * Returns an empty list if the API lists no models (e.g. AWS Bedrock) or cannot be asked.
	 * </p>
	 *
	 * @see ModelDiscoveryHelper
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
	 * The part of the reasoning options of a model that a request of this provider can express.
	 *
	 * <p>
	 * By default the {@link ReasoningOptions#levels() levels}: a switch or a token budget is only
	 * expressed by a protocol that has a field for it. An option that is not part of the result is not
	 * {@link LLMProviderService#getSelectableEfforts(String) offered} to the user.
	 * </p>
	 *
	 * @param model
	 *        A model of this provider.
	 * @param options
	 *        What the model offers.
	 */
	default ReasoningOptions expressibleReasoning(String model, ReasoningOptions options) {
		return options.withoutToggle().withoutBudget();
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

	/**
	 * How the tools of skills are offered to the given model when this provider serves it.
	 *
	 * <p>
	 * A provider of models whose thinking is bound to the tools of the request answers a way that
	 * keeps the tools the same while skills are loaded.
	 * </p>
	 *
	 * @param model
	 *        A model of this provider.
	 * @return The way, by default {@link ToolLoading#APPEND}; never <code>null</code>.
	 */
	default ToolLoading getToolLoading(String model) {
		return ToolLoading.APPEND;
	}
}
